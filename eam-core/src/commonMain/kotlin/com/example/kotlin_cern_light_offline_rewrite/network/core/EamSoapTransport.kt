package com.example.kotlin_cern_light_offline_rewrite.network.core

import com.example.kotlin_cern_light_offline_rewrite.auth.EamConnectorAuthType
import com.example.kotlin_cern_light_offline_rewrite.auth.UserIdentity
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.InforCredentials
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import com.example.kotlin_cern_light_offline_rewrite.network.xml.EamSoapHeaderXml
import com.example.kotlin_cern_light_offline_rewrite.network.xml.WsseSecurityXml
import com.example.kotlin_cern_light_offline_rewrite.network.xml.WsseUsernameTokenXml
import com.example.kotlin_cern_light_offline_rewrite.network.xml.EamSessionXml
import com.example.kotlin_cern_light_offline_rewrite.network.xml.createSoapEnvelopeXml

data class ApiResult<T>(
    val isSuccess: Boolean,
    val data: T? = null,
    val errors: List<ApiValidationError> = emptyList(),
    val rawError: String? = null
)

data class ApiValidationError(
    val elementId: String,
    val ddFieldName: String,
    val message: String
)

/**
 * Low-level SOAP transport engine for Infor EAM / Datastream Web Services (/axis/services/EWSConnector).
 * Manages HTTP connections, WS-Security headers, Infor session tokens, XML AST envelopes, and fault detection.
 */
