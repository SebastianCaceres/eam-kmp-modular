package com.example.kotlin_cern_light_offline_rewrite.network.adapters

import com.example.kotlin_cern_light_offline_rewrite.model.AdditionalCost
import com.example.kotlin_cern_light_offline_rewrite.model.CustomFieldValue
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.WorkOrder
import com.example.kotlin_cern_light_offline_rewrite.network.core.XmlNode
import com.example.kotlin_cern_light_offline_rewrite.network.services.GridEngineClient
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamOrganizationId
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamQuantity
import net.datastream.schemas.mp_entities.activity_001.kt.Activity
import net.datastream.schemas.mp_entities.workorder_001.kt.UserDefinedFields
import net.datastream.schemas.mp_entities.workorder_001.kt.WorkOrder as WorkOrderEntity
import net.datastream.schemas.mp_fields.kt.ACTIVITYCODE
import net.datastream.schemas.mp_fields.kt.ACTIVITYID
import net.datastream.schemas.mp_fields.kt.CLASSIDType
import net.datastream.schemas.mp_fields.kt.DEPARTMENTIDType
import net.datastream.schemas.mp_fields.kt.EQUIPMENTIDType
import net.datastream.schemas.mp_fields.kt.NOUNType
import net.datastream.schemas.mp_fields.kt.STATUSType
import net.datastream.schemas.mp_fields.kt.STDWOIDType
import net.datastream.schemas.mp_fields.kt.TYPEType
import net.datastream.schemas.mp_fields.kt.VERBType
import net.datastream.schemas.mp_fields.kt.WOIDType
import net.datastream.schemas.mp_functions.mp0024_001.kt.MP0024GetWorkOrder001
import net.datastream.schemas.mp_functions.mp0023_001.kt.MP0023AddWorkOrder001
import net.datastream.schemas.mp_functions.mp0025_001.kt.MP0025SyncWorkOrder001
import net.datastream.schemas.mp_functions.mp0026_001.kt.MP0026GetWorkOrderDefault001
import net.datastream.schemas.mp_functions.mp0038_001.kt.MP0038SyncActivity001

private fun InforContext.resolvedOrg(): String? =
    organizationCode?.takeIf { it.isNotBlank() } ?: tenant?.takeIf { it.isNotBlank() }

fun toGetWorkOrderRequest(context: InforContext, code: String): MP0024GetWorkOrder001 {
    val org = context.resolvedOrg()
    return MP0024GetWorkOrder001(
        workorderid = WOIDType(
            jobnum = code,
            organizationid = org?.let { eamOrganizationId(it) }
        )
    )
}

fun toGetWorkOrderDefaultRequest(context: InforContext): MP0026GetWorkOrderDefault001 {
    val org = context.resolvedOrg() ?: "*"
    return MP0026GetWorkOrderDefault001(
        organizationid = eamOrganizationId(org)
    )
}

private fun buildUserDefinedFields(udfs: Map<String, String>): UserDefinedFields? {
    if (udfs.isEmpty()) return null
    fun value(key: String): String? = udfs[key] ?: udfs[key.uppercase()]
    return UserDefinedFields(
        udfchar01 = value("udfchar01"),
        udfchar02 = value("udfchar02"),
        udfchar03 = value("udfchar03"),
        udfchar04 = value("udfchar04"),
        udfchar05 = value("udfchar05"),
        udfnum01 = value("udfnum01")?.let { eamQuantity(it) },
        udfnum02 = value("udfnum02")?.let { eamQuantity(it) },
        udfchkbox01 = value("udfchkbox01")
    )
}

