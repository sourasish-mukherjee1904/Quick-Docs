package com.quickdocs.app.data.local.entity

enum class IndexingStatus(val label: String) {
    DISCOVERED("Discovered"),
    PROCESSING("Processing"),
    INDEXED("Indexed"),
    FAILED("Failed"),
    NEEDS_PERMISSION("Needs permission"),
    UNAVAILABLE("Unavailable"),
}

enum class DocumentFormat(val displayName: String) {
    PDF("PDF"),
    IMAGE("Image"),
    DOCX("Word (DOCX)"),
    XLSX("Excel (XLSX)"),
    TXT("Text"),
}
