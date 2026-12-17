package com.quickdocs.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "documents",
    foreignKeys = [
        ForeignKey(
            entity = IndexedFolderEntity::class,
            parentColumns = ["treeUri"],
            childColumns = ["folderTreeUri"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["contentUri"], unique = true),
        Index(value = ["folderTreeUri"]),
        Index(value = ["status"]),
        Index(value = ["lastModified"]),
    ],
)
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val contentUri: String,
    val folderTreeUri: String,
    val displayName: String,
    val relativePath: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val documentFormat: DocumentFormat,
    val documentCategory: String? = null,
    val userDescription: String? = null,
    val pageCount: Int? = null,
    val textLength: Int = 0,
    val textPreview: String? = null,
    val extractionMethod: String? = null,
    val isRepresentativeSample: Boolean = false,
    val status: IndexingStatus = IndexingStatus.DISCOVERED,
    val errorMessage: String? = null,
    val discoveredAt: Long,
    val lastScannedAt: Long,
    val indexedAt: Long? = null,
)
