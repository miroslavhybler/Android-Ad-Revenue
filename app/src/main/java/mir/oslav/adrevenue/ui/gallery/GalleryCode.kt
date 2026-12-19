package mir.oslav.adrevenue.ui.gallery

import android.content.ActivityNotFoundException
import android.content.ClipData
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.R

internal const val GALLERY_LIBRARY_VERSION = "2.0.0-alpha02"
internal const val LIBRARY_URL = "https://github.com/miroslavhybler/jet-admob-ads"
internal const val EXAMPLES = "$LIBRARY_URL/tree/$GALLERY_LIBRARY_VERSION/example-app"
private const val REPOSITORY = """maven(url = "https://jitpack.io")"""
private val dependency = """
    implementation(
        "com.github.miroslavhybler:jet-admob-ads:$GALLERY_LIBRARY_VERSION"
    )
""".trimIndent()
private val initialization = """
    withContext(Dispatchers.IO) {
        MobileAds.initialize(
            applicationContext,
            InitializationConfig.Builder(
                AdMobAdsUtil.TestIds.SAMPLE_APP_ID,
            ).build(),
        )
    }
""".trimIndent()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GallerySetup(onDismiss: () -> Unit) {
    val handler = LocalUriHandler.current
    var showLink by remember { mutableStateOf(value = false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier.verticalScroll(state = rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(space = 16.dp),
        ) {
            Text(
                modifier = Modifier.semantics { heading() },
                text = stringResource(id = R.string.gallery_setup_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(id = R.string.gallery_install),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text = stringResource(id = R.string.gallery_repository_location))
            CodeBlock(title = stringResource(id = R.string.gallery_repository), code = REPOSITORY)
            Text(text = stringResource(id = R.string.gallery_dependency_location))
            CodeBlock(title = stringResource(id = R.string.gallery_dependency), code = dependency)
            Text(text = stringResource(id = R.string.gallery_initialize))
            CodeBlock(title = stringResource(id = R.string.gallery_init), code = initialization)
            Text(text = stringResource(id = R.string.gallery_prereqs))
            if (showLink) {
                Text(text = stringResource(id = R.string.gallery_no_browser))
                CodeBlock(title = stringResource(id = R.string.gallery_link), code = EXAMPLES)
            } else {
                TextButton(onClick = { showLink = !handler.openGalleryLink(url = EXAMPLES) }) {
                    Text(text = stringResource(id = R.string.gallery_examples))
                }
            }
        }
    }
}

internal fun UriHandler.openGalleryLink(url: String): Boolean = try {
    openUri(uri = url)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: IllegalArgumentException) {
    false
} catch (_: SecurityException) {
    false
}

private val kotlinTokens = Regex("""\b(val|var|by|if|return|try|finally|override|object|fun|true|false|null|is)\b|\b[A-Z_]{3,}\b""")

@Composable
internal fun CodeBlock(modifier: Modifier = Modifier, title: String, code: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copyLabel = stringResource(R.string.gallery_copy_label, title)
    var copied by remember(code) { mutableStateOf<Boolean?>(value = null) }
    LaunchedEffect(key1 = copied, key2 = code) {
        if (copied == true) {
            delay(timeMillis = 4_000)
            copied = null
        }
    }
    val horizontal = key(code) { rememberScrollState() }
    var wrap by rememberSaveable { mutableStateOf(value = true) }
    var hasWrappedLines by remember(code) { mutableStateOf(value = false) }
    val tokenColor = MaterialTheme.colorScheme.primary
    val highlighted = remember(code, tokenColor) {
        buildAnnotatedString {
            append(code)
            kotlinTokens.findAll(code).forEach {
                addStyle(style = SpanStyle(color = tokenColor), start = it.range.first, end = it.range.last + 1)
            }
        }
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    modifier = Modifier.padding(vertical = 8.dp).semantics { heading() },
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val canToggleWrap = if (wrap) hasWrappedLines else horizontal.maxValue > 0
                    if (canToggleWrap) {
                        IconToggleButton(checked = wrap, onCheckedChange = { wrap = it }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.WrapText,
                                contentDescription = stringResource(id = R.string.gallery_wrap),
                            )
                        }
                    }
                    TextButton(
                        modifier = Modifier.semantics {
                            liveRegion = LiveRegionMode.Polite
                            onClick(label = copyLabel, action = null)
                        },
                        onClick = {
                            scope.launch {
                                copied = try {
                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(title, code)))
                                    true
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: RuntimeException) {
                                    false
                                }
                            }
                        },
                    ) {
                        val label = if (copied == true) R.string.gallery_copied else R.string.gallery_copy
                        Text(text = stringResource(id = label))
                    }
                }
            }
            if (copied == false) {
                Text(
                    modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    text = stringResource(id = R.string.gallery_copy_failed),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            SelectionContainer(
                modifier = (if (wrap) Modifier else Modifier.horizontalScroll(state = horizontal))
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            ) {
                Text(
                    text = highlighted,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    softWrap = wrap,
                    onTextLayout = { layout ->
                        if (wrap) hasWrappedLines = layout.lineCount > code.count { it == '\n' } + 1
                    },
                )
            }
        }
    }
}
