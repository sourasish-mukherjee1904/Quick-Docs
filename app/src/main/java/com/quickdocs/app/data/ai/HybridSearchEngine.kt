package com.quickdocs.app.data.ai

import com.quickdocs.app.data.local.dao.DocumentChunkDao
import com.quickdocs.app.data.local.dao.DocumentDao
import com.quickdocs.app.data.local.dao.SavedLinkDao
import com.quickdocs.app.data.local.entity.DocumentChunkEntity
import com.quickdocs.app.data.local.entity.DocumentEntity
import com.quickdocs.app.data.local.entity.SavedLinkEntity
import com.quickdocs.app.ui.state.SearchContentFilter
import com.quickdocs.app.ui.state.SearchSensitivity
import java.util.Locale
import kotlin.math.abs

enum class RelevanceBand(val label: String) {
    STRONG("Strong match"),
    GOOD("Good match"),
    RELATED("Related match"),
}

data class HybridSearchResult(
    val document: DocumentEntity,
    val relevanceBand: RelevanceBand,
    val matchedPage: Int? = null,
    val matchedSnippet: String? = null,
    val matchSignals: List<String> = emptyList(),
)

sealed interface UnifiedSearchResult {
    val relevanceBand: RelevanceBand
    val matchedSnippet: String?
    val matchSignals: List<String>

    data class DocumentResult(
        val result: HybridSearchResult,
    ) : UnifiedSearchResult {
        override val relevanceBand: RelevanceBand get() = result.relevanceBand
        override val matchedSnippet: String? get() = result.matchedSnippet
        override val matchSignals: List<String> get() = result.matchSignals
    }

    data class LinkResult(
        val link: SavedLinkEntity,
        override val relevanceBand: RelevanceBand,
        override val matchedSnippet: String? = null,
        override val matchSignals: List<String> = emptyList(),
    ) : UnifiedSearchResult
}

/**
 * Combines all-MiniLM-L6-v2 semantic vector similarity, SQLite FTS5 keyword search,
 * user-description vectors, and metadata signals across both Documents and Saved Links.
 */
