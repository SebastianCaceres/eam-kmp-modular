package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.auth.KtorOidcProviderClient
import com.example.kotlin_cern_light_offline_rewrite.auth.OidcClientConfig
import com.example.kotlin_cern_light_offline_rewrite.auth.OidcRefreshResult
import com.example.kotlin_cern_light_offline_rewrite.auth.PasswordHasher
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JvmSecureStorageAndOidcTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun testPlatformSecureStorageEncryptsSecretsAtRestAndPurgesCleanly() {
        val secretKey = "test_jvm_vault_secret_v1"
        val sensitivePayload = "ey_super_secret_refresh_token_payload_123456"
        try {
            PlatformSecureStorage.removeSecret(secretKey)
            PlatformSecureStorage.putSecret(secretKey, sensitivePayload)

            // Verify decryption round-trip works
            assertEquals(sensitivePayload, PlatformSecureStorage.getSecret(secretKey))

            // Verify raw ciphertext file on disk does NOT contain plaintext
            val vaultDir = File(File(System.getProperty("user.home"), ".eam-kmp-modular"), "secure_vault")
            val encFile = File(vaultDir, "$secretKey.enc")
            assertTrue(encFile.exists(), "Expected encrypted vault file at ${encFile.absolutePath}")
            val rawDiskText = encFile.readText()
            assertTrue(rawDiskText.startsWith("v1:"))
            assertFalse(rawDiskText.contains(sensitivePayload), "Plaintext secret leaked to disk!")

            // Verify PBKDF2 hashing never returns plaintext
            val hash = PasswordHasher.hashPassword("MyPass!2026", iterations = 10_000)
            assertTrue(hash.startsWith("pbkdf2_sha256$10000$"))
            assertTrue(PasswordHasher.verifyPassword("MyPass!2026", hash))
            assertFalse(PasswordHasher.verifyPassword("WrongPass!", hash))
        } finally {
            PlatformSecureStorage.removeSecret(secretKey)
            assertNull(PlatformSecureStorage.getSecret(secretKey))
        }
    }

    @Test
    fun testLiveAzureAdDiscoveryNimbusJwksVerificationAndRefreshTokenWhenRunning() = runBlocking {
        val config = OidcClientConfig(
            tenantId = "eam-tenant-001",
            clientId = "eam-light",
            redirectUri = "http://localhost:8081/",
            postLogoutRedirectUri = "http://localhost:8081/",
            scopes = listOf("openid", "profile", "email", "offline_access"),
            authorityBaseUrl = "http://localhost:8095"
        )
        val http = HttpClient()
        val client = KtorOidcProviderClient(http)
        val discRes = client.discover(config)
        val discovery = discRes.data
        if (!discRes.isSuccess || discovery == null) {
            // Gracefully skip live check when azure-ad-emulator is not running on 8095
            return@runBlocking
        }
        assertNotNull(discovery.jwksUri)
        assertTrue(discovery.tokenEndpoint.contains("/oauth2/v2.0/token"))

        // Obtain tokens using reverseEng-eam ROPC just to verify real Nimbus RS256 JWKS verification on JVM
        val basic = Base64.getEncoder().encodeToString("reverseEng-eam:reverseEng-secret".toByteArray())
        val ropcResp = http.post(discovery.tokenEndpoint) {
            header("Authorization", "Basic $basic")
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("grant_type=password&username=admin@eam.local&password=admin&scope=openid%20profile%20email%20eam.read")
        }
        assertEquals(200, ropcResp.status.value)
        val obj = json.parseToJsonElement(ropcResp.bodyAsText()).jsonObject
        val accessToken = (obj["access_token"] as JsonPrimitive).content
        val verifyRes = PlatformOidcVerifier.verifyJwtWithJwks(
            jwt = accessToken,
            jwksUri = discovery.jwksUri,
            expectedIssuer = discovery.issuer,
            expectedAudience = "reverseEng-eam",
            expectedNonce = null,
            nowEpochMs = System.currentTimeMillis()
        )
        assertTrue(verifyRes.valid, "Expected Nimbus JWKS RS256 verification to succeed: ${verifyRes.error}")

        // Tampering signature must fail Nimbus JWKS verification
        val tampered = accessToken.substringBeforeLast('.') + ".invalidSignatureBytes"
        val badRes = PlatformOidcVerifier.verifyJwtWithJwks(
            jwt = tampered,
            jwksUri = discovery.jwksUri,
            expectedIssuer = discovery.issuer,
            expectedAudience = "reverseEng-eam",
            expectedNonce = null,
            nowEpochMs = System.currentTimeMillis()
        )
        assertFalse(badRes.valid)

        // Verify refresh_token on eam-light (if refresh_token returned from ROPC on public client)
        val publicRopc = http.post(discovery.tokenEndpoint) {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("grant_type=password&client_id=eam-light&username=admin@eam.local&password=admin&scope=openid%20profile%20email%20offline_access")
        }
        if (publicRopc.status.value in 200..299) {
            val pubObj = json.parseToJsonElement(publicRopc.bodyAsText()).jsonObject
            val refreshToken = (pubObj["refresh_token"] as? JsonPrimitive)?.content
            if (!refreshToken.isNullOrBlank()) {
                val refreshRes = client.refreshAccessToken(discovery, config, refreshToken)
                assertTrue(refreshRes is OidcRefreshResult.Success, "Expected public refresh to succeed, got $refreshRes")
            }
        }
    }
}
