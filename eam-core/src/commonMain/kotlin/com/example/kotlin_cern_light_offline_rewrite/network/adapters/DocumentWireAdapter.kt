package com.example.kotlin_cern_light_offline_rewrite.network.adapters

import com.example.kotlin_cern_light_offline_rewrite.model.EamDocument
import com.example.kotlin_cern_light_offline_rewrite.model.InforContext
import net.datastream.schemas.mp_entities.document_001.kt.Document
import net.datastream.schemas.mp_fields.kt.DOCUMENTENTITYIDType
import net.datastream.schemas.mp_fields.kt.DOCUMENTENTITYType
import net.datastream.schemas.mp_fields.kt.DOCUMENTIDType
import net.datastream.schemas.mp_fields.kt.NOUNType
import net.datastream.schemas.mp_fields.kt.TYPEType
import net.datastream.schemas.mp_fields.kt.UPLOADMODEType
import net.datastream.schemas.mp_fields.kt.UPLOADTYPEType
import net.datastream.schemas.mp_fields.kt.VERBType
import net.datastream.schemas.mp_functions.mp0112_001.kt.MP0112AddDocumentAssociation001
import net.datastream.schemas.mp_functions.mp6001_001.kt.MP6001AddDocument001
import net.datastream.schemas.mp_functions.mp6281_001.kt.MP6281UploadAttachment001
import net.datastream.schemas.mp_functions.mp6282_001.kt.MP6282DownloadAttachment001

fun toAddDocumentRequest(
    @Suppress("UNUSED_PARAMETER") context: InforContext,
    documentCode: String,
    description: String,
    fileName: String,
    fileType: String = "application/pdf"
): MP6001AddDocument001 = MP6001AddDocument001(
    document = Document(
        documentid = DOCUMENTIDType(
            documentcode = documentCode,
            description = description.takeIf { it.isNotBlank() }
        ),
        file = fileName,
        filetype = fileType,
        documenttype = TYPEType(typecode = "DOC")
    ),
    verb = VERBType.ADD,
    noun = NOUNType.DOCUMENT
)

fun toAddDocumentAssociationRequest(
    @Suppress("UNUSED_PARAMETER") context: InforContext,
    documentCode: String,
    entityType: String,
    entityCode: String
): MP0112AddDocumentAssociation001 = MP0112AddDocumentAssociation001(
    documententity = DOCUMENTENTITYType(
        documententityid = DOCUMENTENTITYIDType(
            document = documentCode,
            rentity = entityType.uppercase(),
            code = entityCode
        )
    ),
    verb = VERBType.ADD,
    noun = NOUNType.DOCUMENT_ASSOCIATION
)

// Canonical MP6281_UploadAttachment_001: UPLOADMODE enum is CREATE/APPEND/COMPLETE
// and UPLOADTYPE enum only allows "MOBILE".
fun toUploadAttachmentRequest(
    @Suppress("UNUSED_PARAMETER") context: InforContext,
    documentCode: String,
    fileName: String,
    fileBytes: ByteArray
): MP6281UploadAttachment001 = MP6281UploadAttachment001(
    file = fileName,
    documentcode = documentCode,
    overwriteexisting = "true",
    uploadmode = UPLOADMODEType.CREATE,
    chunksize = fileBytes.size.toLong(),
    uploadtype = UPLOADTYPEType.MOBILE,
    verb = VERBType.UPLOAD,
    noun = NOUNType.ATTACHMENT
)

fun toDownloadAttachmentRequest(
    @Suppress("UNUSED_PARAMETER") context: InforContext,
    documentCode: String
): MP6282DownloadAttachment001 = MP6282DownloadAttachment001(
    documentcode = documentCode,
    uploadtype = UPLOADTYPEType.MOBILE,
    verb = VERBType.DOWNLOAD,
    noun = NOUNType.ATTACHMENT
)

fun Map<String, String>.toEamDocumentDomain(rentity: String, entityCode: String): EamDocument? {
    val code = this["documentcode"] ?: this["doc_code"] ?: return null
    val desc = this["description"] ?: this["doc_desc"] ?: code
    val file = this["filename"] ?: this["doc_filename"] ?: "$code.pdf"
    val rType = this["rentity"] ?: this["dae_rentity"] ?: rentity
    val rCode = this["entitycode"] ?: this["dae_code"] ?: entityCode

    return EamDocument(
        code = code,
        description = desc,
        fileName = file,
        entityType = rType,
        entityCode = rCode
    )
}
