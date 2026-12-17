package com.quickdocs.app.data.ai

import com.quickdocs.app.data.extraction.RepresentativeTextSelector
import com.quickdocs.app.data.extraction.TextLimits
import com.quickdocs.app.data.local.dao.DocumentChunkDao
import com.quickdocs.app.data.local.entity.DocumentChunkEntity
import com.quickdocs.app.data.local.entity.DocumentEntity
import com.quickdocs.app.data.local.entity.DocumentMetadataEntity
import com.quickdocs.app.data.local.entity.DocumentPageEntity
import com.quickdocs.app.data.local.entity.SavedLinkEntity
import java.net.URI

object SavedLinkTextBuilder {

    fun buildEmbeddingText(link: SavedLinkEntity): String {
        val parts = buildList {
            if (link.title.isNotBlank()) add("Title: ${link.title}")
            if (link.siteName.isNotBlank()) add("Platform: ${link.siteName}")
            link.creatorName?.takeIf { it.isNotBlank() }?.let { add("Creator: $it") }
            link.extractedDescription?.takeIf { it.isNotBlank() }?.let { add("Extracted description: $it") }
            link.userDescription?.takeIf { it.isNotBlank() }?.let { add("User description: $it") }
        }
        return parts.joinToString("\n").trim()
    }

    fun extractUrlTokens(url: String): String {
        return runCatching {
            val uri = URI(url)
            listOfNotNull(uri.host, uri.path)
                .joinToString(" ")
                .replace(Regex("[^A-Za-z0-9]+"), " ")
                .trim()
        }.getOrDefault("")
    }
}

