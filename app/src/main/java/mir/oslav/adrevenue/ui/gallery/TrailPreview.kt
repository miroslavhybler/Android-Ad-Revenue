package mir.oslav.adrevenue.ui.gallery

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Landscape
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
import androidx.compose.ui.text.font.FontWeight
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
    when (variant) {
        GalleryVariant.AppOpen -> TrailIntro(appOpen = true)
        GalleryVariant.Interstitial, GalleryVariant.RewardedInterstitial -> TrailDetail()
        GalleryVariant.Rewarded -> TrailDetail(lake = true)
        else -> PlacementPreview(variant = variant)
    }
}

@Composable
internal fun PlacementPreview(variant: GalleryVariant, playing: Boolean = false, progress: Float = 0f) {
    when {
        variant.inFeed -> TrailFeed(placement = variant, playing = playing, progress = progress)
        variant.format == GalleryFormat.Banner -> Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val sidebar = variant == GalleryVariant.WideSkyscraper
            if (variant.isTabletBanner) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TrailFeed(modifier = Modifier.weight(1f), progress = progress)
                    TrailDetail(modifier = Modifier.weight(1f), showHeader = false)
                    if (sidebar) GalleryBannerAd(modifier = Modifier.padding(end = 16.dp), variant = variant)
                }
            } else {
                TrailFeed(modifier = Modifier.weight(1f), progress = progress)
            }
            if (!sidebar) GalleryBannerAd(variant = variant)
        }
        else -> NativeCreative(variant = variant, playing = playing, progress = progress)
    }
}

@Composable
private fun TrailHeader(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = FeedInset, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(space = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.size(36.dp).background(MaterialTheme.colorScheme.primary, CircleShape).padding(5.dp),
            imageVector = Icons.Default.Landscape,
            tint = MaterialTheme.colorScheme.onPrimary,
            contentDescription = null,
        )
        Text(
            modifier = Modifier.weight(1f),
            text = stringResource(id = R.string.gallery_launch),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Icon(imageVector = Icons.Outlined.Tune, contentDescription = null)
    }
}

@Composable
private fun TrailDetail(modifier: Modifier = Modifier, lake: Boolean = false, showHeader: Boolean = true) {
    Column(modifier = modifier.fillMaxSize().padding(horizontal = FeedInset)) {
        if (showHeader) TrailHeader()
        TrailArt(
            modifier = Modifier.fillMaxWidth().weight(1f).clip(MaterialTheme.shapes.extraLarge),
            scene = if (lake) TrailScene.Ridge else TrailScene.Sunset,
        )
        Text(
            modifier = Modifier.padding(top = 20.dp),
            text = stringResource(id = if (lake) R.string.gallery_lake else R.string.gallery_ridge),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
            text = stringResource(id = if (lake) R.string.gallery_lake_detail else R.string.gallery_ridge_detail),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun TrailFeed(
    modifier: Modifier = Modifier,
    placement: GalleryVariant? = null,
    playing: Boolean = false,
    progress: Float = 0f,
) {
    Column(modifier = modifier.fillMaxSize()) {
        TrailHeader()
        Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
            Column(
                modifier = Modifier.fillMaxWidth().wrapContentHeight(align = Alignment.Top, unbounded = true)
                    .graphicsLayer {
                        // Only the list moves. The app header and any anchored banner stay put.
                        val scroll = sin(PI * progress).toFloat()
                        translationY = -112.dp.toPx() * scroll * scroll
                    }.padding(horizontal = FeedInset, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(space = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(id = R.string.gallery_hikes),
                    style = MaterialTheme.typography.titleLarge,
                )
                Hike(scene = TrailScene.Lake, name = R.string.gallery_ridge, detail = R.string.gallery_ridge_detail)
                when (placement?.format) {
                    GalleryFormat.Banner -> GalleryBannerAd(variant = placement)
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
                Hike(scene = TrailScene.Sunset, name = R.string.gallery_peak, detail = R.string.gallery_peak_detail)
                Hike(scene = TrailScene.Ridge, name = R.string.gallery_falls, detail = R.string.gallery_falls_detail)
                Hike(scene = TrailScene.Forest, name = R.string.gallery_woods, detail = R.string.gallery_woods_detail)
            }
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
        TrailArt(modifier = Modifier.size(84.dp, 72.dp).clip(MaterialTheme.shapes.medium), scene = scene)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(name), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(detail),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Icon(
            modifier = Modifier.size(22.dp), imageVector = Icons.Outlined.BookmarkBorder,
            contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        color = if (full) Roam.ink else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (full) Roam.paper else MaterialTheme.colorScheme.onSurface,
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
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Icon(modifier = Modifier.size(20.dp), imageVector = Icons.Outlined.Info, contentDescription = null)
            }
            if (!small) {
                Box(
                    modifier = Modifier.fillMaxWidth().then(if (full) Modifier.weight(1f) else Modifier.height(175.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    RoamMap(
                        modifier = Modifier.fillMaxSize(),
                        progress = progress.takeIf { playing && (video || full) },
                    )
                    if (video && !playing) {
                        Icon(
                            modifier = Modifier.background(Roam.paper, CircleShape)
                                .padding(8.dp).size(28.dp),
                            imageVector = Icons.Default.PlayArrow,
                            tint = Roam.ink, contentDescription = null,
                        )
                    }
                }
            }
            if (full) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(all = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(id = R.string.gallery_headline),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(id = R.string.gallery_tagline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Roam.caption,
                    )
                    InstallLabel(modifier = Modifier.padding(top = 10.dp).fillMaxWidth(fraction = .7f), full = true)
                }
            } else {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
                ) {
                    if (small) RoamMap(modifier = Modifier.size(64.dp).clip(MaterialTheme.shapes.medium))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.gallery_headline),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.gallery_tagline),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    InstallLabel()
                }
            }
        }
    }
}

@Composable
private fun AdLabel(modifier: Modifier = Modifier) {
    Text(
        modifier = modifier.background(Roam.lime, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        text = stringResource(R.string.gallery_ad_label),
        color = Roam.ink,
        style = MaterialTheme.typography.labelMedium,
    )
}

// Painted as part of the creative. It has no click action, URL or accessibility focus.
@Composable
private fun InstallLabel(modifier: Modifier = Modifier, full: Boolean = false) {
    Text(
        modifier = modifier.background(if (full) Roam.lime else MaterialTheme.colorScheme.primary, CircleShape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        text = stringResource(id = R.string.gallery_install_cta),
        color = if (full) Roam.ink else MaterialTheme.colorScheme.onPrimary,
        textAlign = TextAlign.Center,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
internal fun TrailIntro(appOpen: Boolean) {
    TrailMessage(
        scene = if (appOpen) TrailScene.Forest else TrailScene.Lake,
        title = if (appOpen) R.string.gallery_launch else R.string.gallery_hike_complete,
        detail = if (appOpen) R.string.gallery_loading else R.string.gallery_next,
        showHeader = !appOpen,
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
private fun TrailMessage(
    scene: TrailScene,
    @StringRes title: Int,
    @StringRes detail: Int,
    showHeader: Boolean = true,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (showHeader) TrailHeader()
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(space = 12.dp, alignment = Alignment.CenterVertically),
        ) {
            TrailArt(modifier = Modifier.size(216.dp, 160.dp).clip(MaterialTheme.shapes.extraLarge), scene = scene)
            Text(
                text = stringResource(title), style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(detail), style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
