package mir.oslav.adrevenue.ui.search

import mir.oslav.adrevenue.data.search.DocumentationSearchResult
import mir.oslav.adrevenue.data.search.MAX_QUERY_LENGTH
import mir.oslav.adrevenue.data.search.SearchProblem

internal const val MIN_QUERY_LENGTH = 3

internal data class SearchUiState(
    val query: String = "",
    val guides: List<DocumentationSearchResult> = emptyList(),
    val results: List<DocumentationSearchResult> = emptyList(),
    val history: List<DocumentationSearchResult> = emptyList(),
    val isLoading: Boolean = false,
    val problem: SearchProblem? = null,
) {
    val queryLength: Int get() = query.trim().length
    val isSearching: Boolean get() = queryLength in MIN_QUERY_LENGTH..MAX_QUERY_LENGTH
    val canRetry: Boolean get() = when (problem) {
        SearchProblem.Offline, SearchProblem.Timeout, SearchProblem.Busy,
        SearchProblem.Unavailable, SearchProblem.InvalidResponse -> true
        SearchProblem.NotConfigured, SearchProblem.AccessDenied, SearchProblem.Rejected, null -> false
    }
}
