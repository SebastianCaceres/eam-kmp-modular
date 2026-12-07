package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.network.xml.EamSoapBodyXml
import com.example.kotlin_cern_light_offline_rewrite.network.xml.EamSoapEnvelope
import com.example.kotlin_cern_light_offline_rewrite.network.xml.EamSoapHeaderXml
import com.example.kotlin_cern_light_offline_rewrite.network.xml.createSoapEnvelopeXml
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamXml
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import net.datastream.schemas.mp_entities.workorder_001.kt.WorkOrder
import net.datastream.schemas.mp_fields.kt.CLASSIDType
import net.datastream.schemas.mp_fields.kt.DEPARTMENTIDType
import net.datastream.schemas.mp_fields.kt.EQUIPMENTIDType
import net.datastream.schemas.mp_fields.kt.ORGANIZATIONIDType
import net.datastream.schemas.mp_fields.kt.STATUSType
import net.datastream.schemas.mp_fields.kt.TYPEType
import net.datastream.schemas.mp_fields.kt.WOIDType
import net.datastream.schemas.mp_functions.mp0024_001.kt.MP0024GetWorkOrder001
import net.datastream.schemas.mp_functions.mp0025_001.kt.MP0025SyncWorkOrder001
import net.datastream.schemas.mp_functions.mp6001_001.kt.MP6001AddDocument001
import net.datastream.schemas.mp_entities.document_001.kt.Document
import net.datastream.schemas.mp_fields.kt.DOCUMENTIDType

class XmlUtilContractTest {

    @Test
    fun testSerializeSyncWorkOrderWithXmlUtil() {
        val workOrder = WorkOrder(
            recordid = 101L,
            workorderid = WOIDType(
                jobnum = "WO-2001",
                organizationid = ORGANIZATIONIDType(organizationcode = "PLANT_01"),
                description = "Annual Cryo Compressor Maintenance"
            ),
            status = STATUSType(statuscode = "R"),
            equipmentid = EQUIPMENTIDType(equipmentcode = "COMP-01"),
            type = TYPEType(typecode = "PREV"),
            departmentid = DEPARTMENTIDType(departmentcode = "MAINTENANCE"),
            classid = CLASSIDType(classcode = "COMP"),
            fixed = "V"
        )

        val syncReq = MP0025SyncWorkOrder001(
            workOrder = workOrder
        )

        val envelope = EamSoapEnvelope(
            header = EamSoapHeaderXml(
                organization = "PLANT_01",
                tenant = "DEFAULT",
                sessionScenario = "terminate"
            ),
            body = EamSoapBodyXml(syncReq)
        )

        val xml = eamXml.encodeToString(EamSoapEnvelope.serializer(MP0025SyncWorkOrder001.serializer()), envelope)
        println("=== Generated XML with xmlutil ===")
        println(xml)

        assertTrue(xml.contains("""<soapenv:Envelope"""), "Must have soapenv:Envelope")
        assertTrue(xml.contains("""xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/""""), "Must declare soapenv namespace")
        assertTrue(xml.contains("PLANT_01</hdr:Organization>"), "Must have header organization")
        assertTrue(xml.contains("""recordid="101""""), "Must have recordid attribute")
        assertTrue(xml.contains("<MP0025_SyncWorkOrder_001"), "Must contain MP0025 function tag")
        assertTrue(xml.contains("http://schemas.datastream.net/MP_functions/MP0025_001"), "Must contain MP0025 function namespace")
        assertTrue(xml.contains("WO-2001</JOBNUM>"), "Must have JOBNUM")
        assertTrue(xml.contains("<STATUSCODE>R</STATUSCODE>"), "Must have STATUS code")
        assertTrue(xml.contains("MAINTENANCE</DEPARTMENTCODE>"), "Must have DEPARTMENTCODE")
        assertTrue(xml.contains(">V</FIXED>"), "Must have FIXED")
    }

    @Test
    fun testSerializeDocumentWithXmlUtil() {
        val docReq = MP6001AddDocument001(
            document = Document(
                recordid = 42L,
                documentid = DOCUMENTIDType(documentcode = "DOC-TECH-01", description = "Safety Manual"),
                file = "safety_manual.pdf",
                filetype = "application/pdf",
                documenttype = TYPEType(typecode = "DOC")
            )
        )
        val envelope = EamSoapEnvelope(
            body = EamSoapBodyXml(docReq)
        )
        val xml = eamXml.encodeToString(EamSoapEnvelope.serializer(MP6001AddDocument001.serializer()), envelope)
        println("=== Generated Document XML ===")
        println(xml)

        assertTrue(xml.contains("MP6001_AddDocument_001"), "Must contain MP6001 function tag")
        assertTrue(xml.contains("http://schemas.datastream.net/MP_functions/MP6001_001"), "Must contain MP6001 function namespace")
        assertTrue(xml.contains("DOC-TECH-01</DOCUMENTCODE>"), "Must contain DOCUMENTCODE")
        assertTrue(xml.contains("safety_manual.pdf</FILE>"), "Must contain FILE")
        assertTrue(xml.contains("""recordid="42""""), "Must contain recordid attribute")
    }

    @Test
    fun testDeserializeWorkOrderWithXmlUtil() {
        val incomingXml = """
            <dse:WorkOrder xmlns:dse="http://schemas.datastream.net/MP_entities/WorkOrder_001"
                           xmlns:dsf="http://schemas.datastream.net/MP_fields"
                           recordid="999">
                <dsf:WORKORDERID>
                    <dsf:JOBNUM>WO-999</dsf:JOBNUM>
                    <dsf:DESCRIPTION>Emergency Pump Repair</dsf:DESCRIPTION>
                </dsf:WORKORDERID>
                <dsf:STATUS>
                    <dsf:STATUSCODE>R</dsf:STATUSCODE>
                </dsf:STATUS>
                <dsf:DEPARTMENTID>
                    <dsf:DEPARTMENTCODE>MECH</dsf:DEPARTMENTCODE>
                </dsf:DEPARTMENTID>
                <dsf:FIXED>V</dsf:FIXED>
            </dse:WorkOrder>
        """.trimIndent()

        val parsed = eamXml.decodeFromString(WorkOrder.serializer(), incomingXml)

        assertEquals(999L, parsed.recordid)
        assertEquals("WO-999", parsed.workorderid.jobnum)
        assertEquals("Emergency Pump Repair", parsed.workorderid.description)
        assertEquals("R", parsed.status.statuscode)
        assertEquals("MECH", parsed.departmentid.departmentcode)
        assertEquals("V", parsed.fixed)
    }

    @Test
    fun testCreateSoapEnvelopeXmlHelper() {
        val req = MP0024GetWorkOrder001(
            workorderid = WOIDType(jobnum = "WO-777", description = "Test WO")
        )
        val xml = createSoapEnvelopeXml(
            content = req,
            header = EamSoapHeaderXml(organization = "TEST_ORG", sessionScenario = "preserve")
        )
        assertTrue(xml.contains("<soapenv:Envelope"), "Should generate envelope")
        assertTrue(xml.contains("TEST_ORG</hdr:Organization>"), "Should have header org")
        assertTrue(xml.contains("WO-777</JOBNUM>"), "Should have JOBNUM")
        assertTrue(xml.contains("MP0024_GetWorkOrder_001"), "Should have MP0024 function tag")
    }
}
