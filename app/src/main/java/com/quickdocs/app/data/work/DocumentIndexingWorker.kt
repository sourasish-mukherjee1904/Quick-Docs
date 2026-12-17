package com.quickdocs.app.data.work

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.quickdocs.app.QuickDocsApplication
import com.quickdocs.app.data.extraction.TextNormalization
import com.quickdocs.app.data.local.entity.DocumentPageEntity
import com.quickdocs.app.data.local.entity.IndexingStatus
import com.quickdocs.app.data.repository.DocumentRepository
import kotlinx.coroutines.delay
import java.io.FileNotFoundException

class DocumentIndexingWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as QuickDocsApplication).container
        val documentDao = container.database.documentDao()
        val pageDao = container.database.documentPageDao()
        val metadataDao = container.database.documentMetadataDao()
        val extractor = container.documentExtractor
        val metadataExtractor = container.metadataExtractor
        val embeddingIndexer = container.embeddingIndexer
        val scanner = container.safScanner
        val thermalMonitor = container.thermalMonitor

        // Recover gracefully if a previous background run was killed mid-document.
        documentDao.resetInterruptedProcessing()

        var processedCount = 0
        val initialPending = documentDao.countPendingDocuments().coerceAtLeast(1)

        while (!isStopped) {
            val batch = documentDao.getDocumentsByStatus(IndexingStatus.DISCOVERED, BATCH_SIZE)
            if (batch.isEmpty()) break

            for (doc in batch) {
                if (isStopped) break

                thermalMonitor.shouldThrottleOrPause()?.let { reason ->
                    setProgress(
                        workDataOf(
                            KEY_STATUS_TEXT to reason,
                            KEY_PROCESSED to processedCount,
                            KEY_TOTAL to initialPending,
                        ),
                    )
                    return Result.retry()
                }

                setProgress(
                    workDataOf(
                        KEY_STATUS_TEXT to "Indexing ${doc.displayName}",
                        KEY_PROCESSED to processedCount,
                        KEY_TOTAL to maxOf(initialPending, processedCount + batch.size),
                    ),
                )

                val isDirectFileGroup = doc.folderTreeUri in DocumentRepository.DIRECT_FILE_GROUP_URIS
                val permCheckUri = if (isDirectFileGroup) Uri.parse(doc.contentUri) else Uri.parse(doc.folderTreeUri)
                val hasPermission = if (isDirectFileGroup) {
                    scanner.hasPersistedReadPermission(permCheckUri) || scanner.isDocumentReadable(permCheckUri)
                } else {
                    scanner.hasPersistedReadPermission(permCheckUri)
                }
                if (!hasPermission) {
                    documentDao.updateStatus(
                        doc.id,
                        IndexingStatus.NEEDS_PERMISSION,
                        if (isDirectFileGroup) "File access permission expired." else "Folder access permission was revoked.",
                    )
                    processedCount++
                    continue
                }

                documentDao.updateStatus(doc.id, IndexingStatus.PROCESSING, null)

                try {
                    val output = extractor.extract(doc)
                    val pageEntities = output.pages.map { page ->
                        DocumentPageEntity(
                            documentId = doc.id,
                            pageNumber = page.pageNumber,
                            sectionLabel = page.sectionLabel,
                            textContent = page.text,
                            usedOcr = page.usedOcr,
                        )
                    }
                    pageDao.replacePagesForDocument(doc.id, pageEntities)

                    val totalChars = pageEntities.sumOf { it.textContent.length }
                    val preview = TextNormalization.buildPreview(output.pages)
                    val combinedText = pageEntities.joinToString("\n\n") { it.textContent }
                    val metadata = metadataExtractor.extract(doc.displayName, combinedText)
                    val now = System.currentTimeMillis()
                    val metadataEntity = metadata.toEntity(doc.id, now)
                    metadataDao.upsert(metadataEntity)
                    documentDao.updateCategory(doc.id, metadata.category)
                    documentDao.markIndexed(
                        documentId = doc.id,
                        pageCount = output.totalDocumentPages.coerceAtLeast(pageEntities.size),
                        textLength = totalChars,
                        textPreview = preview,
                        extractionMethod = output.method,
                        isRepresentativeSample = output.isRepresentativeSample,
                        indexedAt = now,
                    )
                    val savedPages = pageDao.getPagesForDocument(doc.id)
                    embeddingIndexer.indexDocumentContentAndFts(
                        document = doc.copy(
                            documentCategory = metadata.category,
                            textLength = totalChars,
                            textPreview = preview,
                            isRepresentativeSample = output.isRepresentativeSample,
                        ),
                        pages = savedPages,
                        metadata = metadataEntity,
                    )
                } catch (_: SecurityException) {
                    documentDao.updateStatus(
                        doc.id,
                        IndexingStatus.NEEDS_PERMISSION,
                        "Read permission for this file was revoked.",
                    )
                } catch (_: FileNotFoundException) {
                    documentDao.updateStatus(
                        doc.id,
                        IndexingStatus.UNAVAILABLE,
                        "Original file could not be found (moved or deleted).",
                    )
                } catch (_: OutOfMemoryError) {
                    documentDao.updateStatus(
                        doc.id,
                        IndexingStatus.FAILED,
                        "Document is too large to process within mobile memory limits.",
                    )
                } catch (e: Exception) {
                    documentDao.updateStatus(
                        doc.id,
                        IndexingStatus.FAILED,
                        e.message?.take(180) ?: "Unable to extract text from this file.",
                    )
                }

                processedCount++
            }

            // Brief pause between small batches to keep UI and thermal budget healthy.
            delay(150)
        }

        // Phase B: Backfill embeddings + FTS5 for documents indexed in earlier steps without re-running OCR.
        val pendingEmbed = documentDao.countIndexedDocsNeedingEmbeddings()
        var embeddedCount = 0
        while (!isStopped) {
            val embedBatch = documentDao.getIndexedDocsNeedingEmbeddings(BATCH_SIZE)
            if (embedBatch.isEmpty()) break

            for (doc in embedBatch) {
                if (isStopped) break
                thermalMonitor.shouldThrottleOrPause()?.let { reason ->
                    setProgress(
                        workDataOf(
                            KEY_STATUS_TEXT to reason,
                            KEY_PROCESSED to embeddedCount,
                            KEY_TOTAL to pendingEmbed,
                        ),
                    )
                    return Result.retry()
                }
                setProgress(
                    workDataOf(
                        KEY_STATUS_TEXT to "Generating embeddings: ${doc.displayName}",
                        KEY_PROCESSED to embeddedCount,
                        KEY_TOTAL to maxOf(pendingEmbed, embeddedCount + embedBatch.size),
                    ),
                )
                runCatching {
                    val pages = pageDao.getPagesForDocument(doc.id)
                    val meta = metadataDao.getForDocument(doc.id)
                    embeddingIndexer.indexDocumentContentAndFts(doc, pages, meta)
                }
                embeddedCount++
            }
            delay(150)
        }

        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "quickdocs_incremental_indexing"
        const val KEY_STATUS_TEXT = "status_text"
        const val KEY_PROCESSED = "processed"
        const val KEY_TOTAL = "total"
        private const val BATCH_SIZE = 5
    }
}
