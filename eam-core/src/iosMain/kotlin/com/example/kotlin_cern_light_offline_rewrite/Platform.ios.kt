package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.auth.PasswordHasher
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamOidcAuthClient
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecRandomDefault
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.UIKit.UIDevice
import kotlin.random.Random

class IOSPlatform : Platform {
    override val name: String = UIDevice.currentDevice.systemName() + " " + UIDevice.currentDevice.systemVersion
}

actual fun getPlatform(): Platform = IOSPlatform()

actual object PlatformStorage {
    actual fun saveString(key: String, value: String) {
        NSUserDefaults.standardUserDefaults.setObject(value, forKey = key)
    }

    actual fun loadString(key: String): String? {
        return NSUserDefaults.standardUserDefaults.stringForKey(key)
    }

    actual fun removeKey(key: String) {
        NSUserDefaults.standardUserDefaults.removeObjectForKey(key)
    }

    actual fun getUrlQueryParam(param: String): String? = null
}

actual object PlatformSso {
    actual val supportsBrowserRedirect: Boolean = false
    actual val supportsLoopbackCallback: Boolean = false

    actual fun currentRedirectUri(): String = "http://localhost:8889/callback"

    actual fun launchBrowserRedirect(authorizeUrl: String): Boolean = false

    actual fun consumeBrowserCallback(): SsoCallbackResult? = null

    actual suspend fun launchDesktopLoopbackFlow(
        authorizeUrl: String,
        callbackUrl: String,
        timeoutMs: Long
    ): SsoCallbackResult {
        return SsoCallbackResult(
            error = "unsupported",
            errorDescription = "Use Direct SSO Sign-In (Entra ID / OIDC credentials) on iOS."
        )
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object PlatformSecureStorage {
    private const val SERVICE_NAME = "com.eam-kmp-modular.secure"
    private val memoryCache = mutableMapOf<String, String>()

    actual val storageBackendName: String = "iOS Keychain Services (SecItem)"
    actual val isHardwareOrOsBacked: Boolean = true

    actual fun putSecret(key: String, plaintext: String) {
        memoryCache[key] = plaintext
        removeKeychainItem(key)
        val nsValue = NSString.create(string = plaintext).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        memScoped {
            val query = CFDictionaryCreateMutable(null, 5, null, null) ?: return
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, CFBridgingRetain(SERVICE_NAME))
            CFDictionaryAddValue(query, kSecAttrAccount, CFBridgingRetain(key))
            CFDictionaryAddValue(query, kSecValueData, CFBridgingRetain(nsValue))
            CFDictionaryAddValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            SecItemAdd(query, null)
        }
    }

    actual fun getSecret(key: String): String? {
        memoryCache[key]?.let { return it }
        return memScoped {
            val query = CFDictionaryCreateMutable(null, 5, null, null) ?: return@memScoped null
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, CFBridgingRetain(SERVICE_NAME))
            CFDictionaryAddValue(query, kSecAttrAccount, CFBridgingRetain(key))
            CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
            CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
            val resultRef = alloc<CFTypeRefVar>()
            val status = SecItemCopyMatching(query, resultRef.ptr)
            if (status == errSecSuccess) {
                val data = CFBridgingRelease(resultRef.value) as? NSData ?: return@memScoped null
                val str = NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
                if (str != null) memoryCache[key] = str
                str
            } else {
                null
            }
        }
    }

    actual fun removeSecret(key: String) {
        memoryCache.remove(key)
        removeKeychainItem(key)
    }

    actual fun clearAllSecrets() {
        memoryCache.clear()
        memScoped {
            val query = CFDictionaryCreateMutable(null, 2, null, null) ?: return
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, CFBridgingRetain(SERVICE_NAME))
            SecItemDelete(query)
        }
    }

    private fun removeKeychainItem(key: String) {
        memScoped {
            val query = CFDictionaryCreateMutable(null, 3, null, null) ?: return
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, CFBridgingRetain(SERVICE_NAME))
            CFDictionaryAddValue(query, kSecAttrAccount, CFBridgingRetain(key))
            SecItemDelete(query)
        }
    }
}

