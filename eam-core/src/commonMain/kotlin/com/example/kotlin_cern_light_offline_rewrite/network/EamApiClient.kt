package com.example.kotlin_cern_light_offline_rewrite.network

import com.example.kotlin_cern_light_offline_rewrite.model.AdditionalCost
import com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem
import com.example.kotlin_cern_light_offline_rewrite.model.CustomFieldValue
import com.example.kotlin_cern_light_offline_rewrite.model.EntityComment
import com.example.kotlin_cern_light_offline_rewrite.model.Equipment
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentRevision
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentStructure
import com.example.kotlin_cern_light_offline_rewrite.model.GlobalSearchResult
import com.example.kotlin_cern_light_offline_rewrite.model.LaborBooking
import com.example.kotlin_cern_light_offline_rewrite.model.Location
import com.example.kotlin_cern_light_offline_rewrite.model.MeterReading
import com.example.kotlin_cern_light_offline_rewrite.model.NcrObservation
import com.example.kotlin_cern_light_offline_rewrite.model.NonConformity
import com.example.kotlin_cern_light_offline_rewrite.model.Part
import com.example.kotlin_cern_light_offline_rewrite.model.PartAssociated
import com.example.kotlin_cern_light_offline_rewrite.model.PartLot
import com.example.kotlin_cern_light_offline_rewrite.model.PartUsageEntry
import com.example.kotlin_cern_light_offline_rewrite.model.Position
import com.example.kotlin_cern_light_offline_rewrite.model.EamDocument
import com.example.kotlin_cern_light_offline_rewrite.model.EamDocumentAttachment
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.ScreenPermission
import com.example.kotlin_cern_light_offline_rewrite.model.SystemEntity
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.auth.EamConnectorAuthType
import com.example.kotlin_cern_light_offline_rewrite.auth.UserIdentity
import com.example.kotlin_cern_light_offline_rewrite.network.core.ApiResult
import com.example.kotlin_cern_light_offline_rewrite.network.core.ApiValidationError
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamOidcAuthClient
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamSessionManager
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamSoapTransport
import com.example.kotlin_cern_light_offline_rewrite.network.core.XmlNode
import com.example.kotlin_cern_light_offline_rewrite.network.services.ActivityLaborClient
import com.example.kotlin_cern_light_offline_rewrite.network.services.ChecklistClient
import com.example.kotlin_cern_light_offline_rewrite.network.services.EquipmentClient
import com.example.kotlin_cern_light_offline_rewrite.network.services.GridEngineClient
import com.example.kotlin_cern_light_offline_rewrite.network.services.MaterialClient
import com.example.kotlin_cern_light_offline_rewrite.network.services.DocumentClient
import com.example.kotlin_cern_light_offline_rewrite.network.services.NonconformityClient
import com.example.kotlin_cern_light_offline_rewrite.network.services.WorkOrderClient
import com.example.kotlin_cern_light_offline_rewrite.model.LookupOption
import io.ktor.client.HttpClient
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

// Backward-compatible type aliases for network consumers
typealias ApiResult<T> = com.example.kotlin_cern_light_offline_rewrite.network.core.ApiResult<T>
typealias ApiValidationError = com.example.kotlin_cern_light_offline_rewrite.network.core.ApiValidationError

/**
 * Unified Infor EAM / Datastream SOAP Web Services Facade.
 *
 * Decomposed into modular domain clients:
 * - [transport]: [EamSoapTransport] (HTTP, WS-Security, SessionScenario, AST envelope builder)
 * - [session]: [EamSessionManager] (Login, Logout, Connectivity check)
 * - [workOrders]: [WorkOrderClient] (MP0023-MP0026, MP0038, Watchers)
 * - [equipment]: [EquipmentClient] (MP0301-MP0320, MP3057, MP0356, Structure & Replacement)
 * - [activityLabor]: [ActivityLaborClient] (MP0042 Labor, MP0044 Meters, MP7037 Personnel)
 * - [checklists]: [ChecklistClient] (MP7913, MP7914, MP8000 Follow-up Work Orders)
 * - [material]: [MaterialClient] (MP6218 Parts/Lots, MP0612 BOM, MP0220 Issue/Return, Bins)
 * - [nonconformity]: [NonconformityClient] (MP3397 NCRs, MP3442 Observations)
 * - [grid]: [GridEngineClient] (MP0118 Generic Grid, MP9501 Custom Fields, Comments, LOVs)
 *
 * Preserves 100% backward compatibility for all existing callers and repositories.
 */
