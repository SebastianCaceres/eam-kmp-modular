package com.example.kotlin_cern_light_offline_rewrite.network.core

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.random.Random

@Serializable
data class OidcDiscoveryDocument(
    val issuer: String,
    @SerialName("authorization_endpoint") val authorizationEndpoint: String,
    @SerialName("token_endpoint") val tokenEndpoint: String,
    @SerialName("userinfo_endpoint") val userinfoEndpoint: String? = null,
    @SerialName("jwks_uri") val jwksUri: String? = null,
    @SerialName("end_session_endpoint") val endSessionEndpoint: String? = null
)

@Serializable
data class OidcTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("id_token") val idToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_in") val expiresIn: Long? = null,
    val scope: String? = null
)

@Serializable
data class OidcUserClaims(
    val subject: String = "",
    val oid: String = "",
    val eamUser: String = "",
    val preferredUsername: String = "",
    val upn: String = "",
    val email: String = "",
    val displayName: String = "",
    val employeeId: String = "",
    val organization: String = "*",
    val tenant: String = "PLANT_01",
    val groups: List<String> = emptyList(),
    val roles: List<String> = emptyList()
)

/**
 * Pure-Kotlin Multiplatform OAuth 2.0 + OpenID Connect (Authorization Code + PKCE S256)
 * discovery, token exchange, and JWT claim extraction helper.
 */
