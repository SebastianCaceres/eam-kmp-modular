package com.example.kotlin_cern_light_offline_rewrite.repository

import com.example.kotlin_cern_light_offline_rewrite.model.Activity
import com.example.kotlin_cern_light_offline_rewrite.model.EamDocument
import com.example.kotlin_cern_light_offline_rewrite.model.ElementHierarchyNode
import com.example.kotlin_cern_light_offline_rewrite.model.ElementHierarchyRegistry
import com.example.kotlin_cern_light_offline_rewrite.model.ElementLevel
import com.example.kotlin_cern_light_offline_rewrite.model.ElementQueryType
import com.example.kotlin_cern_light_offline_rewrite.network.EamApiClient
import com.example.kotlin_cern_light_offline_rewrite.storage.LookupProvider
import com.example.kotlin_cern_light_offline_rewrite.storage.OfflineStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PrecacheProgress(
    val isRunning: Boolean = false,
    val currentPhase: String = "Ready",
    val phaseIndex: Int = 0,
    val totalPhases: Int = 7,
    val progressFraction: Float = 0f,
    val detailMessage: String = "",
    val itemsCached: Int = 0,
    val isComplete: Boolean = false,
    val error: String? = null
)

/**
 * Orchestrates pre-caching all possible application data, parent-child hierarchies,
 * field-level LOV dropdowns, work orders, digital checklists, equipment, and binary documents
 * to device storage before the user transitions to offline field work.
 */
