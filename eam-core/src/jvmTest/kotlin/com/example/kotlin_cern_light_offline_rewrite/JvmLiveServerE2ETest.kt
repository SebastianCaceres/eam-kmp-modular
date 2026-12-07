package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.auth.KtorOidcProviderClient
import com.example.kotlin_cern_light_offline_rewrite.auth.OidcClientConfig
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.network.EamApiClient
import com.example.kotlin_cern_light_offline_rewrite.repository.WorkOrderRepository
import com.example.kotlin_cern_light_offline_rewrite.storage.OfflineStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JvmLiveServerE2ETest {

    @Test
    fun testPlatformStorageDiskPersistenceRoundTrip() {
        val testKey = "test_eam_rewrite2_disk_key"
        PlatformStorage.removeKey(testKey)
        assertNull(PlatformStorage.loadString(testKey))

        val payload = """{"test":"eam-kmp-modular-persistence","ok":true}"""
        PlatformStorage.saveString(testKey, payload)
        assertEquals(payload, PlatformStorage.loadString(testKey))

        PlatformStorage.removeKey(testKey)
        assertNull(PlatformStorage.loadString(testKey))
    }

    @Test
    fun testOfflineStoragePlatformPersistenceSnapshot() {
        val snapshotKey = "eam_kmp_modular_offline_snapshot_v1"
        val previousSnapshot = PlatformStorage.loadString(snapshotKey)
        try {
            PlatformStorage.removeKey(snapshotKey)
            val storage1 = OfflineStorage(persistToPlatform = true)
            storage1.putWorkOrder(
                WorkOrder(code = "WO-DISK-1", description = "Persisted to JVM disk"),
                recordMutation = true
            )

            val storage2 = OfflineStorage(persistToPlatform = true)
            val restored = storage2.getWorkOrder("WO-DISK-1")
            assertNotNull(restored)
            assertEquals("Persisted to JVM disk", restored.description)
            assertEquals(1, storage2.outbox.value.size)
        } finally {
            if (previousSnapshot != null) {
                PlatformStorage.saveString(snapshotKey, previousSnapshot)
            } else {
                PlatformStorage.removeKey(snapshotKey)
            }
        }
    }

    @Test
    fun testLiveServerSyncOrGracefulOfflineFallback() = runBlocking {
        val storage = TestDataFixtures.createSeededStorage()
        val apiClient = EamApiClient(baseUrl = "http://localhost:8085")
        val repo = WorkOrderRepository(
            storage = storage,
            apiClient = apiClient,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        )
        repo.syncManager.stopPeriodicSync()

        val reachable = apiClient.checkConnectivity()
        val syncResult = repo.syncManager.manualSync()
        if (reachable) {
            assertTrue(syncResult, "When localhost:8085 is reachable, manualSync should complete cleanly")
        } else {
            assertTrue(
                repo.syncLogs.value.any { !it.success },
                "When localhost:8085 is unreachable, manualSync should log connection unavailability cleanly without throwing"
            )
        }
    }

    @Test
    fun testStandardOidcDiscoveryWhenLocalEmulatorAvailable() = runBlocking {
        val apiClient = EamApiClient(baseUrl = "http://localhost:8085")
        val oidcProvider = KtorOidcProviderClient(apiClient.httpClient)
        val config = OidcClientConfig(
            tenantId = "eam-tenant-001",
            clientId = "eam-light",
            redirectUri = "http://localhost:8081/",
            postLogoutRedirectUri = "http://localhost:8081/",
            authorityBaseUrl = "http://localhost:8095"
        )
        val discRes = oidcProvider.discover(config)
        val doc = discRes.data
        if (!discRes.isSuccess || doc == null) {
            // Gracefully skip if no local OIDC IdP emulator is running on localhost:8095
            return@runBlocking
        }
        assertTrue(doc.issuer.contains("eam-tenant-001"), "Expected issuer to include eam-tenant-001")
        assertTrue(doc.authorizationEndpoint.contains("/oauth2/v2.0/authorize"))
        assertTrue(doc.tokenEndpoint.contains("/oauth2/v2.0/token"))
    }
}
