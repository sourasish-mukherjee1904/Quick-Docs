package com.quickdocs.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quickdocs.app.data.local.entity.DocumentFormat
import com.quickdocs.app.data.repository.DocumentRepository
import com.quickdocs.app.data.work.IndexingProgressState
import com.quickdocs.app.ui.state.HomeUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val repository: DocumentRepository,
) : ViewModel() {

    private val selectedFormat = MutableStateFlow<DocumentFormat?>(null)
    private val selectedCategory = MutableStateFlow<String?>(null)
    private val isScanning = MutableStateFlow(false)
    private val statusBanner = MutableStateFlow<String?>(null)

    private val documentsFlow = combine(selectedFormat, selectedCategory) { format, category ->
        format to category
    }.flatMapLatest { (format, category) ->
        when {
            category != null -> repository.observeByCategory(category)
            format != null -> repository.observeByFormat(format)
            else -> repository.observeRecentDocuments(limit = 30)
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeDocumentCounts(),
        repository.observeFoldersWithStats(),
        combine(selectedFormat, selectedCategory, repository.observeAvailableCategories()) { fmt, cat, cats ->
            Triple(fmt, cat, cats)
        },
        documentsFlow,
        combine(
            isScanning,
            statusBanner,
            repository.observeIndexingProgress(),
        ) { scanning, banner, progress -> Triple(scanning, banner, progress) },
    ) { counts, folders, (format, category, categories), docs, (scanning, banner, progress) ->
        val filteredDocs = if (format != null && category != null) {
            docs.filter { it.documentFormat == format }
        } else {
            docs
        }
        HomeUiState(
            counts = counts,
            folderCount = folders.size,
            selectedFormat = format,
            selectedCategory = category,
            availableCategories = categories,
            recentDocuments = filteredDocs,
            isScanning = scanning,
            indexingProgress = progress,
            statusBanner = banner,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    fun selectCategory(category: String?) {
        selectedCategory.value = if (selectedCategory.value == category) null else category
    }

    fun indexPendingNow() {
        repository.startPendingIndexing()
    }

    fun selectFormatFilter(format: DocumentFormat?) {
        selectedFormat.value = if (selectedFormat.value == format) null else format
    }

    fun onFolderSelected(treeUri: Uri) {
        viewModelScope.launch {
            isScanning.value = true
            statusBanner.value = "Scanning selected folder..."
            val result = repository.addAndScanFolder(treeUri)
            isScanning.value = false
            statusBanner.value = result.fold(
                onSuccess = { summary ->
                    summary.errorMessage ?: buildString {
                        append("Scanned ${summary.folderName}: ${summary.discoveredCount} new")
                        if (summary.updatedCount > 0) append(", ${summary.updatedCount} existing")
                        if (summary.unavailableCount > 0) append(", ${summary.unavailableCount} unavailable")
                    }
                },
                onFailure = { error ->
                    "Could not access folder: ${error.message ?: "Permission failed"}"
                },
            )
        }
    }

    fun dismissBanner() {
        statusBanner.value = null
    }

    fun onFilesSelected(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            isScanning.value = true
            statusBanner.value = "Adding selected file(s)..."
            val summary = repository.addIndividualFiles(uris)
            isScanning.value = false
            statusBanner.value = summary.errorMessage ?: buildString {
                append("Added ${summary.discoveredCount} new file(s)")
                if (summary.updatedCount > 0) append(", ${summary.updatedCount} updated")
            }
        }
    }

    companion object {
        fun factory(repository: DocumentRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HomeViewModel(repository) as T
            }
    }
}
