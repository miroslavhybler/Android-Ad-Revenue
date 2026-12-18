package mir.oslav.adrevenue.ui.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryCatalogTest {
    @Test
    fun gallery_groupsVariantsUnderTheirFormatWithTheDefaultFirst() {
        val expected = mapOf(
            GalleryFormat.Banner to listOf(
                GalleryVariant.Banner,
                GalleryVariant.LargeBanner,
                GalleryVariant.MediumRectangle,
                GalleryVariant.FullBanner,
                GalleryVariant.Leaderboard,
                GalleryVariant.WideSkyscraper,
                GalleryVariant.Anchored,
                GalleryVariant.LargeAnchored,
                GalleryVariant.Inline,
            ),
            GalleryFormat.Native to listOf(
                GalleryVariant.NativeSmall,
                GalleryVariant.NativeMedium,
                GalleryVariant.NativeFullScreen,
                GalleryVariant.NativeVideo,
            ),
            GalleryFormat.Interstitial to listOf(GalleryVariant.Interstitial),
            GalleryFormat.Rewarded to listOf(GalleryVariant.Rewarded),
            GalleryFormat.RewardedInterstitial to listOf(GalleryVariant.RewardedInterstitial),
            GalleryFormat.AppOpen to listOf(GalleryVariant.AppOpen),
        )
        assertEquals(expected, GalleryFormat.entries.associateWith { it.variants })
    }

    @Test
    fun fixedBanners_matchTheirRequiredWidthAndTestUnit() {
        fun GalleryVariant.checkSize(widthDp: Int, size: String, unit: String = "FIXED_SIZE_BANNER") {
            assertEquals(name, widthDp, fixedWidthDp)
            assertSnippet(unit = unit, api = "AdMobBannerState.$size")
        }

        GalleryVariant.Banner.checkSize(widthDp = 320, size = "BANNER")
        GalleryVariant.LargeBanner.checkSize(widthDp = 320, size = "LARGE_BANNER")
        GalleryVariant.MediumRectangle.checkSize(widthDp = 300, size = "MEDIUM_RECTANGLE")
        GalleryVariant.FullBanner.checkSize(widthDp = 468, size = "FULL_BANNER")
        GalleryVariant.Leaderboard.checkSize(widthDp = 728, size = "LEADERBOARD")
        GalleryVariant.WideSkyscraper.checkSize(
            widthDp = 160,
            size = "WIDE_SKYSCRAPER",
            unit = "ADAPTIVE_BANNER",
        )
    }

    @Test
    fun adaptiveBanners_takeTheirWidthFromTheAvailableSpace() {
        val methods = mapOf(
            GalleryVariant.Anchored to "getCurrentOrientationAnchoredAdaptiveBannerAdSize",
            GalleryVariant.LargeAnchored to "getLargeAnchoredAdaptiveBannerAdSize",
            GalleryVariant.Inline to "getInlineAdaptiveBannerAdSize",
        )
        methods.forEach { (variant, method) ->
            assertEquals(variant.name, 0, variant.fixedWidthDp)
            variant.assertSnippet(unit = "ADAPTIVE_BANNER", api = "AdMobBannerState.$method")
            assertTrue(variant.name, variant.composeSnippet().contains("maxWidth.value.toInt()"))
        }
    }

    @Test
    fun nativeSnippets_useTheSelectedLayoutAndVideoUnitOnlyForVideo() {
        GalleryVariant.NativeSmall.assertSnippet(unit = "NATIVE", api = "NativeAdFormat.Small")
        GalleryVariant.NativeMedium.assertSnippet(unit = "NATIVE", api = "NativeAdFormat.Medium")
        GalleryVariant.NativeFullScreen.assertSnippet(unit = "NATIVE", api = "NativeAdFormat.FullScreen")
        GalleryVariant.NativeVideo.assertSnippet(unit = "NATIVE_VIDEO", api = "NativeAdFormat.Medium")
    }

    @Test
    fun nativeFullScreenSnippet_keepsAttributionAndCloseOutsideTheScrollingAd() {
        val code = GalleryVariant.NativeFullScreen.composeSnippet().replace(Regex("""\s+"""), " ")
        val controls = code.substringBefore("AdMobNative(")
        val ad = code.substringAfter("AdMobNative(", missingDelimiterValue = "")
        listOf(
            "onClick = { showAd = true }",
            "if (showAd) Dialog(",
            "val close = { showAd = false }",
            "onDismissRequest = close",
            "safeDrawingPadding()",
            "\"Ad\"",
            "TextButton(onClick = close)",
            "\"Close ad\"",
        ).forEach { expected -> assertTrue(expected, controls.contains(expected)) }
        assertTrue(ad.contains(".verticalScroll("))
        assertTrue(ad.contains(".height(maxOf(maxHeight,"))
    }

    @Test
    fun fullScreenSnippets_distinguishJetFromDirectGoogleSdkCalls() {
        assertEquals(
            setOf(GalleryFormat.RewardedInterstitial, GalleryFormat.AppOpen),
            GalleryFormat.entries.filter { it.usesGoogleSdkDirectly }.toSet(),
        )
        GalleryVariant.Interstitial.assertSnippet(
            unit = "INTERSTITIAL",
            api = "rememberAdMobInterstitialAdState",
        )
        GalleryVariant.Rewarded.assertSnippet(unit = "REWARDED_ADS", api = "rememberAdMobRewardedAdState")
        GalleryVariant.RewardedInterstitial.assertSnippet(
            unit = "REWARDED_INTERSTITIAL",
            api = "RewardedInterstitialAd.load",
        )
        GalleryVariant.AppOpen.assertSnippet(unit = "APP_OPEN", api = "AppOpenAd.load")
    }

    private fun GalleryVariant.assertSnippet(unit: String, api: String) {
        val code = composeSnippet().replace(Regex("""\s+\."""), ".")
        val testId = Regex("""AdMobAdsUtil\.TestIds\.(\w+)""").find(code)
        assertEquals(name, unit, testId?.groupValues?.get(1))
        assertTrue("$name should use $api", code.contains(api))
    }
}
