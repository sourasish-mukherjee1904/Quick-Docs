package com.quickdocs.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quickdocs.app.data.repository.SavedLinkRepository
import com.quickdocs.app.ui.state.LinkDetailsUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LinkDetailsViewModel(
    private val linkId: Long,
    private val repository: SavedLinkRepository,
) : ViewModel() {

    private val isRefreshing = MutableStateFlow(false)
    private val isSaving = MutableStateFlow(false)
    private val editsSaved = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val isDeleted = MutableStateFlow(false)

    val uiState: StateFlow<LinkDetailsUiState> = combine(
        repository.observeLinkById(linkId),
        isRefreshing,
        isSaving,
        editsSaved,
        combine(statusMessage, isDeleted) { msg, deleted -> msg to deleted },
    ) { link, refreshing, saving, saved, (msg, deleted) ->
        LinkDetailsUiState(
            link = link,
            isRefreshing = refreshing,
            isSaving = saving,
            editsSaved = saved,
            statusMessage = msg,
            isDeleted = deleted,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LinkDetailsUiState(),
    )

    fun saveEdits(title: String, userDescription: String) {
        viewModelScope.launch {
            isSaving.value = true
            editsSaved.value = false
            try {
                repository.updateTitleAndDescription(linkId, title, userDescription)
                editsSaved.value = true
                statusMessage.value = "Updated link details & search index."
            } finally {
                isSaving.value = false
            }
        }
    }

    fun refreshMetadata() {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            try {
                val res = repository.refreshMetadata(linkId)
                statusMessage.value = res.fold(
                    onSuccess = { updated ->
                        "Metadata ${updated.metadataStatus.label.lowercase()}: ${updated.siteName}."
                    },
                    onFailure = { err ->
                        err.message ?: "Unable to refresh metadata."
                    },
                )
            } finally {
                isRefreshing.value = false
            }
        }
    }

    fun deleteLink() {
        viewModelScope.launch {
            repository.deleteLink(linkId)
            isDeleted.value = true
        }
    }

    fun resetSavedFlag() {
        editsSaved.value = false
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    companion object {
        fun factory(linkId: Long, repository: SavedLinkRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    LinkDetailsViewModel(linkId, repository) as T
            }
    }
}
