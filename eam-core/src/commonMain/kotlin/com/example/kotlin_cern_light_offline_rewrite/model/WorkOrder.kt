package com.example.kotlin_cern_light_offline_rewrite.model

import kotlinx.serialization.Serializable

@Serializable
data class WorkOrder(
    val code: String,
    val description: String,
    val equipmentCode: String? = null,
    val equipmentDesc: String? = null,
    val department: String? = null,
    val locationCode: String? = null,
    val status: String = "R",
    val statusDesc: String = "R - Released",
    val type: String = "PM",
    val woClass: String? = null,
    val scheduledStart: String? = null,
    val scheduledEnd: String? = null,
    val reportedDate: String? = null,
    val standardWo: String? = null,
    val priority: String? = null,
    val organization: String = "",
    val assignedTo: String? = null,
    val recordId: Long? = null,
    val fixed: String? = null,
    val comments: List<WorkOrderComment> = emptyList(),
    val activities: List<Activity> = emptyList(),
    val additionalCosts: List<AdditionalCost> = emptyList(),
    val partUsages: List<PartUsageEntry> = emptyList(),
    val watchers: List<Watcher> = emptyList(),
    val customFields: List<CustomFieldValue> = emptyList(),
    val userDefinedFields: Map<String, String> = emptyMap()
) {
    // TODO: reconcile field code/number, department/departmentCode, status/statusCode, type/typeCode, woClass/classCode, recordId/updateCount
    val number: String get() = code
    val departmentCode: String? get() = department
    val statusCode: String get() = status
    val typeCode: String get() = type
    val classCode: String? get() = woClass
    val updateCount: Long? get() = recordId
}

@Serializable
data class Activity(
    val activityCode: String,
    val description: String,
    val trade: String? = null,
    val task: String? = null,
    val peopleRequired: Int = 1,
    val estimatedHours: Double? = 0.0,
    val bookedHours: Double? = 0.0,
    val startDate: String? = null,
    val endDate: String? = null,
    val checklists: List<ChecklistItem> = emptyList()
)

@Serializable
data class ChecklistFindingOption(
    val code: String,
    val desc: String
)

@Serializable
data class ChecklistItem(
    val sequence: Int,
    val description: String,
    val type: String = "01", // 01 = Checkbox/PassFail, 02 = Yes/No or Numeric, 03 = Finding, 04 = Numeric Measurement
    val required: Boolean = false,
    val completed: Boolean = false,
    val yesNo: String? = null, // "Y", "N", or null
    val numericValue: Double? = null,
    val uom: String? = null,
    val finding: String? = null,
    val possibleFindings: List<ChecklistFindingOption> = emptyList(),
    val followUpWoCode: String? = null,
    val equipmentCode: String? = null,
    val equipmentDesc: String? = null,
    val performedBy: String? = null,
    val syncStatus: SyncStatus = SyncStatus.SYNCED
)

@Serializable
data class LaborBooking(
    val id: String? = null,
    val workOrderCode: String,
    val activityCode: String,
    val person: String,
    val hours: Double,
    val date: String,
    val trade: String? = null,
    val rate: Double? = null
)

@Serializable
data class MeterReading(
    val id: String? = null,
    val equipmentCode: String,
    val meter: String,
    val reading: Double,
    val uom: String,
    val date: String,
    val workOrderCode: String? = null
)

@Serializable
data class WorkOrderComment(
    val line: Int,
    val text: String,
    val user: String,
    val date: String
)

@Serializable
data class AdditionalCost(
    val id: String,
    val workOrderCode: String,
    val activityCode: String = "10",
    val activityTradeDisplay: String = "",
    val costDescription: String,
    val costType: String = "MISC",
    val costTypeDisplay: String = "Miscellaneous",
    val quantity: Double = 1.0,
    val cost: Double = 0.0,
    val date: String = ""
)

@Serializable
data class PartUsageEntry(
    val id: String,
    val workOrderCode: String,
    val activityCode: String = "10",
    val transactionType: String = "ISSUE", // ISSUE or RETURN
    val storeCode: String = "",
    val bin: String = "",
    val partCode: String,
    val partDesc: String = "",
    val lotCode: String? = null,
    val assetCode: String? = null,
    val quantity: Double = 1.0,
    val uom: String = "EA",
    val date: String = ""
)

@Serializable
data class Watcher(
    val userCode: String,
    val userDesc: String
)

enum class WorkOrderTab(val label: String) {
    LATE("LATE"),
    TODAY("TODAY"),
    WEEK("WEEK"),
    ALL("ALL")
}
