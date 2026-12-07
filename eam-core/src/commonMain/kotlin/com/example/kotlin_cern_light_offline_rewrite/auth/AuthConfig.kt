package com.example.kotlin_cern_light_offline_rewrite.auth

import kotlinx.serialization.Serializable

@Serializable
data class OidcClientConfig(
    val tenantId: String = "",
    val clientId: String = "",
    val redirectUri: String = "",
    val postLogoutRedirectUri: String = "",
    val scopes: List<String> = DEFAULT_SCOPES,
    val authorityBaseUrl: String = DEFAULT_AUTHORITY_BASE_URL,
    val identityClaim: String = "preferred_username"
) {
    companion object {
        const val DEFAULT_AUTHORITY_BASE_URL = "https://login.microsoftonline.com"
        val DEFAULT_SCOPES = listOf("openid", "profile", "email", "offline_access")
    }

    fun scopesString(): String =
        scopes.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(" ")

    fun authorityUrl(): String {
        val cleanBase = authorityBaseUrl.trim().ifBlank { DEFAULT_AUTHORITY_BASE_URL }.trimEnd('/')
        val cleanTenant = tenantId.trim().trim('/')
        if (cleanTenant.isBlank()) return cleanBase
        if (cleanBase.endsWith("/$cleanTenant/v2.0") || cleanBase.contains("/realms/")) {
            return cleanBase
        }
        if (cleanBase.endsWith("/$cleanTenant")) {
            return "$cleanBase/v2.0"
        }
        return "$cleanBase/$cleanTenant/v2.0"
    }
}

data class OidcValidationResult(
    val isValid: Boolean,
    val missingFields: List<String> = emptyList(),
    val fieldErrors: Map<String, String> = emptyMap()
) {
    fun formatSummary(): String {
        if (isValid) return ""
        val parts = mutableListOf<String>()
        if (missingFields.isNotEmpty()) {
            parts.add("Required OIDC fields missing: ${missingFields.joinToString(", ")}.")
        }
        val extraErrors = fieldErrors.filterKeys { it !in missingFields }
        if (extraErrors.isNotEmpty()) {
            parts.add(extraErrors.entries.joinToString("; ") { "${it.key}: ${it.value}" })
        }
        return parts.joinToString(" ")
    }
}

object OidcConfigValidator {
    fun validate(config: OidcClientConfig): OidcValidationResult {
        val missing = mutableListOf<String>()
        val errors = linkedMapOf<String, String>()

        if (config.tenantId.isBlank()) {
            missing.add("TENANT_ID")
            errors["TENANT_ID"] = "TENANT_ID is required for SSO (Entra ID tenant ID or path segment)."
        }
        if (config.clientId.isBlank()) {
            missing.add("CLIENT_ID")
            errors["CLIENT_ID"] = "CLIENT_ID is required for SSO (Entra ID application client ID)."
        }
        if (config.redirectUri.isBlank()) {
            missing.add("REDIRECT_URI")
            errors["REDIRECT_URI"] = "REDIRECT_URI is required for SSO authorization callback."
        } else if (!isValidCallbackUri(config.redirectUri)) {
            errors["REDIRECT_URI"] = "REDIRECT_URI must be https://, http://localhost[:port]/..., http://127.0.0.1[:port]/..., or an app custom scheme (e.g. eamkmp://callback)."
        }
        if (config.postLogoutRedirectUri.isBlank()) {
            missing.add("POST_LOGOUT_REDIRECT_URI")
            errors["POST_LOGOUT_REDIRECT_URI"] = "POST_LOGOUT_REDIRECT_URI is required for single sign-off."
        } else if (!isValidCallbackUri(config.postLogoutRedirectUri)) {
            errors["POST_LOGOUT_REDIRECT_URI"] = "POST_LOGOUT_REDIRECT_URI must use https://, loopback http://, or a safe custom scheme."
        }
        val normalizedScopes = config.scopes.map { it.trim() }.filter { it.isNotBlank() }
        if (normalizedScopes.isEmpty()) {
            missing.add("SCOPES")
            errors["SCOPES"] = "SCOPES is required and must include 'openid'."
        } else if (!normalizedScopes.contains("openid")) {
            errors["SCOPES"] = "SCOPES must contain 'openid' for OpenID Connect authentication."
        }

        if (config.authorityBaseUrl.isNotBlank() && !isValidAuthorityUrl(config.authorityBaseUrl)) {
            errors["AUTHORITY_BASE_URL"] = "Authority base URL must use https:// or loopback http:// (localhost / 127.0.0.1)."
        }

        return OidcValidationResult(
            isValid = missing.isEmpty() && errors.isEmpty(),
            missingFields = missing,
            fieldErrors = errors
        )
    }

