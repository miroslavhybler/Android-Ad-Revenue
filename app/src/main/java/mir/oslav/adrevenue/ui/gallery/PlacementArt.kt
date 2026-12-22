package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

/** The illustrated placement is described by the card's adjacent title and summary. */
@Composable
internal fun PlacementArt(
    modifier: Modifier = Modifier,
    format: GalleryFormat,
) {
    val colors = MaterialTheme.colorScheme
    val (background, scene) = when (format) {
        GalleryFormat.Banner, GalleryFormat.Rewarded -> colors.primaryContainer to TrailScene.Ridge
        GalleryFormat.Native, GalleryFormat.RewardedInterstitial -> colors.secondaryContainer to TrailScene.Lake
        GalleryFormat.Interstitial, GalleryFormat.AppOpen -> colors.tertiaryContainer to TrailScene.Sunset
    }
    val symbol = when (format) {
        GalleryFormat.Banner, GalleryFormat.Native -> null
        GalleryFormat.Interstitial -> Icons.Outlined.Close
        GalleryFormat.Rewarded -> Icons.Outlined.AddCircleOutline
        GalleryFormat.RewardedInterstitial -> Icons.Filled.PlayArrow
        GalleryFormat.AppOpen -> Icons.Outlined.Replay
    }

    Box(modifier = modifier.background(color = background), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier.fillMaxHeight(fraction = .82f)
                .aspectRatio(ratio = 1f, matchHeightConstraintsFirst = true)
                .background(color = colors.surfaceContainerLowest, shape = RoundedCornerShape(percent = 17)),
            contentAlignment = Alignment.Center,
        ) {
            Column(modifier = Modifier.fillMaxSize(fraction = .82f)) {
                when (format) {
                    GalleryFormat.Banner -> TextLines(modifier = Modifier.weight(3f), count = 4)
                    GalleryFormat.Native -> TextLines(modifier = Modifier.weight(.85f))
                    GalleryFormat.RewardedInterstitial -> TextLines(modifier = Modifier.weight(.5f))
                    else -> Unit
                }
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().clip(shape = RoundedCornerShape(percent = 12)),
                    contentAlignment = Alignment.Center,
                ) {
                    TrailArt(modifier = Modifier.fillMaxSize(), scene = scene)
                    if (symbol != null) {
                        Box(
                            modifier = Modifier.fillMaxHeight(fraction = .5f)
                                .aspectRatio(ratio = 1f, matchHeightConstraintsFirst = true)
                                .background(color = colors.surface, shape = CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                modifier = Modifier.fillMaxSize(fraction = .7f),
                                imageVector = symbol,
                                contentDescription = null,
                                tint = colors.primary,
                            )
                        }
                    }
                }
                when (format) {
                    GalleryFormat.Native -> TextLines(modifier = Modifier.weight(.85f))
                    GalleryFormat.AppOpen -> TextLines(modifier = Modifier.weight(.5f))
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun TextLines(modifier: Modifier = Modifier, count: Int = 2) {
    val color = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier = modifier.fillMaxWidth()) {
        val step = size.height / count
        repeat(times = count) { index ->
            drawRoundRect(
                color = color,
                topLeft = Offset(x = 0f, y = step * (index + .25f)),
                size = Size(width = size.width * if (index == count - 1) .65f else 1f, height = step * .5f),
                cornerRadius = CornerRadius(x = step * .25f),
            )
        }
    }
}
