package com.quickdocs.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quickdocs.app.data.local.entity.IndexingStatus
import com.quickdocs.app.data.repository.DocumentRepository
import com.quickdocs.app.ui.state.DocumentDetailsUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DocumentDetailsViewModel(
    private val documentId: Long,
    private val repository: DocumentRepository,
) : ViewModel() {

    private val descriptionSaved = MutableStateFlow(false)
    private val accessMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<DocumentDetailsUiState> = combine(
        repository.observeDocumentById(documentId),
        repository.observeMetadataForDocument(documentId),
        repository.observePagesForDocument(documentId),
        descriptionSaved,
        accessMessage,
    ) { doc, metadata, pages, saved, msg ->
        DocumentDetailsUiState(
            document = doc,
            metadata = metadata,
            pages = pages,
            descriptionSaved = saved,
            accessMessage = msg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DocumentDetailsUiState(),
    )

    fun reindexDocument() {
        viewModelScope.launch {
            repository.reindexDocument(documentId)
            accessMessage.value = "Queued for background re-indexing."
        }
    }

    fun saveDescription(text: String) {
        viewModelScope.launch {
            repository.updateUserDescription(documentId, text)
            descriptionSaved.value = true
        }
    }

    fun resetSavedFlag() {
        descriptionSaved.value = false
    }

    fun verifyBeforeOpen(onReadyToOpen: () -> Unit) {
        viewModelScope.launch {
            when (repository.verifyDocumentAccessibility(documentId)) {
                IndexingStatus.NEEDS_PERMISSION -> {
                    accessMessage.value = "Permission for this folder was revoked. Re-add it in Storage Management."
                }
                IndexingStatus.UNAVAILABLE -> {
                    accessMessage.value = "Original file is no longer accessible (moved or deleted)."
                }
                else -> {
                    accessMessage.value = null
                    onReadyToOpen()
                }
            }
        }
    }

    fun clearAccessMessage() {
        accessMessage.value = null
    }

    companion object {
        fun factory(documentId: Long, repository: DocumentRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    DocumentDetailsViewModel(documentId, repository) as T
            }
    }
}
