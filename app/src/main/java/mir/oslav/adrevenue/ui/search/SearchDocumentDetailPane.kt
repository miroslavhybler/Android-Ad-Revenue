@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package mir.oslav.adrevenue.ui.search

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.search.DocumentationSearchResult
import mir.oslav.adrevenue.data.search.isAdMobUrl
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI

@Composable
fun SearchDocumentDetailPane(
    result: DocumentationSearchResult,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    SearchDocumentDetailPaneImpl(
        result = result,
        onBack = onBack,
        onOpen = context::openDocumentation,
        onCopy = { url ->
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(result.title, url)))
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, R.string.search_detail_copied, Toast.LENGTH_SHORT).show()
                }
            }
        },
    )
}

@Composable
private fun SearchDocumentDetailPaneImpl(
    result: DocumentationSearchResult,
    onBack: () -> Unit,
    onOpen: (String) -> Boolean,
    onCopy: (String) -> Unit,
) {
    var failedUrl by rememberSaveable(result.url) { mutableStateOf<String?>(value = null) }
    val openLink: (String) -> Unit = { url ->
        if (!onOpen(url)) failedUrl = url
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            id = if (result.isGuide) R.string.search_detail_guide
                            else R.string.search_detail_excerpt,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(id = R.string.search_detail_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onCopy(result.url) }) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = stringResource(id = R.string.search_detail_copy_source),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(paddingValues = padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            key(result) {
                Article(
                    modifier = Modifier
                        .weight(weight = 1f, fill = false)
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .verticalScroll(state = rememberScrollState()),
                    result = result,
                    onOpen = openLink,
                )
            }
            FilledTonalButton(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .heightIn(min = 48.dp),
                onClick = { openLink(result.url) },
            ) {
                Text(
                    text = stringResource(id = R.string.search_detail_open_google),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(weight = 1f, fill = false),
                )
                Spacer(modifier = Modifier.width(width = 8.dp))
                Icon(imageVector = Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
            }
        }
    }

    failedUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { failedUrl = null },
            title = { Text(text = stringResource(id = R.string.search_detail_no_browser)) },
            text = { Text(text = stringResource(id = R.string.search_detail_copy_hint)) },
            confirmButton = {
                TextButton(onClick = {
                    onCopy(url)
                    failedUrl = null
                }) {
                    Text(text = stringResource(id = R.string.search_detail_copy))
                }
            },
            dismissButton = {
                TextButton(onClick = { failedUrl = null }) {
                    Text(text = stringResource(id = R.string.search_detail_close))
                }
            },
        )
    }
}

@Composable
private fun Article(
    modifier: Modifier = Modifier,
    result: DocumentationSearchResult,
    onOpen: (String) -> Unit,
) {
    val blocks = remember(result) { result.snippet.markdownBlocks() }
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    SelectionContainer(modifier = modifier) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(space = 12.dp),
        ) {
            Text(
                text = result.title,
                modifier = Modifier.semantics { heading() },
                style = typography.headlineSmallEmphasized,
            )
            blocks.forEachIndexed { index, block ->
                if (block.kind == BlockKind.Code) {
                    Text(
                        text = block.text,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(color = colors.surfaceContainerHigh, shape = MaterialTheme.shapes.medium)
                            .padding(all = 12.dp),
                        style = typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                } else {
                    val text = block.text.inlineMarkdown(
                        source = result.url,
                        linkColor = colors.primary,
                        onOpenUrl = onOpen,
                    )
                    if (block.kind == BlockKind.Heading) {
                        if (index != 0 || !text.text.equals(result.title, ignoreCase = true)) {
                            Text(
                                text = text,
                                modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                                style = typography.titleMediumEmphasized,
                                color = colors.primary,
                            )
                        }
                    } else {
                        Text(text = text, style = typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@PreviewUI
@Composable
private fun SearchDocumentDetailPanePreview() {
    PreviewContainer {
        SearchDocumentDetailPaneImpl(
            result = DocumentationSearchResult(
                title = stringResource(id = R.string.guide_admob_title),
                snippet = stringResource(id = R.string.guide_admob_body),
                url = "https://developers.google.com/admob/",
                isGuide = true,
            ),
            onBack = {},
            onOpen = { true },
            onCopy = {},
        )
    }
}

private fun Context.openDocumentation(url: String): Boolean {
    if (!url.isAdMobUrl()) return false
    return try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, url.toUri())
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