private fun WorkOrder.toWireEntity(
    context: InforContext,
    resolvedRecordId: Long?,
    resolvedDepartment: String?,
    resolvedCustomFields: List<CustomFieldValue>,
    resolvedUdfs: Map<String, String>,
    resolvedFixed: String?,
    defaultBlankJobNum: Boolean
): WorkOrderEntity {
    val org = organization.ifBlank { context.tenant.orEmpty() }
    // Canonical WorkOrder_001 requires STATUS, DEPARTMENTID and FIXED.
    val statusVal = status.ifBlank { "R" }
    val departmentVal = resolvedDepartment?.takeIf { it.isNotBlank() } ?: "MAINT"
    val fixedVal = resolvedFixed?.takeIf { it.isNotBlank() } ?: "V"
    val jobNumVal = if (defaultBlankJobNum) code.ifBlank { "0" } else code

    return WorkOrderEntity(
        recordid = resolvedRecordId,
        workorderid = WOIDType(
            jobnum = jobNumVal,
            organizationid = org.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) },
            description = description
        ),
        status = STATUSType(statuscode = statusVal),
        equipmentid = equipmentCode?.takeIf { it.isNotBlank() }?.let {
            EQUIPMENTIDType(equipmentcode = it)
        },
        type = type.takeIf { it.isNotBlank() }?.let { TYPEType(typecode = it) },
        departmentid = DEPARTMENTIDType(departmentcode = departmentVal),
        classid = woClass?.takeIf { it.isNotBlank() }?.let { CLASSIDType(classcode = it) },
        standardwo = standardWo?.takeIf { it.isNotBlank() }?.let { STDWOIDType(stdwocode = it) },
        fixed = fixedVal,
        userdefinedarea = resolvedCustomFields.toWireUserDefinedArea(entity = "EVNT", classCode = woClass),
        userDefinedFields = buildUserDefinedFields(resolvedUdfs)
    )
}

fun WorkOrder.toAddWorkOrderRequest(
    context: InforContext,
    resolvedRecordId: Long? = recordId,
    resolvedDepartment: String? = department,
    resolvedCustomFields: List<CustomFieldValue> = customFields,
    resolvedUdfs: Map<String, String> = userDefinedFields,
    resolvedFixed: String? = fixed
): MP0023AddWorkOrder001 = MP0023AddWorkOrder001(
    workOrder = toWireEntity(
        context = context,
        resolvedRecordId = resolvedRecordId,
        resolvedDepartment = resolvedDepartment,
        resolvedCustomFields = resolvedCustomFields,
        resolvedUdfs = resolvedUdfs,
        resolvedFixed = resolvedFixed,
        defaultBlankJobNum = true
    )
)

fun WorkOrder.toSyncWorkOrderRequest(
    context: InforContext,
    resolvedRecordId: Long? = recordId,
    resolvedDepartment: String? = department,
    resolvedCustomFields: List<CustomFieldValue> = customFields,
    resolvedUdfs: Map<String, String> = userDefinedFields,
    resolvedFixed: String? = fixed
): MP0025SyncWorkOrder001 {
    val woXml = toWireEntity(
        context = context,
        resolvedRecordId = resolvedRecordId,
        resolvedDepartment = resolvedDepartment,
        resolvedCustomFields = resolvedCustomFields,
        resolvedUdfs = resolvedUdfs,
        resolvedFixed = resolvedFixed,
        defaultBlankJobNum = false
    )
    return MP0025SyncWorkOrder001(
        workOrder = woXml,
        confirmadddeletechecklist = "confirmed",
        confirmincompletechecklist = "confirmed",
        confirmworkorderhasfollowupchecklist = "confirmed",
        confirmrouteequipmentchecklist = "confirmed",
        confirmequipmentchecklist = "confirmed"
    )
}

fun AdditionalCost.toSyncActivityRequest(context: InforContext): MP0038SyncActivity001 {
    // TODO: migrate to MP7593_AddWorkOrderAdditionalCosts_001
    val note = "[AdditionalCost $costType] $costDescription ($quantity x $cost)"
    val org = context.resolvedOrg()
    return MP0038SyncActivity001(
        activity = Activity(
            activityid = ACTIVITYID(
                workorderid = WOIDType(
                    jobnum = workOrderCode,
                    organizationid = org?.let { eamOrganizationId(it) }
                ),
                activitycode = ACTIVITYCODE(value = activityCode.toLongOrNull()),
                activitynote = note
            )
        ),
        verb = VERBType.SYNC,
        noun = NOUNType.ACTIVITY
    )
}

