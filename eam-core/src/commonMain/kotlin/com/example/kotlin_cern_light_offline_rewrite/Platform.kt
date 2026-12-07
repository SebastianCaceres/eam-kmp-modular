package com.example.kotlin_cern_light_offline_rewrite

interface Platform {
    val name: String
}

data class SsoCallbackResult(
    val code: String? = null,
    val state: String? = null,
    val error: String? = null,
    val errorDescription: String? = null
)

data class VerifiedJwtResult(
    val valid: Boolean,
    val issuer: String = "",
    val subject: String = "",
    val nonce: String? = null,
    val expiresAtEpochSec: Long? = null,
    val error: String? = null
)

expect fun getPlatform(): Platform

expect object PlatformStorage {
    fun saveString(key: String, value: String)
    fun loadString(key: String): String?
    fun removeKey(key: String)
    fun getUrlQueryParam(param: String): String?
}

expect object PlatformSecureStorage {
    val storageBackendName: String
    val isHardwareOrOsBacked: Boolean
    fun putSecret(key: String, plaintext: String)
    fun getSecret(key: String): String?
    fun removeSecret(key: String)
    fun clearAllSecrets()
}

expect object PlatformBiometricUnlock {
    val isAvailable: Boolean
    suspend fun authenticate(promptTitle: String, promptSubtitle: String): Boolean
}

expect fun secureRandomBytes(size: Int): ByteArray

expect fun pbkdf2HmacSha256(
    password: ByteArray,
    salt: ByteArray,
    iterations: Int,
    keyLengthBytes: Int
): ByteArray

expect object PlatformOidcVerifier {
    suspend fun verifyJwtWithJwks(
        jwt: String,
        jwksUri: String?,
        expectedIssuer: String?,
        expectedAudience: String?,
        expectedNonce: String?,
        nowEpochMs: Long
    ): VerifiedJwtResult
}

expect object PlatformSso {
    val supportsBrowserRedirect: Boolean
    val supportsLoopbackCallback: Boolean
    fun currentRedirectUri(): String
    fun launchBrowserRedirect(authorizeUrl: String): Boolean
    fun consumeBrowserCallback(): SsoCallbackResult?
    suspend fun launchDesktopLoopbackFlow(
        authorizeUrl: String,
        callbackUrl: String = currentRedirectUri(),
        timeoutMs: Long = 120_000L
    ): SsoCallbackResult
}

expect object PlatformWebA11y {
    fun setPasswordFieldFocused(focused: Boolean)
}
