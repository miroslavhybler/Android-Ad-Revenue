package mir.oslav.adrevenue

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.HomePeriod
import mir.oslav.adrevenue.ui.home.HomePaneImpl
import mir.oslav.adrevenue.ui.home.HomeUiState
import org.junit.Rule
import org.junit.Test

class HomeJourneyTest {
    @get:Rule val compose = createComposeRule()

    @Test fun delayedTodayStaysSelectedUntilUserChoosesCompletedDays() {
        val now = System.currentTimeMillis()
        val snapshot = CachedAdMobSnapshot(report = MockAdMobFixtures.report(
            endDateEpochMillis = now, scenario = MockAdMobFixtures.Scenario.Delayed,
        ))
        compose.setContent {
            var period by remember { mutableStateOf(HomePeriod.Today) }
            MaterialTheme {
                HomePaneImpl(HomeUiState(snapshot = snapshot, now = now, period = period),
                    {}, {}, { period = it })
            }
        }
        compose.onNodeWithText("Today").assertIsSelected()
        compose.onNodeWithText("Some dates are missing", substring = true).assertExists()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Compare completed days"))
        compose.onNodeWithText("Compare completed days").performScrollTo().performClick()
        compose.onNodeWithText("7 full days").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Some dates are missing", substring = true).assertDoesNotExist()
    }
}
