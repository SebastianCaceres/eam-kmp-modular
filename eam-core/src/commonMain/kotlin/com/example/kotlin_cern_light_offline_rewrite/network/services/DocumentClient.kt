package com.example.kotlin_cern_light_offline_rewrite.network.services

import com.example.kotlin_cern_light_offline_rewrite.model.EamDocument
import com.example.kotlin_cern_light_offline_rewrite.model.EamDocumentAttachment
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toAddDocumentAssociationRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toAddDocumentRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toDownloadAttachmentRequest
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toEamDocumentDomain
import com.example.kotlin_cern_light_offline_rewrite.network.adapters.toUploadAttachmentRequest
import com.example.kotlin_cern_light_offline_rewrite.network.core.EamSoapTransport
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 100% Pure Infor EAM / Datastream SOAP Web Services Document & MTOM Client (/axis/services/EWSConnector).
 * Zero dependency on external REST middleware.
 *
 * Supported Operations:
 * - [MP6001_AddDocument_001]: Creates document metadata definition (R5DOCUMENTS)
 * - [MP0112_AddDocumentAssociation_001]: Links document to entity (R5DOCENTITIES)
 * - [MP6281_UploadAttachment_001]: Uploads binary file using MTOM multipart/related
 * - [MP6282_DownloadAttachment_001]: Downloads binary file via MTOM multipart/related stream
 * - [MP0118_GetGridHeaderData_001]: Queries attached documents via official DataSpy grid BSDOCP
 */
