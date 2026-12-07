package com.example.kotlin_cern_light_offline_rewrite.auth

import kotlinx.serialization.Serializable

@Serializable
enum class AuthMode {
    OIDC,
    USERNAME_PASSWORD
}

@Serializable
data class UserIdentity(
    val oid: String = "",
    val preferredUsername: String = "",
    val upn: String = "",
    val username: String = "",
    val name: String = "",
    val email: String = "",
    val employeeId: String = "",
    val organization: String = "*",
    val tenant: String = "PLANT_01",
    val roles: List<String> = emptyList(),
    val groups: List<String> = emptyList()
) {
    fun storageScopeKey(): String {
        val baseUser = username.ifBlank { preferredUsername.ifBlank { upn.substringBefore('@') } }
            .ifBlank { "USER" }
            .uppercase()
            .replace(Regex("[^A-Z0-9._-]"), "_")
        val subScope = oid.ifBlank { employeeId.ifBlank { "local" } }
            .take(16)
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return "${baseUser}_$subScope"
    }

    fun auditPrincipalId(): String =
        employeeId.ifBlank { username.ifBlank { preferredUsername.ifBlank { upn.ifBlank { oid } } } }
}

@Serializable
data class OidcTokenBundle(
    val accessToken: String,
    val idToken: String? = null,
    val refreshToken: String? = null,
    val tokenType: String = "Bearer",
    val expiresAtEpochMs: Long,
    val scope: String = "",
    val issuer: String = "",
    val jwksUri: String? = null,
    val endSessionEndpoint: String? = null
) {
    fun isAccessTokenExpired(nowEpochMs: Long, skewMs: Long = 60_000L): Boolean =
        expiresAtEpochMs <= nowEpochMs + skewMs
}

@Serializable
data class LocalPasswordCredential(
    val username: String,
    val passwordHash: String,
    val organization: String = "*",
    val tenant: String = "PLANT_01",
    val employeeId: String = "",
    val displayName: String = "",
    val updatedAtEpochMs: Long = 0L
)

@Serializable
data class PersistedAuthSession(
    val authMode: AuthMode,
    val identity: UserIdentity,
    val eamSessionId: String? = null,
    val localUnlockPinHash: String? = null,
    val locked: Boolean = false,
    val lastOnlineAuthEpochMs: Long = 0L,
    val endSessionEndpoint: String? = null
)

@Serializable
data class PendingOidcPkceFlow(
    val state: String,
    val nonce: String,
    val codeVerifier: String,
    val config: OidcClientConfig,
    val authorizationEndpoint: String,
    val tokenEndpoint: String,
    val jwksUri: String? = null,
    val endSessionEndpoint: String? = null,
    val issuer: String,
    val connector: EamConnectorConfig
)

sealed class AuthState {
    data object Unauthenticated : AuthState()

    data class OfflineLocked(
        val session: PersistedAuthSession,
        val reason: String = "Session locked. Verify locally to continue working offline."
    ) : AuthState()

    data class AuthenticatedOnline(
        val session: PersistedAuthSession,
        val accessToken: String? = null
    ) : AuthState()

    data class AuthenticatedOfflineUnlocked(
        val session: PersistedAuthSession,
        val tokenExpiredWhileOffline: Boolean = false,
        val needsSilentRefreshOnReconnect: Boolean = false
    ) : AuthState()

    data class ReauthRequired(
        val session: PersistedAuthSession,
        val reason: String,
        val preservedPendingMutations: Int = 0
    ) : AuthState()
}

sealed class SyncAuthReady {
    data class Ready(
        val accessToken: String?,
        val identity: UserIdentity,
        val eamSessionId: String? = null
    ) : SyncAuthReady()

    data class OfflineDeferred(
        val reason: String
    ) : SyncAuthReady()

    data class InteractiveReauthRequired(
        val reason: String
    ) : SyncAuthReady()
}

data class SignOutResult(
    val localDataPurged: Boolean,
    val endSessionUrl: String? = null
)
