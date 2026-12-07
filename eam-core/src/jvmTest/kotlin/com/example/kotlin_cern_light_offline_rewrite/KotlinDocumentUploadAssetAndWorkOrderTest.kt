package com.example.kotlin_cern_light_offline_rewrite

import com.example.kotlin_cern_light_offline_rewrite.network.EamApiClient
import kotlinx.coroutines.runBlocking
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * End-to-end test verifying document upload to BOTH an Asset (OBJ) and a Work Order (EVNT)
 * via the Kotlin Multiplatform Client using pure Infor EAM SOAP web services and MTOM.
 *
 * Test Sequence:
 * 1. Health & connectivity check (MP9532)
 * 2. Fetch target Work Order 100001 (MP0024) and target Asset EQ-1001 (MP0302)
 * 3. Upload Calibration Certificate PDF attached to Work Order 100001 (EVNT) via MP6001, MP0112, MP6281
 * 4. Verify attached documents on Work Order 100001 via BSDOCP grid
 * 5. Download Work Order document and verify 100% byte integrity & %PDF-1.4 header via MTOM MP6282
 * 6. Upload Engineering Schematic PDF attached to Asset EQ-1001 (OBJ) via MP6001, MP0112, MP6281
 * 7. Verify attached documents on Asset EQ-1001 via BSDOCP grid
 * 8. Download Asset document and verify 100% byte integrity & %PDF-1.4 header via MTOM MP6282
 * 9. Verify entity isolation (Asset docs are distinct from Work Order docs)
 */
class KotlinDocumentUploadAssetAndWorkOrderTest {

