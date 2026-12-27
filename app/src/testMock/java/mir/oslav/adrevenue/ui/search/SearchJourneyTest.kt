package mir.oslav.adrevenue.ui.search

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import java.util.concurrent.TimeUnit
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.search.DocumentationResponse
import mir.oslav.adrevenue.data.search.DocumentationSearchResult
import mir.oslav.adrevenue.data.search.SearchProblem
import mir.oslav.adrevenue.ui.AdRevenueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h640dp-mdpi")
class SearchJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val field get() = compose.onNode(hasSetTextAction())
    private val queries = mutableListOf<String>()
    private val guide = DocumentationSearchResult(
        title = "Banner placement",
        snippet = "Where to put banners",
        url = "https://developers.google.com/admob/android/banner",
        isGuide = true,
    )

    private fun showSearch(vararg replies: DocumentationResponse) {
        val viewModel = SearchViewModel(
            client = { query ->
                queries.add(query)
                replies[queries.lastIndex]
            },
            guides = listOf(guide),
        )
        compose.setContent {
            AdRevenueTheme {
                SearchPane(onNavigate = {}, listState = rememberLazyListState(), viewModel = viewModel)
            }
        }
    }

    @Test
    fun typingWithoutLocalMatchesWaitsForExplicitSubmitBeforeShowingAnEmptyResult() {
        showSearch(DocumentationResponse())
        val submit = compose.onNodeWithText(compose.activity.getString(R.string.search_submit))
        val empty = compose.onNodeWithText(compose.activity.getString(R.string.search_empty))

        field.performTextInput("bidding")
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        compose.onNodeWithText(guide.title).assertDoesNotExist()
        empty.assertDoesNotExist()
        assertTrue(queries.isEmpty())
        submit.assertIsDisplayed().performClick()
        empty.assertIsDisplayed()
        submit.assertDoesNotExist()

        field.performClick().performImeAction()
        compose.waitForIdle()
        assertEquals(listOf("bidding"), queries)
    }

    @Test
    fun emptyOnlineResultsAreReportedAlongsideLocalMatches() {
        showSearch(DocumentationResponse())
        field.performTextInput("banner")
        val status = compose.onNodeWithText(compose.activity.getString(R.string.search_empty_google))
        status.assertDoesNotExist()
        field.performImeAction()
        status.assertIsDisplayed()
        compose.onNodeWithText(guide.title).assertIsDisplayed()
    }

    @Test
    fun keyboardSearchKeepsInstantGuideMatchesAvailableAfterFailureAndRetry() {
        val page = guide.copy(title = "Adaptive banners", isGuide = false)
        showSearch(
            DocumentationResponse(problem = SearchProblem.Offline),
            DocumentationResponse(results = listOf(page)),
        )
        val local = compose.onNodeWithText(guide.title)
        val retry = compose.onNodeWithText(compose.activity.getString(R.string.search_retry))

        field.performTextInput("banner")
        local.assertIsDisplayed()
        assertTrue(queries.isEmpty())
        field.performImeAction()
        compose.onNodeWithText(compose.activity.getString(R.string.search_offline)).assertIsDisplayed()
        local.assertIsDisplayed()
        retry.assertIsDisplayed().performClick()
        compose.onNodeWithText(page.title).assertIsDisplayed()
        retry.assertDoesNotExist()
        local.assertIsDisplayed()
        assertEquals(listOf("banner", "banner"), queries)
    }
}
