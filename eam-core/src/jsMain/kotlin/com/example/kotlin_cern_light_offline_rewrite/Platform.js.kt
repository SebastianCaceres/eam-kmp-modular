package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.auth.PasswordHasher
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamOidcAuthClient
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.MutationObserver
import org.w3c.dom.MutationObserverInit
import kotlin.random.Random

class JsPlatform : Platform {
    override val name: String = "Web Browser (Kotlin/JS SPA)"
}

actual fun getPlatform(): Platform = JsPlatform()

actual object PlatformStorage {
    actual fun saveString(key: String, value: String) {
        try {
            localStorage.setItem(key, value)
        } catch (_: Throwable) {
        }
    }

    actual fun loadString(key: String): String? {
        return try {
            localStorage.getItem(key)
        } catch (_: Throwable) {
            null
        }
    }

    actual fun removeKey(key: String) {
        try {
            localStorage.removeItem(key)
        } catch (_: Throwable) {
        }
    }

    actual fun getUrlQueryParam(param: String): String? {
        return try {
            val search = window.location.search.removePrefix("?")
            if (search.isBlank()) return null
            for (pair in search.split("&")) {
                val idx = pair.indexOf('=')
                val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
                if (decodePercent(rawKey) == param) {
                    val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
                    return decodePercent(rawVal)
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodePercent(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                c == '+' -> {
                    sb.append(' ')
                    i++
                }
                c == '%' && i + 2 < input.length -> {
                    val hex = input.substring(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) {
                        sb.append(hex.toChar())
                        i += 3
                    } else {
                        sb.append(c)
                        i++
                    }
                }
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }
}

actual object PlatformSso {
    actual val supportsBrowserRedirect: Boolean = true
    actual val supportsLoopbackCallback: Boolean = false

    actual fun currentRedirectUri(): String {
        return try {
            "${window.location.origin}${window.location.pathname}"
        } catch (_: Throwable) {
            "http://localhost:8081/"
        }
    }

    actual fun launchBrowserRedirect(authorizeUrl: String): Boolean {
        return try {
            window.location.href = authorizeUrl
            true
        } catch (_: Throwable) {
            false
        }
    }

    actual fun consumeBrowserCallback(): SsoCallbackResult? {
        return try {
            val params = linkedMapOf<String, String>()
            parseQueryInto(window.location.search.removePrefix("?"), params)
            parseQueryInto(window.location.hash.removePrefix("#"), params)

            val code = params["code"]?.takeIf { it.isNotBlank() }
            val error = params["error"]?.takeIf { it.isNotBlank() }
            if (code == null && error == null) {
                return null
            }

            val result = SsoCallbackResult(
                code = code,
                state = params["state"],
                error = error,
                errorDescription = params["error_description"]
            )

            try {
                val cleanUrl = "${window.location.origin}${window.location.pathname}"
                window.history.replaceState(null, "", cleanUrl)
            } catch (_: Throwable) {
            }

            result
        } catch (_: Throwable) {
            null
        }
    }

    actual suspend fun launchDesktopLoopbackFlow(
        authorizeUrl: String,
        callbackUrl: String,
        timeoutMs: Long
    ): SsoCallbackResult {
        return SsoCallbackResult(
            error = "unsupported",
            errorDescription = "Desktop loopback SSO flow is not used in Web Browser target."
        )
    }

    private fun parseQueryInto(query: String, out: MutableMap<String, String>) {
        if (query.isBlank()) return
        for (pair in query.split("&")) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val key = decodeComponent(if (idx >= 0) pair.substring(0, idx) else pair)
            val value = decodeComponent(if (idx >= 0) pair.substring(idx + 1) else "")
            if (key.isNotBlank() && !out.containsKey(key)) {
                out[key] = value
            }
        }
    }

    private fun decodeComponent(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                c == '+' -> {
                    sb.append(' ')
                    i++
                }
                c == '%' && i + 2 < input.length -> {
                    val hex = input.substring(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) {
                        sb.append(hex.toChar())
                        i += 3
                    } else {
                        sb.append(c)
                        i++
                    }
                }
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }
}

actual object PlatformSecureStorage {
    private const val SESSION_KEY_NAME = "eam_sec_ephemeral_key_v1"
    private const val VAULT_PREFIX = "eam_sec_vault_v1_"
    private val inMemoryCache = mutableMapOf<String, String>()
    private var inMemoryMasterKey: ByteArray? = null

    actual val storageBackendName: String = "Browser Ephemeral Session Key + Authenticated XOR-SHA256 + HMAC Vault"
    actual val isHardwareOrOsBacked: Boolean = false

    actual fun putSecret(key: String, plaintext: String) {
        inMemoryCache[key] = plaintext
        val master = getOrCreateMasterKey()
        val nonce = secureRandomBytes(16)
        val plainBytes = plaintext.encodeToByteArray()
        val keystream = deriveKeystream(master, nonce, plainBytes.size)
        val cipherBytes = ByteArray(plainBytes.size) { idx ->
            (plainBytes[idx].toInt() xor keystream[idx].toInt()).toByte()
        }
        val macInput = ByteArray(nonce.size + cipherBytes.size).apply {
            nonce.copyInto(this, 0)
            cipherBytes.copyInto(this, nonce.size)
        }
        val mac = PasswordHasher.hmacSha256(master, macInput)
        val encoded = "v1:${EamOidcAuthClient.base64UrlEncode(nonce)}:${EamOidcAuthClient.base64UrlEncode(cipherBytes)}:${EamOidcAuthClient.base64UrlEncode(mac)}"
        try {
            window.sessionStorage.setItem(VAULT_PREFIX + key, encoded)
        } catch (_: Throwable) {
        }
    }

    actual fun getSecret(key: String): String? {
        inMemoryCache[key]?.let { return it }
        val encoded = try {
            window.sessionStorage.getItem(VAULT_PREFIX + key)
        } catch (_: Throwable) {
            null
        } ?: return null
        val master = loadExistingMasterKey() ?: return null
        val parts = encoded.split(':')
        if (parts.size != 4 || parts[0] != "v1") return null
        val nonce = EamOidcAuthClient.base64UrlDecode(parts[1])
        val cipherBytes = EamOidcAuthClient.base64UrlDecode(parts[2])
        val tag = EamOidcAuthClient.base64UrlDecode(parts[3])
        val macInput = ByteArray(nonce.size + cipherBytes.size).apply {
            nonce.copyInto(this, 0)
            cipherBytes.copyInto(this, nonce.size)
        }
        val expectedTag = PasswordHasher.hmacSha256(master, macInput)
        if (!PasswordHasher.constantTimeEquals(tag, expectedTag)) return null
        val keystream = deriveKeystream(master, nonce, cipherBytes.size)
        val plainBytes = ByteArray(cipherBytes.size) { idx ->
            (cipherBytes[idx].toInt() xor keystream[idx].toInt()).toByte()
        }
        return plainBytes.decodeToString().also { inMemoryCache[key] = it }
    }

    actual fun removeSecret(key: String) {
        inMemoryCache.remove(key)
        try {
            window.sessionStorage.removeItem(VAULT_PREFIX + key)
        } catch (_: Throwable) {
        }
    }

    actual fun clearAllSecrets() {
        inMemoryCache.clear()
        inMemoryMasterKey = null
        try {
            val ss = window.sessionStorage
            val toRemove = mutableListOf<String>()
            for (i in 0 until ss.length) {
                val k = ss.key(i)
                if (k != null && (k == SESSION_KEY_NAME || k.startsWith(VAULT_PREFIX))) {
                    toRemove.add(k)
                }
            }
            toRemove.forEach { ss.removeItem(it) }
        } catch (_: Throwable) {
        }
    }

    private fun getOrCreateMasterKey(): ByteArray {
        loadExistingMasterKey()?.let { return it }
        val generated = secureRandomBytes(32)
        inMemoryMasterKey = generated
        try {
            window.sessionStorage.setItem(SESSION_KEY_NAME, EamOidcAuthClient.base64UrlEncode(generated))
        } catch (_: Throwable) {
        }
        return generated
    }

    private fun loadExistingMasterKey(): ByteArray? {
        inMemoryMasterKey?.let { return it }
        return try {
            val raw = window.sessionStorage.getItem(SESSION_KEY_NAME) ?: return null
            val bytes = EamOidcAuthClient.base64UrlDecode(raw)
            if (bytes.size == 32) {
                inMemoryMasterKey = bytes
                bytes
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun deriveKeystream(masterKey: ByteArray, nonce: ByteArray, length: Int): ByteArray {
        val out = ByteArray(length)
        var offset = 0
        var counter = 0
        while (offset < length) {
            val blockInput = ByteArray(masterKey.size + nonce.size + 4)
            masterKey.copyInto(blockInput, 0)
            nonce.copyInto(blockInput, masterKey.size)
            val cIdx = masterKey.size + nonce.size
            blockInput[cIdx] = ((counter ushr 24) and 0xff).toByte()
            blockInput[cIdx + 1] = ((counter ushr 16) and 0xff).toByte()
            blockInput[cIdx + 2] = ((counter ushr 8) and 0xff).toByte()
            blockInput[cIdx + 3] = (counter and 0xff).toByte()
            val block = EamOidcAuthClient.sha256(blockInput)
            val copyLen = minOf(block.size, length - offset)
            block.copyInto(out, offset, 0, copyLen)
            offset += copyLen
            counter++
        }
        return out
    }
}

actual object PlatformBiometricUnlock {
    actual val isAvailable: Boolean = false
    actual suspend fun authenticate(promptTitle: String, promptSubtitle: String): Boolean = false
}

actual fun secureRandomBytes(size: Int): ByteArray {
    return try {
        val arr = Uint8Array(size)
        window.asDynamic().crypto.getRandomValues(arr)
        ByteArray(size) { i -> arr[i].toByte() }
    } catch (_: Throwable) {
        Random.Default.nextBytes(size)
    }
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
        if (parts.size != 3) {
            return VerifiedJwtResult(valid = false, error = "Malformed JWT format.")
        }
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
    private var passwordFocused = false
    private var bridgeInstalled = false
    private var isPatching = false
    private var scheduled = false
    private val observedRoots = mutableSetOf<dynamic>()

    actual fun setPasswordFieldFocused(focused: Boolean) {
        passwordFocused = focused
        patchDomNow()
        schedulePatch()
    }

    fun installA11yBridge() {
        if (bridgeInstalled) {
            ensureObserversAttached()
            schedulePatch()
            return
        }
        bridgeInstalled = true
        ensureObserversAttached()
        patchDomNow()
    }

    private fun resolveTargetRoots(): List<dynamic> {
        val roots = mutableListOf<dynamic>()
        try {
            val composeTarget = document.getElementById("ComposeTarget") ?: document.body
            if (composeTarget != null) {
                roots.add(composeTarget)
            }
            val captured = window.asDynamic().__eamComposeShadowRoots
            if (captured != null && captured != undefined) {
                val len = (captured.length as? Int) ?: 0
                for (i in 0 until len) {
                    val sr = captured[i]
                    if (sr != null && sr != undefined) {
                        roots.add(sr)
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return roots
    }

    private fun ensureObserversAttached() {
        try {
            for (root in resolveTargetRoots()) {
                if (observedRoots.contains(root)) continue
                observedRoots.add(root)
                val observer = MutationObserver { _, _ ->
                    if (!isPatching) schedulePatch()
                }
                observer.observe(
                    root.unsafeCast<org.w3c.dom.Node>(),
                    MutationObserverInit(
                        childList = true,
                        subtree = true,
                        attributes = true,
                        attributeFilter = arrayOf("role")
                    )
                )
                root.addEventListener("focusin", { schedulePatch() })
                root.addEventListener("focusout", { schedulePatch() })
            }
        } catch (_: Throwable) {
        }
    }

    private fun schedulePatch() {
        if (scheduled) return
        scheduled = true
        try {
            window.setTimeout({
                scheduled = false
                ensureObserversAttached()
                patchDomNow()
            }, 0)
        } catch (_: Throwable) {
            scheduled = false
            patchDomNow()
        }
    }

    private fun patchDomNow() {
        if (isPatching) return
        isPatching = true
        try {
            ensureObserversAttached()
            for (root in resolveTargetRoots()) {
                val headings = root.querySelectorAll("[role=\"heading\"]:not([aria-level])")
                val hLen = (headings.length as? Int) ?: 0
                for (i in 0 until hLen) {
                    val el = headings[i] as? Element ?: continue
                    if (el.getAttribute("aria-level") != "2") {
                        el.setAttribute("aria-level", "2")
                    }
                }

                val canvases = root.querySelectorAll("canvas[role=\"generic\"]")
                val cLen = (canvases.length as? Int) ?: 0
                for (i in 0 until cLen) {
                    val el = canvases[i] as? Element ?: continue
                    if (el.hasAttribute("role")) {
                        el.removeAttribute("role")
                    }
                }

                val imeInputs = root.querySelectorAll("input, textarea")
                val iLen = (imeInputs.length as? Int) ?: 0
                for (i in 0 until iLen) {
                    val el = imeInputs[i] as? HTMLElement ?: continue
                    val idxSuffix = if (i == 0) "" else "_$i"
                    if (el.getAttribute("id").isNullOrBlank()) {
                        el.setAttribute("id", "compose-ime-input$idxSuffix")
                    }
                    if (el.getAttribute("name").isNullOrBlank()) {
                        el.setAttribute("name", "compose-ime-input$idxSuffix")
                    }
                    if (el.getAttribute("autocomplete") != "off") {
                        el.setAttribute("autocomplete", "off")
                    }
                    if (el is HTMLInputElement) {
                        if (passwordFocused) {
                            if (el.type != "password") {
                                el.type = "password"
                            }
                            if (el.getAttribute("aria-label") != "Password input") {
                                el.setAttribute("aria-label", "Password input")
                            }
                        } else {
                            if (el.type == "password") {
                                el.type = "text"
                            }
                            if (el.getAttribute("aria-label") == "Password input") {
                                el.removeAttribute("aria-label")
                            }
                        }
                    } else if (el.tagName.uppercase() == "TEXTAREA") {
                        if (passwordFocused) {
                            if (el.getAttribute("aria-label") != "Password input") {
                                el.setAttribute("aria-label", "Password input")
                            }
                        } else if (el.getAttribute("aria-label") == "Password input") {
                            el.removeAttribute("aria-label")
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            isPatching = false
        }
    }
}