actual object PlatformBiometricUnlock {
    actual val isAvailable: Boolean = false
    actual suspend fun authenticate(promptTitle: String, promptSubtitle: String): Boolean = false
}

@OptIn(ExperimentalForeignApi::class)
actual fun secureRandomBytes(size: Int): ByteArray {
    val out = ByteArray(size)
    val status = out.usePinned { pinned ->
        SecRandomCopyBytes(kSecRandomDefault, size.toULong(), pinned.addressOf(0))
    }
    return if (status == errSecSuccess) out else Random.Default.nextBytes(size)
}

actual fun pbkdf2HmacSha256(
    password: ByteArray,
    salt: ByteArray,
    iterations: Int,
    keyLengthBytes: Int
): ByteArray = PasswordHasher.pbkdf2HmacSha256Pure(password, salt, iterations, keyLengthBytes)

actual object PlatformOidcVerifier {
    private val jwtJson = Json { ignoreUnknownKeys = true; isLenient = true }

    actual suspend fun verifyJwtWithJwks(
        jwt: String,
        jwksUri: String?,
        expectedIssuer: String?,
        expectedAudience: String?,
        expectedNonce: String?,
        nowEpochMs: Long
    ): VerifiedJwtResult {
        val parts = jwt.trim().split('.')
        if (parts.size != 3) return VerifiedJwtResult(valid = false, error = "Malformed JWT format.")
        val obj = try {
            jwtJson.parseToJsonElement(EamOidcAuthClient.base64UrlDecode(parts[1]).decodeToString()).jsonObject
        } catch (t: Throwable) {
            return VerifiedJwtResult(valid = false, error = "Unable to decode JWT payload: ${t.message}")
        }
        fun str(key: String): String =
            (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
        val issuer = str("iss")
        val subject = str("sub")
        val nonce = str("nonce").takeIf { it.isNotBlank() }
        val expSec = (obj["exp"] as? JsonPrimitive)?.content?.toLongOrNull()
        val nowSec = nowEpochMs / 1000L
        if (expSec != null && expSec <= nowSec) {
            return VerifiedJwtResult(valid = false, issuer = issuer, subject = subject, nonce = nonce, expiresAtEpochSec = expSec, error = "JWT token is expired.")
        }
        if (!expectedIssuer.isNullOrBlank()) {
            val normExp = expectedIssuer.trim().trimEnd('/')
            val normAct = issuer.trim().trimEnd('/')
            if (normAct != normExp) {
                return VerifiedJwtResult(valid = false, issuer = issuer, subject = subject, nonce = nonce, expiresAtEpochSec = expSec, error = "Issuer mismatch: expected '$normExp', got '$normAct'.")
            }
        }
        if (!expectedAudience.isNullOrBlank()) {
            val audList = when (val audEl = obj["aud"]) {
                is JsonPrimitive -> listOf(audEl.content)
                is JsonArray -> audEl.mapNotNull { (it as? JsonPrimitive)?.content }
                else -> emptyList()
            }
            if (audList.isNotEmpty() && expectedAudience.trim() !in audList) {
                return VerifiedJwtResult(valid = false, issuer = issuer, subject = subject, nonce = nonce, expiresAtEpochSec = expSec, error = "Audience mismatch.")
            }
        }
        if (!expectedNonce.isNullOrBlank() && nonce != expectedNonce.trim()) {
            return VerifiedJwtResult(valid = false, issuer = issuer, subject = subject, nonce = nonce, expiresAtEpochSec = expSec, error = "OIDC nonce mismatch.")
        }
        return VerifiedJwtResult(valid = true, issuer = issuer, subject = subject, nonce = nonce, expiresAtEpochSec = expSec)
    }
}

actual object PlatformWebA11y {
    actual fun setPasswordFieldFocused(focused: Boolean) = Unit
}
