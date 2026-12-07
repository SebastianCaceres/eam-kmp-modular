package com.example.kotlin_cern_light_offline_rewrite.network.services

import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.model.LaborBooking
import com.example.kotlin_cern_light_offline_rewrite.model.MeterReading
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toAddLaborBookingRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toAddMeterReadingRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toGetEmployeeRequest
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamSoapTransport
import com.example.kotlin_cern_light_offline_rewrite.network.core.XmlNode

/**
 * Client for Labor Booking, Meter Readings, and Personnel/Employee operations:
 * - Labor Booking (MP0042_AddLaborBooking_001)
 * - Meter Readings (MP0044_AddMeterReading_001)
 * - Employee Master Data (MP7037_GetEmployee_001 & LVPERS)
 */
class ActivityLaborClient(
    val transport: EamSoapTransport,
    val gridEngine: GridEngineClient = GridEngineClient(transport)
) {
    suspend fun submitLabor(context: InforContext, booking: LaborBooking): Boolean {
        val req = booking.toAddLaborBookingRequest(context)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoapSuccess(soapAction = "MP0042_AddLaborBooking_001", xmlBody = envelope)
    }

    suspend fun submitLabor(booking: LaborBooking): Boolean =
        submitLabor(transport.currentContext(), booking)

    suspend fun submitMeterReading(context: InforContext, reading: MeterReading): Boolean {
        val req = reading.toAddMeterReadingRequest(context)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoapSuccess(soapAction = "MP0044_AddMeterReading_001", xmlBody = envelope)
    }

    suspend fun submitMeterReading(reading: MeterReading): Boolean =
        submitMeterReading(transport.currentContext(), reading)

    suspend fun fetchEmployees(
        context: InforContext,
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<Map<String, String>> {
        return gridEngine.fetchGenericGrid(
            gridName = "LVPERS",
            cursorPosition = cursorPosition,
            rowCount = rowCount,
            filters = filters,
            gridType = "LOV",
            userFunctionName = "WSJOBS"
        )
    }

    suspend fun fetchEmployees(
        cursorPosition: Int = 1,
        rowCount: Int = 100,
        filters: Map<String, String> = emptyMap()
    ): List<Map<String, String>> =
        fetchEmployees(transport.currentContext(), cursorPosition, rowCount, filters)

    suspend fun fetchEmployee(context: InforContext, employeeCode: String): Map<String, String>? {
        val req = toGetEmployeeRequest(context, employeeCode)
        val envelope = transport.buildSoapEnvelope(req)
        val xml = transport.postSoap(
            soapAction = "MP7037_GetEmployee_001",
            xmlBody = envelope
        ) ?: return null
        val root = XmlNode.parse(xml) ?: return null
        return buildMap {
            put("personcode", root.findText("PERSONCODE") ?: employeeCode)
            root.findText("DESCRIPTION")?.let { put("description", it) }
            root.findText("TRADECODE")?.let { put("trade", it) }
            root.findText("DEPARTMENTCODE")?.let { put("department", it) }
            root.findText("USERCODE")?.let { put("usercode", it) }
        }
    }

    suspend fun fetchEmployee(employeeCode: String): Map<String, String>? =
        fetchEmployee(transport.currentContext(), employeeCode)
}
