package com.example.kotlin_cern_light_offline_rewrite.network.services

import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.Part
import com.example.kotlin_cern_light_offline_rewrite.model.PartAssociated
import com.example.kotlin_cern_light_offline_rewrite.model.PartLot
import com.example.kotlin_cern_light_offline_rewrite.model.PartUsageEntry
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toAddIssueReturnRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toAddPartsAssociatedRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toPartAssociatedDomain
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toPartDomain
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toPartLotDomain
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamSoapTransport
import com.example.kotlin_cern_light_offline_rewrite.model.LookupOption

/**
 * Client for Infor EAM Material, Inventory, and Parts management:
 * - Part Catalog & Lots (MP6218_ImportEntityData_001)
 * - Equipment Part BOM Associations (MP0612_AddPartsAssociated_001)
 * - Issue / Return Part Usage Transactions (MP0220_AddIssueReturnTransaction_001)
 * - Store Bins (LVISSUEBIN / LVRETURNBIN) & Lots (LVIRLOT / LVLOT)
 */
class MaterialClient(
    val transport: EamSoapTransport,
    val gridEngine: GridEngineClient = GridEngineClient(transport)
) {
    suspend fun savePart(@Suppress("UNUSED_PARAMETER") context: InforContext, part: Part): Boolean {
        // BLOCKER (generated-sources gap): canonical MP6218_ImportEntityData_001 carries a
        // dse-EntityData:EntityData payload. The generated
        // net.datastream.schemas.mp_entities.entitydata_001.kt.EntityData only models the
        // EXPORT flavour (HeaderData + EntityDataAllType with Exim* containers) and has no
        // PARTS container, so the import payload cannot be built from generated types.
        // Loud failure instead of a hidden workaround.
        error(
            "BLOCKER: MP6218 import payload for PART '${part.code}' cannot be expressed with " +
                "generated types: EntityData has no PARTS container."
        )
    }

    suspend fun savePart(part: Part): Boolean = savePart(transport.currentContext(), part)

    suspend fun savePartLot(@Suppress("UNUSED_PARAMETER") context: InforContext, lot: PartLot): Boolean {
        // BLOCKER (generated-sources gap): same as savePart — the generated EntityData has
        // no LOTS container for the MP6218 import payload.
        error(
            "BLOCKER: MP6218 import payload for LOT '${lot.lotCode}' cannot be expressed with " +
                "generated types: EntityData has no LOTS container."
        )
    }

    suspend fun savePartLot(lot: PartLot): Boolean = savePartLot(transport.currentContext(), lot)

    suspend fun savePartAssociation(context: InforContext, assoc: PartAssociated): Boolean {
        val req = assoc.toAddPartsAssociatedRequest(context)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoapSuccess(soapAction = "MP0612_AddPartsAssociated_001", xmlBody = envelope)
    }

    suspend fun savePartAssociation(assoc: PartAssociated): Boolean =
        savePartAssociation(transport.currentContext(), assoc)

    suspend fun submitPartUsage(context: InforContext, usage: PartUsageEntry): Boolean {
        val req = usage.toAddIssueReturnRequest(context)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoapSuccess(soapAction = "MP0220_AddIssueReturnTransaction_001", xmlBody = envelope)
    }

    suspend fun submitPartUsage(usage: PartUsageEntry): Boolean =
        submitPartUsage(transport.currentContext(), usage)

    suspend fun fetchParts(
        context: InforContext,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<Part> {
        val defaultOrg = context.resolveOrganization("")
        return gridEngine.fetchGenericGrid(context, "SSPART", cursorPosition, rowCount, filters)
            .map { it.toPartDomain(defaultOrg) }
    }

    suspend fun fetchParts(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<Part> =
        fetchParts(transport.currentContext(), cursorPosition, rowCount, filters)

    suspend fun fetchPartLots(
        context: InforContext,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<PartLot> {
        val defaultOrg = context.resolveOrganization("")
        return gridEngine.fetchGenericGrid(context, "SSLOT", cursorPosition, rowCount, filters, gridType = "LIST", userFunctionName = "SSPART")
            .map { it.toPartLotDomain(defaultOrg) }
    }

    suspend fun fetchPartLots(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<PartLot> =
        fetchPartLots(transport.currentContext(), cursorPosition, rowCount, filters)

    suspend fun fetchPartUsageBins(
        context: InforContext,
        transactionType: String,
        partCode: String,
        storeCode: String,
        binPrefix: String? = null
    ): List<LookupOption> {
        val gridName = if (transactionType.startsWith("I", ignoreCase = true)) "LVISSUEBIN" else "LVRETURNBIN"
        val filters = buildMap {
            if (partCode.isNotBlank()) put("parameter.part_code", partCode)
            val tenantVal = context.tenant.orEmpty()
            if (tenantVal.isNotBlank()) put("parameter.part_org", tenantVal)
            if (storeCode.isNotBlank()) put("parameter.store_code", storeCode)
            if (!binPrefix.isNullOrBlank()) put("bincode", binPrefix)
        }
        return gridEngine.fetchLov(
            context = context,
            lovGridName = gridName,
            extraParams = filters,
            userFunctionName = "WSJOBS",
            codeField = "bincode",
            descField = "description"
        )
    }

    suspend fun fetchPartUsageBins(
        transactionType: String,
        partCode: String,
        storeCode: String,
        binPrefix: String? = null
    ): List<LookupOption> = fetchPartUsageBins(transport.currentContext(), transactionType, partCode, storeCode, binPrefix)

    suspend fun fetchPartUsageLots(
        context: InforContext,
        transactionType: String,
        partCode: String,
        storeCode: String = "",
        binCode: String = "",
        lotFilter: String? = null,
        requireAvailableQty: Boolean = true,
        udsLotGrid: String? = null
    ): List<LookupOption> {
        if (transactionType.startsWith("R", ignoreCase = true) && !udsLotGrid.isNullOrBlank()) {
            val udsRows = gridEngine.fetchGenericGrid(context, udsLotGrid, 1, 200, mapOf("parameter.partcode" to partCode), gridType = "LOV")
            if (udsRows.isNotEmpty()) {
                return udsRows.mapNotNull { row ->
                    val lotCode = row["wspf_10_plo_lot"] ?: row["lotcode"] ?: return@mapNotNull null
                    LookupOption(code = lotCode, description = row["desc"] ?: lotCode)
                }
            }
        }
        val gridName = if (transactionType.startsWith("I", ignoreCase = true)) "LVIRLOT" else "LVLOT"
        val filters = buildMap {
            if (partCode.isNotBlank()) put("parameter.part_code", partCode)
            if (storeCode.isNotBlank()) put("parameter.store_code", storeCode)
            if (binCode.isNotBlank()) put("parameter.bin_code", binCode)
            if (!lotFilter.isNullOrBlank()) put("lotcode", lotFilter)
        }
        val rows = gridEngine.fetchGenericGrid(
            context = context,
            gridName = gridName,
            cursorPosition = 1,
            rowCount = 200,
            filters = filters,
            gridType = "LOV",
            userFunctionName = "WSJOBS"
        )
        return rows.mapNotNull { row ->
            if (gridName == "LVIRLOT" && requireAvailableQty) {
                val qty = (row["availableqty"] ?: row["qty"] ?: "1").toDoubleOrNull() ?: 1.0
                if (qty <= 0.0) return@mapNotNull null
            }
            val code = row["lotcode"] ?: row["825"] ?: row["2174"] ?: return@mapNotNull null
            val desc = row["description"] ?: row["lotdesc"] ?: row["2175"] ?: code
            LookupOption(code = code, description = desc)
        }
    }

    suspend fun fetchPartUsageLots(
        transactionType: String,
        partCode: String,
        storeCode: String = "",
        binCode: String = "",
        lotFilter: String? = null,
        requireAvailableQty: Boolean = true,
        udsLotGrid: String? = null
    ): List<LookupOption> = fetchPartUsageLots(
        transport.currentContext(),
        transactionType,
        partCode,
        storeCode,
        binCode,
        lotFilter,
        requireAvailableQty,
        udsLotGrid
    )

    suspend fun getNextPartCode(context: InforContext, prefixCode: String): String? =
        gridEngine.getNextAvailableCodeFromGrid(context, prefixCode, "SSPART", "partcode")

    suspend fun getNextPartCode(prefixCode: String): String? =
        getNextPartCode(transport.currentContext(), prefixCode)

    suspend fun fetchPartBoms(
        context: InforContext,
        equipmentCode: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100
    ): List<PartAssociated> {
        val rows = gridEngine.fetchGenericGrid(context, "OSOBJP_BOM", cursorPosition, rowCount, mapOf("equipmentcode" to equipmentCode))
        return rows.map { it.toPartAssociatedDomain(equipmentCode) }
    }

    suspend fun fetchPartBoms(
        equipmentCode: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100
    ): List<PartAssociated> = fetchPartBoms(transport.currentContext(), equipmentCode, cursorPosition, rowCount)
}
