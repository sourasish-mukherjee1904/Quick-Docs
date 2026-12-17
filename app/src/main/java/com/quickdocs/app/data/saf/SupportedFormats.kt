package com.quickdocs.app.data.saf

import com.quickdocs.app.data.local.entity.DocumentFormat
import java.util.Locale

data class SupportedFileSpec(
    val format: DocumentFormat,
    val normalizedExtension: String,
    val canonicalMimeType: String,
)

object SupportedFormats {

    private val extensionToSpec = mapOf(
        "pdf" to SupportedFileSpec(DocumentFormat.PDF, "pdf", "application/pdf"),
        "jpg" to SupportedFileSpec(DocumentFormat.IMAGE, "jpg", "image/jpeg"),
        "jpeg" to SupportedFileSpec(DocumentFormat.IMAGE, "jpeg", "image/jpeg"),
        "png" to SupportedFileSpec(DocumentFormat.IMAGE, "png", "image/png"),
        "docx" to SupportedFileSpec(
            DocumentFormat.DOCX,
            "docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        ),
        "xlsx" to SupportedFileSpec(
            DocumentFormat.XLSX,
            "xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        ),
        "txt" to SupportedFileSpec(DocumentFormat.TXT, "txt", "text/plain"),
    )

    private val mimeToSpec = mapOf(
        "application/pdf" to extensionToSpec.getValue("pdf"),
        "image/jpeg" to extensionToSpec.getValue("jpg"),
        "image/jpg" to extensionToSpec.getValue("jpg"),
        "image/png" to extensionToSpec.getValue("png"),
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to extensionToSpec.getValue("docx"),
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to extensionToSpec.getValue("xlsx"),
        "text/plain" to extensionToSpec.getValue("txt"),
    )

    fun detect(displayName: String, mimeType: String?): SupportedFileSpec? {
        val ext = extractExtension(displayName)
        if (ext.isNotEmpty()) {
            extensionToSpec[ext]?.let { return it }
        }
        val cleanMime = mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim()
        return cleanMime?.let { mimeToSpec[it] }
    }

    fun extractExtension(displayName: String): String {
        val dotIndex = displayName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == displayName.lastIndex) return ""
        return displayName.substring(dotIndex + 1).lowercase(Locale.ROOT)
    }
}
