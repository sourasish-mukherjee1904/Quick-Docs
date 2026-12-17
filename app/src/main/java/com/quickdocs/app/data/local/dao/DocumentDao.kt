package com.quickdocs.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.quickdocs.app.data.local.entity.DocumentEntity
import com.quickdocs.app.data.local.entity.DocumentFormat
import com.quickdocs.app.data.local.entity.IndexingStatus
import kotlinx.coroutines.flow.Flow

data class DocumentCounts(
    val totalCount: Int = 0,
    val discoveredCount: Int = 0,
    val indexedCount: Int = 0,
    val failedCount: Int = 0,
    val attentionCount: Int = 0,
)

@Dao
interface DocumentDao {

    @Query("SELECT * FROM documents ORDER BY lastModified DESC, discoveredAt DESC")
    fun observeAllDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents ORDER BY lastModified DESC, discoveredAt DESC")
    suspend fun getAllDocumentsSnapshot(): List<DocumentEntity>

    @Query("SELECT id FROM documents WHERE folderTreeUri = :folderTreeUri")
    suspend fun getDocumentIdsForFolder(folderTreeUri: String): List<Long>

    @Query(
        """
        SELECT * FROM documents
        WHERE status = 'INDEXED'
          AND textLength > 0
          AND id NOT IN (SELECT DISTINCT documentId FROM document_chunks WHERE sourceType = 'CONTENT')
        ORDER BY indexedAt DESC
        LIMIT :limit
        """,
    )
    suspend fun getIndexedDocsNeedingEmbeddings(limit: Int): List<DocumentEntity>

    @Query(
        """
        SELECT COUNT(*) FROM documents
        WHERE status = 'INDEXED'
          AND textLength > 0
          AND id NOT IN (SELECT DISTINCT documentId FROM document_chunks WHERE sourceType = 'CONTENT')
        """,
    )
    suspend fun countIndexedDocsNeedingEmbeddings(): Int

    @Query("SELECT * FROM documents WHERE status = 'INDEXED' AND textLength > :maxChars")
    suspend fun getDocumentsExceedingTextLimit(maxChars: Int): List<DocumentEntity>

