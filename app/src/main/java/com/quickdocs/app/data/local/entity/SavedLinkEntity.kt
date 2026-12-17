package com.quickdocs.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object LinkMetadataLimits {
    const val MAX_EXTRACTED_DESCRIPTION_CHARS = 1_000
    const val MAX_USER_DESCRIPTION_CHARS = 500
    const val MAX_TITLE_CHARS = 300
    const val MAX_CREATOR_CHARS = 150
    const val MAX_SITE_NAME_CHARS = 100
}

enum class SavedLinkContentType(val label: String) {
    YOUTUBE("YouTube"),
    WEBSITE("Website"),
    ARTICLE("Article"),
}

enum class SavedLinkMetadataStatus(val label: String) {
    PENDING("Pending"),
    SUCCESS("Extracted"),
    PARTIAL("Partial"),
    FAILED("Failed"),
}

@Entity(
    tableName = "saved_links",
    indices = [
        Index(value = ["normalizedUrl"], unique = true),
        Index(value = ["createdAt"]),
    ],
)
data class SavedLinkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val originalUrl: String,
    val normalizedUrl: String,
    val title: String,
    val userDescription: String? = null,
    val extractedDescription: String? = null,
    val siteName: String,
    val creatorName: String? = null,
    val thumbnailUrl: String? = null,
    val thumbnailLocalPath: String? = null,
    val contentType: SavedLinkContentType = SavedLinkContentType.WEBSITE,
    val metadataStatus: SavedLinkMetadataStatus = SavedLinkMetadataStatus.PENDING,
    val contentHash: String? = null,
    val embeddingBlob: ByteArray? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SavedLinkEntity) return false
        return id == other.id &&
            normalizedUrl == other.normalizedUrl &&
            title == other.title &&
            userDescription == other.userDescription &&
            extractedDescription == other.extractedDescription &&
            siteName == other.siteName &&
            creatorName == other.creatorName &&
            thumbnailUrl == other.thumbnailUrl &&
            thumbnailLocalPath == other.thumbnailLocalPath &&
            contentType == other.contentType &&
            metadataStatus == other.metadataStatus &&
            contentHash == other.contentHash &&
            createdAt == other.createdAt &&
            updatedAt == other.updatedAt
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + normalizedUrl.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + updatedAt.hashCode()
        return result
    }
}
