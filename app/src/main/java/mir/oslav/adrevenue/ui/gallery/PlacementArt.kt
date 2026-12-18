package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform

/** A schematic of the placement. Its adjacent label describes the format to accessibility services. */
@Composable
internal fun PlacementArt(
    modifier: Modifier = Modifier,
    format: GalleryFormat,
    variant: GalleryVariant? = null,
) {
    val colors = MaterialTheme.colorScheme
    val (background, ink) = when (format) {
        GalleryFormat.Banner, GalleryFormat.AppOpen -> colors.primaryContainer to colors.onPrimaryContainer
        GalleryFormat.Native, GalleryFormat.Rewarded -> colors.secondaryContainer to colors.onSecondaryContainer
        GalleryFormat.Interstitial, GalleryFormat.RewardedInterstitial -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Canvas(modifier = modifier.background(color = background, shape = MaterialTheme.shapes.medium)) {
        // Work in a 76 × 76 viewport centered in the available space.
        val unit = size.minDimension / 76f
        withTransform({
            translate(left = center.x - 38f * unit, top = center.y - 38f * unit)
            scale(scaleX = unit, scaleY = unit, pivot = Offset.Zero)
        }) {
            fun block(x: Float, y: Float, w: Float, h: Float, opacity: Float = 1f) {
                drawRoundRect(
                    color = ink, topLeft = Offset(x, y), size = Size(w, h),
                    cornerRadius = CornerRadius(x = 2f), alpha = opacity,
                )
            }
            fun coin(x: Float, y: Float) {
                drawCircle(color = background, radius = 12f, center = Offset(x, y))
                drawCircle(color = ink, radius = 9f, center = Offset(x, y))
                drawPath(
                    path = Path().apply {
                        moveTo(x, y - 6f)
                        lineTo(x + 4f, y)
                        lineTo(x, y + 6f)
                        lineTo(x - 4f, y)
                        close()
                    },
                    color = background,
                )
            }
            fun play() {
                drawPath(
                    path = Path().apply {
                        moveTo(34f, 30f)
                        lineTo(45f, 37f)
                        lineTo(34f, 44f)
                        close()
                    },
                    color = background,
                )
            }
            drawCircle(color = ink, radius = 36f, center = Offset(38f, 38f), alpha = .06f)
            drawRoundRect(
                color = ink, topLeft = Offset(17f, 6f), size = Size(42f, 64f),
                cornerRadius = CornerRadius(x = 7f), style = Stroke(width = 2f),
            )
            block(32f, 10f, 12f, 2f)
            when (format) {
                GalleryFormat.Banner -> {
                    block(21f, 16f, 34f, 15f, .16f)
                    block(21f, 34f, 26f, 3f, .45f)
                    block(21f, 40f, 34f, 2f, .24f)
                    when (variant) {
                        GalleryVariant.MediumRectangle, GalleryVariant.Inline -> block(23f, 45f, 30f, 21f)
                        GalleryVariant.LargeBanner, GalleryVariant.LargeAnchored -> block(21f, 50f, 34f, 15f)
                        GalleryVariant.WideSkyscraper -> block(45f, 17f, 10f, 48f)
                        else -> block(21f, 55f, 34f, 10f)
                    }
                }
                GalleryFormat.Native -> when (variant) {
                    GalleryVariant.NativeFullScreen -> block(21f, 16f, 34f, 49f)
                    GalleryVariant.NativeMedium, GalleryVariant.NativeVideo -> {
                        block(21f, 16f, 34f, 3f, .4f)
                        block(21f, 22f, 24f, 2f, .25f)
                        block(21f, 27f, 34f, 20f)
                        if (variant == GalleryVariant.NativeVideo) play()
                        block(21f, 50f, 26f, 3f)
                        block(21f, 56f, 34f, 2f, .5f)
                        block(21f, 61f, 18f, 4f)
                    }
                    else -> {
                        for (y in listOf(16f, 51f)) {
                            block(21f, y, 13f, 13f, .2f)
                            block(37f, y + 2f, 18f, 3f, .45f)
                            block(37f, y + 8f, 13f, 2f, .25f)
                        }
                        block(21f, 33f, 13f, 14f)
                        block(37f, 35f, 18f, 3f)
                        block(37f, 41f, 13f, 3f)
                    }
                }
                GalleryFormat.Interstitial, GalleryFormat.RewardedInterstitial -> {
                    block(21f, 16f, 34f, 49f)
                    play()
                    drawCircle(color = background, radius = 2f, center = Offset(50f, 21f))
                    if (format == GalleryFormat.RewardedInterstitial) coin(54f, 55f)
                }
                GalleryFormat.Rewarded -> {
                    block(21f, 22f, 34f, 30f)
                    play()
                    block(27f, 56f, 22f, 6f)
                    coin(54f, 23f)
                }
                GalleryFormat.AppOpen -> {
                    block(21f, 16f, 34f, 6f, .2f)
                    block(21f, 25f, 34f, 31f)
                    block(21f, 60f, 34f, 4f, .2f)
                    block(21f, 60f, 18f, 4f)
                }
            }
        }
    }
}
