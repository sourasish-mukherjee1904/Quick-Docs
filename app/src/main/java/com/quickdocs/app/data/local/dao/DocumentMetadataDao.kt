package com.quickdocs.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.quickdocs.app.data.local.entity.DocumentMetadataEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentMetadataDao {

    @Query("SELECT * FROM document_metadata WHERE documentId = :documentId LIMIT 1")
    fun observeForDocument(documentId: Long): Flow<DocumentMetadataEntity?>

    @Query("SELECT * FROM document_metadata WHERE documentId = :documentId LIMIT 1")
    suspend fun getForDocument(documentId: Long): DocumentMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(metadata: DocumentMetadataEntity)
}
