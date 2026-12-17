package com.quickdocs.app.data.repository

import com.quickdocs.app.data.ai.EmbeddingIndexer
import com.quickdocs.app.data.extraction.RepresentativeTextSelector
import com.quickdocs.app.data.links.ExtractedLinkMetadata
import com.quickdocs.app.data.links.LinkMetadataExtractor
import com.quickdocs.app.data.links.ThumbnailCacheManager
import com.quickdocs.app.data.links.UrlSecurityValidator
import com.quickdocs.app.data.links.UrlValidationResult
import com.quickdocs.app.data.links.ValidatedUrl
import com.quickdocs.app.data.local.dao.SavedLinkDao
import com.quickdocs.app.data.local.entity.LinkMetadataLimits
import com.quickdocs.app.data.local.entity.SavedLinkContentType
import com.quickdocs.app.data.local.entity.SavedLinkEntity
import com.quickdocs.app.data.local.entity.SavedLinkMetadataStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

sealed interface LinkPreviewOutcome {
    data class InvalidUrl(val reason: String) : LinkPreviewOutcome
    data class DuplicateFound(val existingLink: SavedLinkEntity) : LinkPreviewOutcome
    data class PreviewReady(
        val validatedUrl: ValidatedUrl,
        val extracted: ExtractedLinkMetadata,
    ) : LinkPreviewOutcome
}

sealed interface SaveLinkOutcome {
    data class InvalidUrl(val reason: String) : SaveLinkOutcome
    data class DuplicateFound(val existingLink: SavedLinkEntity) : SaveLinkOutcome
    data class Saved(val link: SavedLinkEntity) : SaveLinkOutcome
}

