package mir.oslav.adrevenue.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.BuildConfig
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.search.AdMobGuideCatalog
import mir.oslav.adrevenue.data.search.DeveloperKnowledgeClient
import mir.oslav.adrevenue.data.search.DocumentationSearch
import mir.oslav.adrevenue.data.search.DocumentationSearchResult
import mir.oslav.adrevenue.data.search.SearchProblem
import mir.oslav.adrevenue.data.search.matchingGuides
import mir.oslav.adrevenue.utils.updateCopy

@HiltViewModel
class SearchViewModel internal constructor(
    private val client: DocumentationSearch,
    private val guides: List<DocumentationSearchResult>,
    liveSearchEnabled: Boolean = true,
    userIds: Flow<String?> = emptyFlow(),
) : ViewModel() {
    @Inject
    constructor(client: DeveloperKnowledgeClient, catalog: AdMobGuideCatalog, repository: AdMobRepository) : this(
        client = client,
        guides = catalog.guides,
        liveSearchEnabled = BuildConfig.DEVELOPER_KNOWLEDGE_API_KEY.isNotBlank(),
        userIds = repository.snapshot.map { it.signedInUser?.id },
    )

    private val configurationProblem = if (liveSearchEnabled) null else SearchProblem.NotConfigured
    private val initialState = SearchUiState(guides = guides, problem = configurationProblem)
    private val _state = MutableStateFlow(value = initialState)
    internal val state = _state.asStateFlow()
    private var searchJob: Job? = null
    private var debouncePending = false

    init {
        // Search outlives its tab. Keep only signed-in users' recent guides in memory,
        // and discard guest activity, queries and results at each identity change.
        viewModelScope.launch {
            val recents = mutableMapOf<String, List<DocumentationSearchResult>>()
            var owner: String? = null
            userIds.collect { userId ->
                if (owner == userId) return@collect
                cancelRequest()
                owner?.let { id ->
                    if (state.value.history.isNotEmpty()) recents[id] = state.value.history
                }
                owner = userId
                _state.value = initialState.copy(history = userId?.let(recents::remove).orEmpty())
            }
        }
    }

    private fun cancelRequest() {
        searchJob?.cancel()
        searchJob = null
        debouncePending = false
    }

    fun search(query: String) {
        val normalized = query.trim()
        if (normalized == state.value.query.trim()) {
            _state.updateCopy { copy(query = query) }
            return
        }

        cancelRequest()
        val next = SearchUiState(query = query, history = state.value.history)
        _state.value = next.copy(
            guides = if (next.isSearching) guides.matchingGuides(query = normalized) else guides,
            isLoading = next.isSearching && configurationProblem == null,
            problem = configurationProblem,
        )
        if (state.value.isLoading) request(query = normalized, debounce = true)
    }

    fun submit() {
        val current = state.value
        if (!current.isSearching || (!debouncePending && !current.canRetry)) return
        cancelRequest()
        _state.updateCopy { copy(isLoading = true, problem = null) }
        request(query = current.query.trim(), debounce = false)
    }

    private fun request(query: String, debounce: Boolean) {
        debouncePending = debounce
        searchJob = viewModelScope.launch {
            if (debounce) delay(timeMillis = SEARCH_DEBOUNCE_MILLIS)
            debouncePending = false
            val response = client.search(query = query)
            ensureActive()
            _state.updateCopy {
                copy(results = response.results, problem = response.problem, isLoading = false)
            }
        }
    }

    fun addHistory(item: DocumentationSearchResult) {
        _state.updateCopy {
            copy(history = (listOf(item) + history.filterNot { it.url == item.url }).take(n = MAX_HISTORY))
        }
    }

    fun removeHistory(item: DocumentationSearchResult) {
        _state.updateCopy { copy(history = history.filterNot { it.url == item.url }) }
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MILLIS = 400L
        const val MAX_HISTORY = 5
    }
}
