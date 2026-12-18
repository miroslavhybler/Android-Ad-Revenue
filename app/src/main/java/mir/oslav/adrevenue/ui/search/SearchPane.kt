package mir.oslav.adrevenue.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.search.DocumentationSearchResult
import mir.oslav.adrevenue.data.search.SearchProblem
import mir.oslav.adrevenue.ui.Destination
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI

@Composable
fun SearchPane(
    onNavigate: (Destination) -> Unit,
    listState: LazyListState,
    selectedDocument: DocumentationSearchResult? = null,
    onBack: (() -> Unit)? = null,
    viewModel: SearchViewModel = hiltViewModel(key = if (onBack == null) null else "public-guides"),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SearchPaneImpl(
        state = state,
        listState = listState,
        selectedDocument = selectedDocument,
        onBack = onBack,
        onQueryChanged = { query ->
            listState.requestScrollToItem(index = 0)
            viewModel.search(query = query)
        },
        onSubmit = viewModel::submit,
        onResultClicked = { result ->
            if (!state.isSearching && !listState.canScrollBackward) {
                // Inserting recents above the first keyed row otherwise hides the new section.
                listState.requestScrollToItem(index = 0)
            }
            viewModel.addHistory(item = result)
            onNavigate(Destination.SearchDocumentDetail(result = result))
        },
        onHistoryItemRemoved = viewModel::removeHistory,
    )
}

@Composable
private fun SearchPaneImpl(
    state: SearchUiState,
    listState: LazyListState,
    selectedDocument: DocumentationSearchResult?,
    onBack: (() -> Unit)?,
    onQueryChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onResultClicked: (DocumentationSearchResult) -> Unit,
    onHistoryItemRemoved: (DocumentationSearchResult) -> Unit,
) {
    val focus = LocalFocusManager.current
    val open: (DocumentationSearchResult) -> Unit = { result ->
        focus.clearFocus()
        onResultClicked(result)
    }
    val browse = {
        focus.clearFocus()
        onQueryChanged("")
    }
    val submit = {
        focus.clearFocus()
        onSubmit()
    }
    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding().windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(paddingValues = padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                SearchHeader(
                    query = state.query,
                    guidesOnly = state.problem == SearchProblem.NotConfigured,
                    onBack = onBack,
                    onQueryChanged = onQueryChanged,
                    onSubmit = submit,
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(space = 4.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                ) {
                    if (state.queryLength > 0 && !state.isSearching) {
                        item(key = "length") {
                            SearchFeedback(state = state, onRetry = submit, onBrowse = browse)
                        }
                    }
                    if (!state.isSearching && state.history.isNotEmpty()) {
                        item(key = "recent") {
                            SectionTitle(text = stringResource(id = R.string.search_recent))
                        }
                        items(items = state.history, key = { "recent-${it.url}" }) { result ->
                            SearchResultItem(
                                result = result,
                                isSelected = selectedDocument == result,
                                onClick = { open(result) },
                                onRemove = { onHistoryItemRemoved(result) },
                            )
                        }
                    }
                    // Reserve the first matches for instant answers while Google is still loading.
                    val limited = state.isSearching && state.problem != SearchProblem.NotConfigured
                    val topGuides = if (limited) state.guides.take(n = 2) else state.guides
                    if (topGuides.isNotEmpty()) {
                        item(key = if (state.isSearching) "matches" else "guides") {
                            SectionTitle(text = stringResource(id = R.string.search_quick_guides))
                        }
                        items(items = topGuides, key = { "guide-${it.url}" }) { result ->
                            SearchResultItem(
                                result = result,
                                featured = result == topGuides.first() && !state.isSearching,
                                isSelected = selectedDocument == result,
                                showSnippet = state.isSearching && !limited,
                                onClick = { open(result) },
                            )
                        }
                    }
                    if (state.isSearching) {
                        item(key = "feedback") {
                            SearchFeedback(state = state, onRetry = submit, onBrowse = browse)
                        }
                    }
                    if (state.results.isNotEmpty()) {
                        item(key = "google") {
                            SectionTitle(text = stringResource(id = R.string.search_google_results))
                        }
                        items(items = state.results, key = { "google-${it.url}" }) { result ->
                            SearchResultItem(
                                result = result,
                                isSelected = selectedDocument == result,
                                onClick = { open(result) },
                            )
                        }
                    }
                    if (limited && !state.isLoading && topGuides.size < state.guides.size) {
                        item(key = "more") {
                            SectionTitle(text = stringResource(id = R.string.search_more_guides))
                        }
                        items(items = state.guides.drop(n = topGuides.size), key = { "guide-${it.url}" }) { result ->
                            SearchResultItem(
                                result = result,
                                isSelected = selectedDocument == result,
                                onClick = { open(result) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHeader(
    modifier: Modifier = Modifier,
    query: String,
    guidesOnly: Boolean,
    onBack: (() -> Unit)?,
    onQueryChanged: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val hint = stringResource(id = if (guidesOnly) R.string.search_offline_hint else R.string.search_hint)
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(
            modifier = Modifier.heightIn(min = 60.dp).padding(start = if (onBack == null) 20.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(id = R.string.search_back),
                    )
                }
            }
            Text(
                modifier = Modifier.semantics { heading() },
                text = stringResource(id = R.string.search_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        TextField(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics {
                contentDescription = hint
            },
            value = query,
            onValueChange = onQueryChanged,
            placeholder = { Text(text = hint) },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = colors.surfaceContainerHigh,
                unfocusedContainerColor = colors.surfaceContainerHigh,
            ),
            leadingIcon = { Icon(imageVector = Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChanged("") }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(id = R.string.search_clear),
                        )
                    }
                }
            } else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        )
    }
}

@PreviewUI
@Composable
private fun SearchPanePreview() {
    PreviewContainer {
        SearchPaneImpl(
            state = SearchUiState(
                guides = listOf(
                    DocumentationSearchResult(
                        title = stringResource(id = R.string.guide_admob_title),
                        snippet = stringResource(id = R.string.guide_admob_body),
                        url = "https://developers.google.com/admob/",
                        isGuide = true,
                    ),
                ),
            ),
            listState = rememberLazyListState(),
            selectedDocument = null,
            onBack = null,
            onQueryChanged = {},
            onSubmit = {},
            onResultClicked = {},
            onHistoryItemRemoved = {},
        )
    }
}