    @Query("SELECT * FROM documents ORDER BY lastModified DESC, discoveredAt DESC LIMIT :limit")
    fun observeRecentDocuments(limit: Int): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE documentFormat = :format ORDER BY lastModified DESC")
    fun observeByFormat(format: DocumentFormat): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :documentId LIMIT 1")
    fun observeDocumentById(documentId: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :documentId LIMIT 1")
    suspend fun getDocumentById(documentId: Long): DocumentEntity?

    @Query(
        """
        SELECT
            COUNT(*) AS totalCount,
            SUM(CASE WHEN status = 'DISCOVERED' THEN 1 ELSE 0 END) AS discoveredCount,
            SUM(CASE WHEN status = 'INDEXED' THEN 1 ELSE 0 END) AS indexedCount,
            SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END) AS failedCount,
            SUM(CASE WHEN status IN ('NEEDS_PERMISSION', 'UNAVAILABLE') THEN 1 ELSE 0 END) AS attentionCount
        FROM documents
        """,
    )
    fun observeDocumentCounts(): Flow<DocumentCounts>

    @Query("SELECT * FROM documents WHERE documentCategory = :category ORDER BY lastModified DESC")
    fun observeByCategory(category: String): Flow<List<DocumentEntity>>

    @Query("SELECT DISTINCT documentCategory FROM documents WHERE documentCategory IS NOT NULL ORDER BY documentCategory ASC")
    fun observeAvailableCategories(): Flow<List<String>>

    @Query("UPDATE documents SET documentCategory = :category WHERE id = :documentId")
    suspend fun updateCategory(documentId: Long, category: String?)

    @Query(
        """
        SELECT * FROM documents
        WHERE (:query = ''
            OR displayName LIKE '%' || :query || '%'
            OR relativePath LIKE '%' || :query || '%'
            OR extension LIKE '%' || :query || '%'
            OR COALESCE(userDescription, '') LIKE '%' || :query || '%'
            OR COALESCE(documentCategory, '') LIKE '%' || :query || '%'
            OR EXISTS (
                SELECT 1 FROM document_pages p
                WHERE p.documentId = documents.id
                  AND p.textContent LIKE '%' || :query || '%'
            )
            OR EXISTS (
                SELECT 1 FROM document_metadata m
                WHERE m.documentId = documents.id
                  AND (
                      COALESCE(m.category, '') LIKE '%' || :query || '%'
                      OR COALESCE(m.datesJoined, '') LIKE '%' || :query || '%'
                      OR COALESCE(m.amountsJoined, '') LIKE '%' || :query || '%'
                      OR COALESCE(m.invoiceNumbersJoined, '') LIKE '%' || :query || '%'
                      OR COALESCE(m.policyNumbersJoined, '') LIKE '%' || :query || '%'
                      OR COALESCE(m.organisationsJoined, '') LIKE '%' || :query || '%'
                      OR COALESCE(m.personNamesJoined, '') LIKE '%' || :query || '%'
                      OR COALESCE(m.productNamesJoined, '') LIKE '%' || :query || '%'
                      OR COALESCE(m.keywordsJoined, '') LIKE '%' || :query || '%'
                  )
            ))
        ORDER BY
            CASE WHEN displayName LIKE :query || '%' THEN 0 ELSE 1 END,
            lastModified DESC
        """,
    )
    fun searchByMetadata(query: String): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE folderTreeUri = :folderTreeUri")
    suspend fun getDocumentsForFolder(folderTreeUri: String): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE status = :status ORDER BY discoveredAt ASC LIMIT :limit")
    suspend fun getDocumentsByStatus(status: IndexingStatus, limit: Int): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE status = 'INDEXED' AND id NOT IN (SELECT documentId FROM document_metadata)")
    suspend fun getIndexedDocumentsWithoutMetadata(): List<DocumentEntity>

    @Query("SELECT COUNT(*) FROM documents WHERE status = 'DISCOVERED'")
    suspend fun countPendingDocuments(): Int

    @Query("UPDATE documents SET status = 'DISCOVERED' WHERE status = 'PROCESSING'")
    suspend fun resetInterruptedProcessing()

    @Query(
        """
        UPDATE documents
        SET status = 'INDEXED',
            pageCount = :pageCount,
            textLength = :textLength,
            textPreview = :textPreview,
            extractionMethod = :extractionMethod,
            isRepresentativeSample = :isRepresentativeSample,
            errorMessage = NULL,
            indexedAt = :indexedAt
        WHERE id = :documentId
        """,
    )
    suspend fun markIndexed(
        documentId: Long,
        pageCount: Int,
        textLength: Int,
        textPreview: String?,
        extractionMethod: String,
        isRepresentativeSample: Boolean,
        indexedAt: Long,
    )

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDocuments(documents: List<DocumentEntity>)

    @Update
    suspend fun updateDocuments(documents: List<DocumentEntity>)

    @Query("UPDATE documents SET userDescription = :description WHERE id = :documentId")
    suspend fun updateUserDescription(documentId: Long, description: String?)

    @Query("UPDATE documents SET status = :status, errorMessage = :errorMessage WHERE id = :documentId")
    suspend fun updateStatus(documentId: Long, status: IndexingStatus, errorMessage: String?)

    @Query("UPDATE documents SET status = :status, errorMessage = :errorMessage WHERE folderTreeUri = :folderTreeUri")
    suspend fun updateStatusForFolder(folderTreeUri: String, status: IndexingStatus, errorMessage: String?)

    @Query("UPDATE documents SET status = :status, errorMessage = :errorMessage WHERE id IN (:ids)")
    suspend fun updateStatusForIds(ids: List<Long>, status: IndexingStatus, errorMessage: String?)
}