class EamOidcAuthClient(
    val httpClient: HttpClient
) {
    suspend fun discover(authorityUrl: String): OidcDiscoveryDocument {
        val clean = authorityUrl.trim().trimEnd('/')
        val discoveryUrl = if (clean.endsWith("/.well-known/openid-configuration")) {
            clean
        } else {
            "$clean/.well-known/openid-configuration"
        }

        try {
            val resp = httpClient.get(discoveryUrl) {
                header("Accept", "application/json")
            }
            if (resp.status.value in 200..299) {
                return oidcJson.decodeFromString<OidcDiscoveryDocument>(resp.bodyAsText())
            }
        } catch (_: Exception) {
        }

        return when {
            clean.endsWith("/v2.0") -> {
                val tenantRoot = clean.removeSuffix("/v2.0")
                OidcDiscoveryDocument(
                    issuer = clean,
                    authorizationEndpoint = "$tenantRoot/oauth2/v2.0/authorize",
                    tokenEndpoint = "$tenantRoot/oauth2/v2.0/token",
                    userinfoEndpoint = "$tenantRoot/oidc/userinfo",
                    endSessionEndpoint = "$tenantRoot/oauth2/v2.0/logout"
                )
            }
            clean.contains("/realms/") -> OidcDiscoveryDocument(
                issuer = clean,
                authorizationEndpoint = "$clean/protocol/openid-connect/auth",
                tokenEndpoint = "$clean/protocol/openid-connect/token",
                userinfoEndpoint = "$clean/protocol/openid-connect/userinfo",
                endSessionEndpoint = "$clean/protocol/openid-connect/logout"
            )
            else -> OidcDiscoveryDocument(
                issuer = clean,
                authorizationEndpoint = "$clean/oauth2/v2.0/authorize",
                tokenEndpoint = "$clean/oauth2/v2.0/token"
            )
        }
    }

    fun buildAuthorizationUrl(
        authorizationEndpoint: String,
        clientId: String,
        redirectUri: String,
        scope: String = "openid profile email eam.read eam.write",
        state: String,
        nonce: String,
        codeChallenge: String
    ): String {
        val separator = if (authorizationEndpoint.contains('?')) "&" else "?"
        val query = listOf(
            "response_type" to "code",
            "client_id" to clientId,
            "redirect_uri" to redirectUri,
            "scope" to scope,
            "state" to state,
            "nonce" to nonce,
            "code_challenge" to codeChallenge,
            "code_challenge_method" to "S256"
        ).joinToString("&") { (k, v) -> "${urlEncodeComponent(k)}=${urlEncodeComponent(v)}" }
        return "$authorizationEndpoint$separator$query"
    }

    suspend fun exchangeCodeForTokens(
        tokenEndpoint: String,
        clientId: String,
        code: String,
        redirectUri: String,
        codeVerifier: String
    ): ApiResult<OidcTokenResponse> {
        val formBody = listOf(
            "grant_type" to "authorization_code",
            "client_id" to clientId,
            "code" to code,
            "redirect_uri" to redirectUri,
            "code_verifier" to codeVerifier
        ).joinToString("&") { (k, v) -> "${urlEncodeComponent(k)}=${urlEncodeComponent(v)}" }

        return postTokenForm(tokenEndpoint, formBody)
    }

    private suspend fun postTokenForm(tokenEndpoint: String, formBody: String): ApiResult<OidcTokenResponse> {
        return try {
            val response = httpClient.post(tokenEndpoint) {
                contentType(ContentType.Application.FormUrlEncoded)
                header("Accept", "application/json")
                setBody(formBody)
            }
            val rawBody = response.bodyAsText()
            if (response.status.value in 200..299) {
                val parsed = oidcJson.decodeFromString<OidcTokenResponse>(rawBody)
                ApiResult(isSuccess = true, data = parsed)
            } else {
                ApiResult(isSuccess = false, rawError = extractOAuthError(rawBody, response.status.value))
            }
        } catch (e: Exception) {
            ApiResult(isSuccess = false, rawError = e.message ?: "SSO token request failed.")
        }
    }

    companion object {
        private const val PKCE_CHARSET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        private const val BASE64URL_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

        private val oidcJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }

        private val SHA256_K = intArrayOf(
            0x428a2f98, 0x71374491, 0xb5c0fbcf.toInt(), 0xe9b5dba5.toInt(),
            0x3956c25b, 0x59f111f1, 0x923f82a4.toInt(), 0xab1c5ed5.toInt(),
            0xd807aa98.toInt(), 0x12835b01, 0x243185be, 0x550c7dc3,
            0x72be5d74, 0x80deb1fe.toInt(), 0x9bdc06a7.toInt(), 0xc19bf174.toInt(),
            0xe49b69c1.toInt(), 0xefbe4786.toInt(), 0x0fc19dc6, 0x240ca1cc,
            0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
            0x983e5152.toInt(), 0xa831c66d.toInt(), 0xb00327c8.toInt(), 0xbf597fc7.toInt(),
            0xc6e00bf3.toInt(), 0xd5a79147.toInt(), 0x06ca6351, 0x14292967,
            0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
            0x650a7354, 0x766a0abb, 0x81c2c92e.toInt(), 0x92722c85.toInt(),
            0xa2bfe8a1.toInt(), 0xa81a664b.toInt(), 0xc24b8b70.toInt(), 0xc76c51a3.toInt(),
            0xd192e819.toInt(), 0xd6990624.toInt(), 0xf40e3585.toInt(), 0x106aa070,
            0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5,
            0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
            0x748f82ee, 0x78a5636f, 0x84c87814.toInt(), 0x8cc70208.toInt(),
            0x90befffa.toInt(), 0xa4506ceb.toInt(), 0xbef9a3f7.toInt(), 0xc67178f2.toInt()
        )

        private val SHA256_H0 = intArrayOf(
            0x6a09e667,
            0xbb67ae85.toInt(),
            0x3c6ef372,
            0xa54ff53a.toInt(),
            0x510e527f,
            0x9b05688c.toInt(),
            0x1f83d9ab,
            0x5be0cd19
        )

        fun sha256(input: ByteArray): ByteArray {
            val bitLen = input.size.toLong() * 8L
            val paddedLen = ((input.size + 9 + 63) / 64) * 64
            val padded = ByteArray(paddedLen)
            input.copyInto(padded)
            padded[input.size] = 0x80.toByte()
            for (i in 0 until 8) {
                padded[paddedLen - 1 - i] = ((bitLen ushr (i * 8)) and 0xffL).toByte()
            }

            val h = SHA256_H0.copyOf()
            val w = IntArray(64)

            var offset = 0
            while (offset < paddedLen) {
                for (i in 0 until 16) {
                    val idx = offset + i * 4
                    w[i] = ((padded[idx].toInt() and 0xff) shl 24) or
                        ((padded[idx + 1].toInt() and 0xff) shl 16) or
                        ((padded[idx + 2].toInt() and 0xff) shl 8) or
                        (padded[idx + 3].toInt() and 0xff)
                }
                for (i in 16 until 64) {
                    val s0 = rotr(w[i - 15], 7) xor rotr(w[i - 15], 18) xor (w[i - 15] ushr 3)
                    val s1 = rotr(w[i - 2], 17) xor rotr(w[i - 2], 19) xor (w[i - 2] ushr 10)
                    w[i] = w[i - 16] + s0 + w[i - 7] + s1
                }

                var a = h[0]
                var b = h[1]
                var c = h[2]
                var d = h[3]
                var e = h[4]
                var f = h[5]
                var g = h[6]
                var hh = h[7]

                for (i in 0 until 64) {
                    val s1 = rotr(e, 6) xor rotr(e, 11) xor rotr(e, 25)
                    val ch = (e and f) xor (e.inv() and g)
                    val temp1 = hh + s1 + ch + SHA256_K[i] + w[i]
                    val s0 = rotr(a, 2) xor rotr(a, 13) xor rotr(a, 22)
                    val maj = (a and b) xor (a and c) xor (b and c)
                    val temp2 = s0 + maj

                    hh = g
                    g = f
                    f = e
                    e = d + temp1
                    d = c
                    c = b
                    b = a
                    a = temp1 + temp2
                }

                h[0] += a
                h[1] += b
                h[2] += c
                h[3] += d
                h[4] += e
                h[5] += f
                h[6] += g
                h[7] += hh
                offset += 64
            }

            val digest = ByteArray(32)
            for (i in 0 until 8) {
                digest[i * 4] = ((h[i] ushr 24) and 0xff).toByte()
                digest[i * 4 + 1] = ((h[i] ushr 16) and 0xff).toByte()
                digest[i * 4 + 2] = ((h[i] ushr 8) and 0xff).toByte()
                digest[i * 4 + 3] = (h[i] and 0xff).toByte()
            }
            return digest
        }

        private fun rotr(value: Int, bits: Int): Int =
            (value ushr bits) or (value shl (32 - bits))

        fun base64UrlEncode(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            val sb = StringBuilder(((bytes.size + 2) / 3) * 4)
            var i = 0
            while (i < bytes.size) {
                val b0 = bytes[i].toInt() and 0xff
                val hasB1 = i + 1 < bytes.size
                val hasB2 = i + 2 < bytes.size
                val b1 = if (hasB1) bytes[i + 1].toInt() and 0xff else 0
                val b2 = if (hasB2) bytes[i + 2].toInt() and 0xff else 0

                sb.append(BASE64URL_ALPHABET[b0 ushr 2])
                sb.append(BASE64URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
                if (hasB1) {
                    sb.append(BASE64URL_ALPHABET[((b1 and 0x0f) shl 2) or (b2 ushr 6)])
                }
                if (hasB2) {
                    sb.append(BASE64URL_ALPHABET[b2 and 0x3f])
                }
                i += 3
            }
            return sb.toString()
        }

        fun base64UrlDecode(encoded: String): ByteArray {
            val normalized = encoded.trim()
                .replace('-', '+')
                .replace('_', '/')
                .trimEnd('=')
            if (normalized.isEmpty()) return ByteArray(0)

            val out = ByteArray((normalized.length * 3) / 4)
            var outIdx = 0
            var buffer = 0
            var bitsCollected = 0

            for (ch in normalized) {
                val valBits = when (ch) {
                    in 'A'..'Z' -> ch.code - 'A'.code
                    in 'a'..'z' -> ch.code - 'a'.code + 26
                    in '0'..'9' -> ch.code - '0'.code + 52
                    '+' -> 62
                    '/' -> 63
                    else -> continue
                }
                buffer = (buffer shl 6) or valBits
                bitsCollected += 6
                if (bitsCollected >= 8) {
                    bitsCollected -= 8
                    out[outIdx++] = ((buffer ushr bitsCollected) and 0xff).toByte()
                }
            }
            return out.copyOf(outIdx)
        }

        fun generateRandomToken(length: Int = 32): String {
            return buildString(length) {
                repeat(length) {
                    append(PKCE_CHARSET[Random.nextInt(PKCE_CHARSET.length)])
                }
            }
        }

        fun generateCodeVerifier(length: Int = 64): String = generateRandomToken(length)

        fun computeCodeChallengeS256(codeVerifier: String): String =
            base64UrlEncode(sha256(codeVerifier.encodeToByteArray()))

        fun parseJwtClaims(jwt: String): OidcUserClaims {
            val segments = jwt.trim().split('.')
            if (segments.size < 2) {
                return OidcUserClaims()
            }
            val payloadJson = try {
                base64UrlDecode(segments[1]).decodeToString()
            } catch (_: Throwable) {
                return OidcUserClaims()
            }
            val obj = try {
                oidcJson.parseToJsonElement(payloadJson).jsonObject
            } catch (_: Throwable) {
                return OidcUserClaims()
            }

            fun str(vararg keys: String): String {
                for (key in keys) {
                    val v = (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                    if (!v.isNullOrBlank()) return v
                }
                return ""
            }

            fun strList(key: String): List<String> {
                val arr = obj[key] as? JsonArray ?: return emptyList()
                return arr.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
            }

            val upn = str("upn", "email")
            val prefUser = str("preferred_username", "unique_name")
            val sub = str("sub", "oid")
            val oid = str("oid", "sub")
            val employeeId = str("employeeid", "employee_id", "employeeId")
            val rawEamUser = str("eam_user").ifBlank {
                prefUser.ifBlank {
                    upn.substringBefore('@').ifBlank { sub }
                }
            }

            return OidcUserClaims(
                subject = sub,
                oid = oid,
                eamUser = rawEamUser.uppercase(),
                preferredUsername = prefUser,
                upn = upn,
                email = str("email", "upn"),
                displayName = str("name"),
                employeeId = employeeId,
                organization = str("eam_org").ifBlank { "*" },
                tenant = str("eam_tenant").ifBlank { "PLANT_01" },
                groups = strList("groups"),
                roles = strList("roles")
            )
        }

        private fun urlEncodeComponent(value: String): String {
            val bytes = value.encodeToByteArray()
            val sb = StringBuilder(bytes.size)
            for (b in bytes) {
                val unsigned = b.toInt() and 0xff
                val c = unsigned.toChar()
                if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '.' || c == '_' || c == '~') {
                    sb.append(c)
                } else {
                    sb.append('%')
                    sb.append(hexChar((unsigned ushr 4) and 0xf))
                    sb.append(hexChar(unsigned and 0xf))
                }
            }
            return sb.toString()
        }

        private fun hexChar(nibble: Int): Char =
            if (nibble < 10) ('0'.code + nibble).toChar() else ('A'.code + nibble - 10).toChar()

        private fun extractOAuthError(rawBody: String, statusCode: Int): String {
            return try {
                val obj: JsonObject = oidcJson.parseToJsonElement(rawBody).jsonObject
                val desc = obj["error_description"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                val err = obj["error"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                desc ?: err ?: "SSO token request failed (HTTP $statusCode)."
            } catch (_: Throwable) {
                "SSO token request failed (HTTP $statusCode)."
            }
        }
    }
}
