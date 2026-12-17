package com.quickdocs.app.data.extraction

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class OcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeImageUri(contentResolver: ContentResolver, uri: Uri): ExtractionOutput {
        val rotationDegrees = readExifRotationDegrees(contentResolver, uri)
        val bitmap = decodeSampledBitmap(contentResolver, uri, maxDimension = 2048)
            ?: throw IOException("Unable to decode image.")
        return try {
            val recognized = recognizeBitmap(bitmap, rotationDegrees)
            val normalized = TextNormalization.normalize(recognized)
            val pages = if (normalized.isEmpty()) {
                emptyList()
            } else {
                listOf(
                    ExtractedPage(
                        pageNumber = 1,
                        sectionLabel = "Image OCR",
                        text = normalized,
                        usedOcr = true,
                    ),
                )
            }
            ExtractionOutput(pages = pages, method = "MLKIT_OCR")
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun recognizeBitmap(bitmap: Bitmap, rotationDegrees: Int = 0): String {
        val inputImage = InputImage.fromBitmap(bitmap, rotationDegrees)
        return suspendCancellableCoroutine { cont ->
            recognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    if (cont.isActive) {
                        cont.resume(visionText.text.orEmpty())
                    }
                }
                .addOnFailureListener { exc ->
                    if (cont.isActive) {
                        cont.resumeWithException(exc)
                    }
                }
        }
    }

    private fun decodeSampledBitmap(
        contentResolver: ContentResolver,
        uri: Uri,
        maxDimension: Int,
    ): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }
        val width = boundsOptions.outWidth
        val height = boundsOptions.outHeight
        if (width <= 0 || height <= 0) return null

        var sampleSize = 1
        while ((width / sampleSize) > maxDimension || (height / sampleSize) > maxDimension) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        }
    }

    private fun readExifRotationDegrees(contentResolver: ContentResolver, uri: Uri): Int {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)
    }
}
