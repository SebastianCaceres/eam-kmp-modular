package com.example.kotlin_cern_light_offline_rewrite.auth

import com.example.kotlin_cern_light_offline_rewrite.PlatformSecureStorage
import com.example.kotlin_cern_light_offline_rewrite.PlatformStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * OS-backed encrypted storage abstraction for OIDC tokens, active sessions,
 * pending PKCE state, and salted password hashes.
 * Non-secret org configuration is stored in PlatformStorage.
 */
interface CredentialStore {
    val backendDescription: String
    val isOsBacked: Boolean

    fun saveOidcTokens(tokens: OidcTokenBundle)
    fun loadOidcTokens(): OidcTokenBundle?
    fun clearOidcTokens()

    fun saveSession(session: PersistedAuthSession)
    fun loadSession(): PersistedAuthSession?
    fun clearSession()

    fun savePendingPkceFlow(flow: PendingOidcPkceFlow)
    fun loadPendingPkceFlow(): PendingOidcPkceFlow?
    fun clearPendingPkceFlow()

    fun saveLocalCredential(credential: LocalPasswordCredential)
    fun loadLocalCredential(username: String): LocalPasswordCredential?
    fun removeLocalCredential(username: String)

    fun saveConnectorSecret(secret: String)
    fun loadConnectorSecret(): String?
    fun clearConnectorSecret()

    fun saveAppSettings(settings: AppAuthSettings)
    fun loadAppSettings(): AppAuthSettings?

    fun purgeAllUserSessionSecrets()
}

private val authStoreJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

class PlatformSecureCredentialStore : CredentialStore {
    companion object {
        private const val KEY_OIDC_TOKENS = "auth_oidc_tokens_v1"
        private const val KEY_ACTIVE_SESSION = "auth_active_session_v1"
        private const val KEY_PENDING_PKCE = "auth_pending_pkce_v1"
        private const val KEY_LOCAL_CRED_PREFIX = "auth_local_cred_"
        private const val KEY_LOCAL_CRED_USERS = "auth_local_cred_users_v1"
        private const val KEY_CONNECTOR_SECRET = "auth_connector_secret_v1"
        private const val KEY_APP_SETTINGS = "eam_app_auth_settings_v1"
    }

    override val backendDescription: String
        get() = PlatformSecureStorage.storageBackendName

    override val isOsBacked: Boolean
        get() = PlatformSecureStorage.isHardwareOrOsBacked

    override fun saveOidcTokens(tokens: OidcTokenBundle) {
        PlatformSecureStorage.putSecret(KEY_OIDC_TOKENS, authStoreJson.encodeToString(tokens))
    }

    override fun loadOidcTokens(): OidcTokenBundle? {
        val raw = PlatformSecureStorage.getSecret(KEY_OIDC_TOKENS) ?: return null
        return runCatching { authStoreJson.decodeFromString<OidcTokenBundle>(raw) }.getOrNull()
    }

    override fun clearOidcTokens() {
        PlatformSecureStorage.removeSecret(KEY_OIDC_TOKENS)
    }

    override fun saveSession(session: PersistedAuthSession) {
        PlatformSecureStorage.putSecret(KEY_ACTIVE_SESSION, authStoreJson.encodeToString(session))
    }

    override fun loadSession(): PersistedAuthSession? {
        val raw = PlatformSecureStorage.getSecret(KEY_ACTIVE_SESSION) ?: return null
        return runCatching { authStoreJson.decodeFromString<PersistedAuthSession>(raw) }.getOrNull()
    }

    override fun clearSession() {
        PlatformSecureStorage.removeSecret(KEY_ACTIVE_SESSION)
    }

    override fun savePendingPkceFlow(flow: PendingOidcPkceFlow) {
        PlatformSecureStorage.putSecret(KEY_PENDING_PKCE, authStoreJson.encodeToString(flow))
    }

    override fun loadPendingPkceFlow(): PendingOidcPkceFlow? {
        val raw = PlatformSecureStorage.getSecret(KEY_PENDING_PKCE) ?: return null
        return runCatching { authStoreJson.decodeFromString<PendingOidcPkceFlow>(raw) }.getOrNull()
    }

    override fun clearPendingPkceFlow() {
        PlatformSecureStorage.removeSecret(KEY_PENDING_PKCE)
    }

