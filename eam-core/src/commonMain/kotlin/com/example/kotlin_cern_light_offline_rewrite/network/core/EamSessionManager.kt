package com.example.kotlin_cern_light_offline_rewrite.network.core

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import net.datastream.schemas.mp_fields.kt.NOUNType
import net.datastream.schemas.mp_fields.kt.USERIDType
import net.datastream.schemas.mp_fields.kt.VERBType
import net.datastream.schemas.mp_functions.mp0601_001.kt.MP0601GetUserSetup001
import net.datastream.schemas.mp_functions.mp9532_001.kt.MP9532RunEmptyOp001

/**
 * Manages authentication, session lifecycle, and connectivity for Infor EAM / Datastream SOAP Web Services.
 * Supports SOAP MP0601_GetUserSetup_001 session establishment with REST /login fallback.
 */
class EamSessionManager(
    val transport: EamSoapTransport
) {
    private val jsonConfig = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun buildLoginSoapEnvelope(
        cleanUser: String,
        passwordInput: String,
        cleanOrg: String,
        cleanTenant: String
    ): String {
        val prevUser = transport.user
        val prevPassword = transport.password
        val prevOrg = transport.organization
        val prevTenant = transport.tenant
        return try {
            transport.user = cleanUser
            transport.password = passwordInput
            transport.organization = cleanOrg
            transport.tenant = cleanTenant
            transport.buildSoapEnvelope(
                MP0601GetUserSetup001(
                    userid = USERIDType(usercode = cleanUser),
                    verb = VERBType.GET,
                    noun = NOUNType.USER_SETUP,
                    version = "001"
                ),
                sessionScenario = "preserve"
            )
        } finally {
            transport.user = prevUser
            transport.password = prevPassword
            transport.organization = prevOrg
            transport.tenant = prevTenant
        }
    }

    suspend fun login(
        username: String,
        passwordInput: String,
        organizationInput: String = "",
        tenantInput: String = "",
        reuseCredentials: Boolean = true
    ): ApiResult<String> {
        val cleanUser = username.trim().uppercase()
        val cleanOrg = organizationInput.trim().uppercase()
        val cleanTenant = tenantInput.trim().ifBlank { cleanOrg }
        val soapEnvelope = buildLoginSoapEnvelope(cleanUser, passwordInput, cleanOrg, cleanTenant)

        try {
            val soapResp = transport.httpClient.post("${transport.baseUrl}/axis/services/EWSConnector") {
                contentType(ContentType.Text.Xml)
                header("SOAPAction", "processMessage")
                header("INFOR_USER", cleanUser)
                header("INFOR_PASSWORD", passwordInput)
                if (cleanOrg.isNotBlank()) header("INFOR_ORGANIZATION", cleanOrg)
                if (cleanTenant.isNotBlank()) header("INFOR_TENANT", cleanTenant)
                setBody(soapEnvelope)
            }
            val rawSoap = soapResp.bodyAsText()
            val parsedSoap = XmlNode.parse(rawSoap)
            if (soapResp.status.value in 200..299 && parsedSoap?.findFirst("Fault") == null) {
                val token = parsedSoap?.findText("sessionId")?.takeIf { it.isNotBlank() }
                transport.user = cleanUser
                transport.organization = cleanOrg
                transport.tenant = cleanTenant
                transport.sessionId = token
                transport.password = if (reuseCredentials) passwordInput else ""
                return ApiResult(isSuccess = true, data = token ?: "")
            }
            if (soapResp.status.value in listOf(401, 403) || parsedSoap?.findFirst("Fault") != null) {
                val faultMsg = parsedSoap?.findText("faultstring", "Message")
                    ?: "Invalid User ID or Password (HTTP ${soapResp.status.value})."
                return ApiResult(isSuccess = false, rawError = faultMsg)
            }
        } catch (_: Exception) {
            // Fall through to REST /login fallback when /axis/services/EWSConnector is unavailable
        }

        return try {
            val response = transport.httpClient.get("${transport.baseUrl}/login") {
                header("INFOR_USER", cleanUser)
                header("INFOR_PASSWORD", passwordInput)
                if (cleanOrg.isNotBlank()) header("INFOR_ORGANIZATION", cleanOrg)
                if (cleanTenant.isNotBlank()) header("INFOR_TENANT", cleanTenant)
            }
            val rawBody = response.bodyAsText()
            if (response.status.value in 200..299) {
                val obj = try {
                    jsonConfig.parseToJsonElement(rawBody).jsonObject
                } catch (_: Exception) {
                    null
                }
                val dataEl = obj?.get("data")
                val token = (dataEl as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
                transport.user = cleanUser
                transport.organization = cleanOrg
                transport.tenant = cleanTenant
                transport.sessionId = token
                transport.password = if (reuseCredentials) passwordInput else ""
                ApiResult(isSuccess = true, data = token ?: "")
            } else {
                val msg = try {
                    val obj = jsonConfig.parseToJsonElement(rawBody).jsonObject
                    val errEl = obj["errors"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")
                    (errEl as? JsonPrimitive)?.takeIf { it.isString }?.content
                } catch (_: Exception) {
                    null
                } ?: "Invalid User ID or Password (HTTP ${response.status.value})."
                ApiResult(isSuccess = false, rawError = msg)
            }
        } catch (e: Exception) {
            ApiResult(isSuccess = false, rawError = e.message ?: "Unable to connect to ${transport.baseUrl}")
        }
    }

    suspend fun logoutSession() {
        val currentSession = transport.sessionId
        if (!currentSession.isNullOrBlank()) {
            try {
                val terminateEnvelope = transport.buildSoapEnvelope(
                    MP9532RunEmptyOp001(verb = VERBType.RUN, noun = NOUNType.EMPTY_OP, version = "001"),
                    sessionScenario = "terminate"
                )
                transport.postSoap("MP9532_RunEmptyOp_001", terminateEnvelope)
            } catch (_: Exception) {
            }
            try {
                transport.httpClient.post("${transport.baseUrl}/logout") {
                    header("INFOR_SESSIONID", currentSession)
                }
            } catch (_: Exception) {
            }
        }
        transport.password = ""
        transport.sessionId = null
        transport.bearerToken = null
    }

    suspend fun checkConnectivity(): Boolean {
        val envelope = transport.buildSoapEnvelope(
            MP9532RunEmptyOp001(verb = VERBType.RUN, noun = NOUNType.EMPTY_OP, version = "001")
        )
        return transport.postSoapSuccess(
            soapAction = "MP9532_RunEmptyOp_001",
            xmlBody = envelope
        )
    }
}
