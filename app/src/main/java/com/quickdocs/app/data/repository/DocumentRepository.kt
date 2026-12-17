package com.quickdocs.app.data.repository

import android.net.Uri
import com.quickdocs.app.data.ai.EmbeddingIndexer
import com.quickdocs.app.data.ai.FtsIndexManager
import com.quickdocs.app.data.ai.HybridSearchEngine
import com.quickdocs.app.data.ai.HybridSearchResult
import com.quickdocs.app.data.extraction.RepresentativeTextSelector
import com.quickdocs.app.data.local.dao.DocumentCounts
import com.quickdocs.app.data.local.dao.DocumentDao
import com.quickdocs.app.data.local.dao.DocumentMetadataDao
import com.quickdocs.app.data.local.dao.DocumentPageDao
import com.quickdocs.app.data.local.dao.FolderDao
import com.quickdocs.app.data.local.dao.FolderWithStats
import com.quickdocs.app.data.local.entity.DocumentEntity
import com.quickdocs.app.data.local.entity.DocumentFormat
import com.quickdocs.app.data.local.entity.DocumentMetadataEntity
import com.quickdocs.app.data.local.entity.DocumentPageEntity
import com.quickdocs.app.data.local.entity.IndexedFolderEntity
import com.quickdocs.app.data.local.entity.IndexingStatus
import com.quickdocs.app.data.saf.SafScanResult
import com.quickdocs.app.data.saf.SafStorageScanner
import com.quickdocs.app.data.saf.StorageStatsProvider
import com.quickdocs.app.data.scan.SavedScanResult
import com.quickdocs.app.data.work.IndexingProgressState
import com.quickdocs.app.data.work.IndexingScheduler
import com.quickdocs.app.ui.state.SearchSensitivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class FolderScanSummary(
    val folderName: String,
    val discoveredCount: Int,
    val updatedCount: Int,
    val unavailableCount: Int,
    val errorMessage: String? = null,
)

