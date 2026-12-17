package com.quickdocs.app.data.scan

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.quickdocs.app.BuildConfig
import com.quickdocs.app.data.repository.DocumentRepository
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class ScanStorageTarget(val label: String) {
    SHARED_DOCUMENTS("Documents/Quick-Docs/ (Recommended)"),
    PRIVATE_APP_STORAGE("Quick-Docs Private Storage"),
}

data class SavedScanResult(
    val contentUri: String,
    val folderTreeUri: String,
    val folderDisplayName: String,
    val displayName: String,
    val relativePath: String,
    val sizeBytes: Long,
    val lastModified: Long,
)

class ScannedDocumentWriter(context: Context) {

    private val appContext = context.applicationContext

    fun createTempPageFile(pageIndex: Int): File {
        val dir = File(appContext.cacheDir, "scan_staging").apply { mkdirs() }
        return File(dir, "page_${System.currentTimeMillis()}_$pageIndex.jpg")
    }

    fun loadDisplayBitmap(file: File, maxDimension: Int = 1600): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while ((bounds.outWidth / sampleSize) > maxDimension || (bounds.outHeight / sampleSize) > maxDimension) {
            sampleSize *= 2
        }
        val decoded = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null

        val rotation = readExifRotation(file)
        if (rotation == 0f) return decoded

