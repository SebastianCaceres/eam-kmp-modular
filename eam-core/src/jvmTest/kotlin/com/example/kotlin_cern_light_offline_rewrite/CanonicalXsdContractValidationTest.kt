package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.network.xml.EamSoapBodyXml
import com.example.kotlin_cern_light_offline_rewrite.network.xml.EamSoapEnvelope
import com.example.kotlin_cern_light_offline_rewrite.network.xml.EamSoapHeaderXml
import com.example.kotlin_cern_light_offline_rewrite.network.xml.eamXml
import net.datastream.schemas.mp_entities.workorderactivitychecklist_001.kt.WorkOrderActivityCheckList
import net.datastream.schemas.mp_entities.assetequipment_001.kt.AssetEquipment
import net.datastream.schemas.mp_entities.location_001.kt.Location
import net.datastream.schemas.mp_entities.positionequipment_001.kt.PositionEquipment
import net.datastream.schemas.mp_entities.workorder_001.kt.WorkOrder
import net.datastream.schemas.mp_fields.kt.ACTIVITYCODE
import net.datastream.schemas.mp_fields.kt.ACTIVITYID
import net.datastream.schemas.mp_fields.kt.CATEGORYID
import net.datastream.schemas.mp_fields.kt.CLASSIDType
import net.datastream.schemas.mp_fields.kt.DEPARTMENTIDType
import net.datastream.schemas.mp_fields.kt.EQUIPMENTIDType
import net.datastream.schemas.mp_fields.kt.FINDINGIDType
import net.datastream.schemas.mp_fields.kt.LOCATIONIDType
import net.datastream.schemas.mp_fields.kt.ORGANIZATIONIDType
import net.datastream.schemas.mp_fields.kt.STATUSType
import net.datastream.schemas.mp_fields.kt.TYPEType
import net.datastream.schemas.mp_fields.kt.WOIDType
import net.datastream.schemas.mp_functions.gridrequest.kt.GRID
import net.datastream.schemas.mp_functions.gridrequest.kt.GRIDTYPE
import net.datastream.schemas.mp_functions.gridrequest.kt.GRIDTYPEType
import net.datastream.schemas.mp_functions.mp0025_001.kt.MP0025SyncWorkOrder001
import net.datastream.schemas.mp_functions.mp0118_getgridheaderdata_001.kt.FUNCTIONREQUESTINFO
import net.datastream.schemas.mp_functions.mp0118_getgridheaderdata_001.kt.FUNCTIONREQUESTTYPE
import net.datastream.schemas.mp_functions.mp0118_getgridheaderdata_001.kt.MP0118GetGridHeaderData001
import net.datastream.schemas.mp_functions.mp0303_001.kt.MP0303SyncAssetEquipment001
import net.datastream.schemas.mp_functions.mp0308_001.kt.MP0308SyncPositionEquipment001
import net.datastream.schemas.mp_functions.mp0319_001.kt.MP0319SyncLocation001
import net.datastream.schemas.mp_functions.mp0324_001.kt.MP0324GetEquipmentCategory001
import net.datastream.schemas.mp_functions.mp7913_001.kt.MP7913SyncWorkOrderActivityCheckList001
import org.xml.sax.InputSource
import java.io.File
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.transform.sax.SAXSource
import javax.xml.validation.SchemaFactory
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Validates that xmlutil serialization of the GENERATED Infor EAM / Datastream classes
 * produces canonical XML that strictly conforms to the official XSD specifications.
 */
class CanonicalXsdContractValidationTest {

    private val xsdRoots = listOf(
        "../reverseEng/inforEAMwsGen_Reduced/schemas",
        "../../reverseEng/inforEAMwsGen_Reduced/schemas",
        "reverseEng/inforEAMwsGen_Reduced/schemas"
    )

    private fun resolveXsd(relative: String): File =
        xsdRoots.map { File("$it/$relative") }.firstOrNull { it.exists() }
            ?: File("../reverseEng/inforEAMwsGen_Reduced/schemas/$relative")

    private fun envelopeBodyXml(payload: Any, payloadSerializer: kotlinx.serialization.KSerializer<*>, header: EamSoapHeaderXml? = null): String {
        val envelope = EamSoapEnvelope(
            header = header,
            body = EamSoapBodyXml(payload)
        )
        @Suppress("UNCHECKED_CAST")
        val envSerializer = EamSoapEnvelope.serializer(payloadSerializer) as kotlinx.serialization.KSerializer<EamSoapEnvelope<Any>>
        val xml = eamXml.encodeToString(envSerializer, envelope)
        val start = xml.indexOf("<soapenv:Body>")
        val end = xml.lastIndexOf("</soapenv:Body>")
        // Strip the envelope and one soapenv:Body wrapper level, keeping the payload element.
        val body = xml.substring(start + "<soapenv:Body>".length, end).trim()
        // The first child element is the payload function element.
        val payloadStart = body.indexOf('<')
        return body.substring(payloadStart)
    }

