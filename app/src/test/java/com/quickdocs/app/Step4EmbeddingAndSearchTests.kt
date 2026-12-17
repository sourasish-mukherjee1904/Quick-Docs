package com.quickdocs.app

import com.quickdocs.app.data.ai.DocumentChunker
import com.quickdocs.app.data.ai.FtsIndexManager
import com.quickdocs.app.data.ai.VectorCodec
import com.quickdocs.app.data.ai.WordPieceTokenizer
import com.quickdocs.app.data.local.entity.DocumentPageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

class Step4EmbeddingAndSearchTests {

    @Test
    fun wordPieceTokenizerProducesExpectedIdsAndTruncates() {
        val vocab = listOf(
            "[PAD]", "[UNK]", "[CLS]", "[SEP]",
            "phone", "in", "##voice", "motor", "##ola", "2025",
        ).joinToString("\n")
        val tokenizer = WordPieceTokenizer.fromStream(
            ByteArrayInputStream(vocab.toByteArray(StandardCharsets.UTF_8)),
        )

        val encoded = tokenizer.tokenize("Motorola phone invoice 2025!", maxSeqLen = 16)
        assertEquals(2L, encoded.inputIds.first()) // [CLS]
        assertEquals(3L, encoded.inputIds.last()) // [SEP]
        assertTrue(encoded.inputIds.contains(4L)) // phone
        assertTrue(encoded.inputIds.contains(5L)) // in
        assertTrue(encoded.inputIds.contains(6L)) // ##voice
        assertTrue(encoded.attentionMask.all { it == 1L })
    }

    @Test
    fun documentChunkerTracksPageBoundariesAndOverlap() {
        val page1Words = (1..200).joinToString(" ") { "p1word$it" }
        val page2Words = (1..200).joinToString(" ") { "p2word$it" }
        val pages = listOf(
            DocumentPageEntity(documentId = 1, pageNumber = 1, textContent = page1Words),
            DocumentPageEntity(documentId = 1, pageNumber = 2, textContent = page2Words),
        )

        val chunks = DocumentChunker(targetWordsPerChunk = 180, overlapWords = 35).chunkPages(pages)
        assertTrue(chunks.size >= 3)
        assertEquals(1, chunks.first().startPage)
        assertEquals(2, chunks.last().endPage)
        assertTrue(chunks.any { it.startPage == 1 && it.endPage == 2 })
    }

    @Test
    fun vectorCodecRoundTripsAndNormalizes() {
        val normalized = VectorCodec.l2Normalize(floatArrayOf(3f, 4f, 0f))
        assertEquals(0.6f, normalized[0], 1e-4f)
        assertEquals(0.8f, normalized[1], 1e-4f)
        assertEquals(1.0f, VectorCodec.dotProduct(normalized, normalized), 1e-4f)

        val bytes = VectorCodec.toByteArray(normalized)
        val decoded = VectorCodec.toFloatArray(bytes)
        assertEquals(normalized.size, decoded.size)
        assertEquals(normalized[0], decoded[0], 1e-6f)
        assertEquals(normalized[1], decoded[1], 1e-6f)
    }

    @Test
    fun ftsQueryBuilderSanitizesUnsafeSyntaxAndExpandsSynonyms() {
        assertNull(FtsIndexManager.buildSafeFtsQuery("   *** \"\" : () "))
        val query = FtsIndexManager.buildSafeFtsQuery("Find my Motorola phone's \"invoice\"!")!!
        assertTrue(query.contains("\"motorola\"*"))
        assertTrue(query.contains("\"phone\"*"))
        assertTrue(query.contains("\"mobile\"*"))
        assertTrue(query.contains("\"invoice\"*"))
        assertTrue(query.contains("\"bill\"*"))
    }
}
