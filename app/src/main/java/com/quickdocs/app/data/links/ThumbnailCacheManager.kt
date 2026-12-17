package com.quickdocs.app.data.links

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.quickdocs.app.data.ai.DocumentChunker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Caches small compressed thumbnails in app-private storage (~320px JPEG) without full-res downloads.
 */
class ThumbnailCacheManager(
    context: Context,
    private val httpClient: SafeHttpClient = SafeHttpClient(),
) {
    private val thumbDir = File(context.applicationContext.filesDir, "link_thumbs")

    suspend fun cacheThumbnail(normalizedUrl: String, thumbnailUrl: String?): String? = withContext(Dispatchers.IO) {
        if (thumbnailUrl.isNullOrBlank()) return@withContext null
        val targetFile = File(thumbDir, "${DocumentChunker.sha256(normalizedUrl)}.jpg")
        if (targetFile.exists() && targetFile.length() > 0L) {
            return@withContext targetFile.absolutePath
        }

        val fetch = httpClient.fetchBounded(
            url = thumbnailUrl,
            maxBytes = 2 * 1024 * 1024,
            stopAtHeadEnd = false,
            acceptHeader = "image/jpeg,image/png,image/webp,image/*;q=0.8",
        )
        if (fetch !is SafeHttpResult.Success) return@withContext null

        val bytes = fetch.bytes
        if (bytes.isEmpty()) return@withContext null

        return@withContext runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > MAX_DIMENSION_PX * 2 ||
                bounds.outHeight / sampleSize > MAX_DIMENSION_PX * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: return@runCatching null

            val scaled = scaleDownIfNeeded(bitmap, MAX_DIMENSION_PX)
            try {
                if (!thumbDir.exists()) thumbDir.mkdirs()
                FileOutputStream(targetFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                targetFile.absolutePath
            } finally {
                if (scaled !== bitmap) scaled.recycle()
                bitmap.recycle()
            }
        }.getOrNull()
    }

    fun deleteThumbnail(localPath: String?) {
        if (localPath.isNullOrBlank()) return
        runCatching { File(localPath).delete() }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDim && height <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / width, maxDim.toFloat() / height)
        val newW = (width * ratio).toInt().coerceAtLeast(1)
        val newH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    companion object {
        private const val MAX_DIMENSION_PX = 320
    }
}