        val matrix = Matrix().apply { postRotate(rotation) }
        return try {
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded) decoded.recycle()
            rotated
        } catch (_: OutOfMemoryError) {
            decoded
        }
    }

    fun cropPageInPlace(file: File, normalizedRect: RectF): Boolean {
        val bitmap = loadDisplayBitmap(file, maxDimension = 2400) ?: return false
        return try {
            val left = (normalizedRect.left.coerceIn(0f, 0.9f) * bitmap.width).roundToInt()
            val top = (normalizedRect.top.coerceIn(0f, 0.9f) * bitmap.height).roundToInt()
            val right = (normalizedRect.right.coerceIn(normalizedRect.left + 0.1f, 1f) * bitmap.width).roundToInt()
            val bottom = (normalizedRect.bottom.coerceIn(normalizedRect.top + 0.1f, 1f) * bitmap.height).roundToInt()

            val width = (right - left).coerceAtLeast(16)
            val height = (bottom - top).coerceAtLeast(16)
            val cropped = Bitmap.createBitmap(bitmap, left, top, width, height)
            try {
                FileOutputStream(file).use { out ->
                    cropped.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                true
            } finally {
                if (cropped !== bitmap) cropped.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }

    fun rotateAndStraightenInPlace(file: File, degrees: Float): Boolean {
        if (kotlin.math.abs(degrees) < 0.05f) return true
        val bitmap = loadDisplayBitmap(file, maxDimension = 2400) ?: return false
        return try {
            val matrix = Matrix().apply { postRotate(degrees) }
            val rotatedRaw = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            val finalBitmap = if (kotlin.math.abs(degrees % 90f) < 0.05f) {
                rotatedRaw
            } else {
                // Replace transparent rotation corners with crisp white paper background.
                Bitmap.createBitmap(rotatedRaw.width, rotatedRaw.height, Bitmap.Config.ARGB_8888).also { whiteBacked ->
                    val canvas = Canvas(whiteBacked)
                    canvas.drawColor(Color.WHITE)
                    canvas.drawBitmap(rotatedRaw, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                    rotatedRaw.recycle()
                }
            }
            try {
                FileOutputStream(file).use { out ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                true
            } finally {
                if (finalBitmap !== bitmap) finalBitmap.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }

    fun saveAsPdf(
        pageFiles: List<File>,
        requestedName: String,
        target: ScanStorageTarget,
    ): Result<SavedScanResult> = runCatching {
        require(pageFiles.isNotEmpty()) { "Capture at least one page before saving." }
        val baseName = sanitizeBaseName(requestedName)
        val fileName = "$baseName.pdf"
        val now = System.currentTimeMillis()

        val tempPdf = File(appContext.cacheDir, "scan_staging/$fileName").apply {
            parentFile?.mkdirs()
        }

        try {
            writePdfFromPages(pageFiles, tempPdf)
            val sizeBytes = tempPdf.length()

            when (target) {
                ScanStorageTarget.SHARED_DOCUMENTS -> writeToSharedDocuments(tempPdf, fileName, sizeBytes, now)
                ScanStorageTarget.PRIVATE_APP_STORAGE -> writeToPrivateStorage(tempPdf, fileName, sizeBytes, now)
            }
        } finally {
            tempPdf.delete()
        }
    }

    fun clearStagingFiles(files: List<File>) {
        files.forEach { it.delete() }
    }

    private fun writePdfFromPages(pageFiles: List<File>, destPdf: File) {
        val pdfDocument = PdfDocument()
        try {
            pageFiles.forEachIndexed { idx, imageFile ->
                val bitmap = loadDisplayBitmap(imageFile, maxDimension = 1800)
                    ?: throw IOException("Unable to read scanned page ${idx + 1}.")
                try {
                    val targetWidth = 1240
                    val scale = targetWidth.toFloat() / bitmap.width.coerceAtLeast(1)
                    val targetHeight = (bitmap.height * scale).roundToInt().coerceAtLeast(100)

                    val pageInfo = PdfDocument.PageInfo.Builder(targetWidth, targetHeight, idx + 1).create()
                    val page = pdfDocument.startPage(pageInfo)
                    val destRect = RectF(0f, 0f, targetWidth.toFloat(), targetHeight.toFloat())
                    page.canvas.drawBitmap(bitmap, null, destRect, null)
                    pdfDocument.finishPage(page)
                } finally {
                    bitmap.recycle()
                }
            }

            FileOutputStream(destPdf).use { out ->
                pdfDocument.writeTo(out)
            }
        } finally {
            pdfDocument.close()
        }
    }

    private fun writeToSharedDocuments(
        sourcePdf: File,
        fileName: String,
        sizeBytes: Long,
        now: Long,
    ): SavedScanResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relativeDir = "${Environment.DIRECTORY_DOCUMENTS}/Quick-Docs"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri: Uri = appContext.contentResolver.insert(collection, values)
                ?: throw IOException("Unable to create file in Documents/Quick-Docs/.")

            try {
                appContext.contentResolver.openOutputStream(uri)?.use { out ->
                    sourcePdf.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IOException("Unable to write scanned PDF to Documents/Quick-Docs/.")

                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                appContext.contentResolver.update(uri, doneValues, null, null)
            } catch (e: Exception) {
                appContext.contentResolver.delete(uri, null, null)
                throw e
            }

            return SavedScanResult(
                contentUri = uri.toString(),
                folderTreeUri = DocumentRepository.SCANNED_SHARED_TREE_URI,
                folderDisplayName = "Scanned (Documents/Quick-Docs)",
                displayName = fileName,
                relativePath = "Documents/Quick-Docs/$fileName",
                sizeBytes = sizeBytes,
                lastModified = now,
            )
        }

        // Fallback for API 26-28: try public Documents/Quick-Docs if writable, else private storage.
        val publicDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "Quick-Docs",
        )
        return if (publicDir.exists() || publicDir.mkdirs()) {
            val dest = File(publicDir, fileName)
            sourcePdf.copyTo(dest, overwrite = true)
            SavedScanResult(
                contentUri = Uri.fromFile(dest).toString(),
                folderTreeUri = DocumentRepository.SCANNED_SHARED_TREE_URI,
                folderDisplayName = "Scanned (Documents/Quick-Docs)",
                displayName = fileName,
                relativePath = "Documents/Quick-Docs/$fileName",
                sizeBytes = sizeBytes,
                lastModified = now,
            )
        } else {
            writeToPrivateStorage(sourcePdf, fileName, sizeBytes, now)
        }
    }

    private fun writeToPrivateStorage(
        sourcePdf: File,
        fileName: String,
        sizeBytes: Long,
        now: Long,
    ): SavedScanResult {
        val dir = File(appContext.filesDir, "scanned_docs").apply { mkdirs() }
        val dest = File(dir, fileName)
        sourcePdf.copyTo(dest, overwrite = true)
        val uri = FileProvider.getUriForFile(
            appContext,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            dest,
        )
        return SavedScanResult(
            contentUri = uri.toString(),
            folderTreeUri = DocumentRepository.SCANNED_PRIVATE_TREE_URI,
            folderDisplayName = "Scanned (Private Storage)",
            displayName = fileName,
            relativePath = "Private Storage/scanned_docs/$fileName",
            sizeBytes = sizeBytes,
            lastModified = now,
        )
    }

    private fun sanitizeBaseName(raw: String): String {
        val cleaned = raw.trim()
            .removeSuffix(".pdf")
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
        if (cleaned.isNotEmpty()) return cleaned
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "QuickDocs_Scan_$stamp"
    }

    private fun readExifRotation(file: File): Float {
        return runCatching {
            when (ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
    }
}
