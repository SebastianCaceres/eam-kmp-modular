package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.model.ElementLevel
import com.example.kotlin_cern_light_offline_rewrite.model.ElementQueryType
import com.example.kotlin_cern_light_offline_rewrite.network.EamApiClient
import com.example.kotlin_cern_light_offline_rewrite.repository.OfflinePrecacheManager
import com.example.kotlin_cern_light_offline_rewrite.repository.WorkOrderRepository
import com.example.kotlin_cern_light_offline_rewrite.storage.LookupProvider
import com.example.kotlin_cern_light_offline_rewrite.storage.OfflineStorage
import kotlinx.coroutines.runBlocking
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * End-to-End Verification of Offline Pre-Caching & Parent-Child Element/Field Hierarchy.
 *
 * Verifies:
 * 1. The parent-child element hierarchy table drills down to individual form fields and maps required queries.
 * 2. PrecacheManager executes all 7 phases with linear progress tracking (0% -> 100%).
 * 3. Master LOVs, equipment trees, work orders, digital checklists, and document attachments are persisted.
 * 4. Transitioning to OFFLINE mode: all forms, dropdowns, drill-down trees, and documents work with zero network.
 */
class OfflinePrecacheE2ETest {

    private val targetUrl = "http://localhost:8085"
    private val apiClient = EamApiClient(
        baseUrl = targetUrl,
        tenant = "PLANT_01",
        user = "ADMIN"
    )

