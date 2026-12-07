package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.network.core.EamOidcAuthClient
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.crypto.RSASSAVerifier
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jwt.SignedJWT
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.awt.Desktop
import java.io.File
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class JVMPlatform : Platform {
    override val name: String = "Java ${System.getProperty("java.version")}"
}

actual fun getPlatform(): Platform = JVMPlatform()

actual object PlatformStorage {
    private val cache = ConcurrentHashMap<String, String>()
    private val storageDir: File by lazy {
        val dir = File(System.getProperty("user.home"), ".eam-kmp-modular")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        dir
    }

    private fun fileForKey(key: String): File {
        val safeName = key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(storageDir, "$safeName.dat")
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
    private const val LOOPBACK_PORT = 8889

    actual val supportsBrowserRedirect: Boolean = false
    actual val supportsLoopbackCallback: Boolean = true

    actual fun currentRedirectUri(): String = "http://localhost:$LOOPBACK_PORT/callback"

    actual fun launchBrowserRedirect(authorizeUrl: String): Boolean {
        return try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI(authorizeUrl))
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    actual fun consumeBrowserCallback(): SsoCallbackResult? = null

    actual suspend fun launchDesktopLoopbackFlow(
        authorizeUrl: String,
        callbackUrl: String,
        timeoutMs: Long
    ): SsoCallbackResult {
        val (listenPort, callbackPath) = parseLoopbackEndpoint(callbackUrl)
        val deferred = CompletableDeferred<SsoCallbackResult>()
        var server: HttpServer? = null
        return try {
            server = withContext(Dispatchers.IO) {
                HttpServer.create(InetSocketAddress("127.0.0.1", listenPort), 0).apply {
                    createContext(callbackPath) { exchange ->
                        val query = exchange.requestURI.rawQuery.orEmpty()
                        val params = parseQuery(query)
                        val result = SsoCallbackResult(
                            code = params["code"],
                            state = params["state"],
                            error = params["error"],
                            errorDescription = params["error_description"]
                        )
                        val html = """
                            <!DOCTYPE html>
                            <html>
                            <head><meta charset="UTF-8"><title>EAM Kotlin Multiplatform SSO</title></head>
                            <body style="font-family:sans-serif;padding:32px;background:#f8fafc;color:#0f172a">
                              <h2>EAM Kotlin Multiplatform SSO Sign-In Complete</h2>
                              <p>Authentication response received. You may close this browser tab and return to EAM Kotlin Multiplatform.</p>
                            </body>
                            </html>
                        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                        exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                        exchange.sendResponseHeaders(200, html.size.toLong())
                        exchange.responseBody.use { it.write(html) }
                        deferred.complete(result)
                    }
                    executor = null
                    start()
                }
            }

            val launched = withContext(Dispatchers.IO) { launchBrowserRedirect(authorizeUrl) }
            if (!launched) {
                return SsoCallbackResult(
                    error = "desktop_browse_unsupported",
                    errorDescription = "System browser cannot be opened automatically; use Direct SSO Sign-In below."
                )
            }

            withTimeoutOrNull(timeoutMs) { deferred.await() }
                ?: SsoCallbackResult(
                    error = "timeout",
                    errorDescription = "Timed out waiting for SSO browser callback on port $listenPort$callbackPath."
                )
        } catch (t: Throwable) {
            SsoCallbackResult(
                error = "loopback_error",
                errorDescription = t.message ?: "Failed to start local SSO callback listener on port $listenPort."
            )
        } finally {
            try {
                server?.stop(0)
            } catch (_: Throwable) {
            }
        }
    }

    private fun parseLoopbackEndpoint(callbackUrl: String): Pair<Int, String> {
        return try {
            val uri = URI(callbackUrl.trim())
            val port = if (uri.port > 0) uri.port else LOOPBACK_PORT
            val path = uri.path?.takeIf { it.isNotBlank() && it.startsWith("/") } ?: "/callback"
            port to path
        } catch (_: Throwable) {
            LOOPBACK_PORT to "/callback"
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val out = linkedMapOf<String, String>()
        for (pair in query.split("&")) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
            val key = URLDecoder.decode(rawKey, StandardCharsets.UTF_8.name())
            val value = URLDecoder.decode(rawVal, StandardCharsets.UTF_8.name())
            out[key] = value
        }
        return out
    }
}

actual object PlatformSecureStorage {
    private val vaultDir: File by lazy {
        File(File(System.getProperty("user.home"), ".eam-kmp-modular"), "secure_vault").apply {
            if (!exists()) mkdirs()
        }
    }
    private val random = SecureRandom()
    private val memoryCache = ConcurrentHashMap<String, String>()
    @Volatile
    private var cachedMasterKey: SecretKeySpec? = null
    @Volatile
    private var dpapiActive: Boolean = false

    actual val storageBackendName: String
        get() {
            ensureMasterKey()
            return if (dpapiActive) "Windows DPAPI + AES-256-GCM Vault" else "OS User-Bound PBKDF2 + AES-256-GCM Vault"
        }

    actual val isHardwareOrOsBacked: Boolean
        get() {
            ensureMasterKey()
            return dpapiActive
        }

    actual fun putSecret(key: String, plaintext: String) {
        memoryCache[key] = plaintext
        val masterKey = ensureMasterKey()
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey, GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        val encoded = "v1:" + Base64.getEncoder().encodeToString(combined)
        secretFile(key).writeText(encoded, Charsets.UTF_8)
    }

    actual fun getSecret(key: String): String? {
        memoryCache[key]?.let { return it }
        val file = secretFile(key)
        if (!file.exists()) return null
        return try {
            val raw = file.readText(Charsets.UTF_8).trim()
            if (!raw.startsWith("v1:")) return null
            val combined = Base64.getDecoder().decode(raw.removePrefix("v1:"))
            if (combined.size <= 12) return null
            val iv = combined.copyOfRange(0, 12)
            val ciphertext = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, ensureMasterKey(), GCMParameterSpec(128, iv))
            val plain = String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
            memoryCache[key] = plain
            plain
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
            vaultDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".enc")) {
                    file.delete()
                }
            }
        }
    }

    private fun secretFile(key: String): File {
        val safe = key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(vaultDir, "$safe.enc")
    }

    private fun ensureMasterKey(): SecretKeySpec {
        cachedMasterKey?.let { return it }
        synchronized(this) {
            cachedMasterKey?.let { return it }
            val keyFile = File(vaultDir, "vault.key")
            if (keyFile.exists()) {
                val stored = runCatching { keyFile.readText(Charsets.UTF_8).trim() }.getOrNull().orEmpty()
                if (stored.startsWith("dpapi:")) {
                    val unsealed = unsealWithWindowsDpapi(stored.removePrefix("dpapi:"))
                    if (unsealed != null && unsealed.size == 32) {
                        dpapiActive = true
                        return SecretKeySpec(unsealed, "AES").also { cachedMasterKey = it }
                    }
                } else if (stored.startsWith("kdf:")) {
                    val wrapped = Base64.getDecoder().decode(stored.removePrefix("kdf:"))
                    val unwrapped = unwrapWithUserBoundKey(wrapped)
                    if (unwrapped != null && unwrapped.size == 32) {
                        dpapiActive = false
                        return SecretKeySpec(unwrapped, "AES").also { cachedMasterKey = it }
                    }
                }
            }
            val rawMaster = ByteArray(32).also { random.nextBytes(it) }
            val dpapiSealed = sealWithWindowsDpapi(rawMaster)
            if (dpapiSealed != null) {
                keyFile.writeText("dpapi:$dpapiSealed", Charsets.UTF_8)
                dpapiActive = true
            } else {
                val wrapped = wrapWithUserBoundKey(rawMaster)
                keyFile.writeText("kdf:" + Base64.getEncoder().encodeToString(wrapped), Charsets.UTF_8)
                dpapiActive = false
            }
            return SecretKeySpec(rawMaster, "AES").also { cachedMasterKey = it }
        }
    }

    private fun isWindows(): Boolean =
        System.getProperty("os.name").orEmpty().lowercase().contains("win")

    private fun sealWithWindowsDpapi(rawKey: ByteArray): String? {
        if (!isWindows()) return null
        return runCatching {
            val b64 = Base64.getEncoder().encodeToString(rawKey)
            val script = "Add-Type -AssemblyName System.Security; " +
                "\$b=[Convert]::FromBase64String('$b64'); " +
                "\$p=[System.Security.Cryptography.ProtectedData]::Protect(\$b,\$null,[System.Security.Cryptography.DataProtectionScope]::CurrentUser); " +
                "[Convert]::ToBase64String(\$p)"
            val proc = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader().readText().trim()
            if (proc.waitFor() == 0 && output.isNotBlank()) output.lines().last().trim() else null
        }.getOrNull()
    }

    private fun unsealWithWindowsDpapi(protectedB64: String): ByteArray? {
        if (!isWindows()) return null
        val sanitized = protectedB64.replace(Regex("[^A-Za-z0-9+/=]"), "")
        if (sanitized.isBlank()) return null
        return runCatching {
            val script = "Add-Type -AssemblyName System.Security; " +
                "\$p=[Convert]::FromBase64String('$sanitized'); " +
                "\$b=[System.Security.Cryptography.ProtectedData]::Unprotect(\$p,\$null,[System.Security.Cryptography.DataProtectionScope]::CurrentUser); " +
                "[Convert]::ToBase64String(\$b)"
            val proc = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader().readText().trim()
            if (proc.waitFor() == 0 && output.isNotBlank()) {
                Base64.getDecoder().decode(output.lines().last().trim())
            } else null
        }.getOrNull()
    }

    private fun deriveOsUserWrapKey(): SecretKeySpec {
        val material = (System.getProperty("user.name").orEmpty() + "|" + System.getProperty("user.home").orEmpty() + "|eam-kmp-modular-vault")
        val salt = "eam-kmp-modular-os-user-wrap-v1".toByteArray(StandardCharsets.UTF_8)
        val spec = PBEKeySpec(material.toCharArray(), salt, 50_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    private fun wrapWithUserBoundKey(rawMaster: ByteArray): ByteArray {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveOsUserWrapKey(), GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(rawMaster)
        return ByteArray(iv.size + ct.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(ct, 0, this, iv.size, ct.size)
        }
    }

    private fun unwrapWithUserBoundKey(wrapped: ByteArray): ByteArray? {
        if (wrapped.size <= 12) return null
        val iv = wrapped.copyOfRange(0, 12)
        val ct = wrapped.copyOfRange(12, wrapped.size)
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveOsUserWrapKey(), GCMParameterSpec(128, iv))
            cipher.doFinal(ct)
        }.getOrNull()
    }
}

actual object PlatformBiometricUnlock {
    actual val isAvailable: Boolean = false
    actual suspend fun authenticate(promptTitle: String, promptSubtitle: String): Boolean = false
}

private val jvmSecureRandom = SecureRandom()

actual fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also { jvmSecureRandom.nextBytes(it) }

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
    private val jwksCache = ConcurrentHashMap<String, JWKSet>()
    private val httpClient = HttpClient()

    actual suspend fun verifyJwtWithJwks(
        jwt: String,
        jwksUri: String?,
        expectedIssuer: String?,
        expectedAudience: String?,
        expectedNonce: String?,
        nowEpochMs: Long
    ): VerifiedJwtResult {
        val signedJwt = try {
            SignedJWT.parse(jwt.trim())
        } catch (ex: Exception) {
            return VerifiedJwtResult(valid = false, error = "Malformed JWT: ${ex.message}")
        }

        val claims = signedJwt.jwtClaimsSet
        val issuer = claims.issuer.orEmpty()
        val subject = claims.subject.orEmpty()
        val nonce = runCatching { claims.getStringClaim("nonce") }.getOrNull()
        val expSec = claims.expirationTime?.time?.div(1000L)

        if (!jwksUri.isNullOrBlank()) {
            val sigOk = verifySignatureWithJwks(signedJwt, jwksUri.trim())
            if (!sigOk) {
                return VerifiedJwtResult(
                    valid = false,
                    issuer = issuer,
                    subject = subject,
                    nonce = nonce,
                    expiresAtEpochSec = expSec,
                    error = "JWT RS256 signature verification against JWKS failed."
                )
            }
        }

        val nowSec = nowEpochMs / 1000L
        if (expSec != null && expSec <= nowSec) {
            return VerifiedJwtResult(
                valid = false,
                issuer = issuer,
                subject = subject,
                nonce = nonce,
                expiresAtEpochSec = expSec,
                error = "JWT token is expired."
            )
        }

        if (!expectedIssuer.isNullOrBlank()) {
            val normExpected = expectedIssuer.trim().trimEnd('/')
            val normActual = issuer.trim().trimEnd('/')
            if (normActual != normExpected) {
                return VerifiedJwtResult(
                    valid = false,
                    issuer = issuer,
                    subject = subject,
                    nonce = nonce,
                    expiresAtEpochSec = expSec,
                    error = "Issuer mismatch: expected '$normExpected', got '$normActual'."
                )
            }
        }

        if (!expectedAudience.isNullOrBlank()) {
            val audiences = claims.audience.orEmpty()
            if (audiences.isNotEmpty() && expectedAudience.trim() !in audiences) {
                return VerifiedJwtResult(
                    valid = false,
                    issuer = issuer,
                    subject = subject,
                    nonce = nonce,
                    expiresAtEpochSec = expSec,
                    error = "Audience mismatch: expected '${expectedAudience.trim()}'."
                )
            }
        }

        if (!expectedNonce.isNullOrBlank() && nonce != expectedNonce.trim()) {
            return VerifiedJwtResult(
                valid = false,
                issuer = issuer,
                subject = subject,
                nonce = nonce,
                expiresAtEpochSec = expSec,
                error = "OIDC nonce mismatch."
            )
        }

        return VerifiedJwtResult(
            valid = true,
            issuer = issuer,
            subject = subject,
            nonce = nonce,
            expiresAtEpochSec = expSec
        )
    }

    private suspend fun verifySignatureWithJwks(signedJwt: SignedJWT, jwksUri: String): Boolean {
        if (signedJwt.header.algorithm != JWSAlgorithm.RS256) {
            return false
        }
        val kid = signedJwt.header.keyID
        var jwkSet = jwksCache[jwksUri] ?: fetchJwks(jwksUri)?.also { jwksCache[jwksUri] = it } ?: return false
        var rsaKey = findMatchingRsaKey(jwkSet, kid)
        if (rsaKey == null) {
            jwkSet = fetchJwks(jwksUri)?.also { jwksCache[jwksUri] = it } ?: return false
            rsaKey = findMatchingRsaKey(jwkSet, kid) ?: return false
        }
        return runCatching {
            signedJwt.verify(RSASSAVerifier(rsaKey.toRSAPublicKey()))
        }.getOrDefault(false)
    }

    private fun findMatchingRsaKey(jwkSet: JWKSet, kid: String?): RSAKey? {
        val keys = jwkSet.keys.filterIsInstance<RSAKey>()
        return if (!kid.isNullOrBlank()) keys.firstOrNull { it.keyID == kid } ?: keys.firstOrNull() else keys.firstOrNull()
    }

    private suspend fun fetchJwks(jwksUri: String): JWKSet? {
        return try {
            val resp = withContext(Dispatchers.IO) { httpClient.get(jwksUri) }
            if (resp.status.value in 200..299) {
                JWKSet.parse(resp.bodyAsText())
            } else null
        } catch (_: Throwable) {
            null
        }
    }
}

actual object PlatformWebA11y {
    actual fun setPasswordFieldFocused(focused: Boolean) = Unit
}
