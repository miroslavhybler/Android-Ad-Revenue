package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.R

// These are dimensions of the simulated display. Only the illustration scales to fit the player.
internal data class PreviewDisplay(val width: Dp, val height: Dp, val tablet: Boolean) {
    val frame = if (tablet) 20.dp else 9.dp
    val outerWidth = width + frame * 2
    val outerHeight = height + frame * 2
}

// Keep both wide bottom banners at one scale so their relative sizes are visible.
internal val GalleryVariant.isTabletBanner: Boolean
    get() = this == GalleryVariant.FullBanner || this == GalleryVariant.Leaderboard ||
        this == GalleryVariant.WideSkyscraper

internal fun GalleryVariant.display(phoneWidth: Dp): PreviewDisplay =
    if (isTabletBanner) PreviewDisplay(width = 960.dp, height = 720.dp, tablet = true)
    else PreviewDisplay(width = phoneWidth, height = phoneWidth * 2, tablet = false)

private val bezel = Color(0xFF17191F)
private val rim = Color(0xFF676972)

@Composable
internal fun GalleryDevice(
    modifier: Modifier = Modifier,
    display: PreviewDisplay,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val radius = if (display.tablet) 20.dp else 30.dp
        val scale = minOf(maxWidth / display.outerWidth, maxHeight / display.outerHeight)
        if (scale <= 0f) return@BoxWithConstraints
        val density = Density(density = LocalDensity.current.density * scale, fontScale = 1f)
        CompositionLocalProvider(LocalDensity provides density) {
            val shape = RoundedCornerShape(size = radius + display.frame)
            Box(
                modifier = Modifier.size(width = display.outerWidth, height = display.outerHeight)
                    .background(color = bezel, shape = shape)
                    .border(width = 2.dp, color = rim, shape = shape)
                    .padding(all = display.frame),
            ) {
                Column(
                    modifier = Modifier.size(width = display.width, height = display.height)
                        .testTag("gallery-display").clip(shape = RoundedCornerShape(size = radius))
                        .background(color = MaterialTheme.colorScheme.surface),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    DeviceStatusBar(tablet = display.tablet)
                    Box(modifier = Modifier.fillMaxWidth().weight(weight = 1f).clipToBounds()) {
                        content()
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth().height(16.dp).background(color = bezel),
                        contentAlignment = Alignment.Center,
                    ) {
                        Spacer(modifier = Modifier.size(112.dp, 4.dp).background(color = Color.White, shape = CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceStatusBar(modifier: Modifier = Modifier, tablet: Boolean) {
    Box(
        modifier = modifier.fillMaxWidth().height(28.dp).padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            modifier = Modifier.align(Alignment.CenterStart),
            text = stringResource(id = R.string.gallery_device_time),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
        if (!tablet) Spacer(modifier = Modifier.size(12.dp).background(color = bezel, shape = CircleShape))
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            horizontalArrangement = Arrangement.spacedBy(space = 2.dp),
        ) {
            Icon(modifier = Modifier.size(16.dp), imageVector = Icons.Default.SignalCellularAlt, contentDescription = null)
            Icon(modifier = Modifier.size(16.dp), imageVector = Icons.Default.Wifi, contentDescription = null)
            Icon(modifier = Modifier.size(16.dp), imageVector = Icons.Default.BatteryFull, contentDescription = null)
        }
    }
}
