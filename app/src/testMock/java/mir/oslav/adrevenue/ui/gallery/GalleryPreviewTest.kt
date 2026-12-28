package mir.oslav.adrevenue.ui.gallery

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.AdRevenueTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w390dp-h760dp-mdpi")
class GalleryPreviewTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "en-rUS-w592dp-h360dp-land-night-mdpi")
    fun wideWindow_keepsTheControlsVisibleAndTheIllustrationNonInteractive() {
        open(GalleryFormat.Native)
        assertDisplayRatio(0.5f)
        assertDemoIsIllustration(R.string.gallery_medium, R.string.gallery_demo)
        label(R.string.gallery_play).assertIsDisplayed()
        label(R.string.gallery_fullscreen).performClick()
        label(R.string.gallery_native_full_status).assertIsDisplayed()
        label(R.string.gallery_play).assertIsDisplayed()
        label(R.string.gallery_code).performClick()
        compose.onNodeWithText("NativeAdFormat.FullScreen", substring = true).assertExists()
    }

    @Test
    fun native_switchingToCodeDuringPlaybackKeepsThePlacementAndCancelsTheDemo() {
        open(GalleryFormat.Native)
        label(R.string.gallery_medium).assertIsSelected()
        label(R.string.gallery_video).performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        label(R.string.gallery_play).performClick()
        compose.mainClock.advanceTimeBy(600)
        label(R.string.gallery_video_status).assertIsDisplayed()
        label(R.string.gallery_code).performClick()
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText(".NATIVE_VIDEO", substring = true).assertExists()
        label(R.string.gallery_small).performClick()
        compose.onNodeWithText("NativeAdFormat.Small", substring = true).assertExists()
        label(R.string.gallery_preview).performClick()
        label(R.string.gallery_small).assertIsSelected()
        label(R.string.gallery_play).assertIsDisplayed()
    }

    @Test
    fun interstitial_canBeStoppedBeforeTheAdOrClosedAfterItStarts() {
        open(GalleryFormat.Interstitial)
        label(R.string.gallery_app_status).assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        label(R.string.gallery_play).performClick()
        compose.mainClock.advanceTimeBy(500)
        label(R.string.gallery_stop).performClick()
        compose.mainClock.advanceTimeBy(2_000)
        label(R.string.gallery_stopped).assertIsDisplayed()
        label(R.string.gallery_replay).performClick()
        compose.mainClock.advanceTimeBy(2_000)
        label(R.string.gallery_full_status).assertIsDisplayed()
        label(R.string.gallery_app_status).assertDoesNotExist()
        assertDemoIsIllustration(R.string.gallery_interstitial, R.string.gallery_full_status)
        label(R.string.gallery_close).performClick()
        compose.mainClock.autoAdvance = true
        label(R.string.gallery_closed).assertIsDisplayed()
    }

    @Test
    fun skyscraperUsesATabletAndSwitchingBackRestoresThePhone() {
        open(GalleryFormat.Banner)
        assertDisplayRatio(0.5f)
        label(R.string.gallery_standard).performClick()
        label(R.string.gallery_skyscraper).performScrollTo().performClick()
        label(R.string.gallery_tablet).assertIsDisplayed()
        assertDisplayRatio(4f / 3f)
        label(R.string.gallery_skyscraper).performClick()
        label(R.string.gallery_anchored).performScrollTo().performClick()
        assertDisplayRatio(0.5f)
        label(R.string.gallery_pinned).assertIsDisplayed()
    }

    @Test
    fun fullBannerAndLeaderboardUseTheSameTabletScale() {
        open(GalleryFormat.Banner)
        label(R.string.gallery_standard).performClick()
        label(R.string.gallery_full_banner).performScrollTo().performClick()
        assertDisplayRatio(4f / 3f)
        val banner = compose.onNodeWithTag("gallery-banner", useUnmergedTree = true)
        val full = banner.assertIsDisplayed().fetchSemanticsNode().size

        label(R.string.gallery_full_banner).performClick()
        label(R.string.gallery_leaderboard).performScrollTo().performClick()
        assertDisplayRatio(4f / 3f)
        val leaderboard = banner.assertIsDisplayed().fetchSemanticsNode().size
        assertEquals(full.width * 728f / 468f, leaderboard.width.toFloat(), 1.5f)
        assertEquals(full.height * 90f / 60f, leaderboard.height.toFloat(), 1.5f)
    }

    @Test
    fun banners_demonstratePinnedAndScrollingPlacements() {
        open(GalleryFormat.Banner)
        compose.mainClock.autoAdvance = false
        label(R.string.gallery_play).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        label(R.string.gallery_anchored_status).assertIsDisplayed()
        assertDemoIsIllustration(R.string.gallery_standard, R.string.gallery_anchored_status)
        label(R.string.gallery_stop).performClick()
        compose.mainClock.autoAdvance = true
        label(R.string.gallery_stopped).assertIsDisplayed()
        label(R.string.gallery_standard).performClick()
        label(R.string.gallery_inline).performScrollTo().performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        label(R.string.gallery_play).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        label(R.string.gallery_feed_status).assertIsDisplayed()
        compose.mainClock.autoAdvance = true
        label(R.string.gallery_ended).assertIsDisplayed()
    }

    @Test
    fun rewarded_skippingOrClosingEarlyDoesNotGrantTheGuideAndReplayCanComplete() {
        open(GalleryFormat.Rewarded)
        label(R.string.gallery_play).performClick()
        label(R.string.gallery_skip).performScrollTo().performClick()
        label(R.string.gallery_skipped).assertIsDisplayed()
        label(R.string.gallery_replay).performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        label(R.string.gallery_watch).performClick()
        compose.mainClock.advanceTimeBy(900)
        label(R.string.gallery_reward_status).assertIsDisplayed()
        label(R.string.gallery_close).performClick()
        compose.mainClock.advanceTimeBy(5_000)
        label(R.string.gallery_skipped).assertIsDisplayed()
        label(R.string.gallery_earned).assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        label(R.string.gallery_replay).performClick()
        label(R.string.gallery_watch).performClick()
        label(R.string.gallery_earned).assertIsDisplayed()
    }

    @Test
    fun rewardedInterstitial_showsTheBreakThenWaitsForAnExplicitChoice() {
        open(GalleryFormat.RewardedInterstitial)
        compose.mainClock.autoAdvance = false
        label(R.string.gallery_play).performClick()
        compose.mainClock.advanceTimeBy(500)
        label(R.string.gallery_intro_status).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(10_000)
        label(R.string.gallery_watch).assertIsDisplayed()
        label(R.string.gallery_skip).performClick()
        compose.mainClock.autoAdvance = true
        label(R.string.gallery_skipped).assertIsDisplayed()
    }

    @Test
    fun appOpen_onlyPlaysOnRequestAndReturnsToTheExampleApp() {
        open(GalleryFormat.AppOpen)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(8_000)
        label(R.string.gallery_play).performClick()
        compose.mainClock.advanceTimeBy(500)
        label(R.string.gallery_loading).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(2_000)
        label(R.string.gallery_open_status).assertIsDisplayed()
        label(R.string.gallery_close).performClick()
        compose.mainClock.autoAdvance = true
        label(R.string.gallery_replay).assertIsDisplayed()
        label(R.string.gallery_closed).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-mdpi")
    fun narrowWindow_showsWideBannerAndStillOffersAdaptiveAlternative() {
        open(GalleryFormat.Banner)
        label(R.string.gallery_standard).performClick()
        label(R.string.gallery_leaderboard).performScrollTo().performClick()
        label(R.string.gallery_play).performScrollTo().assertIsDisplayed()
        label(R.string.gallery_use_adaptive).performScrollTo().performClick()
        label(R.string.gallery_anchored).assertIsDisplayed()
        label(R.string.gallery_code).performClick()
        compose.onNodeWithText("getCurrentOrientationAnchored", substring = true).assertExists()
    }

    private fun assertDisplayRatio(expected: Float) {
        val screen = compose.onNodeWithTag("gallery-display", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().size
        assertEquals(expected, screen.width.toFloat() / screen.height, 0.02f)
    }

    private fun assertDemoIsIllustration(@StringRes placement: Int, @StringRes status: Int) {
        val activity = compose.activity
        val description = activity.getString(
            R.string.gallery_sample_description, activity.getString(placement), activity.getString(status),
        )
        compose.onNodeWithContentDescription(description).assertIsDisplayed().assertHasNoClickAction()
        label(R.string.gallery_install_cta).assertDoesNotExist()
        label(R.string.gallery_shoe_shop).assertDoesNotExist()
        label(R.string.gallery_pulse_install).assertDoesNotExist()
    }

    private fun open(format: GalleryFormat) {
        compose.setContent {
            AdRevenueTheme {
                GalleryExampleScreen(format = format, onBack = {})
            }
        }
    }

    private fun label(@StringRes id: Int) = compose.onNodeWithText(text = compose.activity.getString(id))
}
