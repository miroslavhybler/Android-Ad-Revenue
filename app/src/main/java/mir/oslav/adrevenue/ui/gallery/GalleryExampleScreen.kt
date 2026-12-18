package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI

@Composable
internal fun GalleryExampleScreen(
    format: GalleryFormat,
    onBack: () -> Unit,
    viewModel: GalleryViewModel = hiltViewModel(),
) {
    GalleryExampleScreenImpl(format = format, onBack = onBack, prepare = viewModel::prepareTestAd)
}

@Composable
private fun GalleryExampleScreenImpl(
    format: GalleryFormat,
    onBack: () -> Unit,
    prepare: suspend () -> SdkAvailability,
) {
    val variants = remember(format) { format.variants }
    var selected by rememberSaveable(format) { mutableStateOf(value = variants.first()) }
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(paddingValues = padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GalleryHeader(
                title = stringResource(id = format.title),
                onBack = onBack,
                backLabel = stringResource(id = R.string.gallery_back),
            )
            BoxWithConstraints(modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth()) {
                val widthDp = maxWidth.value.toInt()
                val showArt = maxWidth >= 340.dp * LocalDensity.current.fontScale
                val inset = Modifier.padding(horizontal = 16.dp)
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(state = rememberScrollState())
                        .padding(top = 12.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(space = 16.dp),
                ) {
                    if (variants.size > 1) {
                        VariantPicker(
                            modifier = inset, variants = variants, current = selected, widthDp = widthDp,
                            onSelect = { selected = it },
                        )
                    }
                    Row(
                        modifier = inset,
                        horizontalArrangement = Arrangement.spacedBy(space = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showArt) {
                            PlacementArt(modifier = Modifier.size(size = 82.dp), format = format, variant = selected)
                        }
                        Text(text = stringResource(id = selected.guidance), style = MaterialTheme.typography.bodyMedium)
                    }
                    if (selected.fitsWidth(widthDp = widthDp)) {
                        key(selected, widthDp) {
                            TestAdPanel(variant = selected, widthDp = widthDp, prepare = prepare)
                        }
                    } else {
                        val banner = format == GalleryFormat.Banner
                        Column(modifier = inset, verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                            Text(
                                text = stringResource(R.string.gallery_too_wide, selected.fixedWidthDp, widthDp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    selected = if (banner) GalleryVariant.Anchored else GalleryVariant.NativeSmall
                                },
                            ) {
                                val action = if (banner) R.string.gallery_use_adaptive else R.string.gallery_use_small
                                Text(text = stringResource(id = action))
                            }
                        }
                    }
                    if (format.usesGoogleSdkDirectly) {
                        Text(
                            modifier = inset,
                            text = stringResource(id = R.string.gallery_sdk),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    CodeBlock(
                        modifier = inset,
                        title = stringResource(id = R.string.gallery_snippet),
                        code = remember(selected) { selected.composeSnippet() },
                    )
                }
            }
        }
    }
}

@Composable
private fun VariantPicker(
    modifier: Modifier = Modifier,
    variants: List<GalleryVariant>,
    current: GalleryVariant,
    widthDp: Int,
    onSelect: (GalleryVariant) -> Unit,
) {
    var expanded by remember { mutableStateOf(value = false) }
    Box(modifier = modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(modifier = Modifier.weight(weight = 1f), text = stringResource(id = current.title))
            Icon(imageVector = Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            variants.forEach { variant ->
                DropdownMenuItem(
                    modifier = Modifier.semantics { selected = variant == current },
                    text = {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(text = stringResource(id = variant.title))
                            if (!variant.fitsWidth(widthDp = widthDp)) {
                                Text(
                                    text = stringResource(id = R.string.gallery_code_only),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(variant)
                    },
                    trailingIcon = {
                        if (variant == current) Icon(imageVector = Icons.Default.Check, contentDescription = null)
                    },
                )
            }
        }
    }
}

@PreviewUI
@Composable
private fun GalleryExampleScreenPreview() {
    PreviewContainer {
        GalleryExampleScreenImpl(format = GalleryFormat.Banner, onBack = {}, prepare = { SdkAvailability.Offline })
    }
}