@OptIn(ExperimentalEncodingApi::class)
class EamApiClient(
    baseUrl: String = "http://localhost:8085",
    tenant: String = "",
    user: String = "",
    password: String = "",
    organization: String = "",
    sessionId: String? = null
) {
    val transport = EamSoapTransport(
        baseUrl = baseUrl,
        tenant = tenant,
        user = user,
        password = password,
        organization = organization,
        sessionId = sessionId
    )

    var baseUrl: String
        get() = transport.baseUrl
        set(value) { transport.baseUrl = value }

    var tenant: String
        get() = transport.tenant
        set(value) { transport.tenant = value }

    var user: String
        get() = transport.user
        set(value) { transport.user = value }

    var password: String
        get() = transport.password
        set(value) { transport.password = value }

    var organization: String
        get() = transport.organization
        set(value) { transport.organization = value }

    fun hasCredentials(): Boolean = transport.hasCredentials()

    var sessionId: String?
        get() = transport.sessionId
        set(value) { transport.sessionId = value }

    var bearerToken: String?
        get() = transport.bearerToken
        set(value) { transport.bearerToken = value }

    var connectorAuthType: EamConnectorAuthType
        get() = transport.connectorAuthType
        set(value) { transport.connectorAuthType = value }

    var connectorUsername: String?
        get() = transport.connectorUsername
        set(value) { transport.connectorUsername = value }

    var connectorPassword: String?
        get() = transport.connectorPassword
        set(value) { transport.connectorPassword = value }

    var authenticatedIdentity: UserIdentity?
        get() = transport.authenticatedIdentity
        set(value) { transport.authenticatedIdentity = value }

    // Domain sub-clients
    val session = EamSessionManager(transport)
    val oidc = EamOidcAuthClient(transport.httpClient)
    val grid = GridEngineClient(transport)
    val workOrders = WorkOrderClient(transport, grid)
    val material = MaterialClient(transport, grid)
    val equipment = EquipmentClient(transport, grid, material)
    val activityLabor = ActivityLaborClient(transport, grid)
    val checklists = ChecklistClient(transport, grid)
    val nonconformity = NonconformityClient(transport, grid)
    val documents = DocumentClient(transport, grid)

    val httpClient: HttpClient get() = transport.httpClient

    // =========================================================================
    // Core & Session Management
    // =========================================================================

    fun buildSoapEnvelopeNode(
        namespaces: Map<String, String>,
        bodyNode: XmlNode,
        sessionScenario: String? = null
    ): String = transport.buildSoapEnvelopeNode(namespaces, bodyNode, sessionScenario)

    @Deprecated(
        message = "Prefer xmlutil serialization with EamSoapEnvelope."
    )
    fun buildSoapEnvelope(
        namespaces: String,
        bodyXml: String,
        sessionScenario: String? = null
    ): String = transport.buildSoapEnvelope(namespaces, bodyXml, sessionScenario)

    fun buildLoginSoapEnvelope(
        cleanUser: String,
        passwordInput: String,
        cleanOrg: String,
        cleanTenant: String
    ): String = session.buildLoginSoapEnvelope(cleanUser, passwordInput, cleanOrg, cleanTenant)

    suspend fun login(
        username: String,
        passwordInput: String,
        organizationInput: String = "",
        tenantInput: String = "",
        reuseCredentials: Boolean = true
    ): ApiResult<String> = session.login(username, passwordInput, organizationInput, tenantInput, reuseCredentials)

    suspend fun logoutSession() = session.logoutSession()

    suspend fun checkConnectivity(): Boolean = session.checkConnectivity()

    // =========================================================================
    // Work Orders & Sub-Operations
    // =========================================================================

    suspend fun fetchWorkOrders(
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<WorkOrder> = workOrders.fetchWorkOrders(cursorPosition, rowCount, filters)

    suspend fun fetchWorkOrder(code: String): WorkOrder? = workOrders.fetchWorkOrder(code)

    suspend fun fetchWorkOrderDefaults(): WorkOrder? = workOrders.fetchWorkOrderDefaults()

    fun parseValidationErrors(body: String): List<ApiValidationError> = workOrders.parseValidationErrors(body)

    fun buildSyncWorkOrderEnvelope(
        workOrder: WorkOrder,
        resolvedRecordId: Long? = workOrder.recordId,
        resolvedDepartment: String? = workOrder.department,
        resolvedCustomFields: List<CustomFieldValue> = workOrder.customFields,
        resolvedUdfs: Map<String, String> = workOrder.userDefinedFields,
        resolvedFixed: String? = workOrder.fixed
    ): String = workOrders.buildSyncWorkOrderEnvelope(
        workOrder, resolvedRecordId, resolvedDepartment, resolvedCustomFields, resolvedUdfs, resolvedFixed
    )

    suspend fun syncWorkOrder(workOrder: WorkOrder): Boolean = workOrders.syncWorkOrder(workOrder)

    suspend fun addWatcher(woCode: String, userCode: String): Boolean = workOrders.addWatcher(woCode, userCode)

    suspend fun removeWatcher(woCode: String, userCode: String): Boolean = workOrders.removeWatcher(woCode, userCode)

    suspend fun submitAdditionalCost(cost: AdditionalCost): Boolean = workOrders.submitAdditionalCost(cost)

    // =========================================================================
    // Equipment, Hierarchy & Structure
    // =========================================================================

    suspend fun fetchAssetDefaults(): Equipment? = equipment.fetchAssetDefaults()

    suspend fun saveEquipment(eq: Equipment): Boolean = equipment.saveEquipment(eq)

    suspend fun savePosition(pos: Position): Boolean = equipment.savePosition(pos)

    suspend fun saveSystem(sys: SystemEntity): Boolean = equipment.saveSystem(sys)

    suspend fun saveLocation(loc: Location): Boolean = equipment.saveLocation(loc)

    suspend fun saveEquipmentRevision(revision: EquipmentRevision): Boolean = equipment.saveEquipmentRevision(revision)

    suspend fun attachEquipmentStructure(parentCode: String, childCode: String): Boolean =
        equipment.attachEquipmentStructure(parentCode, childCode)

    suspend fun detachEquipmentStructure(parentCode: String, childCode: String): Boolean =
        equipment.detachEquipmentStructure(parentCode, childCode)

    suspend fun fetchEquipmentStructureLinks(
        equipmentCode: String,
        asParent: Boolean = true
    ): List<EquipmentStructure> = equipment.fetchEquipmentStructureLinks(equipmentCode, asParent)

    suspend fun replaceEquipmentStructure(
        oldEquipment: String,
        newEquipment: String,
        mode: String = "Standard",
        oldStatus: String = "D",
        newStatus: String = "I"
    ): Boolean = equipment.replaceEquipmentStructure(oldEquipment, newEquipment, mode, oldStatus, newStatus)

    suspend fun fetchEquipmentGrid(
        gridName: String = "OSOBJA",
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<Equipment> = equipment.fetchEquipmentGrid(gridName, cursorPosition, rowCount, filters)

    suspend fun fetchAssetOnly(code: String): Equipment? = equipment.fetchAssetOnly(code)

    suspend fun fetchPosition(code: String): Position? = equipment.fetchPosition(code)

    suspend fun fetchSystem(code: String): SystemEntity? = equipment.fetchSystem(code)

    suspend fun fetchLocation(code: String): Location? = equipment.fetchLocation(code)

    suspend fun fetchEquipment(code: String, typeHint: String? = null): Equipment? =
        equipment.fetchEquipment(code, typeHint)

    suspend fun fetchPositions(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<Position> =
        equipment.fetchPositions(cursorPosition, rowCount, filters)

    suspend fun fetchSystems(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<SystemEntity> =
        equipment.fetchSystems(cursorPosition, rowCount, filters)

    suspend fun fetchLocations(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<Location> =
        equipment.fetchLocations(cursorPosition, rowCount, filters)

    suspend fun fetchEquipmentRevisions(equipmentCode: String? = null): List<EquipmentRevision> =
        equipment.fetchEquipmentRevisions(equipmentCode)

    suspend fun getNextEquipmentCode(prefixCode: String, type: String = "A"): String? =
        equipment.getNextEquipmentCode(prefixCode, type)

    // =========================================================================
    // Material, Parts, Usage & Store
    // =========================================================================

    suspend fun savePart(context: InforContext, part: Part): Boolean = material.savePart(context, part)

    suspend fun savePart(part: Part): Boolean = savePart(transport.currentContext(), part)

    suspend fun savePartLot(context: InforContext, lot: PartLot): Boolean = material.savePartLot(context, lot)

    suspend fun savePartLot(lot: PartLot): Boolean = savePartLot(transport.currentContext(), lot)

    suspend fun savePartAssociation(context: InforContext, assoc: PartAssociated): Boolean =
        material.savePartAssociation(context, assoc)

    suspend fun savePartAssociation(assoc: PartAssociated): Boolean =
        savePartAssociation(transport.currentContext(), assoc)

    suspend fun submitPartUsage(context: InforContext, usage: PartUsageEntry): Boolean =
        material.submitPartUsage(context, usage)

    suspend fun submitPartUsage(usage: PartUsageEntry): Boolean =
        submitPartUsage(transport.currentContext(), usage)

    suspend fun fetchParts(
        context: InforContext,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<Part> = material.fetchParts(context, cursorPosition, rowCount, filters)

    suspend fun fetchParts(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<Part> =
        fetchParts(transport.currentContext(), cursorPosition, rowCount, filters)

    suspend fun fetchPartLots(
        context: InforContext,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<PartLot> = material.fetchPartLots(context, cursorPosition, rowCount, filters)

    suspend fun fetchPartLots(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<PartLot> =
        fetchPartLots(transport.currentContext(), cursorPosition, rowCount, filters)

    suspend fun fetchPartUsageBins(
        context: InforContext,
        transactionType: String,
        partCode: String,
        storeCode: String,
        binPrefix: String? = null
    ): List<LookupOption> = material.fetchPartUsageBins(context, transactionType, partCode, storeCode, binPrefix)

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
    ): List<LookupOption> = material.fetchPartUsageLots(context, transactionType, partCode, storeCode, binCode, lotFilter, requireAvailableQty, udsLotGrid)

    suspend fun fetchPartUsageLots(
        transactionType: String,
        partCode: String,
        storeCode: String = "",
        binCode: String = "",
        lotFilter: String? = null,
        requireAvailableQty: Boolean = true,
        udsLotGrid: String? = null
    ): List<LookupOption> = fetchPartUsageLots(transport.currentContext(), transactionType, partCode, storeCode, binCode, lotFilter, requireAvailableQty, udsLotGrid)

    suspend fun getNextPartCode(context: InforContext, prefixCode: String): String? =
        material.getNextPartCode(context, prefixCode)

    suspend fun getNextPartCode(prefixCode: String): String? =
        getNextPartCode(transport.currentContext(), prefixCode)

    // =========================================================================
    // Labor, Meters & Personnel
    // =========================================================================

    suspend fun submitLabor(booking: LaborBooking): Boolean = activityLabor.submitLabor(booking)

    suspend fun submitMeterReading(reading: MeterReading): Boolean = activityLabor.submitMeterReading(reading)

    suspend fun fetchEmployees(
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<Map<String, String>> = activityLabor.fetchEmployees(cursorPosition, rowCount, filters)

    // =========================================================================
    // Checklists & Non-Conformities
    // =========================================================================

    suspend fun submitChecklist(woCode: String, actCode: String, checklist: ChecklistItem): Boolean =
        checklists.submitChecklist(woCode, actCode, checklist)

    suspend fun syncChecklist(woCode: String, checklist: ChecklistItem): Boolean =
        submitChecklist(woCode, "10", checklist)

    suspend fun fetchChecklists(woCode: String, actCode: String = "10"): List<ChecklistItem> =
        checklists.fetchChecklists(woCode, actCode)

    suspend fun createFollowUpWorkOrder(
        woCode: String,
        actCode: String,
        checklistSequence: Int,
        description: String = ""
    ): Boolean = checklists.createFollowUpWorkOrder(woCode, actCode, checklistSequence, description)

    suspend fun saveNcr(ncr: NonConformity): Boolean = nonconformity.saveNcr(ncr)

    suspend fun saveNcrObservation(obs: NcrObservation): Boolean = nonconformity.saveNcrObservation(obs)

    suspend fun fetchNcrs(cursorPosition: Int = 1, rowCount: Int = 100, filters: Map<String, String> = emptyMap()): List<NonConformity> =
        nonconformity.fetchNcrs(cursorPosition, rowCount, filters)

    suspend fun fetchNcrObservations(ncrCode: String): List<NcrObservation> =
        nonconformity.fetchNcrObservations(ncrCode)

    // =========================================================================
    // Grid Engine, Search, LOVs, Comments & Screen Permissions
    // =========================================================================

    fun buildGridRequestSoapEnvelope(
        context: InforContext,
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LIST",
        userFunctionName: String? = null
    ): String = grid.buildGridRequestSoapEnvelope(context, gridName, cursorPosition, rowCount, filters, gridType, userFunctionName)

    fun buildGridRequestSoapEnvelope(
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LIST",
        userFunctionName: String? = null
    ): String = buildGridRequestSoapEnvelope(transport.currentContext(), gridName, cursorPosition, rowCount, filters, gridType, userFunctionName)

    suspend fun fetchGenericGrid(
        context: InforContext,
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LIST",
        userFunctionName: String? = null
    ): List<Map<String, String>> = grid.fetchGenericGrid(context, gridName, cursorPosition, rowCount, filters, gridType, userFunctionName)

    suspend fun fetchGenericGrid(
        gridName: String,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap(),
        gridType: String = "LIST",
        userFunctionName: String? = null
    ): List<Map<String, String>> = fetchGenericGrid(transport.currentContext(), gridName, cursorPosition, rowCount, filters, gridType, userFunctionName)

    fun parseSoapGridXml(xml: String): List<Map<String, String>> = grid.parseSoapGridXml(xml)

    suspend fun fetchLov(
        context: InforContext,
        lovGridName: String,
        extraParams: Map<String, String> = emptyMap(),
        userFunctionName: String? = null,
        codeField: String? = null,
        descField: String? = null,
        extraField: String? = null
    ): List<LookupOption> = grid.fetchLov(
        context = context,
        lovGridName = lovGridName,
        extraParams = extraParams,
        userFunctionName = userFunctionName,
        codeField = codeField,
        descField = descField,
        extraField = extraField
    )

    suspend fun fetchLov(
        lovGridName: String,
        extraParams: Map<String, String> = emptyMap(),
        userFunctionName: String? = null,
        codeField: String? = null,
        descField: String? = null,
        extraField: String? = null
    ): List<LookupOption> = fetchLov(
        transport.currentContext(),
        lovGridName,
        extraParams,
        userFunctionName,
        codeField,
        descField,
        extraField
    )

    suspend fun fetchCustomFields(context: InforContext, entity: String, classCode: String): List<CustomFieldValue> =
        grid.fetchCustomFields(context, entity, classCode)

    suspend fun fetchCustomFields(entity: String, classCode: String): List<CustomFieldValue> =
        fetchCustomFields(transport.currentContext(), entity, classCode)

    suspend fun getNextAvailableCodeFromGrid(
        context: InforContext,
        prefixCode: String,
        gridName: String,
        codeField: String
    ): String? = grid.getNextAvailableCodeFromGrid(context, prefixCode, gridName, codeField)

    suspend fun getNextAvailableCodeFromGrid(
        prefixCode: String,
        gridName: String,
        codeField: String
    ): String? = getNextAvailableCodeFromGrid(transport.currentContext(), prefixCode, gridName, codeField)

    suspend fun searchMultiGridOnline(
        context: InforContext,
        keyword: String,
        entityTypes: List<String> = listOf("JOB", "A", "P", "S", "L", "PART"),
        rowCount: Int = 10
    ): List<GlobalSearchResult> = grid.searchMultiGridOnline(context, keyword, entityTypes, rowCount)

    suspend fun searchMultiGridOnline(
        keyword: String,
        entityTypes: List<String> = listOf("JOB", "A", "P", "S", "L", "PART"),
        rowCount: Int = 10
    ): List<GlobalSearchResult> = searchMultiGridOnline(transport.currentContext(), keyword, entityTypes, rowCount)

    suspend fun searchSingleResultOnline(context: InforContext, keyword: String): GlobalSearchResult? =
        grid.searchSingleResultOnline(context, keyword)

    suspend fun searchSingleResultOnline(keyword: String): GlobalSearchResult? =
        searchSingleResultOnline(transport.currentContext(), keyword)

    suspend fun fetchUserScreenPermissions(context: InforContext, userGroup: String): Map<String, ScreenPermission> =
        grid.fetchUserScreenPermissions(context, userGroup)

    suspend fun fetchUserScreenPermissions(userGroup: String): Map<String, ScreenPermission> =
        fetchUserScreenPermissions(transport.currentContext(), userGroup)

    fun normalizeEamXpath(xpath: String?): String? = grid.normalizeEamXpath(xpath)

    suspend fun addCommentSoap(context: InforContext, comment: EntityComment): Boolean =
        grid.addCommentSoap(context, comment)

    suspend fun addCommentSoap(comment: EntityComment): Boolean =
        addCommentSoap(transport.currentContext(), comment)

    suspend fun fetchCommentsSoap(context: InforContext, entityType: String, entityCode: String): String? =
        grid.fetchCommentsSoap(context, entityType, entityCode)

    suspend fun fetchCommentsSoap(entityType: String, entityCode: String): String? =
        fetchCommentsSoap(transport.currentContext(), entityType, entityCode)

    // Mappers & parsing utilities
    fun mapSoapXmlToWorkOrder(xml: String, fallbackCode: String): WorkOrder =
        workOrders.mapSoapXmlToWorkOrder(xml, fallbackCode)

    fun mapSoapXmlToEquipment(xml: String, fallbackCode: String, defaultType: String = "A"): Equipment =
        equipment.mapSoapXmlToEquipment(xml, fallbackCode, defaultType)

    fun extractRootRecordId(xml: String, vararg elementNames: String): Long? =
        grid.extractRootRecordId(xml, *elementNames)

    fun parseCustomFieldsXml(xml: String): List<CustomFieldValue> =
        grid.parseCustomFieldsXml(xml)

    // =========================================================================
    // 100% Pure Infor EAM SOAP Documents & Attachments (MP6001, MP0112, MP6281, MP6282, BSDOCP)
    // =========================================================================

    suspend fun uploadDocument(
        context: InforContext,
        entityType: String,
        entityCode: String,
        documentCode: String,
        description: String,
        fileName: String,
        fileContentBase64: String
    ): Boolean {
        val bytes = try {
            Base64.decode(fileContentBase64)
        } catch (_: Exception) {
            fileContentBase64.encodeToByteArray()
        }
        return documents.uploadDocumentFull(
            context = context,
            entityType = entityType,
            entityCode = entityCode,
            documentCode = documentCode,
            description = description,
            fileName = fileName,
            fileBytes = bytes
        )
    }

    suspend fun uploadDocument(
        entityType: String,
        entityCode: String,
        documentCode: String,
        description: String,
        fileName: String,
        fileContentBase64: String
    ): Boolean = uploadDocument(
        transport.currentContext(),
        entityType,
        entityCode,
        documentCode,
        description,
        fileName,
        fileContentBase64
    )

    suspend fun fetchEntityDocuments(context: InforContext, entityPath: String, entityCode: String): List<EamDocument> {
        val rentity = when (entityPath.trim().lowercase()) {
            "equipment", "asset", "obj" -> "OBJ"
            "parts", "part", "par" -> "PART"
            else -> "EVNT"
        }
        return documents.fetchAttachedDocuments(context, rentity, entityCode)
    }

    suspend fun fetchEntityDocuments(entityPath: String, entityCode: String): List<EamDocument> =
        fetchEntityDocuments(transport.currentContext(), entityPath, entityCode)

    suspend fun fetchDocumentAttachment(context: InforContext, documentCode: String): EamDocumentAttachment? =
        documents.downloadAttachment(context, documentCode)

    suspend fun fetchDocumentAttachment(documentCode: String): EamDocumentAttachment? =
        fetchDocumentAttachment(transport.currentContext(), documentCode)

    fun parseUserDefinedFieldsXml(xml: String): Map<String, String> =
        grid.parseUserDefinedFieldsXml(xml)
}
