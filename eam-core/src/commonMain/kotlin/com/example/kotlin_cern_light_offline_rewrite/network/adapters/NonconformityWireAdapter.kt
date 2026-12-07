package com.example.kotlin_cern_light_offline_rewrite.network.adapters

import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.NcrObservation
import com.example.kotlin_cern_light_offline_rewrite.model.NonConformity
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamOrganizationId
import net.datastream.schemas.mp_entities.nonconformity_001.kt.Nonconformity
import net.datastream.schemas.mp_entities.nonconformityobservation_001.kt.NonconformityObservation
import net.datastream.schemas.mp_fields.kt.EQUIPMENTIDType
import net.datastream.schemas.mp_fields.kt.EmployeeType
import net.datastream.schemas.mp_fields.kt.NOUNType
import net.datastream.schemas.mp_fields.kt.NONCONFORMITYOBSERVATIONIDType
import net.datastream.schemas.mp_fields.kt.NONCONFORMITYTYPEIDType
import net.datastream.schemas.mp_fields.kt.STANDARDENTITYIDType
import net.datastream.schemas.mp_fields.kt.STATUSType
import net.datastream.schemas.mp_fields.kt.USERDEFINEDCODEIDType
import net.datastream.schemas.mp_fields.kt.VERBType
import net.datastream.schemas.mp_functions.mp3397_001.kt.MP3397AddNonconformity001
import net.datastream.schemas.mp_functions.mp3442_001.kt.MP3442AddNonconformityObservation001

fun NonConformity.toAddNonconformityRequest(context: InforContext): MP3397AddNonconformity001 {
    val orgCode = context.organizationCode?.takeIf { it.isNotBlank() }
        ?: context.tenant?.takeIf { it.isNotBlank() }
        ?: ""
    return MP3397AddNonconformity001(
        nonconformity = Nonconformity(
            nonconformityid = STANDARDENTITYIDType(
                standardentitycode = code,
                organizationid = orgCode.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) },
                description = description.takeIf { it.isNotBlank() }
            ),
            equipmentid = EQUIPMENTIDType(equipmentcode = equipmentCode),
            status = STATUSType(statuscode = status.ifBlank { "O" }),
            nonconformityseverity = severity.takeIf { it.isNotBlank() }?.let {
                USERDEFINEDCODEIDType(userdefinedcode = it)
            },
            nonconformitytypeid = type.takeIf { it.isNotBlank() }?.let {
                // Canonical dsf:NONCONFORMITYTYPEID_Type requires ORGANIZATIONID.
                NONCONFORMITYTYPEIDType(
                    nonconformitytypecode = it,
                    organizationid = eamOrganizationId(orgCode.ifBlank { "*" })
                )
            }
        ),
        verb = VERBType.ADD,
        noun = NOUNType.NONCONFORMITY
    )
}

fun NcrObservation.toAddObservationRequest(context: InforContext): MP3442AddNonconformityObservation001 {
    val user = context.credentials?.username?.takeIf { it.isNotBlank() }
    return MP3442AddNonconformityObservation001(
        nonconformityObservation = NonconformityObservation(
            nonconformityobservationid = NONCONFORMITYOBSERVATIONIDType(
                observationpk = "0",
                nonconformitycode = ncrCode
            ),
            observationstatus = STATUSType(statuscode = status.ifBlank { "U" }),
            observationseverity = severity.takeIf { it.isNotBlank() }?.let {
                USERDEFINEDCODEIDType(userdefinedcode = it)
            },
            observationimportance = importance.takeIf { it.isNotBlank() }?.let {
                USERDEFINEDCODEIDType(userdefinedcode = it)
            },
            note = note.takeIf { it.isNotBlank() },
            recordedby = user?.let { EmployeeType(employeecode = it) }
        ),
        verb = VERBType.ADD,
        noun = NOUNType.NONCONFORMITY_OBSERVATION
    )
}

fun Map<String, String>.toNonConformityDomain(): NonConformity = NonConformity(
    code = this["nonconformity"] ?: this["nco_code"] ?: "UNKNOWN",
    description = this["description"] ?: this["nco_desc"] ?: "",
    equipmentCode = this["equipment"] ?: this["nco_object"] ?: "",
    severity = this["severity"] ?: this["nco_severity"] ?: "H",
    status = this["status"] ?: this["nco_status"] ?: "O",
    type = this["type"] ?: this["nco_type"] ?: "DEFECT"
)

fun Map<String, String>.toNcrObservationDomain(
    ncrCode: String,
    fallbackUser: String,
    idx: Int = 0
): NcrObservation = NcrObservation(
    id = this["observation"] ?: "${ncrCode}_OBS_${idx + 1}",
    ncrCode = ncrCode,
    observerCode = this["observer"] ?: this["reportedby"] ?: fallbackUser,
    observationDate = this["observationdate"] ?: "",
    note = this["note"] ?: this["description"] ?: "",
    importance = this["importance"] ?: "M",
    severity = this["severity"] ?: "M",
    status = this["status"] ?: "O"
)
