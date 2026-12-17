package com.quickdocs.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "document_chunks",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["documentId"]),
        Index(value = ["documentId", "sourceType", "chunkIndex"]),
    ],
)
data class DocumentChunkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val documentId: Long,
    val sourceType: String, // CONTENT | DESCRIPTION | SUMMARY
    val chunkIndex: Int,
    val startPage: Int,
    val endPage: Int,
    val textContent: String,
    val contentHash: String,
    val embeddingBlob: ByteArray,
    val updatedAt: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DocumentChunkEntity) return false
        return id == other.id &&
            documentId == other.documentId &&
            sourceType == other.sourceType &&
            chunkIndex == other.chunkIndex &&
            contentHash == other.contentHash
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + documentId.hashCode()
        result = 31 * result + sourceType.hashCode()
        result = 31 * result + chunkIndex
        result = 31 * result + contentHash.hashCode()
        return result
    }

    companion object {
        const val SOURCE_CONTENT = "CONTENT"
        const val SOURCE_DESCRIPTION = "DESCRIPTION"
    }
}
