package com.quickdocs.app.data.extraction

data class ExtractedPage(
    val pageNumber: Int,
    val sectionLabel: String? = null,
    val text: String,
    val usedOcr: Boolean = false,
)

data class ExtractionOutput(
    val pages: List<ExtractedPage>,
    val method: String,
    val totalDocumentPages: Int = pages.size,
    val isRepresentativeSample: Boolean = false,
)

object TextNormalization {

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        val lines = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map { line -> line.replace(Regex("[ \\t\\x0B\\f]+"), " ").trim() }
            .toList()

        val sb = StringBuilder(raw.length.coerceAtMost(65_536))
        var blankRun = 0
        for (line in lines) {
            if (line.isEmpty()) {
                blankRun++
                if (blankRun == 1 && sb.isNotEmpty()) {
                    sb.append('\n')
                }
            } else {
                blankRun = 0
                if (sb.isNotEmpty()) {
                    sb.append('\n')
                }
                sb.append(line)
            }
        }
        return sb.toString().trim()
    }

    fun hasMeaningfulSelectableText(text: String): Boolean {
        var alnumCount = 0
        for (ch in text) {
            if (ch.isLetterOrDigit()) {
                alnumCount++
                if (alnumCount >= 15) return true
            }
        }
        return false
    }

    fun buildPreview(pages: List<ExtractedPage>, maxLength: Int = 240): String? {
        val combined = pages.asSequence()
            .map { it.text }
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (combined.isEmpty()) return null
        return if (combined.length <= maxLength) {
            combined
        } else {
            RepresentativeTextSelector.truncateUnicodeSafe(
                combined,
                maxLength - 1,
                preferWordBoundary = false,
            ) + "…"
        }
    }
}
