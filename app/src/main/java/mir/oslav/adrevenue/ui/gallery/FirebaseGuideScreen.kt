package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI
import mir.oslav.adrevenue.ui.openExternalLink
import mir.oslav.adrevenue.ui.search.BlockKind
import mir.oslav.adrevenue.ui.search.inlineMarkdown
import mir.oslav.adrevenue.ui.search.markdownBlocks

private const val LINKING_GUIDE = "https://support.google.com/admob/answer/6383165"

@Composable
internal fun FirebaseGuideCard(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth().semantics { role = Role.Button },
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = Icons.Outlined.Insights, contentDescription = null)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = stringResource(R.string.gallery_firebase_title), style = MaterialTheme.typography.titleMedium)
                Text(text = stringResource(R.string.gallery_firebase_summary), style = MaterialTheme.typography.bodyMedium)
            }
            Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
internal fun FirebaseGuideScreen(onBack: () -> Unit) {
    val handler = LocalUriHandler.current
    var unavailable by rememberSaveable { mutableStateOf<String?>(value = null) }
    FirebaseGuideScreenImpl(
        onBack = onBack,
        onOpen = { url -> if (!handler.openExternalLink(url = url)) unavailable = url },
    )
    unavailable?.let { url -> GalleryLinkDialog(url = url, onDismiss = { unavailable = null }) }
}

@Composable
private fun FirebaseGuideScreenImpl(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val resources = LocalResources.current
    val blocks = remember(resources) {
        resources.openRawResource(R.raw.admob_firebase).bufferedReader().use { it.readText().markdownBlocks() }
    }
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GalleryHeader(
                title = stringResource(id = R.string.gallery_firebase_title),
                onBack = onBack,
                backLabel = stringResource(id = R.string.gallery_back),
                action = {},
            )
            Column(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    .verticalScroll(state = rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(space = 12.dp),
            ) {
                val colors = MaterialTheme.colorScheme
                val typography = MaterialTheme.typography
                // The guide opens with a question and a worked example before the report sections.
                blocks.forEachIndexed { index, block ->
                    val text = block.text.inlineMarkdown(
                        source = LINKING_GUIDE, linkColor = colors.primary, onOpenUrl = onOpen,
                    )
                    when {
                        block.kind == BlockKind.Heading -> Text(
                            modifier = Modifier.padding(top = if (index == 0) 0.dp else 8.dp).semantics { heading() },
                            text = text,
                            style = if (index == 0) typography.headlineSmall else typography.titleMedium,
                            color = if (index == 0) colors.onSurface else colors.primary,
                        )
                        index == 1 -> Surface(shape = MaterialTheme.shapes.large, color = colors.secondaryContainer) {
                            Text(modifier = Modifier.padding(16.dp), text = text, style = typography.bodyLarge)
                        }
                        else -> Text(text = text, style = typography.bodyLarge)
                    }
                }
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onOpen(LINKING_GUIDE) },
                ) {
                    Text(
                        modifier = Modifier.weight(1f, fill = false),
                        text = stringResource(R.string.gallery_firebase_setup),
                    )
                    Icon(
                        modifier = Modifier.padding(start = 8.dp).size(18.dp),
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                    )
                }
            }
        }
    }
}

@PreviewUI
@Composable
private fun FirebaseGuideScreenPreview() {
    PreviewContainer { FirebaseGuideScreenImpl(onBack = {}, onOpen = {}) }
}
