package com.quickdocs.app.data.ai

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale

data class TokenizedInput(
    val inputIds: LongArray,
    val attentionMask: LongArray,
    val tokenTypeIds: LongArray,
)

class WordPieceTokenizer(
    private val vocab: Map<String, Int>,
) {
    private val clsId = vocab["[CLS]"] ?: 101
    private val sepId = vocab["[SEP]"] ?: 102
    private val unkId = vocab["[UNK]"] ?: 100
    private val padId = vocab["[PAD]"] ?: 0

    fun tokenize(text: String, maxSeqLen: Int = 256): TokenizedInput {
        val wordPieceIds = ArrayList<Int>(maxSeqLen)
        wordPieceIds.add(clsId)

        val cleaned = normalizeAndSplit(text)
        val maxContentTokens = (maxSeqLen - 2).coerceAtLeast(1)

        outer@ for (token in cleaned) {
            if (wordPieceIds.size - 1 >= maxContentTokens) break
            val pieces = wordPieceSplit(token)
            for (pieceId in pieces) {
                if (wordPieceIds.size - 1 >= maxContentTokens) break@outer
                wordPieceIds.add(pieceId)
            }
        }
        wordPieceIds.add(sepId)

        val seqLen = wordPieceIds.size
        val inputIds = LongArray(seqLen) { idx -> wordPieceIds[idx].toLong() }
        val attentionMask = LongArray(seqLen) { idx -> if (wordPieceIds[idx] != padId) 1L else 0L }
        val tokenTypeIds = LongArray(seqLen) { 0L }

        return TokenizedInput(
            inputIds = inputIds,
            attentionMask = attentionMask,
            tokenTypeIds = tokenTypeIds,
        )
    }

    private fun normalizeAndSplit(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val decomposed = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        val stripped = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                stripped.append(ch)
            }
        }

        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        for (ch in stripped.toString()) {
            when {
                ch.isWhitespace() -> {
                    if (current.isNotEmpty()) {
                        tokens.add(current.toString())
                        current.clear()
                    }
                }
                isPunctuation(ch) -> {
                    if (current.isNotEmpty()) {
                        tokens.add(current.toString())
                        current.clear()
                    }
                    tokens.add(ch.toString())
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) {
            tokens.add(current.toString())
        }
        return tokens
    }

    private fun wordPieceSplit(word: String): List<Int> {
        if (word.length > 100) return listOf(unkId)
        val subIds = mutableListOf<Int>()
        var start = 0
        var isBad = false

        while (start < word.length) {
            var end = word.length
            var matchedId: Int? = null
            while (start < end) {
                var sub = word.substring(start, end)
                if (start > 0) sub = "##$sub"
                val id = vocab[sub]
                if (id != null) {
                    matchedId = id
                    break
                }
                end--
            }
            if (matchedId == null) {
                isBad = true
                break
            }
            subIds.add(matchedId)
            start = end
        }
        return if (isBad) listOf(unkId) else subIds
    }

    private fun isPunctuation(ch: Char): Boolean {
        val code = ch.code
        if ((code in 33..47) || (code in 58..64) || (code in 91..96) || (code in 123..126)) {
            return true
        }
        val type = Character.getType(ch)
        return type == Character.CONNECTOR_PUNCTUATION.toInt() ||
            type == Character.DASH_PUNCTUATION.toInt() ||
            type == Character.START_PUNCTUATION.toInt() ||
            type == Character.END_PUNCTUATION.toInt() ||
            type == Character.OTHER_PUNCTUATION.toInt() ||
            type == Character.INITIAL_QUOTE_PUNCTUATION.toInt() ||
            type == Character.FINAL_QUOTE_PUNCTUATION.toInt()
    }

    companion object {
        fun fromStream(inputStream: InputStream): WordPieceTokenizer {
            val map = HashMap<String, Int>(32_000)
            BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).useLines { lines ->
                lines.forEachIndexed { index, token ->
                    map[token] = index
                }
            }
            return WordPieceTokenizer(map)
        }
    }
}
