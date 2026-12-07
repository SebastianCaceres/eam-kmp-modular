package com.example.kotlin_cern_light_offline_rewrite.auth

import com.example.kotlin_cern_light_offline_rewrite.PlatformBiometricUnlock
import com.example.kotlin_cern_light_offline_rewrite.PlatformOidcVerifier
import com.example.kotlin_cern_light_offline_rewrite.VerifiedJwtResult
import com.example.kotlin_cern_light_offline_rewrite.network.ApiResult
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamOidcAuthClient
import com.example.kotlin_cern_light_offline_rewrite.network.core.OidcDiscoveryDocument
import com.example.kotlin_cern_light_offline_rewrite.network.core.OidcTokenResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock

/**
 * Unified offline-first authentication & lifecycle service supporting:
 * 1) Direct OIDC Authorization Code + PKCE against Entra ID / IdP (requires explicit OIDC fields).
 * 2) Username & Password authentication with salted PBKDF2-HMAC-SHA256 local verification.
 * 3) Offline continuation without forced network login, local lock/unlock, silent refresh on reconnect,
 *    and shared-device purge + RP-initiated single sign-off.
 */
class OfflineAuthService(
    val store: CredentialStore = PlatformSecureCredentialStore(),
    private val oidcClient: OidcProviderClient,
    private val onlinePasswordAuthenticator: (suspend (username: String, password: String, connector: EamConnectorConfig) -> ApiResult<UserIdentity>)? = null,
    private val onlineSessionValidator: (suspend (session: PersistedAuthSession, connector: EamConnectorConfig) -> ApiResult<Unit>)? = null,
    private val biometricAuthenticator: suspend () -> Boolean = {
        PlatformBiometricUnlock.isAvailable && PlatformBiometricUnlock.authenticate(
            "Unlock EAM Kotlin Multiplatform",
            "Verify your identity to access offline work orders"
        )
    },
    private val jwtVerifier: suspend (jwt: String, jwksUri: String?, expectedIssuer: String?, expectedAudience: String?, expectedNonce: String?, nowEpochMs: Long) -> VerifiedJwtResult =
        { jwt, jwksUri, expectedIssuer, expectedAudience, expectedNonce, nowEpochMs ->
            PlatformOidcVerifier.verifyJwtWithJwks(jwt, jwksUri, expectedIssuer, expectedAudience, expectedNonce, nowEpochMs)
        },
    private val offlineStoragePurger: () -> Unit = {},
    private val clockMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val onSessionUpdated: ((PersistedAuthSession?, String?) -> Unit)? = null
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    fun currentSettings(): AppAuthSettings = store.loadAppSettings() ?: AppAuthSettings()

    fun saveSettings(settings: AppAuthSettings) {
        store.saveAppSettings(settings)
    }

    fun restoreSession(isNetworkOnline: Boolean = true): AuthState {
        val session = store.loadSession()
        if (session == null) {
            _authState.value = AuthState.Unauthenticated
            onSessionUpdated?.invoke(null, null)
            return AuthState.Unauthenticated
        }
        if (session.locked) {
            val locked = AuthState.OfflineLocked(session)
            _authState.value = locked
            onSessionUpdated?.invoke(session, null)
            return locked
        }

        return when (session.authMode) {
            AuthMode.OIDC -> {
                val tokens = store.loadOidcTokens()
                val now = clockMs()
                val expired = tokens == null || tokens.isAccessTokenExpired(now)
                if (!isNetworkOnline) {
                    val offline = AuthState.AuthenticatedOfflineUnlocked(
                        session = session,
                        tokenExpiredWhileOffline = expired,
                        needsSilentRefreshOnReconnect = true
                    )
                    _authState.value = offline
                    onSessionUpdated?.invoke(session, tokens?.accessToken)
                    offline
                } else if (!expired && tokens != null) {
                    val online = AuthState.AuthenticatedOnline(session = session, accessToken = tokens.accessToken)
                    _authState.value = online
                    onSessionUpdated?.invoke(session, tokens.accessToken)
                    online
                } else if (!tokens?.refreshToken.isNullOrBlank()) {
                    val pendingRefresh = AuthState.AuthenticatedOfflineUnlocked(
                        session = session,
                        tokenExpiredWhileOffline = true,
                        needsSilentRefreshOnReconnect = true
                    )
                    _authState.value = pendingRefresh
                    onSessionUpdated?.invoke(session, tokens?.accessToken)
                    pendingRefresh
                } else {
                    val reauth = AuthState.ReauthRequired(
                        session = session,
                        reason = "OIDC access token expired and no refresh token is stored."
                    )
                    _authState.value = reauth
                    onSessionUpdated?.invoke(session, null)
                    reauth
                }
            }
            AuthMode.USERNAME_PASSWORD -> {
                val state = if (isNetworkOnline) {
                    AuthState.AuthenticatedOnline(session = session, accessToken = null)
                } else {
                    AuthState.AuthenticatedOfflineUnlocked(
                        session = session,
                        tokenExpiredWhileOffline = false,
                        needsSilentRefreshOnReconnect = false
                    )
                }
                _authState.value = state
                onSessionUpdated?.invoke(session, null)
                state
            }
        }
    }

    fun validateOidcBeforeLaunch(config: OidcClientConfig): OidcValidationResult =
        OidcConfigValidator.validate(config)

    suspend fun prepareOidcSignIn(
        config: OidcClientConfig,
        connector: EamConnectorConfig = currentSettings().connector,
        connectorSecret: String? = null
    ): ApiResult<String> {
        val validation = validateOidcBeforeLaunch(config)
        if (!validation.isValid) {
            return ApiResult(isSuccess = false, rawError = validation.formatSummary())
        }
        val discoveryRes = oidcClient.discover(config)
        val discovery = discoveryRes.data
        if (!discoveryRes.isSuccess || discovery == null) {
            return ApiResult(
                isSuccess = false,
                rawError = discoveryRes.rawError ?: "Failed to discover OIDC endpoints from ${config.authorityUrl()}."
            )
        }

        if (!connectorSecret.isNullOrBlank()) {
            store.saveConnectorSecret(connectorSecret)
        }
        store.saveAppSettings(AppAuthSettings(defaultAuthMode = AuthMode.OIDC, oidc = config, connector = connector))

        val state = EamOidcAuthClient.generateRandomToken(32)
        val nonce = EamOidcAuthClient.generateRandomToken(32)
        val verifier = EamOidcAuthClient.generateCodeVerifier(64)
        val challenge = EamOidcAuthClient.computeCodeChallengeS256(verifier)

        store.savePendingPkceFlow(
            PendingOidcPkceFlow(
                state = state,
                nonce = nonce,
                codeVerifier = verifier,
                config = config,
                authorizationEndpoint = discovery.authorizationEndpoint,
                tokenEndpoint = discovery.tokenEndpoint,
                jwksUri = discovery.jwksUri,
                endSessionEndpoint = discovery.endSessionEndpoint,
                issuer = discovery.issuer,
                connector = connector
            )
        )

        val authorizeUrl = oidcClient.buildAuthorizeUrl(discovery, config, state, nonce, challenge)
        return ApiResult(isSuccess = true, data = authorizeUrl)
    }

    suspend fun completeOidcCallback(
        code: String?,
        state: String?,
        error: String? = null,
        errorDescription: String? = null
    ): ApiResult<AuthState> {
        val pending = store.loadPendingPkceFlow()
            ?: return ApiResult(isSuccess = false, rawError = "No pending OIDC sign-in transaction was found.")

        if (!error.isNullOrBlank()) {
            store.clearPendingPkceFlow()
            return ApiResult(
                isSuccess = false,
                rawError = errorDescription?.takeIf { it.isNotBlank() } ?: error
            )
        }
        if (state.isNullOrBlank() || state != pending.state) {
            store.clearPendingPkceFlow()
            return ApiResult(isSuccess = false, rawError = "OIDC state mismatch rejected.")
        }
        val cleanCode = code?.takeIf { it.isNotBlank() }
        if (cleanCode == null) {
            store.clearPendingPkceFlow()
            return ApiResult(isSuccess = false, rawError = "OIDC callback did not return an authorization code.")
        }

        val discovery = OidcDiscoveryDocument(
            issuer = pending.issuer,
            authorizationEndpoint = pending.authorizationEndpoint,
            tokenEndpoint = pending.tokenEndpoint,
            jwksUri = pending.jwksUri,
            endSessionEndpoint = pending.endSessionEndpoint
        )

        val tokenRes = oidcClient.exchangeAuthorizationCode(discovery, pending.config, cleanCode, pending.codeVerifier)
        store.clearPendingPkceFlow()
        val tokenResp = tokenRes.data
        if (!tokenRes.isSuccess || tokenResp == null) {
            return ApiResult(
                isSuccess = false,
                rawError = tokenRes.rawError ?: "OIDC token exchange failed."
            )
        }

        val tokenForIdVerify = tokenResp.idToken?.takeIf { it.isNotBlank() } ?: tokenResp.accessToken
        val verifyRes = jwtVerifier(
            tokenForIdVerify,
            pending.jwksUri,
            pending.issuer,
            pending.config.clientId,
            if (!tokenResp.idToken.isNullOrBlank()) pending.nonce else null,
            clockMs()
        )
        if (!verifyRes.valid) {
            return ApiResult(
                isSuccess = false,
                rawError = verifyRes.error ?: "OIDC token signature/claims verification failed."
            )
        }

        val identity = extractUserIdentity(tokenResp, pending.config, pending.connector)
        val now = clockMs()
        val expiresAt = now + ((tokenResp.expiresIn ?: 3600L) * 1000L)
        val bundle = OidcTokenBundle(
            accessToken = tokenResp.accessToken,
            idToken = tokenResp.idToken,
            refreshToken = tokenResp.refreshToken,
            tokenType = tokenResp.tokenType,
            expiresAtEpochMs = expiresAt,
            scope = tokenResp.scope ?: pending.config.scopesString(),
            issuer = pending.issuer,
            jwksUri = pending.jwksUri,
            endSessionEndpoint = pending.endSessionEndpoint
        )
        val session = PersistedAuthSession(
            authMode = AuthMode.OIDC,
            identity = identity,
            eamSessionId = null,
            localUnlockPinHash = null,
            locked = false,
            lastOnlineAuthEpochMs = now,
            endSessionEndpoint = pending.endSessionEndpoint
        )

        store.saveOidcTokens(bundle)
        store.saveSession(session)

        val online = AuthState.AuthenticatedOnline(session = session, accessToken = bundle.accessToken)
        _authState.value = online
        onSessionUpdated?.invoke(session, bundle.accessToken)
        return ApiResult(isSuccess = true, data = online)
    }

    fun provisionLocalOfflineAccount(
        username: String,
        rawPassword: String,
        organization: String = "*",
        tenant: String = "PLANT_01",
        employeeId: String = "",
        displayName: String = ""
    ): LocalPasswordCredential {
        val cleanUser = username.trim().uppercase()
        val cred = LocalPasswordCredential(
            username = cleanUser,
            passwordHash = PasswordHasher.hashPassword(rawPassword),
            organization = organization.trim().uppercase().ifBlank { "*" },
            tenant = tenant.trim().ifBlank { "PLANT_01" },
            employeeId = employeeId.trim().ifBlank { "EMP-$cleanUser" },
            displayName = displayName.trim().ifBlank { cleanUser },
            updatedAtEpochMs = clockMs()
        )
        store.saveLocalCredential(cred)
        return cred
    }

    suspend fun signInWithUsernamePassword(
        username: String,
        password: String,
        connector: EamConnectorConfig = currentSettings().connector,
        isOnline: Boolean = true,
        allowOfflineFallback: Boolean = true,
        existingOidcConfig: OidcClientConfig = currentSettings().oidc
    ): ApiResult<AuthState> {
        val cleanUser = username.trim().uppercase()
        if (cleanUser.isBlank() || password.isEmpty()) {
            return ApiResult(isSuccess = false, rawError = "Username and password are required.")
        }

        store.saveAppSettings(
            AppAuthSettings(
                defaultAuthMode = AuthMode.USERNAME_PASSWORD,
                oidc = existingOidcConfig,
                connector = connector
            )
        )

        if (isOnline && onlinePasswordAuthenticator != null) {
            val onlineRes = onlinePasswordAuthenticator(cleanUser, password, connector)
            val remoteIdentity = onlineRes.data
            if (onlineRes.isSuccess && remoteIdentity != null) {
                val hashed = PasswordHasher.hashPassword(password)
                store.saveLocalCredential(
                    LocalPasswordCredential(
                        username = cleanUser,
                        passwordHash = hashed,
                        organization = remoteIdentity.organization,
                        tenant = remoteIdentity.tenant,
                        employeeId = remoteIdentity.employeeId,
                        displayName = remoteIdentity.name.ifBlank { cleanUser },
                        updatedAtEpochMs = clockMs()
                    )
                )
                val session = PersistedAuthSession(
                    authMode = AuthMode.USERNAME_PASSWORD,
                    identity = remoteIdentity,
                    locked = false,
                    lastOnlineAuthEpochMs = clockMs()
                )
                store.clearOidcTokens()
                store.saveSession(session)
                val auth = AuthState.AuthenticatedOnline(session = session, accessToken = null)
                _authState.value = auth
                onSessionUpdated?.invoke(session, null)
                return ApiResult(isSuccess = true, data = auth)
            }
            if (!allowOfflineFallback) {
                return ApiResult(
                    isSuccess = false,
                    rawError = onlineRes.rawError ?: "Invalid username or password."
                )
            }
            val cachedCred = store.loadLocalCredential(cleanUser)
            if (cachedCred == null || !PasswordHasher.verifyPassword(password, cachedCred.passwordHash)) {
                return ApiResult(
                    isSuccess = false,
                    rawError = onlineRes.rawError ?: "Invalid username or password."
                )
            }
            return completeLocalPasswordUnlock(cachedCred, connector)
        }

        val storedCred = store.loadLocalCredential(cleanUser)
        if (storedCred != null && PasswordHasher.verifyPassword(password, storedCred.passwordHash)) {
            return completeLocalPasswordUnlock(storedCred, connector)
        }
        return ApiResult(
            isSuccess = false,
            rawError = if (storedCred == null) {
                "No verified offline credential found for $cleanUser. Sign in online first."
            } else {
                "Invalid username or password."
            }
        )
    }

    private fun completeLocalPasswordUnlock(
        cred: LocalPasswordCredential,
        connector: EamConnectorConfig
    ): ApiResult<AuthState> {
        val identity = UserIdentity(
            oid = "local-${cred.username.lowercase()}",
            preferredUsername = cred.username,
            upn = "",
            username = cred.username,
            name = cred.displayName.ifBlank { cred.username },
            employeeId = cred.employeeId.ifBlank { "EMP-${cred.username}" },
            organization = connector.organization.ifBlank { cred.organization },
            tenant = connector.tenant.ifBlank { cred.tenant }
        )
        val session = PersistedAuthSession(
            authMode = AuthMode.USERNAME_PASSWORD,
            identity = identity,
            locked = false,
            lastOnlineAuthEpochMs = cred.updatedAtEpochMs
        )
        store.clearOidcTokens()
        store.saveSession(session)
        val offlineState = AuthState.AuthenticatedOfflineUnlocked(
            session = session,
            tokenExpiredWhileOffline = false,
            needsSilentRefreshOnReconnect = false
        )
        _authState.value = offlineState
        onSessionUpdated?.invoke(session, null)
        return ApiResult(isSuccess = true, data = offlineState)
    }

    fun setOfflineUnlockPin(pin: String): Boolean {
        val cleanPin = pin.trim()
        if (cleanPin.length < 4) return false
        val current = store.loadSession() ?: return false
        val updated = current.copy(localUnlockPinHash = PasswordHasher.hashPassword(cleanPin))
        store.saveSession(updated)
        refreshStateWithUpdatedSession(updated)
        return true
    }

    fun lockSession(reason: String = "Session locked. Verify locally to unlock offline workspace.") {
        val current = store.loadSession() ?: return
        val updated = current.copy(locked = true)
        store.saveSession(updated)
        _authState.value = AuthState.OfflineLocked(updated, reason)
        onSessionUpdated?.invoke(updated, null)
    }

    fun unlockOfflineWithSecret(secret: String): ApiResult<AuthState> {
        val session = store.loadSession()
            ?: return ApiResult(isSuccess = false, rawError = "No active offline session found.")
        val pinMatch = !session.localUnlockPinHash.isNullOrBlank()
            && PasswordHasher.verifyPassword(secret.trim(), session.localUnlockPinHash)
        val passwordMatch = store.loadLocalCredential(session.identity.username)?.let {
            PasswordHasher.verifyPassword(secret, it.passwordHash)
        } ?: false

        if (!pinMatch && !passwordMatch) {
            return ApiResult(isSuccess = false, rawError = "Local PIN or password verification failed.")
        }
        return finishLocalUnlock(session)
    }

    suspend fun unlockOfflineWithBiometrics(): ApiResult<AuthState> {
        val session = store.loadSession()
            ?: return ApiResult(isSuccess = false, rawError = "No active offline session found.")
        if (!biometricAuthenticator()) {
            return ApiResult(isSuccess = false, rawError = "Biometric verification was cancelled or is unavailable.")
        }
        return finishLocalUnlock(session)
    }

    private fun finishLocalUnlock(session: PersistedAuthSession): ApiResult<AuthState> {
        val unlockedSession = session.copy(locked = false)
        store.saveSession(unlockedSession)
        val tokens = store.loadOidcTokens()
        val expired = unlockedSession.authMode == AuthMode.OIDC
            && (tokens == null || tokens.isAccessTokenExpired(clockMs()))
        val unlockedState = AuthState.AuthenticatedOfflineUnlocked(
            session = unlockedSession,
            tokenExpiredWhileOffline = expired,
            needsSilentRefreshOnReconnect = unlockedSession.authMode == AuthMode.OIDC
        )
        _authState.value = unlockedState
        onSessionUpdated?.invoke(unlockedSession, tokens?.accessToken)
        return ApiResult(isSuccess = true, data = unlockedState)
    }

    suspend fun ensureReadyForSync(isOnline: Boolean, pendingMutationCount: Int = 0): SyncAuthReady {
        val session = store.loadSession()
        if (session == null) {
            _authState.value = AuthState.Unauthenticated
            onSessionUpdated?.invoke(null, null)
            return SyncAuthReady.InteractiveReauthRequired("No active authenticated session.")
        }
        if (session.locked) {
            _authState.value = AuthState.OfflineLocked(session)
            return SyncAuthReady.OfflineDeferred("Session is locked.")
        }

        if (!isOnline) {
            val tokens = if (session.authMode == AuthMode.OIDC) store.loadOidcTokens() else null
            val expired = session.authMode == AuthMode.OIDC && (tokens == null || tokens.isAccessTokenExpired(clockMs()))
            _authState.value = AuthState.AuthenticatedOfflineUnlocked(
                session = session,
                tokenExpiredWhileOffline = expired,
                needsSilentRefreshOnReconnect = session.authMode == AuthMode.OIDC
            )
            return SyncAuthReady.OfflineDeferred("Offline mode active; queued changes preserved locally.")
        }

        if (session.authMode == AuthMode.USERNAME_PASSWORD) {
            val validator = onlineSessionValidator
            if (validator != null) {
                val res = validator(session, currentSettings().connector)
                if (!res.isSuccess) {
                    val msg = res.rawError ?: "Service validation failed."
                    if (msg.contains("401") || msg.contains("403") || msg.contains("invalid", ignoreCase = true)) {
                        _authState.value = AuthState.ReauthRequired(session, msg, pendingMutationCount)
                        return SyncAuthReady.InteractiveReauthRequired(msg)
                    }
                    _authState.value = AuthState.AuthenticatedOfflineUnlocked(session, false, false)
                    return SyncAuthReady.OfflineDeferred(msg)
                }
            }
            val online = AuthState.AuthenticatedOnline(session = session, accessToken = null)
            _authState.value = online
            onSessionUpdated?.invoke(session, null)
            return SyncAuthReady.Ready(accessToken = null, identity = session.identity, eamSessionId = session.eamSessionId)
        }

        val tokens = store.loadOidcTokens()
        val now = clockMs()
        if (tokens != null && !tokens.isAccessTokenExpired(now)) {
            val online = AuthState.AuthenticatedOnline(session = session, accessToken = tokens.accessToken)
            _authState.value = online
            onSessionUpdated?.invoke(session, tokens.accessToken)
            return SyncAuthReady.Ready(tokens.accessToken, session.identity, session.eamSessionId)
        }

        val refreshToken = tokens?.refreshToken?.takeIf { it.isNotBlank() }
        if (refreshToken == null) {
            val reason = "OIDC access token expired and no refresh token is available."
            _authState.value = AuthState.ReauthRequired(session, reason, pendingMutationCount)
            onSessionUpdated?.invoke(session, null)
            return SyncAuthReady.InteractiveReauthRequired(reason)
        }

        val settings = currentSettings()
        val oidcCfg = settings.oidc
        val validation = OidcConfigValidator.validate(oidcCfg)
        if (!validation.isValid) {
            val reason = validation.formatSummary()
            _authState.value = AuthState.ReauthRequired(session, reason, pendingMutationCount)
            return SyncAuthReady.InteractiveReauthRequired(reason)
        }

        val discoveryRes = oidcClient.discover(oidcCfg)
        val discovery = discoveryRes.data
        if (!discoveryRes.isSuccess || discovery == null) {
            val msg = discoveryRes.rawError ?: "Unable to reach identity provider for token refresh."
            _authState.value = AuthState.AuthenticatedOfflineUnlocked(session, true, true)
            return SyncAuthReady.OfflineDeferred(msg)
        }

        return when (val refreshRes = oidcClient.refreshAccessToken(discovery, oidcCfg, refreshToken)) {
            is OidcRefreshResult.Success -> {
                val rTokens = refreshRes.tokens
                val verifyTarget = rTokens.idToken?.takeIf { it.isNotBlank() } ?: rTokens.accessToken
                val verified = jwtVerifier(verifyTarget, discovery.jwksUri, discovery.issuer, oidcCfg.clientId, null, clockMs())
                if (!verified.valid) {
                    val reason = verified.error ?: "Refreshed token failed verification."
                    _authState.value = AuthState.ReauthRequired(session, reason, pendingMutationCount)
                    return SyncAuthReady.InteractiveReauthRequired(reason)
                }
                val newNow = clockMs()
                val updatedBundle = OidcTokenBundle(
                    accessToken = rTokens.accessToken,
                    idToken = rTokens.idToken ?: tokens.idToken,
                    refreshToken = rTokens.refreshToken ?: refreshToken,
                    tokenType = rTokens.tokenType,
                    expiresAtEpochMs = newNow + ((rTokens.expiresIn ?: 3600L) * 1000L),
                    scope = rTokens.scope ?: tokens.scope,
                    issuer = discovery.issuer,
                    jwksUri = discovery.jwksUri ?: tokens.jwksUri,
                    endSessionEndpoint = discovery.endSessionEndpoint ?: tokens.endSessionEndpoint
                )
                val refreshedIdentity = extractUserIdentity(rTokens, oidcCfg, settings.connector)
                val updatedSession = session.copy(
                    identity = refreshedIdentity,
                    lastOnlineAuthEpochMs = newNow,
                    endSessionEndpoint = updatedBundle.endSessionEndpoint
                )
                store.saveOidcTokens(updatedBundle)
                store.saveSession(updatedSession)
                val online = AuthState.AuthenticatedOnline(updatedSession, updatedBundle.accessToken)
                _authState.value = online
                onSessionUpdated?.invoke(updatedSession, updatedBundle.accessToken)
                SyncAuthReady.Ready(updatedBundle.accessToken, refreshedIdentity, updatedSession.eamSessionId)
            }
            is OidcRefreshResult.InteractiveReauthRequired -> {
                val reason = "${refreshRes.errorCode}: ${refreshRes.description}"
                _authState.value = AuthState.ReauthRequired(session, reason, pendingMutationCount)
                onSessionUpdated?.invoke(session, null)
                SyncAuthReady.InteractiveReauthRequired(reason)
            }
            is OidcRefreshResult.TransientNetworkError -> {
                _authState.value = AuthState.AuthenticatedOfflineUnlocked(session, true, true)
                SyncAuthReady.OfflineDeferred(refreshRes.message)
            }
        }
    }

    fun signOut(): SignOutResult {
        val session = store.loadSession()
        val tokens = store.loadOidcTokens()
        val settings = currentSettings()

        val endSessionUrl = if (session?.authMode == AuthMode.OIDC
            && OidcConfigValidator.validate(settings.oidc).isValid
        ) {
            oidcClient.buildEndSessionUrl(
                endSessionEndpoint = session.endSessionEndpoint ?: tokens?.endSessionEndpoint,
                issuer = tokens?.issuer?.takeIf { it.isNotBlank() } ?: settings.oidc.authorityUrl(),
                config = settings.oidc,
                idTokenHint = tokens?.idToken
            )
        } else null

        store.purgeAllUserSessionSecrets()
        offlineStoragePurger()
        _authState.value = AuthState.Unauthenticated
        onSessionUpdated?.invoke(null, null)
        return SignOutResult(localDataPurged = true, endSessionUrl = endSessionUrl)
    }

    private fun refreshStateWithUpdatedSession(updated: PersistedAuthSession) {
        when (val cur = _authState.value) {
            is AuthState.AuthenticatedOnline -> _authState.value = cur.copy(session = updated)
            is AuthState.AuthenticatedOfflineUnlocked -> _authState.value = cur.copy(session = updated)
            is AuthState.OfflineLocked -> _authState.value = cur.copy(session = updated)
            is AuthState.ReauthRequired -> _authState.value = cur.copy(session = updated)
            AuthState.Unauthenticated -> Unit
        }
    }

    private fun extractUserIdentity(
        tokenResp: OidcTokenResponse,
        config: OidcClientConfig,
        connector: EamConnectorConfig
    ): UserIdentity {
        val primaryJwt = tokenResp.idToken?.takeIf { it.isNotBlank() } ?: tokenResp.accessToken
        val primaryClaims = EamOidcAuthClient.parseJwtClaims(primaryJwt)
        val accessClaims = EamOidcAuthClient.parseJwtClaims(tokenResp.accessToken)
        val customClaimVal = extractCustomClaim(primaryJwt, config.identityClaim)
            .ifBlank { extractCustomClaim(tokenResp.accessToken, config.identityClaim) }
        val customEmpVal = extractCustomClaim(primaryJwt, connector.employeeIdClaim)
            .ifBlank { extractCustomClaim(tokenResp.accessToken, connector.employeeIdClaim) }

        val rawUser = customClaimVal
            .ifBlank { accessClaims.eamUser }
            .ifBlank { primaryClaims.eamUser }
            .ifBlank { accessClaims.preferredUsername }
            .ifBlank { primaryClaims.preferredUsername }
            .ifBlank { primaryClaims.upn.substringBefore('@') }
            .ifBlank { accessClaims.subject }
        val normalizedUser = rawUser.substringBefore('@').trim().uppercase().ifBlank { "USER" }

        return UserIdentity(
            oid = accessClaims.oid.ifBlank { primaryClaims.oid }.ifBlank { primaryClaims.subject },
            preferredUsername = accessClaims.preferredUsername.ifBlank { primaryClaims.preferredUsername },
            upn = primaryClaims.upn.ifBlank { accessClaims.upn },
            username = normalizedUser,
            name = primaryClaims.displayName.ifBlank { accessClaims.displayName }.ifBlank { normalizedUser },
            email = primaryClaims.email.ifBlank { accessClaims.email },
            employeeId = customEmpVal.ifBlank { accessClaims.employeeId }.ifBlank { primaryClaims.employeeId }
                .ifBlank { "EMP-$normalizedUser" },
            organization = connector.organization.ifBlank { accessClaims.organization }.ifBlank { "*" },
            tenant = connector.tenant.ifBlank { accessClaims.tenant }.ifBlank { "PLANT_01" },
            roles = (accessClaims.roles + primaryClaims.roles).distinct(),
            groups = (accessClaims.groups + primaryClaims.groups).distinct()
        )
    }

    private fun extractCustomClaim(jwt: String, claimName: String): String {
        if (claimName.isBlank()) return ""
        val segs = jwt.trim().split('.')
        if (segs.size < 2) return ""
        return try {
            val obj = json.parseToJsonElement(EamOidcAuthClient.base64UrlDecode(segs[1]).decodeToString()).jsonObject
            when (val el = obj[claimName.trim()]) {
                is JsonPrimitive -> if (el.isString) el.content.trim() else ""
                is JsonArray -> (el.firstOrNull() as? JsonPrimitive)?.content?.trim().orEmpty()
                else -> ""
            }
        } catch (_: Throwable) {
            ""
        }
    }
}
