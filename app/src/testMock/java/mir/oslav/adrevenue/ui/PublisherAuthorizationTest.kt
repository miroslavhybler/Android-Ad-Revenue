package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import dagger.hilt.android.EntryPointAccessors
import mir.oslav.adrevenue.di.MockEntryPoint
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class PublisherAuthorizationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val entry by lazy {
        EntryPointAccessors.fromApplication(compose.activity.application, MockEntryPoint::class.java)
    }
    private val scenario get() = entry.scenario()
    private val session get() = entry.authSession()
    private val proceed get() = compose.onNodeWithTag("auth-continue")
    private val signIn get() = compose.onNodeWithTag("auth-sign-in")

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(20_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun enabled(tag: String) =
        compose.onAllNodes(hasTestTag(tag) and isEnabled()).fetchSemanticsNodes().isNotEmpty()

    private fun signOut() {
        until { enabled("home-refresh") && entry.repository().snapshot.value.homeReports.isNotEmpty() }
        val settings = compose.onNode(primaryDestination("Settings"))
        if (!settings.isDisplayed()) settings.performScrollTo()
        settings.assertIsDisplayed().performClick()
        until { enabled("account-sign-out") }
        compose.onNodeWithTag("account-sign-out").performClick()
        compose.onNodeWithTag("account-confirm-sign-out").performClick()
        until { enabled("auth-sign-in") && session.accessToken.value == null }
    }

    @Test
    @Config(qualifiers = "en-rUS-w520dp-h248dp-land-mdpi")
    fun compactLandscapeCanSelectAnotherPublisherAndContinue() {
        signOut()
        scenario.multiplePublishers = true
        signIn.performScrollTo().assertIsDisplayed().performClick()
        until { compose.onAllNodesWithText("pub-studio").fetchSemanticsNodes().isNotEmpty() }
        val studio = compose.onNodeWithText("pub-studio")
        studio.performScrollTo().assertIsDisplayed().performClick()
        studio.assertIsSelected()
        proceed.performScrollTo().assertIsDisplayed().performClick()
        until { enabled("home-refresh") && entry.repository().snapshot.value.selectedAccount?.publisherId == "pub-studio" }
    }

    @Test
    fun discoveryAndSelectionRejectionsWaitForExplicitRetryAndKeepTheChosenPublisher() {
        signOut()
        scenario.multiplePublishers = true
        scenario.expiredDiscovery = true
        val initial = scenario.authorizationAttempts
        signIn.performClick()
        until {
            session.reconnectRequired.value &&
                compose.onAllNodesWithText("Try again").fetchSemanticsNodes().isNotEmpty()
        }
        check(scenario.authorizationAttempts == initial + 1 && session.accessToken.value == null)
        scenario.cancelAuthorization = true
        compose.onNodeWithText("Try again").assertIsDisplayed().performClick()
        until { scenario.authorizationAttempts == initial + 2 && !session.authorizing.value }
        signIn.assertDoesNotExist()
        scenario.cancelAuthorization = false
        scenario.expiredDiscovery = false
        compose.onNodeWithText("Try again").assertIsDisplayed().performClick()
        until { compose.onAllNodesWithText("pub-studio").fetchSemanticsNodes().isNotEmpty() }
        check(scenario.authorizationAttempts == initial + 3)
        val studio = compose.onNodeWithText("pub-studio")
        studio.performScrollTo().performClick()

        scenario.expiredSelection = true
        proceed.performClick()
        until { session.reconnectRequired.value && enabled("auth-continue") }
        check(session.accessToken.value == null && scenario.authorizationAttempts == initial + 3)
        studio.assertIsSelected()
        scenario.failAuthorization = true
        proceed.performClick()
        until { scenario.authorizationAttempts == initial + 4 && enabled("auth-continue") }
        signIn.assertDoesNotExist()
        studio.assertIsSelected()
        scenario.failAuthorization = false
        scenario.expiredSelection = false
        proceed.performClick()
        until { enabled("home-refresh") && entry.repository().snapshot.value.homeReports.isNotEmpty() }
        compose.onNodeWithTag("home-amount").assertTextContains("€16.68")
        check(entry.repository().snapshot.value.selectedAccount?.publisherId == "pub-studio")
    }

    @Test
    fun unconfirmedPublisherRestoredWithoutTokenWaitsForContinue() {
        signOut()
        signIn.performClick()
        until { enabled("auth-continue") }
        val initial = scenario.authorizationAttempts
        compose.activityRule.scenario.close()
        session.clear()
        ActivityScenario.launch(MainActivity::class.java).use {
            until { enabled("auth-continue") }
            check(scenario.authorizationAttempts == initial && session.accessToken.value == null)
            scenario.cancelAuthorization = true
            proceed.performClick()
            until { scenario.authorizationAttempts == initial + 1 && enabled("auth-continue") }
            signIn.assertDoesNotExist()
            scenario.cancelAuthorization = false
            proceed.performClick()
            until { enabled("home-refresh") && entry.repository().snapshot.value.homeReports.isNotEmpty() }
            compose.onNodeWithTag("home-amount").assertTextContains("$8.34")
        }
    }
}
