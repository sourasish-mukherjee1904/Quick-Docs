package com.quickdocs.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quickdocs.app.data.links.UrlSecurityValidator
import com.quickdocs.app.data.links.UrlValidationResult
import com.quickdocs.app.data.local.entity.LinkMetadataLimits
import com.quickdocs.app.data.local.entity.SavedLinkEntity
import com.quickdocs.app.data.local.entity.SavedLinkMetadataStatus
import com.quickdocs.app.data.repository.LinkPreviewOutcome
import com.quickdocs.app.data.repository.SaveLinkOutcome
import com.quickdocs.app.data.repository.SavedLinkRepository
import com.quickdocs.app.ui.state.AddLinkDraftState
import com.quickdocs.app.ui.state.LinksUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LinksViewModel(
    private val repository: SavedLinkRepository,
) : ViewModel() {

    private val addDraft = MutableStateFlow(AddLinkDraftState())
    private val statusMessage = MutableStateFlow<String?>(null)
    private var fetchJob: Job? = null

    val uiState: StateFlow<LinksUiState> = combine(
        repository.observeAllLinks(),
        statusMessage,
        addDraft,
    ) { links, msg, draft ->
        LinksUiState(
            links = links,
            statusMessage = msg,
            addDraft = draft,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LinksUiState(),
    )

    fun openAddLinkDialog(prefillRawText: String? = null) {
        fetchJob?.cancel()
        val extractedUrl = prefillRawText?.let { raw ->
            UrlSecurityValidator.extractFirstHttpUrl(raw) ?: raw.trim()
        }.orEmpty()

        addDraft.value = AddLinkDraftState(
            isOpen = true,
            urlInput = extractedUrl,
        )
        if (extractedUrl.isNotBlank()) {
            fetchMetadataForDraft()
        }
    }

    fun dismissAddLinkDialog() {
        fetchJob?.cancel()
        addDraft.value = AddLinkDraftState(isOpen = false)
    }

    fun onUrlInputChange(newValue: String) {
        addDraft.update {
            it.copy(
                urlInput = newValue,
                errorMessage = null,
                duplicateLink = null,
                validatedUrl = null,
                extractedMetadata = null,
                allowManualSave = false,
            )
        }
    }

    fun onTitleInputChange(newTitle: String) {
        val capped = if (newTitle.length <= LinkMetadataLimits.MAX_TITLE_CHARS) {
            newTitle
        } else {
            newTitle.take(LinkMetadataLimits.MAX_TITLE_CHARS)
        }
        addDraft.update { it.copy(titleInput = capped) }
    }

    fun onDescriptionInputChange(newDescription: String) {
        val capped = if (newDescription.length <= LinkMetadataLimits.MAX_USER_DESCRIPTION_CHARS) {
            newDescription
        } else {
            newDescription.take(LinkMetadataLimits.MAX_USER_DESCRIPTION_CHARS)
        }
        addDraft.update { it.copy(descriptionInput = capped) }
    }

    fun fetchMetadataForDraft() {
        val currentUrl = addDraft.value.urlInput.trim()
        val validation = UrlSecurityValidator.validateSyntaxAndHost(currentUrl)
        if (validation !is UrlValidationResult.Valid) {
            addDraft.update {
                it.copy(
                    errorMessage = (validation as UrlValidationResult.Invalid).reason,
                    duplicateLink = null,
                    allowManualSave = false,
                )
            }
            return
        }

        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            addDraft.update {
                it.copy(
                    isFetchingMetadata = true,
                    errorMessage = null,
                    duplicateLink = null,
                    validatedUrl = validation.url,
                    allowManualSave = true,
                )
            }

            when (val outcome = repository.inspectAndFetchMetadata(currentUrl)) {
                is LinkPreviewOutcome.InvalidUrl -> {
                    addDraft.update {
                        it.copy(
                            isFetchingMetadata = false,
                            errorMessage = outcome.reason,
                            allowManualSave = false,
                        )
                    }
                }
                is LinkPreviewOutcome.DuplicateFound -> {
                    addDraft.update {
                        it.copy(
                            isFetchingMetadata = false,
                            duplicateLink = outcome.existingLink,
                            errorMessage = "This URL is already saved in Quick-Docs.",
                            allowManualSave = false,
                        )
                    }
                }
                is LinkPreviewOutcome.PreviewReady -> {
                    val meta = outcome.extracted
                    addDraft.update { current ->
                        val nextTitle = if (current.titleInput.isBlank() || current.validatedUrl?.cleanDomain == current.titleInput) {
                            meta.title
                        } else {
                            current.titleInput
                        }
                        val noteMsg = if (meta.metadataStatus == SavedLinkMetadataStatus.FAILED) {
                            meta.note ?: "Automatic metadata could not be fetched. You can still save the link manually."
                        } else {
                            null
                        }
                        current.copy(
                            isFetchingMetadata = false,
                            validatedUrl = outcome.validatedUrl,
                            extractedMetadata = meta,
                            titleInput = nextTitle,
                            errorMessage = noteMsg,
                            allowManualSave = true,
                        )
                    }
                }
            }
        }
    }

    fun saveDraft(onSaved: (SavedLinkEntity) -> Unit = {}) {
        val draft = addDraft.value
        if (draft.isSaving) return

        val validation = UrlSecurityValidator.validateSyntaxAndHost(draft.urlInput)
        if (validation !is UrlValidationResult.Valid) {
            addDraft.update {
                it.copy(errorMessage = (validation as UrlValidationResult.Invalid).reason)
            }
            return
        }

        fetchJob?.cancel()
        viewModelScope.launch {
            addDraft.update { it.copy(isSaving = true, isFetchingMetadata = false, errorMessage = null) }
            val outcome = if (draft.extractedMetadata != null && draft.validatedUrl != null) {
                repository.saveLink(
                    validatedUrl = draft.validatedUrl,
                    titleInput = draft.titleInput,
                    userDescriptionInput = draft.descriptionInput,
                    extracted = draft.extractedMetadata,
                )
            } else {
                repository.saveManualOfflineLink(
                    rawUrl = draft.urlInput,
                    titleOverride = draft.titleInput,
                    userDescriptionInput = draft.descriptionInput,
                )
            }

            when (outcome) {
                is SaveLinkOutcome.InvalidUrl -> {
                    addDraft.update { it.copy(isSaving = false, errorMessage = outcome.reason) }
                }
                is SaveLinkOutcome.DuplicateFound -> {
                    addDraft.update {
                        it.copy(
                            isSaving = false,
                            duplicateLink = outcome.existingLink,
                            errorMessage = "This URL is already saved in Quick-Docs.",
                        )
                    }
                }
                is SaveLinkOutcome.Saved -> {
                    addDraft.value = AddLinkDraftState(isOpen = false)
                    statusMessage.value = "Saved \"${outcome.link.title}\" and indexed offline."
                    onSaved(outcome.link)
                }
            }
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    companion object {
        fun factory(repository: SavedLinkRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    LinksViewModel(repository) as T
            }
    }
}
