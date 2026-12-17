package com.quickdocs.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quickdocs.app.data.repository.DocumentRepository
import com.quickdocs.app.ui.state.StorageUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StorageViewModel(
    private val repository: DocumentRepository,
) : ViewModel() {

    private val privateStorageBytes = MutableStateFlow(0L)
    private val isScanning = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<StorageUiState> = combine(
        repository.observeFoldersWithStats(),
        privateStorageBytes,
        isScanning,
        repository.observeIndexingProgress(),
        statusMessage,
    ) { folders, bytes, scanning, progress, message ->
        StorageUiState(
            folders = folders,
            privateStorageBytes = bytes,
            isScanning = scanning,
            indexingProgress = progress,
            statusMessage = message,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StorageUiState(),
    )

    init {
        refreshStorageStats()
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            privateStorageBytes.value = repository.getPrivateStorageBytes()
        }
    }

    fun onAddFolder(treeUri: Uri) {
        viewModelScope.launch {
            isScanning.value = true
            val result = repository.addAndScanFolder(treeUri)
            isScanning.value = false
            privateStorageBytes.value = repository.getPrivateStorageBytes()
            statusMessage.value = result.fold(
                onSuccess = { s ->
                    s.errorMessage ?: "Added ${s.folderName}: ${s.discoveredCount} new files discovered."
                },
                onFailure = { e -> "Could not add folder: ${e.message}" },
            )
        }
    }

    fun onAddFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            isScanning.value = true
            val summary = repository.addIndividualFiles(uris)
            isScanning.value = false
            privateStorageBytes.value = repository.getPrivateStorageBytes()
            statusMessage.value = summary.errorMessage
                ?: "Added ${summary.discoveredCount} individual file(s)."
        }
    }

    fun rescanAll() {
        viewModelScope.launch {
            isScanning.value = true
            val summaries = repository.rescanAllFolders()
            isScanning.value = false
            privateStorageBytes.value = repository.getPrivateStorageBytes()
            val totalNew = summaries.sumOf { it.discoveredCount }
            val totalUnavailable = summaries.sumOf { it.unavailableCount }
            val errors = summaries.count { it.errorMessage != null }
            statusMessage.value = buildString {
                append("Re-scan complete: $totalNew new")
                if (totalUnavailable > 0) append(", $totalUnavailable unavailable")
                if (errors > 0) append(", $errors folder(s) need attention")
            }
        }
    }

    fun rescanFolder(treeUri: String) {
        viewModelScope.launch {
            isScanning.value = true
            val summary = repository.rescanSingleFolder(treeUri)
            isScanning.value = false
            privateStorageBytes.value = repository.getPrivateStorageBytes()
            statusMessage.value = summary.errorMessage
                ?: "Re-scanned ${summary.folderName}: ${summary.discoveredCount} new, ${summary.unavailableCount} unavailable."
        }
    }

    fun indexPendingNow() {
        repository.startPendingIndexing()
    }

    fun removeFolder(treeUri: String) {
        viewModelScope.launch {
            repository.removeIndexedFolder(treeUri)
            privateStorageBytes.value = repository.getPrivateStorageBytes()
            statusMessage.value = "Folder removed from Quick-Docs. Original files on your phone were not deleted."
        }
    }

    fun clearMessage() {
        statusMessage.value = null
    }

    companion object {
        fun factory(repository: DocumentRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    StorageViewModel(repository) as T
            }
    }
}