    private fun validateAgainstXsd(xml: String, xsdFile: File) {
        val schemaFactory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
        val schema = schemaFactory.newSchema(xsdFile)
        val validator = schema.newValidator()
        validator.validate(SAXSource(InputSource(StringReader(xml))))
    }

    @Test
    fun testXmlUtilGeneratesValidSyncWorkOrderXml() {
        val workOrder = WorkOrder(
            recordid = 42L,
            workorderid = WOIDType(
                jobnum = "WO-10099",
                organizationid = ORGANIZATIONIDType(organizationcode = "PLANT_01"),
                description = "Overhaul Cryogenic Valve"
            ),
            status = STATUSType(statuscode = "R"),
            equipmentid = EQUIPMENTIDType(equipmentcode = "CRYO-VALVE-01"),
            type = TYPEType(typecode = "PREV"),
            departmentid = DEPARTMENTIDType(departmentcode = "MAINTENANCE"),
            classid = CLASSIDType(classcode = "VALVES"),
            fixed = "V"
        )

        val syncReq = MP0025SyncWorkOrder001(
            confirmadddeletechecklist = "confirmed",
            confirmincompletechecklist = "confirmed",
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

        assertTrue(xml.contains("<soapenv:Envelope"), "Must contain soapenv:Envelope")
        assertTrue(xml.contains("""xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/""""), "Must contain soapenv namespace")
        assertTrue(xml.contains("http://schemas.datastream.net/MP_functions/MP0025_001"), "Must contain MP0025 function namespace")
        assertTrue(xml.contains("http://schemas.datastream.net/MP_entities/WorkOrder_001"), "Must contain WorkOrder entity namespace")
        assertTrue(xml.contains("http://schemas.datastream.net/MP_fields"), "Must contain MP_fields namespace")
        assertTrue(xml.contains("""recordid="42""""), "Must contain recordid attribute")
        assertTrue(xml.contains("WO-10099</JOBNUM>"), "Must contain JOBNUM")
        assertTrue(xml.contains("PLANT_01</ORGANIZATIONCODE>"), "Must contain ORGANIZATIONCODE")
        assertTrue(xml.contains("R</STATUSCODE>"), "Must contain STATUS code")
        assertTrue(xml.contains("MAINTENANCE</DEPARTMENTCODE>"), "Must contain DEPARTMENTCODE")
        assertTrue(xml.contains(">V</FIXED>"), "Must contain FIXED")
    }

    @Test
    fun testW3cSchemaFactoryValidationAgainstOfficialXsd() {
        val xsdFile = resolveXsd("Work/MP0025_SyncWorkOrder_001.xsd")
        if (!xsdFile.exists()) {
            println("Skipping W3C disk XSD test: $xsdFile not found")
            return
        }

        val workOrder = WorkOrder(
            recordid = 101L,
            workorderid = WOIDType(
                jobnum = "WO-2001",
                organizationid = ORGANIZATIONIDType(organizationcode = "PLANT_01"),
                description = "Annual Compressor Maintenance"
            ),
            status = STATUSType(statuscode = "R"),
            equipmentid = EQUIPMENTIDType(equipmentcode = "COMP-01"),
            type = TYPEType(typecode = "PREV"),
            departmentid = DEPARTMENTIDType(departmentcode = "MECH"),
            fixed = "V"
        )
        val payloadXml = envelopeBodyXml(
            MP0025SyncWorkOrder001(workOrder = workOrder),
            MP0025SyncWorkOrder001.serializer()
        )

        validateAgainstXsd(payloadXml, xsdFile)
        println("✓ Generated-type MP0025 payload successfully passed official Infor EAM W3C XSD schema validation!")
    }

    @Test
    fun testAssetEquipmentXmlUtilSerialization() {
        val asset = AssetEquipment(
            recordid = 55L,
            assetid = EQUIPMENTIDType(
                equipmentcode = "ASSET-100",
                description = "Cryo Pump Primary",
                organizationid = ORGANIZATIONIDType(organizationcode = "PLANT_01")
            ),
            type = TYPEType(typecode = "A"),
            status = STATUSType(statuscode = "I"),
            departmentid = DEPARTMENTIDType(departmentcode = "MAINTENANCE"),
            classid = CLASSIDType(classcode = "PUMP"),
            categoryid = CATEGORYID(categorycode = "ROT")
        )

        val syncReq = MP0303SyncAssetEquipment001(assetEquipment = asset)
        val envelope = EamSoapEnvelope(
            header = EamSoapHeaderXml(organization = "PLANT_01", tenant = "DEFAULT"),
            body = EamSoapBodyXml(syncReq)
        )

        val xml = eamXml.encodeToString(EamSoapEnvelope.serializer(MP0303SyncAssetEquipment001.serializer()), envelope)

        assertTrue(xml.contains("MP0303_SyncAssetEquipment_001"), "Must contain MP0303 function tag")
        assertTrue(xml.contains("http://schemas.datastream.net/MP_entities/AssetEquipment_001"), "Must contain AssetEquipment namespace")
        assertTrue(xml.contains("""recordid="55""""), "Must contain recordid")
        assertTrue(xml.contains("ASSET-100</EQUIPMENTCODE>"), "Must contain EQUIPMENTCODE")
        assertTrue(xml.contains("I</STATUSCODE>"), "Must contain STATUSCODE")
        assertTrue(xml.contains("MAINTENANCE</DEPARTMENTCODE>"), "Must contain DEPARTMENTCODE")
    }

    @Test
    fun testPositionEquipmentXmlUtilSerialization() {
        val pos = PositionEquipment(
            recordid = 66L,
            positionid = EQUIPMENTIDType(
                equipmentcode = "POS-SECTOR-4",
                description = "Pump Station Position 4",
                organizationid = ORGANIZATIONIDType(organizationcode = "PLANT_01")
            ),
            type = TYPEType(typecode = "P"),
            status = STATUSType(statuscode = "I"),
            departmentid = DEPARTMENTIDType(departmentcode = "ELECTRICAL"),
            classid = CLASSIDType(classcode = "SECTOR")
        )

        val syncReq = MP0308SyncPositionEquipment001(positionEquipment = pos)
        val envelope = EamSoapEnvelope(
            header = EamSoapHeaderXml(organization = "PLANT_01", tenant = "DEFAULT"),
            body = EamSoapBodyXml(syncReq)
        )

        val xml = eamXml.encodeToString(EamSoapEnvelope.serializer(MP0308SyncPositionEquipment001.serializer()), envelope)

        assertTrue(xml.contains("MP0308_SyncPositionEquipment_001"), "Must contain MP0308 function tag")
        assertTrue(xml.contains("""recordid="66""""), "Must contain recordid")
        assertTrue(xml.contains("POS-SECTOR-4</EQUIPMENTCODE>"), "Must contain EQUIPMENTCODE")
        assertTrue(xml.contains("I</STATUSCODE>"), "Must contain STATUSCODE")
        assertTrue(xml.contains("ELECTRICAL</DEPARTMENTCODE>"), "Must contain DEPARTMENTCODE")
    }

    @Test
    fun testLocationXmlUtilSerialization() {
        val loc = Location(
            recordid = 77L,
            locationid = LOCATIONIDType(
                locationcode = "LOC-BLDG-4",
                description = "Utility Building Sector 4",
                organizationid = ORGANIZATIONIDType(organizationcode = "PLANT_01")
            ),
            departmentid = DEPARTMENTIDType(departmentcode = "CIVIL")
        )

        val syncReq = MP0319SyncLocation001(location = loc)
        val envelope = EamSoapEnvelope(
            header = EamSoapHeaderXml(organization = "PLANT_01", tenant = "DEFAULT"),
            body = EamSoapBodyXml(syncReq)
        )

        val xml = eamXml.encodeToString(EamSoapEnvelope.serializer(MP0319SyncLocation001.serializer()), envelope)

        assertTrue(xml.contains("MP0319_SyncLocation_001"), "Must contain MP0319 function tag")
        assertTrue(xml.contains("""recordid="77""""), "Must contain recordid")
        assertTrue(xml.contains("LOC-BLDG-4</LOCATIONCODE>"), "Must contain LOCATIONCODE")
        assertTrue(xml.contains("CIVIL</DEPARTMENTCODE>"), "Must contain DEPARTMENTCODE")
    }

    @Test
    fun testChecklistXmlUtilSerialization() {
        val ack = WorkOrderActivityCheckList(
            checklistcode = "1",
            activityid = ACTIVITYID(
                workorderid = WOIDType(
                    jobnum = "WO-10099",
                    organizationid = ORGANIZATIONIDType(organizationcode = "PLANT_01")
                ),
                activitycode = ACTIVITYCODE(value = 10L)
            ),
            sequence = 1L,
            completed = "+",
            findingid = FINDINGIDType(findingcode = "PASSED"),
            resultvalue = null
        )

        val syncReq = MP7913SyncWorkOrderActivityCheckList001(workOrderActivityCheckList = ack)
        val envelope = EamSoapEnvelope(
            header = EamSoapHeaderXml(organization = "PLANT_01", tenant = "DEFAULT"),
            body = EamSoapBodyXml(syncReq)
        )

        val xml = eamXml.encodeToString(EamSoapEnvelope.serializer(MP7913SyncWorkOrderActivityCheckList001.serializer()), envelope)

        assertTrue(xml.contains("MP7913_SyncWorkOrderActivityCheckList_001"), "Must contain MP7913 function tag")
        assertTrue(xml.contains("1</CHECKLISTCODE>"), "Must contain CHECKLISTCODE")
        assertTrue(xml.contains("WO-10099</JOBNUM>"), "Must contain JOBNUM")
        assertTrue(xml.contains("10</ACTIVITYCODE>"), "Must contain ACTIVITYCODE")
        assertTrue(xml.contains("+</COMPLETED>"), "Must contain COMPLETED")
        assertTrue(xml.contains("PASSED</FINDINGCODE>"), "Must contain FINDINGCODE")
    }

    @Test
    fun testGridRequestXmlUtilSerialization() {
        // MP0118 grid request with column filters and LOV parameters — the canonical
        // element names MADDON_FILTER / LOV_PARAMETERS / LOV_PARAMETER are validated
        // against the official GridRequest2.xsd below.
        val payload = MP0118GetGridHeaderData001(
            functionrequestinfo = FUNCTIONREQUESTINFO(
                grid = GRID(
                    gridname = "WSJOBS",
                    userfunctionname = "WSJOBS",
                    numberofrowsfirstreturned = "100",
                    cursorposition = "1",
                    terseresponse = "true",
                    localizeresult = "false"
                ),
                multiaddonfilters = net.datastream.schemas.mp_functions.gridrequest.kt.MULTIADDONFILTERS(
                    maddonfilter = listOf(
                        net.datastream.schemas.mp_functions.gridrequest.kt.MULTIADDONFILTERS_MADDONFILTER(
                            aliasname = "workordernum",
                            operator = "CONTAINS",
                            value = "WO-",
                            seqnum = "0",
                            joiner = net.datastream.schemas.mp_functions.gridrequest.kt.ANDOR.AND
                        )
                    )
                ),
                gridtype = GRIDTYPE(type = GRIDTYPEType.LIST),
                requesttype = FUNCTIONREQUESTTYPE.LIST_HEAD_DATA_STORED
            )
        )

        val xml = eamXml.encodeToString(MP0118GetGridHeaderData001.serializer(), payload)
        println("=== Generated MP0118 grid request XML ===")
        println(xml)

        assertTrue(xml.contains("<MP0118_GetGridHeaderData_001"), "Must contain MP0118 function tag")
        assertTrue(xml.contains("""GRID_NAME="WSJOBS""""), "Must contain GRID_NAME attribute")
        assertTrue(xml.contains("""REQUEST_TYPE="LIST.HEAD_DATA.STORED""""), "Must contain REQUEST_TYPE attribute")
        // Canonical element names from GridRequest2.xsd:
        assertTrue(xml.contains("<MADDON_FILTER"), "Must contain canonical MADDON_FILTER element")
        assertTrue(xml.contains("<GRID_TYPE"), "Must contain GRID_TYPE element")

        val xsdFile = resolveXsd("Grid/MP0118_GetGridHeaderData_001.xsd")
        if (xsdFile.exists()) {
            validateAgainstXsd(xml, xsdFile)
            println("✓ Generated-type MP0118 request passed official XSD validation!")
        } else {
            println("Skipping MP0118 XSD validation: $xsdFile not found")
        }
    }

    @Test
    fun testEquipmentCategoryCanonicalRequest() {
        // Canonical MP0324 requires dsf:CATEGORYID.
        val payload = MP0324GetEquipmentCategory001(categoryid = CATEGORYID(categorycode = "*"))
        val xml = eamXml.encodeToString(MP0324GetEquipmentCategory001.serializer(), payload)
        println("=== Generated MP0324 request XML ===")
        println(xml)
        assertTrue(xml.contains("<CATEGORYID "), "Must contain CATEGORYID element")
        assertTrue(xml.contains("*</CATEGORYCODE>"), "Must contain CATEGORYCODE")
    }
}
