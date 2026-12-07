package com.example.kotlin_cern_light_offline_rewrite.model

import kotlinx.serialization.Serializable

@Serializable
enum class SyncStatus {
    PENDING,
    SYNCING,
    SYNCED,
    FAILED
}

@Serializable
enum class MutationType {
    COMPLETE_CHECKLIST,
    CREATE_FOLLOWUP_WO,
    BOOK_LABOR,
    ADD_METER_READING,
    UPDATE_WO_STATUS,
    SAVE_WORK_ORDER,
    ADD_ADDITIONAL_COST,
    ADD_PART_USAGE,
    ADD_WATCHER,
    REMOVE_WATCHER,
    SAVE_EQUIPMENT,
    SAVE_EQUIPMENT_REVISION,
    ATTACH_EQUIPMENT,
    DETACH_EQUIPMENT,
    REPLACE_EQUIPMENT,
    SAVE_POSITION,
    SAVE_SYSTEM,
    SAVE_LOCATION,
    SAVE_NCR,
    ADD_NCR_OBSERVATION,
    SAVE_PART,
    SAVE_PART_LOT,
    ADD_PART_ASSOCIATION,
    ADD_COMMENT
}

@Serializable
data class OutboxMutation(
    val id: String,
    val mutationType: MutationType,
    val targetId: String,
    val description: String,
    val payloadJson: String,
    val timestamp: String,
    val status: SyncStatus = SyncStatus.PENDING,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val actorUsername: String? = null,
    val actorEmployeeId: String? = null,
    val actorOid: String? = null,
    val actorAuthMode: String? = null
)

@Serializable
data class SyncLogEntry(
    val id: String,
    val timestamp: String,
    val description: String,
    val success: Boolean,
    val message: String,
    val actorUsername: String? = null,
    val actorEmployeeId: String? = null,
    val actorOid: String? = null,
    val actorAuthMode: String? = null
)

@Serializable
data class CachedLookupOption(
    val code: String,
    val description: String,
    val extra: String? = null
)

@Serializable
data class OfflineSnapshot(
    val workOrders: List<WorkOrder> = emptyList(),
    val equipment: List<Equipment> = emptyList(),
    val positions: List<Position> = emptyList(),
    val systems: List<SystemEntity> = emptyList(),
    val locations: List<Location> = emptyList(),
    val ncrs: List<NonConformity> = emptyList(),
    val parts: List<Part> = emptyList(),
    val partLots: List<PartLot> = emptyList(),
    val entityComments: List<EntityComment> = emptyList(),
    val equipmentRevisions: List<EquipmentRevision> = emptyList(),
    val equipmentStructures: List<EquipmentStructure> = emptyList(),
    val sequences: Map<String, Int> = emptyMap(),
    val outbox: List<OutboxMutation> = emptyList(),
    val documents: List<EamDocument> = emptyList(),
    val documentAttachments: List<EamDocumentAttachment> = emptyList(),
    val elementHierarchy: List<ElementHierarchyNode> = emptyList(),
    val lovCatalog: Map<String, List<CachedLookupOption>> = emptyMap()
)