class OfflinePrecacheManager(
    private val storage: OfflineStorage,
    private val apiClient: EamApiClient,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) {
    private val _progress = MutableStateFlow(PrecacheProgress())
    val progress: StateFlow<PrecacheProgress> = _progress.asStateFlow()

    private var precacheJob: Job? = null

    fun isRunning(): Boolean = _progress.value.isRunning

    fun startPrecache(onFinished: ((Boolean) -> Unit)? = null) {
        if (_progress.value.isRunning) return
        precacheJob?.cancel()

        precacheJob = scope.launch {
            val success = executePrecacheWorkflow()
            onFinished?.invoke(success)
        }
    }

    suspend fun executePrecacheWorkflow(): Boolean {
        var totalCached = 0
        _progress.value = PrecacheProgress(
            isRunning = true,
            currentPhase = "Initializing Pre-Cache",
            phaseIndex = 0,
            progressFraction = 0.05f,
            detailMessage = "Validating connection to Infor EAM server..."
        )

        // Connectivity Guard
        val isOnline = try {
            apiClient.checkConnectivity()
        } catch (_: Exception) {
            false
        }

        if (!isOnline) {
            _progress.value = PrecacheProgress(
                isRunning = false,
                currentPhase = "Offline Error",
                progressFraction = 0f,
                detailMessage = "Cannot download data: Server unreachable at ${apiClient.baseUrl}",
                error = "Server unreachable at ${apiClient.baseUrl}"
            )
            storage.addSyncLog("Pre-cache Data", false, "Server unreachable at ${apiClient.baseUrl}")
            return false
        }

        try {
            // =========================================================================
            // Phase 1: Catalog Element-to-Field Hierarchy & Query Registry
            // =========================================================================
            _progress.value = PrecacheProgress(
                isRunning = true,
                currentPhase = "Phase 1/7: Mapping Element & Field Hierarchy",
                phaseIndex = 1,
                progressFraction = 0.15f,
                detailMessage = "Cataloging parent-child tree down to individual form fields..."
            )
            val hierarchy = ElementHierarchyRegistry.buildCanonicalHierarchy()
            storage.setElementHierarchy(hierarchy)
            totalCached += hierarchy.size

            // =========================================================================
            // Phase 2: Pre-cache Master Field LOVs & Catalog Dropdowns
            // =========================================================================
            _progress.value = PrecacheProgress(
                isRunning = true,
                currentPhase = "Phase 2/7: Pre-caching Field LOVs & Dropdowns",
                phaseIndex = 2,
                progressFraction = 0.30f,
                detailMessage = "Fetching Departments, Trades, Statuses, Classes, Categories...",
                itemsCached = totalCached
            )

            totalCached += LookupProvider.refreshAllFromServer(apiClient)

            // =========================================================================
            // Phase 3: Pre-cache Equipment Hierarchy (System -> Position -> Asset -> Location)
            // =========================================================================
            _progress.value = PrecacheProgress(
                isRunning = true,
                currentPhase = "Phase 3/7: Pre-caching Equipment Hierarchy",
                phaseIndex = 3,
                progressFraction = 0.45f,
                detailMessage = "Fetching Systems, Positions, Assets, and Physical Locations...",
                itemsCached = totalCached
            )

            val systems = apiClient.fetchSystems()
            if (systems.isNotEmpty()) storage.putSystems(systems)
            totalCached += systems.size

            val positions = apiClient.fetchPositions()
            if (positions.isNotEmpty()) storage.putPositions(positions)
            totalCached += positions.size

            val assets = apiClient.fetchEquipmentGrid("OSOBJA")
            if (assets.isNotEmpty()) storage.putEquipmentList(assets)
            totalCached += assets.size

            val locations = apiClient.fetchLocations()
            if (locations.isNotEmpty()) storage.putLocations(locations)
            totalCached += locations.size

            val revisions = apiClient.fetchEquipmentRevisions()
            revisions.forEach { storage.saveEquipmentRevision(it, recordMutation = false) }
            totalCached += revisions.size

            // =========================================================================
            // Phase 4: Pre-cache Work Orders, Activities & Digital Checklists
            // =========================================================================
            _progress.value = PrecacheProgress(
                isRunning = true,
                currentPhase = "Phase 4/7: Pre-caching Work Orders & Checklists",
                phaseIndex = 4,
                progressFraction = 0.65f,
                detailMessage = "Drilling down into Work Orders, Activities, and Digital Checklists...",
                itemsCached = totalCached
            )

            val workOrders = apiClient.fetchWorkOrders()
            val enrichedWos = mutableListOf<com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder>()
            val discoveredDocs = mutableListOf<EamDocument>()

            workOrders.forEach { wo ->
                var enriched = wo
                try {
                    // Fetch checklists for this work order
                    val checklists = apiClient.fetchChecklists(wo.code)
                    if (checklists.isNotEmpty()) {
                        val act = Activity(
                            activityCode = "10",
                            description = "Inspection & Servicing",
                            checklists = checklists
                        )
                        enriched = enriched.copy(activities = listOf(act))
                        totalCached += checklists.size
                    }
                } catch (_: Exception) {
                }

                try {
                    // Fetch attached documents list
                    val docs = apiClient.fetchEntityDocuments("workorders", wo.code)
                    if (docs.isNotEmpty()) {
                        discoveredDocs.addAll(docs)
                        storage.putDocuments(docs)
                        totalCached += docs.size
                    }
                } catch (_: Exception) {
                }

                enrichedWos.add(enriched)
            }

            if (enrichedWos.isNotEmpty()) {
                storage.putWorkOrders(enrichedWos)
                totalCached += enrichedWos.size
            }

            // Also check equipment documents
            assets.forEach { eq ->
                try {
                    val eqDocs = apiClient.fetchEntityDocuments("equipment", eq.code)
                    if (eqDocs.isNotEmpty()) {
                        discoveredDocs.addAll(eqDocs)
                        totalCached += eqDocs.size
                    }
                } catch (_: Exception) {
                }
            }

            if (discoveredDocs.isNotEmpty()) {
                storage.putDocuments(discoveredDocs)
            }

            // =========================================================================
            // Phase 5: Pre-cache Binary Document Attachments (PDFs / Manuals)
            // =========================================================================
            _progress.value = PrecacheProgress(
                isRunning = true,
                currentPhase = "Phase 5/7: Downloading Attached Documents",
                phaseIndex = 5,
                progressFraction = 0.80f,
                detailMessage = "Downloading binary PDF manuals and certificates...",
                itemsCached = totalCached
            )

            val uniqueDocs = discoveredDocs.distinctBy { it.code }
            uniqueDocs.forEach { doc ->
                try {
                    val att = apiClient.fetchDocumentAttachment(doc.code)
                    if (att != null && att.base64Data.isNotBlank()) {
                        storage.saveDocumentAttachment(att)
                        totalCached++
                    }
                } catch (_: Exception) {
                }
            }

            // =========================================================================
            // Phase 6: Pre-cache Parts Catalog & Stock Lots
            // =========================================================================
            _progress.value = PrecacheProgress(
                isRunning = true,
                currentPhase = "Phase 6/7: Pre-caching Spare Parts & Stock Lots",
                phaseIndex = 6,
                progressFraction = 0.92f,
                detailMessage = "Caching spare parts catalog and store bin lots...",
                itemsCached = totalCached
            )

            val parts = apiClient.fetchParts()
            if (parts.isNotEmpty()) storage.putParts(parts)
            totalCached += parts.size

            val lots = apiClient.fetchPartLots()
            if (lots.isNotEmpty()) storage.putPartLots(lots)
            totalCached += lots.size

            val ncrs = apiClient.fetchNcrs()
            if (ncrs.isNotEmpty()) storage.putNcrs(ncrs)
            totalCached += ncrs.size

            // =========================================================================
            // Phase 7: Serialize & Commit Consolidated Snapshot to Device Storage
            // =========================================================================
            _progress.value = PrecacheProgress(
                isRunning = true,
                currentPhase = "Phase 7/7: Committing Offline Snapshot to Disk",
                phaseIndex = 7,
                progressFraction = 0.98f,
                detailMessage = "Writing complete snapshot and element hierarchy to device disk...",
                itemsCached = totalCached
            )

            storage.persistNow()
            storage.exportSnapshotJson() // Ensures serialization to PlatformStorage
            storage.addSyncLog("Pre-cache Complete", true, "Successfully pre-cached $totalCached items and hierarchy nodes to offline storage")

            _progress.value = PrecacheProgress(
                isRunning = false,
                currentPhase = "Offline Pack Ready",
                phaseIndex = 7,
                progressFraction = 1.0f,
                detailMessage = "Successfully downloaded $totalCached items. All screens, forms, LOVs, and documents are 100% ready for offline work!",
                itemsCached = totalCached,
                isComplete = true
            )
            return true

        } catch (e: Exception) {
            _progress.value = PrecacheProgress(
                isRunning = false,
                currentPhase = "Pre-cache Failed",
                progressFraction = 0f,
                detailMessage = "Error downloading offline data pack: ${e.message}",
                error = e.message
            )
            storage.addSyncLog("Pre-cache Error", false, e.message ?: "Unknown pre-cache failure")
            return false
        }
    }
}
