@file:OptIn(JetAdMobAlpha::class)

package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.jet.admob.AdMobAdListener
import com.jet.admob.AdMobAdsUtil.TestIds
import com.jet.admob.AdMobBanner
import com.jet.admob.AdMobBannerState
import com.jet.admob.AdMobNative
import com.jet.admob.AdMobNativeAdState
import com.jet.admob.AdPresentationState
import com.jet.admob.AdStatus
import com.jet.admob.NativeAdFormat
import com.jet.admob.annotations.JetAdMobAlpha
import com.jet.admob.rememberAdMobBannerState
import com.jet.admob.rememberAdMobInterstitialAdState
import com.jet.admob.rememberAdMobNativeAdState
import com.jet.admob.rememberAdMobRewardedAdState
import mir.oslav.adrevenue.R

/** The caller keys this subtree by request. Jet disposes its ad states when the request ends. */
@Composable
internal fun JetTestAd(
    modifier: Modifier = Modifier,
    variant: GalleryVariant,
    widthDp: Int,
    onStatus: (PreviewStatus) -> Unit,
    onReward: () -> Unit,
) {
    val status by rememberUpdatedState(newValue = onStatus)
    val reward by rememberUpdatedState(newValue = onReward)
    val attempt = remember {
        JetAttempt(
            fullScreenNative = variant == GalleryVariant.NativeFullScreen,
            onStatus = { status(it) },
            onReward = { reward() },
        )
    }
    DisposableEffect(key1 = attempt) {
        onDispose { attempt.dispose() }
    }
    when (variant.format) {
        GalleryFormat.Banner -> TestBanner(
            modifier = modifier,
            variant = variant,
            widthDp = widthDp,
            listener = attempt,
        )
        GalleryFormat.Native -> TestNative(modifier = modifier, variant = variant, attempt = attempt)
        GalleryFormat.Interstitial -> TestInterstitial(attempt = attempt)
        GalleryFormat.Rewarded -> TestRewarded(attempt = attempt)
        GalleryFormat.RewardedInterstitial, GalleryFormat.AppOpen -> Unit
    }
}

/** Jet dispatches listener and reward callbacks on the main thread. */
private class JetAttempt(
    private val fullScreenNative: Boolean,
    private val onStatus: (PreviewStatus) -> Unit,
    private val onReward: () -> Unit,
) : AdMobAdListener() {
    var status by mutableStateOf<PreviewStatus>(value = PreviewStatus.Loading)
        private set
    private var active = true
    private var rewarded = false

    fun dispose() {
        active = false
    }

    private fun publish(next: PreviewStatus) {
        if (!active) return
        status = next
        onStatus(next)
    }

    fun finish(result: PreviewStatus) {
        publish(next = result)
        dispose()
    }

    override fun onAdFailedToLoad(adError: LoadAdError) {
        finish(result = PreviewStatus.LoadFailed(error = adError))
    }

    override fun onAdLoaded() {
        if (fullScreenNative) ready { true } else publish(next = PreviewStatus.Rendered)
    }

    fun ready(show: () -> Boolean) {
        publish(next = PreviewStatus.Ready {
            if (active && status is PreviewStatus.Ready) {
                publish(next = PreviewStatus.Showing)
                val started = try {
                    show()
                } catch (_: RuntimeException) {
                    false
                }
                if (!started) finish(result = PreviewStatus.ShowFailed)
            }
        })
    }

    fun reward() {
        if (active && status == PreviewStatus.Showing && !rewarded) {
            rewarded = true
            onReward()
        }
    }
}

@Composable
private fun TestBanner(
    modifier: Modifier = Modifier,
    variant: GalleryVariant,
    widthDp: Int,
    listener: AdMobAdListener,
) {
    val context = LocalContext.current
    val size = remember(context, variant, widthDp) {
        when (variant) {
            GalleryVariant.Banner -> AdMobBannerState.BANNER
            GalleryVariant.LargeBanner -> AdMobBannerState.LARGE_BANNER
            GalleryVariant.MediumRectangle -> AdMobBannerState.MEDIUM_RECTANGLE
            GalleryVariant.FullBanner -> AdMobBannerState.FULL_BANNER
            GalleryVariant.Leaderboard -> AdMobBannerState.LEADERBOARD
            GalleryVariant.WideSkyscraper -> AdMobBannerState.WIDE_SKYSCRAPER
            GalleryVariant.Anchored -> AdMobBannerState.getCurrentOrientationAnchoredAdaptiveBannerAdSize(
                context = context, width = widthDp,
            )
            GalleryVariant.LargeAnchored -> AdMobBannerState.getLargeAnchoredAdaptiveBannerAdSize(
                context = context, width = widthDp,
            )
            GalleryVariant.Inline -> AdMobBannerState.getInlineAdaptiveBannerAdSize(
                width = widthDp, maxHeight = 128,
            )
            else -> error("Expected a banner variant")
        }
    }
    val fixed = variant.fixedWidthDp > 0 && variant != GalleryVariant.WideSkyscraper
    val state = rememberAdMobBannerState(
        adUnitId = if (fixed) TestIds.FIXED_SIZE_BANNER else TestIds.ADAPTIVE_BANNER,
        adSize = size,
        adListener = listener,
    )
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AdMobBanner(state = state, preOccupySpace = variant.fixedWidthDp > 0)
    }
}

