package mir.oslav.adrevenue.ui

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import mir.oslav.adrevenue.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class SettingsLinksJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun feedbackOpensEmailChooserWithRecipientAndSubject() {
        await("home-amount")
        val mailApp = ComponentName("test.mail", "test.mail.ComposeActivity")
        val packages = shadowOf(compose.activity.packageManager)
        packages.addActivityIfNotPresent(mailApp).exported = true
        val filter = IntentFilter(Intent.ACTION_SENDTO).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addDataScheme("mailto")
        }
        packages.addIntentFilterForActivity(mailApp, filter)

        compose.onNodeWithText("Settings").performClick()
        await("settings-list")
        row("settings-feedback").performClick()

        val chooser = checkNotNull(shadowOf(compose.activity).nextStartedActivity)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val draft = checkNotNull(chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SENDTO, draft.action)
        assertEquals(
            listOf("miroslav.hybler.development@gmail.com"),
            draft.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList(),
        )
        assertEquals(
            "mailto:miroslav.hybler.development@gmail.com?subject=Ad%20Revenue%20Feedback%2FIssue",
            draft.dataString,
        )
        assertEquals("Ad Revenue Feedback/Issue", draft.getStringExtra(Intent.EXTRA_SUBJECT))
        assertNull(draft.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun settingsOpensRepositoryAndOnlyTheChosenSocialNetwork() {
        await("home-amount")
        compose.onNodeWithText("Settings").performClick()
        await("settings-list")
        checkSharedRows()

        row("settings-github").performClick()
        assertLink("https://github.com/miroslavhybler/Android-Ad-Revenue")

        row("settings-social").performClick()
        compose.onNodeWithText("Follow Miroslav").assertIsDisplayed()
        tag("settings-facebook").assertIsDisplayed()
            .assertTextEquals("Mir oslav")
            .assertContentDescriptionEquals("Mir oslav on Facebook")
        tag("settings-x").assertIsDisplayed()
            .assertTextEquals("@Mir_oslavCZ")
            .assertContentDescriptionEquals("@Mir_oslavCZ on X")
        compose.onNodeWithText("Cancel").performClick()
        tag("settings-facebook").assertDoesNotExist()
        assertNull(shadowOf(compose.activity).nextStartedActivity)

        tag("settings-social").performClick()
        tag("settings-facebook").performClick()
        tag("settings-x").assertDoesNotExist()
        assertLink("https://www.facebook.com/profile.php?id=61597411659535")

        tag("settings-social").performClick()
        tag("settings-x").performClick()
        tag("settings-facebook").assertDoesNotExist()
        assertLink("https://x.com/Mir_oslavCZ")
    }

    @Test
    fun settingsStartsAtTheAccountAndOpensTheWebsiteConsoleAndLegalDocuments() {
        await("home-amount")
        compose.onNodeWithText("Settings").performClick()
        await("settings-list")
        tag("account-sign-out").assertIsDisplayed()
        row("settings-local-cache").assertIsOn()
        compose.onNodeWithText(compose.activity.getString(R.string.settings_cache_enabled)).assertIsDisplayed()

        row("about-console").performClick()
        assertLink("https://admob.google.com/")
        row("settings-website").performClick()
        assertLink("https://ad-revenue-android.lovable.app/")
        row("settings-privacy").performClick()
        assertLink("https://ad-revenue-android.lovable.app/privacy-policy.html")
        row("settings-terms").performClick()
        assertLink("https://ad-revenue-android.lovable.app/terms-of-use.html")
        val disclaimer = compose.activity.getString(R.string.not_affiliated_with_google)
        tag("settings-list").performScrollToNode(hasText(disclaimer))
        compose.onNodeWithText(disclaimer).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w520dp-h248dp-land-mdpi", fontScale = 1.5f)
    fun bothDocumentsAreReachableBeforeSignInInCompactLandscape() {
        await("home-amount")
        val settings = compose.onNode(primaryDestination("Settings"))
        if (!settings.isDisplayed()) settings.performScrollTo()
        settings.assertIsDisplayed().performClick()
        await("settings-list")
        row("account-sign-out").performClick()
        tag("account-confirm-sign-out").performClick()
        await("auth-sign-in")

        compose.onNodeWithText("Privacy policy").performScrollTo().assertIsDisplayed().performClick()
        assertLink("https://ad-revenue-android.lovable.app/privacy-policy.html")
        compose.onNodeWithText("Terms of use").performScrollTo().assertIsDisplayed().performClick()
        assertLink("https://ad-revenue-android.lovable.app/terms-of-use.html")
        tag("auth-sign-in").performScrollTo().assertIsEnabled()
        tag("home-amount").assertDoesNotExist()
    }

    @Test
    fun settingsLinksSurviveRecreationAndReturnToHome() {
        await("home-amount")
        compose.onNodeWithText("About").assertDoesNotExist()
        compose.onNode(primaryDestination("Settings")).performClick()
        await("settings-list")
        row("about-console").assertIsDisplayed()

        compose.activityRule.scenario.recreate()
        await("settings-list")
        checkSharedRows()
        row("about-console").performClick()
        assertLink("https://admob.google.com/")

        row("settings-local-cache").assertIsOn().performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.settings_cache_off_message)).assertIsDisplayed()
        tag("settings-cancel-cache-off").performClick()
        tag("settings-local-cache").assertIsOn()
        compose.onNode(primaryDestination("Home")).performClick()
        await("home-amount")
        tag("home-amount").assertIsDisplayed()
    }

    private fun checkSharedRows() {
        row("settings-feedback").assertIsEnabled().assertTextEquals("Feedback/Issue")
        row("settings-rate").assertIsEnabled()
        row("settings-github").assertIsEnabled()
        row("settings-social").assertIsEnabled().assertTextEquals("Follow the developer")
        row("settings-website").assertIsEnabled()
        row("settings-privacy").assertIsEnabled().assertTextEquals("Privacy policy")
        row("settings-terms").assertIsEnabled().assertTextEquals("Terms of use")
    }

    private fun assertLink(url: String) {
        val intent = checkNotNull(shadowOf(compose.activity).nextStartedActivity)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(url, intent.dataString)
    }

    private fun tag(name: String) = compose.onNodeWithTag(name)

    private fun row(name: String) = tag(name).also {
        tag("settings-list").performScrollToNode(hasTestTag(name))
        it.assertIsDisplayed()
    }

    private fun await(name: String) {
        compose.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodes(hasTestTag(name)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }
}
