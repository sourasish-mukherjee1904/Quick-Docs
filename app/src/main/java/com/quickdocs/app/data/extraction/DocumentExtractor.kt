package com.quickdocs.app.data.extraction

import android.content.Context
import android.net.Uri
import com.quickdocs.app.data.local.entity.DocumentEntity
import com.quickdocs.app.data.local.entity.DocumentFormat
import java.io.IOException

class DocumentExtractor(
    context: Context,
    private val txtExtractor: TxtExtractor = TxtExtractor(),
    private val docxExtractor: OoxmlDocxExtractor = OoxmlDocxExtractor(),
    private val xlsxExtractor: OoxmlXlsxExtractor = OoxmlXlsxExtractor(),
    private val ocrEngine: OcrEngine = OcrEngine(),
    private val pdfTextExtractor: PdfTextExtractor = PdfTextExtractor(context, ocrEngine),
) {
    private val contentResolver = context.applicationContext.contentResolver

    suspend fun extract(document: DocumentEntity): ExtractionOutput {
        val uri = Uri.parse(document.contentUri)
        val raw = when (document.documentFormat) {
            DocumentFormat.TXT -> contentResolver.openInputStream(uri)?.use { stream ->
                txtExtractor.extractFromStream(stream)
            } ?: throw IOException("Unable to open text file.")

            DocumentFormat.DOCX -> contentResolver.openInputStream(uri)?.use { stream ->
                docxExtractor.extractFromStream(stream)
            } ?: throw IOException("Unable to open DOCX file.")

            DocumentFormat.XLSX -> xlsxExtractor.extractFromStream(
                openPassOne = {
                    contentResolver.openInputStream(uri) ?: throw IOException("Unable to open XLSX file.")
                },
                openPassTwo = {
                    contentResolver.openInputStream(uri) ?: throw IOException("Unable to re-open XLSX file.")
                },
            )

            DocumentFormat.IMAGE -> ocrEngine.recognizeImageUri(contentResolver, uri)

            DocumentFormat.PDF -> return pdfTextExtractor.extract(contentResolver, uri)
        }

        val (cappedPages, isSampled) = RepresentativeTextSelector.selectRepresentativePages(
            pages = raw.pages,
            alreadyPageSampled = raw.isRepresentativeSample,
        )
        return raw.copy(
            pages = cappedPages,
            totalDocumentPages = raw.pages.size.coerceAtLeast(cappedPages.size),
            isRepresentativeSample = isSampled,
        )
    }
}
