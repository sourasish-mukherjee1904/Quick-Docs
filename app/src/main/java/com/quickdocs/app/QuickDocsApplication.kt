package com.quickdocs.app

import android.app.Application
import com.quickdocs.app.data.ai.DocumentChunker
import com.quickdocs.app.data.ai.EmbeddingIndexer
import com.quickdocs.app.data.ai.FtsIndexManager
import com.quickdocs.app.data.ai.HybridSearchEngine
import com.quickdocs.app.data.ai.MiniLmEmbedder
import com.quickdocs.app.data.extraction.DocumentExtractor
import com.quickdocs.app.data.extraction.ExtractedPage
import com.quickdocs.app.data.extraction.MetadataExtractor
import com.quickdocs.app.data.extraction.RepresentativeTextSelector
import com.quickdocs.app.data.extraction.TextLimits
import com.quickdocs.app.data.extraction.TextNormalization
import com.quickdocs.app.data.links.LinkMetadataExtractor
import com.quickdocs.app.data.links.SafeHttpClient
import com.quickdocs.app.data.links.ThumbnailCacheManager
import com.quickdocs.app.data.local.QuickDocsDatabase
import com.quickdocs.app.data.local.entity.DocumentPageEntity
import com.quickdocs.app.data.repository.DocumentRepository
import com.quickdocs.app.data.repository.SavedLinkRepository
import com.quickdocs.app.data.saf.SafStorageScanner
import com.quickdocs.app.data.saf.StorageStatsProvider
import com.quickdocs.app.data.scan.ScannedDocumentWriter
import com.quickdocs.app.data.work.IndexingScheduler
import com.quickdocs.app.data.work.ThermalMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class AppContainer(application: Application) {
    val database: QuickDocsDatabase by lazy {
        QuickDocsDatabase.getInstance(application)
    }

    val safScanner: SafStorageScanner by lazy {
        SafStorageScanner(application)
    }

    val storageStatsProvider: StorageStatsProvider by lazy {
        StorageStatsProvider(application)
    }

    val documentExtractor: DocumentExtractor by lazy {
        DocumentExtractor(application)
    }

    val metadataExtractor: MetadataExtractor by lazy {
        MetadataExtractor()
    }

    val scannedDocumentWriter: ScannedDocumentWriter by lazy {
        ScannedDocumentWriter(application)
    }

    val miniLmEmbedder: MiniLmEmbedder by lazy {
        MiniLmEmbedder(application)
    }

    val documentChunker: DocumentChunker by lazy {
        DocumentChunker()
    }

    val ftsIndexManager: FtsIndexManager by lazy {
        FtsIndexManager(database)
    }

    val embeddingIndexer: EmbeddingIndexer by lazy {
        EmbeddingIndexer(
            embedder = miniLmEmbedder,
            chunker = documentChunker,
            chunkDao = database.documentChunkDao(),
            ftsIndexManager = ftsIndexManager,
        )
    }

    val safeHttpClient: SafeHttpClient by lazy {
        SafeHttpClient()
    }

    val linkMetadataExtractor: LinkMetadataExtractor by lazy {
        LinkMetadataExtractor(safeHttpClient)
    }

    val thumbnailCacheManager: ThumbnailCacheManager by lazy {
        ThumbnailCacheManager(application, safeHttpClient)
    }

    val hybridSearchEngine: HybridSearchEngine by lazy {
        HybridSearchEngine(
            embedder = miniLmEmbedder,
            chunkDao = database.documentChunkDao(),
            documentDao = database.documentDao(),
            savedLinkDao = database.savedLinkDao(),
            ftsIndexManager = ftsIndexManager,
        )
    }

    val thermalMonitor: ThermalMonitor by lazy {
        ThermalMonitor(application)
    }

    val indexingScheduler: IndexingScheduler by lazy {
        IndexingScheduler(application)
    }

    val documentRepository: DocumentRepository by lazy {
        DocumentRepository(
            folderDao = database.folderDao(),
            documentDao = database.documentDao(),
            pageDao = database.documentPageDao(),
            metadataDao = database.documentMetadataDao(),
            scanner = safScanner,
            storageStatsProvider = storageStatsProvider,
            indexingScheduler = indexingScheduler,
            embeddingIndexer = embeddingIndexer,
            ftsIndexManager = ftsIndexManager,
            hybridSearchEngine = hybridSearchEngine,
        )
    }

    val savedLinkRepository: SavedLinkRepository by lazy {
        SavedLinkRepository(
            savedLinkDao = database.savedLinkDao(),
            metadataExtractor = linkMetadataExtractor,
            thumbnailCacheManager = thumbnailCacheManager,
            embeddingIndexer = embeddingIndexer,
        )
    }
}

class QuickDocsApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            cleanupLegacyLlmFiles()

            val documentDao = container.database.documentDao()
            val pageDao = container.database.documentPageDao()
            val metadataDao = container.database.documentMetadataDao()
            documentDao.resetInterruptedProcessing()

            // Compact any legacy documents exceeding the 1,000-character extracted-text limit.
            documentDao.getDocumentsExceedingTextLimit(TextLimits.MAX_EXTRACTED_TEXT_CHARS).forEach { doc ->
                val pages = pageDao.getPagesForDocument(doc.id).map {
                    ExtractedPage(it.pageNumber, it.sectionLabel, it.textContent, it.usedOcr)
                }
                val (capped, isSampled) = RepresentativeTextSelector.selectRepresentativePages(
                    pages = pages,
                    alreadyPageSampled = doc.isRepresentativeSample || (doc.pageCount ?: 1) > 1,
                )
                val newEntities = capped.map {
                    DocumentPageEntity(
                        documentId = doc.id,
                        pageNumber = it.pageNumber,
                        sectionLabel = it.sectionLabel,
                        textContent = it.text,
                        usedOcr = it.usedOcr,
                    )
                }
                pageDao.replacePagesForDocument(doc.id, newEntities)
                val totalChars = newEntities.sumOf { it.textContent.length }
                val preview = TextNormalization.buildPreview(capped)
                documentDao.markIndexed(
                    documentId = doc.id,
                    pageCount = doc.pageCount ?: newEntities.size,
                    textLength = totalChars,
                    textPreview = preview,
                    extractionMethod = doc.extractionMethod ?: "TEXT",
                    isRepresentativeSample = isSampled,
                    indexedAt = doc.indexedAt ?: System.currentTimeMillis(),
                )
                val meta = metadataDao.getForDocument(doc.id)
                container.embeddingIndexer.indexDocumentContentAndFts(
                    document = doc.copy(textLength = totalChars, textPreview = preview, isRepresentativeSample = isSampled),
                    pages = newEntities,
                    metadata = meta,
                )
            }

            // Populate deterministic metadata for any indexed docs missing metadata rows.
            documentDao.getIndexedDocumentsWithoutMetadata().forEach { doc ->
                val pages = pageDao.getPagesForDocument(doc.id)
                val fullText = pages.joinToString("\n\n") { it.textContent }
                val meta = container.metadataExtractor.extract(doc.displayName, fullText)
                metadataDao.upsert(meta.toEntity(doc.id))
                if (meta.category != null) {
                    documentDao.updateCategory(doc.id, meta.category)
                }
            }

            if (documentDao.countPendingDocuments() > 0 ||
                documentDao.countIndexedDocsNeedingEmbeddings() > 0
            ) {
                container.indexingScheduler.enqueueIncrementalIndexing()
            }

            // Ensure any saved links missing local embeddings/FTS rows are indexed offline.
            container.savedLinkRepository.ensureAllLinksIndexed()
        }
    }

    private fun cleanupLegacyLlmFiles() {
        runCatching {
            File(filesDir, "models/llm").deleteRecursively()
            File(cacheDir, "litertlm_cache").deleteRecursively()
        }
    }
}
