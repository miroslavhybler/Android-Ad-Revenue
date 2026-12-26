package mir.oslav.adrevenue.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.stats.formatStatisticsUpdatedAt
import mir.oslav.adrevenue.widget.OpenToday
import mir.oslav.adrevenue.widget.RevenueWidgetProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class WidgetHomeJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val entry by lazy {
        EntryPointAccessors.fromApplication(RuntimeEnvironment.getApplication(), MockEntryPoint::class.java)
    }
    private val scenario get() = entry.scenario()
    private fun tag(name: String) = compose.onNodeWithTag(name)

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun awaitHome(amount: String) = until {
        compose.onAllNodes(hasTestTag("home-refresh") and isEnabled()).fetchSemanticsNodes().isNotEmpty() &&
            compose.onAllNodes(hasTestTag("home-amount") and hasText(amount)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun refreshWidget(): Long {
        scenario.nowMillis += 60_000L
        // A downward correction also guards against simply choosing the larger total.
        scenario.zeroApp = true
        runBlocking { entry.repository().refreshWidget(entry.authClient()) }
        scenario.zeroApp = false
        return scenario.now()
    }

    private fun assertToday(amount: String, updatedAt: Long, olderAppsAt: Long? = null) {
        tag("home-period").assertTextContains("Today")
        tag("home-amount").assertIsDisplayed().assertTextContains(amount)
        tag("home-freshness").assertTextContains(
            formatStatisticsUpdatedAt(updatedAt, MockAdMobFixtures.account.reportingTimeZone),
            substring = true,
        )
        if (olderAppsAt == null) {
            tag("home-apps-freshness").assertDoesNotExist()
        } else {
            tag("home-apps-freshness").assertIsDisplayed().assertTextContains(
                formatStatisticsUpdatedAt(olderAppsAt, MockAdMobFixtures.account.reportingTimeZone),
                substring = true,
            )
        }
    }

    private fun assertWidgetThenFullRefresh(widgetTime: Long, appsTime: Long, openHome: () -> Unit) {
        scenario.nowMillis += 60_000L
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        scenario.beforeReport = {
            started.complete(Unit)
            release.await()
        }
        try {
            openHome()
            until { started.isCompleted }
            tag("home-refresh").assertIsNotEnabled()
            assertToday("$5.56", widgetTime, olderAppsAt = appsTime)
        } finally {
            scenario.beforeReport = null
            release.complete(Unit)
        }
        awaitHome("$8.34")
        assertToday("$8.34", scenario.now())
    }

    @Test
    fun placingAWidgetWhileHomeIsPausedHidesTheTipOnResume() {
        awaitHome("$8.34")
        val tip = compose.onNodeWithText("See today’s earnings with a home screen widget.")
        tip.assertIsDisplayed()
        val context = compose.activity.application
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        shadowOf(AppWidgetManager.getInstance(context))
            .bindAppWidgetId(1, ComponentName(context, RevenueWidgetProvider::class.java))
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        awaitHome("$8.34")
        tip.assertDoesNotExist()
        compose.onNodeWithContentDescription("Dismiss widget tip").assertDoesNotExist()
    }

    @Test
    fun dismissingTheTipLeavesAppsAvailableAndPersistsAcrossLaunches() {
        awaitHome("$8.34")
        val dismiss = compose.onNodeWithContentDescription("Dismiss widget tip")
        dismiss.assertIsDisplayed().performClick()
        until {
            compose.onAllNodes(hasText("See today’s earnings with a home screen widget."))
                .fetchSemanticsNodes().isEmpty()
        }
        tag("home-app-ca-app-pub-mock~1").assertIsDisplayed()
        compose.activityRule.scenario.close()
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitHome("$8.34")
            dismiss.assertDoesNotExist()
        }
    }

    @Test
    fun tappingWidgetShowsItsTotalWhileHomeRefreshesThenReplacesIt() {
        awaitHome("$8.34")
        val appsTime = scenario.now()
        tag("home-period").performClick()
        tag("home-period-Yesterday").performClick()
        awaitHome("$11.84")
        val widgetTime = refreshWidget()
        tag("home-amount").assertTextContains("$11.84")
        tag("home-apps-freshness").assertDoesNotExist()

        assertWidgetThenFullRefresh(widgetTime, appsTime) {
            compose.runOnIdle {
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(
                    compose.activity, Intent(compose.activity, MainActivity::class.java).setAction(OpenToday),
                )
            }
        }
    }

    @Test
    fun resumingTodayWithoutWidgetTapShowsTheWidgetTotalDuringRefresh() {
        awaitHome("$8.34")
        val appsTime = scenario.now()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        // Let Home's five-second subscription grace period expire before the widget writes.
        shadowOf(Looper.getMainLooper()).idleFor(6, TimeUnit.SECONDS)
        val widgetTime = refreshWidget()
        assertWidgetThenFullRefresh(widgetTime, appsTime) {
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        }
    }

    @Test
    fun widgetFinishingWithHomeVisibleTriggersRefreshAndSurvivesItsFailure() {
        awaitHome("$8.34")
        val appsTime = scenario.now()
        val widgetTime = compose.runOnIdle {
            // Return to the app before the widget finishes. Only the subsequent
            // foreground request should fail.
            refreshWidget().also { scenario.fail = true }
        }
        until {
            compose.onAllNodes(hasText("AdMob data could not be refreshed.")).fetchSemanticsNodes().isNotEmpty()
        }
        assertToday("$5.56", widgetTime, olderAppsAt = appsTime)
        scenario.fail = false
        tag("home-refresh").performClick()
        awaitHome("$8.34")
        assertToday("$8.34", scenario.now())
    }

    @Test
    fun widgetOnlyZeroDoesNotImplyTheAppsReportedZero() {
        awaitHome("$8.34")
        compose.activityRule.scenario.close()
        scenario.setOnline(false)
        val saved = runBlocking { entry.cache().read() }
        val widget = requireNotNull(saved.widgetReport)
        runBlocking {
            entry.cache().write(
                saved.copy(
                    homeReports = emptyList(),
                    statisticsReports = emptyList(),
                    widgetReport = widget.copy(
                        row = requireNotNull(widget.row).copy(estimatedEarningsMicros = 0),
                        dataDelayed = true,
                    ),
                ),
            )
            entry.repository().restore()
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            until { compose.onAllNodes(hasTestTag("home-amount")).fetchSemanticsNodes().isNotEmpty() }
            assertToday("$0.00", widget.refreshedAtEpochMillis)
            tag("home-freshness").assertTextContains("AdMob data delayed", substring = true)
            val appTag = "home-app-" + saved.apps.first().appId
            tag("home-list").performScrollToNode(hasTestTag(appTag))
            tag(appTag).assertTextContains("Unavailable")
        }
    }

    @Test
    fun offlineRelaunchShowsNewerWidgetTotalFromDisk() {
        awaitHome("$8.34")
        val appsTime = scenario.now()
        compose.activityRule.scenario.close()
        val widgetTime = refreshWidget()
        scenario.setOnline(false)
        runBlocking { entry.repository().restore() }
        ActivityScenario.launch(MainActivity::class.java).use {
            until { compose.onAllNodes(hasTestTag("home-amount")).fetchSemanticsNodes().isNotEmpty() }
            tag("home-refresh").assertIsNotEnabled()
            assertToday("$5.56", widgetTime, olderAppsAt = appsTime)
        }
    }
}