@Composable
private fun TestNative(
    modifier: Modifier = Modifier,
    variant: GalleryVariant,
    attempt: JetAttempt,
) {
    val state = rememberAdMobNativeAdState(
        adUnitId = if (variant == GalleryVariant.NativeVideo) TestIds.NATIVE_VIDEO else TestIds.NATIVE,
        adListener = attempt,
    )
    when (attempt.status) {
        PreviewStatus.Rendered -> Column(modifier = modifier) {
            NativeLabel()
            AdMobNative(
                state = state,
                adFormat = if (variant == GalleryVariant.NativeSmall) NativeAdFormat.Small else NativeAdFormat.Medium,
                contentPadding = PaddingValues(top = 20.dp, bottom = 8.dp),
            )
        }
        PreviewStatus.Showing -> NativeDialog(state = state) {
            attempt.finish(result = PreviewStatus.Dismissed)
        }
        else -> Unit
    }
}

@Composable
private fun NativeLabel(modifier: Modifier = Modifier) {
    Text(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        text = stringResource(id = R.string.gallery_ad_label),
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun NativeDialog(state: AdMobNativeAdState, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.safeDrawingPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NativeLabel(modifier = Modifier.weight(weight = 1f))
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(id = R.string.gallery_close_native),
                        )
                    }
                }
                // Jet pins the CTA below a 16:9 media view. Reserve space for both in short windows.
                BoxWithConstraints(
                    modifier = Modifier.weight(weight = 1f).fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val width = minOf(maxWidth, 480.dp)
                    val contentHeight = 160.dp + 160.dp * LocalDensity.current.fontScale
                    val height = maxOf(maxHeight, width * (9f / 16f) + contentHeight)
                    Box(modifier = Modifier.widthIn(max = width).verticalScroll(state = rememberScrollState())) {
                        AdMobNative(
                            modifier = Modifier.height(height = height),
                            state = state,
                            adFormat = NativeAdFormat.FullScreen,
                            contentPadding = PaddingValues(all = 0.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TestInterstitial(attempt: JetAttempt) {
    val state = rememberAdMobInterstitialAdState(adUnitId = TestIds.INTERSTITIAL, isAutoloading = false)
    LaunchedEffect(key1 = state) {
        try {
            state.loadAd()
        } catch (_: RuntimeException) {
            attempt.finish(result = PreviewStatus.LoadFailed())
        }
    }
    LaunchedEffect(key1 = state.isAdLoaded, key2 = state.adError, key3 = state.presentationState) {
        when {
            state.adError != null -> attempt.finish(result = PreviewStatus.LoadFailed(error = state.adError))
            state.isAdLoaded -> attempt.ready {
                state.show()
                // Jet consumes the ad synchronously only when it finds an Activity.
                !state.isAdLoaded
            }
            state.presentationState is AdPresentationState.Dismissed -> attempt.finish(result = PreviewStatus.Dismissed)
            state.presentationState is AdPresentationState.FailedToShow -> attempt.finish(result = PreviewStatus.ShowFailed)
        }
    }
}

@Composable
private fun TestRewarded(attempt: JetAttempt) {
    val context = LocalContext.current
    val state = rememberAdMobRewardedAdState(
        adUnitId = TestIds.REWARDED_ADS,
        onUserEarnedReward = attempt::reward,
    )
    LaunchedEffect(key1 = state) {
        // Jet alpha02 starts another load on dismissal. Observe the transition even while paused.
        var shown = false
        state.adStatus.collect { status ->
            when {
                status == AdStatus.Shown -> shown = true
                shown -> attempt.finish(result = PreviewStatus.Dismissed)
                status == AdStatus.Failed -> attempt.finish(
                    result = if (attempt.status == PreviewStatus.Showing) PreviewStatus.ShowFailed
                    else PreviewStatus.LoadFailed(),
                )
                attempt.status == PreviewStatus.Showing -> attempt.finish(result = PreviewStatus.Dismissed)
                status == AdStatus.Loaded -> attempt.ready { state.show(context = context) }
            }
        }
    }
}
