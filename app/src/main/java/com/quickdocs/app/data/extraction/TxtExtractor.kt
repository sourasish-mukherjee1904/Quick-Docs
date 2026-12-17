package com.quickdocs.app.data.extraction

import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

class TxtExtractor {

    fun extractFromStream(inputStream: InputStream, maxChars: Int = 250_000): ExtractionOutput {
        val reader = InputStreamReader(inputStream, StandardCharsets.UTF_8)
        val buffer = CharArray(8192)
        val sb = StringBuilder()
        var remaining = maxChars

        while (remaining > 0) {
            val read = reader.read(buffer, 0, minOf(buffer.size, remaining))
            if (read == -1) break
            sb.append(buffer, 0, read)
            remaining -= read
        }

        val normalized = TextNormalization.normalize(sb.toString())
        val pages = if (normalized.isEmpty()) {
            emptyList()
        } else {
            listOf(
                ExtractedPage(
                    pageNumber = 1,
                    sectionLabel = "Text",
                    text = normalized,
                    usedOcr = false,
                ),
            )
        }
        return ExtractionOutput(pages = pages, method = "TXT")
    }
}
