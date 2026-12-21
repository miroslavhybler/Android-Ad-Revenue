package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.Destination
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI
import mir.oslav.adrevenue.ui.openExternalLink

@Composable
fun GalleryScreen(
    onBack: (() -> Unit)?,
    onNavigate: (Destination) -> Unit,
    listState: LazyListState = rememberLazyListState(),
) {
    GalleryScreenImpl(
        listState = listState,
        onBack = onBack,
        onSelect = { onNavigate(Destination.GalleryExample(format = it)) },
    )
}

@Composable
private fun GalleryScreenImpl(
    listState: LazyListState,
    onBack: (() -> Unit)?,
    onSelect: (GalleryFormat) -> Unit,
) {
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(paddingValues = padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GalleryHeader(
                title = stringResource(id = R.string.gallery_title),
                onBack = onBack,
                backLabel = stringResource(id = R.string.gallery_back_to_sign_in),
            )
            BoxWithConstraints(modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth()) {
                val minWidth = 142.dp * LocalDensity.current.fontScale.coerceAtLeast(minimumValue = 1f)
                val columns = ((maxWidth - 20.dp) / (minWidth + 12.dp)).toInt().coerceIn(1, 3)
                // Shrink the illustrations before forcing the last row below the navigation bar.
                val artHeight = when {
                    columns == 2 && maxHeight < 500.dp -> 60.dp
                    columns == 3 && maxHeight >= 500.dp -> 128.dp
                    else -> 80.dp
                }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(space = 12.dp),
                ) {
                    items(items = GalleryFormat.entries.chunked(size = columns), key = { it.first().name }) { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().height(intrinsicSize = IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
                        ) {
                            row.forEach { format ->
                                Card(
                                    onClick = { onSelect(format) },
                                    modifier = Modifier.weight(weight = 1f).fillMaxHeight().semantics { role = Role.Button },
                                    shape = MaterialTheme.shapes.large,
                                ) {
                                    if (columns == 1) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            PlacementArt(
                                                modifier = Modifier.padding(start = 10.dp).size(size = 76.dp),
                                                format = format,
                                            )
                                            FormatLabel(format = format)
                                        }
                                    } else {
                                        PlacementArt(
                                            modifier = Modifier.fillMaxWidth().height(height = artHeight),
                                            format = format,
                                        )
                                        FormatLabel(format = format)
                                    }
                                }
                            }
                        }
                    }
                    item(key = "library") { GalleryLibraryCard() }
                }
            }
        }
    }
}

@Composable
private fun GalleryLibraryCard(modifier: Modifier = Modifier) {
    val handler = LocalUriHandler.current
    var showLink by rememberSaveable { mutableStateOf(value = false) }
    OutlinedCard(
        modifier = modifier.fillMaxWidth().semantics { role = Role.Button },
        onClick = { showLink = !handler.openExternalLink(url = LIBRARY_URL) },
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(space = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painter = painterResource(id = R.drawable.ic_logo_github), contentDescription = null)
            Column(modifier = Modifier.weight(weight = 1f)) {
                Text(
                    text = stringResource(id = R.string.gallery_library_summary),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(id = R.string.gallery_library_github),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Icon(
                modifier = Modifier.size(size = 20.dp),
                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
    if (showLink) {
        AlertDialog(
            onDismissRequest = { showLink = false },
            title = { Text(text = stringResource(id = R.string.gallery_library_no_browser)) },
            text = { CodeBlock(title = stringResource(id = R.string.gallery_library_link), code = LIBRARY_URL) },
            confirmButton = {
                TextButton(onClick = { showLink = false }) {
                    Text(text = stringResource(id = android.R.string.ok))
                }
            },
        )
    }
}

@Composable
private fun FormatLabel(modifier: Modifier = Modifier, format: GalleryFormat) {
    Column(modifier = modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(text = stringResource(id = format.title), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(id = format.summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun GalleryHeader(
    modifier: Modifier = Modifier,
    title: String,
    onBack: (() -> Unit)?,
    backLabel: String,
) {
    var setup by rememberSaveable { mutableStateOf(value = false) }
    Column(modifier = modifier.widthIn(max = 840.dp).fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = backLabel,
                    )
                }
            }
            Text(
                modifier = Modifier.weight(weight = 1f).semantics { heading() },
                text = title,
                style = MaterialTheme.typography.titleLarge,
            )
            TextButton(onClick = { setup = true }) {
                Text(text = stringResource(id = R.string.gallery_setup))
            }
        }
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(space = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                modifier = Modifier.size(size = 18.dp),
                imageVector = Icons.Outlined.Science,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(id = R.string.gallery_disclosure),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
    if (setup) GallerySetup(onDismiss = { setup = false })
}

@PreviewUI
@Composable
private fun GalleryScreenPreview() {
    PreviewContainer { GalleryScreenImpl(listState = rememberLazyListState(), onBack = {}, onSelect = {}) }
}