class HybridSearchEngine(
    private val embedder: MiniLmEmbedder,
    private val chunkDao: DocumentChunkDao,
    private val documentDao: DocumentDao,
    private val savedLinkDao: SavedLinkDao,
    private val ftsIndexManager: FtsIndexManager,
) {

    suspend fun search(
        query: String,
        sensitivity: SearchSensitivity,
    ): List<HybridSearchResult> {
        return searchUnified(
            query = query,
            sensitivity = sensitivity,
            contentFilter = SearchContentFilter.DOCUMENTS,
        ).mapNotNull { item ->
            (item as? UnifiedSearchResult.DocumentResult)?.result
        }
    }

    suspend fun searchUnified(
        query: String,
        sensitivity: SearchSensitivity,
        contentFilter: SearchContentFilter = SearchContentFilter.ALL,
    ): List<UnifiedSearchResult> {
        val trimmed = query.trim()
        val includeDocs = contentFilter == SearchContentFilter.ALL || contentFilter == SearchContentFilter.DOCUMENTS
        val includeLinks = contentFilter == SearchContentFilter.ALL || contentFilter == SearchContentFilter.LINKS

        if (trimmed.isEmpty()) {
            val emptyState = mutableListOf<Pair<Long, UnifiedSearchResult>>()
            if (includeDocs) {
                documentDao.getAllDocumentsSnapshot().forEach { doc ->
                    emptyState.add(
                        doc.lastModified to UnifiedSearchResult.DocumentResult(
                            HybridSearchResult(
                                document = doc,
                                relevanceBand = RelevanceBand.GOOD,
                                matchedSnippet = doc.userDescription ?: doc.textPreview,
                            ),
                        ),
                    )
                }
            }
            if (includeLinks) {
                savedLinkDao.getAllLinksSnapshot().forEach { link ->
                    emptyState.add(
                        link.createdAt to UnifiedSearchResult.LinkResult(
                            link = link,
                            relevanceBand = RelevanceBand.GOOD,
                            matchedSnippet = link.userDescription ?: link.extractedDescription,
                        ),
                    )
                }
            }
            return emptyState.sortedByDescending { it.first }.map { it.second }
        }

        val queryLower = trimmed.lowercase(Locale.ROOT)
        val queryTerms = queryLower.split(Regex("\\s+")).filter { it.length >= 2 }

        // Single shared MiniLM embedding inference for the user query.
        val queryVector = embedder.embed(trimmed)

        val semanticMinThreshold = when (sensitivity) {
            SearchSensitivity.HIGH_MATCH -> 0.35f
            SearchSensitivity.LOW_MATCH -> 0.16f
        }

        val scored = mutableListOf<Pair<Double, UnifiedSearchResult>>()

        if (includeDocs) {
            scoreDocuments(
                trimmed = trimmed,
                queryTerms = queryTerms,
                queryVector = queryVector,
                sensitivity = sensitivity,
                semanticMinThreshold = semanticMinThreshold,
                outScored = scored,
            )
        }

        if (includeLinks) {
            scoreSavedLinks(
                trimmed = trimmed,
                queryTerms = queryTerms,
                queryVector = queryVector,
                sensitivity = sensitivity,
                semanticMinThreshold = semanticMinThreshold,
                outScored = scored,
            )
        }

        return scored
            .sortedByDescending { it.first }
            .map { it.second }
    }

    private suspend fun scoreDocuments(
        trimmed: String,
        queryTerms: List<String>,
        queryVector: FloatArray,
        sensitivity: SearchSensitivity,
        semanticMinThreshold: Float,
        outScored: MutableList<Pair<Double, UnifiedSearchResult>>,
    ) {
        val allDocs = documentDao.getAllDocumentsSnapshot()
        if (allDocs.isEmpty()) return

        val ftsHits = ftsIndexManager.search(trimmed, limit = 60).associateBy { it.documentId }
        val chunksByDoc = chunkDao.getAllChunks().groupBy { it.documentId }

        for (doc in allDocs) {
            val docChunks = chunksByDoc[doc.id].orEmpty()
            var bestContentSim = -1f
            var bestContentChunk: DocumentChunkEntity? = null
            var bestDescSim = -1f

            for (chunk in docChunks) {
                val vec = VectorCodec.toFloatArray(chunk.embeddingBlob)
                val sim = VectorCodec.dotProduct(queryVector, vec)
                when (chunk.sourceType) {
                    DocumentChunkEntity.SOURCE_CONTENT -> {
                        if (sim > bestContentSim) {
                            bestContentSim = sim
                            bestContentChunk = chunk
                        }
                    }
                    DocumentChunkEntity.SOURCE_DESCRIPTION -> {
                        if (sim > bestDescSim) bestDescSim = sim
                    }
                }
            }

            val combinedSemantic = maxOf(
                bestContentSim,
                if (bestDescSim > 0f) bestDescSim * 1.08f else -1f,
            )

            val ftsHit = ftsHits[doc.id]
            val ftsNormalized = normalizeBm25(ftsHit?.bm25Score)

            val nameLower = doc.displayName.lowercase(Locale.ROOT)
            val categoryLower = doc.documentCategory?.lowercase(Locale.ROOT).orEmpty()
            val descLower = doc.userDescription?.lowercase(Locale.ROOT).orEmpty()
            val exactMetaHits = queryTerms.count { term ->
                nameLower.contains(term) || categoryLower.contains(term) || descLower.contains(term)
            }
            val metaBoost = if (queryTerms.isNotEmpty()) {
                (exactMetaHits.toFloat() / queryTerms.size) * 0.45f
            } else {
                0f
            }

            val passesSemantic = combinedSemantic >= semanticMinThreshold
            val passesKeyword = when (sensitivity) {
                SearchSensitivity.HIGH_MATCH -> ftsHit != null && (ftsNormalized >= 0.40f || exactMetaHits == queryTerms.size)
                SearchSensitivity.LOW_MATCH -> ftsHit != null || exactMetaHits > 0
            }

            if (!passesSemantic && !passesKeyword) continue

            val signals = buildList {
                if (passesSemantic) add("Semantic")
                if (ftsHit != null) add("Keyword")
                if (bestDescSim >= semanticMinThreshold || (descLower.isNotEmpty() && exactMetaHits > 0)) add("Description")
                if (exactMetaHits > 0) add("Metadata")
            }

            val totalScore = (combinedSemantic.coerceAtLeast(0f) * 0.65) +
                (ftsNormalized * 0.40) +
                metaBoost

            val band = computeBand(combinedSemantic, ftsHit != null, exactMetaHits, queryTerms.size)

            val snippet = when {
                ftsHit?.snippet?.isNotBlank() == true -> ftsHit.snippet
                bestDescSim >= bestContentSim && !doc.userDescription.isNullOrBlank() -> doc.userDescription
                bestContentChunk != null -> bestContentChunk.textContent.take(200).trimEnd() +
                    if (bestContentChunk.textContent.length > 200) "…" else ""
                else -> doc.textPreview
            }

            val matchedPage = if (bestContentChunk != null && bestContentSim >= semanticMinThreshold) {
                bestContentChunk.startPage
            } else {
                null
            }

            outScored.add(
                totalScore to UnifiedSearchResult.DocumentResult(
                    HybridSearchResult(
                        document = doc,
                        relevanceBand = band,
                        matchedPage = matchedPage,
                        matchedSnippet = snippet,
                        matchSignals = signals.distinct(),
                    ),
                ),
            )
        }
    }

    private suspend fun scoreSavedLinks(
        trimmed: String,
        queryTerms: List<String>,
        queryVector: FloatArray,
        sensitivity: SearchSensitivity,
        semanticMinThreshold: Float,
        outScored: MutableList<Pair<Double, UnifiedSearchResult>>,
    ) {
        val allLinks = savedLinkDao.getAllLinksSnapshot()
        if (allLinks.isEmpty()) return

        val ftsHits = ftsIndexManager.searchSavedLinks(trimmed, limit = 60).associateBy { it.linkId }

        for (link in allLinks) {
            val semanticSim = link.embeddingBlob?.let { blob ->
                val vec = VectorCodec.toFloatArray(blob)
                VectorCodec.dotProduct(queryVector, vec)
            } ?: -1f

            val ftsHit = ftsHits[link.id]
            val ftsNormalized = normalizeBm25(ftsHit?.bm25Score)

            val titleLower = link.title.lowercase(Locale.ROOT)
            val siteLower = link.siteName.lowercase(Locale.ROOT)
            val creatorLower = link.creatorName?.lowercase(Locale.ROOT).orEmpty()
            val userDescLower = link.userDescription?.lowercase(Locale.ROOT).orEmpty()
            val extractedLower = link.extractedDescription?.lowercase(Locale.ROOT).orEmpty()
            val urlLower = link.normalizedUrl.lowercase(Locale.ROOT)

            val exactMetaHits = queryTerms.count { term ->
                titleLower.contains(term) ||
                    siteLower.contains(term) ||
                    creatorLower.contains(term) ||
                    userDescLower.contains(term) ||
                    urlLower.contains(term)
            }
            val metaBoost = if (queryTerms.isNotEmpty()) {
                (exactMetaHits.toFloat() / queryTerms.size) * 0.45f
            } else {
                0f
            }

            val passesSemantic = semanticSim >= semanticMinThreshold
            val passesKeyword = when (sensitivity) {
                SearchSensitivity.HIGH_MATCH -> ftsHit != null && (ftsNormalized >= 0.40f || exactMetaHits == queryTerms.size)
                SearchSensitivity.LOW_MATCH -> ftsHit != null || exactMetaHits > 0
            }

            if (!passesSemantic && !passesKeyword) continue

            val signals = buildList {
                if (passesSemantic) add("Semantic")
                if (ftsHit != null) add("Keyword")
                if (userDescLower.isNotEmpty() && (queryTerms.any { userDescLower.contains(it) } || semanticSim >= semanticMinThreshold)) {
                    add("Description")
                }
                if (exactMetaHits > 0 || queryTerms.any { extractedLower.contains(it) }) {
                    add("Metadata")
                }
            }

            val totalScore = (semanticSim.coerceAtLeast(0f) * 0.65) +
                (ftsNormalized * 0.40) +
                metaBoost

            val band = computeBand(semanticSim, ftsHit != null, exactMetaHits, queryTerms.size)

            val snippet = when {
                ftsHit?.snippet?.isNotBlank() == true -> ftsHit.snippet
                !link.userDescription.isNullOrBlank() -> link.userDescription
                !link.extractedDescription.isNullOrBlank() -> link.extractedDescription.take(200).trimEnd() +
                    if (link.extractedDescription.length > 200) "…" else ""
                else -> link.originalUrl
            }

            outScored.add(
                totalScore to UnifiedSearchResult.LinkResult(
                    link = link,
                    relevanceBand = band,
                    matchedSnippet = snippet,
                    matchSignals = signals.distinct(),
                ),
            )
        }
    }

    private fun normalizeBm25(bm25Score: Double?): Float {
        if (bm25Score == null) return 0f
        val magnitude = abs(bm25Score).coerceIn(0.1, 15.0)
        return (magnitude / (magnitude + 2.5)).toFloat()
    }

    private fun computeBand(
        semanticSim: Float,
        hasFtsHit: Boolean,
        exactMetaHits: Int,
        queryTermCount: Int,
    ): RelevanceBand = when {
        semanticSim >= 0.46f || (hasFtsHit && semanticSim >= 0.30f) || (exactMetaHits == queryTermCount && queryTermCount > 0) ->
            RelevanceBand.STRONG
        semanticSim >= 0.30f || hasFtsHit ->
            RelevanceBand.GOOD
        else ->
            RelevanceBand.RELATED
    }
}
