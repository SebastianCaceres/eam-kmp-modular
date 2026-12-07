package com.example.kotlin_cern_light_offline_rewrite.repository

import com.example.kotlin_cern_light_offline_rewrite.auth.SyncAuthReady
import com.example.kotlin_cern_light_offline_rewrite.model.AdditionalCost
import com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem
import com.example.kotlin_cern_light_offline_rewrite.model.EntityComment
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentRevision
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentStructure
import com.example.kotlin_cern_light_offline_rewrite.model.LaborBooking
import com.example.kotlin_cern_light_offline_rewrite.model.MeterReading
import com.example.kotlin_cern_light_offline_rewrite.model.MutationType
import com.example.kotlin_cern_light_offline_rewrite.model.NcrObservation
import com.example.kotlin_cern_light_offline_rewrite.model.OutboxMutation
import com.example.kotlin_cern_light_offline_rewrite.model.PartAssociated
import com.example.kotlin_cern_light_offline_rewrite.model.PartLot
import com.example.kotlin_cern_light_offline_rewrite.model.PartUsageEntry
import com.example.kotlin_cern_light_offline_rewrite.model.SyncStatus
import com.example.kotlin_cern_light_offline_rewrite.model.Watcher
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.network.EamApiClient
import com.example.kotlin_cern_light_offline_rewrite.storage.LookupProvider
import com.example.kotlin_cern_light_offline_rewrite.storage.OfflineStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SyncManager(
    private val storage: OfflineStorage,
    private val apiClient: EamApiClient,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default),
    var beforeSyncAuthCheck: (suspend () -> SyncAuthReady)? = null
) {
    private var syncJob: Job? = null
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun startPeriodicSync(intervalMs: Long = 60_000L) {
        syncJob?.cancel()
        syncJob = scope.launch {
            // Populate cache on initial startup only when storage is empty and credentials are available
            if (storage.isOnline.value && apiClient.hasCredentials()) {
                if (applyAuthCheckOrSkip("Initial sync deferred")) {
                    val serverOnline = apiClient.checkConnectivity()
                    if (serverOnline) {
                        drainQueue()
                        if (storage.workOrders.value.isEmpty() && storage.equipmentMap.value.isEmpty()) {
                            fetchLatest()
                        } else if (
                            LookupProvider.departments.value.isEmpty() ||
                            LookupProvider.equipmentStatuses.value.isEmpty() ||
                            LookupProvider.standardWos.value.isEmpty()
                        ) {
                            val lovCount = LookupProvider.refreshAllFromServer(apiClient)
                            if (lovCount > 0) {
                                storage.persistNow()
                                storage.addSyncLog("Fetch LOVs", true, "Synced $lovCount LOV catalog options")
                            }
                        }
                    }
                }
            }

            // Periodic background loop strictly drains pending outbox mutations (no polling spam)
            while (isActive) {
                delay(intervalMs)
                if (storage.isOnline.value && apiClient.hasCredentials()) {
                    if (applyAuthCheckOrSkip("Periodic sync deferred")) {
                        val serverOnline = apiClient.checkConnectivity()
                        if (serverOnline) {
                            drainQueue()
                        } else {
                            storage.addSyncLog("Periodic sync", false, "Server unreachable at ${apiClient.baseUrl}")
                        }
                    }
                }
            }
        }
    }

    fun stopPeriodicSync() {
        syncJob?.cancel()
        syncJob = null
    }

    suspend fun manualSync(): Boolean {
        if (!storage.isOnline.value) {
            storage.addSyncLog("Manual sync", false, "App is in OFFLINE mode.")
            return false
        }
        storage.setSyncing(true)
        storage.addSyncLog("Manual sync", true, "Starting sync with EAM server at ${apiClient.baseUrl}")
        val success = try {
            if (!applyAuthCheckOrSkip("Manual sync paused")) {
                return false
            }
            val serverOnline = apiClient.checkConnectivity()
            if (!serverOnline) {
                storage.addSyncLog("Connection test", false, "EAM Server unreachable at ${apiClient.baseUrl}")
                false
            } else {
                val drained = drainQueue()
                fetchLatest()
                storage.addSyncLog("Sync finished", true, "Successfully processed $drained pending mutation(s)")
                true
            }
        } catch (e: Exception) {
            storage.addSyncLog("Sync exception", false, e.message ?: "Unknown error")
            false
        } finally {
            storage.setSyncing(false)
        }
        return success
    }

    private suspend fun applyAuthCheckOrSkip(logPrefix: String): Boolean {
        val check = beforeSyncAuthCheck ?: return true
        return when (val ready = check()) {
            is SyncAuthReady.Ready -> {
                ready.accessToken?.let { apiClient.bearerToken = it }
                apiClient.authenticatedIdentity = ready.identity
                apiClient.user = ready.identity.username.ifBlank { apiClient.user }
                true
            }
            is SyncAuthReady.OfflineDeferred -> {
                storage.addSyncLog(logPrefix, false, ready.reason)
                false
            }
            is SyncAuthReady.InteractiveReauthRequired -> {
                storage.addSyncLog("Re-authentication required", false, ready.reason)
                false
            }
        }
    }

    suspend fun drainQueue(): Int {
        val pending = storage.getPendingMutations()
        if (pending.isEmpty()) return 0

        var successCount = 0
        for (mutation in pending) {
            storage.updateMutationStatus(mutation.id, SyncStatus.SYNCING)
            val success = processMutation(mutation)
            if (success) {
                storage.updateMutationStatus(mutation.id, SyncStatus.SYNCED)
                storage.addSyncLog("Sync mutation", true, "Synced ${mutation.mutationType} for ${mutation.targetId}")
                successCount++
            } else {
                storage.updateMutationStatus(
                    mutation.id,
                    SyncStatus.FAILED,
                    error = "Network or server failure"
                )
                storage.addSyncLog("Mutation failed", false, "Failed mutation ${mutation.id}: ${mutation.description}")
            }
        }
        return successCount
    }

    private suspend fun processMutation(mutation: OutboxMutation): Boolean {
        return try {
            when (mutation.mutationType) {
                MutationType.UPDATE_WO_STATUS, MutationType.SAVE_WORK_ORDER -> {
                    val wo = storage.getWorkOrder(mutation.targetId)
                        ?: runCatching { json.decodeFromString<WorkOrder>(mutation.payloadJson) }.getOrNull()
                    if (wo != null) apiClient.syncWorkOrder(wo) else false
                }
                MutationType.CREATE_FOLLOWUP_WO -> {
                    val wo = storage.getWorkOrder(mutation.targetId)
                        ?: runCatching { json.decodeFromString<WorkOrder>(mutation.payloadJson) }.getOrNull()
                    if (wo != null) apiClient.syncWorkOrder(wo) else false
                }
                MutationType.COMPLETE_CHECKLIST -> {
                    val item = json.decodeFromString<ChecklistItem>(mutation.payloadJson)
                    apiClient.submitChecklist(mutation.targetId, "10", item)
                }
                MutationType.BOOK_LABOR -> {
                    val booking = json.decodeFromString<LaborBooking>(mutation.payloadJson)
                    apiClient.submitLabor(booking)
                }
                MutationType.ADD_METER_READING -> {
                    val reading = json.decodeFromString<MeterReading>(mutation.payloadJson)
                    apiClient.submitMeterReading(reading)
                }
                MutationType.ADD_ADDITIONAL_COST -> {
                    val cost = json.decodeFromString<AdditionalCost>(mutation.payloadJson)
                    apiClient.submitAdditionalCost(cost)
                }
                MutationType.ADD_PART_USAGE -> {
                    val usage = json.decodeFromString<PartUsageEntry>(mutation.payloadJson)
                    apiClient.submitPartUsage(usage)
                }
                MutationType.ADD_WATCHER -> {
                    val watcher = json.decodeFromString<Watcher>(mutation.payloadJson)
                    apiClient.addWatcher(mutation.targetId, watcher.userCode)
                }
                MutationType.REMOVE_WATCHER -> {
                    val obj = json.parseToJsonElement(mutation.payloadJson).jsonObject
                    val userCode = obj["userCode"]?.jsonPrimitive?.content ?: ""
                    apiClient.removeWatcher(mutation.targetId, userCode)
                }
                MutationType.SAVE_EQUIPMENT -> {
                    val eq = storage.getEquipment(mutation.targetId)
                    if (eq != null) apiClient.saveEquipment(eq) else false
                }
                MutationType.SAVE_EQUIPMENT_REVISION -> {
                    val rev = json.decodeFromString<EquipmentRevision>(mutation.payloadJson)
                    apiClient.saveEquipmentRevision(rev)
                }
                MutationType.ATTACH_EQUIPMENT -> {
                    val st = json.decodeFromString<EquipmentStructure>(mutation.payloadJson)
                    apiClient.attachEquipmentStructure(st.parentCode, st.childCode)
                }
                MutationType.DETACH_EQUIPMENT -> {
                    val obj = json.parseToJsonElement(mutation.payloadJson).jsonObject
                    val parentCode = obj["parentCode"]?.jsonPrimitive?.content ?: ""
                    val childCode = obj["childCode"]?.jsonPrimitive?.content ?: mutation.targetId
                    apiClient.detachEquipmentStructure(parentCode, childCode)
                }
                MutationType.REPLACE_EQUIPMENT -> {
                    val obj = json.parseToJsonElement(mutation.payloadJson).jsonObject
                    val oldEq = obj["oldEquipment"]?.jsonPrimitive?.content ?: mutation.targetId
                    val newEq = obj["newEquipment"]?.jsonPrimitive?.content ?: ""
                    val mode = obj["mode"]?.jsonPrimitive?.content ?: "Standard"
                    val oldStatus = obj["oldStatus"]?.jsonPrimitive?.content ?: "D"
                    val newStatus = obj["newStatus"]?.jsonPrimitive?.content ?: "I"
                    apiClient.replaceEquipmentStructure(oldEq, newEq, mode, oldStatus, newStatus)
                }
                MutationType.SAVE_POSITION -> {
                    val pos = storage.getPosition(mutation.targetId)
                    if (pos != null) apiClient.savePosition(pos) else false
                }
                MutationType.SAVE_SYSTEM -> {
                    val sys = storage.getSystem(mutation.targetId)
                    if (sys != null) apiClient.saveSystem(sys) else false
                }
                MutationType.SAVE_LOCATION -> {
                    val loc = storage.getLocation(mutation.targetId)
                    if (loc != null) apiClient.saveLocation(loc) else false
                }
                MutationType.SAVE_NCR -> {
                    val ncr = storage.getNcr(mutation.targetId)
                    if (ncr != null) apiClient.saveNcr(ncr) else false
                }
                MutationType.ADD_NCR_OBSERVATION -> {
                    val obs = json.decodeFromString<NcrObservation>(mutation.payloadJson)
                    apiClient.saveNcrObservation(obs)
                }
                MutationType.SAVE_PART -> {
                    val part = storage.getPart(mutation.targetId)
                    if (part != null) apiClient.savePart(part) else false
                }
                MutationType.SAVE_PART_LOT -> {
                    val lot = json.decodeFromString<PartLot>(mutation.payloadJson)
                    apiClient.savePartLot(lot)
                }
                MutationType.ADD_PART_ASSOCIATION -> {
                    val assoc = json.decodeFromString<PartAssociated>(mutation.payloadJson)
                    apiClient.savePartAssociation(assoc)
                }
                MutationType.ADD_COMMENT -> {
                    val comment = json.decodeFromString<EntityComment>(mutation.payloadJson)
                    apiClient.addCommentSoap(comment)
                }
            }
        } catch (e: Exception) {
            storage.addSyncLog("Mutation error", false, "${mutation.mutationType}: ${e::class.simpleName}: ${e.message}")
            false
        }
    }

    suspend fun fetchLatest(): Boolean {
        var overallSuccess = true

        try {
            val remoteWos = apiClient.fetchWorkOrders()
            if (remoteWos.isNotEmpty()) {
                storage.putWorkOrders(remoteWos)
                storage.addSyncLog("Fetch latest", true, "Fetched ${remoteWos.size} work orders from grid WSJOBS")
            }
        } catch (e: Exception) {
            storage.addSyncLog("Fetch latest", false, "Error fetching work orders: ${e.message}")
            overallSuccess = false
        }

        try {
            val remoteEquipment = apiClient.fetchEquipmentGrid("OSOBJA")
            if (remoteEquipment.isNotEmpty()) {
                storage.putEquipmentList(remoteEquipment)
                storage.addSyncLog("Fetch latest", true, "Fetched ${remoteEquipment.size} assets from grid OSOBJA")
            }
        } catch (e: Exception) {
            storage.addSyncLog("Fetch latest", false, "Error fetching equipment: ${e.message}")
            overallSuccess = false
        }

        try {
            val remotePositions = apiClient.fetchPositions()
            if (remotePositions.isNotEmpty()) {
                storage.putPositions(remotePositions)
                storage.addSyncLog("Fetch latest", true, "Fetched ${remotePositions.size} positions from grid OSOBJP")
            }
        } catch (_: Exception) {
            overallSuccess = false
        }

        try {
            val remoteSystems = apiClient.fetchSystems()
            if (remoteSystems.isNotEmpty()) {
                storage.putSystems(remoteSystems)
                storage.addSyncLog("Fetch latest", true, "Fetched ${remoteSystems.size} systems from grid OSOBJS")
            }
        } catch (_: Exception) {
            overallSuccess = false
        }

        try {
            val remoteLocations = apiClient.fetchLocations()
            if (remoteLocations.isNotEmpty()) {
                storage.putLocations(remoteLocations)
                storage.addSyncLog("Fetch latest", true, "Fetched ${remoteLocations.size} locations from grid OSOBJL")
            }
        } catch (_: Exception) {
            overallSuccess = false
        }

        try {
            val remoteParts = apiClient.fetchParts()
            if (remoteParts.isNotEmpty()) {
                storage.putParts(remoteParts)
                storage.addSyncLog("Fetch latest", true, "Fetched ${remoteParts.size} parts from grid SSPART")
            }
        } catch (_: Exception) {
            overallSuccess = false
        }

        try {
            val remoteLots = apiClient.fetchPartLots()
            if (remoteLots.isNotEmpty()) {
                storage.putPartLots(remoteLots)
                storage.addSyncLog("Fetch latest", true, "Fetched ${remoteLots.size} part lots from grid SSLOT")
            }
        } catch (_: Exception) {
            overallSuccess = false
        }

        try {
            val remoteNcrs = apiClient.fetchNcrs()
            if (remoteNcrs.isNotEmpty()) {
                storage.putNcrs(remoteNcrs)
                storage.addSyncLog("Fetch latest", true, "Fetched ${remoteNcrs.size} NCRs from grid OSNCHD")
            }
        } catch (_: Exception) {
            overallSuccess = false
        }

        try {
            val remoteRevisions = apiClient.fetchEquipmentRevisions()
            remoteRevisions.forEach { rev ->
                storage.saveEquipmentRevision(rev, recordMutation = false)
            }
        } catch (_: Exception) {
        }

        // Fetch live LOV dropdowns from server
        try {
            val lovCount = LookupProvider.refreshAllFromServer(apiClient)
            if (lovCount > 0) {
                storage.persistNow()
                storage.addSyncLog("Fetch LOVs", true, "Synced $lovCount LOV catalog options")
            }
        } catch (e: Exception) {
            storage.addSyncLog("Fetch LOVs", false, "LOV fetch error: ${e.message}")
        }

        return overallSuccess
    }
}