fun Map<String, String>.toWorkOrderDomain(defaultOrg: String): WorkOrder {
    val code = this["workordernum"] ?: this["workordernumber"] ?: this["jobnum"] ?: this["evt_code"] ?: "UNKNOWN"
    val desc = this["description"] ?: this["workorderdescription"] ?: this["evt_desc"] ?: ""
    val eqCode = this["equipment"] ?: this["equipmentcode"] ?: this["evt_object"]
    val eqDesc = this["equipmentdesc"] ?: this["equipmentdescription"]
    val dept = this["department"] ?: this["departmentcode"] ?: this["evt_mrc"]
    val status = this["status"] ?: this["workorderstatus"] ?: this["evt_status"] ?: "R"
    val statusDesc = this["status_display"] ?: if (status == "R") "R - Released" else status
    val type = this["type"] ?: this["workordertype"] ?: this["evt_type"] ?: "PM"
    val schedEnd = this["schedenddate"] ?: this["evt_schedend"]
    val schedStart = this["schedstartdate"] ?: this["targetdate"] ?: this["evt_target"]
    val reported = this["datecreated"] ?: this["reporteddate"] ?: this["evt_reported"]
    val stdWo = this["standardwo"] ?: this["evt_standwo"]
    val priority = this["priority"]
    val org = this["organization"] ?: this["evt_org"] ?: defaultOrg

    return WorkOrder(
        code = code,
        description = desc,
        equipmentCode = eqCode,
        equipmentDesc = eqDesc,
        department = dept,
        status = status,
        statusDesc = statusDesc,
        type = type,
        scheduledStart = schedStart,
        scheduledEnd = schedEnd,
        reportedDate = reported,
        standardWo = stdWo,
        priority = priority,
        organization = org
    )
}

fun parseWorkOrderSoapXml(
    xml: String,
    fallbackCode: String,
    defaultOrg: String,
    gridEngine: GridEngineClient
): WorkOrder {
    val roots = XmlNode.parseAll(xml)
    val root = roots.firstOrNull()

    val code = root?.findText("JOBNUM") ?: fallbackCode
    val desc = root?.findText("DESCRIPTION") ?: ""
    val eqCode = root?.findText("EQUIPMENTCODE")
    val dept = root?.findText("DEPARTMENTCODE")
    val loc = root?.findText("LOCATIONCODE")
    val status = root?.findText("STATUS", "STATUSCODE") ?: "R"
    val type = root?.findText("TYPECODE", "TYPE") ?: "PM"
    val woClass = root?.findText("CLASSCODE")
    val org = root?.findText("ORGANIZATIONCODE", "ORGANIZATIONID") ?: defaultOrg
    val stdWo = root?.findText("STDWOCODE", "STANDARDWO")
    val assignedTo = root?.findText("ENTEREDBY")
    val fixed = root?.findText("FIXED")
    val recordId = gridEngine.extractRootRecordIdFromNodes(roots, "WorkOrder")
    val customFields = gridEngine.parseCustomFieldsFromNodes(roots)
    val userDefinedFields = gridEngine.parseUserDefinedFieldsFromNodes(roots)

    return WorkOrder(
        code = code,
        description = desc,
        equipmentCode = eqCode,
        department = dept,
        locationCode = loc,
        status = status,
        statusDesc = if (status == "R") "R - Released" else status,
        type = type,
        woClass = woClass,
        standardWo = stdWo,
        organization = org,
        assignedTo = assignedTo,
        recordId = recordId,
        fixed = fixed,
        customFields = customFields,
        userDefinedFields = userDefinedFields
    )
}
