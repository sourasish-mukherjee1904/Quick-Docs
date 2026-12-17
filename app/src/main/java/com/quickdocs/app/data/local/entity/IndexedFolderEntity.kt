package com.quickdocs.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "indexed_folders")
data class IndexedFolderEntity(
    @PrimaryKey
    val treeUri: String,
    val displayName: String,
    val permissionGranted: Boolean,
    val addedAt: Long,
    val lastScannedAt: Long? = null,
    val lastError: String? = null,
)
