package com.example.kotlin_cern_light_offline_rewrite.auth

import com.example.kotlin_cern_light_offline_rewrite.network.ApiResult
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamOidcAuthClient
import com.example.kotlin_cern_light_offline_rewrite.network.core.OidcDiscoveryDocument
import com.example.kotlin_cern_light_offline_rewrite.network.core.OidcTokenResponse
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

sealed class OidcRefreshResult {
    data class Success(val tokens: OidcTokenResponse) : OidcRefreshResult()
    data class InteractiveReauthRequired(val errorCode: String, val description: String) : OidcRefreshResult()
    data class TransientNetworkError(val message: String) : OidcRefreshResult()
}

interface OidcProviderClient {
    suspend fun discover(config: OidcClientConfig): ApiResult<OidcDiscoveryDocument>

    fun buildAuthorizeUrl(
        discovery: OidcDiscoveryDocument,
        config: OidcClientConfig,
        state: String,
        nonce: String,
        codeChallenge: String
    ): String

    suspend fun exchangeAuthorizationCode(
        discovery: OidcDiscoveryDocument,
        config: OidcClientConfig,
        code: String,
        codeVerifier: String
    ): ApiResult<OidcTokenResponse>

    suspend fun refreshAccessToken(
        discovery: OidcDiscoveryDocument,
        config: OidcClientConfig,
        refreshToken: String
    ): OidcRefreshResult

    fun buildEndSessionUrl(
        endSessionEndpoint: String?,
        issuer: String,
        config: OidcClientConfig,
        idTokenHint: String?
    ): String?
}

/**
 * Direct OIDC Authorization Code + PKCE S256 client communicating with Entra ID / OIDC provider
 * via standard /.well-known/openid-configuration discovery (never proxied through Hexagon EAM).
 */
