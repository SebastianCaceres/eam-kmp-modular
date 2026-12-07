package com.example.kotlin_cern_light_offline_rewrite.model

import kotlinx.serialization.Serializable

/**
 * Canonical session/auth/tenant context normalized from mapping_table/consolidated/shared/InforContext.java.
 * Passed explicitly as the first parameter to all service and adapter methods.
 */
@Serializable
data class InforCredentials(
    val username: String,
    val password: String = "",
    val language: String = "EN",
    val requestSource: String = "EAM_DARK"
)

@Serializable
data class InforSignature(
    val userCode: String,
    val password: String = "",
    val signatureType: String = ""
)

@Serializable
data class InforContext(
    val credentials: InforCredentials? = null,
    val sessionID: String? = null,
    val organizationCode: String? = null,
    val tenant: String? = null,
    val signature: InforSignature? = null,
    val keepSession: Boolean? = null,
    val authToken: String? = null,
    val language: String? = "EN",
    val localizeResults: Boolean = true
) {
    fun resolveOrganization(fallback: String = "*"): String =
        organizationCode?.takeIf { it.isNotBlank() }
            ?: tenant?.takeIf { it.isNotBlank() }
            ?: fallback

    fun resolveUser(fallback: String = ""): String =
        credentials?.username?.takeIf { it.isNotBlank() } ?: fallback
}
