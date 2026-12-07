package com.example.kotlin_cern_light_offline_rewrite

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamOidcAuthClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class AndroidPlatform : Platform {
    override val name: String = "Android ${Build.VERSION.SDK_INT}"
}

actual fun getPlatform(): Platform = AndroidPlatform()

actual object PlatformStorage {
    private val cache = ConcurrentHashMap<String, String>()
    @Volatile
    private var appFilesDir: File? = null

    fun init(context: Context) {
        val dir = File(context.applicationContext.filesDir, "eam_kmp_modular_offline")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        appFilesDir = dir
    }

    private fun resolveStorageDir(): File {
        appFilesDir?.let { return it }
        val fallback = File(System.getProperty("java.io.tmpdir"), ".eam-kmp-modular-android")
        if (!fallback.exists()) {
            fallback.mkdirs()
        }
        return fallback
    }

    private fun fileForKey(key: String): File {
        val safeName = key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(resolveStorageDir(), "$safeName.dat")
    }

    actual fun saveString(key: String, value: String) {
        cache[key] = value
        try {
            fileForKey(key).writeText(value, Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    actual fun loadString(key: String): String? {
        cache[key]?.let { return it }
        return try {
            val file = fileForKey(key)
            if (file.exists()) {
                val content = file.readText(Charsets.UTF_8)
                cache[key] = content
                content
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    actual fun removeKey(key: String) {
        cache.remove(key)
        try {
            val file = fileForKey(key)
            if (file.exists()) {
                file.delete()
            }
        } catch (_: Throwable) {
        }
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
            errorDescription = "Use Direct SSO Sign-In (Entra ID / OIDC credentials) on Android."
        )
    }
}

actual object PlatformSecureStorage {
    private const val KEYSTORE_ALIAS = "eam_dark_auth_master_key"
    private val random = SecureRandom()
    private val memoryCache = ConcurrentHashMap<String, String>()
    @Volatile
    private var vaultDirOverride: File? = null
    @Volatile
    private var androidKeystoreAvailable: Boolean = true

    actual val storageBackendName: String
        get() = if (androidKeystoreAvailable) "Android Keystore + AES-256-GCM Vault" else "User-Bound PBKDF2 + AES-256-GCM Vault"

    actual val isHardwareOrOsBacked: Boolean
        get() = androidKeystoreAvailable

    private fun vaultDir(): File {
        vaultDirOverride?.let { return it }
        val base = File(System.getProperty("java.io.tmpdir"), ".eam-kmp-modular-android-vault")
        if (!base.exists()) base.mkdirs()
        return base.also { vaultDirOverride = it }
    }

    private fun secretFile(key: String): File {
        val safe = key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(vaultDir(), "$safe.enc")
    }

    private fun getOrCreateKey(): SecretKey {
        return try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)
            val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) {
                androidKeystoreAvailable = true
                existing
            } else {
                val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                val spec = KeyGenParameterSpec.Builder(
                    KEYSTORE_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                keyGen.init(spec)
                androidKeystoreAvailable = true
                keyGen.generateKey()
            }
        } catch (_: Throwable) {
            androidKeystoreAvailable = false
            val material = (System.getProperty("user.name").orEmpty() + "|eam-kmp-modular-android-fallback").toCharArray()
            val salt = "eam-android-fallback-v1".toByteArray(StandardCharsets.UTF_8)
            val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(PBEKeySpec(material, salt, 50_000, 256)).encoded
            SecretKeySpec(derived, "AES")
        }
    }

    actual fun putSecret(key: String, plaintext: String) {
        memoryCache[key] = plaintext
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv ?: ByteArray(12).also { random.nextBytes(it) }
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val encoded = "v1:" + Base64.getEncoder().encodeToString(iv) + ":" + Base64.getEncoder().encodeToString(ciphertext)
        secretFile(key).writeText(encoded, Charsets.UTF_8)
    }

    actual fun getSecret(key: String): String? {
        memoryCache[key]?.let { return it }
        val file = secretFile(key)
        if (!file.exists()) return null
        return try {
            val parts = file.readText(Charsets.UTF_8).trim().split(':')
            if (parts.size != 3 || parts[0] != "v1") return null
            val iv = Base64.getDecoder().decode(parts[1])
            val ct = Base64.getDecoder().decode(parts[2])
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), StandardCharsets.UTF_8).also { memoryCache[key] = it }
        } catch (_: Throwable) {
            null
        }
    }

    actual fun removeSecret(key: String) {
        memoryCache.remove(key)
        runCatching {
            val file = secretFile(key)
            if (file.exists()) file.delete()
        }
    }

    actual fun clearAllSecrets() {
        memoryCache.clear()
        runCatching {
            vaultDir().listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".enc")) file.delete()
            }
        }
    }
}

actual object PlatformBiometricUnlock {
    actual val isAvailable: Boolean = false
    actual suspend fun authenticate(promptTitle: String, promptSubtitle: String): Boolean = false
}

private val androidSecureRandom = SecureRandom()

actual fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also { androidSecureRandom.nextBytes(it) }

actual fun pbkdf2HmacSha256(
    password: ByteArray,
    salt: ByteArray,
    iterations: Int,
    keyLengthBytes: Int
): ByteArray {
    val chars = CharArray(password.size) { idx -> (password[idx].toInt() and 0xff).toChar() }
    val spec = PBEKeySpec(chars, salt, iterations, keyLengthBytes * 8)
    return try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
        chars.fill('\u0000')
    }
}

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
