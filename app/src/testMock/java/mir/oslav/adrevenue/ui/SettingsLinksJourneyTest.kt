package mir.oslav.adrevenue.ui

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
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
        row("settings-list", "settings-feedback").performClick()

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
        val list = "settings-list"
        checkSharedRows(list)

        row(list, "settings-github").performClick()
        assertLink("https://github.com/miroslavhybler/Android-Ad-Revenue")

        row(list, "settings-social").performClick()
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
    fun aboutKeepsTheConsoleAndReturnsToHome() {
        await("home-amount")
        compose.onNodeWithText("About").performClick()
        val list = "about-list"
        checkSharedRows(list)
        row(list, "about-console").performClick()
        assertLink("https://admob.google.com/")
        tag("about-back").performClick()
        await("home-amount")
        tag("home-amount").assertIsDisplayed()
    }

    private fun checkSharedRows(list: String) {
        await(list)
        row(list, "settings-feedback").assertIsEnabled().assertTextEquals("Feedback/Issue")
        row(list, "settings-rate").assertIsEnabled()
        row(list, "settings-github").assertIsEnabled()
        row(list, "settings-social").assertIsEnabled().assertTextEquals("Follow the developer")
        row(list, "settings-privacy").assertIsNotEnabled().assertHasNoClickAction()
        row(list, "settings-terms").assertIsNotEnabled().assertHasNoClickAction()
    }

    private fun assertLink(url: String) {
        val intent = checkNotNull(shadowOf(compose.activity).nextStartedActivity)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(url, intent.dataString)
    }

    private fun tag(name: String) = compose.onNodeWithTag(name)

    private fun row(list: String, name: String) = tag(name).also {
        tag(list).performScrollToNode(hasTestTag(name))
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
