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
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.search.AdMobGuideCatalog
import mir.oslav.adrevenue.data.search.DocumentationRepository
import mir.oslav.adrevenue.data.search.DocumentationSearch
import mir.oslav.adrevenue.data.search.DocumentationSearchResult
import mir.oslav.adrevenue.data.search.SearchProblem
import mir.oslav.adrevenue.data.search.matchingGuides
import mir.oslav.adrevenue.utils.updateCopy

@HiltViewModel
class SearchViewModel internal constructor(
    private val client: DocumentationSearch,
    private val guides: List<DocumentationSearchResult>,
    userIds: Flow<String?> = emptyFlow(),
) : ViewModel() {
    @Inject
    constructor(client: DocumentationRepository, catalog: AdMobGuideCatalog, repository: AdMobRepository) : this(
        client = client,
        guides = catalog.guides,
        userIds = repository.snapshot.map { it.signedInUser?.id },
    )

    private val initialState = SearchUiState(guides = guides)
    private val _state = MutableStateFlow(value = initialState)
    internal val state = _state.asStateFlow()
    private var searchJob: Job? = null
    private var retryTimer: Job? = null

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
        retryTimer?.cancel()
    }

    // Main-thread delays pause during device sleep. Recalculate from the deadline on resume.
    internal fun resumeRetryTimer() {
        val deadline = state.value.retryAt ?: return
        retryTimer?.cancel()
        retryTimer = viewModelScope.launch {
            delay(deadline - System.currentTimeMillis())
            _state.updateCopy { copy(retryAt = null) }
        }
    }

    fun search(query: String) {
        val normalized = query.trim()
        if (normalized == state.value.query.trim()) {
            _state.updateCopy { copy(query = query) }
            return
        }

        cancelRequest()
        val next = initialState.copy(query = query, history = state.value.history)
        _state.value = next.copy(
            guides = if (next.isSearching) guides.matchingGuides(query = normalized) else guides,
        )
    }

    fun submit() {
        val current = state.value
        if (!current.canSubmit && !current.canRetry) return
        _state.value = current.copy(hasSubmitted = true, isLoading = true, problem = null)
        searchJob = viewModelScope.launch {
            val response = client.search(query = current.query.trim())
            ensureActive()
            val waitMillis = (response.retryAfterSeconds ?: 0L) * 1_000
            _state.updateCopy {
                copy(
                    results = response.results,
                    problem = response.problem,
                    isLoading = false,
                    fromCache = response.fromCache,
                    retryAt = if (waitMillis > 0) System.currentTimeMillis() + waitMillis else null,
                )
            }
            resumeRetryTimer()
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
        const val MAX_HISTORY = 5
    }
}
