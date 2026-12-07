package com.example.kotlin_cern_light_offline_rewrite.network.adapters

import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.LaborBooking
import com.example.kotlin_cern_light_offline_rewrite.model.MeterReading
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamAmount
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamDateTime
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamOrganizationId
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamQuantity
import net.datastream.schemas.mp_entities.laborbooking_001.kt.LaborBooking as LaborBookingEntity
import net.datastream.schemas.mp_entities.meterreading_001.kt.MeterReading as MeterReadingEntity
import net.datastream.schemas.mp_fields.kt.ACTIVITYCODE
import net.datastream.schemas.mp_fields.kt.ACTIVITYID
import net.datastream.schemas.mp_fields.kt.EQUIPMENTIDType
import net.datastream.schemas.mp_fields.kt.EmployeeType
import net.datastream.schemas.mp_fields.kt.NOUNType
import net.datastream.schemas.mp_fields.kt.OCCUPATIONTYPEIDType
import net.datastream.schemas.mp_fields.kt.PERSONIDType
import net.datastream.schemas.mp_fields.kt.TRADEIDType
import net.datastream.schemas.mp_fields.kt.UOMIDType
import net.datastream.schemas.mp_fields.kt.VERBType
import net.datastream.schemas.mp_fields.kt.WOIDType
import net.datastream.schemas.mp_functions.mp0042_001.kt.MP0042AddLaborBooking001
import net.datastream.schemas.mp_functions.mp0044_001.kt.MP0044AddMeterReading001
import net.datastream.schemas.mp_functions.mp7037_001.kt.MP7037GetEmployee001

fun LaborBooking.toAddLaborBookingRequest(context: InforContext): MP0042AddLaborBooking001 {
    val dateWorkedVal = date.ifBlank { "2026-11-22" }
    return MP0042AddLaborBooking001(
        laborBooking = LaborBookingEntity(
            activityid = ACTIVITYID(
                workorderid = WOIDType(jobnum = workOrderCode),
                activitycode = ACTIVITYCODE(value = activityCode.toLongOrNull())
            ),
            tradeid = trade?.takeIf { it.isNotBlank() }?.let { TRADEIDType(tradecode = it) },
            dateworked = eamDateTime(dateWorkedVal),
            occupationtype = OCCUPATIONTYPEIDType(
                occupationtypecode = trade?.takeIf { it.isNotBlank() } ?: "NORMAL"
            ),
            employee = PERSONIDType(personcode = person),
            traderate = eamAmount((rate ?: 0.0).toString()),
            hoursworked = eamAmount(hours.toString())
        ),
        verb = VERBType.ADD,
        noun = NOUNType.LABOR_BOOKING
    )
}

fun MeterReading.toAddMeterReadingRequest(context: InforContext): MP0044AddMeterReading001 {
    val readingDateVal = date.ifBlank { "2026-11-22" }
    val orgCode = context.organizationCode?.takeIf { it.isNotBlank() }
        ?: context.tenant?.takeIf { it.isNotBlank() }
        ?: ""
    return MP0044AddMeterReading001(
        meterReading = MeterReadingEntity(
            targetequipmentid = EQUIPMENTIDType(
                equipmentcode = equipmentCode,
                organizationid = orgCode.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) }
            ),
            usageuomid = UOMIDType(uomcode = uom),
            readingdate = eamDateTime(readingDateVal),
            actualreading = eamQuantity(reading.toString())
        ),
        verb = VERBType.ADD,
        noun = NOUNType.METER_READING
    )
}

fun toGetEmployeeRequest(context: InforContext, employeeCode: String): MP7037GetEmployee001 {
    val orgCode = context.organizationCode?.takeIf { it.isNotBlank() }
        ?: context.tenant?.takeIf { it.isNotBlank() }
        ?: ""
    return MP7037GetEmployee001(
        employeeid = EmployeeType(
            employeecode = employeeCode,
            organizationid = orgCode.takeIf { it.isNotBlank() }?.let { eamOrganizationId(it) }
        ),
        verb = VERBType.GET,
        noun = NOUNType.EMPLOYEE
    )
}
