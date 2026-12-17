package com.quickdocs.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.quickdocs.app.data.local.dao.DocumentChunkDao
import com.quickdocs.app.data.local.dao.DocumentDao
import com.quickdocs.app.data.local.dao.DocumentMetadataDao
import com.quickdocs.app.data.local.dao.DocumentPageDao
import com.quickdocs.app.data.local.dao.FolderDao
import com.quickdocs.app.data.local.dao.SavedLinkDao
import com.quickdocs.app.data.local.entity.DocumentChunkEntity
import com.quickdocs.app.data.local.entity.DocumentEntity
import com.quickdocs.app.data.local.entity.DocumentFormat
import com.quickdocs.app.data.local.entity.DocumentMetadataEntity
import com.quickdocs.app.data.local.entity.DocumentPageEntity
import com.quickdocs.app.data.local.entity.IndexedFolderEntity
import com.quickdocs.app.data.local.entity.IndexingStatus
import com.quickdocs.app.data.local.entity.SavedLinkContentType
import com.quickdocs.app.data.local.entity.SavedLinkEntity
import com.quickdocs.app.data.local.entity.SavedLinkMetadataStatus

class QuickDocsConverters {
    @TypeConverter
    fun fromIndexingStatus(value: IndexingStatus): String = value.name

    @TypeConverter
    fun toIndexingStatus(value: String): IndexingStatus =
        IndexingStatus.entries.firstOrNull { it.name == value } ?: IndexingStatus.DISCOVERED

    @TypeConverter
    fun fromDocumentFormat(value: DocumentFormat): String = value.name

    @TypeConverter
    fun toDocumentFormat(value: String): DocumentFormat =
        DocumentFormat.entries.firstOrNull { it.name == value } ?: DocumentFormat.TXT

    @TypeConverter
    fun fromSavedLinkContentType(value: SavedLinkContentType): String = value.name

    @TypeConverter
    fun toSavedLinkContentType(value: String): SavedLinkContentType =
        SavedLinkContentType.entries.firstOrNull { it.name == value } ?: SavedLinkContentType.WEBSITE

    @TypeConverter
    fun fromSavedLinkMetadataStatus(value: SavedLinkMetadataStatus): String = value.name

    @TypeConverter
    fun toSavedLinkMetadataStatus(value: String): SavedLinkMetadataStatus =
        SavedLinkMetadataStatus.entries.firstOrNull { it.name == value } ?: SavedLinkMetadataStatus.PENDING
}