class SavedLinkRepository(
    private val savedLinkDao: SavedLinkDao,
    private val metadataExtractor: LinkMetadataExtractor,
    private val thumbnailCacheManager: ThumbnailCacheManager,
    private val embeddingIndexer: EmbeddingIndexer,
) {

    fun observeAllLinks(): Flow<List<SavedLinkEntity>> = savedLinkDao.observeAllLinks()

    fun observeLinkById(linkId: Long): Flow<SavedLinkEntity?> = savedLinkDao.observeLinkById(linkId)

    fun observeLinkCount(): Flow<Int> = savedLinkDao.observeLinkCount()

    suspend fun inspectAndFetchMetadata(rawUrl: String): LinkPreviewOutcome = withContext(Dispatchers.IO) {
        val validation = UrlSecurityValidator.validateSyntaxAndHost(rawUrl)
        if (validation !is UrlValidationResult.Valid) {
            return@withContext LinkPreviewOutcome.InvalidUrl((validation as UrlValidationResult.Invalid).reason)
        }

        val validated = validation.url
        val existing = savedLinkDao.findByNormalizedUrl(validated.normalizedUrl)
        if (existing != null) {
            return@withContext LinkPreviewOutcome.DuplicateFound(existing)
        }

        val extracted = metadataExtractor.extract(validated)
        LinkPreviewOutcome.PreviewReady(validatedUrl = validated, extracted = extracted)
    }

    suspend fun saveLink(
        validatedUrl: ValidatedUrl,
        titleInput: String,
        userDescriptionInput: String?,
        extracted: ExtractedLinkMetadata,
    ): SaveLinkOutcome = withContext(Dispatchers.IO) {
        val existing = savedLinkDao.findByNormalizedUrl(validatedUrl.normalizedUrl)
        if (existing != null) {
            return@withContext SaveLinkOutcome.DuplicateFound(existing)
        }

        val now = System.currentTimeMillis()
        val cappedTitle = enforceCharLimit(titleInput, LinkMetadataLimits.MAX_TITLE_CHARS)
            .ifBlank { enforceCharLimit(extracted.title, LinkMetadataLimits.MAX_TITLE_CHARS) }
            .ifBlank { validatedUrl.cleanDomain }
        val cappedUserDesc = RepresentativeTextSelector.truncateUnicodeSafe(
            userDescriptionInput?.trim().orEmpty(),
            LinkMetadataLimits.MAX_USER_DESCRIPTION_CHARS,
        ).ifBlank { null }
        val cappedExtractedDesc = extracted.extractedDescription?.let {
            enforceCharLimit(it, LinkMetadataLimits.MAX_EXTRACTED_DESCRIPTION_CHARS).ifBlank { null }
        }
        val cappedSiteName = enforceCharLimit(extracted.siteName, LinkMetadataLimits.MAX_SITE_NAME_CHARS)
            .ifBlank { validatedUrl.cleanDomain }
        val cappedCreator = extracted.creatorName?.let {
            enforceCharLimit(it, LinkMetadataLimits.MAX_CREATOR_CHARS).ifBlank { null }
        }

        val localThumb = thumbnailCacheManager.cacheThumbnail(
            normalizedUrl = validatedUrl.normalizedUrl,
            thumbnailUrl = extracted.thumbnailUrl,
        )

        val initialEntity = SavedLinkEntity(
            originalUrl = validatedUrl.originalUrl,
            normalizedUrl = validatedUrl.normalizedUrl,
            title = cappedTitle,
            userDescription = cappedUserDesc,
            extractedDescription = cappedExtractedDesc,
            siteName = cappedSiteName,
            creatorName = cappedCreator,
            thumbnailUrl = extracted.thumbnailUrl,
            thumbnailLocalPath = localThumb,
            contentType = extracted.contentType,
            metadataStatus = extracted.metadataStatus,
            createdAt = now,
            updatedAt = now,
        )

        val insertedId = savedLinkDao.insert(initialEntity)
        val saved = initialEntity.copy(id = insertedId)
        val (hash, embeddingBlob) = embeddingIndexer.indexSavedLinkAndFts(saved)
        val indexed = saved.copy(contentHash = hash, embeddingBlob = embeddingBlob)
        savedLinkDao.update(indexed)
        SaveLinkOutcome.Saved(indexed)
    }

    suspend fun saveManualOfflineLink(
        rawUrl: String,
        titleOverride: String? = null,
        userDescriptionInput: String? = null,
    ): SaveLinkOutcome = withContext(Dispatchers.IO) {
        val validation = UrlSecurityValidator.validateSyntaxAndHost(rawUrl)
        if (validation !is UrlValidationResult.Valid) {
            return@withContext SaveLinkOutcome.InvalidUrl((validation as UrlValidationResult.Invalid).reason)
        }
        val validated = validation.url
        val existing = savedLinkDao.findByNormalizedUrl(validated.normalizedUrl)
        if (existing != null) {
            return@withContext SaveLinkOutcome.DuplicateFound(existing)
        }
        val contentType = if (validated.isYouTube) SavedLinkContentType.YOUTUBE else SavedLinkContentType.WEBSITE
        val fallback = metadataExtractor.fallbackMetadata(validated, contentType = contentType)
            .copy(metadataStatus = SavedLinkMetadataStatus.PENDING)
        saveLink(
            validatedUrl = validated,
            titleInput = titleOverride?.trim().orEmpty().ifBlank { fallback.title },
            userDescriptionInput = userDescriptionInput,
            extracted = fallback,
        )
    }

    suspend fun updateTitleAndDescription(
        linkId: Long,
        newTitle: String,
        newUserDescription: String?,
    ): SavedLinkEntity? = withContext(Dispatchers.IO) {
        val existing = savedLinkDao.getLinkById(linkId) ?: return@withContext null
        val cappedTitle = enforceCharLimit(newTitle, LinkMetadataLimits.MAX_TITLE_CHARS)
            .ifBlank { existing.siteName }
        val cappedDesc = RepresentativeTextSelector.truncateUnicodeSafe(
            newUserDescription?.trim().orEmpty(),
            LinkMetadataLimits.MAX_USER_DESCRIPTION_CHARS,
        ).ifBlank { null }

        val updated = existing.copy(
            title = cappedTitle,
            userDescription = cappedDesc,
            updatedAt = System.currentTimeMillis(),
        )
        val (hash, blob) = embeddingIndexer.indexSavedLinkAndFts(updated)
        val finalized = updated.copy(contentHash = hash, embeddingBlob = blob)
        savedLinkDao.update(finalized)
        finalized
    }

    suspend fun refreshMetadata(linkId: Long): Result<SavedLinkEntity> = withContext(Dispatchers.IO) {
        val existing = savedLinkDao.getLinkById(linkId)
            ?: return@withContext Result.failure(IllegalStateException("Saved link not found."))

        val validation = UrlSecurityValidator.validateSyntaxAndHost(existing.originalUrl)
        if (validation !is UrlValidationResult.Valid) {
            return@withContext Result.failure(IllegalArgumentException((validation as UrlValidationResult.Invalid).reason))
        }
        val validated = validation.url
        val extracted = metadataExtractor.extract(validated)

        val localThumb = if (extracted.thumbnailUrl != null) {
            thumbnailCacheManager.cacheThumbnail(validated.normalizedUrl, extracted.thumbnailUrl)
                ?: existing.thumbnailLocalPath
        } else {
            existing.thumbnailLocalPath
        }

        val shouldReplaceTitle = existing.metadataStatus == SavedLinkMetadataStatus.PENDING ||
            existing.metadataStatus == SavedLinkMetadataStatus.FAILED ||
            existing.title.equals(validated.cleanDomain, ignoreCase = true)

        val nextTitle = if (shouldReplaceTitle && extracted.metadataStatus != SavedLinkMetadataStatus.FAILED) {
            enforceCharLimit(extracted.title, LinkMetadataLimits.MAX_TITLE_CHARS).ifBlank { existing.title }
        } else {
            existing.title
        }

        val updated = existing.copy(
            title = nextTitle,
            extractedDescription = extracted.extractedDescription ?: existing.extractedDescription,
            siteName = enforceCharLimit(extracted.siteName, LinkMetadataLimits.MAX_SITE_NAME_CHARS)
                .ifBlank { existing.siteName },
            creatorName = extracted.creatorName ?: existing.creatorName,
            thumbnailUrl = extracted.thumbnailUrl ?: existing.thumbnailUrl,
            thumbnailLocalPath = localThumb,
            contentType = extracted.contentType,
            metadataStatus = extracted.metadataStatus,
            updatedAt = System.currentTimeMillis(),
        )
        val (hash, blob) = embeddingIndexer.indexSavedLinkAndFts(updated)
        val finalized = updated.copy(contentHash = hash, embeddingBlob = blob)
        savedLinkDao.update(finalized)
        Result.success(finalized)
    }

    suspend fun deleteLink(linkId: Long) = withContext(Dispatchers.IO) {
        val existing = savedLinkDao.getLinkById(linkId)
        if (existing != null) {
            thumbnailCacheManager.deleteThumbnail(existing.thumbnailLocalPath)
        }
        embeddingIndexer.removeSavedLinkFromIndex(linkId)
        savedLinkDao.deleteById(linkId)
    }

    suspend fun ensureAllLinksIndexed() = withContext(Dispatchers.IO) {
        savedLinkDao.getLinksNeedingEmbeddings().forEach { link ->
            val (hash, blob) = embeddingIndexer.indexSavedLinkAndFts(link)
            savedLinkDao.update(link.copy(contentHash = hash, embeddingBlob = blob))
        }
    }

    private fun enforceCharLimit(raw: String, maxChars: Int): String {
        val normalized = raw.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty()) return ""
        return RepresentativeTextSelector.truncateUnicodeSafe(normalized, maxChars)
    }
}