class KtorOidcProviderClient(
    private val httpClient: HttpClient
) : OidcProviderClient {

    private val oidcHelper = EamOidcAuthClient(httpClient)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun discover(config: OidcClientConfig): ApiResult<OidcDiscoveryDocument> {
        val authority = config.authorityUrl().trim().trimEnd('/')
        if (authority.isBlank()) {
            return ApiResult(isSuccess = false, rawError = "OIDC Authority URL is empty.")
        }
        val discoveryUrl = "$authority/.well-known/openid-configuration"
        return try {
            val resp = httpClient.get(discoveryUrl) {
                header("Accept", "application/json")
            }
            val raw = resp.bodyAsText()
            if (resp.status.value in 200..299) {
                val doc = json.decodeFromString<OidcDiscoveryDocument>(raw)
                ApiResult(isSuccess = true, data = doc)
            } else {
                ApiResult(
                    isSuccess = false,
                    rawError = "OIDC discovery failed at $discoveryUrl (HTTP ${resp.status.value})."
                )
            }
        } catch (t: Throwable) {
            ApiResult(isSuccess = false, rawError = "OIDC discovery failed at $discoveryUrl: ${t.message ?: "network error"}")
        }
    }

    override fun buildAuthorizeUrl(
        discovery: OidcDiscoveryDocument,
        config: OidcClientConfig,
        state: String,
        nonce: String,
        codeChallenge: String
    ): String = oidcHelper.buildAuthorizationUrl(
        authorizationEndpoint = discovery.authorizationEndpoint,
        clientId = config.clientId.trim(),
        redirectUri = config.redirectUri.trim(),
        scope = config.scopesString(),
        state = state,
        nonce = nonce,
        codeChallenge = codeChallenge
    )

    override suspend fun exchangeAuthorizationCode(
        discovery: OidcDiscoveryDocument,
        config: OidcClientConfig,
        code: String,
        codeVerifier: String
    ): ApiResult<OidcTokenResponse> = oidcHelper.exchangeCodeForTokens(
        tokenEndpoint = discovery.tokenEndpoint,
        clientId = config.clientId.trim(),
        code = code,
        redirectUri = config.redirectUri.trim(),
        codeVerifier = codeVerifier
    )

    override suspend fun refreshAccessToken(
        discovery: OidcDiscoveryDocument,
        config: OidcClientConfig,
        refreshToken: String
    ): OidcRefreshResult {
        if (refreshToken.isBlank()) {
            return OidcRefreshResult.InteractiveReauthRequired("missing_refresh_token", "No refresh token stored.")
        }
        val params = mutableListOf(
            "grant_type" to "refresh_token",
            "client_id" to config.clientId.trim(),
            "refresh_token" to refreshToken.trim()
        )
        val scopesStr = config.scopesString()
        if (scopesStr.isNotBlank()) {
            params.add("scope" to scopesStr)
        }
        val formBody = params.joinToString("&") { (k, v) -> "${encodeComponent(k)}=${encodeComponent(v)}" }

        return try {
            val resp = httpClient.post(discovery.tokenEndpoint) {
                contentType(ContentType.Application.FormUrlEncoded)
                header("Accept", "application/json")
                setBody(formBody)
            }
            val raw = resp.bodyAsText()
            if (resp.status.value in 200..299) {
                val parsed = json.decodeFromString<OidcTokenResponse>(raw)
                OidcRefreshResult.Success(parsed)
            } else if (resp.status.value in 400..499) {
                val (errCode, desc) = parseOAuthErrorPair(raw, resp.status.value)
                OidcRefreshResult.InteractiveReauthRequired(errCode, desc)
            } else {
                OidcRefreshResult.TransientNetworkError("Identity provider returned HTTP ${resp.status.value} during token refresh.")
            }
        } catch (t: Throwable) {
            OidcRefreshResult.TransientNetworkError(t.message ?: "Network unreachable during token refresh.")
        }
    }

    override fun buildEndSessionUrl(
        endSessionEndpoint: String?,
        issuer: String,
        config: OidcClientConfig,
        idTokenHint: String?
    ): String? {
        val postLogout = config.postLogoutRedirectUri.trim()
        if (postLogout.isBlank()) return null
        val endpoint = endSessionEndpoint?.takeIf { it.isNotBlank() }
            ?: "${issuer.trim().trimEnd('/').removeSuffix("/v2.0")}/oauth2/v2.0/logout".takeIf { issuer.isNotBlank() }
            ?: return null
        val sep = if (endpoint.contains('?')) "&" else "?"
        val params = mutableListOf("post_logout_redirect_uri" to postLogout)
        if (!idTokenHint.isNullOrBlank()) {
            params.add("id_token_hint" to idTokenHint.trim())
        }
        val query = params.joinToString("&") { (k, v) -> "${encodeComponent(k)}=${encodeComponent(v)}" }
        return "$endpoint$sep$query"
    }

    private fun parseOAuthErrorPair(rawBody: String, statusCode: Int): Pair<String, String> {
        return try {
            val obj = json.parseToJsonElement(rawBody).jsonObject
            val err = (obj["error"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: "invalid_grant"
            val desc = (obj["error_description"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                ?: "Session refresh rejected (HTTP $statusCode)."
            err to desc
        } catch (_: Throwable) {
            "http_$statusCode" to "Session refresh rejected (HTTP $statusCode)."
        }
    }

    private fun encodeComponent(value: String): String {
        val bytes = value.encodeToByteArray()
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val u = b.toInt() and 0xff
            val c = u.toChar()
            if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '.' || c == '_' || c == '~') {
                sb.append(c)
            } else {
                sb.append('%')
                sb.append(hexChar((u ushr 4) and 0xf))
                sb.append(hexChar(u and 0xf))
            }
        }
        return sb.toString()
    }

    private fun hexChar(n: Int): Char =
        if (n < 10) ('0'.code + n).toChar() else ('A'.code + n - 10).toChar()
}
