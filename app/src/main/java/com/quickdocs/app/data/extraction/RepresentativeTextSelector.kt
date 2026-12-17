package com.quickdocs.app.data.extraction

import kotlin.math.roundToInt

object TextLimits {
    const val MAX_EXTRACTED_TEXT_CHARS = 1_000
    const val MAX_USER_DESCRIPTION_CHARS = 500
    const val MAX_SAMPLED_PDF_PAGES = 6
}

/**
 * Enforces strict per-document storage limits (1,000 chars extracted text, 500 chars user description)
 * and selects representative pages/excerpts for large documents without using any generative LLM.
 */
object RepresentativeTextSelector {

    fun truncateUnicodeSafe(
        text: String,
        maxChars: Int,
        preferWordBoundary: Boolean = true,
    ): String {
        if (maxChars <= 0) return ""
        if (text.length <= maxChars) return text

        var end = maxChars
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) {
            end--
        }
        if (end <= 0) return ""

        val sliced = text.substring(0, end)
        if (!preferWordBoundary) {
            return sliced.trimEnd()
        }
        val minWordCut = (end * 0.8f).roundToInt()
        val lastSpace = sliced.lastIndexOfAny(charArrayOf(' ', '\n', '\t'))
        val clean = if (lastSpace >= minWordCut) {
            sliced.substring(0, lastSpace)
        } else {
            sliced
        }
        return clean.trimEnd()
    }

    fun enforceUserDescriptionLimit(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return truncateUnicodeSafe(trimmed, TextLimits.MAX_USER_DESCRIPTION_CHARS)
            .ifBlank { null }
    }

    /**
     * Selects up to [maxPages] representative 0-based page indices for large PDFs:
     * always includes first two pages (title/headings/summary) and last page, plus evenly spaced interior pages.
     */
    fun selectRepresentativePageIndices(
        totalPages: Int,
        maxPages: Int = TextLimits.MAX_SAMPLED_PDF_PAGES,
    ): List<Int> {
        if (totalPages <= 0) return emptyList()
        if (totalPages <= maxPages) {
            return (0 until totalPages).toList()
        }

        val indices = linkedSetOf<Int>()
        indices.add(0)
        if (totalPages > 1) indices.add(1)
        indices.add(totalPages - 1)

        val remainingSlots = (maxPages - indices.size).coerceAtLeast(0)
        if (remainingSlots > 0 && totalPages > 3) {
            val interiorSpan = (totalPages - 1) - 2
            for (slot in 1..remainingSlots) {
                val fraction = slot.toFloat() / (remainingSlots + 1)
                val candidate = 2 + (interiorSpan * fraction).roundToInt()
                indices.add(candidate.coerceIn(2, totalPages - 2))
            }
        }
        return indices.sorted()
    }

    /**
     * Normalizes pages and caps total retained text across all pages to [maxTotalChars].
     * Returns the retained pages and whether representative sampling/truncation occurred.
     */
    fun selectRepresentativePages(
        pages: List<ExtractedPage>,
        maxTotalChars: Int = TextLimits.MAX_EXTRACTED_TEXT_CHARS,
        alreadyPageSampled: Boolean = false,
    ): Pair<List<ExtractedPage>, Boolean> {
        val normalizedPages = pages.mapNotNull { page ->
            val clean = TextNormalization.normalize(page.text)
            if (clean.isEmpty()) null else page.copy(text = clean)
        }
        if (normalizedPages.isEmpty()) {
            return emptyList<ExtractedPage>() to alreadyPageSampled
        }

        val totalChars = normalizedPages.sumOf { it.text.length }
        if (totalChars <= maxTotalChars) {
            return normalizedPages to alreadyPageSampled
        }

        if (normalizedPages.size == 1) {
            val single = normalizedPages.first()
            val capped = truncateUnicodeSafe(single.text, maxTotalChars)
            val result = if (capped.isEmpty()) emptyList() else listOf(single.copy(text = capped))
            return result to true
        }

        // Multi-page budget: prioritize beginning (40%), ending (20%), and sampled middle pages (40%).
        val selectedIndices = selectRepresentativePageIndices(normalizedPages.size, maxPages = 5)
        val picked = selectedIndices.map { normalizedPages[it] }

        val firstBudget = (maxTotalChars * 0.40f).roundToInt()
        val lastBudget = (maxTotalChars * 0.20f).roundToInt()
        val middleCount = (picked.size - 2).coerceAtLeast(0)
        val middleTotalBudget = (maxTotalChars - firstBudget - lastBudget).coerceAtLeast(0)
        val perMiddleBudget = if (middleCount > 0) middleTotalBudget / middleCount else 0

        var remainingTotal = maxTotalChars
        val result = mutableListOf<ExtractedPage>()

        picked.forEachIndexed { idx, page ->
            if (remainingTotal <= 0) return@forEachIndexed
            val targetBudget = when {
                idx == 0 -> firstBudget + if (middleCount == 0) middleTotalBudget else 0
                idx == picked.lastIndex -> remainingTotal
                else -> perMiddleBudget
            }.coerceAtMost(remainingTotal)

            if (targetBudget <= 0) return@forEachIndexed
            val prioritizedText = prioritizeHeadingsAndLead(page.text)
            val capped = truncateUnicodeSafe(prioritizedText, targetBudget)
            if (capped.isNotEmpty()) {
                result.add(page.copy(text = capped))
                remainingTotal -= capped.length
            }
        }

        return result to true
    }

    private fun prioritizeHeadingsAndLead(text: String): String {
        val lines = text.lines()
        if (lines.size <= 4) return text

        val headingLines = lines.filter { line ->
            val trimmed = line.trim()
            trimmed.length in 4..70 &&
                !trimmed.endsWith(".") &&
                (trimmed.all { !it.isLowerCase() } || trimmed.contains(':'))
        }.take(2)

        if (headingLines.isEmpty()) return text
        val headingBlock = headingLines.joinToString("\n")
        val bodyLines = lines.filterNot { it in headingLines }.joinToString("\n")
        return if (bodyLines.isBlank()) headingBlock else "$headingBlock\n$bodyLines"
    }
}
