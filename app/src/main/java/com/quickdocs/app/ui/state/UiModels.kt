package com.quickdocs.app.ui.state

import com.quickdocs.app.data.ai.UnifiedSearchResult
import com.quickdocs.app.data.links.ExtractedLinkMetadata
import com.quickdocs.app.data.links.ValidatedUrl
import com.quickdocs.app.data.local.dao.DocumentCounts
import com.quickdocs.app.data.local.dao.FolderWithStats
import com.quickdocs.app.data.local.entity.DocumentEntity
import com.quickdocs.app.data.local.entity.DocumentFormat
import com.quickdocs.app.data.local.entity.DocumentMetadataEntity
import com.quickdocs.app.data.local.entity.DocumentPageEntity
import com.quickdocs.app.data.local.entity.SavedLinkEntity
import com.quickdocs.app.data.work.IndexingProgressState

enum class SearchSensitivity(val label: String) {
    HIGH_MATCH("High Match"),
    LOW_MATCH("Low Match"),
}

enum class SearchContentFilter(val label: String) {
    ALL("All"),
    DOCUMENTS("Documents"),
    LINKS("Links"),
}

data class HomeUiState(
    val counts: DocumentCounts = DocumentCounts(),
    val folderCount: Int = 0,
    val selectedFormat: DocumentFormat? = null,
    val selectedCategory: String? = null,
    val availableCategories: List<String> = emptyList(),
    val recentDocuments: List<DocumentEntity> = emptyList(),
    val isScanning: Boolean = false,
    val indexingProgress: IndexingProgressState = IndexingProgressState(),
    val statusBanner: String? = null,
)

data class SearchUiState(
    val query: String = "",
    val sensitivity: SearchSensitivity = SearchSensitivity.HIGH_MATCH,
    val contentFilter: SearchContentFilter = SearchContentFilter.ALL,
    val isSearching: Boolean = false,
    val results: List<UnifiedSearchResult> = emptyList(),
)

data class StorageUiState(
    val folders: List<FolderWithStats> = emptyList(),
    val privateStorageBytes: Long = 0L,
    val isScanning: Boolean = false,
    val indexingProgress: IndexingProgressState = IndexingProgressState(),
    val statusMessage: String? = null,
)

data class DocumentDetailsUiState(
    val document: DocumentEntity? = null,
    val metadata: DocumentMetadataEntity? = null,
    val pages: List<DocumentPageEntity> = emptyList(),
    val descriptionSaved: Boolean = false,
    val accessMessage: String? = null,
)

data class AddLinkDraftState(
    val isOpen: Boolean = false,
    val urlInput: String = "",
    val titleInput: String = "",
    val descriptionInput: String = "",
    val isFetchingMetadata: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val duplicateLink: SavedLinkEntity? = null,
    val validatedUrl: ValidatedUrl? = null,
    val extractedMetadata: ExtractedLinkMetadata? = null,
    val allowManualSave: Boolean = false,
)

data class LinksUiState(
    val links: List<SavedLinkEntity> = emptyList(),
    val statusMessage: String? = null,
    val addDraft: AddLinkDraftState = AddLinkDraftState(),
)

data class LinkDetailsUiState(
    val link: SavedLinkEntity? = null,
    val isRefreshing: Boolean = false,
    val isSaving: Boolean = false,
    val editsSaved: Boolean = false,
    val statusMessage: String? = null,
    val isDeleted: Boolean = false,
)
