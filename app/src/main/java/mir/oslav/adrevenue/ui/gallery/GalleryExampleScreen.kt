package mir.oslav.adrevenue.ui.gallery

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI

@Composable
internal fun GalleryExampleScreen(format: GalleryFormat, onBack: () -> Unit) {
    GalleryExampleScreenImpl(format = format, onBack = onBack)
}

@Composable
private fun GalleryExampleScreenImpl(format: GalleryFormat, onBack: () -> Unit) {
    val variants = remember(format) { format.variants }
    var selected by rememberSaveable(format) {
        mutableStateOf(if (format == GalleryFormat.Native) GalleryVariant.NativeMedium else variants.first())
    }
    var code by rememberSaveable(format) { mutableStateOf(value = false) }
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(paddingValues = padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GalleryHeader(
                title = stringResource(id = format.title),
                onBack = onBack,
                backLabel = stringResource(id = R.string.gallery_back),
            ) {
                ModeSwitch(code = code, onClick = { code = !code })
            }
            BoxWithConstraints(modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth()) {
                val scale = LocalDensity.current.fontScale
                val segmented = format == GalleryFormat.Native && maxWidth >= 356.dp * scale
                // In a short landscape window, keep Play and Skip next to the scene.
                val controlsWidth = if (maxHeight < 420.dp && maxWidth >= 540.dp * scale) 188.dp else 0.dp
                val phoneWidth = maxWidth.coerceIn(320.dp, 360.dp)
                val pickerHeight = if (variants.size > 1) 68.dp else 0.dp
                val offer = format == GalleryFormat.Rewarded || format == GalleryFormat.RewardedInterstitial
                val maxStageHeight = if (controlsWidth > 0.dp) {
                    (maxHeight - pickerHeight - 24.dp).coerceAtLeast(224.dp)
                } else {
                    // Keep the offer and both choices on screen without resizing the phone mid-preview.
                    val controlsHeight = if (offer) 144.dp else 92.dp
                    (maxHeight - pickerHeight - controlsHeight).coerceIn(300.dp, 720.dp)
                }
                val stageWidth = maxWidth - 32.dp - controlsWidth
                // Each mode starts at the top, even after reading a long snippet.
                val scroll = key(code, selected) { rememberScrollState() }
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(state = scroll)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(space = 12.dp),
                ) {
                    if (variants.size > 1) {
                        if (segmented) {
                            NativePicker(variants = variants, current = selected, onSelect = { selected = it })
                        } else {
                            VariantMenu(
                                variants = variants, current = selected, phoneWidth = phoneWidth,
                                onSelect = { selected = it },
                            )
                        }
                    }
                    Crossfade(
                        targetState = selected to code,
                        animationSpec = tween(durationMillis = 180),
                        label = "Gallery example",
                    ) { (variant, showCode) ->
                        if (showCode) {
                            Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        modifier = Modifier.weight(1f),
                                        text = stringResource(
                                            id = if (format.usesGoogleSdkDirectly) R.string.gallery_sdk
                                            else R.string.gallery_code_help,
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    SetupButton()
                                }
                                CodeBlock(
                                    title = stringResource(id = R.string.gallery_snippet),
                                    code = remember(variant) { variant.composeSnippet() },
                                )
                            }
                        } else {
                            GalleryPlayer(
                                variant = variant,
                                display = variant.display(phoneWidth = phoneWidth),
                                maxStageHeight = maxStageHeight,
                                stageWidth = stageWidth,
                                controlsWidth = controlsWidth,
                            )
                        }
                    }
                    GalleryLinks(variant = selected)
                    if (!selected.fitsPhone(phoneWidth)) {
                        Text(
                            text = stringResource(
                                if (selected.isTabletBanner) R.string.gallery_wide_banner else R.string.gallery_too_wide,
                                selected.fixedWidthDp, selected.availablePhoneWidth(phoneWidth),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        OutlinedButton(
                            onClick = {
                                selected = if (format == GalleryFormat.Banner) GalleryVariant.Anchored
                                else GalleryVariant.NativeSmall
                            },
                        ) {
                            val label = if (format == GalleryFormat.Banner) R.string.gallery_use_adaptive
                            else R.string.gallery_use_small
                            Text(text = stringResource(id = label))
                        }
                    }
                    Text(
                        text = stringResource(id = selected.guidance),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (!code) SetupButton()
                }
            }
        }
    }
}

private fun GalleryVariant.availablePhoneWidth(phoneWidth: Dp): Int =
    (if (inFeed) phoneWidth - FeedInset * 2 else phoneWidth).value.toInt()

private fun GalleryVariant.fitsPhone(phoneWidth: Dp): Boolean = fitsWidth(widthDp = availablePhoneWidth(phoneWidth))

@Composable
private fun ModeSwitch(modifier: Modifier = Modifier, code: Boolean, onClick: () -> Unit) {
    val icon = if (code) Icons.Outlined.Visibility else Icons.Outlined.Code
    val label = stringResource(id = if (code) R.string.gallery_preview else R.string.gallery_code)
    val narrow = LocalConfiguration.current.screenWidthDp < 275 * LocalDensity.current.fontScale
    if (narrow) {
        FilledTonalIconButton(modifier = modifier, onClick = onClick) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        FilledTonalButton(
            modifier = modifier.padding(end = 8.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            onClick = onClick,
        ) {
            Icon(modifier = Modifier.size(18.dp), imageVector = icon, contentDescription = null)
            Text(modifier = Modifier.padding(start = 6.dp), text = label)
        }
    }
}

@Composable
private fun NativePicker(
    modifier: Modifier = Modifier,
    variants: List<GalleryVariant>,
    current: GalleryVariant,
    onSelect: (GalleryVariant) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier.fillMaxWidth(), shape = CircleShape, color = colors.surfaceContainerHigh) {
        Row(modifier = Modifier.selectableGroup().padding(all = 4.dp)) {
            variants.forEach { variant ->
                val active = variant == current
                Surface(
                    modifier = Modifier.weight(if (variant == GalleryVariant.NativeFullScreen) 1.4f else 1f),
                    shape = CircleShape,
                    color = if (active) colors.primary else colors.surfaceContainerHigh,
                    selected = active,
                    onClick = { onSelect(variant) },
                ) {
                    Box(modifier = Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(id = variant.title),
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VariantMenu(
    modifier: Modifier = Modifier,
    variants: List<GalleryVariant>,
    current: GalleryVariant,
    phoneWidth: Dp,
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
                            if (variant.isTabletBanner || !variant.fitsPhone(phoneWidth)) {
                                Text(
                                    text = stringResource(
                                        id = if (variant.isTabletBanner) R.string.gallery_tablet_preview
                                        else R.string.gallery_scaled,
                                    ),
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
    PreviewContainer { GalleryExampleScreenImpl(format = GalleryFormat.Native, onBack = {}) }
}
