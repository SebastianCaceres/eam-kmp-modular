package com.example.kotlin_cern_light_offline_rewrite.network.services

import com.example.kotlin_cern_light_offline_rewrite.model.AdditionalCost
import com.example.kotlin_cern_light_offline_rewrite.model.CustomFieldValue
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.parseWorkOrderSoapXml
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toGetWorkOrderDefaultRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toGetWorkOrderRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toSyncActivityRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toAddWorkOrderRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toSyncWorkOrderRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toWorkOrderDomain
import com.example.kotlin_cern_light_offline_rewrite.network.core.ApiValidationError
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamSoapTransport
import com.example.kotlin_cern_light_offline_rewrite.network.core.XmlNode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Client for Infor EAM Work Order operations:
 * - Search / List Work Orders via Grid Engine (WSJOBS)
 * - Fetch Work Order (MP0024_GetWorkOrder_001)
 * - Fetch Work Order Defaults (MP0026_GetWorkOrderDefault_001)
 * - Create / Sync Work Order (MP0025_SyncWorkOrder_001)
 * - Watcher Management (MP0025_SyncWorkOrder_001)
 * - Additional Costs (MP0038_SyncActivity_001)
 */
class WorkOrderClient(
    val transport: EamSoapTransport,
    val gridEngine: GridEngineClient = GridEngineClient(transport)
) {
    private val jsonConfig = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun fetchWorkOrders(
        context: InforContext,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<WorkOrder> {
        val defaultOrg = context.tenant.orEmpty()
        return try {
            gridEngine.fetchGenericGrid("WSJOBS", cursorPosition, rowCount, filters)
                .map { it.toWorkOrderDomain(defaultOrg) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchWorkOrders(
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<WorkOrder> = fetchWorkOrders(transport.currentContext(), cursorPosition, rowCount, filters)

    suspend fun fetchWorkOrder(context: InforContext, code: String): WorkOrder? {
        val req = toGetWorkOrderRequest(context, code)
        val envelope = transport.buildSoapEnvelope(context, req)
        val xml = transport.postSoap(
            context = context,
            soapAction = "MP0024_GetWorkOrder_001",
            xmlBody = envelope
        ) ?: return null
        return parseWorkOrderSoapXml(xml, fallbackCode = code, defaultOrg = context.tenant.orEmpty(), gridEngine = gridEngine)
    }

    suspend fun fetchWorkOrder(code: String): WorkOrder? =
        fetchWorkOrder(transport.currentContext(), code)

    suspend fun fetchWorkOrderDefaults(context: InforContext): WorkOrder? {
        val req = toGetWorkOrderDefaultRequest(context)
        val envelope = transport.buildSoapEnvelope(context, req)
        val xml = transport.postSoap(
            context = context,
            soapAction = "MP0026_GetWorkOrderDefault_001",
            xmlBody = envelope
        ) ?: return null
        return parseWorkOrderSoapXml(xml, fallbackCode = "0", defaultOrg = context.tenant.orEmpty(), gridEngine = gridEngine)
    }

    suspend fun fetchWorkOrderDefaults(): WorkOrder? =
        fetchWorkOrderDefaults(transport.currentContext())

    fun parseValidationErrors(body: String): List<ApiValidationError> {
        val trimmed = body.trim()
        if (trimmed.contains("<")) {
            val roots = XmlNode.parseAll(trimmed)
            val faultStr = roots.firstNotNullOfOrNull { it.findText("faultstring", "Message", "ERRORMESSAGE") }
            if (!faultStr.isNullOrBlank()) {
                val faultCode = roots.firstNotNullOfOrNull { it.findText("faultcode") } ?: ""
                val elemId = roots.firstNotNullOfOrNull { it.findText("elementId", "FIELDNAME") } ?: ""
                return listOf(ApiValidationError(elementId = elemId, ddFieldName = faultCode, message = faultStr))
            }
        }
        return try {
            val el = jsonConfig.parseToJsonElement(body).jsonObject
            val errorArray = el["ErrorAlert"]?.jsonArray ?: el["errors"]?.jsonArray
            errorArray?.mapNotNull { item ->
                val obj = item.jsonObject
                val msg = obj["Message"]?.jsonPrimitive?.content
                    ?: obj["message"]?.jsonPrimitive?.content
                    ?: "Validation error"
                val elemId = obj["elementId"]?.jsonPrimitive?.content ?: ""
                val ddField = obj["ddFieldName"]?.jsonPrimitive?.content ?: ""
                ApiValidationError(elementId = elemId, ddFieldName = ddField, message = msg)
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun buildAddWorkOrderEnvelope(
        context: InforContext,
        workOrder: WorkOrder,
        resolvedRecordId: Long? = workOrder.recordId,
        resolvedDepartment: String? = workOrder.department,
        resolvedCustomFields: List<CustomFieldValue> = workOrder.customFields,
        resolvedUdfs: Map<String, String> = workOrder.userDefinedFields,
        resolvedFixed: String? = workOrder.fixed
    ): String {
        val addReq = workOrder.toAddWorkOrderRequest(
            context = context,
            resolvedRecordId = resolvedRecordId,
            resolvedDepartment = resolvedDepartment,
            resolvedCustomFields = resolvedCustomFields,
            resolvedUdfs = resolvedUdfs,
            resolvedFixed = resolvedFixed
        )
        return transport.buildSoapEnvelope(context, addReq)
    }

    fun buildSyncWorkOrderEnvelope(
        context: InforContext,
        workOrder: WorkOrder,
        resolvedRecordId: Long? = workOrder.recordId,
        resolvedDepartment: String? = workOrder.department,
        resolvedCustomFields: List<CustomFieldValue> = workOrder.customFields,
        resolvedUdfs: Map<String, String> = workOrder.userDefinedFields,
        resolvedFixed: String? = workOrder.fixed
    ): String {
        val syncReq = workOrder.toSyncWorkOrderRequest(
            context = context,
            resolvedRecordId = resolvedRecordId,
            resolvedDepartment = resolvedDepartment,
            resolvedCustomFields = resolvedCustomFields,
            resolvedUdfs = resolvedUdfs,
            resolvedFixed = resolvedFixed
        )
        return transport.buildSoapEnvelope(context, syncReq)
    }

    fun buildSyncWorkOrderEnvelope(
        workOrder: WorkOrder,
        resolvedRecordId: Long? = workOrder.recordId,
        resolvedDepartment: String? = workOrder.department,
        resolvedCustomFields: List<CustomFieldValue> = workOrder.customFields,
        resolvedUdfs: Map<String, String> = workOrder.userDefinedFields,
        resolvedFixed: String? = workOrder.fixed
    ): String = buildSyncWorkOrderEnvelope(
        transport.currentContext(),
        workOrder,
        resolvedRecordId,
        resolvedDepartment,
        resolvedCustomFields,
        resolvedUdfs,
        resolvedFixed
    )

    suspend fun syncWorkOrder(context: InforContext, workOrder: WorkOrder): Boolean {
        val isBlankOrZero = workOrder.code.isBlank() || workOrder.code == "0"
        val existing = if (!isBlankOrZero && workOrder.recordId == null) fetchWorkOrder(context, workOrder.code) else null
        val isNew = isBlankOrZero || (workOrder.recordId == null && existing == null)
        val defaults = if ((workOrder.department.isNullOrBlank() && existing?.department.isNullOrBlank()) ||
            (workOrder.fixed.isNullOrBlank() && existing?.fixed.isNullOrBlank())) {
            fetchWorkOrderDefaults(context)
        } else null
        val resolvedDepartment = workOrder.department?.takeIf { it.isNotBlank() }
            ?: existing?.department?.takeIf { it.isNotBlank() }
            ?: defaults?.department
            ?: "MAINT"
        val resolvedFixed = workOrder.fixed?.takeIf { it.isNotBlank() }
            ?: existing?.fixed?.takeIf { it.isNotBlank() }
            ?: defaults?.fixed
            ?: "V"
        return if (isNew) {
            val envelope = buildAddWorkOrderEnvelope(
                context = context,
                workOrder = workOrder,
                resolvedRecordId = workOrder.recordId ?: existing?.recordId,
                resolvedDepartment = resolvedDepartment,
                resolvedCustomFields = workOrder.customFields.ifEmpty { existing?.customFields.orEmpty() },
                resolvedUdfs = workOrder.userDefinedFields.ifEmpty { existing?.userDefinedFields.orEmpty() },
                resolvedFixed = resolvedFixed
            )
            transport.postSoap(context, "MP0023_AddWorkOrder_001", envelope) != null
        } else {
            val envelope = buildSyncWorkOrderEnvelope(
                context = context,
                workOrder = workOrder,
                resolvedRecordId = workOrder.recordId ?: existing?.recordId,
                resolvedDepartment = resolvedDepartment,
                resolvedCustomFields = workOrder.customFields.ifEmpty { existing?.customFields.orEmpty() },
                resolvedUdfs = workOrder.userDefinedFields.ifEmpty { existing?.userDefinedFields.orEmpty() },
                resolvedFixed = resolvedFixed
            )
            transport.postSoap(context, "MP0025_SyncWorkOrder_001", envelope) != null
        }
    }

    suspend fun syncWorkOrder(workOrder: WorkOrder): Boolean =
        syncWorkOrder(transport.currentContext(), workOrder)

    fun buildWatcherSyncEnvelope(
        context: InforContext,
        woCode: String,
        userCode: String,
        existing: WorkOrder?,
        remove: Boolean
    ): String {
        // BLOCKER (generated-sources conformance): the canonical WorkOrder_001 entity
        // (both inforEAMwsGen_Reduced and the full archive) declares no WATCHER /
        // REMOVEWATCHER elements, so the generated
        // net.datastream.schemas.mp_entities.workorder_001.kt.WorkOrder cannot carry the
        // watcher payload the previous handwritten dsf:WATCHER / dsf:REMOVEWATCHER
        // request expressed. Loud failure instead of a hidden workaround.
        error(
            "BLOCKER: WATCHER/REMOVEWATCHER sync for work order '$woCode' (user '$userCode', remove=$remove) " +
                "cannot be expressed with generated types: WorkOrder_001.xsd has no WATCHER elements."
        )
    }

    fun buildWatcherSyncEnvelope(
        woCode: String,
        userCode: String,
        existing: WorkOrder?,
        remove: Boolean
    ): String = buildWatcherSyncEnvelope(transport.currentContext(), woCode, userCode, existing, remove)

    suspend fun addWatcher(context: InforContext, woCode: String, userCode: String): Boolean {
        val existing = fetchWorkOrder(context, woCode)
        return transport.postSoap(
            "MP0025_SyncWorkOrder_001",
            buildWatcherSyncEnvelope(context, woCode, userCode, existing, remove = false)
        ) != null
    }

    suspend fun addWatcher(woCode: String, userCode: String): Boolean =
        addWatcher(transport.currentContext(), woCode, userCode)

    suspend fun removeWatcher(context: InforContext, woCode: String, userCode: String): Boolean {
        val existing = fetchWorkOrder(context, woCode)
        return transport.postSoap(
            "MP0025_SyncWorkOrder_001",
            buildWatcherSyncEnvelope(context, woCode, userCode, existing, remove = true)
        ) != null
    }

    suspend fun removeWatcher(woCode: String, userCode: String): Boolean =
        removeWatcher(transport.currentContext(), woCode, userCode)

    suspend fun submitAdditionalCost(context: InforContext, cost: AdditionalCost): Boolean {
        val req = cost.toSyncActivityRequest(context)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoapSuccess(
            soapAction = "MP0038_SyncActivity_001",
            xmlBody = envelope
        )
    }

    suspend fun submitAdditionalCost(cost: AdditionalCost): Boolean =
        submitAdditionalCost(transport.currentContext(), cost)

    fun mapGridFieldMapToWorkOrder(map: Map<String, String>): WorkOrder =
        map.toWorkOrderDomain(defaultOrg = transport.tenant)

    fun mapSoapXmlToWorkOrder(xml: String, fallbackCode: String): WorkOrder =
        parseWorkOrderSoapXml(xml, fallbackCode = fallbackCode, defaultOrg = transport.tenant, gridEngine = gridEngine)
}
