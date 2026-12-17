package com.quickdocs.app.ui.viewmodel

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quickdocs.app.data.repository.DocumentRepository
import com.quickdocs.app.data.scan.ScanStorageTarget
import com.quickdocs.app.data.scan.ScannedDocumentWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ScanPageItem(
    val id: Long,
    val file: File,
    val version: Int = 0,
)

data class DocumentScanUiState(
    val pages: List<ScanPageItem> = emptyList(),
    val selectedPageIndex: Int = 0,
    val isReviewMode: Boolean = false,
    val isCropMode: Boolean = false,
    val isRotateMode: Boolean = false,
    val isFlashOn: Boolean = false,
    val retakePageIndex: Int? = null,
    val isCapturing: Boolean = false,
    val isSaving: Boolean = false,
    val documentName: String = "",
    val storageTarget: ScanStorageTarget = ScanStorageTarget.SHARED_DOCUMENTS,
    val errorMessage: String? = null,
)

class DocumentScanViewModel(
    private val writer: ScannedDocumentWriter,
    private val repository: DocumentRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DocumentScanUiState())
    val uiState: StateFlow<DocumentScanUiState> = _uiState.asStateFlow()

    private var nextPageId = 1L

    fun createCaptureDestination(): File = writer.createTempPageFile(_uiState.value.pages.size + 1)

    fun setCapturing(capturing: Boolean) {
        _uiState.update { it.copy(isCapturing = capturing, errorMessage = null) }
    }

    fun onPageCaptured(file: File) {
        _uiState.update { current ->
            val retakeIdx = current.retakePageIndex
            val updatedPages = if (retakeIdx != null && retakeIdx in current.pages.indices) {
                current.pages[retakeIdx].file.delete()
                current.pages.toMutableList().apply {
                    set(retakeIdx, ScanPageItem(id = nextPageId++, file = file))
                }
            } else {
                current.pages + ScanPageItem(id = nextPageId++, file = file)
            }
            val newSelected = if (retakeIdx != null && retakeIdx in updatedPages.indices) {
                retakeIdx
            } else {
                updatedPages.lastIndex
            }
            current.copy(
                pages = updatedPages,
                selectedPageIndex = newSelected,
                isReviewMode = retakeIdx != null,
                isCropMode = false,
                isRotateMode = false,
                retakePageIndex = null,
                isCapturing = false,
            )
        }
    }

    fun onCaptureFailed(message: String) {
        _uiState.update { it.copy(isCapturing = false, errorMessage = message) }
    }

    fun toggleFlash() {
        _uiState.update { it.copy(isFlashOn = !it.isFlashOn) }
    }

    fun openReviewMode() {
        if (_uiState.value.pages.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    isReviewMode = true,
                    isCropMode = false,
                    isRotateMode = false,
                    isFlashOn = false,
                    retakePageIndex = null,
                )
            }
        }
    }

    fun addAnotherPage() {
        _uiState.update {
            it.copy(isReviewMode = false, isCropMode = false, isRotateMode = false, retakePageIndex = null)
        }
    }

    fun selectPage(index: Int) {
        _uiState.update {
            if (index in it.pages.indices) {
                it.copy(selectedPageIndex = index, isCropMode = false, isRotateMode = false)
            } else {
                it
            }
        }
    }

    fun retakeSelectedPage() {
        _uiState.update { current ->
            if (current.selectedPageIndex in current.pages.indices) {
                current.copy(
                    isReviewMode = false,
                    isCropMode = false,
                    isRotateMode = false,
                    retakePageIndex = current.selectedPageIndex,
                )
            } else {
                current
            }
        }
    }

    fun removeSelectedPage() {
        _uiState.update { current ->
            val idx = current.selectedPageIndex
            if (idx !in current.pages.indices) return@update current
            current.pages[idx].file.delete()
            val remaining = current.pages.toMutableList().apply { removeAt(idx) }
            if (remaining.isEmpty()) {
                current.copy(
                    pages = emptyList(),
                    selectedPageIndex = 0,
                    isReviewMode = false,
                    isCropMode = false,
                    isRotateMode = false,
                )
            } else {
                current.copy(
                    pages = remaining,
                    selectedPageIndex = idx.coerceAtMost(remaining.lastIndex),
                    isCropMode = false,
                    isRotateMode = false,
                )
            }
        }
    }

    fun toggleCropMode(enabled: Boolean) {
        _uiState.update { it.copy(isCropMode = enabled, isRotateMode = false) }
    }

    fun toggleRotateMode(enabled: Boolean) {
        _uiState.update { it.copy(isRotateMode = enabled, isCropMode = false) }
    }

    fun applyRotation(degrees: Float) {
        val current = _uiState.value
        val page = current.pages.getOrNull(current.selectedPageIndex) ?: return
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                writer.rotateAndStraightenInPlace(page.file, degrees)
            }
            if (success) {
                _uiState.update { state ->
                    val updated = state.pages.toMutableList()
                    val idx = state.selectedPageIndex
                    if (idx in updated.indices) {
                        updated[idx] = updated[idx].copy(version = updated[idx].version + 1)
                    }
                    state.copy(pages = updated, isRotateMode = false)
                }
            } else {
                _uiState.update { it.copy(errorMessage = "Could not rotate image.") }
            }
        }
    }

    fun applyCrop(normalizedRect: RectF) {
        val current = _uiState.value
        val page = current.pages.getOrNull(current.selectedPageIndex) ?: return
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                writer.cropPageInPlace(page.file, normalizedRect)
            }
            if (success) {
                _uiState.update { state ->
                    val updated = state.pages.toMutableList()
                    val idx = state.selectedPageIndex
                    if (idx in updated.indices) {
                        updated[idx] = updated[idx].copy(version = updated[idx].version + 1)
                    }
                    state.copy(pages = updated, isCropMode = false)
                }
            } else {
                _uiState.update { it.copy(errorMessage = "Could not crop image.") }
            }
        }
    }

    suspend fun loadPreviewBitmap(file: File): Bitmap? = withContext(Dispatchers.IO) {
        writer.loadDisplayBitmap(file, maxDimension = 1400)
    }

    fun onDocumentNameChange(name: String) {
        _uiState.update { it.copy(documentName = name) }
    }

    fun onStorageTargetChange(target: ScanStorageTarget) {
        _uiState.update { it.copy(storageTarget = target) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun saveAndIndex(onSaved: (Long) -> Unit) {
        val current = _uiState.value
        if (current.pages.isEmpty() || current.isSaving) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            val pageFiles = current.pages.map { it.file }
            val saveResult = withContext(Dispatchers.IO) {
                writer.saveAsPdf(
                    pageFiles = pageFiles,
                    requestedName = current.documentName,
                    target = current.storageTarget,
                )
            }

            saveResult.fold(
                onSuccess = { saved ->
                    val docId = repository.registerScannedDocument(saved)
                    withContext(Dispatchers.IO) {
                        writer.clearStagingFiles(pageFiles)
                    }
                    _uiState.update { DocumentScanUiState() }
                    onSaved(docId)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.message ?: "Failed to save scanned document.",
                        )
                    }
                },
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        writer.clearStagingFiles(_uiState.value.pages.map { it.file })
    }

    companion object {
        fun factory(
            writer: ScannedDocumentWriter,
            repository: DocumentRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DocumentScanViewModel(writer, repository) as T
        }
    }
}
