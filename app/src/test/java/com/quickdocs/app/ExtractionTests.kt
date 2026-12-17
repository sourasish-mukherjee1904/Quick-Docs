package com.quickdocs.app

import com.quickdocs.app.data.extraction.ExtractedPage
import com.quickdocs.app.data.extraction.OoxmlDocxExtractor
import com.quickdocs.app.data.extraction.OoxmlXlsxExtractor
import com.quickdocs.app.data.extraction.TextNormalization
import com.quickdocs.app.data.extraction.TxtExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExtractionTests {

    @Test
    fun textNormalizationDetectsSelectableTextAndNormalizesSpacing() {
        assertFalse(TextNormalization.hasMeaningfulSelectableText("   \n  12 "))
        assertTrue(TextNormalization.hasMeaningfulSelectableText("Invoice #INV-2026-0041 Total: 49999"))
        assertEquals(
            "Line one\n\nLine two",
            TextNormalization.normalize("  Line   one  \r\n\r\n\r\n  Line\t\ttwo "),
        )
        val preview = TextNormalization.buildPreview(
            listOf(ExtractedPage(1, "Page 1", "Quick-Docs sample invoice content")),
            maxLength = 20,
        )
        assertEquals("Quick-Docs sample i…", preview)
    }

    @Test
    fun txtExtractorReadsUtf8Text() {
        val bytes = "Receipt #8841\nAmount: INR 15,499".toByteArray(StandardCharsets.UTF_8)
        val result = TxtExtractor().extractFromStream(ByteArrayInputStream(bytes))
        assertEquals("TXT", result.method)
        assertEquals(1, result.pages.size)
        assertTrue(result.pages[0].text.contains("Receipt #8841"))
        assertFalse(result.pages[0].usedOcr)
    }

    @Test
    fun docxExtractorExtractsParagraphsAndHeaders() {
        val zipBytes = buildZip(
            "word/header1.xml" to """
                <w:hdr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                    <w:p><w:r><w:t>University Transcript</w:t></w:r></w:p>
                </w:hdr>
            """.trimIndent(),
            "word/document.xml" to """
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                    <w:body>
                        <w:p><w:r><w:t>Semester 4 Marksheet</w:t></w:r></w:p>
                        <w:p><w:r><w:t>CGPA 9.15</w:t></w:r></w:p>
                    </w:body>
                </w:document>
            """.trimIndent(),
        )

        val result = OoxmlDocxExtractor { KXmlParser() }.extractFromStream(ByteArrayInputStream(zipBytes))
        assertEquals("DOCX_XML", result.method)
        assertEquals(1, result.pages.size)
        val text = result.pages[0].text
        assertTrue(text.contains("University Transcript"))
        assertTrue(text.contains("Semester 4 Marksheet"))
        assertTrue(text.contains("CGPA 9.15"))
    }

    @Test
    fun xlsxExtractorExtractsSheetNamesAndCells() {
        val zipBytes = buildZip(
            "xl/workbook.xml" to """
                <workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                    <sheets>
                        <sheet name="Purchases" sheetId="1" r:id="rId1"/>
                        <sheet name="Warranty" sheetId="2" r:id="rId2"/>
                    </sheets>
                </workbook>
            """.trimIndent(),
            "xl/_rels/workbook.xml.rels" to """
                <Relationships>
                    <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                    <Relationship Id="rId2" Target="worksheets/sheet2.xml"/>
                </Relationships>
            """.trimIndent(),
            "xl/sharedStrings.xml" to """
                <sst>
                    <si><t>Item</t></si>
                    <si><t>Motorola Edge 70 Fusion</t></si>
                    <si><t>Active</t></si>
                </sst>
            """.trimIndent(),
            "xl/worksheets/sheet1.xml" to """
                <worksheet>
                    <sheetData>
                        <row r="1">
                            <c r="A1" t="s"><v>0</v></c>
                            <c r="B1" t="inlineStr"><is><t>Price</t></is></c>
                        </row>
                        <row r="2">
                            <c r="A2" t="s"><v>1</v></c>
                            <c r="B2"><v>24999</v></c>
                        </row>
                    </sheetData>
                </worksheet>
            """.trimIndent(),
            "xl/worksheets/sheet2.xml" to """
                <worksheet>
                    <sheetData>
                        <row r="1">
                            <c r="A1" t="s"><v>2</v></c>
                        </row>
                    </sheetData>
                </worksheet>
            """.trimIndent(),
        )

        val result = OoxmlXlsxExtractor { KXmlParser() }.extractFromStream(
            openPassOne = { ByteArrayInputStream(zipBytes) },
            openPassTwo = { ByteArrayInputStream(zipBytes) },
        )

        assertEquals("XLSX_XML", result.method)
        assertEquals(2, result.pages.size)
        assertEquals("Purchases", result.pages[0].sectionLabel)
        assertTrue(result.pages[0].text.contains("Motorola Edge 70 Fusion | 24999"))
        assertEquals("Warranty", result.pages[1].sectionLabel)
        assertTrue(result.pages[1].text.contains("Active"))
    }

    private fun buildZip(vararg entries: Pair<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
