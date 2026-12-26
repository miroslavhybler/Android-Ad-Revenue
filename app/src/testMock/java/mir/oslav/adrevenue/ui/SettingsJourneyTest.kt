package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.di.MockEntryPoint
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class SettingsJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val controls by lazy {
        EntryPointAccessors.fromApplication(compose.activity.application, MockEntryPoint::class.java)
    }

    private fun saved() = runBlocking { controls.cache().read() }
    private fun tag(name: String) = compose.onNodeWithTag(name)

    private fun await(matcher: SemanticsMatcher) {
        compose.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun openSettings() {
        compose.onNodeWithText("Settings").performClick()
        await(hasTestTag("settings-list"))
    }

    private fun setting(name: String) = tag(name).also {
        tag("settings-list").performScrollToNode(hasTestTag(name))
        it.assertIsDisplayed()
    }

    @Test
    fun modeAndDynamicColorsSurviveRecreationAndANewActivity() {
        await(hasTestTag("home-amount"))
        tag("home-info").performClick()
        compose.onNodeWithText(
            "Estimated earnings from the AdMob Network. Revenue from third-party mediation sources is not included.",
        ).assertIsDisplayed()
        compose.onNode(hasText("Settings") and hasAnyAncestor(isDialog())).performClick()
        await(hasTestTag("settings-list"))
        setting("mode-System").assertIsSelected()
        setting("mode-Light").performClick()
        await(hasTestTag("mode-Light") and isSelected())
        tag("mode-System").assertIsNotSelected()
        setting("mode-Dark").performClick()
        await(hasTestTag("mode-Dark") and isSelected())
        setting("settings-dynamic-colors").assertIsOff().performClick()
        await(hasTestTag("settings-dynamic-colors") and isOn())

        compose.activityRule.scenario.recreate()
        await(hasTestTag("settings-list"))
        setting("mode-Dark").assertIsSelected()
        setting("settings-dynamic-colors").assertIsOn()

        // A new activity creates fresh ViewModels and reads the saved choices.
        compose.activityRule.scenario.close()
        ActivityScenario.launch(MainActivity::class.java).use {
            await(hasTestTag("home-amount"))
            openSettings()
            setting("mode-Dark").assertIsSelected()
            setting("settings-dynamic-colors").assertIsOn().performClick()
            await(hasTestTag("settings-dynamic-colors") and isOff())
            setting("mode-System").performClick()
            await(hasTestTag("mode-System") and isSelected())
        }
    }

    @Test
    fun disablingCacheKeepsTheSessionButOfflineRelaunchNeedsFreshReports() {
        await(hasTestTag("home-amount"))
        val initial = saved()
        check(initial.homeReports.isNotEmpty() && initial.statisticsReports.isNotEmpty())
        openSettings()
        val cache = "settings-local-cache"
        setting(cache).assertIsOn().performClick()
        tag("settings-cancel-cache-off").performClick()
        tag(cache).assertIsOn()
        check(saved() == initial)

        tag(cache).performClick()
        tag("settings-confirm-cache-off").performClick()
        await(hasTestTag(cache) and isOff())
        val cleared = saved()
        check(cleared.signedInUser == initial.signedInUser && cleared.selectedAccount == initial.selectedAccount)
        check(cleared.homeReports.isEmpty() && cleared.statisticsReports.isEmpty() && cleared.apps.isEmpty())
        val scenario = controls.scenario()
        scenario.setOnline(false)
        compose.onNodeWithText("Home").performClick()
        await(hasTestTag("home-refresh") and isNotEnabled())
        tag("home-amount").assertIsDisplayed().assertTextContains("$8.34")
        tag("home-freshness").assertTextContains("Updated", substring = true)

        compose.activityRule.scenario.close()
        // A new activity shares the in-memory repository. Simulate a cold start from disk.
        runBlocking { controls.repository().restore() }
        ActivityScenario.launch(MainActivity::class.java).use {
            await(hasTestTag("home-refresh") and isNotEnabled())
            tag("home-refresh").assertIsNotEnabled()
            tag("home-amount").assertDoesNotExist()
            tag("auth-sign-in").assertDoesNotExist()

            scenario.setOnline(true)
            await(hasTestTag("home-amount") and hasText("$8.34"))
            tag("home-amount").assertIsDisplayed()
            check(saved() == cleared)
            scenario.setOnline(false)
            await(hasTestTag("home-refresh") and isNotEnabled())
            openSettings()
            setting(cache).assertIsOff().performClick()
            await(hasTestTag(cache) and isOn())
            check(saved().homeReports.any { it.totalMicros == 8_340_000L })
            scenario.setOnline(true)
            compose.onNodeWithText("Home").performClick()
            await(hasTestTag("home-refresh") and isEnabled())
            tag("home-period").performClick()
            tag("home-period-Yesterday").performClick()
            await(hasTestTag("home-amount") and hasText("$11.84"))
            check(saved().homeReports.any { it.totalMicros == 11_840_000L })
        }
    }
}
