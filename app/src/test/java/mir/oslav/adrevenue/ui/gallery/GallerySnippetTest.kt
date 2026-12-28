package mir.oslav.adrevenue.ui.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GallerySnippetTest {
    @Test
    fun examples_linkToTheMatchingSourceInTheSetupVersion() {
        val source = "$LIBRARY_URL/blob/$GALLERY_LIBRARY_VERSION/" +
            "example-app/src/main/kotlin/com/jet/admob/example/screens"
        val guides = "https://developers.google.com/admob/android/next-gen"
        GalleryFormat.Banner.variants.forEach { variant ->
            val screen = if (variant.fixedWidthDp == 0) "AdaptiveBannersScreen" else "BannersScreen"
            assertEquals(variant.name, "$source/$screen.kt", variant.exampleUrl)
        }
        assertEquals("$source/NativeAdsScreen.kt", GalleryVariant.NativeMedium.exampleUrl)
        assertEquals("$source/NativeAdFullScreenScreen.kt", GalleryVariant.NativeFullScreen.exampleUrl)
        assertEquals("$source/InterstitialAdScreen.kt", GalleryVariant.Interstitial.exampleUrl)
        assertEquals("$source/RewardedScreen.kt", GalleryVariant.Rewarded.exampleUrl)
        assertEquals("$guides/rewarded-interstitial", GalleryVariant.RewardedInterstitial.exampleUrl)
        assertEquals("$guides/app-open", GalleryVariant.AppOpen.exampleUrl)
    }

    @Test
    fun directSdkExamples_guardPresentationAndCleanUpAfterDismissalOrCancellation() {
        val reward = GalleryVariant.RewardedInterstitial.composeSnippet()
        assertTrue(reward.contains("Skip"))
        assertTrue(reward.contains("onDismissRequest = { choice.complete(false) }"))
        assertTrue(Regex("""if \(watch\)\s*\{\s*ad\.show""").containsMatchIn(reward))

        val launch = GalleryVariant.AppOpen.composeSnippet()
        val beforeShow = launch.substringAfter("AppOpenAd.load").substringBefore("ad.show(activity)", "")
        assertTrue(beforeShow.contains("if (stillLoading"))
        listOf(reward, launch).forEach { code ->
            assertTrue(code.contains("onAdFailedToShowFullScreenContent"))
            assertTrue(code.contains("onAdDismissedFullScreenContent"))
            assertTrue(code.substringAfter("finally", "").contains("ad.destroy()"))
        }
    }
}
