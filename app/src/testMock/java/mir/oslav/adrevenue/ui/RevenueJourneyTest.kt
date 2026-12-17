package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.MockAdMobBackend
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class RevenueJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val controls get() = EntryPointAccessors.fromApplication(
        compose.activity.application, MockEntryPoint::class.java,
    )

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(timeoutMillis = 15_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun awaitHome() {
        until { compose.onAllNodesWithText("Trail Notes").fetchSemanticsNodes().isNotEmpty() }
        val home = compose.runOnIdle { ViewModelProvider(compose.activity)[HomeViewModel::class.java] }
        until { !home.uiState.value.isRefreshing && home.uiState.value.refreshedAtEpochMillis != null }
        compose.onNodeWithText("Sign in with Google").assertDoesNotExist()
    }

    @Test
    fun freshAndSavedSessionCanExploreAnAppWithoutCredentials() {
        awaitHome()
        val entry = controls
        compose.onNodeWithText("Trail Notes").assertIsDisplayed().performClick()
        val stats = compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
        until { stats.uiState.value.report != null && !stats.uiState.value.isLoading }
        check(stats.uiState.value.appId == "ca-app-pub-mock~1")
        entry.scenario().nowMillis += 60_000L
        compose.onNodeWithContentDescription("Refresh statistics").assertIsEnabled().performClick()
        until {
            !stats.uiState.value.isLoading && stats.uiState.value.refreshedAtEpochMillis == entry.scenario().now()
        }
        compose.onNodeWithContentDescription("Back").performClick()
        awaitHome()
        val saved = runBlocking { entry.cache().read() }
        check(saved.statisticsReports.isNotEmpty())
        check(saved.selectedAccountName == "accounts/pub-mock")
        entry.scenario().setOnline(false)
        val coldRepository = AdMobRepository(
            backend = MockAdMobBackend(entry.scenario()),
            cache = entry.cache(),
            clock = entry.scenario(),
        )
        runBlocking { coldRepository.restore() }
        check(coldRepository.snapshot.value.statisticsReports == saved.statisticsReports)
        compose.activityRule.scenario.recreate()
        awaitHome()
        compose.onNodeWithText("Trail Notes").assertIsDisplayed()
    }
}
