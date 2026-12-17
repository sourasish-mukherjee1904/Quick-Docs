package com.quickdocs.app.data.saf

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.quickdocs.app.data.local.entity.DocumentFormat

data class DiscoveredSafFile(
    val contentUri: String,
    val displayName: String,
    val relativePath: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val documentFormat: DocumentFormat,
)

sealed interface SafScanResult {
    data class Success(
        val folderDisplayName: String,
        val files: List<DiscoveredSafFile>,
    ) : SafScanResult

    data class PermissionRevoked(val reason: String) : SafScanResult
    data class Failed(val reason: String) : SafScanResult
}

class SafStorageScanner(context: Context) {

    private val appContext = context.applicationContext
    private val contentResolver: ContentResolver = appContext.contentResolver

    fun takePersistableReadPermission(treeUri: Uri): Result<Unit> = runCatching {
        contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }

    fun releasePersistableReadPermission(treeUri: Uri) {
        runCatching {
            contentResolver.releasePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    fun hasPersistedReadPermission(treeUri: Uri): Boolean {
        val target = treeUri.toString()
        return contentResolver.persistedUriPermissions.any { permission ->
            permission.uri.toString() == target && permission.isReadPermission
        }
    }

    fun resolveTreeDisplayName(treeUri: Uri): String {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (treeDocId != null) {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val name = runCatching {
                contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            if (!name.isNullOrBlank()) return name

            // Fallback to readable suffix from tree doc ID (e.g., "primary:Download/Invoices" -> "Invoices")
            val readable = treeDocId.substringAfter(':', treeDocId).trim('/')
            if (readable.isNotEmpty()) {
                return readable.substringAfterLast('/')
            }
        }
        return treeUri.lastPathSegment ?: "Selected Folder"
    }

    fun scanFolderTree(treeUri: Uri): SafScanResult {
        if (!hasPersistedReadPermission(treeUri)) {
            return SafScanResult.PermissionRevoked("Folder access permission was revoked or expired.")
        }

        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrElse {
            return SafScanResult.Failed("Invalid folder URI.")
        }
        val rootDisplayName = resolveTreeDisplayName(treeUri)

        return try {
            val discovered = mutableListOf<DiscoveredSafFile>()
            val visitedDirs = HashSet<String>()
            val dirStack = ArrayDeque<Pair<String, String>>()
            dirStack.addLast(rootDocId to rootDisplayName)

            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )

            while (dirStack.isNotEmpty()) {
                val (currentDocId, currentPath) = dirStack.removeLast()
                if (!visitedDirs.add(currentDocId)) continue

                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
                contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                        val displayName = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                        val mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                        if (docId.isNullOrBlank() || displayName.isNullOrBlank()) continue

                        // Skip hidden/system entries such as ".trashed-*" or ".thumbnails"
                        if (displayName.startsWith(".")) continue

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            dirStack.addLast(docId to "$currentPath/$displayName")
                        } else {
                            val spec = SupportedFormats.detect(displayName, mimeType) ?: continue
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                            val lastModified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L

                            discovered.add(
                                DiscoveredSafFile(
                                    contentUri = docUri.toString(),
                                    displayName = displayName,
                                    relativePath = "$currentPath/$displayName",
                                    extension = spec.normalizedExtension,
                                    mimeType = mimeType?.takeIf { it.isNotBlank() } ?: spec.canonicalMimeType,
                                    sizeBytes = size,
                                    lastModified = lastModified,
                                    documentFormat = spec.format,
                                ),
                            )
                        }
                    }
                }
            }

            SafScanResult.Success(
                folderDisplayName = rootDisplayName,
                files = discovered,
            )
        } catch (_: SecurityException) {
            SafScanResult.PermissionRevoked("Read permission for this folder was revoked.")
        } catch (e: Exception) {
            SafScanResult.Failed(e.message ?: "Unable to access selected folder.")
        }
    }

    fun isDocumentReadable(contentUri: Uri): Boolean {
        return try {
            contentResolver.openAssetFileDescriptor(contentUri, "r")?.use { true } ?: false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun inspectSingleDocument(uri: Uri): Result<DiscoveredSafFile> {
        return runCatching {
            var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "document"
            var sizeBytes = 0L
            var lastModified = System.currentTimeMillis()

            contentResolver.query(
                uri,
                arrayOf(
                    OpenableColumns.DISPLAY_NAME,
                    OpenableColumns.SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                    if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                        lastModified = cursor.getLong(modIdx)
                    }
                }
            }

            val mimeType = contentResolver.getType(uri)
            val spec = SupportedFormats.detect(displayName, mimeType)
                ?: throw IllegalArgumentException(
                    "Unsupported file format for \"$displayName\". Supported: PDF, JPG, PNG, DOCX, XLSX, TXT.",
                )

            DiscoveredSafFile(
                contentUri = uri.toString(),
                displayName = displayName,
                relativePath = "Individual file • $displayName",
                extension = spec.normalizedExtension,
                mimeType = mimeType?.takeIf { it.isNotBlank() } ?: spec.canonicalMimeType,
                sizeBytes = sizeBytes,
                lastModified = lastModified,
                documentFormat = spec.format,
            )
        }
    }
}
