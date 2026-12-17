package com.quickdocs.app.data.ai

import com.quickdocs.app.data.local.entity.DocumentPageEntity
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

data class TextChunk(
    val chunkIndex: Int,
    val startPage: Int,
    val endPage: Int,
    val text: String,
)

/**
 * Splits extracted document pages into overlapping chunks sized to fit cleanly
 * inside all-MiniLM-L6-v2's 256-WordPiece-token window without tail truncation.
 */
class DocumentChunker(
    private val targetWordsPerChunk: Int = 180,
    private val overlapWords: Int = 35,
) {

    fun chunkPages(pages: List<DocumentPageEntity>): List<TextChunk> {
        if (pages.isEmpty()) return emptyList()

        val wordEntries = mutableListOf<Pair<String, Int>>()
        for (page in pages.sortedBy { it.pageNumber }) {
            val words = page.textContent.split(Regex("\\s+")).filter { it.isNotBlank() }
            for (word in words) {
                wordEntries.add(word to page.pageNumber)
            }
        }
        if (wordEntries.isEmpty()) return emptyList()

        val step = (targetWordsPerChunk - overlapWords).coerceAtLeast(40)
        val chunks = mutableListOf<TextChunk>()
        var startIdx = 0
        var chunkIndex = 0

        while (startIdx < wordEntries.size) {
            val endIdx = minOf(startIdx + targetWordsPerChunk, wordEntries.size)
            val slice = wordEntries.subList(startIdx, endIdx)
            val chunkText = slice.joinToString(" ") { it.first }
            val startPage = slice.first().second
            val endPage = slice.last().second

            chunks.add(
                TextChunk(
                    chunkIndex = chunkIndex++,
                    startPage = startPage,
                    endPage = endPage,
                    text = chunkText,
                ),
            )
            if (endIdx >= wordEntries.size) break
            startIdx += step
        }

        return chunks
    }

    companion object {
        fun sha256(text: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = digest.digest(text.toByteArray(StandardCharsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
