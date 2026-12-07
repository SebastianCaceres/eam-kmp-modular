package com.example.kotlin_cern_light_offline_rewrite.storage

import com.example.kotlin_cern_light_offline_rewrite.PlatformStorage
import com.example.kotlin_cern_light_offline_rewrite.auth.AuthMode
import com.example.kotlin_cern_light_offline_rewrite.auth.UserIdentity
import com.example.kotlin_cern_light_offline_rewrite.model.AdditionalCost
import com.example.kotlin_cern_light_offline_rewrite.model.EamDocument
import com.example.kotlin_cern_light_offline_rewrite.model.EamDocumentAttachment
import com.example.kotlin_cern_light_offline_rewrite.model.ElementHierarchyNode
import com.example.kotlin_cern_light_offline_rewrite.model.ElementHierarchyRegistry
import com.example.kotlin_cern_light_offline_rewrite.model.EntityComment
import com.example.kotlin_cern_light_offline_rewrite.model.Equipment
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentRevision
import com.example.kotlin_cern_light_offline_rewrite.model.EquipmentStructure
import com.example.kotlin_cern_light_offline_rewrite.model.GlobalSearchResult
import com.example.kotlin_cern_light_offline_rewrite.model.Location
import com.example.kotlin_cern_light_offline_rewrite.model.MutationType
import com.example.kotlin_cern_light_offline_rewrite.model.NcrObservation
import com.example.kotlin_cern_light_offline_rewrite.model.NonConformity
import com.example.kotlin_cern_light_offline_rewrite.model.OfflineSnapshot
import com.example.kotlin_cern_light_offline_rewrite.model.OutboxMutation
import com.example.kotlin_cern_light_offline_rewrite.model.Part
import com.example.kotlin_cern_light_offline_rewrite.model.PartAssociated
import com.example.kotlin_cern_light_offline_rewrite.model.PartLot
import com.example.kotlin_cern_light_offline_rewrite.model.PartUsageEntry
import com.example.kotlin_cern_light_offline_rewrite.model.Position
import com.example.kotlin_cern_light_offline_rewrite.model.SyncLogEntry
import com.example.kotlin_cern_light_offline_rewrite.model.SyncStatus
import com.example.kotlin_cern_light_offline_rewrite.model.SystemEntity
import com.example.kotlin_cern_light_offline_rewrite.model.Watcher
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrderComment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class OfflineStorage(
    private val persistToPlatform: Boolean = false
) {
    companion object {
        private const val SNAPSHOT_STORAGE_KEY = "eam_kmp_modular_offline_snapshot_v1"
        private val snapshotJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        }
    }

    private val _workOrders = MutableStateFlow<Map<String, WorkOrder>>(emptyMap())
    val workOrders: StateFlow<Map<String, WorkOrder>> = _workOrders.asStateFlow()

    private val _equipmentMap = MutableStateFlow<Map<String, Equipment>>(emptyMap())
    val equipmentMap: StateFlow<Map<String, Equipment>> = _equipmentMap.asStateFlow()

    private val _positions = MutableStateFlow<Map<String, Position>>(emptyMap())
    val positions: StateFlow<Map<String, Position>> = _positions.asStateFlow()

    private val _systems = MutableStateFlow<Map<String, SystemEntity>>(emptyMap())
    val systems: StateFlow<Map<String, SystemEntity>> = _systems.asStateFlow()

    private val _locations = MutableStateFlow<Map<String, Location>>(emptyMap())
    val locations: StateFlow<Map<String, Location>> = _locations.asStateFlow()

    private val _ncrs = MutableStateFlow<Map<String, NonConformity>>(emptyMap())
    val ncrs: StateFlow<Map<String, NonConformity>> = _ncrs.asStateFlow()

    private val _parts = MutableStateFlow<Map<String, Part>>(emptyMap())
    val parts: StateFlow<Map<String, Part>> = _parts.asStateFlow()

    private val _partLots = MutableStateFlow<Map<String, PartLot>>(emptyMap())
    val partLots: StateFlow<Map<String, PartLot>> = _partLots.asStateFlow()

    private val _entityComments = MutableStateFlow<List<EntityComment>>(emptyList())
    val entityComments: StateFlow<List<EntityComment>> = _entityComments.asStateFlow()

    private val _equipmentRevisions = MutableStateFlow<Map<String, EquipmentRevision>>(emptyMap())
    val equipmentRevisions: StateFlow<Map<String, EquipmentRevision>> = _equipmentRevisions.asStateFlow()

    private val _equipmentStructures = MutableStateFlow<List<EquipmentStructure>>(emptyList())
    val equipmentStructures: StateFlow<List<EquipmentStructure>> = _equipmentStructures.asStateFlow()

    private val _sequences = MutableStateFlow<Map<String, Int>>(emptyMap())
    val sequences: StateFlow<Map<String, Int>> = _sequences.asStateFlow()

    private val _outbox = MutableStateFlow<List<OutboxMutation>>(emptyList())
    val outbox: StateFlow<List<OutboxMutation>> = _outbox.asStateFlow()

    private val _syncLogs = MutableStateFlow<List<SyncLogEntry>>(emptyList())
    val syncLogs: StateFlow<List<SyncLogEntry>> = _syncLogs.asStateFlow()

    private val _documents = MutableStateFlow<Map<String, EamDocument>>(emptyMap())
    val documents: StateFlow<Map<String, EamDocument>> = _documents.asStateFlow()

    private val _documentAttachments = MutableStateFlow<Map<String, EamDocumentAttachment>>(emptyMap())
    val documentAttachments: StateFlow<Map<String, EamDocumentAttachment>> = _documentAttachments.asStateFlow()

    private val _elementHierarchy = MutableStateFlow<List<ElementHierarchyNode>>(ElementHierarchyRegistry.buildCanonicalHierarchy())
    val elementHierarchy: StateFlow<List<ElementHierarchyNode>> = _elementHierarchy.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    var activeUserIdentity: UserIdentity? = null
    var activeAuthMode: AuthMode? = null

    private fun activeSnapshotStorageKey(): String {
        val scopeKey = activeUserIdentity?.storageScopeKey()
        return if (!scopeKey.isNullOrBlank()) "${SNAPSHOT_STORAGE_KEY}_$scopeKey" else SNAPSHOT_STORAGE_KEY
    }

    fun bindAuthenticatedUser(identity: UserIdentity?, authMode: AuthMode?) {
        val previousScope = activeUserIdentity?.storageScopeKey()
        val nextScope = identity?.storageScopeKey()
        activeUserIdentity = identity
        activeAuthMode = authMode
        if (persistToPlatform && nextScope != null && nextScope != previousScope) {
            PlatformStorage.loadString(activeSnapshotStorageKey())?.let { saved ->
                runCatching { importSnapshotJson(saved) }
            }
        }
    }

    init {
        var restored = false
        if (persistToPlatform) {
            PlatformStorage.loadString(SNAPSHOT_STORAGE_KEY)?.let { saved ->
                try {
                    importSnapshotJson(saved)
                    restored = _workOrders.value.isNotEmpty()
                } catch (_: Throwable) {
                }
            }
            if (!restored && _workOrders.value.isEmpty()) {
                initDefaultSeedData()
            }
        }
    }

    private fun initDefaultSeedData() {
        val findingsList = listOf(
            com.example.kotlin_cern_light_offline_rewrite.model.ChecklistFindingOption("OK", "Within nominal tolerance"),
            com.example.kotlin_cern_light_offline_rewrite.model.ChecklistFindingOption("LEAK", "Minor seal weepage detected"),
            com.example.kotlin_cern_light_offline_rewrite.model.ChecklistFindingOption("VIB", "Excessive bearing vibration")
        )

        putLocations(
            listOf(
                Location(code = "LOC-BLDG-101", description = "Main Cooling Plant Building 101", department = "MECH", organization = "PLANT_01"),
                Location(code = "LOC-UTIL-01", description = "Utility Corridor Sector 1", department = "HVAC", organization = "PLANT_01"),
                Location(code = "LOC-01", description = "Central Utility Vault", department = "ELEC", organization = "PLANT_01")
            )
        )

        putSystems(
            listOf(
                SystemEntity(code = "SYS-WATER-01", description = "Primary Demineralized Water Loop", location = "LOC-BLDG-101", department = "MECH", status = "I", organization = "PLANT_01", classCode = "COOLING"),
                SystemEntity(code = "SYS-HVAC-01", description = "Plant Ventilation & Exhaust System", location = "LOC-UTIL-01", department = "HVAC", status = "I", organization = "PLANT_01", classCode = "VENT"),
                SystemEntity(code = "SYS-01", description = "400V Auxiliary Distribution System", location = "LOC-01", department = "ELEC", status = "I", organization = "PLANT_01", classCode = "POWER")
            )
        )

        putPositions(
            listOf(
                Position(code = "POS-PUMP-01", description = "Main Circulation Pump Bay 1", systemCode = "SYS-WATER-01", location = "LOC-BLDG-101", department = "MECH", status = "I", organization = "PLANT_01", classCode = "PUMP_SLOT"),
                Position(code = "POS-FAN-01", description = "Utility Supply Fan Slot A", systemCode = "SYS-HVAC-01", location = "LOC-UTIL-01", department = "HVAC", status = "I", organization = "PLANT_01", classCode = "FAN_SLOT"),
                Position(code = "POS-01", description = "Backup Switchgear Slot 01", systemCode = "SYS-01", location = "LOC-01", department = "ELEC", status = "I", organization = "PLANT_01")
            )
        )

        putParts(
            listOf(
                Part(code = "PRT-100", description = "Mechanical Shaft Seal Kit 50mm", organization = "PLANT_01", trackingType = "LOT", uom = "EA", onHandQty = 25.0, reorderPoint = 5.0, storeCode = "MAIN", binCode = "A-12"),
                Part(code = "PART-01", description = "SKF 6308 Deep Groove Ball Bearing", organization = "PLANT_01", trackingType = "LOT", uom = "EA", onHandQty = 10.0, reorderPoint = 4.0, storeCode = "MAIN", binCode = "B-03"),
                Part(code = "PART-02", description = "V-Belt SPB 2500", organization = "PLANT_01", trackingType = "STOCK", uom = "EA", onHandQty = 16.0, reorderPoint = 4.0, storeCode = "MAIN", binCode = "B-08")
            )
        )

        putPartLots(
            listOf(
                PartLot(lotCode = "LOT-A", partCode = "PRT-100", description = "Batch A High-Temp Seals", organization = "PLANT_01", quantity = 12.0, statusCode = "A", statusDesc = "Available"),
                PartLot(lotCode = "LOT-B-2026", partCode = "PART-01", description = "SKF 2026 Precision Batch", organization = "PLANT_01", quantity = 10.0, statusCode = "A", statusDesc = "Available")
            )
        )

        putEquipmentList(
            listOf(
                Equipment(
                    code = "EQ-1001",
                    description = "Chilled Water Circulation Pump #1",
                    organization = "PLANT_01",
                    status = "I",
                    equipmentClass = "ROTATING",
                    category = "PUMP",
                    department = "MAINT",
                    location = "LOC-BLDG-101",
                    serialNumber = "SN-CW-1001",
                    manufacturer = "KSB",
                    model = "Etanorm 80-200"
                ),
                Equipment(
                    code = "EQP-01",
                    description = "Centrifugal Water Pump A",
                    organization = "PLANT_01",
                    status = "I",
                    equipmentClass = "PUMP",
                    category = "CENTRIFUGAL",
                    department = "MECH",
                    location = "LOC-BLDG-101"
                )
            )
        )

        putWorkOrders(
            listOf(
                WorkOrder(
                    code = "100001",
                    description = "Annual Pump & Bearing Preventive Inspection",
                    equipmentCode = "EQ-1001",
                    equipmentDesc = "Chilled Water Circulation Pump #1",
                    department = "MAINT",
                    locationCode = "LOC-BLDG-101",
                    status = "R",
                    statusDesc = "R - Released",
                    type = "PM",
                    priority = "URGENT",
                    scheduledStart = "2026-11-18",
                    organization = "PLANT_01",
                    assignedTo = "ADMIN",
                    watchers = listOf(Watcher("ADMIN", "EAM Administrator")),
                    comments = listOf(WorkOrderComment(1, "Baseline inspection scheduled during shutdown window.", "ADMIN", "2026-11-15")),
                    additionalCosts = listOf(
                        AdditionalCost("ACO-101", "100001", "10", "MECH", "Alignment laser calibration tooling", "TOOL", "Tooling", 1.0, 150.0, "2026-11-16")
                    ),
                    partUsages = listOf(
                        PartUsageEntry("PU-101", "100001", "10", "ISSUE", "MAIN", "B-03", "PART-01", "SKF 6308", "LOT-B-2026", "EQ-1001", 1.0, "EA", "2026-11-16")
                    ),
                    customFields = listOf(com.example.kotlin_cern_light_offline_rewrite.model.CustomFieldValue("CF-PERMIT", "Work Permit ID", "CHAR", "WP-2026-884")),
                    activities = listOf(
                        com.example.kotlin_cern_light_offline_rewrite.model.Activity(
                            activityCode = "10",
                            description = "Mechanical Inspection & Vibration Check",
                            trade = "MECH",
                            estimatedHours = 2.5,
                            bookedHours = 1.0,
                            checklists = listOf(
                                com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem(10, "Verify lockout/tagout isolation completed", type = "01", required = true, completed = true, yesNo = "Y", equipmentCode = "EQ-1001"),
                                com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem(20, "Confirm shaft coupling alignment within spec", type = "02", required = true, completed = true, yesNo = "Y", equipmentCode = "EQ-1001"),
                                com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem(30, "Record visual inspection finding on mechanical seal", type = "03", possibleFindings = findingsList, finding = "OK", completed = true, equipmentCode = "EQ-1001"),
                                com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem(40, "Measure bearing housing temperature", type = "04", uom = "°C", numericValue = 72.5, completed = true, equipmentCode = "EQ-1001")
                            )
                        ),
                        com.example.kotlin_cern_light_offline_rewrite.model.Activity(
                            activityCode = "20",
                            description = "Electrical & Motor Winding Testing",
                            trade = "ELEC",
                            estimatedHours = 1.5,
                            bookedHours = 0.5,
                            checklists = listOf(
                                com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem(1, "Measure motor winding insulation resistance (MOhm)", type = "04", uom = "MOHM", numericValue = 850.0, completed = true, equipmentCode = "EQ-1001"),
                                com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem(2, "Check earth bonding integrity", type = "01", required = true, completed = true, yesNo = "Y", equipmentCode = "EQ-1001")
                            )
                        )
                    )
                ),
                WorkOrder(
                    code = "WO-1001",
                    description = "Drive Motor 75kW Lubrication & Seal Check",
                    equipmentCode = "EQP-01",
                    equipmentDesc = "Centrifugal Water Pump A",
                    department = "MECH",
                    locationCode = "LOC-BLDG-101",
                    status = "R",
                    statusDesc = "R - Released",
                    type = "PM",
                    priority = "H",
                    scheduledStart = "2026-11-20",
                    organization = "PLANT_01",
                    assignedTo = "ADMIN",
                    activities = listOf(
                        com.example.kotlin_cern_light_offline_rewrite.model.Activity(
                            activityCode = "10",
                            description = "LOTO & Drain Inspection",
                            trade = "MECH",
                            checklists = listOf(
                                com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem(1, "Isolate pump electrical feed and apply LOTO padlock", type = "01", required = true, completed = true, yesNo = "Y", equipmentCode = "EQP-01"),
                                com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem(2, "Depressurize and drain pump casing to waste pit", type = "01", required = true, completed = true, yesNo = "Y", equipmentCode = "EQP-01")
                            )
                        ),
                        com.example.kotlin_cern_light_offline_rewrite.model.Activity(
                            activityCode = "30",
                            description = "Pressure Testing",
                            trade = "MECH",
                            checklists = listOf(
                                com.example.kotlin_cern_light_offline_rewrite.model.ChecklistItem(1, "Hold 16 bar test pressure for 15 minutes", type = "04", uom = "BAR", numericValue = 16.0, completed = false, equipmentCode = "EQP-01")
                            )
                        )
                    )
                )
            )
        )
    }

    private fun persistIfEnabled() {
        if (!persistToPlatform) return
        try {
            PlatformStorage.saveString(activeSnapshotStorageKey(), exportSnapshotJson())
        } catch (_: Throwable) {
        }
    }

    fun setOnline(online: Boolean) {
        _isOnline.value = online
    }

    fun setSyncing(syncing: Boolean) {
        _isSyncing.value = syncing
    }

    // =========================================================================
    // Auto-Increment Sequence Engine
    // =========================================================================

    fun setSequence(entityType: String, currentValue: Int) {
        val canonicalKey = normalizeSequenceKey(entityType)
        val current = _sequences.value.toMutableMap()
        current[canonicalKey] = currentValue
        _sequences.value = current
        persistIfEnabled()
    }

    fun getNextSequence(entityType: String): String {
        val canonicalKey = normalizeSequenceKey(entityType)
        val current = _sequences.value.toMutableMap()
        var nextVal = (current[canonicalKey] ?: 1000) + 1
        var candidate = formatSequence(canonicalKey, nextVal)
        while (sequenceKeyExists(canonicalKey, candidate)) {
            nextVal += 1
            candidate = formatSequence(canonicalKey, nextVal)
        }
        current[canonicalKey] = nextVal
        _sequences.value = current
        persistIfEnabled()
        return candidate
    }

    private fun formatSequence(canonicalKey: String, seqNum: Int): String = when (canonicalKey) {
        "workorders" -> "WO-$seqNum"
        "assets" -> "AST-$seqNum"
        "positions" -> "POS-$seqNum"
        "systems" -> "SYS-$seqNum"
        "locations" -> "LOC-$seqNum"
        "parts" -> "PRT-$seqNum"
        "lots" -> "LOT-$seqNum"
        "nonconformities" -> "NCR-$seqNum"
        "revisions" -> "REV-$seqNum"
        else -> "${canonicalKey.uppercase()}-$seqNum"
    }

    private fun sequenceKeyExists(canonicalKey: String, candidate: String): Boolean = when (canonicalKey) {
        "workorders" -> _workOrders.value.containsKey(candidate)
        "assets" -> _equipmentMap.value.containsKey(candidate)
        "positions" -> _positions.value.containsKey(candidate)
        "systems" -> _systems.value.containsKey(candidate)
        "locations" -> _locations.value.containsKey(candidate)
        "parts" -> _parts.value.containsKey(candidate)
        "lots" -> _partLots.value.values.any { it.lotCode == candidate }
        "nonconformities" -> _ncrs.value.containsKey(candidate)
        "revisions" -> _equipmentRevisions.value.containsKey(candidate)
        else -> false
    }

    private fun normalizeSequenceKey(entityType: String): String {
        return when (entityType.trim().lowercase()) {
            "workorders", "workorder", "evnt", "wo" -> "workorders"
            "assets", "asset", "a", "ast" -> "assets"
            "positions", "position", "p", "pos" -> "positions"
            "systems", "system", "s", "sys" -> "systems"
            "locations", "location", "l", "loc" -> "locations"
            "parts", "part", "prt" -> "parts"
            "lots", "lot" -> "lots"
            "nonconformities", "ncrs", "ncr", "nocf", "ncnc" -> "nonconformities"
            "revisions", "revision", "rev", "oseqrv" -> "revisions"
            else -> entityType.trim().lowercase()
        }
    }

    // =========================================================================
    // @prefix Auto-Code Generator
    // =========================================================================

    fun isCodePrefix(code: String): Boolean = code.startsWith("@")

    fun resolveCodeOrNextPrefix(rawCode: String, entityType: String): String {
        val trimmed = rawCode.trim()
        if (!isCodePrefix(trimmed)) return trimmed
        val prefix = trimmed.substring(1)
        if (prefix.isBlank()) {
            throw IllegalArgumentException("Wrong code provided after '@'")
        }
        val existingCodes = when (normalizeSequenceKey(entityType)) {
            "assets" -> _equipmentMap.value.keys
            "positions" -> _positions.value.keys
            "systems" -> _systems.value.keys
            "locations" -> _locations.value.keys
            "parts" -> _parts.value.keys
            "workorders" -> _workOrders.value.keys
            else -> _equipmentMap.value.keys
        }
        val numericMatches = existingCodes
            .filter { it.startsWith(prefix) }
            .mapNotNull { candidate ->
                val suffix = candidate.substring(prefix.length)
                if (suffix.isNotEmpty() && suffix.all { ch -> ch.isDigit() }) {
                    suffix.toIntOrNull()?.let { value -> value to suffix.length }
                } else {
                    null
                }
            }
        val highest = numericMatches.maxByOrNull { it.first }
        return if (highest != null) {
            val nextNum = highest.first + 1
            prefix + nextNum.toString().padStart(highest.second, '0')
        } else {
            "${prefix}0001"
        }
    }

    // =========================================================================
    // Bulk Grid Hydration Methods (recordMutation = false semantics)
    // =========================================================================

    fun putWorkOrders(list: List<WorkOrder>) {
        val current = _workOrders.value.toMutableMap()
        for (wo in list) {
            val existing = current[wo.code]
            if (existing != null) {
                current[wo.code] = wo.copy(
                    activities = wo.activities.ifEmpty { existing.activities },
                    comments = wo.comments.ifEmpty { existing.comments },
                    additionalCosts = wo.additionalCosts.ifEmpty { existing.additionalCosts },
                    partUsages = wo.partUsages.ifEmpty { existing.partUsages },
                    watchers = wo.watchers.ifEmpty { existing.watchers },
                    customFields = wo.customFields.ifEmpty { existing.customFields }
                )
            } else {
                current[wo.code] = wo
            }
        }
        _workOrders.value = current
        persistIfEnabled()
    }

    fun putEquipmentList(list: List<Equipment>) {
        val current = _equipmentMap.value.toMutableMap()
        for (eq in list) {
            val existing = current[eq.code]
            if (existing != null) {
                current[eq.code] = eq.copy(
                    associatedParts = eq.associatedParts.ifEmpty { existing.associatedParts },
                    revisions = eq.revisions.ifEmpty { existing.revisions },
                    customFields = eq.customFields.ifEmpty { existing.customFields }
                )
            } else {
                current[eq.code] = eq
            }
        }
        _equipmentMap.value = current
        persistIfEnabled()
    }

    fun putPositions(list: List<Position>) {
        val current = _positions.value.toMutableMap()
        for (pos in list) {
            current[pos.code] = pos
        }
        _positions.value = current
        persistIfEnabled()
    }

    fun putSystems(list: List<SystemEntity>) {
        val current = _systems.value.toMutableMap()
        for (sys in list) {
            current[sys.code] = sys
        }
        _systems.value = current
        persistIfEnabled()
    }

    fun putLocations(list: List<Location>) {
        val current = _locations.value.toMutableMap()
        for (loc in list) {
            current[loc.code] = loc
        }
        _locations.value = current
        persistIfEnabled()
    }

    fun putNcrs(list: List<NonConformity>) {
        val current = _ncrs.value.toMutableMap()
        for (ncr in list) {
            val existing = current[ncr.code]
            if (existing != null && ncr.observations.isEmpty() && existing.observations.isNotEmpty()) {
                current[ncr.code] = ncr.copy(observations = existing.observations)
            } else {
                current[ncr.code] = ncr
            }
        }
        _ncrs.value = current
        persistIfEnabled()
    }

    fun putParts(list: List<Part>) {
        val current = _parts.value.toMutableMap()
        for (part in list) {
            current[part.code] = part
        }
        _parts.value = current
        persistIfEnabled()
    }

    fun putPartLots(list: List<PartLot>) {
        val current = _partLots.value.toMutableMap()
        for (lot in list) {
            current[lotCompositeKey(lot.partCode, lot.lotCode)] = lot
        }
        _partLots.value = current
        persistIfEnabled()
    }

    private fun lotCompositeKey(partCode: String, lotCode: String): String {
        return if (partCode.isNotBlank()) "$partCode#$lotCode" else lotCode
    }

    // =========================================================================
    // Single Entity Put / Get Methods
    // =========================================================================

    fun putWorkOrder(wo: WorkOrder, recordMutation: Boolean = true) {
        val current = _workOrders.value.toMutableMap()
        current[wo.code] = wo
        _workOrders.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.SAVE_WORK_ORDER,
                targetId = wo.code,
                description = "Save Work Order ${wo.code}: ${wo.description}",
                payloadJson = snapshotJson.encodeToString(wo)
            )
        }
        persistIfEnabled()
    }

    fun getWorkOrder(code: String): WorkOrder? = _workOrders.value[code]

    fun putEquipment(eq: Equipment, recordMutation: Boolean = true) {
        val resolvedCode = resolveCodeOrNextPrefix(eq.code, "assets")
        val resolvedEq = if (resolvedCode != eq.code) eq.copy(code = resolvedCode) else eq
        val current = _equipmentMap.value.toMutableMap()
        current[resolvedEq.code] = resolvedEq
        _equipmentMap.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.SAVE_EQUIPMENT,
                targetId = resolvedEq.code,
                description = "Save Equipment ${resolvedEq.code}: ${resolvedEq.description}",
                payloadJson = snapshotJson.encodeToString(resolvedEq)
            )
        }
        persistIfEnabled()
    }

    fun getEquipment(code: String): Equipment? = _equipmentMap.value[code]

    fun putPosition(pos: Position, recordMutation: Boolean = true) {
        val resolvedCode = resolveCodeOrNextPrefix(pos.code, "positions")
        val resolvedPos = if (resolvedCode != pos.code) pos.copy(code = resolvedCode) else pos
        val current = _positions.value.toMutableMap()
        current[resolvedPos.code] = resolvedPos
        _positions.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.SAVE_POSITION,
                targetId = resolvedPos.code,
                description = "Save Position ${resolvedPos.code}: ${resolvedPos.description}",
                payloadJson = snapshotJson.encodeToString(resolvedPos)
            )
        }
        persistIfEnabled()
    }

    fun getPosition(code: String): Position? = _positions.value[code]

    fun putSystem(sys: SystemEntity, recordMutation: Boolean = true) {
        val resolvedCode = resolveCodeOrNextPrefix(sys.code, "systems")
        val resolvedSys = if (resolvedCode != sys.code) sys.copy(code = resolvedCode) else sys
        val current = _systems.value.toMutableMap()
        current[resolvedSys.code] = resolvedSys
        _systems.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.SAVE_SYSTEM,
                targetId = resolvedSys.code,
                description = "Save System ${resolvedSys.code}: ${resolvedSys.description}",
                payloadJson = snapshotJson.encodeToString(resolvedSys)
            )
        }
        persistIfEnabled()
    }

    fun getSystem(code: String): SystemEntity? = _systems.value[code]

    fun putLocation(loc: Location, recordMutation: Boolean = true) {
        val resolvedCode = resolveCodeOrNextPrefix(loc.code, "locations")
        val resolvedLoc = if (resolvedCode != loc.code) loc.copy(code = resolvedCode) else loc
        val current = _locations.value.toMutableMap()
        current[resolvedLoc.code] = resolvedLoc
        _locations.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.SAVE_LOCATION,
                targetId = resolvedLoc.code,
                description = "Save Location ${resolvedLoc.code}: ${resolvedLoc.description}",
                payloadJson = snapshotJson.encodeToString(resolvedLoc)
            )
        }
        persistIfEnabled()
    }

    fun getLocation(code: String): Location? = _locations.value[code]

    fun putNcr(ncr: NonConformity, recordMutation: Boolean = true) {
        val current = _ncrs.value.toMutableMap()
        current[ncr.code] = ncr
        _ncrs.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.SAVE_NCR,
                targetId = ncr.code,
                description = "Save NCR ${ncr.code}: ${ncr.description}",
                payloadJson = snapshotJson.encodeToString(ncr)
            )
        }
        persistIfEnabled()
    }

    fun getNcr(code: String): NonConformity? = _ncrs.value[code]

    fun putPart(part: Part, recordMutation: Boolean = true) {
        val resolvedCode = resolveCodeOrNextPrefix(part.code, "parts")
        val resolvedPart = if (resolvedCode != part.code) part.copy(code = resolvedCode) else part
        val current = _parts.value.toMutableMap()
        current[resolvedPart.code] = resolvedPart
        _parts.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.SAVE_PART,
                targetId = resolvedPart.code,
                description = "Save Part ${resolvedPart.code}: ${resolvedPart.description}",
                payloadJson = snapshotJson.encodeToString(resolvedPart)
            )
        }
        persistIfEnabled()
    }

    fun getPart(code: String): Part? = _parts.value[code]

    fun putPartLot(lot: PartLot, recordMutation: Boolean = true) {
        val current = _partLots.value.toMutableMap()
        current[lotCompositeKey(lot.partCode, lot.lotCode)] = lot
        _partLots.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.SAVE_PART_LOT,
                targetId = lot.lotCode,
                description = "Save Part Lot ${lot.lotCode} (Part: ${lot.partCode})",
                payloadJson = snapshotJson.encodeToString(lot)
            )
        }
        persistIfEnabled()
    }

    fun getPartLot(lotCode: String, partCode: String = ""): PartLot? {
        if (partCode.isNotBlank()) {
            _partLots.value[lotCompositeKey(partCode, lotCode)]?.let { return it }
        }
        return _partLots.value[lotCode] ?: _partLots.value.values.find { it.lotCode == lotCode }
    }

    fun getAllPartsAssociated(): List<PartAssociated> {
        val fromEquipment = _equipmentMap.value.values.flatMap { eq ->
            eq.associatedParts.map { assoc ->
                if (assoc.equipmentCode == null) assoc.copy(equipmentCode = eq.code) else assoc
            }
        }
        val fromCatalog = _parts.value.values.map { p ->
            PartAssociated(
                partCode = p.code,
                description = p.description,
                quantity = p.onHandQty,
                uom = p.uom
            )
        }
        return (fromCatalog + fromEquipment).distinctBy { it.partCode }
    }

    fun addPartAssociation(equipmentCode: String, assoc: PartAssociated, recordMutation: Boolean = true) {
        val eq = _equipmentMap.value[equipmentCode] ?: return
        val normalized = assoc.copy(equipmentCode = equipmentCode)
        val updatedList = eq.associatedParts.filterNot { it.partCode == assoc.partCode } + normalized
        val current = _equipmentMap.value.toMutableMap()
        current[equipmentCode] = eq.copy(associatedParts = updatedList)
        _equipmentMap.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.ADD_PART_ASSOCIATION,
                targetId = equipmentCode,
                description = "Associate part ${assoc.partCode} (${assoc.quantity} ${assoc.uom}) to $equipmentCode",
                payloadJson = snapshotJson.encodeToString(normalized)
            )
        }
        persistIfEnabled()
    }

    // =========================================================================
    // NCR Observations
    // =========================================================================

    fun addNcrObservation(ncrCode: String, observation: NcrObservation, recordMutation: Boolean = true) {
        val ncr = _ncrs.value[ncrCode] ?: return
        val obs = if (observation.observationDate.isBlank()) {
            observation.copy(ncrCode = ncrCode, observationDate = currentTimestamp())
        } else {
            observation.copy(ncrCode = ncrCode)
        }
        val updated = ncr.copy(observations = ncr.observations + obs)
        val current = _ncrs.value.toMutableMap()
        current[ncrCode] = updated
        _ncrs.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.ADD_NCR_OBSERVATION,
                targetId = ncrCode,
                description = "Add Observation to $ncrCode: ${obs.note.take(40)}",
                payloadJson = snapshotJson.encodeToString(obs)
            )
        }
        persistIfEnabled()
    }

    // =========================================================================
    // Work Order Watchers
    // =========================================================================

    fun addWatcher(woCode: String, watcher: Watcher, recordMutation: Boolean = true) {
        val wo = _workOrders.value[woCode] ?: return
        if (wo.watchers.any { it.userCode.equals(watcher.userCode, ignoreCase = true) }) return
        val current = _workOrders.value.toMutableMap()
        current[woCode] = wo.copy(watchers = wo.watchers + watcher)
        _workOrders.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.ADD_WATCHER,
                targetId = woCode,
                description = "Add watcher ${watcher.userCode} to WO $woCode",
                payloadJson = snapshotJson.encodeToString(watcher)
            )
        }
        persistIfEnabled()
    }

    fun removeWatcher(woCode: String, userCode: String, recordMutation: Boolean = true) {
        val wo = _workOrders.value[woCode] ?: return
        val updatedWatchers = wo.watchers.filterNot { it.userCode.equals(userCode, ignoreCase = true) }
        if (updatedWatchers.size == wo.watchers.size) return
        val current = _workOrders.value.toMutableMap()
        current[woCode] = wo.copy(watchers = updatedWatchers)
        _workOrders.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.REMOVE_WATCHER,
                targetId = woCode,
                description = "Remove watcher $userCode from WO $woCode",
                payloadJson = """{"woCode":"$woCode","userCode":"$userCode"}"""
            )
        }
        persistIfEnabled()
    }

    // =========================================================================
    // Additional Costs & Part Usage
    // =========================================================================

    fun addAdditionalCost(woCode: String, cost: AdditionalCost, recordMutation: Boolean = true) {
        val wo = _workOrders.value[woCode] ?: return
        val normalized = cost.copy(
            workOrderCode = woCode,
            date = cost.date.ifBlank { currentTimestamp() }
        )
        val current = _workOrders.value.toMutableMap()
        current[woCode] = wo.copy(additionalCosts = wo.additionalCosts + normalized)
        _workOrders.value = current
        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.ADD_ADDITIONAL_COST,
                targetId = woCode,
                description = "Additional cost ${normalized.costDescription} (${normalized.cost}) on WO $woCode",
                payloadJson = snapshotJson.encodeToString(normalized)
            )
        }
        persistIfEnabled()
    }

    fun initPartUsageDefault(woCode: String): PartUsageEntry {
        val wo = _workOrders.value[woCode]
        val defaultActivity = if (wo != null && wo.activities.size == 1) {
            wo.activities.first().activityCode
        } else {
            ""
        }
        return PartUsageEntry(
            id = "PU-INIT-${woCode}",
            workOrderCode = woCode,
            activityCode = defaultActivity,
            transactionType = "ISSUE",
            partCode = "",
            assetCode = wo?.equipmentCode,
            quantity = 1.0
        )
    }

    fun addPartUsage(woCode: String, usage: PartUsageEntry, recordMutation: Boolean = true) {
        val wo = _workOrders.value[woCode] ?: return
        val normalized = usage.copy(
            workOrderCode = woCode,
            date = usage.date.ifBlank { currentTimestamp() }
        )
        val current = _workOrders.value.toMutableMap()
        current[woCode] = wo.copy(partUsages = wo.partUsages + normalized)
        _workOrders.value = current

        // Adjust local inventory cache (ISSUE subtracts, RETURN adds)
        val delta = if (normalized.transactionType.equals("RETURN", ignoreCase = true)) normalized.quantity else -normalized.quantity
        _parts.value[normalized.partCode]?.let { part ->
            val partsMut = _parts.value.toMutableMap()
            partsMut[part.code] = part.copy(onHandQty = (part.onHandQty + delta).coerceAtLeast(0.0))
            _parts.value = partsMut
        }
        if (!normalized.lotCode.isNullOrBlank()) {
            getPartLot(normalized.lotCode, normalized.partCode)?.let { lot ->
                val lotsMut = _partLots.value.toMutableMap()
                lotsMut[lotCompositeKey(lot.partCode, lot.lotCode)] = lot.copy(quantity = (lot.quantity + delta).coerceAtLeast(0.0))
                _partLots.value = lotsMut
            }
        }

        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.ADD_PART_USAGE,
                targetId = woCode,
                description = "${normalized.transactionType} ${normalized.quantity} ${normalized.uom} of ${normalized.partCode} on WO $woCode",
                payloadJson = snapshotJson.encodeToString(normalized)
            )
        }
        persistIfEnabled()
    }

    // =========================================================================
    // Equipment Revisions (OSEQRV)
    // =========================================================================

    fun saveEquipmentRevision(revision: EquipmentRevision, recordMutation: Boolean = true) {
        val revCode = revision.revisionCode.ifBlank { getNextSequence("revisions") }
        val normalized = revision.copy(
            revisionCode = revCode,
            revisionDate = revision.revisionDate ?: currentTimestamp()
        )
        val revsMut = _equipmentRevisions.value.toMutableMap()
        revsMut[revCode] = normalized
        _equipmentRevisions.value = revsMut

        _equipmentMap.value[normalized.equipmentCode]?.let { eq ->
            val updatedRevs = eq.revisions.filterNot { it.revisionCode == revCode } + normalized
            val eqMut = _equipmentMap.value.toMutableMap()
            eqMut[eq.code] = eq.copy(revisions = updatedRevs)
            _equipmentMap.value = eqMut
        }

        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.SAVE_EQUIPMENT_REVISION,
                targetId = normalized.equipmentCode,
                description = "Save Revision $revCode (${normalized.statusCode}) for ${normalized.equipmentCode}",
                payloadJson = snapshotJson.encodeToString(normalized)
            )
        }
        persistIfEnabled()
    }

    fun getRevisionsForEquipment(equipmentCode: String): List<EquipmentRevision> {
        return _equipmentRevisions.value.values.filter { it.equipmentCode == equipmentCode }
    }

    // =========================================================================
    // Equipment Structure & Hierarchy Operations
    // =========================================================================

    fun attachEquipmentStructure(
        parentCode: String,
        childCode: String,
        dependent: Boolean = false,
        recordMutation: Boolean = true
    ) {
        val parentPos = _positions.value[parentCode]
        val parentSys = _systems.value[parentCode]
        val parentAsset = _equipmentMap.value[parentCode]
        val childAsset = _equipmentMap.value[childCode]

        if (parentPos != null) {
            val posMut = _positions.value.toMutableMap()
            posMut[parentPos.code] = parentPos.copy(installedAssetCode = childCode)
            _positions.value = posMut
        }

        if (childAsset != null) {
            val updatedChild = when {
                parentPos != null -> childAsset.copy(
                    parentCode = parentCode,
                    parentPositionCode = parentPos.code,
                    parentSystemCode = parentPos.systemCode ?: childAsset.parentSystemCode,
                    status = "I"
                )
                parentSys != null -> childAsset.copy(
                    parentCode = parentCode,
                    parentSystemCode = parentSys.code,
                    status = "I"
                )
                parentAsset != null -> childAsset.copy(
                    parentCode = parentCode,
                    parentAssetCode = parentAsset.code,
                    parentPositionCode = parentAsset.parentPositionCode,
                    parentSystemCode = parentAsset.parentSystemCode,
                    status = "I"
                )
                else -> childAsset.copy(parentCode = parentCode, status = "I")
            }
            val eqMut = _equipmentMap.value.toMutableMap()
            eqMut[childCode] = updatedChild
            _equipmentMap.value = eqMut
        }

        val structure = EquipmentStructure(
            parentCode = parentCode,
            childCode = childCode,
            childDescription = childAsset?.description ?: _positions.value[childCode]?.description ?: childCode,
            childType = childAsset?.type ?: "A",
            dependent = dependent
        )
        _equipmentStructures.value = _equipmentStructures.value.filterNot {
            it.parentCode == parentCode && it.childCode == childCode
        } + structure

        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.ATTACH_EQUIPMENT,
                targetId = childCode,
                description = "Attach $childCode to parent $parentCode",
                payloadJson = snapshotJson.encodeToString(structure)
            )
        }
        persistIfEnabled()
    }

    fun detachEquipmentStructure(parentCode: String, childCode: String, recordMutation: Boolean = true) {
        val parentPos = _positions.value[parentCode]
        if (parentPos != null && parentPos.installedAssetCode == childCode) {
            val posMut = _positions.value.toMutableMap()
            posMut[parentCode] = parentPos.copy(installedAssetCode = null)
            _positions.value = posMut
        }

        _equipmentMap.value[childCode]?.let { child ->
            val eqMut = _equipmentMap.value.toMutableMap()
            eqMut[childCode] = child.copy(
                parentCode = if (child.parentCode == parentCode) null else child.parentCode,
                parentAssetCode = if (child.parentAssetCode == parentCode) null else child.parentAssetCode,
                parentPositionCode = if (child.parentPositionCode == parentCode) null else child.parentPositionCode,
                parentSystemCode = if (child.parentSystemCode == parentCode) null else child.parentSystemCode
            )
            _equipmentMap.value = eqMut
        }

        _equipmentStructures.value = _equipmentStructures.value.filterNot {
            it.parentCode == parentCode && it.childCode == childCode
        }

        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.DETACH_EQUIPMENT,
                targetId = childCode,
                description = "Detach $childCode from parent $parentCode",
                payloadJson = """{"parentCode":"$parentCode","childCode":"$childCode"}"""
            )
        }
        persistIfEnabled()
    }

    /**
     * Ported from EquipmentReplacementService.collectDetachableEquipment:
     * Recursively collects dependent child assets/positions that are attached to a parent position
     * beneath the given equipment hierarchy root.
     */
    fun collectDetachableEquipment(oldCode: String, visited: MutableSet<String> = mutableSetOf()): Map<String, String> {
        if (!visited.add(oldCode)) return emptyMap()
        val rootEq = _equipmentMap.value[oldCode]
        val detached = linkedMapOf<String, String>()
        val directChildStructures = _equipmentStructures.value.filter { it.parentCode == oldCode }
        val dependentStructureCodes = directChildStructures
            .filter { it.dependent && (it.childType == "A" || it.childType == "P") }
            .map { it.childCode }
        val directChildEquipments = getEquipmentChildren(oldCode)

        val candidateCodes = (dependentStructureCodes + directChildEquipments.map { it.code }).distinct()
        for (childCode in candidateCodes) {
            val childEq = _equipmentMap.value[childCode]
            val explicitDependent = directChildStructures.firstOrNull { it.childCode == childCode }?.dependent
            val isDependent = explicitDependent ?: (directChildEquipments.any { it.code == childCode })
            val posCode = childEq?.parentPositionCode
            if (isDependent && (rootEq?.type == "A" || rootEq == null) && !posCode.isNullOrBlank()) {
                detached[childCode] = posCode
            }
            detached.putAll(collectDetachableEquipment(childCode, visited))
        }
        return detached
    }

    fun replaceEquipmentStructure(
        oldCode: String,
        newCode: String,
        mode: String = "Standard",
        oldStatus: String = "D",
        newStatus: String = "I",
        recordMutation: Boolean = true
    ) {
        val resolvedMode = mode.ifBlank { "Standard" }
        require(resolvedMode == "Standard" || resolvedMode == "Swapping") {
            "Invalid Replacement Mode. Valid values: [Standard, Swapping]"
        }

        val oldEq = _equipmentMap.value[oldCode]
        val newEq = _equipmentMap.value[newCode]

        if (resolvedMode == "Swapping" && getEquipmentChildren(newCode).isNotEmpty()) {
            throw IllegalArgumentException(
                "The new equipment is not at the bottom of a Hierarchy. Swap option cannot be executed"
            )
        }

        val detachableChildren = if (resolvedMode == "Standard") {
            collectDetachableEquipment(oldCode)
        } else {
            emptyMap()
        }

        val eqMut = _equipmentMap.value.toMutableMap()
        if (oldEq != null) {
            eqMut[oldCode] = oldEq.copy(
                status = oldStatus,
                parentCode = null,
                parentAssetCode = null,
                parentPositionCode = null,
                parentSystemCode = null
            )
        }
        if (newEq != null) {
            eqMut[newCode] = newEq.copy(
                status = newStatus,
                parentCode = oldEq?.parentCode ?: newEq.parentCode,
                parentAssetCode = oldEq?.parentAssetCode ?: newEq.parentAssetCode,
                parentPositionCode = oldEq?.parentPositionCode ?: newEq.parentPositionCode,
                parentSystemCode = oldEq?.parentSystemCode ?: newEq.parentSystemCode,
                location = oldEq?.location ?: newEq.location
            )
        }

        if (resolvedMode == "Standard") {
            // Detach dependent child assets/positions from their parent positions
            detachableChildren.keys.forEach { childCode ->
                eqMut[childCode]?.let { childEq ->
                    eqMut[childCode] = childEq.copy(
                        parentPositionCode = null,
                        parentCode = if (childEq.parentCode == detachableChildren[childCode]) null else childEq.parentCode
                    )
                }
            }
        } else {
            // Swapping: direct children of oldCode become children of newCode
            getEquipmentChildren(oldCode).forEach { childEq ->
                eqMut[childEq.code]?.let { cur ->
                    eqMut[childEq.code] = cur.copy(
                        parentCode = if (cur.parentCode == oldCode) newCode else cur.parentCode,
                        parentAssetCode = if (cur.parentAssetCode == oldCode) newCode else cur.parentAssetCode,
                        parentPositionCode = if (cur.parentPositionCode == oldCode) newCode else cur.parentPositionCode
                    )
                }
            }
        }
        _equipmentMap.value = eqMut

        // Transfer installedAssetCode on any Position holding oldCode (and clear detachable children positions in Standard mode)
        val posMut = _positions.value.toMutableMap()
        for ((posCode, pos) in posMut) {
            if (pos.installedAssetCode == oldCode) {
                posMut[posCode] = pos.copy(installedAssetCode = newCode)
            } else if (resolvedMode == "Standard" && detachableChildren[pos.installedAssetCode] == posCode) {
                posMut[posCode] = pos.copy(installedAssetCode = null)
            }
        }
        _positions.value = posMut

        // Update structure links according to replacement mode
        _equipmentStructures.value = _equipmentStructures.value.mapNotNull { st ->
            when {
                resolvedMode == "Standard" && detachableChildren[st.childCode] == st.parentCode -> null
                resolvedMode == "Standard" && st.childCode == oldCode -> st.copy(
                    childCode = newCode,
                    childDescription = newEq?.description ?: newCode
                )
                resolvedMode == "Swapping" && st.childCode == newCode -> null
                resolvedMode == "Swapping" && st.childCode == oldCode -> st.copy(
                    childCode = newCode,
                    childDescription = newEq?.description ?: newCode
                )
                resolvedMode == "Swapping" && st.parentCode == oldCode -> st.copy(parentCode = newCode)
                else -> st
            }
        }

        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.REPLACE_EQUIPMENT,
                targetId = oldCode,
                description = "Replace equipment $oldCode with $newCode ($resolvedMode)",
                payloadJson = """{"oldEquipment":"$oldCode","newEquipment":"$newCode","mode":"$resolvedMode","oldStatus":"$oldStatus","newStatus":"$newStatus"}"""
            )
        }
        persistIfEnabled()
    }

    fun getEquipmentChildren(parentCode: String): List<Equipment> {
        val linkedByParentField = _equipmentMap.value.values.filter {
            it.parentCode == parentCode ||
            it.parentAssetCode == parentCode ||
            it.parentPositionCode == parentCode ||
            it.parentSystemCode == parentCode
        }
        val posInstalled = _positions.value[parentCode]?.installedAssetCode?.let { _equipmentMap.value[it] }
        val fromStructures = _equipmentStructures.value
            .filter { it.parentCode == parentCode }
            .mapNotNull { _equipmentMap.value[it.childCode] }
        return (linkedByParentField + listOfNotNull(posInstalled) + fromStructures).distinctBy { it.code }
    }

    // =========================================================================
    // Checklist Follow-up WO Generation
    // =========================================================================

    fun createFollowUpWorkOrderFromChecklist(woCode: String, actCode: String, sequence: Int): WorkOrder {
        val sourceWo = _workOrders.value[woCode]
        val chk = sourceWo?.activities
            ?.find { it.activityCode == actCode || it.checklists.any { c -> c.sequence == sequence } }
            ?.checklists?.find { it.sequence == sequence }

        val newCode = getNextSequence("workorders")
        val followUpWo = WorkOrder(
            code = newCode,
            description = if (chk != null) "Follow-up: ${chk.description} (from $woCode)" else "Follow-up Work Order (from $woCode)",
            equipmentCode = chk?.equipmentCode ?: sourceWo?.equipmentCode,
            equipmentDesc = chk?.equipmentDesc ?: sourceWo?.equipmentDesc,
            department = sourceWo?.department,
            locationCode = sourceWo?.locationCode,
            status = "R",
            statusDesc = "R - Released",
            type = "CORR",
            priority = sourceWo?.priority ?: "H",
            organization = sourceWo?.organization ?: "",
            assignedTo = sourceWo?.assignedTo
        )

        // Link follow-up WO code back onto checklist item if present
        if (sourceWo != null && chk != null) {
            val updatedActs = sourceWo.activities.map { act ->
                if (act.activityCode == actCode || act.checklists.any { c -> c.sequence == sequence }) {
                    val updatedChks = act.checklists.map { item ->
                        if (item.sequence == sequence) item.copy(followUpWoCode = newCode) else item
                    }
                    act.copy(checklists = updatedChks)
                } else act
            }
            val wosMut = _workOrders.value.toMutableMap()
            wosMut[woCode] = sourceWo.copy(activities = updatedActs)
            _workOrders.value = wosMut
        }

        putWorkOrder(followUpWo, recordMutation = true)
        addOutboxMutationInternal(
            type = MutationType.CREATE_FOLLOWUP_WO,
            targetId = newCode,
            description = "Follow-up WO $newCode from $woCode checklist #$sequence",
            payloadJson = snapshotJson.encodeToString(followUpWo)
        )
        persistIfEnabled()
        return followUpWo
    }

    // =========================================================================
    // Polymorphic Entity Comments (EVNT, OBJ, PART, NOCF)
    // =========================================================================

    fun addEntityComment(
        entityType: String,
        entityCode: String,
        text: String,
        user: String = "ADMIN",
        recordMutation: Boolean = true
    ): EntityComment {
        val existingForEntity = _entityComments.value.filter {
            it.entityType.equals(entityType, ignoreCase = true) && it.entityCode == entityCode
        }
        val nextLine = (existingForEntity.maxOfOrNull { it.line } ?: 0) + 1
        val nowStr = currentTimestamp()
        val comment = EntityComment(
            id = "CMT-${entityType.uppercase()}-$entityCode-$nextLine-${(100..999).random()}",
            entityType = entityType.uppercase(),
            entityCode = entityCode,
            line = nextLine,
            text = text,
            user = user,
            date = nowStr
        )
        _entityComments.value = _entityComments.value + comment

        // Keep WorkOrder.comments synchronized when entityType == EVNT
        if (entityType.equals("EVNT", ignoreCase = true)) {
            _workOrders.value[entityCode]?.let { wo ->
                val woComment = WorkOrderComment(
                    line = nextLine,
                    text = text,
                    user = user,
                    date = nowStr
                )
                val wosMut = _workOrders.value.toMutableMap()
                wosMut[woCodeOrCode(wo)] = wo.copy(comments = wo.comments + woComment)
                _workOrders.value = wosMut
            }
        }

        if (recordMutation) {
            addOutboxMutationInternal(
                type = MutationType.ADD_COMMENT,
                targetId = entityCode,
                description = "Add comment [$entityType] on $entityCode: $text",
                payloadJson = snapshotJson.encodeToString(comment)
            )
        }
        persistIfEnabled()
        return comment
    }

    private fun woCodeOrCode(wo: WorkOrder) = wo.code

    fun getEntityComments(entityType: String, entityCode: String): List<EntityComment> {
        return _entityComments.value.filter {
            it.entityType.equals(entityType, ignoreCase = true) && it.entityCode == entityCode
        }
    }

    fun addComment(woCode: String, text: String, user: String = "ADMIN") {
        addEntityComment(entityType = "EVNT", entityCode = woCode, text = text, user = user, recordMutation = true)
    }

    // =========================================================================
    // Global Search Across All Cached Entities
    // =========================================================================

    fun searchGlobal(query: String): List<GlobalSearchResult> {
        val q = query.trim().lowercase()
        val results = mutableListOf<GlobalSearchResult>()

        _workOrders.value.values.forEach { wo ->
            if (q.isEmpty() || wo.code.lowercase().contains(q) || wo.description.lowercase().contains(q) || (wo.equipmentCode?.lowercase()?.contains(q) == true)) {
                results.add(GlobalSearchResult(wo.code, wo.description, "WORKORDER", wo.status))
            }
        }
        _equipmentMap.value.values.forEach { eq ->
            if (q.isEmpty() || eq.code.lowercase().contains(q) || eq.description.lowercase().contains(q) || (eq.location?.lowercase()?.contains(q) == true)) {
                results.add(GlobalSearchResult(eq.code, eq.description, "ASSET", eq.status))
            }
        }
        _positions.value.values.forEach { pos ->
            if (q.isEmpty() || pos.code.lowercase().contains(q) || pos.description.lowercase().contains(q)) {
                results.add(GlobalSearchResult(pos.code, pos.description, "POSITION", pos.status))
            }
        }
        _systems.value.values.forEach { sys ->
            if (q.isEmpty() || sys.code.lowercase().contains(q) || sys.description.lowercase().contains(q)) {
                results.add(GlobalSearchResult(sys.code, sys.description, "SYSTEM", sys.status))
            }
        }
        _locations.value.values.forEach { loc ->
            if (q.isEmpty() || loc.code.lowercase().contains(q) || loc.description.lowercase().contains(q)) {
                results.add(GlobalSearchResult(loc.code, loc.description, "LOCATION", null))
            }
        }
        _ncrs.value.values.forEach { ncr ->
            if (q.isEmpty() || ncr.code.lowercase().contains(q) || ncr.description.lowercase().contains(q) || ncr.equipmentCode.lowercase().contains(q)) {
                results.add(GlobalSearchResult(ncr.code, ncr.description, "NCR", ncr.status))
            }
        }
        _parts.value.values.forEach { part ->
            if (q.isEmpty() || part.code.lowercase().contains(q) || part.description.lowercase().contains(q)) {
                results.add(GlobalSearchResult(part.code, part.description, "PART", part.trackingType))
            }
        }
        _partLots.value.values.forEach { lot ->
            if (q.isEmpty() || lot.lotCode.lowercase().contains(q) || lot.partCode.lowercase().contains(q) || lot.description.lowercase().contains(q)) {
                results.add(GlobalSearchResult("${lot.lotCode} (${lot.partCode})", lot.description, "LOT", lot.statusCode))
            }
        }

        return results
    }

    // =========================================================================
    // Outbox & Sync Logs
    // =========================================================================

    fun addOutboxMutation(
        type: MutationType,
        targetId: String,
        description: String,
        payloadJson: String
    ): OutboxMutation {
        val m = addOutboxMutationInternal(type, targetId, description, payloadJson)
        persistIfEnabled()
        return m
    }

    private fun addOutboxMutationInternal(
        type: MutationType,
        targetId: String,
        description: String,
        payloadJson: String
    ): OutboxMutation {
        val mutation = OutboxMutation(
            id = "MUT-" + (1000..99999).random(),
            mutationType = type,
            targetId = targetId,
            description = description,
            payloadJson = payloadJson,
            timestamp = currentTimestamp(),
            status = SyncStatus.PENDING,
            actorUsername = activeUserIdentity?.username,
            actorEmployeeId = activeUserIdentity?.employeeId,
            actorOid = activeUserIdentity?.oid,
            actorAuthMode = activeAuthMode?.name
        )
        _outbox.value = _outbox.value + mutation
        return mutation
    }

    fun getPendingMutations(): List<OutboxMutation> {
        return _outbox.value.filter { it.status == SyncStatus.PENDING || it.status == SyncStatus.FAILED }
    }

    fun removeOutboxMutation(id: String) {
        _outbox.value = _outbox.value.filter { it.id != id }
        persistIfEnabled()
    }

    fun updateMutationStatus(id: String, status: SyncStatus, error: String? = null) {
        _outbox.value = _outbox.value.map {
            if (it.id == id) {
                it.copy(
                    status = status,
                    retryCount = if (status == SyncStatus.FAILED) it.retryCount + 1 else it.retryCount,
                    lastError = error
                )
            } else it
        }
        persistIfEnabled()
    }

    fun addSyncLog(description: String, success: Boolean, message: String) {
        val log = SyncLogEntry(
            id = "LOG-" + (1000..99999).random(),
            timestamp = currentTimestamp(),
            description = description,
            success = success,
            message = message,
            actorUsername = activeUserIdentity?.username,
            actorEmployeeId = activeUserIdentity?.employeeId,
            actorOid = activeUserIdentity?.oid,
            actorAuthMode = activeAuthMode?.name
        )
        _syncLogs.value = listOf(log) + _syncLogs.value.take(49)
    }

    fun updateChecklistLocally(
        woCode: String,
        actCode: String,
        sequence: Int,
        completed: Boolean,
        yesNo: String?,
        numericValue: Double?,
        finding: String?,
        performedBy: String?
    ) {
        val wo = _workOrders.value[woCode] ?: return
        val updatedActs = wo.activities.map { act ->
            if (act.activityCode == actCode || wo.activities.size == 1) {
                val updatedChecklists = act.checklists.map { chk ->
                    if (chk.sequence == sequence) {
                        chk.copy(
                            completed = completed,
                            yesNo = yesNo ?: if (completed) "Y" else "N",
                            numericValue = numericValue ?: chk.numericValue,
                            finding = finding ?: chk.finding,
                            performedBy = performedBy ?: "ADMIN",
                            syncStatus = SyncStatus.PENDING
                        )
                    } else chk
                }
                act.copy(checklists = updatedChecklists)
            } else act
        }
        val current = _workOrders.value.toMutableMap()
        current[wo.code] = wo.copy(activities = updatedActs)
        _workOrders.value = current
        persistIfEnabled()
    }

    fun updateWorkOrderStatusLocally(woCode: String, newStatus: String) {
        val wo = _workOrders.value[woCode] ?: return
        val statusDesc = when (newStatus) {
            "R" -> "R - Released"
            "C" -> "C - Completed"
            "W" -> "W - Work in Progress"
            else -> newStatus
        }
        val current = _workOrders.value.toMutableMap()
        current[wo.code] = wo.copy(status = newStatus, statusDesc = statusDesc)
        _workOrders.value = current
        persistIfEnabled()
    }

    // =========================================================================
    // Snapshot Persistence Export / Import
    // =========================================================================

    fun exportSnapshotJson(): String {
        val snapshot = OfflineSnapshot(
            workOrders = _workOrders.value.values.toList(),
            equipment = _equipmentMap.value.values.toList(),
            positions = _positions.value.values.toList(),
            systems = _systems.value.values.toList(),
            locations = _locations.value.values.toList(),
            ncrs = _ncrs.value.values.toList(),
            parts = _parts.value.values.toList(),
            partLots = _partLots.value.values.toList(),
            entityComments = _entityComments.value,
            equipmentRevisions = _equipmentRevisions.value.values.toList(),
            equipmentStructures = _equipmentStructures.value,
            sequences = _sequences.value,
            outbox = _outbox.value,
            documents = _documents.value.values.toList(),
            documentAttachments = _documentAttachments.value.values.toList(),
            elementHierarchy = _elementHierarchy.value,
            lovCatalog = LookupProvider.exportCatalog()
        )
        return snapshotJson.encodeToString(snapshot)
    }

    fun persistNow() {
        persistIfEnabled()
    }

    fun importSnapshotJson(jsonStr: String) {
        val snapshot = snapshotJson.decodeFromString<OfflineSnapshot>(jsonStr)
        _workOrders.value = snapshot.workOrders.associateBy { it.code }
        _equipmentMap.value = snapshot.equipment.associateBy { it.code }
        _positions.value = snapshot.positions.associateBy { it.code }
        _systems.value = snapshot.systems.associateBy { it.code }
        _locations.value = snapshot.locations.associateBy { it.code }
        _ncrs.value = snapshot.ncrs.associateBy { it.code }
        _parts.value = snapshot.parts.associateBy { it.code }
        _partLots.value = snapshot.partLots.associateBy { lotCompositeKey(it.partCode, it.lotCode) }
        _entityComments.value = snapshot.entityComments
        _equipmentRevisions.value = snapshot.equipmentRevisions.associateBy { it.revisionCode }
        _equipmentStructures.value = snapshot.equipmentStructures
        _sequences.value = snapshot.sequences
        _outbox.value = snapshot.outbox
        if (snapshot.documents.isNotEmpty()) {
            _documents.value = snapshot.documents.associateBy { it.code }
        }
        if (snapshot.documentAttachments.isNotEmpty()) {
            _documentAttachments.value = snapshot.documentAttachments.associateBy { it.documentCode }
        }
        if (snapshot.elementHierarchy.isNotEmpty()) {
            _elementHierarchy.value = snapshot.elementHierarchy
        }
        if (snapshot.lovCatalog.isNotEmpty()) {
            LookupProvider.importCatalog(snapshot.lovCatalog)
        }
    }

    fun putDocuments(docs: List<EamDocument>) {
        if (docs.isEmpty()) return
        val current = _documents.value.toMutableMap()
        docs.forEach { current[it.code] = it }
        _documents.value = current
        persistIfEnabled()
    }

    fun saveDocumentAttachment(att: EamDocumentAttachment) {
        val current = _documentAttachments.value.toMutableMap()
        current[att.documentCode] = att
        _documentAttachments.value = current
        persistIfEnabled()
    }

    fun getDocumentAttachment(docCode: String): EamDocumentAttachment? {
        return _documentAttachments.value[docCode]
    }

    fun getDocumentsForEntity(entityType: String, entityCode: String): List<EamDocument> {
        val targetType = entityType.trim().uppercase()
        val targetCode = entityCode.trim()
        return _documents.value.values.filter {
            it.entityType.equals(targetType, ignoreCase = true) &&
            it.entityCode.equals(targetCode, ignoreCase = true)
        }
    }

    fun setElementHierarchy(nodes: List<ElementHierarchyNode>) {
        _elementHierarchy.value = nodes
        persistIfEnabled()
    }

    fun purgeUserSessionData() {
        val scopedKey = activeSnapshotStorageKey()
        resetCache()
        _documents.value = emptyMap()
        _documentAttachments.value = emptyMap()
        _syncLogs.value = emptyList()
        activeUserIdentity = null
        activeAuthMode = null
        PlatformStorage.removeKey(scopedKey)
        LookupProvider.clearAll()
    }

    fun resetCache() {
        _workOrders.value = emptyMap()
        _equipmentMap.value = emptyMap()
        _positions.value = emptyMap()
        _systems.value = emptyMap()
        _locations.value = emptyMap()
        _ncrs.value = emptyMap()
        _parts.value = emptyMap()
        _partLots.value = emptyMap()
        _entityComments.value = emptyList()
        _equipmentRevisions.value = emptyMap()
        _equipmentStructures.value = emptyList()
        _sequences.value = emptyMap()
        _outbox.value = emptyList()
        PlatformStorage.removeKey(SNAPSHOT_STORAGE_KEY)
        PlatformStorage.removeKey(activeSnapshotStorageKey())
        PlatformStorage.removeKey("eam_dark_mode")
        addSyncLog("Cache Reset", true, "Local offline cache reset.")
    }

    private fun currentTimestamp(): String {
        val now = Clock.System.now()
        val dt = now.toLocalDateTime(TimeZone.currentSystemDefault())
        return "${dt.day.toString().padStart(2, '0')}-${monthName(dt.month.ordinal + 1)}-${dt.year} ${dt.hour.toString().padStart(2, '0')}:${dt.minute.toString().padStart(2, '0')}"
    }

    private fun monthName(m: Int) = when (m) {
        1 -> "Jan"; 2 -> "Feb"; 3 -> "Mar"; 4 -> "Apr"; 5 -> "May"; 6 -> "Jun"
        7 -> "Jul"; 8 -> "Aug"; 9 -> "Sep"; 10 -> "Oct"; 11 -> "Nov"; else -> "Dec"
    }
}
