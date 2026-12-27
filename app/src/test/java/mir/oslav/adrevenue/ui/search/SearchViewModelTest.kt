package mir.oslav.adrevenue.ui.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import mir.oslav.adrevenue.data.search.DocumentationResponse
import mir.oslav.adrevenue.data.search.DocumentationSearch
import mir.oslav.adrevenue.data.search.DocumentationSearchResult
import mir.oslav.adrevenue.data.search.MAX_QUERY_LENGTH
import mir.oslav.adrevenue.data.search.SearchProblem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val page = DocumentationSearchResult(
        title = "Banner ads",
        snippet = "Loading an ad",
        url = "https://developers.google.com/admob/android/banner",
    )
    private val guide = page.copy(title = "Ad formats", isGuide = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher = StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun typingOnlyMatchesLocalGuidesEvenAfterLongPauses() = runTest {
        val model = SearchViewModel(
            client = { error("Typing must never send a query") },
            guides = listOf(guide),
        )
        model.search(query = "formats")
        advanceUntilIdle()
        assertEquals(listOf(guide), model.state.value.guides)
        assertFalse(model.state.value.isLoading)
        assertTrue(model.state.value.canSubmit)
        model.search(query = "unknown")
        advanceUntilIdle()
        assertTrue(model.state.value.guides.isEmpty())
        assertTrue(model.state.value.canSubmit)
        assertFalse(model.state.value.canRetry)
        model.search(query = "")
        model.submit()
        advanceUntilIdle()
        assertEquals(listOf(guide), model.state.value.guides)
    }

    @Test
    fun editsClearOldResultsAndOnlyLatestValidQueryIsSent() = runTest {
        val calls = mutableListOf<String>()
        val model = SearchViewModel(
            client = {
                calls.add(it)
                DocumentationResponse(results = listOf(page))
            },
            guides = listOf(guide),
        )
        model.search(query = "ban")
        model.search(query = " banner ")
        model.submit()
        advanceUntilIdle()
        assertEquals(listOf(page), model.state.value.results)
        model.search(query = "banner")
        model.submit()
        advanceUntilIdle()
        assertEquals(listOf(page), model.state.value.results)
        model.search(query = "mediation")
        assertTrue(model.state.value.results.isEmpty())
        assertTrue(model.state.value.canSubmit)
        model.search(query = "me")
        model.submit()
        advanceUntilIdle()
        assertFalse(model.state.value.isLoading)
        model.search(query = "x".repeat(n = MAX_QUERY_LENGTH + 1))
        model.submit()
        advanceUntilIdle()
        assertEquals(listOf("banner"), calls)
    }

    @Test
    fun staleResponseCannotReplaceNewSearchOrClearedField() = runTest {
        val client = DocumentationSearch { query ->
            try {
                delay(timeMillis = 1_000)
            } catch (_: CancellationException) {
                // Simulate a non-cooperative client returning after cancellation.
            }
            DocumentationResponse(results = listOf(page.copy(title = query)))
        }
        val model = SearchViewModel(client = client, guides = listOf(guide))
        model.search(query = "old")
        model.submit()
        runCurrent()
        model.search(query = "new")
        model.submit()
        runCurrent()
        assertTrue(model.state.value.isLoading)
        assertTrue(model.state.value.results.isEmpty())
        advanceUntilIdle()
        assertEquals("new", model.state.value.results.single().title)
        model.search(query = "again")
        model.submit()
        runCurrent()
        model.search(query = "")
        advanceUntilIdle()
        assertFalse(model.state.value.isLoading)
        assertTrue(model.state.value.results.isEmpty())
    }

    @Test
    fun retryRetainsInputWithoutDuplicateRequests() = runTest {
        val calls = mutableListOf<String>()
        val model = SearchViewModel(
            client = {
                calls.add(it)
                if (calls.size == 1) DocumentationResponse(problem = SearchProblem.Offline)
                else DocumentationResponse(results = listOf(page))
            },
            guides = listOf(guide),
        )
        model.search(query = "formats ")
        model.submit()
        runCurrent()
        assertTrue(model.state.value.canRetry)
        assertEquals("formats ", model.state.value.query)
        assertEquals(listOf(guide), model.state.value.guides)
        model.submit()
        model.submit()
        advanceUntilIdle()
        assertEquals(listOf("formats", "formats"), calls)
        assertEquals(listOf(page), model.state.value.results)
        assertFalse(model.state.value.canRetry)
    }

    @Test
    fun rateLimitEnablesManualRetryOnlyAfterTheDelayAndNeverAutomaticallyResubmits() = runTest {
        var calls = 0
        val model = SearchViewModel(
            client = {
                calls++
                if (calls == 1) DocumentationResponse(problem = SearchProblem.Busy, retryAfterSeconds = 12)
                else DocumentationResponse(results = listOf(page))
            },
            guides = listOf(guide),
        )
        model.search("formats")
        model.submit()
        runCurrent()
        assertEquals(listOf(guide), model.state.value.guides)
        assertFalse(model.state.value.canRetry)
        model.submit()
        advanceTimeBy(12_000)
        runCurrent()
        assertTrue(model.state.value.canRetry)
        assertEquals(1, calls)
        model.submit()
        advanceUntilIdle()
        assertEquals(listOf(page), model.state.value.results)
        assertEquals(2, calls)
    }

    @Test
    fun rejectedSearchDoesNotOfferToRepeatTheSameRequest() = runTest {
        var calls = 0
        val model = SearchViewModel(
            client = {
                calls++
                DocumentationResponse(problem = SearchProblem.Rejected)
            },
            guides = listOf(guide),
        )
        model.search(query = "formats")
        model.submit()
        advanceUntilIdle()
        assertFalse(model.state.value.canRetry)
        assertEquals(listOf(guide), model.state.value.guides)
        model.submit()
        advanceUntilIdle()
        assertEquals(1, calls)
    }

    @Test
    fun signOutCancelsPendingAndRunningSearchesEvenWhenTheClientReturnsLate() = runTest {
        val users = MutableStateFlow<String?>("first")
        val calls = mutableListOf<String>()
        var cancelled = false
        val model = SearchViewModel(
            userIds = users,
            guides = listOf(guide),
            client = { query ->
                calls.add(query)
                try {
                    delay(1_000)
                } catch (_: CancellationException) {
                    cancelled = true
                }
                DocumentationResponse(results = listOf(page))
            },
        )
        runCurrent()
        model.search("pending")
        users.value = null
        advanceUntilIdle()
        assertTrue(calls.isEmpty())
        assertEquals(SearchUiState(guides = listOf(guide)), model.state.value)

        users.value = "first"
        runCurrent()
        model.search("running")
        model.submit()
        runCurrent()
        users.value = null
        advanceUntilIdle()
        assertEquals(listOf("running"), calls)
        assertTrue(cancelled)
        assertEquals(SearchUiState(guides = listOf(guide)), model.state.value)
    }

    @Test
    fun onlySignedInRecentsAreRestoredAndRemovedItemsStayRemoved() = runTest {
        val users = MutableStateFlow<String?>(null)
        val model = SearchViewModel(
            userIds = users,
            guides = listOf(guide),
            client = { error("No submitted queries") },
        )
        val initial = SearchUiState(guides = listOf(guide))
        runCurrent()
        model.addHistory(guide)
        users.value = "first"
        runCurrent()
        assertEquals(initial, model.state.value)
        model.addHistory(page)
        model.search("missing")
        users.value = "second"
        runCurrent()
        assertEquals(initial, model.state.value)
        model.addHistory(guide)
        users.value = null
        runCurrent()
        assertEquals(initial, model.state.value)
        users.value = "first"
        runCurrent()
        assertEquals(initial.copy(history = listOf(page)), model.state.value)
        model.removeHistory(page)
        users.value = "second"
        runCurrent()
        assertEquals(listOf(guide), model.state.value.history)
        users.value = "first"
        runCurrent()
        assertEquals(initial, model.state.value)
    }

    @Test
    fun recentItemsAreBoundedDistinctAndIndependentOfSearch() = runTest {
        val model = SearchViewModel(client = { DocumentationResponse() }, guides = listOf(guide))
        repeat(times = 6) { model.addHistory(item = page.copy(url = "${page.url}#$it")) }
        model.addHistory(item = page)
        model.addHistory(item = guide)
        assertEquals(5, model.state.value.history.size)
        assertEquals(guide, model.state.value.history.first())
        model.removeHistory(item = guide)
        assertEquals(4, model.state.value.history.size)
        assertFalse(model.state.value.history.any { it.url == guide.url })
        assertEquals(listOf(guide), model.state.value.guides)
    }
}