class DocumentRepository(
    private val folderDao: FolderDao,
    private val documentDao: DocumentDao,
    private val pageDao: DocumentPageDao,
    private val metadataDao: DocumentMetadataDao,
    private val scanner: SafStorageScanner,
    private val storageStatsProvider: StorageStatsProvider,
    private val indexingScheduler: IndexingScheduler,
    private val embeddingIndexer: EmbeddingIndexer,
    private val ftsIndexManager: FtsIndexManager,
    private val hybridSearchEngine: HybridSearchEngine,
) {

    fun observeFoldersWithStats(): Flow<List<FolderWithStats>> = folderDao.observeFoldersWithStats()

    fun observeRecentDocuments(limit: Int = 20): Flow<List<DocumentEntity>> =
        documentDao.observeRecentDocuments(limit)

    fun observeAllDocuments(): Flow<List<DocumentEntity>> = documentDao.observeAllDocuments()

    fun observeByFormat(format: DocumentFormat): Flow<List<DocumentEntity>> =
        documentDao.observeByFormat(format)

    fun observeByCategory(category: String): Flow<List<DocumentEntity>> =
        documentDao.observeByCategory(category)

    fun observeAvailableCategories(): Flow<List<String>> =
        documentDao.observeAvailableCategories()

    fun observeDocumentCounts(): Flow<DocumentCounts> = documentDao.observeDocumentCounts()

    fun observeDocumentById(documentId: Long): Flow<DocumentEntity?> =
        documentDao.observeDocumentById(documentId)

    fun observePagesForDocument(documentId: Long): Flow<List<DocumentPageEntity>> =
        pageDao.observePagesForDocument(documentId)

    fun observeMetadataForDocument(documentId: Long): Flow<DocumentMetadataEntity?> =
        metadataDao.observeForDocument(documentId)

    fun observeIndexingProgress(): Flow<IndexingProgressState> =
        indexingScheduler.observeProgress()

    fun searchByMetadata(query: String): Flow<List<DocumentEntity>> =
        documentDao.searchByMetadata(query.trim())

    suspend fun hybridSearch(
        query: String,
        sensitivity: SearchSensitivity,
    ): List<HybridSearchResult> = withContext(Dispatchers.IO) {
        hybridSearchEngine.search(query, sensitivity)
    }

    fun startPendingIndexing() {
        indexingScheduler.enqueueIncrementalIndexing(replaceIfFinished = true)
    }

    suspend fun reindexDocument(documentId: Long) = withContext(Dispatchers.IO) {
        documentDao.updateStatus(documentId, IndexingStatus.DISCOVERED, null)
        indexingScheduler.enqueueIncrementalIndexing(replaceIfFinished = true)
    }

    suspend fun getPrivateStorageBytes(): Long = withContext(Dispatchers.IO) {
        storageStatsProvider.getPrivateIndexStorageBytes()
    }

    suspend fun addAndScanFolder(treeUri: Uri): Result<FolderScanSummary> = withContext(Dispatchers.IO) {
        val permResult = scanner.takePersistableReadPermission(treeUri)
        if (permResult.isFailure) {
            return@withContext Result.failure(
                permResult.exceptionOrNull() ?: IllegalStateException("Could not persist folder permission."),
            )
        }

        val now = System.currentTimeMillis()
        val uriString = treeUri.toString()
        val existing = folderDao.getFolder(uriString)
        val displayName = scanner.resolveTreeDisplayName(treeUri)

        folderDao.upsertFolder(
            IndexedFolderEntity(
                treeUri = uriString,
                displayName = displayName,
                permissionGranted = true,
                addedAt = existing?.addedAt ?: now,
                lastScannedAt = existing?.lastScannedAt,
                lastError = null,
            ),
        )

        Result.success(scanFolderInternal(treeUri))
    }

    suspend fun addIndividualFiles(uris: List<Uri>): FolderScanSummary = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) {
            return@withContext FolderScanSummary(
                folderName = "Individual Files",
                discoveredCount = 0,
                updatedCount = 0,
                unavailableCount = 0,
            )
        }

        val now = System.currentTimeMillis()
        val existingFolder = folderDao.getFolder(INDIVIDUAL_FILES_TREE_URI)
        folderDao.upsertFolder(
            IndexedFolderEntity(
                treeUri = INDIVIDUAL_FILES_TREE_URI,
                displayName = "Individual Files",
                permissionGranted = true,
                addedAt = existingFolder?.addedAt ?: now,
                lastScannedAt = now,
                lastError = null,
            ),
        )

        val existingDocs = documentDao.getDocumentsForFolder(INDIVIDUAL_FILES_TREE_URI)
            .associateBy { it.contentUri }
        val toInsert = mutableListOf<DocumentEntity>()
        val toUpdate = mutableListOf<DocumentEntity>()
        var unsupportedCount = 0
        var permissionFailures = 0

        for (uri in uris) {
            val permResult = scanner.takePersistableReadPermission(uri)
            if (permResult.isFailure && !scanner.isDocumentReadable(uri)) {
                permissionFailures++
                continue
            }

            val inspected = scanner.inspectSingleDocument(uri)
            val file = inspected.getOrNull()
            if (file == null) {
                unsupportedCount++
                continue
            }

            val existing = existingDocs[file.contentUri]
            if (existing == null) {
                toInsert.add(
                    DocumentEntity(
                        contentUri = file.contentUri,
                        folderTreeUri = INDIVIDUAL_FILES_TREE_URI,
                        displayName = file.displayName,
                        relativePath = file.relativePath,
                        extension = file.extension,
                        mimeType = file.mimeType,
                        sizeBytes = file.sizeBytes,
                        lastModified = file.lastModified,
                        documentFormat = file.documentFormat,
                        status = IndexingStatus.DISCOVERED,
                        discoveredAt = now,
                        lastScannedAt = now,
                    ),
                )
            } else {
                val contentChanged = existing.sizeBytes != file.sizeBytes ||
                    existing.lastModified != file.lastModified
                val nextStatus = if (contentChanged) {
                    IndexingStatus.DISCOVERED
                } else if (existing.status == IndexingStatus.UNAVAILABLE ||
                    existing.status == IndexingStatus.NEEDS_PERMISSION
                ) {
                    if (existing.indexedAt != null) IndexingStatus.INDEXED else IndexingStatus.DISCOVERED
                } else {
                    existing.status
                }
                toUpdate.add(
                    existing.copy(
                        displayName = file.displayName,
                        relativePath = file.relativePath,
                        extension = file.extension,
                        mimeType = file.mimeType,
                        sizeBytes = file.sizeBytes,
                        lastModified = file.lastModified,
                        documentFormat = file.documentFormat,
                        status = nextStatus,
                        errorMessage = null,
                        lastScannedAt = now,
                    ),
                )
            }
        }

        if (toInsert.isNotEmpty()) documentDao.insertDocuments(toInsert)
        if (toUpdate.isNotEmpty()) documentDao.updateDocuments(toUpdate)

        if (documentDao.countPendingDocuments() > 0) {
            indexingScheduler.enqueueIncrementalIndexing()
        }

        val errorMsg = when {
            toInsert.isEmpty() && toUpdate.isEmpty() && unsupportedCount > 0 ->
                "Selected file type is not supported (supported: PDF, JPG, PNG, DOCX, XLSX, TXT)."
            toInsert.isEmpty() && toUpdate.isEmpty() && permissionFailures > 0 ->
                "Could not obtain read permission for selected file(s)."
            unsupportedCount > 0 ->
                "Added ${toInsert.size} file(s); skipped $unsupportedCount unsupported file(s)."
            else -> null
        }

        FolderScanSummary(
            folderName = "Individual Files",
            discoveredCount = toInsert.size,
            updatedCount = toUpdate.size,
            unavailableCount = 0,
            errorMessage = errorMsg,
        )
    }

    suspend fun rescanAllFolders(): List<FolderScanSummary> = withContext(Dispatchers.IO) {
        folderDao.getAllFolders().map { folder ->
            scanFolderInternal(Uri.parse(folder.treeUri))
        }
    }

    suspend fun rescanSingleFolder(treeUriString: String): FolderScanSummary = withContext(Dispatchers.IO) {
        scanFolderInternal(Uri.parse(treeUriString))
    }

    suspend fun registerScannedDocument(saved: SavedScanResult): Long = withContext(Dispatchers.IO) {
        val now = saved.lastModified
        val existingFolder = folderDao.getFolder(saved.folderTreeUri)
        folderDao.upsertFolder(
            IndexedFolderEntity(
                treeUri = saved.folderTreeUri,
                displayName = saved.folderDisplayName,
                permissionGranted = true,
                addedAt = existingFolder?.addedAt ?: now,
                lastScannedAt = now,
                lastError = null,
            ),
        )

        val entity = DocumentEntity(
            contentUri = saved.contentUri,
            folderTreeUri = saved.folderTreeUri,
            displayName = saved.displayName,
            relativePath = saved.relativePath,
            extension = "pdf",
            mimeType = "application/pdf",
            sizeBytes = saved.sizeBytes,
            lastModified = now,
            documentFormat = DocumentFormat.PDF,
            status = IndexingStatus.DISCOVERED,
            discoveredAt = now,
            lastScannedAt = now,
        )
        documentDao.insertDocuments(listOf(entity))
        val insertedId = documentDao.getDocumentsForFolder(saved.folderTreeUri)
            .firstOrNull { it.contentUri == saved.contentUri }
            ?.id ?: 0L
        indexingScheduler.enqueueIncrementalIndexing(replaceIfFinished = true)
        insertedId
    }

    /**
     * Removes folder reference and metadata index from Quick-Docs ONLY.
     * Never deletes original files from phone storage.
     */
    suspend fun removeIndexedFolder(treeUriString: String) = withContext(Dispatchers.IO) {
        val docIds = documentDao.getDocumentIdsForFolder(treeUriString)
        ftsIndexManager.deleteDocuments(docIds)
        if (treeUriString == INDIVIDUAL_FILES_TREE_URI) {
            documentDao.getDocumentsForFolder(INDIVIDUAL_FILES_TREE_URI).forEach { doc ->
                scanner.releasePersistableReadPermission(Uri.parse(doc.contentUri))
            }
        } else if (treeUriString !in DIRECT_FILE_GROUP_URIS) {
            scanner.releasePersistableReadPermission(Uri.parse(treeUriString))
        }
        folderDao.deleteFolderByUri(treeUriString)
    }

    suspend fun updateUserDescription(documentId: Long, rawDescription: String) = withContext(Dispatchers.IO) {
        val normalized = RepresentativeTextSelector.enforceUserDescriptionLimit(rawDescription)
        documentDao.updateUserDescription(documentId, normalized)
        documentDao.getDocumentById(documentId)?.let { updatedDoc ->
            runCatching { embeddingIndexer.updateUserDescriptionOnly(updatedDoc) }
        }
    }

    suspend fun verifyDocumentAccessibility(documentId: Long): IndexingStatus = withContext(Dispatchers.IO) {
        val doc = documentDao.getDocumentById(documentId) ?: return@withContext IndexingStatus.UNAVAILABLE
        val isDirectGroup = doc.folderTreeUri in DIRECT_FILE_GROUP_URIS
        val docUri = Uri.parse(doc.contentUri)
        val hasPermission = if (isDirectGroup) {
            scanner.hasPersistedReadPermission(docUri) || scanner.isDocumentReadable(docUri)
        } else {
            scanner.hasPersistedReadPermission(Uri.parse(doc.folderTreeUri))
        }
        if (!hasPermission) {
            documentDao.updateStatus(
                documentId,
                IndexingStatus.NEEDS_PERMISSION,
                if (isDirectGroup) {
                    "Permission for this file expired. Please re-add the file."
                } else {
                    "Folder permission was revoked. Re-add the folder in Storage Management."
                },
            )
            return@withContext IndexingStatus.NEEDS_PERMISSION
        }

        val readable = scanner.isDocumentReadable(docUri)
        if (!readable) {
            documentDao.updateStatus(
                documentId,
                IndexingStatus.UNAVAILABLE,
                "Original file could not be read (it may have been moved or deleted).",
            )
            return@withContext IndexingStatus.UNAVAILABLE
        }

        if (doc.status == IndexingStatus.UNAVAILABLE || doc.status == IndexingStatus.NEEDS_PERMISSION) {
            val restored = if (doc.indexedAt != null) IndexingStatus.INDEXED else IndexingStatus.DISCOVERED
            documentDao.updateStatus(documentId, restored, null)
            return@withContext restored
        }

        doc.status
    }

    private suspend fun scanFolderInternal(treeUri: Uri): FolderScanSummary {
        val uriString = treeUri.toString()
        if (uriString in DIRECT_FILE_GROUP_URIS) {
            return rescanDirectFileGroup(uriString)
        }
        val now = System.currentTimeMillis()

        return when (val result = scanner.scanFolderTree(treeUri)) {
            is SafScanResult.PermissionRevoked -> {
                folderDao.updateScanResult(uriString, granted = false, scannedAt = now, error = result.reason)
                documentDao.updateStatusForFolder(uriString, IndexingStatus.NEEDS_PERMISSION, result.reason)
                FolderScanSummary(
                    folderName = folderDao.getFolder(uriString)?.displayName ?: "Folder",
                    discoveredCount = 0,
                    updatedCount = 0,
                    unavailableCount = 0,
                    errorMessage = result.reason,
                )
            }

            is SafScanResult.Failed -> {
                folderDao.updateScanResult(uriString, granted = true, scannedAt = now, error = result.reason)
                FolderScanSummary(
                    folderName = folderDao.getFolder(uriString)?.displayName ?: "Folder",
                    discoveredCount = 0,
                    updatedCount = 0,
                    unavailableCount = 0,
                    errorMessage = result.reason,
                )
            }

            is SafScanResult.Success -> {
                val existingDocs = documentDao.getDocumentsForFolder(uriString).associateBy { it.contentUri }
                val toInsert = mutableListOf<DocumentEntity>()
                val toUpdate = mutableListOf<DocumentEntity>()
                val seenUris = HashSet<String>(result.files.size)

                for (file in result.files) {
                    seenUris.add(file.contentUri)
                    val existing = existingDocs[file.contentUri]
                    if (existing == null) {
                        toInsert.add(
                            DocumentEntity(
                                contentUri = file.contentUri,
                                folderTreeUri = uriString,
                                displayName = file.displayName,
                                relativePath = file.relativePath,
                                extension = file.extension,
                                mimeType = file.mimeType,
                                sizeBytes = file.sizeBytes,
                                lastModified = file.lastModified,
                                documentFormat = file.documentFormat,
                                status = IndexingStatus.DISCOVERED,
                                discoveredAt = now,
                                lastScannedAt = now,
                            ),
                        )
                    } else {
                        val contentChanged = existing.sizeBytes != file.sizeBytes ||
                            existing.lastModified != file.lastModified
                        val nextStatus = when {
                            contentChanged -> IndexingStatus.DISCOVERED
                            existing.status == IndexingStatus.UNAVAILABLE ||
                                existing.status == IndexingStatus.NEEDS_PERMISSION -> {
                                if (existing.indexedAt != null) IndexingStatus.INDEXED else IndexingStatus.DISCOVERED
                            }
                            else -> existing.status
                        }
                        toUpdate.add(
                            existing.copy(
                                displayName = file.displayName,
                                relativePath = file.relativePath,
                                extension = file.extension,
                                mimeType = file.mimeType,
                                sizeBytes = file.sizeBytes,
                                lastModified = file.lastModified,
                                documentFormat = file.documentFormat,
                                status = nextStatus,
                                errorMessage = if (nextStatus == IndexingStatus.FAILED) existing.errorMessage else null,
                                lastScannedAt = now,
                            ),
                        )
                    }
                }

                val missingIds = existingDocs.values
                    .filter { it.contentUri !in seenUris && it.status != IndexingStatus.UNAVAILABLE }
                    .map { it.id }

                if (toInsert.isNotEmpty()) documentDao.insertDocuments(toInsert)
                if (toUpdate.isNotEmpty()) documentDao.updateDocuments(toUpdate)
                if (missingIds.isNotEmpty()) {
                    missingIds.chunked(500).forEach { chunk ->
                        documentDao.updateStatusForIds(
                            ids = chunk,
                            status = IndexingStatus.UNAVAILABLE,
                            errorMessage = "Original file was moved or deleted from this folder.",
                        )
                    }
                }

                folderDao.updateScanResult(uriString, granted = true, scannedAt = now, error = null)

                if (documentDao.countPendingDocuments() > 0) {
                    indexingScheduler.enqueueIncrementalIndexing()
                }

                FolderScanSummary(
                    folderName = result.folderDisplayName,
                    discoveredCount = toInsert.size,
                    updatedCount = toUpdate.size,
                    unavailableCount = missingIds.size,
                )
            }
        }
    }

    private suspend fun rescanDirectFileGroup(groupUri: String): FolderScanSummary {
        val now = System.currentTimeMillis()
        val folderName = folderDao.getFolder(groupUri)?.displayName ?: "Files"
        val docs = documentDao.getDocumentsForFolder(groupUri)
        var updated = 0
        var unavailable = 0

        for (doc in docs) {
            val docUri = Uri.parse(doc.contentUri)
            val hasPermission = scanner.hasPersistedReadPermission(docUri) || scanner.isDocumentReadable(docUri)
            if (!hasPermission) {
                documentDao.updateStatus(
                    doc.id,
                    IndexingStatus.NEEDS_PERMISSION,
                    "Permission expired. Please re-add this file.",
                )
                unavailable++
                continue
            }

            if (!scanner.isDocumentReadable(docUri)) {
                documentDao.updateStatus(
                    doc.id,
                    IndexingStatus.UNAVAILABLE,
                    "Original file was moved or deleted.",
                )
                unavailable++
                continue
            }

            val inspected = scanner.inspectSingleDocument(docUri).getOrNull()
            if (inspected != null) {
                val isScannedGroup = groupUri == SCANNED_SHARED_TREE_URI || groupUri == SCANNED_PRIVATE_TREE_URI
                val changed = if (isScannedGroup) {
                    doc.sizeBytes != inspected.sizeBytes
                } else {
                    doc.sizeBytes != inspected.sizeBytes || doc.lastModified != inspected.lastModified
                }
                val nextStatus = when {
                    changed -> IndexingStatus.DISCOVERED
                    doc.status == IndexingStatus.UNAVAILABLE || doc.status == IndexingStatus.NEEDS_PERMISSION ->
                        if (doc.indexedAt != null) IndexingStatus.INDEXED else IndexingStatus.DISCOVERED
                    else -> doc.status
                }
                documentDao.updateDocuments(
                    listOf(
                        doc.copy(
                            displayName = inspected.displayName,
                            sizeBytes = inspected.sizeBytes,
                            lastModified = if (isScannedGroup) doc.lastModified else inspected.lastModified,
                            status = nextStatus,
                            errorMessage = null,
                            lastScannedAt = now,
                        ),
                    ),
                )
                updated++
            }
        }

        folderDao.updateScanResult(groupUri, granted = true, scannedAt = now, error = null)
        if (documentDao.countPendingDocuments() > 0) {
            indexingScheduler.enqueueIncrementalIndexing()
        }

        return FolderScanSummary(
            folderName = folderName,
            discoveredCount = 0,
            updatedCount = updated,
            unavailableCount = unavailable,
        )
    }

    companion object {
        const val INDIVIDUAL_FILES_TREE_URI = "quickdocs://individual-files"
        const val SCANNED_SHARED_TREE_URI = "quickdocs://scanned-shared"
        const val SCANNED_PRIVATE_TREE_URI = "quickdocs://scanned-private"
        val DIRECT_FILE_GROUP_URIS = setOf(
            INDIVIDUAL_FILES_TREE_URI,
            SCANNED_SHARED_TREE_URI,
            SCANNED_PRIVATE_TREE_URI,
        )
    }
}
