package mir.oslav.adrevenue.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.search.DocumentationSearchResult
import mir.oslav.adrevenue.data.search.MAX_QUERY_LENGTH
import mir.oslav.adrevenue.data.search.SearchProblem

@Composable
internal fun SectionTitle(modifier: Modifier = Modifier, text: String) {
    Text(
        modifier = modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp).semantics { heading() },
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
internal fun SearchResultItem(
    modifier: Modifier = Modifier,
    result: DocumentationSearchResult,
    featured: Boolean = false,
    isSelected: Boolean = false,
    showSnippet: Boolean = !result.isGuide,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val isRecent = onRemove != null
    val supportingColor = when {
        isSelected -> colors.onPrimary
        featured -> colors.onPrimaryContainer
        else -> colors.onSurfaceVariant
    }
    Surface(
        modifier = modifier.fillMaxWidth().semantics { if (isSelected) selected = true },
        onClick = onClick,
        shape = if (featured) MaterialTheme.shapes.large else MaterialTheme.shapes.medium,
        color = when {
            isSelected -> colors.primary
            featured -> colors.primaryContainer
            else -> colors.surfaceContainerLow
        },
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 60.dp)
                .padding(start = 16.dp, end = if (isRecent) 4.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
        ) {
            if (featured || isRecent) {
                Icon(
                    imageVector = if (featured) Icons.Outlined.AutoStories else Icons.Outlined.History,
                    contentDescription = null,
                    tint = supportingColor,
                )
            }
            Column(
                modifier = Modifier.weight(weight = 1f).padding(vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(space = 4.dp),
            ) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (featured || (showSnippet && !isRecent)) {
                    val summary = remember(result) {
                        if (result.isGuide) result.snippet.substringBefore("\n\n").searchPreview()
                        else result.snippet.searchPreview()
                    }
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = supportingColor,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onRemove != null) {
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.search_remove_history, result.title),
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                )
            }
        }
    }
}

@Composable
internal fun SearchFeedback(
    modifier: Modifier = Modifier,
    state: SearchUiState,
    onRetry: () -> Unit,
    onBrowse: () -> Unit,
) {
    val message = when {
        state.queryLength < MIN_QUERY_LENGTH -> pluralStringResource(
            R.plurals.search_minimum, MIN_QUERY_LENGTH, MIN_QUERY_LENGTH,
        )
        state.queryLength > MAX_QUERY_LENGTH -> pluralStringResource(
            R.plurals.search_maximum, MAX_QUERY_LENGTH, MAX_QUERY_LENGTH,
        )
        state.retryAt != null -> stringResource(
            R.string.search_retry_at,
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(state.retryAt)),
        )
        state.problem != null -> stringResource(id = state.problem.messageId())
        state.hasSubmitted && !state.isLoading && state.results.isEmpty() && state.guides.isNotEmpty() ->
            stringResource(R.string.search_empty_google)
        else -> null
    }
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp).semantics {
            liveRegion = LiveRegionMode.Polite
        },
        verticalArrangement = Arrangement.spacedBy(space = 6.dp),
    ) {
        if (state.isLoading) {
            val label = stringResource(id = R.string.search_loading)
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            )
        }
        if (message != null) {
            Text(
                modifier = Modifier.padding(top = 6.dp),
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.canRetry) {
                FilledTonalButton(onClick = onRetry) {
                    Text(text = stringResource(id = R.string.search_retry))
                }
            }
        }
        if (state.isSearching && !state.isLoading && state.guides.isEmpty() && state.results.isEmpty()) {
            Text(
                modifier = Modifier.padding(top = 18.dp).semantics { heading() },
                text = stringResource(
                    id = if (state.problem == null) R.string.search_empty else R.string.search_empty_guides,
                ),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(id = R.string.search_suggest),
                style = MaterialTheme.typography.bodyLarge,
            )
            TextButton(onClick = onBrowse) {
                Text(text = stringResource(id = R.string.search_clear_and_browse))
            }
        }
    }
}

private fun SearchProblem.messageId(): Int = when (this) {
    SearchProblem.Offline -> R.string.search_offline
    SearchProblem.Timeout -> R.string.search_timeout
    SearchProblem.Busy -> R.string.search_busy
    SearchProblem.AccessDenied -> R.string.search_access_denied
    SearchProblem.Rejected -> R.string.search_rejected
    SearchProblem.Unavailable -> R.string.search_unavailable
    SearchProblem.InvalidResponse -> R.string.search_invalid
}

@Composable
internal fun SearchDetailPlaceholder() {
    val systemInsets = ScaffoldDefaults.contentWindowInsets
    BoxWithConstraints(
        // Only the list pane needs to make space for the keyboard.
        modifier = Modifier.fillMaxSize().windowInsetsPadding(systemInsets),
        contentAlignment = Alignment.Center,
    ) {
        val keyboard = WindowInsets.ime.exclude(systemInsets)
        val paneHeight = constraints.maxHeight
        Column(
            modifier = Modifier.padding(horizontal = 24.dp).graphicsLayer {
                // Fade in place just before the keyboard would cut through the centered hint.
                val gap = (paneHeight - size.height) / 2f
                val overlap = keyboard.getBottom(this)
                alpha = if (overlap == 0) 1f else ((gap - overlap) / 24.dp.toPx()).coerceIn(0f, 1f)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(space = 16.dp),
        ) {
            if (this@BoxWithConstraints.maxHeight >= 180.dp) {
                Icon(
                    modifier = Modifier.size(size = 48.dp),
                    imageVector = Icons.Outlined.AutoStories,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = stringResource(id = R.string.search_detail_placeholder),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
