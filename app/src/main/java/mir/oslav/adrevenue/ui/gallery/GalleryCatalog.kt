package mir.oslav.adrevenue.ui.gallery

import androidx.annotation.Keep
import androidx.annotation.StringRes
import kotlinx.serialization.Serializable
import mir.oslav.adrevenue.R

@Keep
@Serializable
enum class GalleryFormat(@param:StringRes val title: Int, @param:StringRes val summary: Int) {
    Banner(R.string.gallery_banner, R.string.gallery_banner_summary),
    Native(R.string.gallery_native, R.string.gallery_native_summary),
    Interstitial(R.string.gallery_interstitial, R.string.gallery_interstitial_summary),
    Rewarded(R.string.gallery_rewarded, R.string.gallery_rewarded_summary),
    RewardedInterstitial(R.string.gallery_rewarded_interstitial, R.string.gallery_rewarded_interstitial_summary),
    AppOpen(R.string.gallery_app_open, R.string.gallery_app_open_summary),
}

internal enum class GalleryVariant(
    val format: GalleryFormat,
    @param:StringRes val title: Int,
    @param:StringRes val guidance: Int,
    val fixedWidthDp: Int = 0,
    val fixedHeightDp: Int = 0,
) {
    Banner(GalleryFormat.Banner, R.string.gallery_standard, R.string.gallery_standard_tip, 320, 50),
    LargeBanner(GalleryFormat.Banner, R.string.gallery_large, R.string.gallery_large_tip, 320, 100),
    MediumRectangle(GalleryFormat.Banner, R.string.gallery_rectangle, R.string.gallery_rectangle_tip, 300, 250),
    FullBanner(GalleryFormat.Banner, R.string.gallery_full_banner, R.string.gallery_full_banner_tip, 468, 60),
    Leaderboard(GalleryFormat.Banner, R.string.gallery_leaderboard, R.string.gallery_leaderboard_tip, 728, 90),
    WideSkyscraper(GalleryFormat.Banner, R.string.gallery_skyscraper, R.string.gallery_skyscraper_tip, 160, 600),
    Anchored(GalleryFormat.Banner, R.string.gallery_anchored, R.string.gallery_anchored_tip),
    LargeAnchored(GalleryFormat.Banner, R.string.gallery_large_anchored, R.string.gallery_large_anchored_tip),
    Inline(GalleryFormat.Banner, R.string.gallery_inline, R.string.gallery_inline_tip),
    NativeSmall(GalleryFormat.Native, R.string.gallery_small, R.string.gallery_small_tip),
    // The Medium template has a fixed 175 dp tall, 16:9 media view in alpha02.
    NativeMedium(GalleryFormat.Native, R.string.gallery_medium, R.string.gallery_medium_tip, 312),
    NativeVideo(GalleryFormat.Native, R.string.gallery_video, R.string.gallery_video_tip, 312),
    NativeFullScreen(GalleryFormat.Native, R.string.gallery_fullscreen, R.string.gallery_fullscreen_tip),
    Interstitial(GalleryFormat.Interstitial, R.string.gallery_interstitial, R.string.gallery_interstitial_tip),
    Rewarded(GalleryFormat.Rewarded, R.string.gallery_rewarded, R.string.gallery_rewarded_tip),
    RewardedInterstitial(
        GalleryFormat.RewardedInterstitial,
        R.string.gallery_rewarded_interstitial,
        R.string.gallery_rewarded_interstitial_tip,
    ),
    AppOpen(GalleryFormat.AppOpen, R.string.gallery_app_open, R.string.gallery_app_open_tip),
}

internal val GalleryFormat.variants: List<GalleryVariant>
    get() = GalleryVariant.entries.filter { it.format == this }

internal fun GalleryVariant.fitsWidth(widthDp: Int): Boolean = widthDp >= fixedWidthDp

internal val GalleryFormat.usesGoogleSdkDirectly: Boolean
    get() = this == GalleryFormat.AppOpen || this == GalleryFormat.RewardedInterstitial
