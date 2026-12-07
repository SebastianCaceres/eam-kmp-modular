package com.example.kotlin_cern_light_offline_rewrite.network.adapters

import com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.network.core.XmlNode
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamOrganizationId
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamQuantity
import net.datastream.schemas.mp_entities.workorderactivitychecklist_001.kt.WorkOrderActivityCheckList
import net.datastream.schemas.mp_fields.kt.ACTIVITYCODE
import net.datastream.schemas.mp_fields.kt.ACTIVITYID
import net.datastream.schemas.mp_fields.kt.FINDINGIDType
import net.datastream.schemas.mp_fields.kt.NOUNType
import net.datastream.schemas.mp_fields.kt.VERBType
import net.datastream.schemas.mp_fields.kt.WOIDType
import net.datastream.schemas.mp_functions.mp7913_001.kt.MP7913SyncWorkOrderActivityCheckList001
import net.datastream.schemas.mp_functions.mp7914_001.kt.MP7914GetWorkOrderActivityCheckList001
import net.datastream.schemas.mp_functions.mp8000_001.kt.MP8000CreateFollowUpWorkOrder001

fun ChecklistItem.toSyncChecklistRequest(
    context: InforContext,
    woCode: String,
    actCode: String
): MP7913SyncWorkOrderActivityCheckList001 {
    val seqStr = sequence.toString()
    val orgCode = context.organizationCode?.takeIf { it.isNotBlank() }
        ?: context.tenant?.takeIf { it.isNotBlank() }
        ?: ""

    val yesVal = if (yesNo?.equals("YES", ignoreCase = true) == true ||
        yesNo?.equals("Y", ignoreCase = true) == true ||
        yesNo == "+"
    ) "+" else null

    val noVal = if (yesNo?.equals("NO", ignoreCase = true) == true ||
        yesNo?.equals("N", ignoreCase = true) == true ||
        yesNo == "-"
    ) "+" else null

    val entity = WorkOrderActivityCheckList(
        checklistcode = seqStr,
        activityid = ACTIVITYID(
            workorderid = WOIDType(
                jobnum = woCode,
                organizationid = orgCode.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) }
            ),
            activitycode = ACTIVITYCODE(value = actCode.toLongOrNull())
        ),
        sequence = sequence.toLong(),
        completed = if (completed) "+" else "-",
        notes = description.takeIf { it.isNotBlank() },
        findingid = finding?.takeIf { it.isNotBlank() }?.let { FINDINGIDType(findingcode = it) },
        resultvalue = numericValue?.let { eamQuantity(it.toString()) },
        yes = yesVal,
        no = noVal
    )

    return MP7913SyncWorkOrderActivityCheckList001(
        workOrderActivityCheckList = entity,
        verb = VERBType.SYNC,
        noun = NOUNType.WORK_ORDER_ACTIVITY_CHECK_LIST
    )
}

fun toGetChecklistRequest(
    context: InforContext,
    checklistCode: String
): MP7914GetWorkOrderActivityCheckList001 {
    return MP7914GetWorkOrderActivityCheckList001(
        checklistcode = checklistCode,
        verb = VERBType.GET,
        noun = NOUNType.WORK_ORDER_ACTIVITY_CHECK_LIST
    )
}

fun toCreateFollowUpWorkOrderRequest(
    context: InforContext,
    woCode: String,
    actCode: String,
    checklistSequence: Int
): MP8000CreateFollowUpWorkOrder001 {
    val orgCode = context.organizationCode?.takeIf { it.isNotBlank() }
        ?: context.tenant?.takeIf { it.isNotBlank() }
        ?: ""
    return MP8000CreateFollowUpWorkOrder001(
        activityid = ACTIVITYID(
            workorderid = WOIDType(
                jobnum = woCode,
                organizationid = orgCode.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) }
            ),
            activitycode = ACTIVITYCODE(value = actCode.toLongOrNull())
        ),
        jobsequence = checklistSequence.toLong(),
        verb = VERBType.CREATE,
        noun = NOUNType.FOLLOW_UP_WORK_ORDER
    )
}

fun parseChecklistsSoapXml(xml: String): List<ChecklistItem> {
    val roots = XmlNode.parseAll(xml)
    val items = mutableListOf<ChecklistItem>()
    for (root in roots) {
        for (node in root.findAll("WorkOrderActivityCheckList", "CHECKLIST")) {
            val seq = (node.findText("SEQUENCE", "CHECKLISTCODE") ?: "1").toIntOrNull() ?: 1
            val desc = node.findText("DESCRIPTION", "NOTES") ?: ""
            val type = node.findText("TYPE", "CHECKLISTTYPE") ?: "01"
            val completed = (node.findText("COMPLETED") ?: "-") == "+"
            val yesNo = node.findText("YESNO", "YES", "NO")
            val finding = node.findText("FINDINGCODE", "FINDING")
            val numVal = node.findText("RESULTVALUE")?.toDoubleOrNull()
            items.add(
                ChecklistItem(
                    sequence = seq,
                    description = desc,
                    type = type,
                    completed = completed,
                    yesNo = yesNo,
                    finding = finding,
                    numericValue = numVal
                )
            )
        }
    }
    return items
}
