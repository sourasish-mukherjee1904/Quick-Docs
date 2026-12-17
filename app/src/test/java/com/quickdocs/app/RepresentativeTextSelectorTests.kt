package com.quickdocs.app

import com.quickdocs.app.data.extraction.ExtractedPage
import com.quickdocs.app.data.extraction.MetadataExtractor
import com.quickdocs.app.data.extraction.RepresentativeTextSelector
import com.quickdocs.app.data.extraction.TextLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepresentativeTextSelectorTests {

    @Test
    fun smallDocumentIsRetainedWithoutSampling() {
        val pages = listOf(
            ExtractedPage(1, "Page 1", "  Invoice   for Motorola   laptop \n\n Total: INR 49,999  "),
        )
        val (selected, isSampled) = RepresentativeTextSelector.selectRepresentativePages(pages)
        assertFalse(isSampled)
        assertEquals(1, selected.size)
        assertTrue(selected[0].text.length <= TextLimits.MAX_EXTRACTED_TEXT_CHARS)
        assertEquals("Invoice for Motorola laptop\n\nTotal: INR 49,999", selected[0].text)
    }

    @Test
    fun largeMultiPageDocumentRespects1000CharLimitAndSamplesStartMiddleEnd() {
        val pages = (1..20).map { p ->
            val body = "SECTION $p HEADING\n" + "word$p ".repeat(40)
            ExtractedPage(pageNumber = p, sectionLabel = "Page $p", text = body)
        }
        val (selected, isSampled) = RepresentativeTextSelector.selectRepresentativePages(pages)
        assertTrue(isSampled)
        val totalChars = selected.sumOf { it.text.length }
        assertTrue("Expected <= 1000 chars, got $totalChars", totalChars <= TextLimits.MAX_EXTRACTED_TEXT_CHARS)
        assertEquals(1, selected.first().pageNumber)
        assertEquals(20, selected.last().pageNumber)
    }

    @Test
    fun largePdfIndexSamplerCapsPagesToSixAndIncludesFirstSecondAndLast() {
        val indices = RepresentativeTextSelector.selectRepresentativePageIndices(totalPages = 1000)
        assertEquals(6, indices.size)
        assertEquals(0, indices.first())
        assertEquals(1, indices[1])
        assertEquals(999, indices.last())
    }

    @Test
    fun unicodeSurrogateBoundaryIsNeverSplit() {
        // Place a 2-char UTF-16 emoji right across index 999..1000
        val prefix = "a".repeat(999)
        val withEmoji = prefix + "\uD83D\uDCC4" + " trailing text"
        val truncated = RepresentativeTextSelector.truncateUnicodeSafe(withEmoji, 1000)
        assertEquals(999, truncated.length)
        assertFalse(Character.isHighSurrogate(truncated.last()))
    }

    @Test
    fun userDescriptionEnforces500CharLimitAndAllowsEmpty() {
        assertNull(RepresentativeTextSelector.enforceUserDescriptionLimit("   "))
        val longDesc = "x".repeat(650)
        val enforced = RepresentativeTextSelector.enforceUserDescriptionLimit(longDesc)!!
        assertEquals(500, enforced.length)
    }

    @Test
    fun deterministicMetadataDetectsTimetableKeywords() {
        val ocr = "Day Name 8:00 AM Mon Tue Wed Thur Fri Class Schedule MA20205 NR421"
        val meta = MetadataExtractor().extract("screenshot.png", ocr)
        assertEquals("Timetable", meta.category)
    }
}
