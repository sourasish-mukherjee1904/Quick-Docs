package com.quickdocs.app.data.extraction

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Lightweight two-pass streaming XLSX extractor using ZipInputStream + XmlPullParser.
 * Extracts workbook sheet names, headers, and cell values with minimal RAM overhead.
 */
class OoxmlXlsxExtractor(
    private val createParser: () -> XmlPullParser = {
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
    },
) {

    private data class SheetRef(
        val name: String,
        val rId: String,
    )

    fun extractFromStream(
        openPassOne: () -> InputStream,
        openPassTwo: () -> InputStream,
    ): ExtractionOutput {
        var sheetRefs = emptyList<SheetRef>()
        var relTargets = emptyMap<String, String>()
        var sharedStrings = emptyList<String>()

        openPassOne().use { input ->
            val zip = ZipInputStream(input)
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) {
                    when (entry.name) {
                        "xl/workbook.xml" -> sheetRefs = parseWorkbook(zip)
                        "xl/_rels/workbook.xml.rels" -> relTargets = parseRelationships(zip)
                        "xl/sharedStrings.xml" -> sharedStrings = parseSharedStrings(zip)
                    }
                }
                zip.closeEntry()
            }
        }

        val targetToSheetMeta = LinkedHashMap<String, Pair<Int, String>>()
        sheetRefs.forEachIndexed { index, ref ->
            val rawTarget = relTargets[ref.rId] ?: return@forEachIndexed
            val normalizedTarget = normalizeZipTarget(rawTarget)
            targetToSheetMeta[normalizedTarget] = (index + 1) to ref.name
        }

        val sheetTexts = mutableMapOf<Int, ExtractedPage>()
        openPassTwo().use { input ->
            val zip = ZipInputStream(input)
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (!entry.isDirectory && name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                    val meta = targetToSheetMeta[name]
                    val sheetNumber = meta?.first ?: (sheetTexts.size + 1)
                    val sheetName = meta?.second ?: name.substringAfterLast('/').removeSuffix(".xml")
                    val text = parseWorksheet(zip, sharedStrings)
                    val normalized = TextNormalization.normalize("Sheet: $sheetName\n$text")
                    if (text.isNotBlank()) {
                        sheetTexts[sheetNumber] = ExtractedPage(
                            pageNumber = sheetNumber,
                            sectionLabel = sheetName,
                            text = normalized,
                            usedOcr = false,
                        )
                    }
                }
                zip.closeEntry()
            }
        }

        val orderedPages = sheetTexts.toSortedMap().values.toList()
        return ExtractionOutput(pages = orderedPages, method = "XLSX_XML")
    }

    private fun normalizeZipTarget(target: String): String {
        val cleaned = target.trimStart('/')
        return if (cleaned.startsWith("xl/")) cleaned else "xl/$cleaned"
    }

    private fun parseWorkbook(stream: InputStream): List<SheetRef> {
        val parser = newParser(stream)
        val result = mutableListOf<SheetRef>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localName(parser.name) == "sheet") {
                val name = parser.getAttributeValue(null, "name") ?: "Sheet"
                val rId = parser.getAttributeValue(null, "r:id")
                    ?: findAttrByLocalName(parser, "id")
                    ?: ""
                if (rId.isNotEmpty()) {
                    result.add(SheetRef(name = name, rId = rId))
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseRelationships(stream: InputStream): Map<String, String> {
        val parser = newParser(stream)
        val map = HashMap<String, String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localName(parser.name) == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                    map[id] = target
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun parseSharedStrings(stream: InputStream): List<String> {
        val parser = newParser(stream)
        val strings = mutableListOf<String>()
        val current = StringBuilder()
        var inSi = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "si" -> {
                            inSi = true
                            current.clear()
                        }
                        "t" -> if (inSi) current.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (localName(parser.name) == "si") {
                        strings.add(current.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return strings
    }

    private fun parseWorksheet(stream: InputStream, sharedStrings: List<String>): String {
        val parser = newParser(stream)
        val output = StringBuilder()
        val rowValues = mutableListOf<String>()
        var cellType: String? = null
        var inInlineStr = false
        val inlineBuilder = StringBuilder()
        var cellValue: String? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "row" -> rowValues.clear()
                        "c" -> {
                            cellType = parser.getAttributeValue(null, "t")
                            cellValue = null
                            inInlineStr = false
                            inlineBuilder.clear()
                        }
                        "is" -> inInlineStr = true
                        "v" -> cellValue = parser.nextText()
                        "t" -> if (inInlineStr) inlineBuilder.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localName(parser.name)) {
                        "is" -> inInlineStr = false
                        "c" -> {
                            val resolved = when (cellType) {
                                "s" -> cellValue?.toIntOrNull()?.let { idx -> sharedStrings.getOrNull(idx) }
                                "inlineStr" -> inlineBuilder.toString()
                                "b" -> when (cellValue) {
                                    "1" -> "TRUE"
                                    "0" -> "FALSE"
                                    else -> cellValue
                                }
                                else -> cellValue
                            }
                            if (!resolved.isNullOrBlank()) {
                                rowValues.add(resolved.trim())
                            }
                        }
                        "row" -> {
                            if (rowValues.isNotEmpty()) {
                                output.append(rowValues.joinToString(" | ")).append('\n')
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return output.toString()
    }

    private fun newParser(stream: InputStream): XmlPullParser {
        return createParser().apply { setInput(stream, "UTF-8") }
    }

    private fun localName(tagName: String?): String {
        if (tagName == null) return ""
        val idx = tagName.indexOf(':')
        return if (idx >= 0) tagName.substring(idx + 1) else tagName
    }

    private fun findAttrByLocalName(parser: XmlPullParser, local: String): String? {
        for (i in 0 until parser.attributeCount) {
            if (localName(parser.getAttributeName(i)) == local) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }
}
