package mir.oslav.adrevenue.ui

import android.app.PendingIntent
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.network.AdMobApiException
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.home.HomePeriod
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
class AccountJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val controls by lazy {
        EntryPointAccessors.fromApplication(compose.activity.application, MockEntryPoint::class.java)
    }
    private val scenario get() = controls.scenario()
    private val home by lazy {
        compose.runOnIdle { ViewModelProvider(compose.activity)[HomeViewModel::class.java] }
    }
    private val stats by lazy {
        compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
    }
    private val state get() = stats.uiState.value
    private fun saved() = runBlocking { controls.cache().read() }
    private fun tag(name: String) = compose.onNodeWithTag(name)
    private fun exists(name: String) = compose.onAllNodesWithTag(name).fetchSemanticsNodes().isNotEmpty()
    private fun enabled(name: String) = compose.onAllNodes(hasTestTag(name) and isEnabled())
        .fetchSemanticsNodes().isNotEmpty()

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun awaitHome() {
        until { exists("home-list") && home.uiState.value.run { hasReport && !isRefreshing } }
        tag("home-amount").assertIsDisplayed()
        tag("auth-sign-in").assertDoesNotExist()
    }

    private fun openStatistics() {
        compose.onNodeWithText("Statistics").performClick()
        until {
            state.run { isOnline && !isLoading && comparison != null } && exists("stats-total") &&
                compose.onAllNodes(hasContentDescription("Refresh statistics") and isEnabled())
                    .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openAccount() {
        compose.onNodeWithText("Settings").performClick()
        until { enabled("account-sign-out") }
        tag("account-sign-out").assertIsDisplayed()
    }

    private fun confirmSignOut() {
        tag("account-sign-out").performClick()
        tag("account-confirm-sign-out").assertIsDisplayed().performClick()
        awaitSignedOut()
    }

    private fun awaitSignedOut() {
        until { enabled("auth-sign-in") && home.uiState.value.snapshot.signedInUser == null }
        tag("auth-sign-in").assertIsDisplayed().assertTextContains("Continue with demo account")
        tag("home-list").assertDoesNotExist()
        tag("stats-list").assertDoesNotExist()
        tag("account-sign-out").assertDoesNotExist()
        compose.onNodeWithText("Trail Notes").assertDoesNotExist()
        check(controls.authSession().accessToken.value == null)
        check(home.uiState.value.snapshot == CachedAdMobSnapshot())
        check(saved() == CachedAdMobSnapshot())
    }

    @Test
    @Config(qualifiers = "en-rUS-w412dp-h892dp-mdpi")
    fun tallPhonePlacesSignInBelowCenterWithBrandingAndLegalLinksInView() {
        awaitHome()
        openAccount()
        confirmSignOut()

        val height = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        val name = compose.onNodeWithText(compose.activity.getString(R.string.app_name))
        val notice = compose.onNodeWithText(compose.activity.getString(R.string.not_affiliated_with_google))
        val button = tag("auth-sign-in").fetchSemanticsNode().boundsInRoot
        check(name.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top < height * .12f)
        check(button.center.y / height in .5f..0.65f)
        compose.onNodeWithText("Privacy policy").assertIsDisplayed()
        compose.onNodeWithText("Terms of use").assertIsDisplayed()
        check(notice.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.bottom > height * .88f)
    }

    @Test
    @Config(fontScale = 1.5f)
    fun independenceNoticeAppearsInSettingsAndAtSignInButNotOnHome() {
        awaitHome()
        val notice = compose.activity.getString(R.string.not_affiliated_with_google)
        // With larger text, the widget tip shares the old disclaimer's position below the apps.
        val tip = compose.activity.getString(R.string.home_widget_tip)
        tag("home-list").performScrollToNode(hasText(tip))
        compose.onNodeWithText(tip).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(notice).assertDoesNotExist()

        openAccount()
        tag("settings-list").performScrollToNode(hasText(notice))
        compose.onNodeWithText(notice).assertIsDisplayed()
        tag("settings-list").performScrollToIndex(0)
        confirmSignOut()
        compose.onNodeWithText(notice).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun temporaryTokenFailureRetainsTheSessionAndAllowsAutomaticRetry() {
        awaitHome()
        val session = controls.authSession()
        val token = requireNotNull(session.accessToken.value)
        val attempts = scenario.authorizationAttempts
        scenario.failAuthorization = true
        tag("home-period").performClick()
        tag("home-period-Yesterday").performClick()
        until { scenario.authorizationAttempts > attempts && home.uiState.value.message != null }
        check(session.accessToken.value == token && !session.reconnectRequired.value)
        check(home.needsRefresh(home.uiState.value))
        tag("home-reconnect").assertDoesNotExist()
        scenario.failAuthorization = false
        scenario.setOnline(false)
        until { !home.uiState.value.isOnline }
        scenario.setOnline(true)
        until { home.uiState.value.run { hasReport && !isRefreshing && message == null } }
        check(scenario.authorizationAttempts == attempts + 2)
    }

    @Test
    fun temporaryTokenFailureIsVisibleEvenWithAFreshReport() {
        awaitHome()
        scenario.failAuthorization = true
        tag("home-refresh").performClick()
        until { home.uiState.value.message?.kind == UiMessageKind.AuthorizationFailed }
        tag("home-amount").assertTextContains("$8.34")
        tag("home-reconnect").assertDoesNotExist()
        scenario.failAuthorization = false
        tag("home-refresh").performClick()
        until { home.uiState.value.run { !isRefreshing && message == null } }
    }

    @Test
    fun cancelledLookupForAnUncachedPeriodEndsLoadingAndAllowsRetry() {
        awaitHome()
        scenario.cancelAuthorization = true
        tag("home-period").performClick()
        tag("home-period-Yesterday").performClick()
        until { home.uiState.value.run { selection == HomePeriod.Yesterday && !isRefreshing && message != null } }
        tag("home-period-progress").assertDoesNotExist()
        tag("home-reconnect").assertDoesNotExist()
        scenario.cancelAuthorization = false
        tag("home-refresh").assertIsEnabled().performClick()
        until { home.uiState.value.run { hasReport && !isRefreshing && message == null } }
        tag("home-amount").assertTextContains("$11.84")
    }

    @Test
    fun cancellingTokenLookupDoesNotRevokeAccessOrShowAnError() {
        awaitHome()
        val session = controls.authSession()
        val token = requireNotNull(session.accessToken.value)
        val attempts = scenario.authorizationAttempts
        scenario.cancelAuthorization = true
        tag("home-refresh").performClick()
        until { scenario.authorizationAttempts > attempts && !home.uiState.value.isRefreshing }
        check(session.accessToken.value == token && !session.authorizing.value)
        check(!session.reconnectRequired.value && home.uiState.value.message == null)
        tag("home-amount").assertTextContains("$8.34")
        openAccount()
        tag("account-reconnect").assertDoesNotExist()
    }

    @Test
    fun oneRejectedTokenRenewsSilentlyBeforePublishingStatisticsOrWidgetErrors() {
        awaitHome()
        openStatistics()
        val session = controls.authSession()
        val original = requireNotNull(session.accessToken.value)
        val attempts = scenario.authorizationAttempts
        val rejectOnce = AtomicBoolean(true)
        scenario.beforeReport = {
            if (rejectOnce.getAndSet(false)) throw AdMobApiException(401, "", "", "Rejected")
        }
        scenario.nowMillis += 60_000L
        compose.onNodeWithContentDescription("Refresh statistics").performClick()
        until { !state.isLoading && state.refreshedAtEpochMillis == scenario.now() && state.comparison != null }
        check(!rejectOnce.get() && scenario.authorizationAttempts == attempts)
        check(requireNotNull(session.accessToken.value) != original && !session.reconnectRequired.value)
        check(!saved().widgetNeedsReconnect)
        tag("stats-reconnect").assertDoesNotExist()
        tag("stats-total").assertTextContains("$88.00")
    }

    @Test
    fun automaticRefreshDefersConsentUntilExplicitReconnect() {
        awaitHome()
        val account = controls.authSession()
        val attempts = scenario.authorizationAttempts
        val activity = compose.activity
        scenario.consentRequest = PendingIntent.getActivity(
            activity, 0, Intent(activity, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        tag("home-period").performClick()
        tag("home-period-Yesterday").performClick()
        until { scenario.authorizationAttempts > attempts && !account.authorizing.value }
        check(account.resolution == null && account.reconnectRequired.value)
        until { enabled("home-reconnect") }
        scenario.consentRequest = null
        tag("home-reconnect").performScrollTo().performClick()
        until { home.uiState.value.run { selection == HomePeriod.Yesterday && hasReport && !isRefreshing } }
        check(!account.reconnectRequired.value && scenario.authorizationAttempts == attempts + 2)
    }

    @Test
    fun cancellingSignOutPreservesThePublisherDatesReportsAndTarget() {
        awaitHome()
        tag("home-period").performClick()
        tag("home-period-Yesterday").performClick()
        until { home.uiState.value.run { selection == HomePeriod.Yesterday && hasReport && !isRefreshing } }
        val period = home.uiState.value.period
        openStatistics()
        compose.runOnIdle { stats.setRevenueTarget(amountMicros = 300_000_000L, rangeDays = 30) }
        until { state.revenueTarget != null }
        val snapshot = saved()
        check(snapshot.revenueTargets.isNotEmpty() && snapshot.statisticsReports.isNotEmpty())
        openAccount()
        tag("account-reconnect").assertDoesNotExist()
        tag("account-sign-out").performClick()
        compose.onNodeWithText("reports and revenue targets", substring = true).assertIsDisplayed()
        tag("account-cancel-sign-out").assertIsDisplayed().performClick()
        tag("account-confirm-sign-out").assertDoesNotExist()
        tag("account-sign-out").assertIsEnabled()
        check(saved() == snapshot)
        compose.onNodeWithText("Home").performClick()
        awaitHome()
        check(home.uiState.value.period == period)
        tag("home-amount").assertTextContains("$11.84")
        openStatistics()
        check(state.revenueTarget == snapshot.revenueTargets.single())
        tag("stats-total").assertTextContains("$88.00")
    }

    @Test
    fun confirmedSignOutClearsTheCacheAndBackCannotRestoreDetailOrHistory() {
        awaitHome()
        tag("home-app-ca-app-pub-mock~1").performClick()
        until { state.appId != null && !state.isLoading && state.trend != null }
        compose.onNodeWithContentDescription("Back").performClick()
        awaitHome()
        tag("home-history").performClick()
        until { state.appId == null && exists("stats-total") }
        compose.onNodeWithContentDescription("Back").performClick()
        awaitHome()
        openStatistics()
        compose.runOnIdle { stats.setRevenueTarget(amountMicros = 300_000_000L, rangeDays = 30) }
        until { state.revenueTarget != null }
        openAccount()
        check(saved().run { homeReports.isNotEmpty() && statisticsReports.isNotEmpty() && revenueTargets.isNotEmpty() })
        confirmSignOut()
        compose.activityRule.scenario.recreate()
        awaitSignedOut()
        // Back at the root may close the activity. It must never uncover the previous dashboard.
        val activity = compose.activity
        compose.runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }
        shadowOf(Looper.getMainLooper()).idle()
        if (!activity.isFinishing && !activity.isDestroyed) awaitSignedOut()
        check(saved() == CachedAdMobSnapshot())
    }

    @Test
    fun recentGuidesReturnOnlyForTheirGoogleAccountAndQueriesDoNotSurviveSignOut() {
        fun signInAndOpenSearch(secondUser: Boolean) {
            scenario.secondUser = secondUser
            tag("auth-sign-in").performClick()
            until { enabled("auth-continue") }
            tag("auth-continue").assertIsDisplayed().performClick()
            awaitHome()
            compose.onNodeWithText("Search").performClick()
            compose.onNode(hasSetTextAction()).assertIsDisplayed()
            compose.onNodeWithContentDescription("Clear search").assertDoesNotExist()
        }

        awaitHome()
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("How AdMob works").performClick()
        compose.onNodeWithContentDescription("Back to AdMob guides").performClick()
        val recents = compose.onNodeWithText("Recently viewed")
        recents.assertIsDisplayed()
        // Below the live search threshold, even if a developer API key is configured.
        compose.onNode(hasSetTextAction()).performTextInput("ab")
        compose.onNodeWithContentDescription("Clear search").assertIsDisplayed()
        openAccount()
        confirmSignOut()

        compose.onNodeWithText("Browse AdMob guides").assertIsDisplayed().performClick()
        recents.assertDoesNotExist()
        compose.onNodeWithContentDescription("Clear search").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back to sign-in").performClick()
        signInAndOpenSearch(secondUser = true)
        recents.assertDoesNotExist()
        openAccount()
        confirmSignOut()

        signInAndOpenSearch(secondUser = false)
        recents.assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove How AdMob works from recently viewed").assertIsDisplayed()
    }

    @Test
    fun anotherUserSeesOnlyTheirOwnReportsAfterSignInAndOfflineRelaunch() {
        awaitHome()
        val first = requireNotNull(home.uiState.value.snapshot.signedInUser)
        openStatistics()
        openAccount()
        confirmSignOut()
        scenario.secondUser = true
        tag("auth-sign-in").performClick()
        until { enabled("auth-continue") }
        compose.onNodeWithText("pub-studio").assertExists()
        compose.onNodeWithText("pub-mock").assertDoesNotExist()
        tag("auth-continue").assertIsDisplayed().performClick()
        awaitHome()
        tag("home-amount").assertTextContains("€16.68")
        compose.onNodeWithText("Orbit").assertIsDisplayed()
        compose.onNodeWithText("Trail Notes").assertDoesNotExist()
        openStatistics()
        check(state.accountName == "accounts/pub-studio" && state.currencyCode == "EUR" && state.appId == null)
        check(state.period.reportingTimeZone == "Europe/Prague")
        val snapshot = saved()
        check(requireNotNull(snapshot.signedInUser).id != first.id)
        check(snapshot.accounts.single().publisherId == "pub-studio")
        check(snapshot.homeReports.all { it.accountName == state.accountName })
        check(snapshot.statisticsReports.all { it.accountName == state.accountName })
        check(snapshot.revenueTargets.isEmpty())
        scenario.setOnline(false)
        until { !state.isOnline }
        compose.activityRule.scenario.close()
        ActivityScenario.launch(MainActivity::class.java).use { launched ->
            lateinit var restored: HomeViewModel
            launched.onActivity { restored = ViewModelProvider(it)[HomeViewModel::class.java] }
            until { restored.uiState.value.run { hasReport && !isOnline && selectedAccountName == "accounts/pub-studio" } }
            tag("home-freshness").assertTextContains("Saved", substring = true)
            tag("home-amount").assertTextContains("€16.68")
            compose.onNodeWithText("Orbit").assertIsDisplayed()
            compose.onNodeWithText("Trail Notes").assertDoesNotExist()
            check(restored.uiState.value.snapshot.signedInUser == snapshot.signedInUser)
        }
    }

    @Test
    fun expiredAuthorizationKeepsCachedValuesAndOnlyExplicitRetriesAskAgain() {
        awaitHome()
        openStatistics()
        val attempts = scenario.authorizationAttempts
        val savedAt = state.refreshedAtEpochMillis
        scenario.expiredAuthorization = true
        scenario.nowMillis += 6 * 60_000L
        compose.onNodeWithContentDescription("Refresh statistics").performClick()
        until { enabled("stats-reconnect") && !state.isLoading }
        tag("stats-total").assertTextContains("$88.00")
        compose.onNodeWithText("Cached", substring = true).assertIsDisplayed()
        check(state.refreshedAtEpochMillis == savedAt && scenario.authorizationAttempts == attempts)

        scenario.cancelAuthorization = true
        tag("stats-reconnect").assertIsDisplayed().performClick()
        until { scenario.authorizationAttempts == attempts + 1 && enabled("stats-reconnect") }
        tag("stats-total").assertTextContains("$88.00")
        compose.activityRule.scenario.recreate()
        until { enabled("stats-reconnect") }
        check(state.refreshedAtEpochMillis == savedAt)
        compose.onNodeWithText("Home").performClick()
        until { enabled("home-reconnect") }
        tag("home-amount").assertTextContains("$8.34")
        tag("home-freshness").assertTextContains("Saved", substring = true)
        check(scenario.authorizationAttempts == attempts + 1)

        scenario.cancelAuthorization = false
        scenario.failAuthorization = true
        tag("home-reconnect").performScrollTo().performClick()
        until { scenario.authorizationAttempts == attempts + 2 && enabled("home-reconnect") }
        openAccount()
        until { enabled("account-reconnect") }
        compose.onNodeWithText("Couldn’t reconnect to AdMob. Try again.").assertIsDisplayed()
        scenario.setOnline(false)
        until { !home.uiState.value.isOnline && !enabled("account-reconnect") }
        tag("account-reconnect").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("Go online to reconnect", substring = true).assertIsDisplayed()
        scenario.expiredAuthorization = false
        scenario.failAuthorization = false
        scenario.setOnline(true)
        until { enabled("account-reconnect") }
        check(scenario.authorizationAttempts == attempts + 2)
        tag("account-reconnect").performClick()
        until { !exists("account-reconnect") && controls.authSession().accessToken.value != null }
        check(scenario.authorizationAttempts == attempts + 3)
        openStatistics()
        check(state.refreshedAtEpochMillis == scenario.now())
        tag("stats-reconnect").assertDoesNotExist()
        tag("stats-total").assertTextContains("$88.00")
        check(scenario.authorizationAttempts == attempts + 3)
    }

    @Test
    fun reconnectFromStatisticsRetriesTheFailedWeekEvenWhenItsCacheIsFresh() {
        awaitHome()
        openStatistics()
        val week = state.period
        val savedAt = state.refreshedAtEpochMillis
        val attempts = scenario.authorizationAttempts
        scenario.nowMillis += 60_000L
        scenario.expiredAuthorization = true
        compose.onNodeWithContentDescription("Refresh statistics").performClick()
        until { enabled("stats-reconnect") && !state.isLoading }
        check(state.refreshedAtEpochMillis == savedAt && state.comparison == null)
        check(scenario.authorizationAttempts == attempts)
        scenario.expiredAuthorization = false
        tag("stats-reconnect").performClick()
        until { !state.isLoading && state.refreshedAtEpochMillis == scenario.now() && state.comparison != null }
        check(state.period == week && state.message == null)
        check(scenario.authorizationAttempts == attempts + 1)
        tag("stats-total").assertTextContains("$88.00")
        tag("stats-reconnect").assertDoesNotExist()
        openAccount()
        tag("account-reconnect").assertDoesNotExist()
    }

    @Test
    fun transportFailureDoesNotPromptForConsentAndStatisticsRetryRecovers() {
        awaitHome()
        openStatistics()
        val attempts = scenario.authorizationAttempts
        val previous = state.refreshedAtEpochMillis
        scenario.nowMillis += 60_000L
        scenario.fail = true
        compose.onNodeWithContentDescription("Refresh statistics").performClick()
        until { !state.isLoading && state.message != null }
        check(state.refreshedAtEpochMillis == previous)
        tag("stats-reconnect").assertDoesNotExist()
        tag("stats-total").assertTextContains("$88.00")
        scenario.setOnline(false)
        until {
            !state.isOnline && compose.onAllNodes(hasContentDescription("Refresh statistics") and isNotEnabled())
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Refresh statistics").assertIsNotEnabled()
        openAccount()
        tag("account-reconnect").assertDoesNotExist()
        scenario.fail = false
        scenario.setOnline(true)
        until { home.uiState.value.isOnline }
        openStatistics()
        // Returning to Statistics retries the failed report. Distinguish that load from this click.
        scenario.nowMillis += 60_000L
        compose.onNodeWithContentDescription("Refresh statistics").assertIsEnabled().performClick()
        until { !state.isLoading && state.refreshedAtEpochMillis == scenario.now() && state.comparison != null }
        check(state.message == null && scenario.authorizationAttempts == attempts)
    }
}