class EamSoapTransport(
    var baseUrl: String = "http://localhost:8085",
    var tenant: String = "",
    var user: String = "",
    var password: String = "",
    var organization: String = "",
    var sessionId: String? = null,
    var bearerToken: String? = null,
    var connectorAuthType: EamConnectorAuthType = EamConnectorAuthType.CONNECTOR_SERVICE_ACCOUNT,
    var connectorUsername: String? = null,
    var connectorPassword: String? = null,
    var authenticatedIdentity: UserIdentity? = null,
    val httpClient: HttpClient = HttpClient()
) {
    /**
     * Snapshot of the current mutable transport session/auth/tenant state as an explicit InforContext.
     */
    fun currentContext(): InforContext = InforContext(
        credentials = if (user.isNotBlank() || password.isNotBlank()) {
            InforCredentials(username = user, password = password)
        } else null,
        sessionID = sessionId,
        organizationCode = organization.takeIf { it.isNotBlank() },
        tenant = tenant.takeIf { it.isNotBlank() },
        authToken = bearerToken
    )

    private fun hasConnectorAccount(): Boolean =
        connectorAuthType == EamConnectorAuthType.CONNECTOR_SERVICE_ACCOUNT
            && !connectorUsername.isNullOrBlank()
            && !connectorPassword.isNullOrBlank()

    fun buildHeaderDto(sessionScenario: String? = null): SoapHeaderDto =
        buildHeaderDto(currentContext(), sessionScenario)

    fun buildHeaderDto(context: InforContext, sessionScenario: String? = null): SoapHeaderDto {
        val ctxSessionId = context.sessionID
        val ctxBearer = context.authToken
        val ctxUser = context.credentials?.username.orEmpty()
        val ctxPassword = context.credentials?.password.orEmpty()
        val ctxOrg = context.organizationCode.orEmpty()
        val ctxTenant = context.tenant.orEmpty()

        val preserveRequested = "preserve".equals(sessionScenario, ignoreCase = true)
        val hasSession = !ctxSessionId.isNullOrBlank() && !preserveRequested
        val hasBearer = !ctxBearer.isNullOrBlank()
        val resolvedScenario = sessionScenario?.takeIf { it.isNotBlank() }
            ?: if (hasSession) "preserve" else "terminate"
        val security = when {
            hasConnectorAccount() -> SoapSecurityTokenDto(
                username = connectorUsername!!.trim().uppercase(),
                password = connectorPassword!!
            )
            !hasSession && !hasBearer && ctxPassword.isNotBlank() ->
                SoapSecurityTokenDto(username = ctxUser.uppercase(), password = ctxPassword)
            else -> null
        }
        return SoapHeaderDto(
            sessionId = if (hasSession && !hasConnectorAccount()) ctxSessionId else null,
            security = security,
            organization = ctxOrg,
            tenant = ctxTenant,
            sessionScenario = resolvedScenario
        )
    }

    fun buildHeaderXml(sessionScenario: String? = null): EamSoapHeaderXml =
        buildHeaderXml(currentContext(), sessionScenario)

    fun buildHeaderXml(context: InforContext, sessionScenario: String? = null): EamSoapHeaderXml {
        val ctxSessionId = context.sessionID
        val ctxBearer = context.authToken
        val ctxUser = context.credentials?.username.orEmpty()
        val ctxPassword = context.credentials?.password.orEmpty()
        val ctxOrg = context.organizationCode.orEmpty()
        val ctxTenant = context.tenant.orEmpty()

        val preserveRequested = "preserve".equals(sessionScenario, ignoreCase = true)
        val hasSession = !ctxSessionId.isNullOrBlank() && !preserveRequested
        val hasBearer = !ctxBearer.isNullOrBlank()
        val resolvedScenario = sessionScenario?.takeIf { it.isNotBlank() }
            ?: if (hasSession) "preserve" else "terminate"
        val security = when {
            hasConnectorAccount() -> WsseSecurityXml(
                WsseUsernameTokenXml(
                    username = connectorUsername!!.trim().uppercase(),
                    password = connectorPassword!!
                )
            )
            !hasSession && !hasBearer && ctxPassword.isNotBlank() ->
                WsseSecurityXml(WsseUsernameTokenXml(username = ctxUser.uppercase(), password = ctxPassword))
            else -> null
        }
        return EamSoapHeaderXml(
            security = security,
            session = if (hasSession && !hasConnectorAccount()) EamSessionXml(ctxSessionId!!) else null,
            organization = ctxOrg.ifBlank { ctxTenant }.takeIf { it.isNotBlank() },
            tenant = ctxTenant.takeIf { it.isNotBlank() },
            sessionScenario = resolvedScenario
        )
    }

    inline fun <reified T> buildSoapEnvelope(
        bodyContent: T,
        sessionScenario: String? = null
    ): String = buildSoapEnvelope(currentContext(), bodyContent, sessionScenario)

    inline fun <reified T> buildSoapEnvelope(
        context: InforContext,
        bodyContent: T,
        sessionScenario: String? = null
    ): String = createSoapEnvelopeXml(
        content = bodyContent,
        header = buildHeaderXml(context, sessionScenario)
    )

    fun buildSoapEnvelopeNode(
        namespaces: Map<String, String>,
        bodyNode: XmlNode,
        sessionScenario: String? = null
    ): String = SoapXmlSerializer.buildSoapEnvelope(
        namespaces = namespaces,
        bodyNodes = listOf(bodyNode),
        header = buildHeaderDto(sessionScenario)
    )

    @Deprecated(
        message = "Prefer xmlutil serialization with EamSoapEnvelope."
    )
    fun buildSoapEnvelope(
        namespaces: String,
        bodyXml: String,
        sessionScenario: String? = null
    ): String {
        val nsMap = XmlNode.parseNamespaces(namespaces)
        val bodyNodes = XmlNode.parseAll(bodyXml)
        return SoapXmlSerializer.buildSoapEnvelope(
            namespaces = nsMap,
            bodyNodes = bodyNodes,
            header = buildHeaderDto(sessionScenario)
        )
    }

    fun hasCredentials(): Boolean =
        hasConnectorAccount()
            || !sessionId.isNullOrBlank()
            || !bearerToken.isNullOrBlank()
            || (user.isNotBlank() && password.isNotBlank())

    fun applyAuthHeaders(builder: HttpRequestBuilder, context: InforContext) {
        val ctxBearer = context.authToken
        val ctxUser = context.credentials?.username.orEmpty()
        val ctxPassword = context.credentials?.password.orEmpty()
        val ctxSessionId = context.sessionID
        val ctxOrg = context.organizationCode.orEmpty()
        val ctxTenant = context.tenant.orEmpty()

        if (!hasConnectorAccount() && !ctxBearer.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $ctxBearer")
        }
        val identity = authenticatedIdentity
        val effectiveUser = identity?.username?.takeIf { it.isNotBlank() } ?: ctxUser
        if (effectiveUser.isNotBlank()) {
            builder.header("INFOR_USER", effectiveUser.uppercase())
        }
        if (identity != null) {
            if (identity.employeeId.isNotBlank()) builder.header("X-EAM-Employee-Id", identity.employeeId)
            if (identity.oid.isNotBlank()) builder.header("X-EAM-User-OID", identity.oid)
            if (identity.upn.isNotBlank()) builder.header("X-EAM-User-UPN", identity.upn)
        }
        if (hasConnectorAccount()) {
            builder.header("X-EAM-Connector-User", connectorUsername!!.trim().uppercase())
        } else if (ctxSessionId.isNullOrBlank() && ctxBearer.isNullOrBlank() && ctxPassword.isNotBlank()) {
            builder.header("INFOR_PASSWORD", ctxPassword)
        }
        val resolvedOrg = ctxOrg.ifBlank { ctxTenant }
        if (resolvedOrg.isNotBlank()) builder.header("INFOR_ORGANIZATION", resolvedOrg)
        if (ctxTenant.isNotBlank()) builder.header("INFOR_TENANT", ctxTenant)
        if (!hasConnectorAccount() && !ctxSessionId.isNullOrBlank()) builder.header("INFOR_SESSIONID", ctxSessionId)
    }

    suspend fun postSoap(soapAction: String, xmlBody: String): String? =
        postSoap(currentContext(), soapAction, xmlBody)

    suspend fun postSoap(context: InforContext, soapAction: String, xmlBody: String): String? {
        return try {
            val response = httpClient.post("$baseUrl/axis/services/EWSConnector") {
                contentType(ContentType.Text.Xml)
                header("SOAPAction", "processMessage")
                applyAuthHeaders(this, context)
                setBody(xmlBody)
            }
            if (response.status.value in 200..299) {
                val body = response.bodyAsText()
                if (isSoapFault(body)) null else body
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun postSoapSuccess(soapAction: String, xmlBody: String): Boolean =
        postSoap(soapAction, xmlBody) != null

    suspend fun postSoapNodeSuccess(
        soapAction: String,
        namespaces: Map<String, String>,
        bodyNode: XmlNode
    ): Boolean {
        val envelope = buildSoapEnvelopeNode(namespaces, bodyNode)
        return postSoap(soapAction, envelope) != null
    }

    fun isSoapFault(xml: String): Boolean =
        XmlNode.parseAll(xml).any { it.findFirst("Fault") != null }

    fun XmlNodeBuilder.organizationIdElement(orgCode: String = organization.ifBlank { tenant }) {
        val resolved = orgCode.ifBlank { tenant }.ifBlank { organization }
        if (resolved.isNotBlank()) {
            element("dsf:ORGANIZATIONID") {
                child("dsf:ORGANIZATIONCODE", resolved)
            }
        }
    }
}
