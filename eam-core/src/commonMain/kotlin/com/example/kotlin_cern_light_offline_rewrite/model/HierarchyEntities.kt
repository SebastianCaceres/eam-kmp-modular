package com.example.kotlin_cern_light_offline_rewrite.model

import kotlinx.serialization.Serializable

@Serializable
data class Position(
    val code: String,
    val description: String,
    val systemCode: String? = null,
    val location: String? = null,
    val department: String? = null,
    val status: String = "I",
    val installedAssetCode: String? = null,
    val organization: String = "",
    val classCode: String? = null,
    val categoryCode: String? = null,
    val criticality: String? = null,
    val commissionDate: String? = null,
    val costRollUp: Boolean = true,
    val recordId: Long? = null
)

@Serializable
data class SystemEntity(
    val code: String,
    val description: String,
    val location: String? = null,
    val department: String? = null,
    val status: String = "I",
    val parentSystemCode: String? = null,
    val organization: String = "",
    val classCode: String? = null,
    val categoryCode: String? = null,
    val criticality: String? = null,
    val commissionDate: String? = null,
    val recordId: Long? = null
)

@Serializable
data class Location(
    val code: String,
    val description: String,
    val parentLocation: String? = null,
    val department: String? = null,
    val organization: String = "",
    val recordId: Long? = null
)

@Serializable
data class NcrObservation(
    val id: String,
    val ncrCode: String,
    val observerCode: String = "ADMIN",
    val observationDate: String = "",
    val note: String = "",
    val importance: String = "M",
    val importanceDesc: String = "Medium",
    val severity: String = "MED",
    val severityDesc: String = "Medium",
    val status: String = "U", // U = Unfinished, F = Finished
    val statusDesc: String = "Unfinished",
    val workOrderNum: String? = null
)

@Serializable
data class NonConformity(
    val code: String,
    val description: String,
    val equipmentCode: String,
    val equipmentDesc: String? = null,
    val workOrderCode: String? = null,
    val locationCode: String? = null,
    val departmentCode: String? = null,
    val severity: String = "H", // H, M, L, MAJ
    val severityDesc: String? = null,
    val importance: String? = null,
    val importanceDesc: String? = null,
    val status: String = "O", // O (Open), C (Closed)
    val statusDesc: String? = null,
    val type: String = "DEFECT",
    val note: String? = null,
    val reportedBy: String? = null,
    val dateReported: String? = null,
    val observations: List<NcrObservation> = emptyList()
)

@Serializable
data class EntityComment(
    val id: String,
    val entityType: String, // EVNT (WorkOrder), OBJ (Equipment), PART (Part), NOCF (NCR)
    val entityCode: String,
    val line: Int,
    val text: String,
    val user: String,
    val date: String
)

@Serializable
data class GlobalSearchResult(
    val code: String,
    val description: String,
    val entityType: String, // WORKORDER, ASSET, POSITION, SYSTEM, LOCATION, NCR, PART, LOT
    val status: String? = null
) {
    fun getLink(organization: String? = null): String {
        val base = when (entityType.uppercase()) {
            "ASSET", "A" -> "asset/$code"
            "POSITION", "P" -> "position/$code"
            "SYSTEM", "S" -> "system/$code"
            "PART" -> "part/$code"
            "LOCATION", "L" -> "location/$code"
            "NCR" -> "ncr/$code"
            "LOT" -> "lot/$code"
            else -> "workorder/$code"
        }
        return if (!organization.isNullOrBlank()) "$base%23$organization" else base
    }

    fun getTypeDesc(): String = when (entityType.uppercase()) {
        "WORKORDER", "JOB" -> "Work Order"
        "ASSET", "A" -> "Asset"
        "POSITION", "P" -> "Position"
        "SYSTEM", "S" -> "System"
        "PART" -> "Part"
        "LOCATION", "L" -> "Location"
        "NCR" -> "Non-Conformity"
        "LOT" -> "Lot"
        else -> "Code"
    }
}

@Serializable
data class ScreenPermission(
    val screenCode: String,
    val parentScreen: String,
    val screenDesc: String = "",
    val readAllowed: Boolean = true,
    val creationAllowed: Boolean = true,
    val updateAllowed: Boolean = true,
    val deleteAllowed: Boolean = true,
    val startupAction: String? = null,
    val entity: String? = null
)
