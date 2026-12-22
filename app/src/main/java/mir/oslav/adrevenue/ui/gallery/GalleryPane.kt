package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
fun GalleryPane(
    onBack: (() -> Unit)?,
    onNavigate: (Destination) -> Unit,
    listState: LazyListState = rememberLazyListState(),
) {
    GalleryPaneImpl(
        listState = listState,
        onBack = onBack,
        onNavigate = onNavigate,
    )
}

@Composable
private fun GalleryPaneImpl(
    listState: LazyListState,
    onBack: (() -> Unit)?,
    onNavigate: (Destination) -> Unit,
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
                // Leave room for the introduction and all three rows on shorter phones.
                val compactGrid = columns == 2 && maxHeight < 500.dp
                val artHeight = when {
                    compactGrid -> 52.dp
                    columns == 2 && maxHeight < 570.dp -> 64.dp
                    columns == 3 && maxHeight >= 500.dp -> 128.dp
                    else -> 80.dp
                }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(space = if (compactGrid) 8.dp else 12.dp),
                ) {
                    item(key = "intro") {
                        Column(verticalArrangement = Arrangement.spacedBy(space = 4.dp)) {
                            Text(
                                text = stringResource(id = R.string.gallery_intro),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = stringResource(id = R.string.gallery_disclosure),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    items(items = GalleryFormat.entries.chunked(size = columns), key = { it.first().name }) { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().height(intrinsicSize = IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
                        ) {
                            row.forEach { format ->
                                Card(
                                    onClick = { onNavigate(Destination.GalleryExample(format = format)) },
                                    modifier = Modifier.weight(weight = 1f).fillMaxHeight().semantics { role = Role.Button },
                                    shape = MaterialTheme.shapes.large,
                                ) {
                                    if (columns == 1) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            PlacementArt(
                                                modifier = Modifier.size(size = 80.dp),
                                                format = format,
                                            )
                                            FormatLabel(format = format)
                                        }
                                    } else {
                                        PlacementArt(
                                            modifier = Modifier.fillMaxWidth().height(height = artHeight),
                                            format = format,
                                        )
                                        FormatLabel(format = format, compact = compactGrid)
                                    }
                                }
                            }
                        }
                    }
                    item(key = "firebase") {
                        FirebaseGuideCard(onClick = { onNavigate(Destination.FirebaseGuide) })
                    }
                    item(key = "library") { GalleryLinks() }
                }
            }
        }
    }
}

@Composable
internal fun GalleryLinks(modifier: Modifier = Modifier, variant: GalleryVariant? = null) {
    val handler = LocalUriHandler.current
    var unavailable by rememberSaveable { mutableStateOf<String?>(value = null) }
    fun open(url: String) {
        if (!handler.openExternalLink(url = url)) unavailable = url
    }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { open(LIBRARY_URL) }) {
            Icon(
                modifier = Modifier.size(size = 18.dp),
                painter = painterResource(id = R.drawable.ic_logo_github),
                contentDescription = null,
            )
            Text(modifier = Modifier.padding(start = 8.dp), text = stringResource(id = R.string.gallery_library_github))
        }
        val linkLabel = when {
            variant == null -> R.string.gallery_example_app
            variant.format.usesGoogleSdkDirectly -> R.string.gallery_sdk_guide
            else -> R.string.gallery_view_source
        }
        TextButton(onClick = { open(variant?.exampleUrl ?: EXAMPLES) }) {
            Text(text = stringResource(id = linkLabel))
            Icon(
                modifier = Modifier.padding(start = 6.dp).size(size = 18.dp),
                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
            )
        }
    }
    unavailable?.let { url -> GalleryLinkDialog(url = url, onDismiss = { unavailable = null }) }
}

@Composable
internal fun GalleryLinkDialog(url: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.gallery_library_no_browser)) },
        text = { CodeBlock(title = stringResource(id = R.string.gallery_link), code = url) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(id = android.R.string.ok)) }
        },
    )
}

@Composable
private fun FormatLabel(modifier: Modifier = Modifier, format: GalleryFormat, compact: Boolean = false) {
    Column(modifier = modifier.padding(horizontal = 12.dp, vertical = if (compact) 6.dp else 10.dp)) {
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
    action: @Composable () -> Unit = { SetupButton() },
) {
    Row(
        modifier = modifier.widthIn(max = 840.dp).fillMaxWidth()
            .padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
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
        action()
    }
}

@Composable
internal fun SetupButton(modifier: Modifier = Modifier) {
    var setup by rememberSaveable { mutableStateOf(value = false) }
    TextButton(modifier = modifier, onClick = { setup = true }) {
        Text(text = stringResource(id = R.string.gallery_setup))
    }
    if (setup) GallerySetup(onDismiss = { setup = false })
}

@PreviewUI
@Composable
private fun GalleryPanePreview() {
    PreviewContainer { GalleryPaneImpl(listState = rememberLazyListState(), onBack = {}, onNavigate = {}) }
}
