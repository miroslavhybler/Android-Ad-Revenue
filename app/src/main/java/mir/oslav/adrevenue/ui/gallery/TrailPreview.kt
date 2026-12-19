package mir.oslav.adrevenue.ui.gallery

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.R
import kotlin.math.PI
import kotlin.math.sin

internal val FeedInset = 12.dp

internal val GalleryVariant.inFeed: Boolean
    get() = this == GalleryVariant.Inline || this == GalleryVariant.MediumRectangle ||
        (format == GalleryFormat.Native && this != GalleryVariant.NativeFullScreen)

@Composable
internal fun TrailPoster(variant: GalleryVariant) {
    val (scene, title, caption) = when (variant) {
        GalleryVariant.Interstitial ->
            Triple(TrailScene.Sunset, R.string.gallery_ridge, R.string.gallery_break)
        GalleryVariant.Rewarded ->
            Triple(TrailScene.Ridge, R.string.gallery_lake, R.string.gallery_unlock)
        GalleryVariant.RewardedInterstitial ->
            Triple(TrailScene.Lake, R.string.gallery_ridge, R.string.gallery_bonus)
        GalleryVariant.AppOpen ->
            Triple(TrailScene.Forest, R.string.gallery_launch, R.string.gallery_start)
        else -> return PlacementPreview(variant = variant)
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TrailArt(modifier = Modifier.fillMaxWidth().weight(1f), scene = scene)
        Text(
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
            text = stringResource(id = title),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 18.dp),
            text = stringResource(id = caption),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun PlacementPreview(variant: GalleryVariant, playing: Boolean = false, progress: Float = 0f) {
    when {
        variant.inFeed -> TrailFeed(placement = variant, playing = playing, progress = progress)
        variant == GalleryVariant.WideSkyscraper -> Row(modifier = Modifier.fillMaxSize()) {
            TrailFeed(modifier = Modifier.weight(weight = 1f), progress = progress)
            BannerArt(variant = variant)
        }
        variant.format == GalleryFormat.Banner -> Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TrailFeed(modifier = Modifier.weight(weight = 1f), progress = progress)
            BannerArt(variant = variant)
        }
        else -> Column(modifier = Modifier.fillMaxSize()) {
            if (variant == GalleryVariant.AppOpen) {
                Text(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    text = stringResource(R.string.gallery_continue),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            NativeCreative(
                modifier = Modifier.weight(weight = 1f),
                variant = variant, playing = playing, progress = progress,
            )
        }
    }
}

@Composable
internal fun TrailFeed(
    modifier: Modifier = Modifier,
    placement: GalleryVariant? = null,
    playing: Boolean = false,
    progress: Float = 0f,
) {
    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        Column(
            modifier = Modifier.fillMaxWidth().wrapContentHeight(align = Alignment.Top, unbounded = true)
                .graphicsLayer {
                    // Scroll past the first hike and back. A pinned banner stays outside this layer.
                    val scroll = sin(PI * progress).toFloat()
                    translationY = -88.dp.toPx() * scroll * scroll
                }.padding(horizontal = FeedInset, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(space = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = stringResource(id = R.string.gallery_hikes),
                    style = MaterialTheme.typography.titleMedium,
                )
                Icon(modifier = Modifier.size(18.dp), imageVector = Icons.Outlined.Tune, contentDescription = null)
            }
            Hike(scene = TrailScene.Lake, name = R.string.gallery_ridge, detail = R.string.gallery_ridge_detail)
            when (placement?.format) {
                GalleryFormat.Banner -> BannerArt(variant = placement)
                GalleryFormat.Native -> NativeCreative(
                    modifier = Modifier.clip(shape = MaterialTheme.shapes.large),
                    variant = placement, playing = playing, progress = progress,
                )
                else -> Unit
            }
            Hike(scene = TrailScene.Ridge, name = R.string.gallery_lake, detail = R.string.gallery_lake_detail)
            Hike(scene = TrailScene.Sunset, name = R.string.gallery_lookout, detail = R.string.gallery_lookout_detail)
            Hike(scene = TrailScene.Forest, name = R.string.gallery_grove, detail = R.string.gallery_grove_detail)
            Hike(scene = TrailScene.Lake, name = R.string.gallery_pass, detail = R.string.gallery_pass_detail)
        }
    }
}

@Composable
private fun Hike(
    modifier: Modifier = Modifier,
    scene: TrailScene,
    @StringRes name: Int,
    @StringRes detail: Int,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(space = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrailArt(modifier = Modifier.size(58.dp, 50.dp).clip(MaterialTheme.shapes.medium), scene = scene)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(name), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(detail),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Icon(
            modifier = Modifier.size(18.dp), imageVector = Icons.Outlined.BookmarkBorder,
            contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BannerArt(modifier: Modifier = Modifier, variant: GalleryVariant) {
    val size = when (variant) {
        GalleryVariant.WideSkyscraper -> Modifier.fillMaxHeight().aspectRatio(variant.fixedWidthDp.toFloat() / variant.fixedHeightDp)
        GalleryVariant.Anchored -> Modifier.fillMaxWidth().height(56.dp)
        GalleryVariant.LargeAnchored -> Modifier.fillMaxWidth().height(96.dp)
        GalleryVariant.Inline -> Modifier.fillMaxWidth().height(128.dp)
        else -> Modifier.widthIn(max = variant.fixedWidthDp.dp).fillMaxWidth()
            .aspectRatio(variant.fixedWidthDp.toFloat() / variant.fixedHeightDp)
    }
    BoxWithConstraints(modifier = modifier.then(size).background(MaterialTheme.colorScheme.tertiaryContainer)) {
        if (variant == GalleryVariant.WideSkyscraper || variant == GalleryVariant.MediumRectangle) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TrailArt(modifier = Modifier.fillMaxWidth().weight(1f))
                Text(
                    text = stringResource(R.string.gallery_brand),
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                )
                InstallLabel(modifier = Modifier.padding(bottom = 10.dp))
            }
            AdLabel(modifier = Modifier.padding(6.dp))
        } else {
            // Wide fixed creatives scale down as a unit on phones. Omit secondary copy first.
            val compact = maxHeight < 48.dp
            val showInstall = !compact || maxWidth >= 280.dp
            Row(
                modifier = Modifier.fillMaxSize().padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrailArt(modifier = Modifier.fillMaxHeight().fillMaxWidth(if (compact) .25f else .31f))
                Column(modifier = Modifier.weight(weight = 1f)) {
                    Text(
                        text = stringResource(R.string.gallery_brand),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (!compact) {
                        Text(
                            text = stringResource(R.string.gallery_headline),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (showInstall) InstallLabel()
            }
            AdLabel(modifier = Modifier.padding(4.dp))
        }
    }
}

@Composable
private fun NativeCreative(
    modifier: Modifier = Modifier,
    variant: GalleryVariant,
    playing: Boolean,
    progress: Float,
) {
    val small = variant == GalleryVariant.NativeSmall
    val video = variant == GalleryVariant.NativeVideo
    val full = !variant.inFeed
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                AdLabel()
                Text(
                    modifier = Modifier.weight(1f),
                    text = stringResource(id = R.string.gallery_brand),
                    style = MaterialTheme.typography.labelMedium,
                )
                Icon(modifier = Modifier.size(16.dp), imageVector = Icons.Outlined.Info, contentDescription = null)
            }
            if (!small) {
                Box(
                    modifier = Modifier.fillMaxWidth().then(if (full) Modifier.weight(1f) else Modifier.height(114.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    TrailArt(
                        modifier = Modifier.fillMaxSize(),
                        progress = if (video || full) progress else 0f,
                    )
                    if (video && !playing) {
                        Icon(
                            modifier = Modifier.background(MaterialTheme.colorScheme.surface, CircleShape)
                                .padding(8.dp).size(28.dp),
                            imageVector = Icons.Default.PlayArrow,
                            tint = MaterialTheme.colorScheme.onSurface, contentDescription = null,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                if (small) TrailArt(modifier = Modifier.size(42.dp).clip(MaterialTheme.shapes.small))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.gallery_headline), style = MaterialTheme.typography.titleSmall)
                    Text(text = stringResource(R.string.gallery_tagline), style = MaterialTheme.typography.bodySmall)
                }
                InstallLabel()
            }
        }
    }
}

@Composable
private fun AdLabel(modifier: Modifier = Modifier) {
    Text(
        modifier = modifier.background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        text = stringResource(R.string.gallery_ad_label),
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.labelSmall,
    )
}

// Painted as part of the creative. It has no click action, URL or accessibility focus.
@Composable
private fun InstallLabel(modifier: Modifier = Modifier) {
    Text(
        modifier = modifier.background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        text = stringResource(id = R.string.gallery_install_cta),
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
internal fun TrailIntro(appOpen: Boolean) {
    TrailMessage(
        scene = if (appOpen) TrailScene.Forest else TrailScene.Lake,
        title = if (appOpen) R.string.gallery_launch else R.string.gallery_hike_complete,
        detail = if (appOpen) R.string.gallery_loading else R.string.gallery_next,
    )
}

@Composable
internal fun TrailOffer(interstitial: Boolean) {
    TrailMessage(
        scene = TrailScene.Ridge,
        title = if (interstitial) R.string.gallery_hike_complete else R.string.gallery_offer,
        detail = if (interstitial) R.string.gallery_offer else R.string.gallery_lake,
    )
}

@Composable
internal fun TripSummary(guide: Boolean) {
    TrailMessage(
        scene = TrailScene.Lake,
        title = R.string.gallery_trip,
        detail = if (guide) R.string.gallery_trip_bonus else R.string.gallery_ridge_detail,
    )
}

@Composable
internal fun GuideUnlocked() {
    TrailMessage(scene = TrailScene.Lake, title = R.string.gallery_lake, detail = R.string.gallery_saved)
}

@Composable
private fun TrailMessage(scene: TrailScene, @StringRes title: Int, @StringRes detail: Int) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 12.dp, alignment = Alignment.CenterVertically),
    ) {
        TrailArt(modifier = Modifier.size(152.dp, 108.dp).clip(MaterialTheme.shapes.extraLarge), scene = scene)
        Text(
            text = stringResource(title), style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(detail), style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
