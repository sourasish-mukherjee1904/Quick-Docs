package com.quickdocs.app.data.ai

import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import com.quickdocs.app.data.local.QuickDocsDatabase
import java.util.Locale

data class FtsMatch(
    val documentId: Long,
    val bm25Score: Double,
    val snippet: String?,
)

data class LinkFtsMatch(
    val linkId: Long,
    val bm25Score: Double,
    val snippet: String?,
)

class FtsIndexManager(
    private val database: QuickDocsDatabase,
) {

    suspend fun upsertDocument(
        documentId: Long,
        title: String,
        description: String,
        metadata: String,
        body: String,
    ) {
        database.useWriterConnection { transactor ->
            transactor.withTransaction<Unit>(androidx.room.Transactor.SQLiteTransactionType.IMMEDIATE) {
                usePrepared("DELETE FROM documents_fts WHERE document_id = ?") { stmt ->
                    stmt.bindLong(1, documentId)
                    stmt.step()
                }
                usePrepared(
                    "INSERT INTO documents_fts(document_id, title, description, metadata, body) VALUES (?, ?, ?, ?, ?)",
                ) { stmt ->
                    stmt.bindLong(1, documentId)
                    stmt.bindText(2, title)
                    stmt.bindText(3, description)
                    stmt.bindText(4, metadata)
                    stmt.bindText(5, body)
                    stmt.step()
                }
            }
        }
    }

    suspend fun updateDescription(documentId: Long, description: String) {
        database.useWriterConnection { transactor ->
            transactor.usePrepared(
                "UPDATE documents_fts SET description = ? WHERE document_id = ?",
            ) { stmt ->
                stmt.bindText(1, description)
                stmt.bindLong(2, documentId)
                stmt.step()
            }
        }
    }

    suspend fun deleteDocuments(documentIds: List<Long>) {
        if (documentIds.isEmpty()) return
        database.useWriterConnection { transactor ->
            transactor.withTransaction<Unit>(androidx.room.Transactor.SQLiteTransactionType.IMMEDIATE) {
                for (id in documentIds) {
                    usePrepared("DELETE FROM documents_fts WHERE document_id = ?") { stmt ->
                        stmt.bindLong(1, id)
                        stmt.step()
                    }
                }
            }
        }
    }

    suspend fun hasFtsEntry(documentId: Long): Boolean {
        return database.useReaderConnection { transactor ->
            transactor.usePrepared("SELECT 1 FROM documents_fts WHERE document_id = ? LIMIT 1") { stmt ->
                stmt.bindLong(1, documentId)
                stmt.step()
            }
        }
    }

    suspend fun search(rawQuery: String, limit: Int = 50): List<FtsMatch> {
        val ftsQuery = buildSafeFtsQuery(rawQuery) ?: return emptyList()
        return database.useReaderConnection { transactor ->
            val sql = """
                SELECT document_id,
                       bm25(documents_fts, 3.0, 3.0, 2.0, 1.0) AS rank_score,
                       snippet(documents_fts, 4, '', '', '…', 18) AS hit_snippet
                FROM documents_fts
                WHERE documents_fts MATCH ?
                ORDER BY rank_score ASC
                LIMIT ?
            """.trimIndent()
            transactor.usePrepared(sql) { stmt ->
                stmt.bindText(1, ftsQuery)
                stmt.bindLong(2, limit.toLong())
                val results = mutableListOf<FtsMatch>()
                while (stmt.step()) {
                    val docId = stmt.getLong(0)
                    val score = stmt.getDouble(1)
                    val snippet = if (stmt.isNull(2)) null else stmt.getText(2)
                    results.add(FtsMatch(documentId = docId, bm25Score = score, snippet = snippet))
                }
                results
            }
        }
    }

    suspend fun upsertSavedLink(
        linkId: Long,
        title: String,
        siteName: String,
        creatorName: String,
        extractedDescription: String,
        userDescription: String,
        urlTokens: String,
    ) {
        database.useWriterConnection { transactor ->
            transactor.withTransaction<Unit>(androidx.room.Transactor.SQLiteTransactionType.IMMEDIATE) {
                usePrepared("DELETE FROM links_fts WHERE link_id = ?") { stmt ->
                    stmt.bindLong(1, linkId)
                    stmt.step()
                }
                usePrepared(
                    """
                    INSERT INTO links_fts(
                        link_id, title, site_name, creator_name, extracted_description, user_description, url_tokens
                    ) VALUES (?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                ) { stmt ->
                    stmt.bindLong(1, linkId)
                    stmt.bindText(2, title)
                    stmt.bindText(3, siteName)
                    stmt.bindText(4, creatorName)
                    stmt.bindText(5, extractedDescription)
                    stmt.bindText(6, userDescription)
                    stmt.bindText(7, urlTokens)
                    stmt.step()
                }
            }
        }
    }

    suspend fun deleteSavedLink(linkId: Long) {
        database.useWriterConnection { transactor ->
            transactor.usePrepared("DELETE FROM links_fts WHERE link_id = ?") { stmt ->
                stmt.bindLong(1, linkId)
                stmt.step()
            }
        }
    }

    suspend fun searchSavedLinks(rawQuery: String, limit: Int = 50): List<LinkFtsMatch> {
        val ftsQuery = buildSafeFtsQuery(rawQuery) ?: return emptyList()
        return database.useReaderConnection { transactor ->
            val sql = """
                SELECT link_id,
                       bm25(links_fts, 3.5, 2.0, 2.0, 1.5, 3.0, 0.8) AS rank_score,
                       snippet(links_fts, 4, '', '', '…', 18) AS hit_snippet
                FROM links_fts
                WHERE links_fts MATCH ?
                ORDER BY rank_score ASC
                LIMIT ?
            """.trimIndent()
            transactor.usePrepared(sql) { stmt ->
                stmt.bindText(1, ftsQuery)
                stmt.bindLong(2, limit.toLong())
                val results = mutableListOf<LinkFtsMatch>()
                while (stmt.step()) {
                    val linkId = stmt.getLong(0)
                    val score = stmt.getDouble(1)
                    val snippet = if (stmt.isNull(2)) null else stmt.getText(2)
                    results.add(LinkFtsMatch(linkId = linkId, bm25Score = score, snippet = snippet))
                }
                results
            }
        }
    }

    companion object {
        private val tokenRegex = Regex("[a-z0-9]+")

        private val synonymDictionary = mapOf(
            "bill" to listOf("invoice", "receipt"),
            "invoice" to listOf("bill", "receipt"),
            "receipt" to listOf("bill", "invoice"),
            "schedule" to listOf("timetable", "routine"),
            "timetable" to listOf("schedule", "routine"),
            "marksheet" to listOf("transcript", "grade", "semester"),
            "transcript" to listOf("marksheet", "grade"),
            "warranty" to listOf("guarantee", "coverage"),
            "laptop" to listOf("notebook", "computer"),
            "phone" to listOf("mobile", "smartphone"),
            "purchase" to listOf("invoice", "receipt", "order"),
            "video" to listOf("youtube", "tutorial", "lecture"),
            "tutorial" to listOf("guide", "course", "video"),
            "article" to listOf("blog", "post", "guide"),
            "docs" to listOf("documentation", "reference", "guide"),
        )

        fun buildSafeFtsQuery(rawQuery: String): String? {
            val baseTokens = tokenRegex.findAll(rawQuery.lowercase(Locale.ROOT))
                .map { it.value }
                .filter { it.length >= 2 }
                .distinct()
                .take(8)
                .toList()
            if (baseTokens.isEmpty()) return null

            val expanded = LinkedHashSet<String>(baseTokens.size * 2)
            for (token in baseTokens) {
                expanded.add(token)
                synonymDictionary[token]?.forEach { syn ->
                    if (expanded.size < 14) expanded.add(syn)
                }
            }
            return expanded.joinToString(" OR ") { token -> "\"$token\"*" }
        }
    }
}
