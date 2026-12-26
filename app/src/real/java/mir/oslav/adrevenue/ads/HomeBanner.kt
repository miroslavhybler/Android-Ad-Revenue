package mir.oslav.adrevenue.ads

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.jet.admob.AdMobAdListener
import com.jet.admob.AdMobBanner
import com.jet.admob.AdMobBannerState
import com.jet.admob.annotations.JetAdMobAlpha
import com.jet.admob.rememberAdMobBannerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mir.oslav.adrevenue.BuildConfig

private val initialization = Mutex()

internal fun bannerMaxHeightDp(windowWidth: Int, windowHeight: Int): Int = when {
    minOf(windowWidth, windowHeight) >= 600 -> 90
    windowWidth > windowHeight -> 50
    else -> 60
}

// Keep ownership above the lazy item. Scrolling past the banner must not trigger another request.
@OptIn(JetAdMobAlpha::class)
@Composable
internal fun rememberHomeBanner(
    listState: LazyListState,
    horizontalPadding: Dp,
    interacting: Boolean,
): (@Composable () -> Unit)? {
    val density = LocalDensity.current
    val width by remember(listState, density, horizontalPadding) {
        derivedStateOf {
            with(density) {
                val pixels = listState.layoutInfo.viewportSize.width - 2 * horizontalPadding.roundToPx()
                pixels.toDp().value.toInt()
            }
        }
    }
    if (width < 320) return null
    val window = LocalWindowInfo.current.containerDpSize
    val height = bannerMaxHeightDp(window.width.value.toInt(), window.height.value.toInt())
    val app = LocalContext.current.applicationContext
    return key(width, height) {
        // Reserve the slot before loading. A resize cancels the pending request for the old width.
        val ready by produceState<Boolean?>(initialValue = null) {
            delay(250)
            value = withContext(Dispatchers.IO) {
                initialization.withLock {
                    if (!MobileAds.isInitialized) {
                        try {
                            MobileAds.initialize(app, InitializationConfig.Builder(BuildConfig.ADMOB_APP_ID).build())
                        } catch (_: RuntimeException) {
                            // A failed ad setup must never prevent access to reports.
                            return@withLock false
                        }
                    }
                    true
                }
            }
        }
        var failed by remember { mutableStateOf(false) }
        var reserved by remember { mutableStateOf(false) }
        val visible = if (interacting) reserved else !failed && ready != false
        SideEffect { reserved = visible }
        val listener = remember {
            object : AdMobAdListener() {
                override fun onAdFailedToLoad(adError: LoadAdError) {
                    failed = true
                }

                // A failed automatic refresh still leaves the previous creative on screen.
                override fun onAdFailedToRefresh(adError: LoadAdError) = Unit
            }
        }
        val state = if (visible && ready == true && !failed) {
            val size = remember { AdMobBannerState.getInlineAdaptiveBannerAdSize(width = width, maxHeight = height) }
            rememberAdMobBannerState(
                adUnitId = BuildConfig.ADMOB_HOME_BANNER_AD_UNIT_ID,
                adSize = size,
                adListener = listener,
            )
        } else null
        val content: @Composable () -> Unit = {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).height(height.dp).testTag("home-banner"),
                contentAlignment = Alignment.Center,
            ) {
                if (state != null) key(state) { AdMobBanner(state = state) }
            }
        }
        if (visible) content else null
    }
}
