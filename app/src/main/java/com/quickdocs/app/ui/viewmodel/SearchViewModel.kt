package com.quickdocs.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quickdocs.app.data.ai.HybridSearchEngine
import com.quickdocs.app.data.repository.DocumentRepository
import com.quickdocs.app.data.repository.SavedLinkRepository
import com.quickdocs.app.ui.state.SearchContentFilter
import com.quickdocs.app.ui.state.SearchSensitivity
import com.quickdocs.app.ui.state.SearchUiState
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val documentRepository: DocumentRepository,
    private val savedLinkRepository: SavedLinkRepository,
    private val hybridSearchEngine: HybridSearchEngine,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val sensitivity = MutableStateFlow(SearchSensitivity.HIGH_MATCH)
    private val contentFilter = MutableStateFlow(SearchContentFilter.ALL)
    private val isSearching = MutableStateFlow(false)

    private val rawResultsFlow = combine(
        query.debounce(180),
        sensitivity,
        contentFilter,
        documentRepository.observeAllDocuments(),
        savedLinkRepository.observeAllLinks(),
    ) { q, sens, filter, _, _ ->
        Triple(q, sens, filter)
    }.flatMapLatest { (q, sens, filter) ->
        flow {
            if (q.isNotBlank()) isSearching.value = true
            try {
                emit(
                    hybridSearchEngine.searchUnified(
                        query = q,
                        sensitivity = sens,
                        contentFilter = filter,
                    ),
                )
            } finally {
                isSearching.value = false
            }
        }
    }

    val uiState: StateFlow<SearchUiState> = combine(
        query,
        sensitivity,
        contentFilter,
        isSearching,
        rawResultsFlow,
    ) { q, sens, filter, searching, results ->
        SearchUiState(
            query = q,
            sensitivity = sens,
            contentFilter = filter,
            isSearching = searching,
            results = results,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchUiState(),
    )

    fun onQueryChange(newQuery: String) {
        query.value = newQuery
    }

    fun onSensitivityChange(newSensitivity: SearchSensitivity) {
        sensitivity.value = newSensitivity
    }

    fun onContentFilterChange(newFilter: SearchContentFilter) {
        contentFilter.value = newFilter
    }

    companion object {
        fun factory(
            documentRepository: DocumentRepository,
            savedLinkRepository: SavedLinkRepository,
            hybridSearchEngine: HybridSearchEngine,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SearchViewModel(
                        documentRepository = documentRepository,
                        savedLinkRepository = savedLinkRepository,
                        hybridSearchEngine = hybridSearchEngine,
                    ) as T
            }
    }
}