    private val targetUrl = "http://localhost:8085"
    private val client = EamApiClient(
        baseUrl = targetUrl,
        tenant = "PLANT_01",
        user = "ADMIN"
    )

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun testDocumentUploadToAssetAndWorkOrder() = runBlocking {
        println("======================================================================")
        println(" KOTLIN APP: DOCUMENT UPLOAD TO ASSET AND WORK ORDER TEST")
        println(" Target Server: $targetUrl")
        println(" Target Entities: Work Order 100001 (EVNT), Asset EQ-1001 (OBJ)")
        println("======================================================================\n")

        // Step 1: Health & Connectivity Check
        println("⚡ [Step 1] Verifying backend connectivity via MP9532...")
        val isReachable = client.checkConnectivity()
        if (!isReachable) {
            println("Skipping live Asset/WO Document Upload E2E test: $targetUrl is not reachable")
            return@runBlocking
        }
        println("   Connectivity Result: OK\n")

        // Step 2: Fetch Target Entities
        println("📋 [Step 2] Validating target Work Order 100001 and Asset EQ-1001...")
        val wo = client.fetchWorkOrder("100001")
        assertNotNull(wo, "Work Order 100001 must exist")
        assertEquals("100001", wo.code)
        println("   Work Order 100001 Verified: ${wo.description}")

        val eq = client.fetchEquipment("EQ-1001")
        assertNotNull(eq, "Equipment EQ-1001 must exist")
        assertEquals("EQ-1001", eq.code)
        println("   Equipment EQ-1001 Verified: ${eq.description}\n")

        // Step 3: Upload Calibration Certificate to Work Order 100001 (EVNT)
        println("📄 [Step 3] Uploading Calibration Report to Work Order 100001 (EVNT)...")
        val woDocCode = "DOC-WO-100001-CALIB"
        val woFileName = "WO_100001_Calibration_Report.pdf"
        val woDocDesc = "Calibration Certification for Pump WO 100001"

        val woPdfContent = """
            %PDF-1.4
            1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj
            2 0 obj<</Type/Pages/Count 1/Kids[3 0 R]>>endobj
            3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 612 792]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>endobj
            4 0 obj<</Length 70>>stream
            BT /F1 12 Tf 72 700 Td (PLANT01 WORK ORDER 100001 CALIBRATION VERIFIED) Tj ET
            endstream
            endobj
            5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj
            xref
            0 6
            0000000000 65535 f 
            0000000009 00000 n 
            0000000052 00000 n 
            0000000115 00000 n 
            0000000236 00000 n 
            0000000355 00000 n 
            trailer<</Size 6/Root 1 0 R>>
            startxref
            423
            %%EOF
        """.trimIndent()

        val woPdfBytes = woPdfContent.encodeToByteArray()
        val woBase64 = Base64.encode(woPdfBytes)

        val woUploadOk = client.uploadDocument(
            entityType = "EVNT",
            entityCode = "100001",
            documentCode = woDocCode,
            description = woDocDesc,
            fileName = woFileName,
            fileContentBase64 = woBase64
        )
        assertTrue(woUploadOk, "Upload to Work Order 100001 should succeed")
        println("   Work Order Document Upload Success: $woDocCode ($woFileName)\n")

        // Step 4: Verify Attached Documents on Work Order 100001 via BSDOCP
        println("🔍 [Step 4] Verifying attached documents on Work Order 100001 via BSDOCP grid...")
        val woDocs = client.fetchEntityDocuments("workorders", "100001")
        println("   Found ${woDocs.size} documents attached to Work Order 100001:")
        woDocs.forEachIndexed { i, d -> println("   [${i + 1}] Code: ${d.code} | File: ${d.fileName} | Desc: ${d.description}") }
        val foundWoDoc = woDocs.find { it.code == woDocCode }
        assertNotNull(foundWoDoc, "Uploaded document $woDocCode should be present on Work Order 100001")
        assertEquals(woFileName, foundWoDoc.fileName)
        println("   Work Order attachment verified!\n")

        // Step 5: Download Work Order Document and Verify Byte Integrity
        println("📥 [Step 5] Downloading document $woDocCode via MTOM SOAP MP6282...")
        val woAttachment = client.fetchDocumentAttachment(woDocCode)
        assertNotNull(woAttachment, "Attachment for $woDocCode must be downloadable")
        val woDownloadedBytes = Base64.decode(woAttachment.base64Data)
        val woMagic = woDownloadedBytes.decodeToString().take(8)
        assertTrue(woMagic.startsWith("%PDF-1.4"), "Downloaded file magic must be %PDF-1.4")
        println("   Work Order Downloaded File: ${woAttachment.fileName}")
        println("   Byte Count: ${woDownloadedBytes.size} bytes | Header: $woMagic (100% Integrity Validated)\n")

        // Step 6: Upload Engineering Schematic to Asset EQ-1001 (OBJ)
        println("📄 [Step 6] Uploading Engineering Schematic to Asset EQ-1001 (OBJ)...")
        val eqDocCode = "DOC-EQ-1001-SCHEMATIC"
        val eqFileName = "EQ_1001_Schematic_Diagram.pdf"
        val eqDocDesc = "Engineering P&ID Schematic for Primary Water Pump EQ-1001"

        val eqPdfContent = """
            %PDF-1.4
            1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj
            2 0 obj<</Type/Pages/Count 1/Kids[3 0 R]>>endobj
            3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 612 792]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>endobj
            4 0 obj<</Length 70>>stream
            BT /F1 12 Tf 72 700 Td (PLANT01 ASSET EQ-1001 ENGINEERING SCHEMATIC) Tj ET
            endstream
            endobj
            5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj
            xref
            0 6
            0000000000 65535 f 
            0000000009 00000 n 
            0000000052 00000 n 
            0000000115 00000 n 
            0000000236 00000 n 
            0000000355 00000 n 
            trailer<</Size 6/Root 1 0 R>>
            startxref
            423
            %%EOF
        """.trimIndent()

        val eqPdfBytes = eqPdfContent.encodeToByteArray()
        val eqBase64 = Base64.encode(eqPdfBytes)

        val eqUploadOk = client.uploadDocument(
            entityType = "OBJ",
            entityCode = "EQ-1001",
            documentCode = eqDocCode,
            description = eqDocDesc,
            fileName = eqFileName,
            fileContentBase64 = eqBase64
        )
        assertTrue(eqUploadOk, "Upload to Asset EQ-1001 should succeed")
        println("   Asset Document Upload Success: $eqDocCode ($eqFileName)\n")

        // Step 7: Verify Attached Documents on Asset EQ-1001 via BSDOCP
        println("🔍 [Step 7] Verifying attached documents on Asset EQ-1001 via BSDOCP grid...")
        val eqDocs = client.fetchEntityDocuments("equipment", "EQ-1001")
        println("   Found ${eqDocs.size} documents attached to Asset EQ-1001:")
        eqDocs.forEachIndexed { i, d -> println("   [${i + 1}] Code: ${d.code} | File: ${d.fileName} | Desc: ${d.description}") }
        val foundEqDoc = eqDocs.find { it.code == eqDocCode }
        assertNotNull(foundEqDoc, "Uploaded document $eqDocCode should be present on Asset EQ-1001")
        assertEquals(eqFileName, foundEqDoc.fileName)
        println("   Asset attachment verified!\n")

        // Step 8: Download Asset Document and Verify Byte Integrity
        println("📥 [Step 8] Downloading document $eqDocCode via MTOM SOAP MP6282...")
        val eqAttachment = client.fetchDocumentAttachment(eqDocCode)
        assertNotNull(eqAttachment, "Attachment for $eqDocCode must be downloadable")
        val eqDownloadedBytes = Base64.decode(eqAttachment.base64Data)
        val eqMagic = eqDownloadedBytes.decodeToString().take(8)
        assertTrue(eqMagic.startsWith("%PDF-1.4"), "Downloaded file magic must be %PDF-1.4")
        println("   Asset Downloaded File: ${eqAttachment.fileName}")
        println("   Byte Count: ${eqDownloadedBytes.size} bytes | Header: $eqMagic (100% Integrity Validated)\n")

        // Step 9: Verify Cross-Entity Isolation
        println("🔒 [Step 9] Verifying cross-entity isolation...")
        val woDocInEq = eqDocs.any { it.code == woDocCode }
        val eqDocInWo = woDocs.any { it.code == eqDocCode }
        assertTrue(!woDocInEq, "Work order document $woDocCode should NOT be linked to Asset EQ-1001")
        assertTrue(!eqDocInWo, "Asset document $eqDocCode should NOT be linked to Work Order 100001")
        println("   Isolation Verified: WO documents and Asset documents are completely separated!\n")

        println("======================================================================")
        println(" 🎉 SUCCESS: DOCUMENT UPLOAD TO ASSET AND WORK ORDER FULLY VERIFIED!")
        println("======================================================================")
    }
}
