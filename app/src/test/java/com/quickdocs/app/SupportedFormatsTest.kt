package com.quickdocs.app

import com.quickdocs.app.data.local.entity.DocumentFormat
import com.quickdocs.app.data.saf.SupportedFormats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SupportedFormatsTest {

    @Test
    fun detectsSupportedExtensions() {
        assertEquals(DocumentFormat.PDF, SupportedFormats.detect("invoice_2025.PDF", null)?.format)
        assertEquals(DocumentFormat.IMAGE, SupportedFormats.detect("receipt.jpeg", null)?.format)
        assertEquals(DocumentFormat.IMAGE, SupportedFormats.detect("screenshot.png", null)?.format)
        assertEquals(DocumentFormat.DOCX, SupportedFormats.detect("syllabus.docx", null)?.format)
        assertEquals(DocumentFormat.XLSX, SupportedFormats.detect("expenses.xlsx", null)?.format)
        assertEquals(DocumentFormat.TXT, SupportedFormats.detect("notes.txt", null)?.format)
    }

    @Test
    fun fallsBackToMimeTypeWhenExtensionMissing() {
        val detected = SupportedFormats.detect("unnamed_scan", "application/pdf")
        assertEquals(DocumentFormat.PDF, detected?.format)
        assertEquals("pdf", detected?.normalizedExtension)
    }

    @Test
    fun ignoresUnsupportedFormats() {
        assertNull(SupportedFormats.detect("installer.apk", "application/vnd.android.package-archive"))
        assertNull(SupportedFormats.detect("video.mp4", "video/mp4"))
        assertNull(SupportedFormats.detect("archive.zip", "application/zip"))
    }
}
