package com.example.eam.ui.basic

import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.InforCredentials
import com.example.kotlin_cern_light_offline_rewrite.model.NonConformity
import com.example.kotlin_cern_light_offline_rewrite.model.SyncStatus
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.repository.WorkOrderRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertTrue

class BasicLiveReverseEngTest {

    private val baseUrl = System.getenv("BASIC_UI_TEST_URL")
        ?: System.getProperty("basic.test.url", "http://localhost:8085")
    private val user = "ADMIN"
    private val pass = "admin"
    private val org = "CERN"
    private val tenant = "DS_MP_1"

    private suspend fun awaitOutboxDrain(repository: WorkOrderRepository, timeoutMs: Long = 8000L) {
        val step = 200L
        var elapsed = 0L
        while (elapsed < timeoutMs && (repository.storage.getPendingMutations().isNotEmpty() ||
                repository.storage.outbox.value.any { it.status == SyncStatus.SYNCING })) {
            delay(step)
            elapsed += step
        }
    }

    @Test
    fun allBasicUiFlowsWorkAgainstReverseEng() = runBlocking {
        val repository = WorkOrderRepository()
        repository.apiClient.baseUrl = baseUrl

        // 1. Login (BasicLoginScreen)
        val loginRes = repository.apiClient.login(
            username = user,
            passwordInput = pass,
            organizationInput = org,
            tenantInput = tenant,
            reuseCredentials = false
        )
        if (!loginRes.isSuccess && (loginRes.rawError?.contains("refused", ignoreCase = true) == true ||
                loginRes.rawError?.contains("unreachable", ignoreCase = true) == true ||
                loginRes.rawError?.contains("ConnectException", ignoreCase = true) == true)) {
            println("Skipping BasicLiveReverseEngTest: EAM server not reachable at $baseUrl (${loginRes.rawError})")
            return@runBlocking
        }
        println("BASIC_UI_LOGIN: isSuccess=${loginRes.isSuccess}, data=${loginRes.data}, rawError=${loginRes.rawError}, errors=${loginRes.errors}")
        assertTrue(loginRes.isSuccess, "Login failed: rawError=${loginRes.rawError}, errors=${loginRes.errors}")

        repository.applyCredentials(
            username = user,
            password = pass,
            organization = org,
            tenant = tenant,
            sessionId = loginRes.data,
            serverUrl = baseUrl,
            goOnline = true
        )

        val ctx = InforContext(
            credentials = InforCredentials(username = user, password = pass),
            organizationCode = org,
            tenant = tenant
        )

        // 2. Retrieve Work Orders (BasicRetrieveWorkOrdersScreen)
        val filteredWos = repository.apiClient.workOrders.fetchWorkOrders(
            context = ctx,
            cursorPosition = 1,
            rowCount = 100,
            filters = mapOf("evt_person" to user)
        )
        repository.storage.putWorkOrders(filteredWos)
        val unfilteredWos = repository.apiClient.workOrders.fetchWorkOrders(
            context = ctx,
            cursorPosition = 1,
            rowCount = 20
        )
        println("BASIC_UI_RETRIEVE: filtered=${filteredWos.size}, unfiltered=${unfilteredWos.size}, sample=${unfilteredWos.take(3).map { it.code }}")
        assertTrue(unfilteredWos.isNotEmpty(), "Expected seeded work orders from reverseEng")

        // 3. Create Work Order (BasicCreateWorkOrderScreen)
        println("BASIC_UI_PING: ${repository.apiClient.checkConnectivity()}")
        val wo = WorkOrder(
            code = "",
            description = "Basic UI Live Test WO",
            type = "PM",
            status = "R",
            organization = org,
            assignedTo = user
        )
        repository.saveWorkOrder(wo)
        repository.syncNow()
        awaitOutboxDrain(repository)
        val woLogs = repository.storage.syncLogs.value
        println("BASIC_UI_CREATE_WO: pending=${repository.storage.getPendingMutations().size}, outbox=${repository.storage.outbox.value.map { it.status }}, logs=${woLogs.takeLast(3)}")
        assertTrue(repository.storage.getPendingMutations().isEmpty(), "WorkOrder outbox did not drain; logs=$woLogs")
        assertTrue(repository.storage.outbox.value.any { it.status == SyncStatus.SYNCED }, "Expected SYNCED work order mutation; outbox=${repository.storage.outbox.value}")

        // 4. Create Defect / NCR (BasicCreateDefectScreen)
        val ncr = NonConformity(
            code = "",
            description = "Basic UI Live Test Defect",
            equipmentCode = "",
            departmentCode = "MEC-DEP",
            severity = "LOW",
            importance = "LOW",
            reportedBy = user,
            status = "O"
        )
        repository.saveNcr(ncr)
        repository.syncNow()
        awaitOutboxDrain(repository)
        val ncrLogs = repository.storage.syncLogs.value
        println("BASIC_UI_CREATE_NCR: pending=${repository.storage.getPendingMutations().size}, outbox=${repository.storage.outbox.value.map { it.status }}, logs=${ncrLogs.takeLast(3)}")
        assertTrue(repository.storage.getPendingMutations().isEmpty(), "NCR outbox did not drain; logs=$ncrLogs")
        assertTrue(repository.storage.outbox.value.count { it.status == SyncStatus.SYNCED } >= 2, "Expected SYNCED NCR mutation; outbox=${repository.storage.outbox.value}")
    }
}
