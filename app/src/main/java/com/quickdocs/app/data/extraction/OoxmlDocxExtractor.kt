package com.quickdocs.app.data.extraction

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Lightweight streaming DOCX text extractor using ZipInputStream + XmlPullParser.
 * Chosen instead of desktop Apache POI to avoid StAX/XMLBeans incompatibilities and APK bloat on Android.
 */
class OoxmlDocxExtractor(
    private val createParser: () -> XmlPullParser = {
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
    },
) {

    fun extractFromStream(inputStream: InputStream): ExtractionOutput {
        val sections = mutableListOf<Pair<String, String>>()
        val zip = ZipInputStream(inputStream)

        while (true) {
            val entry = zip.nextEntry ?: break
            val name = entry.name
            val isRelevantXml = name == "word/document.xml" ||
                (name.startsWith("word/header") && name.endsWith(".xml")) ||
                (name.startsWith("word/footer") && name.endsWith(".xml"))

            if (!entry.isDirectory && isRelevantXml) {
                val parsed = parseWordXml(zip)
                if (parsed.isNotBlank()) {
                    sections.add(name to parsed)
                }
            }
            zip.closeEntry()
        }

        val orderedText = sections
            .sortedWith(
                compareBy<Pair<String, String>>(
                    { if (it.first.startsWith("word/header")) 0 else if (it.first == "word/document.xml") 1 else 2 },
                    { it.first },
                ),
            )
            .joinToString("\n\n") { it.second }

        val normalized = TextNormalization.normalize(orderedText)
        val pages = if (normalized.isEmpty()) {
            emptyList()
        } else {
            listOf(
                ExtractedPage(
                    pageNumber = 1,
                    sectionLabel = "Document",
                    text = normalized,
                    usedOcr = false,
                ),
            )
        }
        return ExtractionOutput(pages = pages, method = "DOCX_XML")
    }

    private fun parseWordXml(stream: InputStream): String {
        val parser = createParser()
        parser.setInput(stream, "UTF-8")

        val sb = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "t" -> sb.append(parser.nextText())
                        "tab" -> sb.append('\t')
                        "br", "cr" -> sb.append('\n')
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localName(parser.name)) {
                        "p" -> if (sb.isNotEmpty() && sb[sb.length - 1] != '\n') sb.append('\n')
                        "tc" -> sb.append('\t')
                        "tr" -> sb.append('\n')
                    }
                }
            }
            event = parser.next()
        }
        return sb.toString()
    }

    private fun localName(tagName: String?): String {
        if (tagName == null) return ""
        val idx = tagName.indexOf(':')
        return if (idx >= 0) tagName.substring(idx + 1) else tagName
    }
}
