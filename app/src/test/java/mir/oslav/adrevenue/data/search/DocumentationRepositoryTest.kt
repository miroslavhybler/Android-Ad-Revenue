package mir.oslav.adrevenue.data.search

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import mir.oslav.adrevenue.core.AppJson
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.PersistentAdMobCache
import mir.oslav.adrevenue.data.model.SignedInUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentationRepositoryTest {
    private val store = object : DataStore<Preferences> {
        var readOnly = false
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            if (readOnly) throw IOException("Storage unavailable")
            data.value = transform(data.value)
            return data.value
        }
    }
    private val cache = PersistentAdMobCache(store, AppJson.Json)
    private var user: String? = "first"
    private val snapshot = CachedAdMobSnapshot(signedInUser = SignedInUser(id = "first"))
    private var time = 1_000L
    private var calls = 0
    private val success = DocumentationResponse(
        results = listOf(DocumentationSearchResult("Banners", "Guide", "https://developers.google.com/admob/android/banner")),
    )
    private var reply = success

    private fun repository(remote: DocumentationSearch = DocumentationSearch {
        calls++
        reply
    }) =
        DocumentationRepository(remote, store, AppJson.Json, userId = { user }, now = { time })

    @Test
    fun repeatAfterRestartUsesSavedResultsWithoutKeepingTheTypedText() = runTest {
        assertEquals(success, repository().search("  my query  "))
        cache.write(snapshot)
        reply = DocumentationResponse(problem = SearchProblem.Offline)
        assertEquals(success.copy(fromCache = true), repository().search("MY QUERY"))
        assertEquals(1, calls)
        assertFalse(store.data.value.toString().contains("my query", ignoreCase = true))
        assertEquals(reply, repository().search("different"))
        time += 86_400_000
        assertEquals(reply, repository().search("my query"))
        assertFalse(store.data.value.toString().contains("Banners"))
    }

    @Test
    fun togglingOffClearsStoredResultsAndPreventsReadsAndWritesUntilEnabled() = runTest {
        val client = repository()
        client.search("banner")
        cache.write(snapshot, localCache = false)
        assertFalse(store.data.value.toString().contains("Banners"))
        assertEquals(success, client.search("banner"))
        cache.write(snapshot, localCache = true)
        assertEquals(success, client.search("banner"))
        assertTrue(client.search("banner").fromCache)
        assertEquals(3, calls)
    }

    @Test
    fun delayedRequestCannotRefillCacheAfterClearingAndReEnablingIt() = runTest {
        val started = CompletableDeferred<Unit>()
        val result = CompletableDeferred<DocumentationResponse>()
        val client = repository {
            started.complete(Unit)
            result.await()
        }
        val pending = async { client.search("banner") }
        started.await()
        cache.write(snapshot, localCache = false)
        cache.write(snapshot, localCache = true)
        result.complete(success)
        assertEquals(success, pending.await())
        assertFalse(repository().search("banner").fromCache)
    }

    @Test
    fun guestsAndOtherAccountsCannotReuseSavedSearchesAndSignOutErasesThem() = runTest {
        val client = repository()
        client.search("banner")
        user = "second"
        assertFalse(client.search("banner").fromCache)
        assertTrue(client.search("banner").fromCache)
        cache.clear()
        assertFalse(store.data.value.toString().contains("Banners"))
        user = null
        assertFalse(client.search("banner").fromCache)
        assertFalse(client.search("banner").fromCache)
        assertFalse(store.data.value.toString().contains("Banners"))
        user = "second"
        assertFalse(client.search("banner").fromCache)
        cache.write(snapshot)
        assertFalse(store.data.value.toString().contains("Banners"))
    }

    @Test
    fun honorsServerLifetimeAndBoundsSavedQueries() = runTest {
        val client = repository()
        reply = success.copy(cacheMaxAgeSeconds = 0)
        client.search("private")
        assertFalse(client.search("private").fromCache)
        reply = success.copy(cacheMaxAgeSeconds = 2)
        client.search("short")
        time += 1_999
        assertTrue(client.search("short").fromCache)
        time++
        assertFalse(client.search("short").fromCache)
        repeat(13) { client.search("query $it") }
        assertTrue(client.search("query 1").fromCache)
        assertFalse(client.search("query 0").fromCache)
    }

    @Test
    fun errorsEmptyAndOversizedResponsesNeverPoisonTheCache() = runTest {
        val client = repository()
        reply = DocumentationResponse(problem = SearchProblem.Timeout)
        assertEquals(reply, client.search("banner"))
        reply = DocumentationResponse()
        assertEquals(reply, client.search("banner"))
        reply = success.copy(results = listOf(success.results.single().copy(snippet = "a".repeat(50_000))))
        assertEquals(reply, client.search("banner"))
        store.readOnly = true
        reply = success
        assertEquals(success, client.search("banner"))
        assertEquals(success, client.search("banner"))
        assertEquals(5, calls)
    }

    @Test
    fun rateLimitAppliesAcrossQueriesButDoesNotBlockCacheHitsOrTriggerAutoRetry() = runTest {
        val client = repository()
        client.search("banner")
        reply = DocumentationResponse(problem = SearchProblem.Busy, retryAfterSeconds = 12)
        assertEquals(reply, client.search("other"))
        time += 11_001
        assertTrue(client.search("banner").fromCache)
        assertEquals(reply.copy(retryAfterSeconds = 1), client.search("third"))
        time += 999
        assertEquals(2, calls)
        reply = success
        assertEquals(success, client.search("third"))
        assertEquals(3, calls)
    }
}
