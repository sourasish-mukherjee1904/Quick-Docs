package com.quickdocs.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.quickdocs.app.data.local.entity.DocumentPageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentPageDao {

    @Query("SELECT * FROM document_pages WHERE documentId = :documentId ORDER BY pageNumber ASC")
    fun observePagesForDocument(documentId: Long): Flow<List<DocumentPageEntity>>

    @Query("SELECT * FROM document_pages WHERE documentId = :documentId ORDER BY pageNumber ASC")
    suspend fun getPagesForDocument(documentId: Long): List<DocumentPageEntity>

    @Query("DELETE FROM document_pages WHERE documentId = :documentId")
    suspend fun deletePagesForDocument(documentId: Long)

    @Insert
    suspend fun insertPages(pages: List<DocumentPageEntity>)

    @Transaction
    suspend fun replacePagesForDocument(documentId: Long, pages: List<DocumentPageEntity>) {
        deletePagesForDocument(documentId)
        if (pages.isNotEmpty()) {
            insertPages(pages)
        }
    }
}
