package mir.oslav.adrevenue.ui.gallery

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.google.android.libraries.ads.mobile.sdk.appopen.AppOpenAd
import com.google.android.libraries.ads.mobile.sdk.appopen.AppOpenAdEventCallback
import com.google.android.libraries.ads.mobile.sdk.common.Ad
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.libraries.ads.mobile.sdk.rewardedinterstitial.RewardedInterstitialAdEventCallback
import com.jet.admob.AdMobAdsUtil.TestIds

/** Jet provides test IDs but no Compose state for these two formats. */
@Composable
internal fun SdkFullScreen(
    variant: GalleryVariant,
    onStatus: (PreviewStatus) -> Unit,
    onReward: () -> Unit,
) {
    val activity = LocalActivity.current
    val status by rememberUpdatedState(newValue = onStatus)
    val reward by rememberUpdatedState(newValue = onReward)

    DisposableEffect(key1 = variant, key2 = activity) {
        // SDK callbacks can arrive on worker threads, even after this attempt has ended.
        val main = Handler(Looper.getMainLooper())
        var disposed = false
        var current: Ad? = null
        var showing = false
        var rewarded = false

        fun finish(result: PreviewStatus) {
            val ad = current ?: return
            current = null
            ad.destroy()
            status(result)
        }

        val events = object : AppOpenAdEventCallback, RewardedInterstitialAdEventCallback {
            override fun onAdDismissedFullScreenContent() {
                main.post { finish(result = PreviewStatus.Dismissed) }
            }

            override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) {
                main.post { finish(result = PreviewStatus.ShowFailed) }
            }
        }

        fun show() {
            val ad = current ?: return
            if (showing) return
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                finish(result = PreviewStatus.ShowFailed)
                return
            }
            showing = true
            status(PreviewStatus.Showing)
            try {
                when (ad) {
                    is AppOpenAd -> {
                        ad.adEventCallback = events
                        ad.show(activity = activity)
                    }
                    is RewardedInterstitialAd -> {
                        ad.adEventCallback = events
                        ad.show(activity = activity) {
                            main.post {
                                if (current === ad && !rewarded) {
                                    rewarded = true
                                    reward()
                                }
                            }
                        }
                    }
                }
            } catch (_: RuntimeException) {
                finish(result = PreviewStatus.ShowFailed)
            }
        }

        fun <T : Ad> callback() = object : AdLoadCallback<T> {
            override fun onAdLoaded(ad: T) {
                main.post {
                    if (disposed) {
                        ad.destroy()
                    } else {
                        current = ad
                        status(PreviewStatus.Ready { main.post { show() } })
                    }
                }
            }

            override fun onAdFailedToLoad(adError: LoadAdError) {
                main.post {
                    if (!disposed) status(PreviewStatus.LoadFailed(error = adError))
                }
            }
        }

        status(PreviewStatus.Loading)
        try {
            when (variant) {
                GalleryVariant.AppOpen -> AppOpenAd.load(
                    adRequest = AdRequest.Builder(adUnitId = TestIds.APP_OPEN).build(),
                    adLoadCallback = callback(),
                )
                GalleryVariant.RewardedInterstitial -> RewardedInterstitialAd.load(
                    adRequest = AdRequest.Builder(adUnitId = TestIds.REWARDED_INTERSTITIAL).build(),
                    adLoadCallback = callback(),
                )
                else -> status(PreviewStatus.LoadFailed())
            }
        } catch (_: RuntimeException) {
            status(PreviewStatus.LoadFailed())
        }

        onDispose {
            disposed = true
            current?.destroy()
            current = null
        }
    }
}