    fun isValidAuthorityUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isBlank() || trimmed.contains('\n') || trimmed.contains('\r') || trimmed.contains(' ')) {
            return false
        }
        val lower = trimmed.lowercase()
        return lower.startsWith("https://")
            || lower.startsWith("http://localhost:")
            || lower.startsWith("http://localhost/")
            || lower == "http://localhost"
            || lower.startsWith("http://127.0.0.1:")
            || lower.startsWith("http://127.0.0.1/")
            || lower == "http://127.0.0.1"
    }

    fun isValidCallbackUri(uri: String): Boolean {
        val trimmed = uri.trim()
        if (trimmed.isBlank() || trimmed.contains('\n') || trimmed.contains('\r') || trimmed.startsWith("//")) {
            return false
        }
        val lower = trimmed.lowercase()
        if (lower.startsWith("javascript:")
            || lower.startsWith("data:")
            || lower.startsWith("vbscript:")
            || lower.startsWith("file:")
            || lower.startsWith("blob:")
            || lower.startsWith("about:")
        ) {
            return false
        }
        if (lower.startsWith("https://")
            || lower.startsWith("http://localhost:")
            || lower.startsWith("http://localhost/")
            || lower == "http://localhost"
            || lower.startsWith("http://127.0.0.1:")
            || lower.startsWith("http://127.0.0.1/")
            || lower == "http://127.0.0.1"
        ) {
            return true
        }
        if (lower.startsWith("http://")) {
            return false
        }
        return trimmed.matches(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.+"))
    }
}

@Serializable
enum class EamConnectorAuthType {
    BEARER_TOKEN,
    CONNECTOR_SERVICE_ACCOUNT,
    USER_SESSION
}

@Serializable
data class EamConnectorConfig(
    val ewsBaseUrl: String = "http://localhost:8085",
    val organization: String = "*",
    val tenant: String = "PLANT_01",
    val connectorAuthType: EamConnectorAuthType = EamConnectorAuthType.CONNECTOR_SERVICE_ACCOUNT,
    val connectorUsername: String = "",
    val employeeIdClaim: String = "employeeid"
)

@Serializable
data class AppAuthSettings(
    val defaultAuthMode: AuthMode = AuthMode.USERNAME_PASSWORD,
    val oidc: OidcClientConfig = OidcClientConfig(),
    val connector: EamConnectorConfig = EamConnectorConfig()
) {
    companion object {
        fun loadFromEnvMap(env: Map<String, String>): AppAuthSettings {
            fun envVal(vararg keys: String): String? {
                for (k in keys) {
                    val v = env[k]?.trim()
                    if (!v.isNullOrEmpty()) return v
                }
                return null
            }

            val rawMode = envVal("AUTH_MODE", "EAMKMP_AUTHENTICATION_MODE")
            val authMode = when (rawMode?.uppercase()) {
                "OIDC", "OPENID", "SSO" -> AuthMode.OIDC
                else -> AuthMode.USERNAME_PASSWORD
            }

            val rawScopes = envVal("OIDC_SCOPES", "SCOPES")
            val scopesList = if (rawScopes != null) {
                rawScopes.split(' ', ',').map { it.trim() }.filter { it.isNotBlank() }
            } else {
                OidcClientConfig.DEFAULT_SCOPES
            }

            val rawWsUrl = envVal("EAM_WS_URL", "EAMKMP_INFOR_WS_URL") ?: "http://localhost:8085"
            val cleanBaseUrl = rawWsUrl.trimEnd('/')
                .removeSuffix("/axis/services/EWSConnector")

            val rawConnAuth = envVal("EAM_CONNECTOR_AUTH_TYPE")?.uppercase()
            val connAuthType = when (rawConnAuth) {
                "BEARER_TOKEN", "BEARER" -> EamConnectorAuthType.BEARER_TOKEN
                "USER_SESSION", "SESSION" -> EamConnectorAuthType.USER_SESSION
                else -> EamConnectorAuthType.CONNECTOR_SERVICE_ACCOUNT
            }

            return AppAuthSettings(
                defaultAuthMode = authMode,
                oidc = OidcClientConfig(
                    tenantId = envVal("OIDC_TENANT_ID", "TENANT_ID").orEmpty(),
                    clientId = envVal("OIDC_CLIENT_ID", "CLIENT_ID").orEmpty(),
                    redirectUri = envVal("OIDC_REDIRECT_URI", "REDIRECT_URI").orEmpty(),
                    postLogoutRedirectUri = envVal("OIDC_POST_LOGOUT_REDIRECT_URI", "POST_LOGOUT_REDIRECT_URI").orEmpty(),
                    scopes = scopesList,
                    authorityBaseUrl = envVal("OIDC_AUTHORITY_BASE_URL", "AUTHORITY_BASE_URL")
                        ?: OidcClientConfig.DEFAULT_AUTHORITY_BASE_URL,
                    identityClaim = envVal("OIDC_IDENTITY_CLAIM", "IDENTITY_CLAIM") ?: "preferred_username"
                ),
                connector = EamConnectorConfig(
                    ewsBaseUrl = cleanBaseUrl,
                    organization = envVal("EAM_ORGANIZATION", "EAMKMP_INFOR_ORGANIZATION") ?: "*",
                    tenant = envVal("EAM_TENANT", "EAMKMP_INFOR_TENANT") ?: "PLANT_01",
                    connectorAuthType = connAuthType,
                    connectorUsername = envVal("EAM_CONNECTOR_USER", "EAMKMP_ADMIN_USER").orEmpty(),
                    employeeIdClaim = envVal("EAM_EMPLOYEE_ID_CLAIM") ?: "employeeid"
                )
            )
        }
    }
}
