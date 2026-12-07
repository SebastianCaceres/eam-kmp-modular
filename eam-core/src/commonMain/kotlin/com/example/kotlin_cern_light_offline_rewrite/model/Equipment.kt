package com.example.kotlin_cern_light_offline_rewrite.model

import kotlinx.serialization.Serializable

@Serializable
data class CustomFieldValue(
    val code: String,
    val label: String,
    val type: String = "CHAR", // CHAR, NUM, DATE, DATI, CODE, RENT
    val value: String = "",
    val uom: String? = null,
    val revisionControlled: Boolean = false
)

@Serializable
data class EquipmentRevision(
    val revisionCode: String,
    val equipmentCode: String,
    val organization: String = "",
    val description: String = "",
    val statusCode: String = "U", // U = Unfinished, A = Approved
    val statusDesc: String = "Unfinished",
    val revisionDate: String? = null,
    val approvedBy: String? = null,
    val customFields: List<CustomFieldValue> = emptyList()
)

@Serializable
data class Equipment(
    val code: String,
    val description: String,
    val organization: String = "",
    val status: String = "I",
    val type: String = "A", // A = Asset, P = Position, S = System, L = Location
    val equipmentClass: String? = null,
    val category: String? = null,
    val department: String? = null,
    val location: String? = null,
    val assignedTo: String? = null,
    val serialNumber: String? = null,
    val manufacturer: String? = null,
    val model: String? = null,
    val primaryUom: String? = null,
    val criticality: String? = null,
    val commissionDate: String? = null,
    val costRollUp: Boolean = true,
    val parentCode: String? = null,
    val parentAssetCode: String? = null,
    val parentPositionCode: String? = null,
    val parentSystemCode: String? = null,
    val operatingTemp: String? = null,
    val vibration: String? = null,
    val runningHours: String? = null,
    val healthStatus: String? = null,
    val openWorkOrdersCount: Int = 0,
    val recordId: Long? = null,
    val associatedParts: List<PartAssociated> = emptyList(),
    val revisions: List<EquipmentRevision> = emptyList(),
    val customFields: List<CustomFieldValue> = emptyList(),
    val userDefinedFields: Map<String, String> = emptyMap()
) {
    // TODO: reconcile field status/statusCode, type/typeCode, equipmentClass/classCode, category/categoryCode, department/departmentCode, location/locationCode
    val statusCode: String get() = status
    val typeCode: String get() = type
    val classCode: String? get() = equipmentClass
    val categoryCode: String? get() = category
    val departmentCode: String? get() = department
    val locationCode: String? get() = location
}

@Serializable
data class EquipmentStructure(
    val parentCode: String,
    val childCode: String,
    val childDescription: String,
    val childType: String,
    val sequence: Int = 1,
    val rollUpCost: Boolean = true,
    val dependent: Boolean = false
)
