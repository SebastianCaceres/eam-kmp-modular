package com.example.kotlin_cern_light_offline_rewrite.network.services

import com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.parseChecklistsSoapXml
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toCreateFollowUpWorkOrderRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toGetChecklistRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toSyncChecklistRequest
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamSoapTransport

/**
 * Client for Work Order Activity Checklists:
 * - Submit / Sync Checklists (MP7913_SyncWorkOrderActivityCheckList_001)
 * - Fetch Checklists (MP7914_GetWorkOrderActivityCheckList_001)
 * - Create Follow-up Work Orders from Checklists (MP8000_CreateFollowUpWorkOrder_001)
 */
class ChecklistClient(
    val transport: EamSoapTransport,
    val gridEngine: GridEngineClient = GridEngineClient(transport)
) {
    suspend fun submitChecklist(
        context: InforContext,
        woCode: String,
        actCode: String,
        checklist: ChecklistItem
    ): Boolean {
        val req = checklist.toSyncChecklistRequest(context, woCode, actCode)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoapSuccess(soapAction = "MP7913_SyncWorkOrderActivityCheckList_001", xmlBody = envelope)
    }

    suspend fun submitChecklist(woCode: String, actCode: String, checklist: ChecklistItem): Boolean =
        submitChecklist(transport.currentContext(), woCode, actCode, checklist)

    suspend fun fetchChecklists(
        context: InforContext,
        woCode: String,
        actCode: String = "10"
    ): List<ChecklistItem> {
        val gridItems = try {
            val rows = gridEngine.fetchGenericGrid("WSJOBC", 1, 200, mapOf("jobnum" to woCode))
            if (rows.isNotEmpty()) {
                rows.mapIndexed { idx, row ->
                    val seq = (row["ack_sequence"] ?: row["sequence"] ?: (idx + 1).toString()).toIntOrNull() ?: (idx + 1)
                    val desc = row["ack_desc"] ?: row["description"] ?: "Checklist item #$seq"
                    val type = row["ack_type"] ?: row["type"] ?: "01"
                    val completed = (row["ack_completed"] ?: row["completed"] ?: "-") == "+"
                    val yesNo = row["ack_yesno"] ?: row["yesno"]
                    val finding = row["ack_finding"] ?: row["finding"]
                    val numVal = (row["ack_value"] ?: row["resultvalue"])?.toDoubleOrNull()
                    val uom = row["ack_uom"] ?: row["uom"]
                    ChecklistItem(
                        sequence = seq,
                        description = desc,
                        type = type,
                        completed = completed,
                        yesNo = yesNo,
                        numericValue = numVal,
                        uom = uom,
                        finding = finding,
                        equipmentCode = row["ack_object"]
                    )
                }
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        if (gridItems.isNotEmpty()) return gridItems

        // Canonical MP7914_GetWorkOrderActivityCheckList_001 requires dsf:CHECKLISTCODE
        // (a plain CODE30 string), not the ACTIVITYID the previous handwritten request
        // sent. "*" is the EAM wildcard attempt for a per-WO/activity enumeration.
        val req = toGetChecklistRequest(context, "*")
        val envelope = transport.buildSoapEnvelope(req)
        val xml = transport.postSoap(
            soapAction = "MP7914_GetWorkOrderActivityCheckList_001",
            xmlBody = envelope
        ) ?: return emptyList()
        return parseChecklistsSoapXml(xml)
    }

    suspend fun fetchChecklists(woCode: String, actCode: String = "10"): List<ChecklistItem> =
        fetchChecklists(transport.currentContext(), woCode, actCode)

    suspend fun createFollowUpWorkOrder(
        context: InforContext,
        woCode: String,
        actCode: String,
        checklistSequence: Int,
        description: String = ""
    ): Boolean {
        // Canonical MP8000_CreateFollowUpWorkOrder_001 takes dsf:ACTIVITYID and/or
        // dsf:JOBSEQUENCE / dsf:ENTITYKEY / dsf:ESIGNATURE. There is no DESCRIPTION
        // element in the canonical contract, so the previous handwritten description
        // parameter has no canonical home and is dropped.
        val req = toCreateFollowUpWorkOrderRequest(context, woCode, actCode, checklistSequence)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoapSuccess(
            soapAction = "MP8000_CreateFollowUpWorkOrder_001",
            xmlBody = envelope
        )
    }

    suspend fun createFollowUpWorkOrder(
        woCode: String,
        actCode: String,
        checklistSequence: Int,
        description: String = ""
    ): Boolean =
        createFollowUpWorkOrder(transport.currentContext(), woCode, actCode, checklistSequence, description)

    fun mapSoapXmlToChecklists(xml: String): List<ChecklistItem> = parseChecklistsSoapXml(xml)
}
