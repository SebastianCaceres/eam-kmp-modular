package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.auth.AppAuthSettings
import com.example.kotlin_cern_light_offline_rewrite.auth.AuthMode
import com.example.kotlin_cern_light_offline_rewrite.auth.AuthState
import com.example.kotlin_cern_light_offline_rewrite.auth.EamConnectorAuthType
import com.example.kotlin_cern_light_offline_rewrite.auth.EamConnectorConfig
import com.example.kotlin_cern_light_offline_rewrite.auth.InMemoryCredentialStore
import com.example.kotlin_cern_light_offline_rewrite.auth.OfflineAuthService
import com.example.kotlin_cern_light_offline_rewrite.auth.OidcClientConfig
import com.example.kotlin_cern_light_offline_rewrite.auth.OidcConfigValidator
import com.example.kotlin_cern_light_offline_rewrite.auth.OidcProviderClient
import com.example.kotlin_cern_light_offline_rewrite.auth.OidcRefreshResult
import com.example.kotlin_cern_light_offline_rewrite.auth.PasswordHasher
import com.example.kotlin_cern_light_offline_rewrite.auth.SyncAuthReady
import com.example.kotlin_cern_light_offline_rewrite.auth.UserIdentity
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.network.ApiResult
import com.example.kotlin_cern_light_offline_rewrite.network.EamApiClient
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamOidcAuthClient
import com.example.kotlin_cern_light_offline_rewrite.network.core.OidcDiscoveryDocument
import com.example.kotlin_cern_light_offline_rewrite.network.core.OidcTokenResponse
import com.example.kotlin_cern_light_offline_rewrite.repository.SyncManager
import com.example.kotlin_cern_light_offline_rewrite.storage.OfflineStorage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfflineAuthLifecycleTest {

    private class FakeOidcProviderClient(
        var refreshHandler: suspend (String) -> OidcRefreshResult = { _ ->
            OidcRefreshResult.Success(
                OidcTokenResponse(
                    accessToken = buildSampleJwt("OPER01", "00000000-0000-4000-8000-000000000003", "EMP-OPER01"),
                    idToken = buildSampleJwt("OPER01", "00000000-0000-4000-8000-000000000003", "EMP-OPER01"),
                    refreshToken = "rt-rotated-2",
                    expiresIn = 3600L
                )
            )
        }
    ) : OidcProviderClient {
        var lastTokenEndpointCalled: String? = null
        var lastCodeVerifier: String? = null
        var refreshCalls = 0

        override suspend fun discover(config: OidcClientConfig): ApiResult<OidcDiscoveryDocument> {
            val issuerUrl = config.authorityUrl().trimEnd('/')
            val tenantRoot = issuerUrl.removeSuffix("/v2.0")
            return ApiResult(
                isSuccess = true,
                data = OidcDiscoveryDocument(
                    issuer = issuerUrl,
                    authorizationEndpoint = "$tenantRoot/oauth2/v2.0/authorize",
                    tokenEndpoint = "$tenantRoot/oauth2/v2.0/token",
                    jwksUri = "$tenantRoot/discovery/v2.0/keys",
                    endSessionEndpoint = "$tenantRoot/oauth2/v2.0/logout"
                )
            )
        }

        override fun buildAuthorizeUrl(
            discovery: OidcDiscoveryDocument,
            config: OidcClientConfig,
            state: String,
            nonce: String,
            codeChallenge: String
        ): String = "${discovery.authorizationEndpoint}?client_id=${config.clientId}&state=$state&nonce=$nonce&code_challenge=$codeChallenge&code_challenge_method=S256"

        override suspend fun exchangeAuthorizationCode(
            discovery: OidcDiscoveryDocument,
            config: OidcClientConfig,
            code: String,
            codeVerifier: String
        ): ApiResult<OidcTokenResponse> {
            lastTokenEndpointCalled = discovery.tokenEndpoint
            lastCodeVerifier = codeVerifier
            val jwt = buildSampleJwt("OPER01", "00000000-0000-4000-8000-000000000003", "EMP-OPER01")
            return ApiResult(
                isSuccess = true,
                data = OidcTokenResponse(
                    accessToken = jwt,
                    idToken = jwt,
                    refreshToken = "rt-initial-1",
                    expiresIn = 120L,
                    scope = config.scopesString()
                )
            )
        }

        override suspend fun refreshAccessToken(
            discovery: OidcDiscoveryDocument,
            config: OidcClientConfig,
            refreshToken: String
        ): OidcRefreshResult {
            refreshCalls++
            lastTokenEndpointCalled = discovery.tokenEndpoint
            return refreshHandler(refreshToken)
        }

        override fun buildEndSessionUrl(
            endSessionEndpoint: String?,
            issuer: String,
            config: OidcClientConfig,
            idTokenHint: String?
        ): String? {
            val endpoint = endSessionEndpoint ?: return null
            val hintParam = if (!idTokenHint.isNullOrBlank()) "&id_token_hint=$idTokenHint" else ""
            return "$endpoint?post_logout_redirect_uri=${config.postLogoutRedirectUri}$hintParam"
        }
    }

    companion object {
        fun buildSampleJwt(
            eamUser: String,
            oid: String,
            employeeId: String,
            expEpochSec: Long = 4_000_000_000L
        ): String {
            val header = EamOidcAuthClient.base64UrlEncode("""{"alg":"RS256","typ":"JWT"}""".encodeToByteArray())
            val payload = EamOidcAuthClient.base64UrlEncode(
                """
                {
                  "sub": "$oid",
                  "oid": "$oid",
                  "preferred_username": "$eamUser",
                  "upn": "${eamUser.lowercase()}@eam-kmp-modular.example",
                  "email": "${eamUser.lowercase()}@eam-kmp-modular.example",
                  "name": "Plant Operator 01",
                  "eam_user": "$eamUser",
                  "employeeid": "$employeeId",
                  "eam_org": "*",
                  "eam_tenant": "PLANT_01",
                  "exp": $expEpochSec
                }
                """.trimIndent().encodeToByteArray()
            )
            return "$header.$payload.sig"
        }
    }

    private fun validOidcConfig() = OidcClientConfig(
        tenantId = "eam-tenant-001",
        clientId = "eam-kmp-modular",
        redirectUri = "http://localhost:8081/",
        postLogoutRedirectUri = "http://localhost:8081/",
        scopes = listOf("openid", "profile", "email", "offline_access"),
        authorityBaseUrl = "http://localhost:8095"
    )

    @Test
    fun testOidcValidationBlocksMissingOrInvalidFieldsBeforeSsoLaunch() = runTest {
        val store = InMemoryCredentialStore()
        val fakeOidc = FakeOidcProviderClient()
        val auth = OfflineAuthService(store = store, oidcClient = fakeOidc)

        // All required fields missing
        val emptyValidation = OidcConfigValidator.validate(OidcClientConfig(scopes = emptyList()))
        assertFalse(emptyValidation.isValid)
        assertTrue("TENANT_ID" in emptyValidation.missingFields)
        assertTrue("CLIENT_ID" in emptyValidation.missingFields)
        assertTrue("REDIRECT_URI" in emptyValidation.missingFields)
        assertTrue("POST_LOGOUT_REDIRECT_URI" in emptyValidation.missingFields)
        assertTrue("SCOPES" in emptyValidation.missingFields)

        // Attempt prepareOidcSignIn with incomplete config -> must fail before discovery
        val launchBlocked = auth.prepareOidcSignIn(
            OidcClientConfig(tenantId = "eam-tenant-001", clientId = "")
        )
        assertFalse(launchBlocked.isSuccess)
        assertTrue(launchBlocked.rawError!!.contains("CLIENT_ID"))
        assertNull(store.loadPendingPkceFlow())

        // Reject missing 'openid' scope and unsafe redirect scheme
        val badScopeAndUri = OidcConfigValidator.validate(
            validOidcConfig().copy(
                redirectUri = "javascript:alert(1)",
                scopes = listOf("profile", "email")
            )
        )
        assertFalse(badScopeAndUri.isValid)
        assertTrue(badScopeAndUri.fieldErrors.containsKey("REDIRECT_URI"))
        assertTrue(badScopeAndUri.fieldErrors.containsKey("SCOPES"))
    }

    @Test
    fun testLoadSettingsFromEnvironmentTemplate() {
        val settings = AppAuthSettings.loadFromEnvMap(
            mapOf(
                "AUTH_MODE" to "OIDC",
                "OIDC_TENANT_ID" to "eam-tenant-001",
                "OIDC_CLIENT_ID" to "eam-kmp-modular",
                "OIDC_REDIRECT_URI" to "http://localhost:8081/",
                "OIDC_POST_LOGOUT_REDIRECT_URI" to "http://localhost:8081/",
                "OIDC_SCOPES" to "openid profile email offline_access",
                "OIDC_AUTHORITY_BASE_URL" to "http://localhost:8095",
                "EAM_WS_URL" to "http://localhost:8086/axis/services/EWSConnector",
                "EAM_CONNECTOR_AUTH_TYPE" to "CONNECTOR_SERVICE_ACCOUNT",
                "EAM_CONNECTOR_USER" to "ADMIN"
            )
        )
        assertEquals(AuthMode.OIDC, settings.defaultAuthMode)
        assertEquals("eam-tenant-001", settings.oidc.tenantId)
        assertEquals("eam-kmp-modular", settings.oidc.clientId)
        assertEquals("http://localhost:8086", settings.connector.ewsBaseUrl)
        assertEquals(EamConnectorAuthType.CONNECTOR_SERVICE_ACCOUNT, settings.connector.connectorAuthType)
        assertEquals("ADMIN", settings.connector.connectorUsername)
    }

    @Test
    fun testUsernamePasswordSignInWorksWithoutOidcFieldsAndNeverStoresPlaintextPassword() = runTest {
        val store = InMemoryCredentialStore()
        val auth = OfflineAuthService(
            store = store,
            oidcClient = FakeOidcProviderClient(),
            onlinePasswordAuthenticator = { u, pw, conn ->
                if (u == "TESTUSER" && pw == "S3cr3tPass!") {
                    ApiResult(
                        isSuccess = true,
                        data = UserIdentity(
                            oid = "local-testuser",
                            username = "TESTUSER",
                            preferredUsername = "TESTUSER",
                            name = "Test Engineer",
                            employeeId = "EMP-TESTUSER",
                            organization = conn.organization,
                            tenant = conn.tenant
                        )
                    )
                } else {
                    ApiResult(isSuccess = false, rawError = "Invalid password")
                }
            }
        )

        // Empty OIDC config -> Username & Password must succeed
        val loginRes = auth.signInWithUsernamePassword(
            username = "testuser",
            password = "S3cr3tPass!",
            connector = EamConnectorConfig(ewsBaseUrl = "http://localhost:8085"),
            isOnline = true
        )
        assertTrue(loginRes.isSuccess)
        assertTrue(auth.authState.value is AuthState.AuthenticatedOnline)

        val storedCred = store.loadLocalCredential("TESTUSER")
        assertNotNull(storedCred)
        assertTrue(storedCred.passwordHash.startsWith("pbkdf2_sha256$"))
        assertFalse(storedCred.passwordHash.contains("S3cr3tPass!"))
        assertTrue(PasswordHasher.verifyPassword("S3cr3tPass!", storedCred.passwordHash))

        // Different salt guarantees distinct hashes
        val hash2 = PasswordHasher.hashPassword("S3cr3tPass!")
        assertNotEquals(storedCred.passwordHash, hash2)

        // Sign in offline using cached salted hash only
        val offlineRes = auth.signInWithUsernamePassword(
            username = "TESTUSER",
            password = "S3cr3tPass!",
            isOnline = false
        )
        assertTrue(offlineRes.isSuccess)
        assertTrue(auth.authState.value is AuthState.AuthenticatedOfflineUnlocked)

        // Wrong password offline must fail
        val badRes = auth.signInWithUsernamePassword(
            username = "TESTUSER",
            password = "WrongPassword",
            isOnline = false
        )
        assertFalse(badRes.isSuccess)
    }

    @Test
    fun testDirectOidcPkceOfflineTokenExpiryLockUnlockSilentRefreshAndReauth() = runTest {
        var nowMs = 1_700_000_000_000L
        var isNetworkOnline = true
        var biometricResult = false

        val store = InMemoryCredentialStore()
        val fakeOidc = FakeOidcProviderClient()
        val storage = OfflineStorage(persistToPlatform = false)
        val apiClient = EamApiClient(baseUrl = "http://localhost:8086")

        lateinit var authService: OfflineAuthService
        authService = OfflineAuthService(
            store = store,
            oidcClient = fakeOidc,
            biometricAuthenticator = { biometricResult },
            jwtVerifier = { jwt, _, _, _, expectedNonce, _ ->
                VerifiedJwtResult(valid = true, issuer = "http://localhost:8095/eam-tenant-001/v2.0", subject = "oper01", nonce = expectedNonce)
            },
            offlineStoragePurger = { storage.purgeUserSessionData() },
            clockMs = { nowMs },
            onSessionUpdated = { session, token ->
                storage.bindAuthenticatedUser(session?.identity, session?.authMode)
                apiClient.authenticatedIdentity = session?.identity
                apiClient.bearerToken = token
            }
        )

        // 1. Prepare direct PKCE OIDC sign-in (directly targeting Entra ID, NOT reverseEng)
        val startRes = authService.prepareOidcSignIn(
            config = validOidcConfig(),
            connector = EamConnectorConfig(
                ewsBaseUrl = "http://localhost:8086",
                connectorAuthType = EamConnectorAuthType.CONNECTOR_SERVICE_ACCOUNT,
                connectorUsername = "ADMIN"
            ),
            connectorSecret = "admin-connector-secret"
        )
        assertTrue(startRes.isSuccess)
        assertTrue(startRes.data!!.startsWith("http://localhost:8095/eam-tenant-001/oauth2/v2.0/authorize"))
        assertTrue(startRes.data!!.contains("code_challenge_method=S256"))
        val pending = store.loadPendingPkceFlow()!!

        // 2. Complete OIDC callback -> verifies tokens, stores encrypted bundle, binds identity
        val cbRes = authService.completeOidcCallback(code = "auth-code-123", state = pending.state)
        assertTrue(cbRes.isSuccess)
        assertEquals("http://localhost:8095/eam-tenant-001/oauth2/v2.0/token", fakeOidc.lastTokenEndpointCalled)
        assertEquals(pending.codeVerifier, fakeOidc.lastCodeVerifier)
        assertEquals("EMP-OPER01", storage.activeUserIdentity?.employeeId)
        assertEquals("00000000-0000-4000-8000-000000000003", storage.activeUserIdentity?.oid)
        assertEquals(AuthMode.OIDC, storage.activeAuthMode)

        // 3. Configure local PIN and advance clock past access_token expiry (120s -> +200s) WHILE OFFLINE
        assertTrue(authService.setOfflineUnlockPin("2468"))
        nowMs += 200_000L
        isNetworkOnline = false
        val restoredOffline = authService.restoreSession(isNetworkOnline = false)
        assertTrue(restoredOffline is AuthState.AuthenticatedOfflineUnlocked)
        assertTrue(restoredOffline.tokenExpiredWhileOffline)

        // 4. User creates an offline work order mutation (never forced to network login while offline)
        storage.putWorkOrder(WorkOrder(code = "WO-OFF-1", description = "Offline repair"), recordMutation = true)
        val mut = storage.getPendingMutations().last()
        assertEquals("OPER01", mut.actorUsername)
        assertEquals("EMP-OPER01", mut.actorEmployeeId)
        assertEquals("00000000-0000-4000-8000-000000000003", mut.actorOid)
        assertEquals("OIDC", mut.actorAuthMode)

        // Lock & verify local PIN unlock + biometric unlock while offline
        authService.lockSession("Idle lock")
        assertTrue(authService.authState.value is AuthState.OfflineLocked)
        assertFalse(authService.unlockOfflineWithSecret("0000").isSuccess)
        assertTrue(authService.unlockOfflineWithSecret("2468").isSuccess)
        assertTrue(authService.authState.value is AuthState.AuthenticatedOfflineUnlocked)

        authService.lockSession("Test biometrics")
        biometricResult = true
        assertTrue(authService.unlockOfflineWithBiometrics().isSuccess)

        // 5. Connectivity returns -> SyncManager invokes ensureReadyForSync -> silently exchanges refresh_token!
        isNetworkOnline = true
        storage.setOnline(true)
        val syncManager = SyncManager(
            storage = storage,
            apiClient = apiClient,
            beforeSyncAuthCheck = {
                authService.ensureReadyForSync(isOnline = isNetworkOnline, pendingMutationCount = storage.getPendingMutations().size)
            }
        )
        // Call manualSync -> will silently refresh OIDC token first (even if SOAP server offline, refresh succeeds!)
        syncManager.manualSync()
        assertEquals(1, fakeOidc.refreshCalls)
        assertEquals("rt-rotated-2", store.loadOidcTokens()?.refreshToken)
        assertTrue(authService.authState.value is AuthState.AuthenticatedOnline)

        // 6. Simulate expired/revoked refresh_token (invalid_grant) -> ReauthRequired + outbox preserved!
        nowMs += 4_000_000L
        fakeOidc.refreshHandler = {
            OidcRefreshResult.InteractiveReauthRequired("invalid_grant", "Refresh token revoked by Conditional Access")
        }
        val syncReady = authService.ensureReadyForSync(
            isOnline = true,
            pendingMutationCount = storage.getPendingMutations().size
        )
        assertTrue(syncReady is SyncAuthReady.InteractiveReauthRequired)
        val reauthState = authService.authState.value as AuthState.ReauthRequired
        assertEquals(1, reauthState.preservedPendingMutations)
        assertEquals(1, storage.getPendingMutations().size)

        // 7. Shared-device Sign Out -> purges tokens, session, user data, and returns Entra end_session_endpoint
        val signOutRes = authService.signOut()
        assertTrue(signOutRes.localDataPurged)
        assertNotNull(signOutRes.endSessionUrl)
        assertTrue(signOutRes.endSessionUrl!!.contains("/oauth2/v2.0/logout"))
        assertTrue(signOutRes.endSessionUrl!!.contains("post_logout_redirect_uri=http://localhost:8081/"))
        assertNull(store.loadOidcTokens())
        assertNull(store.loadSession())
        assertNull(storage.activeUserIdentity)
        assertTrue(storage.getPendingMutations().isEmpty())
        assertTrue(authService.authState.value is AuthState.Unauthenticated)
    }

    @Test
    fun testDecoupledEamConnectorHeadersSeparateAppIdentityFromConnectorAuth() {
        val apiClient = EamApiClient(baseUrl = "http://localhost:8086")
        apiClient.connectorAuthType = EamConnectorAuthType.CONNECTOR_SERVICE_ACCOUNT
        apiClient.connectorUsername = "ADMIN"
        apiClient.connectorPassword = "connector-admin-pw"
        apiClient.bearerToken = "entra-id-bearer-token"
        apiClient.authenticatedIdentity = UserIdentity(
            oid = "oid-999",
            preferredUsername = "OPER01",
            upn = "oper01@eam-kmp-modular.example",
            username = "OPER01",
            employeeId = "EMP-OPER01"
        )

        val headerDto = apiClient.transport.buildHeaderDto()
        assertNotNull(headerDto.security)
        assertEquals("ADMIN", headerDto.security?.username)
        assertEquals("connector-admin-pw", headerDto.security?.password)
        assertNull(headerDto.sessionId)
        assertTrue(apiClient.hasCredentials())
    }
}
