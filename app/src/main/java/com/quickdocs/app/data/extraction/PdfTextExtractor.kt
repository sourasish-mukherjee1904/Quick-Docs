package com.quickdocs.app.data.extraction

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import kotlin.math.roundToInt

class PdfTextExtractor(
    context: Context,
    private val ocrEngine: OcrEngine,
) {
    private val appContext = context.applicationContext

    @Volatile
    private var pdfBoxInitialized = false

    private fun ensurePdfBoxInitialized() {
        if (!pdfBoxInitialized) {
            synchronized(this) {
                if (!pdfBoxInitialized) {
                    PDFBoxResourceLoader.init(appContext)
                    pdfBoxInitialized = true
                }
            }
        }
    }

    suspend fun extract(contentResolver: ContentResolver, uri: Uri): ExtractionOutput {
        ensurePdfBoxInitialized()

        val selectableByPage = linkedMapOf<Int, String>()
        val pagesNeedingOcr = mutableListOf<Int>()
        var totalPages = 0
        var sampledIndices: List<Int> = emptyList()

        // Pass 1: Sample representative pages on large PDFs and extract selectable text via PDFBox temp-file mode.
        contentResolver.openInputStream(uri)?.use { stream ->
            PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                totalPages = doc.numberOfPages
                sampledIndices = RepresentativeTextSelector.selectRepresentativePageIndices(totalPages)
                val stripper = PDFTextStripper()
                for (pageIndex in sampledIndices) {
                    currentCoroutineContext().ensureActive()
                    val oneBased = pageIndex + 1
                    stripper.startPage = oneBased
                    stripper.endPage = oneBased
                    val raw = runCatching { stripper.getText(doc) }.getOrDefault("")
                    val normalized = TextNormalization.normalize(raw)
                    if (TextNormalization.hasMeaningfulSelectableText(normalized)) {
                        selectableByPage[pageIndex] = normalized
                    } else {
                        pagesNeedingOcr.add(pageIndex)
                    }
                }
            }
        } ?: throw IOException("Unable to open PDF stream.")

        // Pass 2: Run OCR ONLY on sampled pages that lacked selectable text.
        val ocrByPage = linkedMapOf<Int, String>()
        if (pagesNeedingOcr.isNotEmpty()) {
            contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for (pageIndex in pagesNeedingOcr) {
                        currentCoroutineContext().ensureActive()
                        if (pageIndex >= renderer.pageCount) continue
                        val ocrText = renderAndOcrPage(renderer, pageIndex)
                        if (ocrText.isNotBlank()) {
                            ocrByPage[pageIndex] = ocrText
                        }
                    }
                }
            } ?: throw IOException("Unable to open PDF file descriptor for OCR.")
        }

        val extractedPages = mutableListOf<ExtractedPage>()
        for (pageIndex in sampledIndices) {
            val selectable = selectableByPage[pageIndex]
            val ocr = ocrByPage[pageIndex]
            when {
                !selectable.isNullOrBlank() -> extractedPages.add(
                    ExtractedPage(
                        pageNumber = pageIndex + 1,
                        sectionLabel = "Page ${pageIndex + 1}",
                        text = selectable,
                        usedOcr = false,
                    ),
                )
                !ocr.isNullOrBlank() -> extractedPages.add(
                    ExtractedPage(
                        pageNumber = pageIndex + 1,
                        sectionLabel = "Page ${pageIndex + 1} (OCR)",
                        text = ocr,
                        usedOcr = true,
                    ),
                )
            }
        }

        val method = when {
            selectableByPage.isNotEmpty() && ocrByPage.isNotEmpty() -> "PDF_MIXED"
            ocrByPage.isNotEmpty() -> "PDF_OCR"
            else -> "PDF_TEXT"
        }

        val pageSampled = totalPages > sampledIndices.size
        val (cappedPages, isSampled) = RepresentativeTextSelector.selectRepresentativePages(
            pages = extractedPages,
            alreadyPageSampled = pageSampled,
        )

        return ExtractionOutput(
            pages = cappedPages,
            method = method,
            totalDocumentPages = totalPages,
            isRepresentativeSample = isSampled,
        )
    }

    private suspend fun renderAndOcrPage(renderer: PdfRenderer, pageIndex: Int): String {
        renderer.openPage(pageIndex).use { page ->
            val maxEdge = 1600
            val scale = minOf(
                maxEdge.toFloat() / page.width.coerceAtLeast(1),
                maxEdge.toFloat() / page.height.coerceAtLeast(1),
                2.0f,
            )
            val width = (page.width * scale).roundToInt().coerceAtLeast(1)
            val height = (page.height * scale).roundToInt().coerceAtLeast(1)

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            return try {
                // Fill white background so transparent PDFs render crisply for OCR.
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                TextNormalization.normalize(ocrEngine.recognizeBitmap(bitmap))
            } finally {
                bitmap.recycle()
            }
        }
    }
}