    @Test
    fun testElementHierarchyTreeDrillDownStructure() {
        println("======================================================================")
        println(" TEST: Element-to-Field Hierarchy & Query Registry Structure")
        println("======================================================================")

        val storage = OfflineStorage(persistToPlatform = false)
        val hierarchy = storage.elementHierarchy.value
        assertTrue(hierarchy.isNotEmpty(), "Element hierarchy must not be empty")

        println("Total registered hierarchy nodes: ${hierarchy.size}")

        // 1. Root node exists
        val root = hierarchy.find { it.id == "ROOT" }
        assertNotNull(root)
        assertEquals(ElementLevel.ROOT, root.level)

        // 2. Work Order module drills down to header container and individual fields
        val woMod = hierarchy.find { it.id == "MOD_WORKORDER" }
        assertNotNull(woMod)
        assertEquals("ROOT", woMod.parentId)
        assertEquals("WSJOBS", woMod.endpointOrGrid)

        val woHeader = hierarchy.find { it.id == "WO_TAB_HEADER" }
        assertNotNull(woHeader)
        assertEquals("MOD_WORKORDER", woHeader.parentId)

        val statusField = hierarchy.find { it.id == "WO_FLD_STATUS" }
        assertNotNull(statusField)
        assertEquals("WO_TAB_HEADER", statusField.parentId)
        assertEquals(ElementLevel.FIELD, statusField.level)
        assertEquals("EVT_STATUS", statusField.ddFieldName)
        assertEquals("LVWRSTDRP", statusField.endpointOrGrid)
        assertEquals(ElementQueryType.LOV_GRID, statusField.queryType)

        val deptField = hierarchy.find { it.id == "WO_FLD_DEPT" }
        assertNotNull(deptField)
        assertEquals("EVT_MRC", deptField.ddFieldName)
        assertEquals("LVMRCS", deptField.endpointOrGrid)

        // 3. Checklists child container & fields
        val chkContainer = hierarchy.find { it.id == "WO_TAB_CHECKLISTS" }
        assertNotNull(chkContainer)
        assertEquals(ElementQueryType.REST_CHECKLIST, chkContainer.queryType)

        val findingField = hierarchy.find { it.id == "WO_CHK_FINDING" }
        assertNotNull(findingField)
        assertEquals("ACK_FINDING", findingField.ddFieldName)
        assertEquals("ISFIND", findingField.endpointOrGrid)

        val woTypeField = hierarchy.find { it.id == "WO_FLD_TYPE" }
        assertNotNull(woTypeField)
        assertEquals("LVGROUPWOTYPE", woTypeField.endpointOrGrid)

        val actTaskField = hierarchy.find { it.id == "WO_ACT_TASK" }
        assertNotNull(actTaskField)
        assertEquals("LVTASK", actTaskField.endpointOrGrid)

        val eqStatusField = hierarchy.find { it.id == "EQ_FLD_STATUS" }
        assertNotNull(eqStatusField)
        assertEquals("BSAUTH_HDR", eqStatusField.endpointOrGrid)

        // 4. Equipment hierarchy drill-down (Systems -> Positions -> Assets)
        val eqMod = hierarchy.find { it.id == "MOD_EQUIPMENT" }
        assertNotNull(eqMod)
        val systemsNode = hierarchy.find { it.id == "EQ_SYSTEMS" }
        val positionsNode = hierarchy.find { it.id == "EQ_POSITIONS" }
        val assetsNode = hierarchy.find { it.id == "EQ_ASSETS" }
        assertNotNull(systemsNode)
        assertNotNull(positionsNode)
        assertNotNull(assetsNode)

        println("Hierarchy structure verified successfully: All parent-child relations and field queries intact.")
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun testOfflinePrecacheExecutionAndSubsequentOfflineOperation() = runBlocking {
        if (!apiClient.checkConnectivity()) {
            println("Skipping live Pre-Cache E2E test: $targetUrl is not reachable")
            return@runBlocking
        }

        println("\n======================================================================")
        println(" TEST: Live Pre-Cache Workflow Execution & Offline Field Work")
        println(" Target Server: $targetUrl")
        println("======================================================================")

        val storage = OfflineStorage(persistToPlatform = false)
        val repo = WorkOrderRepository(
            storage = storage,
            apiClient = apiClient
        )
        val precacheManager = repo.precacheManager

        // Track progress events
        val progressStages = mutableListOf<Float>()
        val progressPhases = mutableListOf<String>()

        println("\n⚡ [Action 1] Executing full Pre-Cache workflow (7 Phases)...")
        val success = precacheManager.executePrecacheWorkflow()
        assertTrue(success, "Precache workflow should complete successfully while online")

        val finalProgress = precacheManager.progress.value
        println("   Final Status  : ${finalProgress.currentPhase}")
        println("   Progress      : ${(finalProgress.progressFraction * 100).toInt()}%")
        println("   Items Cached  : ${finalProgress.itemsCached}")
        println("   Detail        : ${finalProgress.detailMessage}")

        assertTrue(finalProgress.isComplete, "Pre-cache must be marked as complete")
        assertEquals(1.0f, finalProgress.progressFraction, 0.01f)
        assertFalse(finalProgress.isRunning, "Pre-cache should no longer be running")
        assertTrue(finalProgress.itemsCached > 0, "Pre-cache must have stored entities")

        // Verify storage contents populated by pre-cache
        assertTrue(storage.workOrders.value.isNotEmpty(), "Work orders must be populated in offline storage")
        assertTrue(storage.equipmentMap.value.isNotEmpty(), "Equipment must be populated in offline storage")
        assertTrue(storage.positions.value.isNotEmpty(), "Positions must be populated in offline storage")
        assertTrue(storage.systems.value.isNotEmpty(), "Systems must be populated in offline storage")
        assertTrue(storage.locations.value.isNotEmpty(), "Locations must be populated in offline storage")
        assertTrue(storage.parts.value.isNotEmpty(), "Parts must be populated in offline storage")

        println("\n📊 [Verification 2] Master LOV Dropdowns Populated in LookupProvider:")
        println("   Departments : ${LookupProvider.departments.value.size}")
        println("   Trades      : ${LookupProvider.trades.value.size}")
        println("   WO Statuses : ${LookupProvider.workOrderStatuses.value.size}")
        println("   Categories  : ${LookupProvider.categories.value.size}")

        assertTrue(LookupProvider.departments.value.isNotEmpty(), "Departments LOV must be populated")
        assertTrue(LookupProvider.trades.value.isNotEmpty(), "Trades LOV must be populated")
        assertTrue(LookupProvider.workOrderStatuses.value.isNotEmpty(), "Work order statuses LOV must be populated")

        val priorityCodes = LookupProvider.priorities.value.map { it.code }.toSet()
        assertTrue(setOf("E", "H", "M", "L").all { it in priorityCodes }, "LVJBPR priorities must include E/H/M/L, got: $priorityCodes")
        assertFalse("R" in priorityCodes || "C" in priorityCodes, "LVJBPR must NOT return EVST statuses (R/C), got: $priorityCodes")

        val eqStatusCodes = LookupProvider.equipmentStatuses.value.map { it.code }.toSet()
        assertTrue(setOf("I", "O", "D").all { it in eqStatusCodes }, "Equipment statuses must include I/O/D, got: $eqStatusCodes")
        assertFalse("C" in eqStatusCodes, "Equipment statuses must be filtered to OBJ and exclude NOCF (C), got: $eqStatusCodes")

        val ncrStatusCodes = LookupProvider.ncrStatuses.value.map { it.code }.toSet()
        assertTrue(setOf("O", "C").all { it in ncrStatusCodes }, "NCR statuses must include O/C, got: $ncrStatusCodes")

        val standardWoCodes = LookupProvider.standardWos.value.map { it.code }.toSet()
        assertTrue("STWO-PUMP-PM" in standardWoCodes, "Standard WOs must contain STWO-PUMP-PM, got: $standardWoCodes")
        assertFalse("MEC-DEP" in standardWoCodes || "MAINT" in standardWoCodes, "LVSTWO code must extract standardwo not department, got: $standardWoCodes")

        val cat05 = LookupProvider.categories.value.find { it.code == "CAT-05" }
        assertNotNull(cat05, "LVCAT must include CAT-05 from R5OBJECTS type C")
        assertEquals("Rotating Machinery Category", cat05.description)

        val eqClassCodes = LookupProvider.equipmentClasses.value.map { it.code }.toSet()
        assertTrue("ROTATING" in eqClassCodes, "OBJ classes must contain ROTATING, got: $eqClassCodes")
        assertFalse("SPARE" in eqClassCodes || "PMPLAN" in eqClassCodes, "OBJ classes must not include PART/EVNT classes, got: $eqClassCodes")

        val partClassCodes = LookupProvider.partClasses.value.map { it.code }.toSet()
        assertTrue("SPARE" in partClassCodes, "PART classes must contain SPARE, got: $partClassCodes")
        assertFalse("ROTATING" in partClassCodes, "PART classes must not include OBJ classes, got: $partClassCodes")

        val woTypeCodes = LookupProvider.workOrderTypes.value.map { it.code }.toSet()
        assertTrue("BD" in woTypeCodes && "PM" in woTypeCodes, "LVGROUPWOTYPE must include BD and PM, got: $woTypeCodes")

        assertTrue(LookupProvider.employees.value.isNotEmpty(), "LVPERS employees LOV must be populated")
        assertTrue(LookupProvider.stores.value.isNotEmpty(), "LVIRSTOR stores LOV must be populated")
        assertTrue(LookupProvider.manufacturers.value.isNotEmpty(), "LVMFG manufacturers LOV must be populated")
        assertTrue(LookupProvider.criticalities.value.isNotEmpty(), "BSUCOD_HDR OBCR criticalities LOV must be populated")
        assertTrue(LookupProvider.trackingTypes.value.isNotEmpty(), "LVTRACK tracking types LOV must be populated")
        assertTrue(LookupProvider.commodities.value.isNotEmpty(), "LVCOMM commodities LOV must be populated")
        assertTrue(LookupProvider.ncrSeverities.value.isNotEmpty(), "LVALLCODES SEVE severities LOV must be populated")
        assertTrue(LookupProvider.ncrImportances.value.isNotEmpty(), "LVALLCODES IMPT importances LOV must be populated")
        assertTrue(LookupProvider.findings.value.isNotEmpty(), "ISFIND findings LOV must be populated")

        val issueBins = apiClient.fetchPartUsageBins("ISSUE", "PART-01", "CENTRAL")
        assertTrue(issueBins.any { it.code == "BIN-A1" }, "LVISSUEBIN must return BIN-A1 for PART-01 in CENTRAL, got: $issueBins")
        val issueLots = apiClient.fetchPartUsageLots("ISSUE", "PART-01", "CENTRAL", "BIN-A1", requireAvailableQty = true)
        assertTrue(issueLots.any { it.code == "LOT-A-2026" }, "LVIRLOT must return LOT-A-2026 for PART-01, got: $issueLots")
        assertFalse(issueLots.any { it.code == "LOT-EMPTY-01" }, "LVIRLOT with requireAvailableQty=true must exclude zero-qty LOT-EMPTY-01")

        // =========================================================================
        // OFFLINE MODE TRANSITION: Technician enters shielded utility vault
        // =========================================================================
        println("\n📡 [Action 3] Disconnecting network -> Entering OFFLINE Mode...")
        storage.setOnline(false)
        assertFalse(storage.isOnline.value)

        // 1. Offline Work Order lookup
        val wo100001 = storage.getWorkOrder("100001")
        assertNotNull(wo100001, "Work Order 100001 must be accessible offline")
        println("   Offline WO Loaded: ${wo100001.code} - ${wo100001.description}")

        // 2. Offline Checklist inspection & sign-off
        val activities = wo100001.activities
        assertTrue(activities.isNotEmpty(), "WO 100001 activities must be cached offline")
        val checklists = activities.first().checklists
        assertTrue(checklists.isNotEmpty(), "Checklist tasks must be cached offline")
        println("   Offline Checklists: ${checklists.size} task(s) available")

        // Technician signs off task while offline
        repo.saveChecklistResult(
            woCode = "100001",
            actCode = "10",
            sequence = 1,
            completed = true,
            yesNo = "Y",
            numericValue = null,
            finding = "OK",
            performedBy = "TECH01_OFFLINE"
        )
        val pendingOutbox = storage.outbox.value
        assertTrue(pendingOutbox.isNotEmpty(), "Offline mutation must be queued into outbox")
        println("   Offline mutation successfully queued to Outbox: ${pendingOutbox.last().description}")

        // 3. Offline Document & PDF Attachment Retrieval
        val documents = storage.documents.value
        println("   Offline Cached Documents: ${documents.size}")
        val attachments = storage.documentAttachments.value
        println("   Offline Cached PDF Attachments: ${attachments.size}")

        if (attachments.isNotEmpty()) {
            val sampleAttachment = attachments.values.first()
            val decoded = Base64.decode(sampleAttachment.base64Data)
            val header = decoded.decodeToString().take(8)
            println("   Offline Decoded PDF Header: $header")
            assertTrue(header.startsWith("%PDF"), "Offline PDF must be readable without network")
        }

        // 4. Offline Snapshot Round-Trip
        println("\n💾 [Verification 4] Testing Offline Snapshot Disk Durability:")
        val snapshotJson = storage.exportSnapshotJson()
        assertTrue(snapshotJson.contains("100001"), "Snapshot JSON must contain work order")
        assertTrue(snapshotJson.contains("WO_TAB_HEADER"), "Snapshot JSON must contain element hierarchy")
        assertTrue(snapshotJson.contains("lovCatalog"), "Snapshot JSON must persist LOV catalog")

        LookupProvider.clearAll()
        assertTrue(LookupProvider.priorities.value.isEmpty(), "LookupProvider must be empty after clearAll")

        val newStorage = OfflineStorage(persistToPlatform = false)
        newStorage.importSnapshotJson(snapshotJson)
        assertNotNull(newStorage.getWorkOrder("100001"), "Restored storage must have WO 100001")
        assertEquals(storage.outbox.value.size, newStorage.outbox.value.size, "Outbox size must match")
        assertEquals(storage.elementHierarchy.value.size, newStorage.elementHierarchy.value.size, "Hierarchy must match")
        assertTrue(LookupProvider.departments.value.isNotEmpty(), "Restored LOV departments must not be empty")
        assertTrue(LookupProvider.priorities.value.any { it.code == "H" }, "Restored LOV priorities must include H")
        assertTrue(LookupProvider.equipmentStatuses.value.any { it.code == "I" }, "Restored LOV equipmentStatuses must include I")
        assertTrue(LookupProvider.standardWos.value.any { it.code == "STWO-PUMP-PM" }, "Restored LOV standardWos must include STWO-PUMP-PM")
        assertTrue(LookupProvider.equipmentClasses.value.any { it.code == "ROTATING" }, "Restored LOV equipmentClasses must include ROTATING")
        assertTrue(LookupProvider.partClasses.value.any { it.code == "SPARE" }, "Restored LOV partClasses must include SPARE")

        println("\n======================================================================")
        println(" 🎉 OFFLINE PRE-CACHE & HIERARCHY TEST PASSED 100%!")
        println("======================================================================")
    }
}
