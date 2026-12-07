package com.example.kotlin_cern_light_offline_rewrite.repository

import com.example.kotlin_cern_light_offline_rewrite.auth.CredentialStore
import com.example.kotlin_cern_light_offline_rewrite.auth.KtorOidcProviderClient
import com.example.kotlin_cern_light_offline_rewrite.auth.OfflineAuthService
import com.example.kotlin_cern_light_offline_rewrite.auth.OidcProviderClient
import com.example.kotlin_cern_light_offline_rewrite.auth.PlatformSecureCredentialStore
import com.example.kotlin_cern_light_offline_rewrite.auth.SignOutResult
import com.example.kotlin_cern_light_offline_rewrite.auth.UserIdentity
import com.example.kotlin_cern_light_offline_rewrite.model.Activity
import com.example.kotlin_cern_light_offline_rewrite.model.AdditionalCost
import com.example.kotlin_cern_light_offline_rewrite.model.EamDocument
import com.example.kotlin_cern_light_offline_rewrite.model.EamDocumentAttachment
import com.example.kotlin_cern_light_offline_rewrite.model.EntityComment
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import com.example.kotlin_cern_light_offline_rewrite.model.Equipment
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentRevision
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentStructure
import com.example.kotlin_cern_light_offline_rewrite.model.GlobalSearchResult
import com.example.kotlin_cern_light_offline_rewrite.model.LaborBooking
import com.example.kotlin_cern_light_offline_rewrite.model.Location
import com.example.kotlin_cern_light_offline_rewrite.model.MeterReading
import com.example.kotlin_cern_light_offline_rewrite.model.MutationType
import com.example.kotlin_cern_light_offline_rewrite.model.NcrObservation
import com.example.kotlin_cern_light_offline_rewrite.model.NonConformity
import com.example.kotlin_cern_light_offline_rewrite.model.OutboxMutation
import com.example.kotlin_cern_light_offline_rewrite.model.Part
import com.example.kotlin_cern_light_offline_rewrite.model.PartAssociated
import com.example.kotlin_cern_light_offline_rewrite.model.PartLot
import com.example.kotlin_cern_light_offline_rewrite.model.PartUsageEntry
import com.example.kotlin_cern_light_offline_rewrite.model.Position
import com.example.kotlin_cern_light_offline_rewrite.model.ScreenPermission
import com.example.kotlin_cern_light_offline_rewrite.model.SyncLogEntry
import com.example.kotlin_cern_light_offline_rewrite.model.SystemEntity
import com.example.kotlin_cern_light_offline_rewrite.model.Watcher
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrderComment
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrderTab
import com.example.kotlin_cern_light_offline_rewrite.network.ApiResult
import com.example.kotlin_cern_light_offline_rewrite.network.EamApiClient
import com.example.kotlin_cern_light_offline_rewrite.storage.LookupProvider
import com.example.kotlin_cern_light_offline_rewrite.storage.OfflineStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WorkOrderRepository(
    val storage: OfflineStorage = OfflineStorage(),
    val apiClient: EamApiClient = EamApiClient(),
    val scope: CoroutineScope = CoroutineScope(Dispatchers.Default),
    val credentialStore: CredentialStore = PlatformSecureCredentialStore(),
    val oidcProviderClient: OidcProviderClient = KtorOidcProviderClient(apiClient.httpClient)
) {
    val syncManager = SyncManager(storage, apiClient, scope)
    val precacheManager = OfflinePrecacheManager(storage, apiClient, scope)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var directSessionActive: Boolean = false

    val authService: OfflineAuthService = OfflineAuthService(
        store = credentialStore,
        oidcClient = oidcProviderClient,
        onlinePasswordAuthenticator = { username, password, connector ->
            apiClient.baseUrl = connector.ewsBaseUrl.trim().trimEnd('/')
            val loginRes = apiClient.login(
                username = username,
                passwordInput = password,
                organizationInput = connector.organization,
                tenantInput = connector.tenant,
                reuseCredentials = false
            )
            if (loginRes.isSuccess) {
                val normUser = username.trim().uppercase()
                ApiResult(
                    isSuccess = true,
                    data = UserIdentity(
                        oid = "eam-${normUser.lowercase()}",
                        preferredUsername = normUser,
                        username = normUser,
                        name = normUser,
                        employeeId = "EMP-$normUser",
                        organization = connector.organization.ifBlank { "*" },
                        tenant = connector.tenant.ifBlank { "PLANT_01" }
                    )
                )
            } else {
                ApiResult(isSuccess = false, rawError = loginRes.rawError ?: "Authentication failed.")
            }
        },
        onlineSessionValidator = { _, connector ->
            apiClient.baseUrl = connector.ewsBaseUrl.trim().trimEnd('/')
            if (apiClient.checkConnectivity()) ApiResult(isSuccess = true, data = Unit)
            else ApiResult(isSuccess = false, rawError = "EAM server unreachable.")
        },
        offlineStoragePurger = {
            storage.purgeUserSessionData()
        },
        onSessionUpdated = { session, accessToken ->
            storage.bindAuthenticatedUser(session?.identity, session?.authMode)
            val connectorCfg = credentialStore.loadAppSettings()?.connector
            val connSecret = credentialStore.loadConnectorSecret()
            apiClient.authenticatedIdentity = session?.identity
            apiClient.bearerToken = accessToken
            apiClient.password = ""
            if (session != null) {
                apiClient.user = session.identity.username.ifBlank { apiClient.user }
                apiClient.organization = session.identity.organization
                apiClient.tenant = session.identity.tenant
            }
            if (connectorCfg != null) {
                apiClient.baseUrl = connectorCfg.ewsBaseUrl.trim().trimEnd('/')
                apiClient.connectorAuthType = connectorCfg.connectorAuthType
                apiClient.connectorUsername = connectorCfg.connectorUsername.takeIf { it.isNotBlank() }
                apiClient.connectorPassword = connSecret?.takeIf { it.isNotBlank() }
            }
        }
    )

    init {
        syncManager.beforeSyncAuthCheck = {
            if (directSessionActive && apiClient.hasCredentials()) {
                com.example.kotlin_cern_light_offline_rewrite.auth.SyncAuthReady.Ready(
                    accessToken = apiClient.bearerToken,
                    identity = apiClient.authenticatedIdentity ?: UserIdentity(
                        oid = "eam-${apiClient.user.lowercase()}",
                        preferredUsername = apiClient.user,
                        username = apiClient.user,
                        name = apiClient.user,
                        employeeId = "EMP-${apiClient.user}",
                        organization = apiClient.organization,
                        tenant = apiClient.tenant
                    ),
                    eamSessionId = apiClient.sessionId
                )
            } else {
                authService.ensureReadyForSync(
                    isOnline = storage.isOnline.value,
                    pendingMutationCount = storage.getPendingMutations().size
                )
            }
        }
    }

    val workOrders: StateFlow<Map<String, WorkOrder>> = storage.workOrders
    val equipmentMap: StateFlow<Map<String, Equipment>> = storage.equipmentMap
    val positions: StateFlow<Map<String, Position>> = storage.positions
    val systems: StateFlow<Map<String, SystemEntity>> = storage.systems
    val locations: StateFlow<Map<String, Location>> = storage.locations
    val ncrs: StateFlow<Map<String, NonConformity>> = storage.ncrs
    val parts: StateFlow<Map<String, Part>> = storage.parts
    val partLots: StateFlow<Map<String, PartLot>> = storage.partLots
    val entityComments: StateFlow<List<EntityComment>> = storage.entityComments
    val equipmentRevisions: StateFlow<Map<String, EquipmentRevision>> = storage.equipmentRevisions
    val equipmentStructures: StateFlow<List<EquipmentStructure>> = storage.equipmentStructures
    val documents = storage.documents
    val documentAttachments = storage.documentAttachments
    val elementHierarchy = storage.elementHierarchy
    val outbox: StateFlow<List<OutboxMutation>> = storage.outbox
    val syncLogs: StateFlow<List<SyncLogEntry>> = storage.syncLogs
    val isOnline: StateFlow<Boolean> = storage.isOnline
    val isSyncing: StateFlow<Boolean> = storage.isSyncing

    init {
        if (apiClient.hasCredentials()) {
            syncManager.startPeriodicSync()
        }
    }

    fun getWorkOrder(code: String): WorkOrder? = storage.getWorkOrder(code)

    suspend fun getOrFetchWorkOrder(code: String): WorkOrder? {
        val cached = storage.getWorkOrder(code)
        if (cached != null && cached.activities.isNotEmpty()) return cached
        if (storage.isOnline.value) {
            val full = fetchWorkOrderDetails(code)
            if (full != null) return full
        }
        return cached
    }

    suspend fun fetchWorkOrderDetails(code: String): WorkOrder? {
        val currentWo = storage.getWorkOrder(code)
        if (!storage.isOnline.value) return currentWo

        val remoteWo = apiClient.fetchWorkOrder(code) ?: currentWo ?: return null
        val checklists = try {
            apiClient.checklists.fetchChecklists(code, "10")
        } catch (_: Exception) {
            emptyList()
        }

        val activities = if (checklists.isNotEmpty()) {
            val existingActs = currentWo?.activities?.ifEmpty { remoteWo.activities } ?: remoteWo.activities
            if (existingActs.isNotEmpty()) {
                existingActs.map { act ->
                    if (act.activityCode == "10" || existingActs.size == 1) {
                        act.copy(checklists = checklists)
                    } else act
                }
            } else {
                listOf(
                    Activity(
                        activityCode = "10",
                        description = "Maintenance & Inspection",
                        trade = remoteWo.woClass ?: "MECH",
                        checklists = checklists
                    )
                )
            }
        } else {
            val existingActs = currentWo?.activities?.ifEmpty { remoteWo.activities } ?: remoteWo.activities
            if (existingActs.isNotEmpty()) {
                existingActs
            } else {
                listOf(
                    Activity(
                        activityCode = "10",
                        description = "Maintenance & Inspection",
                        trade = remoteWo.woClass ?: "MECH",
                        checklists = emptyList()
                    )
                )
            }
        }

        val customFields = if (remoteWo.customFields.isNotEmpty()) {
            remoteWo.customFields
        } else if (!remoteWo.woClass.isNullOrBlank()) {
            try {
                apiClient.grid.fetchCustomFields("EVNT", remoteWo.woClass!!)
            } catch (_: Exception) {
                currentWo?.customFields.orEmpty()
            }
        } else {
            currentWo?.customFields.orEmpty()
        }

        val fetchedComments: List<WorkOrderComment> = try {
            val xml = apiClient.grid.fetchCommentsSoap("EVNT", code)
            if (xml != null) {
                val nodes = com.example.kotlin_cern_light_offline_rewrite.network.core.XmlNode.parseAll(xml)
                nodes.flatMap { root ->
                    root.findAll("COMMENT").mapIndexed { idx, cNode ->
                        val text = cNode.findText("TEXT") ?: cNode.text.orEmpty()
                        val user = cNode.findText("ENTEREDBY") ?: cNode.findText("USER") ?: "ADMIN"
                        val date = cNode.findText("CREATIONDATE") ?: cNode.findText("DATE") ?: "2026-11-20"
                        WorkOrderComment(line = idx + 1, text = text, user = user, date = date)
                    }
                }
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val comments = if (fetchedComments.isNotEmpty()) {
            fetchedComments
        } else {
            currentWo?.comments?.ifEmpty { remoteWo.comments } ?: remoteWo.comments
        }

        val completeWo = remoteWo.copy(
            activities = activities,
            customFields = customFields,
            comments = comments,
            additionalCosts = currentWo?.additionalCosts?.ifEmpty { remoteWo.additionalCosts } ?: remoteWo.additionalCosts,
            partUsages = currentWo?.partUsages?.ifEmpty { remoteWo.partUsages } ?: remoteWo.partUsages,
            watchers = currentWo?.watchers?.ifEmpty { remoteWo.watchers } ?: remoteWo.watchers
        )

        storage.putWorkOrder(completeWo, recordMutation = false)
        return completeWo
    }

    fun updateServerUrl(serverUrl: String) {
        val clean = serverUrl.trim().trimEnd('/')
        apiClient.baseUrl = clean
    }

    fun getEquipment(code: String): Equipment? = storage.getEquipment(code)

    suspend fun getOrFetchEquipment(code: String): Equipment? {
        val cached = storage.getEquipment(code)
        if (cached != null) return cached
        if (storage.isOnline.value) {
            val remote = apiClient.fetchEquipment(code)
            if (remote != null) {
                storage.putEquipment(remote, recordMutation = false)
                return remote
            }
        }
        return null
    }

    fun filterWorkOrders(tab: WorkOrderTab, query: String = ""): List<WorkOrder> {
        val all = storage.workOrders.value.values.toList()
        val byTab = when (tab) {
            WorkOrderTab.ALL -> all
            WorkOrderTab.LATE -> all.filter { it.status == "R" && (it.priority == "URGENT" || it.priority == "HIGH" || it.priority == "H") }
            WorkOrderTab.TODAY -> all.filter { it.status != "C" }
            WorkOrderTab.WEEK -> all
        }
        if (query.isBlank()) return byTab

        val q = query.trim().lowercase()
        return byTab.filter {
            it.code.lowercase().contains(q) ||
            it.description.lowercase().contains(q) ||
            (it.equipmentCode?.lowercase()?.contains(q) ?: false) ||
            (it.equipmentDesc?.lowercase()?.contains(q) ?: false) ||
            it.status.lowercase().contains(q)
        }
    }

    fun getNextSequence(entityType: String): String = storage.getNextSequence(entityType)

    fun isCodePrefix(code: String): Boolean = storage.isCodePrefix(code)

    suspend fun resolveNextCode(prefixOrCode: String, entityType: String): String {
        if (!isCodePrefix(prefixOrCode)) return prefixOrCode
        if (storage.isOnline.value) {
            val gridAndField = when (entityType.lowercase()) {
                "parts", "part" -> "SSPART" to "partcode"
                "positions", "position", "p" -> "OSOBJP" to "equipmentno"
                "systems", "system", "s" -> "OSOBJS" to "equipmentno"
                "locations", "location", "l" -> "OSOBJL" to "equipmentno"
                else -> "OSOBJA" to "equipmentno"
            }
            apiClient.getNextAvailableCodeFromGrid(prefixOrCode, gridAndField.first, gridAndField.second)
                ?.let { return it }
        }
        return storage.resolveCodeOrNextPrefix(prefixOrCode, entityType)
    }

    fun initPartUsageDefault(woCode: String): PartUsageEntry = storage.initPartUsageDefault(woCode)

    fun resolveUserScreenCode(
        functionCode: String,
        screen: String,
        currentScreen: String?,
        requestScreen: String?,
        udfScreens: Map<String, String?>,
        permissions: Map<String, ScreenPermission>
    ): String? {
        if (screen == currentScreen && !requestScreen.isNullOrBlank()) {
            val requested = permissions[requestScreen]
            return if (requested != null && requested.parentScreen == functionCode) requestScreen else null
        }

        val udfCode = when (functionCode) {
            "WSJOBS" -> udfScreens["udfchar05"]
            "SSPART" -> udfScreens["udfchar06"]
            "OSOBJA" -> udfScreens["udfchar07"]
            "OSOBJP" -> udfScreens["udfchar08"]
            "OSOBJS" -> udfScreens["udfchar09"]
            else -> null
        } ?: functionCode

        if (udfCode.isNotBlank() && permissions.containsKey(udfCode)) {
            return udfCode
        }
        return permissions.values.firstOrNull { it.parentScreen == functionCode }?.screenCode
    }

    fun saveWorkOrder(wo: WorkOrder) {
        storage.putWorkOrder(wo, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun createNewWorkOrder(
        description: String = "New Work Order",
        equipmentCode: String? = null,
        department: String? = null
    ): WorkOrder {
        val code = storage.getNextSequence("workorders")
        val wo = WorkOrder(
            code = code,
            description = description,
            equipmentCode = equipmentCode,
            department = department,
            status = "R",
            statusDesc = "R - Released",
            assignedTo = apiClient.user
        )
        storage.putWorkOrder(wo, recordMutation = true)
        triggerDrainIfOnline()
        return wo
    }

    fun updateWorkOrderStatus(code: String, newStatus: String) {
        storage.updateWorkOrderStatusLocally(code, newStatus)
        val wo = storage.getWorkOrder(code) ?: return

        val payload = json.encodeToString(wo)
        storage.addOutboxMutation(
            type = MutationType.UPDATE_WO_STATUS,
            targetId = code,
            description = "Change status of WO $code to $newStatus",
            payloadJson = payload
        )
        triggerDrainIfOnline()
    }

    fun saveChecklistResult(
        woCode: String,
        actCode: String,
        sequence: Int,
        completed: Boolean,
        yesNo: String?,
        numericValue: Double?,
        finding: String?,
        performedBy: String?
    ) {
        storage.updateChecklistLocally(
            woCode = woCode,
            actCode = actCode,
            sequence = sequence,
            completed = completed,
            yesNo = yesNo,
            numericValue = numericValue,
            finding = finding,
            performedBy = performedBy
        )

        val item = storage.getWorkOrder(woCode)
            ?.activities?.find { it.activityCode == actCode || it.checklists.any { c -> c.sequence == sequence } }
            ?.checklists?.find { it.sequence == sequence }

        if (item != null) {
            val payload = json.encodeToString(item)
            storage.addOutboxMutation(
                type = MutationType.COMPLETE_CHECKLIST,
                targetId = woCode,
                description = "Checklist #$sequence on WO $woCode -> ${item.yesNo ?: item.numericValue ?: item.finding}",
                payloadJson = payload
            )
            triggerDrainIfOnline()
        }
    }

    fun createFollowUpWorkOrder(woCode: String, actCode: String, sequence: Int): WorkOrder {
        val followUp = storage.createFollowUpWorkOrderFromChecklist(woCode, actCode, sequence)
        triggerDrainIfOnline()
        return followUp
    }

    fun bookLabor(booking: LaborBooking) {
        val payload = json.encodeToString(booking)
        storage.addOutboxMutation(
            type = MutationType.BOOK_LABOR,
            targetId = booking.workOrderCode,
            description = "Labor booking ${booking.hours}h by ${booking.person} on WO ${booking.workOrderCode}",
            payloadJson = payload
        )
        triggerDrainIfOnline()
    }

    fun addMeterReading(reading: MeterReading) {
        val payload = json.encodeToString(reading)
        storage.addOutboxMutation(
            type = MutationType.ADD_METER_READING,
            targetId = reading.equipmentCode,
            description = "Meter reading ${reading.reading} ${reading.uom} on ${reading.equipmentCode}",
            payloadJson = payload
        )
        triggerDrainIfOnline()
    }

    fun addAdditionalCost(woCode: String, cost: AdditionalCost) {
        storage.addAdditionalCost(woCode, cost, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun addPartUsage(woCode: String, usage: PartUsageEntry) {
        storage.addPartUsage(woCode, usage, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun addWatcher(woCode: String, watcher: Watcher) {
        storage.addWatcher(woCode, watcher, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun removeWatcher(woCode: String, userCode: String) {
        storage.removeWatcher(woCode, userCode, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun saveEquipment(eq: Equipment) {
        storage.putEquipment(eq, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun saveEquipmentRevision(revision: EquipmentRevision) {
        storage.saveEquipmentRevision(revision, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun attachEquipment(parentCode: String, childCode: String) {
        storage.attachEquipmentStructure(parentCode, childCode, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun detachEquipment(parentCode: String, childCode: String) {
        storage.detachEquipmentStructure(parentCode, childCode, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun collectDetachableEquipment(oldCode: String): Map<String, String> =
        storage.collectDetachableEquipment(oldCode)

    fun replaceEquipment(
        oldCode: String,
        newCode: String,
        mode: String = "Standard",
        oldStatus: String = "D",
        newStatus: String = "I"
    ) {
        storage.replaceEquipmentStructure(
            oldCode = oldCode,
            newCode = newCode,
            mode = mode,
            oldStatus = oldStatus,
            newStatus = newStatus,
            recordMutation = true
        )
        triggerDrainIfOnline()
    }

    fun addPartAssociation(equipmentCode: String, assoc: PartAssociated) {
        storage.addPartAssociation(equipmentCode, assoc, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun savePosition(pos: Position) {
        storage.putPosition(pos, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun saveSystem(sys: SystemEntity) {
        storage.putSystem(sys, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun saveLocation(loc: Location) {
        storage.putLocation(loc, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun saveNcr(ncr: NonConformity) {
        storage.putNcr(ncr, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun addNcrObservation(ncrCode: String, observation: NcrObservation) {
        storage.addNcrObservation(ncrCode, observation, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun savePart(part: Part) {
        storage.putPart(part, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun savePartLot(lot: PartLot) {
        storage.putPartLot(lot, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun addComment(woCode: String, text: String) {
        storage.addComment(woCode, text, user = apiClient.user)
        triggerDrainIfOnline()
    }

    fun addEntityComment(entityType: String, entityCode: String, text: String) {
        storage.addEntityComment(entityType, entityCode, text, user = apiClient.user, recordMutation = true)
        triggerDrainIfOnline()
    }

    fun getEntityComments(entityType: String, entityCode: String): List<EntityComment> {
        return storage.getEntityComments(entityType, entityCode)
    }

    fun searchGlobal(query: String): List<GlobalSearchResult> = storage.searchGlobal(query)

    fun exportSnapshotJson(): String = storage.exportSnapshotJson()

    fun importSnapshotJson(jsonStr: String) = storage.importSnapshotJson(jsonStr)

    fun toggleOnline(online: Boolean) {
        storage.setOnline(online)
        if (online) {
            scope.launch {
                syncManager.manualSync()
            }
        }
    }

    fun syncNow() {
        scope.launch {
            syncManager.manualSync()
        }
    }

    fun resetLocalCache() {
        storage.resetCache()
        LookupProvider.clearAll()
        if (storage.isOnline.value) {
            scope.launch {
                syncManager.manualSync()
            }
        }
    }

    fun setServerUrl(url: String) {
        apiClient.baseUrl = url.trimEnd('/')
    }

    suspend fun getEntityDocuments(entityType: String, entityCode: String): List<EamDocument> {
        val cached = storage.getDocumentsForEntity(entityType, entityCode)
        if (storage.isOnline.value) {
            try {
                val remote = apiClient.fetchEntityDocuments(entityType, entityCode)
                if (remote.isNotEmpty()) {
                    storage.putDocuments(remote)
                    return remote
                }
            } catch (_: Exception) {}
        }
        return cached
    }

    @OptIn(ExperimentalEncodingApi::class)
    suspend fun uploadDocument(
        entityType: String,
        entityCode: String,
        documentCode: String,
        description: String,
        fileName: String,
        fileBytes: ByteArray,
        contentType: String = "application/pdf"
    ): Boolean {
        val doc = EamDocument(
            code = documentCode,
            description = description,
            fileName = fileName,
            entityType = entityType.uppercase(),
            entityCode = entityCode
        )
        storage.putDocuments(listOf(doc))
        storage.saveDocumentAttachment(
            EamDocumentAttachment(
                documentCode = documentCode,
                fileName = fileName,
                contentType = contentType,
                base64Data = Base64.encode(fileBytes),
                fileSize = fileBytes.size.toLong()
            )
        )
        if (storage.isOnline.value) {
            return try {
                apiClient.documents.uploadDocumentFull(
                    entityType = entityType,
                    entityCode = entityCode,
                    documentCode = documentCode,
                    description = description,
                    fileName = fileName,
                    fileBytes = fileBytes,
                    contentType = contentType
                )
            } catch (_: Exception) {
                false
            }
        }
        return true
    }

    suspend fun downloadDocument(documentCode: String): EamDocumentAttachment? {
        val cached = storage.getDocumentAttachment(documentCode)
        if (cached != null) return cached
        if (storage.isOnline.value) {
            try {
                val remote = apiClient.fetchDocumentAttachment(documentCode)
                if (remote != null) {
                    storage.saveDocumentAttachment(remote)
                    return remote
                }
            } catch (_: Exception) {}
        }
        return null
    }

    suspend fun loginOnline(
        username: String,
        password: String,
        organization: String,
        tenant: String,
        serverUrl: String,
        reuseCredentials: Boolean
    ): ApiResult<String> {
        apiClient.baseUrl = serverUrl.trim().trimEnd('/')
        return apiClient.login(
            username = username,
            passwordInput = password,
            organizationInput = organization,
            tenantInput = tenant,
            reuseCredentials = reuseCredentials
        )
    }

    fun applyCredentials(
        username: String,
        password: String,
        organization: String,
        tenant: String,
        sessionId: String?,
        serverUrl: String,
        goOnline: Boolean,
        bearerToken: String? = null
    ) {
        apiClient.baseUrl = serverUrl.trim().trimEnd('/')
        apiClient.user = username.trim().uppercase()
        apiClient.password = password
        apiClient.organization = organization.trim().uppercase().ifBlank { "*" }
        apiClient.tenant = tenant.trim().ifBlank { apiClient.organization }
        apiClient.sessionId = sessionId?.takeIf { it.isNotBlank() }
        apiClient.bearerToken = bearerToken?.takeIf { it.isNotBlank() }
        directSessionActive = true
        toggleOnline(goOnline)
        if (goOnline && apiClient.hasCredentials()) {
            syncManager.startPeriodicSync()
        } else {
            syncManager.stopPeriodicSync()
        }
    }

    fun signOut(): SignOutResult {
        directSessionActive = false
        syncManager.stopPeriodicSync()
        val existingSession = apiClient.sessionId
        val result = authService.signOut()
        apiClient.password = ""
        apiClient.bearerToken = null
        apiClient.connectorPassword = null
        apiClient.authenticatedIdentity = null
        apiClient.sessionId = null
        if (!existingSession.isNullOrBlank()) {
            scope.launch {
                apiClient.sessionId = existingSession
                apiClient.logoutSession()
                apiClient.sessionId = null
            }
        }
        return result
    }

    fun logout() {
        signOut()
    }

    private fun triggerDrainIfOnline() {
        if (storage.isOnline.value) {
            scope.launch { syncManager.drainQueue() }
        }
    }
}