@Database(
    entities = [
        IndexedFolderEntity::class,
        DocumentEntity::class,
        DocumentPageEntity::class,
        DocumentMetadataEntity::class,
        DocumentChunkEntity::class,
        SavedLinkEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
@TypeConverters(QuickDocsConverters::class)
abstract class QuickDocsDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun documentDao(): DocumentDao
    abstract fun documentPageDao(): DocumentPageDao
    abstract fun documentMetadataDao(): DocumentMetadataDao
    abstract fun documentChunkDao(): DocumentChunkDao
    abstract fun savedLinkDao(): SavedLinkDao

    companion object {
        private const val DB_NAME = "quick_docs.db"

        private const val CREATE_FTS5_SQL = """
            CREATE VIRTUAL TABLE IF NOT EXISTS `documents_fts` USING fts5(
                document_id UNINDEXED,
                title,
                description,
                metadata,
                body,
                tokenize='unicode61'
            )
        """

        private const val CREATE_LINKS_FTS5_SQL = """
            CREATE VIRTUAL TABLE IF NOT EXISTS `links_fts` USING fts5(
                link_id UNINDEXED,
                title,
                site_name,
                creator_name,
                extracted_description,
                user_description,
                url_tokens,
                tokenize='unicode61'
            )
        """

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE documents ADD COLUMN pageCount INTEGER")
                connection.execSQL("ALTER TABLE documents ADD COLUMN textLength INTEGER NOT NULL DEFAULT 0")
                connection.execSQL("ALTER TABLE documents ADD COLUMN textPreview TEXT")
                connection.execSQL("ALTER TABLE documents ADD COLUMN extractionMethod TEXT")
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_pages` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `documentId` INTEGER NOT NULL,
                        `pageNumber` INTEGER NOT NULL,
                        `sectionLabel` TEXT,
                        `textContent` TEXT NOT NULL,
                        `usedOcr` INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_document_pages_documentId` ON `document_pages` (`documentId`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_document_pages_documentId_pageNumber` ON `document_pages` (`documentId`, `pageNumber`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_metadata` (
                        `documentId` INTEGER NOT NULL,
                        `category` TEXT,
                        `datesJoined` TEXT,
                        `amountsJoined` TEXT,
                        `invoiceNumbersJoined` TEXT,
                        `policyNumbersJoined` TEXT,
                        `organisationsJoined` TEXT,
                        `personNamesJoined` TEXT,
                        `productNamesJoined` TEXT,
                        `keywordsJoined` TEXT,
                        `source` TEXT NOT NULL DEFAULT 'DETERMINISTIC',
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`documentId`),
                        FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_chunks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `documentId` INTEGER NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `chunkIndex` INTEGER NOT NULL,
                        `startPage` INTEGER NOT NULL,
                        `endPage` INTEGER NOT NULL,
                        `textContent` TEXT NOT NULL,
                        `contentHash` TEXT NOT NULL,
                        `embeddingBlob` BLOB NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_document_chunks_documentId` ON `document_chunks` (`documentId`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_document_chunks_documentId_sourceType_chunkIndex` ON `document_chunks` (`documentId`, `sourceType`, `chunkIndex`)")
                connection.execSQL(CREATE_FTS5_SQL.trimIndent())
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE documents ADD COLUMN aiSummary TEXT")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE document_metadata ADD COLUMN aiDescription TEXT")
                connection.execSQL("ALTER TABLE document_metadata ADD COLUMN aiTagsJoined TEXT")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(connection: SQLiteConnection) {
                // Rebuild documents without aiSummary and clamp legacy user descriptions to 500 chars.
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `documents_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `contentUri` TEXT NOT NULL,
                        `folderTreeUri` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `relativePath` TEXT NOT NULL,
                        `extension` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `lastModified` INTEGER NOT NULL,
                        `documentFormat` TEXT NOT NULL,
                        `documentCategory` TEXT,
                        `userDescription` TEXT,
                        `pageCount` INTEGER,
                        `textLength` INTEGER NOT NULL,
                        `textPreview` TEXT,
                        `extractionMethod` TEXT,
                        `isRepresentativeSample` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `errorMessage` TEXT,
                        `discoveredAt` INTEGER NOT NULL,
                        `lastScannedAt` INTEGER NOT NULL,
                        `indexedAt` INTEGER,
                        FOREIGN KEY(`folderTreeUri`) REFERENCES `indexed_folders`(`treeUri`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    """
                    INSERT INTO `documents_new` (
                        id, contentUri, folderTreeUri, displayName, relativePath, extension, mimeType,
                        sizeBytes, lastModified, documentFormat, documentCategory, userDescription,
                        pageCount, textLength, textPreview, extractionMethod, isRepresentativeSample,
                        status, errorMessage, discoveredAt, lastScannedAt, indexedAt
                    )
                    SELECT
                        id, contentUri, folderTreeUri, displayName, relativePath, extension, mimeType,
                        sizeBytes, lastModified, documentFormat, documentCategory,
                        CASE WHEN userDescription IS NOT NULL AND LENGTH(userDescription) > 500
                             THEN SUBSTR(userDescription, 1, 500)
                             ELSE userDescription END,
                        pageCount, textLength, textPreview, extractionMethod, 0,
                        status, errorMessage, discoveredAt, lastScannedAt, indexedAt
                    FROM `documents`
                    """.trimIndent(),
                )
                connection.execSQL("DROP TABLE `documents`")
                connection.execSQL("ALTER TABLE `documents_new` RENAME TO `documents`")
                connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_documents_contentUri` ON `documents` (`contentUri`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_documents_folderTreeUri` ON `documents` (`folderTreeUri`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_documents_status` ON `documents` (`status`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_documents_lastModified` ON `documents` (`lastModified`)")

                // Rebuild document_metadata without LLM-only fields.
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_metadata_new` (
                        `documentId` INTEGER NOT NULL,
                        `category` TEXT,
                        `datesJoined` TEXT,
                        `amountsJoined` TEXT,
                        `invoiceNumbersJoined` TEXT,
                        `policyNumbersJoined` TEXT,
                        `organisationsJoined` TEXT,
                        `personNamesJoined` TEXT,
                        `productNamesJoined` TEXT,
                        `keywordsJoined` TEXT,
                        `source` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`documentId`),
                        FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    """
                    INSERT INTO `document_metadata_new` (
                        documentId, category, datesJoined, amountsJoined, invoiceNumbersJoined,
                        policyNumbersJoined, organisationsJoined, personNamesJoined, productNamesJoined,
                        keywordsJoined, source, updatedAt
                    )
                    SELECT
                        documentId, category, datesJoined, amountsJoined, invoiceNumbersJoined,
                        policyNumbersJoined, organisationsJoined, personNamesJoined, productNamesJoined,
                        keywordsJoined, 'DETERMINISTIC', updatedAt
                    FROM `document_metadata`
                    """.trimIndent(),
                )
                connection.execSQL("DROP TABLE `document_metadata`")
                connection.execSQL("ALTER TABLE `document_metadata_new` RENAME TO `document_metadata`")

                // Remove legacy generative summary embeddings.
                connection.execSQL("DELETE FROM `document_chunks` WHERE `sourceType` = 'SUMMARY'")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_links` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `originalUrl` TEXT NOT NULL,
                        `normalizedUrl` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `userDescription` TEXT,
                        `extractedDescription` TEXT,
                        `siteName` TEXT NOT NULL,
                        `creatorName` TEXT,
                        `thumbnailUrl` TEXT,
                        `thumbnailLocalPath` TEXT,
                        `contentType` TEXT NOT NULL,
                        `metadataStatus` TEXT NOT NULL,
                        `contentHash` TEXT,
                        `embeddingBlob` BLOB,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_links_normalizedUrl` ON `saved_links` (`normalizedUrl`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_links_createdAt` ON `saved_links` (`createdAt`)")
                connection.execSQL(CREATE_LINKS_FTS5_SQL.trimIndent())
            }
        }

        @Volatile
        private var instance: QuickDocsDatabase? = null

        fun getInstance(context: Context): QuickDocsDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder<QuickDocsDatabase>(
                    context = context.applicationContext,
                    name = DB_NAME,
                )
                    .setDriver(BundledSQLiteDriver())
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                    )
                    .addCallback(
                        object : Callback() {
                            override fun onCreate(connection: SQLiteConnection) {
                                connection.execSQL(CREATE_FTS5_SQL.trimIndent())
                                connection.execSQL(CREATE_LINKS_FTS5_SQL.trimIndent())
                            }
                        },
                    )
                    .build()
                    .also { instance = it }
            }
    }
}
