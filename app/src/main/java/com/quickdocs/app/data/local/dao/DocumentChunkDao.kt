package com.quickdocs.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.quickdocs.app.data.local.entity.DocumentChunkEntity

@Dao
interface DocumentChunkDao {

    @Query("SELECT * FROM document_chunks")
    suspend fun getAllChunks(): List<DocumentChunkEntity>

    @Query("SELECT * FROM document_chunks WHERE documentId = :documentId ORDER BY sourceType, chunkIndex ASC")
    suspend fun getChunksForDocument(documentId: Long): List<DocumentChunkEntity>

    @Query("SELECT contentHash FROM document_chunks WHERE documentId = :documentId AND sourceType = :sourceType LIMIT 1")
    suspend fun getHashForSource(documentId: Long, sourceType: String): String?

    @Query("DELETE FROM document_chunks WHERE documentId = :documentId AND sourceType = :sourceType")
    suspend fun deleteBySource(documentId: Long, sourceType: String)

    @Insert
    suspend fun insertChunks(chunks: List<DocumentChunkEntity>)

    @Transaction
    suspend fun replaceSourceChunks(
        documentId: Long,
        sourceType: String,
        chunks: List<DocumentChunkEntity>,
    ) {
        deleteBySource(documentId, sourceType)
        if (chunks.isNotEmpty()) {
            insertChunks(chunks)
        }
    }
}