    override fun saveLocalCredential(credential: LocalPasswordCredential) {
        val norm = credential.username.trim().uppercase()
        PlatformSecureStorage.putSecret(
            KEY_LOCAL_CRED_PREFIX + norm,
            authStoreJson.encodeToString(credential.copy(username = norm))
        )
        val users = loadIndexedUsers().toMutableSet().apply { add(norm) }
        PlatformSecureStorage.putSecret(KEY_LOCAL_CRED_USERS, authStoreJson.encodeToString(users.toList()))
    }

    override fun loadLocalCredential(username: String): LocalPasswordCredential? {
        val norm = username.trim().uppercase()
        if (norm.isBlank()) return null
        val raw = PlatformSecureStorage.getSecret(KEY_LOCAL_CRED_PREFIX + norm) ?: return null
        return runCatching { authStoreJson.decodeFromString<LocalPasswordCredential>(raw) }.getOrNull()
    }

    override fun removeLocalCredential(username: String) {
        val norm = username.trim().uppercase()
        PlatformSecureStorage.removeSecret(KEY_LOCAL_CRED_PREFIX + norm)
        val users = loadIndexedUsers().filterNot { it == norm }
        if (users.isEmpty()) {
            PlatformSecureStorage.removeSecret(KEY_LOCAL_CRED_USERS)
        } else {
            PlatformSecureStorage.putSecret(KEY_LOCAL_CRED_USERS, authStoreJson.encodeToString(users))
        }
    }

    override fun saveConnectorSecret(secret: String) {
        PlatformSecureStorage.putSecret(KEY_CONNECTOR_SECRET, secret)
    }

    override fun loadConnectorSecret(): String? =
        PlatformSecureStorage.getSecret(KEY_CONNECTOR_SECRET)

    override fun clearConnectorSecret() {
        PlatformSecureStorage.removeSecret(KEY_CONNECTOR_SECRET)
    }

    override fun saveAppSettings(settings: AppAuthSettings) {
        PlatformStorage.saveString(KEY_APP_SETTINGS, authStoreJson.encodeToString(settings))
    }

    override fun loadAppSettings(): AppAuthSettings? {
        val raw = PlatformStorage.loadString(KEY_APP_SETTINGS) ?: return null
        return runCatching { authStoreJson.decodeFromString<AppAuthSettings>(raw) }.getOrNull()
    }

    override fun purgeAllUserSessionSecrets() {
        PlatformSecureStorage.clearAllSecrets()
    }

    private fun loadIndexedUsers(): List<String> {
        val raw = PlatformSecureStorage.getSecret(KEY_LOCAL_CRED_USERS) ?: return emptyList()
        return runCatching { authStoreJson.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }
}

class InMemoryCredentialStore : CredentialStore {
    override val backendDescription: String = "In-Memory Test Vault"
    override val isOsBacked: Boolean = false

    private var oidcTokens: OidcTokenBundle? = null
    private var session: PersistedAuthSession? = null
    private var pendingPkce: PendingOidcPkceFlow? = null
    private val localCreds = mutableMapOf<String, LocalPasswordCredential>()
    private var connectorSecret: String? = null
    private var appSettings: AppAuthSettings? = null

    override fun saveOidcTokens(tokens: OidcTokenBundle) { oidcTokens = tokens }
    override fun loadOidcTokens(): OidcTokenBundle? = oidcTokens
    override fun clearOidcTokens() { oidcTokens = null }

    override fun saveSession(session: PersistedAuthSession) { this.session = session }
    override fun loadSession(): PersistedAuthSession? = session
    override fun clearSession() { session = null }

    override fun savePendingPkceFlow(flow: PendingOidcPkceFlow) { pendingPkce = flow }
    override fun loadPendingPkceFlow(): PendingOidcPkceFlow? = pendingPkce
    override fun clearPendingPkceFlow() { pendingPkce = null }

    override fun saveLocalCredential(credential: LocalPasswordCredential) {
        val norm = credential.username.trim().uppercase()
        localCreds[norm] = credential.copy(username = norm)
    }

    override fun loadLocalCredential(username: String): LocalPasswordCredential? =
        localCreds[username.trim().uppercase()]

    override fun removeLocalCredential(username: String) {
        localCreds.remove(username.trim().uppercase())
    }

    override fun saveConnectorSecret(secret: String) { connectorSecret = secret }
    override fun loadConnectorSecret(): String? = connectorSecret
    override fun clearConnectorSecret() { connectorSecret = null }

    override fun saveAppSettings(settings: AppAuthSettings) { appSettings = settings }
    override fun loadAppSettings(): AppAuthSettings? = appSettings

    override fun purgeAllUserSessionSecrets() {
        oidcTokens = null
        session = null
        pendingPkce = null
        localCreds.clear()
        connectorSecret = null
    }
}