@OptIn(ExperimentalEncodingApi::class)
class DocumentClient(
    val transport: EamSoapTransport,
    val gridEngine: GridEngineClient = GridEngineClient(transport)
) {

    /**
     * Creates document metadata record via MP6001_AddDocument_001.
     */
    suspend fun addDocument(
        context: InforContext,
        documentCode: String,
        description: String,
        fileName: String,
        fileType: String = "application/pdf"
    ): Boolean {
        val req = toAddDocumentRequest(context, documentCode, description, fileName, fileType)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoap("MP6001_AddDocument_001", envelope) != null
    }

    suspend fun addDocument(
        documentCode: String,
        description: String,
        fileName: String,
        fileType: String = "application/pdf"
    ): Boolean = addDocument(transport.currentContext(), documentCode, description, fileName, fileType)

    /**
     * Links document to entity via canonical MP0112_AddDocumentAssociation_001.
     */
    suspend fun addDocumentAssociation(
        context: InforContext,
        documentCode: String,
        entityType: String,
        entityCode: String
    ): Boolean {
        val req = toAddDocumentAssociationRequest(context, documentCode, entityType, entityCode)
        val envelope = transport.buildSoapEnvelope(req)
        return transport.postSoap("MP0112_AddDocumentAssociation_001", envelope) != null
    }

    suspend fun addDocumentAssociation(
        documentCode: String,
        entityType: String,
        entityCode: String
    ): Boolean = addDocumentAssociation(transport.currentContext(), documentCode, entityType, entityCode)

    /**
     * Uploads binary attachment via MP6281_UploadAttachment_001 using MTOM (multipart/related).
     */
    suspend fun uploadAttachment(
        context: InforContext,
        documentCode: String,
        fileName: String,
        fileBytes: ByteArray,
        contentType: String = "application/pdf"
    ): Boolean {
        val boundary = "uuid:mtom-eam-" + (100000..999999).random()

        val soapBody = toUploadAttachmentRequest(context, documentCode, fileName, fileBytes)
        val envelopeXml = transport.buildSoapEnvelope(soapBody)

        val soapPartHeader = "--$boundary\r\n" +
                "Content-Type: application/xop+xml; charset=UTF-8; type=\"text/xml\"\r\n" +
                "Content-Transfer-Encoding: 8bit\r\n" +
                "Content-ID: <soap-envelope@datastream.net>\r\n\r\n"

        val attachmentHeader = "\r\n--$boundary\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Transfer-Encoding: binary\r\n" +
                "Content-ID: <$documentCode@datastream.net>\r\n" +
                "Content-Disposition: attachment; filename=\"$fileName\"\r\n\r\n"

        val closingBoundary = "\r\n--$boundary--\r\n"

        val p1 = soapPartHeader.encodeToByteArray()
        val p2 = envelopeXml.encodeToByteArray()
        val p3 = attachmentHeader.encodeToByteArray()
        val p4 = fileBytes
        val p5 = closingBoundary.encodeToByteArray()

        val multipartPayload = ByteArray(p1.size + p2.size + p3.size + p4.size + p5.size)
        var offset = 0
        p1.copyInto(multipartPayload, offset); offset += p1.size
        p2.copyInto(multipartPayload, offset); offset += p2.size
        p3.copyInto(multipartPayload, offset); offset += p3.size
        p4.copyInto(multipartPayload, offset); offset += p4.size
        p5.copyInto(multipartPayload, offset)

        // TODO: MTOM multipart/related upload bypasses transport.postSoap and sets raw HTTP headers
        //  (INFOR_USER, INFOR_PASSWORD, INFOR_ORGANIZATION, INFOR_TENANT, Content-Type multipart/related)
        //  directly on transport.httpClient; align with transport.postSoap if/when MTOM is supported there.
        return try {
            val response = transport.httpClient.post("${transport.baseUrl}/axis/services/EWSConnector") {
                header("Content-Type", "multipart/related; type=\"application/xop+xml\"; boundary=\"$boundary\"; start=\"<soap-envelope@datastream.net>\"")
                header("SOAPAction", "processMessage")
                transport.applyAuthHeaders(this, context)
                setBody(multipartPayload)
            }
            if (response.status.value in 200..299) {
                val text = response.bodyAsText()
                text.contains("MP6281_UploadAttachment_001_Result") || !transport.isSoapFault(text)
            } else false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun uploadAttachment(
        documentCode: String,
        fileName: String,
        fileBytes: ByteArray,
        contentType: String = "application/pdf"
    ): Boolean = uploadAttachment(transport.currentContext(), documentCode, fileName, fileBytes, contentType)

    /**
     * Downloads binary attachment via MP6282_DownloadAttachment_001.
     * Parses the binary payload from the MTOM multipart response.
     */
    suspend fun downloadAttachment(context: InforContext, documentCode: String): EamDocumentAttachment? {
        val req = toDownloadAttachmentRequest(context, documentCode)
        val envelopeXml = transport.buildSoapEnvelope(req)

        // TODO: MTOM multipart/related download bypasses transport.postSoap and sets raw HTTP headers
        //  (INFOR_USER, INFOR_PASSWORD, INFOR_ORGANIZATION, INFOR_TENANT, Accept multipart/related)
        //  directly on transport.httpClient; align with transport.postSoap if/when MTOM is supported there.
        return try {
            val response = transport.httpClient.post("${transport.baseUrl}/axis/services/EWSConnector") {
                contentType(ContentType.Text.Xml)
                header("SOAPAction", "processMessage")
                header("Accept", "multipart/related, text/xml, */*")
                transport.applyAuthHeaders(this, context)
                setBody(envelopeXml)
            }

            if (response.status.value !in 200..299) return null

            val rawBytes = response.bodyAsBytes()
            val contentTypeHeader = response.headers["Content-Type"] ?: ""

            // Check if response is MTOM multipart/related
            if (contentTypeHeader.contains("multipart", ignoreCase = true)) {
                val attachmentBytes = extractAttachmentFromMtom(rawBytes, contentTypeHeader)
                if (attachmentBytes != null && attachmentBytes.isNotEmpty()) {
                    val base64 = Base64.encode(attachmentBytes)
                    return EamDocumentAttachment(
                        documentCode = documentCode,
                        fileName = "$documentCode.pdf",
                        contentType = "application/pdf",
                        base64Data = base64,
                        fileSize = attachmentBytes.size.toLong()
                    )
                }
            }

            // Fallback: If returned standard SOAP without MTOM, check for attachment
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadAttachment(documentCode: String): EamDocumentAttachment? =
        downloadAttachment(transport.currentContext(), documentCode)

    /**
     * Queries attached documents for an entity via the official Infor EAM DataSpy grid BSDOCP.
     */
    suspend fun fetchAttachedDocuments(context: InforContext, rentity: String, entityCode: String): List<EamDocument> {
        val rows = gridEngine.fetchGenericGrid(
            context = context,
            gridName = "BSDOCP",
            cursorPosition = 1,
            rowCount = 100,
            filters = mapOf(
                "rentity" to rentity.uppercase(),
                "entitycode" to entityCode
            )
        )

        return rows.mapNotNull { it.toEamDocumentDomain(rentity, entityCode) }
    }

    suspend fun fetchAttachedDocuments(rentity: String, entityCode: String): List<EamDocument> =
        fetchAttachedDocuments(transport.currentContext(), rentity, entityCode)

    /**
     * End-to-end SOAP Document Creation, Attachment Upload, and Entity Association.
     */
    suspend fun uploadDocumentFull(
        context: InforContext,
        entityType: String,
        entityCode: String,
        documentCode: String,
        description: String,
        fileName: String,
        fileBytes: ByteArray,
        contentType: String = "application/pdf"
    ): Boolean {
        // 1. Add document definition (MP6001)
        val added = addDocument(context, documentCode, description, fileName, contentType)
        if (!added) return false

        // 2. Associate with entity (MP0112)
        val associated = addDocumentAssociation(context, documentCode, entityType, entityCode)
        if (!associated) return false

        // 3. Upload raw binary attachment via MTOM (MP6281)
        return uploadAttachment(context, documentCode, fileName, fileBytes, contentType)
    }

    suspend fun uploadDocumentFull(
        entityType: String,
        entityCode: String,
        documentCode: String,
        description: String,
        fileName: String,
        fileBytes: ByteArray,
        contentType: String = "application/pdf"
    ): Boolean = uploadDocumentFull(
        transport.currentContext(),
        entityType,
        entityCode,
        documentCode,
        description,
        fileName,
        fileBytes,
        contentType
    )

    private fun extractAttachmentFromMtom(rawBytes: ByteArray, contentType: String): ByteArray? {
        val boundary = extractBoundary(contentType) ?: return null
        val boundaryBytes = ("--" + boundary).encodeToByteArray()
        val parts = splitBytesByBoundary(rawBytes, boundaryBytes)

        for (part in parts) {
            val headerEnd = findDoubleNewline(part)
            if (headerEnd < 0) continue
            val headerText = part.decodeToString(0, headerEnd)
            if (headerText.contains("application/xop+xml", ignoreCase = true) ||
                headerText.contains("text/xml", ignoreCase = true)) {
                continue // SOAP envelope part
            }

            // This is the binary attachment part
            val bodyStart = headerEnd
            var bodyLen = part.size - bodyStart
            // Trim trailing \r\n
            if (bodyLen >= 2 && part[part.size - 2] == '\r'.code.toByte() && part[part.size - 1] == '\n'.code.toByte()) {
                bodyLen -= 2
            } else if (bodyLen >= 1 && part[part.size - 1] == '\n'.code.toByte()) {
                bodyLen -= 1
            }

            val data = ByteArray(bodyLen)
            part.copyInto(data, 0, bodyStart, bodyStart + bodyLen)
            return data
        }
        return null
    }

    private fun extractBoundary(contentType: String): String? {
        val marker = "boundary="
        val idx = contentType.indexOf(marker, ignoreCase = true)
        if (idx < 0) return null
        var raw = contentType.substring(idx + marker.length).trim()
        if (raw.startsWith("\"")) {
            val closing = raw.indexOf('\"', 1)
            if (closing > 0) return raw.substring(1, closing)
        }
        val semi = raw.indexOf(';')
        if (semi > 0) raw = raw.substring(0, semi)
        return raw.trim()
    }

    private fun findDoubleNewline(bytes: ByteArray): Int {
        for (i in 0 until bytes.size - 3) {
            if (bytes[i] == '\r'.code.toByte() && bytes[i + 1] == '\n'.code.toByte() &&
                bytes[i + 2] == '\r'.code.toByte() && bytes[i + 3] == '\n'.code.toByte()) {
                return i + 4
            }
            if (bytes[i] == '\n'.code.toByte() && bytes[i + 1] == '\n'.code.toByte()) {
                return i + 2
            }
        }
        return -1
    }

    private fun splitBytesByBoundary(data: ByteArray, boundary: ByteArray): List<ByteArray> {
        val list = mutableListOf<ByteArray>()
        var start = 0
        while (true) {
            val idx = indexOfBytes(data, boundary, start)
            if (idx < 0) break
            if (idx > start) {
                val chunk = ByteArray(idx - start)
                data.copyInto(chunk, 0, start, idx)
                list.add(chunk)
            }
            start = idx + boundary.size
            if (start + 1 < data.size && data[start] == '-'.code.toByte() && data[start + 1] == '-'.code.toByte()) {
                break
            }
            if (start + 1 < data.size && data[start] == '\r'.code.toByte() && data[start + 1] == '\n'.code.toByte()) {
                start += 2
            } else if (start < data.size && data[start] == '\n'.code.toByte()) {
                start += 1
            }
        }
        return list
    }

    private fun indexOfBytes(source: ByteArray, target: ByteArray, from: Int): Int {
        if (target.isEmpty()) return from
        for (i in from..source.size - target.size) {
            var matched = true
            for (j in target.indices) {
                if (source[i + j] != target[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return i
        }
        return -1
    }
}
