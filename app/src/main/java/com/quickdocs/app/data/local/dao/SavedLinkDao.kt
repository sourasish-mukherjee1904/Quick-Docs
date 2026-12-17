package com.quickdocs.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.quickdocs.app.data.local.entity.SavedLinkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedLinkDao {

    @Query("SELECT * FROM saved_links ORDER BY createdAt DESC, updatedAt DESC")
    fun observeAllLinks(): Flow<List<SavedLinkEntity>>

    @Query("SELECT * FROM saved_links WHERE id = :linkId LIMIT 1")
    fun observeLinkById(linkId: Long): Flow<SavedLinkEntity?>

    @Query("SELECT * FROM saved_links WHERE id = :linkId LIMIT 1")
    suspend fun getLinkById(linkId: Long): SavedLinkEntity?

    @Query("SELECT * FROM saved_links WHERE normalizedUrl = :normalizedUrl LIMIT 1")
    suspend fun findByNormalizedUrl(normalizedUrl: String): SavedLinkEntity?

    @Query("SELECT * FROM saved_links ORDER BY createdAt DESC")
    suspend fun getAllLinksSnapshot(): List<SavedLinkEntity>

    @Query("SELECT * FROM saved_links WHERE embeddingBlob IS NULL")
    suspend fun getLinksNeedingEmbeddings(): List<SavedLinkEntity>

    @Query("SELECT COUNT(*) FROM saved_links")
    fun observeLinkCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(link: SavedLinkEntity): Long

    @Update
    suspend fun update(link: SavedLinkEntity)

    @Query("DELETE FROM saved_links WHERE id = :linkId")
    suspend fun deleteById(linkId: Long)
}
