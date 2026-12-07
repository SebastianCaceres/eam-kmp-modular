package com.example.kotlin_cern_light_offline_rewrite.model

import kotlinx.serialization.Serializable

@Serializable
data class EamDocument(
    val code: String,
    val description: String,
    val fileName: String,
    val fileType: String = "PDF",
    val mimeType: String = "application/pdf",
    val title: String = "",
    val path: String = "",
    val active: Boolean = true,
    val entityType: String? = null,
    val entityCode: String? = null
)

@Serializable
data class EamDocumentAttachment(
    val documentCode: String,
    val fileName: String,
    val contentType: String,
    val base64Data: String,
    val fileSize: Long = 0L
)

@Serializable
data class EamDocumentUploadRequest(
    val entityType: String,
    val entityCode: String,
    val documentCode: String,
    val description: String,
    val fileName: String,
    val mimeType: String = "application/pdf",
    val base64Data: String
)

@Serializable
data class EamDocumentUploadResponse(
    val success: Boolean,
    val documentCode: String,
    val message: String
)
