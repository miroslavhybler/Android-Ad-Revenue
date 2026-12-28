package mir.oslav.adrevenue.ui.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.search.DocumentationSearchResult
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
    LifecycleEventEffect(event = Lifecycle.Event.ON_RESUME) { viewModel.resumeRetryTimer() }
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
    val keyboard = LocalSoftwareKeyboardController.current
    val open: (DocumentationSearchResult) -> Unit = { result ->
        focus.clearFocus()
        onResultClicked(result)
    }
    val browse = {
        focus.clearFocus()
        onQueryChanged("")
    }
    val submit = {
        // Clearing focus in keyboard navigation mode can refocus the field and reopen the IME.
        keyboard?.hide()
        if (state.canSubmit || state.canRetry) listState.requestScrollToItem(index = 0)
        onSubmit()
    }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Reserve room for the field and the first result above a landscape keyboard.
            val compactHeader = maxHeight < 200.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                SearchHeader(
                    compact = compactHeader,
                    query = state.query,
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
                    if (state.canSubmit) {
                        item(key = "submit") {
                            FilledTonalButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = submit,
                            ) {
                                Text(text = stringResource(R.string.search_submit))
                            }
                        }
                    }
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
                    // Keep the response or retry action within reach beneath the first two guides.
                    val limited = state.hasSubmitted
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
                    if (state.hasSubmitted) {
                        item(key = "feedback") {
                            SearchFeedback(state = state, onRetry = submit, onBrowse = browse)
                        }
                    }
                    if (state.results.isNotEmpty()) {
                        item(key = "google") {
                            SectionTitle(
                                text = stringResource(
                                    if (state.fromCache) R.string.search_saved_results else R.string.search_google_results,
                                ),
                            )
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
    compact: Boolean,
    query: String,
    onBack: (() -> Unit)?,
    onQueryChanged: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val hint = stringResource(id = R.string.search_hint)
    val colors = MaterialTheme.colorScheme
    val backButton: @Composable () -> Unit = {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(id = R.string.search_back),
                )
            }
        }
    }
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        AnimatedVisibility(
            // Measure the field first so even a sudden keyboard resize cannot squeeze it.
            modifier = Modifier.weight(1f, fill = false),
            visible = !compact,
            enter = expandVertically(tween(180), expandFrom = Alignment.Top) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(150), shrinkTowards = Alignment.Top) + fadeOut(tween(100)),
        ) {
            Row(
                modifier = Modifier.heightIn(min = 60.dp).padding(start = if (onBack == null) 20.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // In guest mode Back moves into the field as soon as the title starts exiting.
                if (compact && onBack != null) Spacer(Modifier.size(48.dp)) else backButton()
                Text(
                    modifier = Modifier.semantics { heading() },
                    text = stringResource(id = R.string.search_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        // Keep the text field mounted and focused as the available height changes.
        TextField(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics {
                contentDescription = hint
            },
            value = query,
            onValueChange = onQueryChanged,
            placeholder = { Text(text = hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = colors.surfaceContainerHigh,
                unfocusedContainerColor = colors.surfaceContainerHigh,
            ),
            leadingIcon = {
                if (compact && onBack != null) backButton()
                else Icon(imageVector = Icons.Outlined.Search, contentDescription = null)
            },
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
