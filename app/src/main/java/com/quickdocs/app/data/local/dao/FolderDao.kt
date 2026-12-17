package com.quickdocs.app.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.quickdocs.app.data.local.entity.IndexedFolderEntity
import kotlinx.coroutines.flow.Flow

data class FolderWithStats(
    @Embedded val folder: IndexedFolderEntity,
    val totalCount: Int,
    val indexedCount: Int,
    val failedCount: Int,
    val attentionCount: Int,
)

@Dao
interface FolderDao {

    @Query(
        """
        SELECT f.*,
            COUNT(d.id) AS totalCount,
            SUM(CASE WHEN d.status = 'INDEXED' THEN 1 ELSE 0 END) AS indexedCount,
            SUM(CASE WHEN d.status = 'FAILED' THEN 1 ELSE 0 END) AS failedCount,
            SUM(CASE WHEN d.status IN ('NEEDS_PERMISSION', 'UNAVAILABLE') THEN 1 ELSE 0 END) AS attentionCount
        FROM indexed_folders f
        LEFT JOIN documents d ON d.folderTreeUri = f.treeUri
        GROUP BY f.treeUri
        ORDER BY f.addedAt DESC
        """,
    )
    fun observeFoldersWithStats(): Flow<List<FolderWithStats>>

    @Query("SELECT * FROM indexed_folders ORDER BY addedAt DESC")
    suspend fun getAllFolders(): List<IndexedFolderEntity>

    @Query("SELECT * FROM indexed_folders WHERE treeUri = :treeUri LIMIT 1")
    suspend fun getFolder(treeUri: String): IndexedFolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: IndexedFolderEntity)

    @Query(
        """
        UPDATE indexed_folders
        SET permissionGranted = :granted,
            lastScannedAt = :scannedAt,
            lastError = :error
        WHERE treeUri = :treeUri
        """,
    )
    suspend fun updateScanResult(
        treeUri: String,
        granted: Boolean,
        scannedAt: Long,
        error: String?,
    )

    @Query("DELETE FROM indexed_folders WHERE treeUri = :treeUri")
    suspend fun deleteFolderByUri(treeUri: String)
}