class EmbeddingIndexer(
    private val embedder: MiniLmEmbedder,
    private val chunker: DocumentChunker,
    private val chunkDao: DocumentChunkDao,
    private val ftsIndexManager: FtsIndexManager,
) {

    suspend fun indexDocumentContentAndFts(
        document: DocumentEntity,
        pages: List<DocumentPageEntity>,
        metadata: DocumentMetadataEntity?,
    ) {
        val now = System.currentTimeMillis()
        val combinedBody = RepresentativeTextSelector.truncateUnicodeSafe(
            pages.joinToString("\n\n") { it.textContent },
            TextLimits.MAX_EXTRACTED_TEXT_CHARS,
        )
        val cappedDescription = RepresentativeTextSelector.enforceUserDescriptionLimit(
            document.userDescription,
        )
        val metadataText = formatMetadataForSearch(document, metadata)

        // 1. Update CONTENT embeddings only if text hash changed.
        if (combinedBody.isNotBlank()) {
            val contentHash = DocumentChunker.sha256("${document.displayName}\n$combinedBody")
            val existingHash = chunkDao.getHashForSource(document.id, DocumentChunkEntity.SOURCE_CONTENT)
            if (existingHash != contentHash) {
                val chunks = chunker.chunkPages(pages)
                val entities = ArrayList<DocumentChunkEntity>(chunks.size)
                for (chunk in chunks) {
                    val textToEmbed = if (chunk.chunkIndex == 0) {
                        "${document.displayName}\n${chunk.text}"
                    } else {
                        chunk.text
                    }
                    val vector = embedder.embed(textToEmbed)
                    entities.add(
                        DocumentChunkEntity(
                            documentId = document.id,
                            sourceType = DocumentChunkEntity.SOURCE_CONTENT,
                            chunkIndex = chunk.chunkIndex,
                            startPage = chunk.startPage,
                            endPage = chunk.endPage,
                            textContent = chunk.text,
                            contentHash = contentHash,
                            embeddingBlob = VectorCodec.toByteArray(vector),
                            updatedAt = now,
                        ),
                    )
                }
                chunkDao.replaceSourceChunks(document.id, DocumentChunkEntity.SOURCE_CONTENT, entities)
            }
        } else {
            chunkDao.deleteBySource(document.id, DocumentChunkEntity.SOURCE_CONTENT)
        }

        // 2. Sync optional DESCRIPTION embedding independently if present.
        syncDescriptionChunkInternal(document.id, cappedDescription, now)

        // 3. Sync SQLite FTS5 virtual table row (combined searchable text <= ~1,500 chars + metadata).
        ftsIndexManager.upsertDocument(
            documentId = document.id,
            title = "${document.displayName} ${document.relativePath}",
            description = cappedDescription.orEmpty(),
            metadata = metadataText,
            body = combinedBody,
        )
    }

    suspend fun updateUserDescriptionOnly(document: DocumentEntity) {
        val now = System.currentTimeMillis()
        val cappedDescription = RepresentativeTextSelector.enforceUserDescriptionLimit(
            document.userDescription,
        )
        syncDescriptionChunkInternal(document.id, cappedDescription, now)
        if (ftsIndexManager.hasFtsEntry(document.id)) {
            ftsIndexManager.updateDescription(document.id, cappedDescription.orEmpty())
        } else {
            ftsIndexManager.upsertDocument(
                documentId = document.id,
                title = "${document.displayName} ${document.relativePath}",
                description = cappedDescription.orEmpty(),
                metadata = document.documentCategory.orEmpty(),
                body = RepresentativeTextSelector.truncateUnicodeSafe(
                    document.textPreview.orEmpty(),
                    TextLimits.MAX_EXTRACTED_TEXT_CHARS,
                ),
            )
        }
    }

    private suspend fun syncDescriptionChunkInternal(
        documentId: Long,
        description: String?,
        now: Long,
    ) {
        val clean = RepresentativeTextSelector.enforceUserDescriptionLimit(description).orEmpty()
        if (clean.isEmpty()) {
            chunkDao.deleteBySource(documentId, DocumentChunkEntity.SOURCE_DESCRIPTION)
            return
        }
        val hash = DocumentChunker.sha256(clean)
        val existingHash = chunkDao.getHashForSource(documentId, DocumentChunkEntity.SOURCE_DESCRIPTION)
        if (existingHash == hash) return

        val vector = embedder.embed(clean)
        chunkDao.replaceSourceChunks(
            documentId = documentId,
            sourceType = DocumentChunkEntity.SOURCE_DESCRIPTION,
            chunks = listOf(
                DocumentChunkEntity(
                    documentId = documentId,
                    sourceType = DocumentChunkEntity.SOURCE_DESCRIPTION,
                    chunkIndex = 0,
                    startPage = 1,
                    endPage = 1,
                    textContent = clean,
                    contentHash = hash,
                    embeddingBlob = VectorCodec.toByteArray(vector),
                    updatedAt = now,
                ),
            ),
        )
    }

    private fun formatMetadataForSearch(
        doc: DocumentEntity,
        meta: DocumentMetadataEntity?,
    ): String {
        if (meta == null) return doc.documentCategory.orEmpty()
        return listOfNotNull(
            meta.category ?: doc.documentCategory,
            meta.datesJoined,
            meta.amountsJoined,
            meta.invoiceNumbersJoined,
            meta.policyNumbersJoined,
            meta.organisationsJoined,
            meta.personNamesJoined,
            meta.productNamesJoined,
            meta.keywordsJoined,
        ).joinToString(" ")
    }

    /**
     * Generates and returns updated (contentHash, embeddingBlob) using the shared MiniLM model
     * whenever the SavedLink's searchable text has changed, and updates SQLite links_fts.
     */
    suspend fun indexSavedLinkAndFts(link: SavedLinkEntity): Pair<String?, ByteArray?> {
        val embeddingText = SavedLinkTextBuilder.buildEmbeddingText(link)
        val urlTokens = SavedLinkTextBuilder.extractUrlTokens(link.normalizedUrl)

        ftsIndexManager.upsertSavedLink(
            linkId = link.id,
            title = link.title,
            siteName = link.siteName,
            creatorName = link.creatorName.orEmpty(),
            extractedDescription = link.extractedDescription.orEmpty(),
            userDescription = link.userDescription.orEmpty(),
            urlTokens = urlTokens,
        )

        if (embeddingText.isBlank()) {
            return null to null
        }

        val hash = DocumentChunker.sha256(embeddingText)
        if (link.contentHash == hash && link.embeddingBlob != null) {
            return link.contentHash to link.embeddingBlob
        }

        val vector = embedder.embed(embeddingText)
        return hash to VectorCodec.toByteArray(vector)
    }

    suspend fun removeSavedLinkFromIndex(linkId: Long) {
        ftsIndexManager.deleteSavedLink(linkId)
    }
}
