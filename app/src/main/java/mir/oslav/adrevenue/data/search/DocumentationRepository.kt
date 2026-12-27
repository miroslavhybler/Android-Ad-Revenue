package mir.oslav.adrevenue.data.search

import androidx.annotation.Keep
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.cache.localCacheEnabled

private const val MAX_SEARCHES = 12
private const val MAX_ENTRY_BYTES = 48 * 1024
private const val DAY_SECONDS = 86_400L
private val searches = stringPreferencesKey("documentation_searches")
private val owner = stringPreferencesKey("documentation_owner")
private val generation = longPreferencesKey("documentation_generation")

// Run in the same transaction as disabling Local cache, signing out or changing users.
internal fun MutablePreferences.invalidateSearches(userId: String?) {
    if (userId != null && localCacheEnabled && (this[owner] == null || this[owner] == userId)) return
    remove(searches)
    remove(owner)
    this[generation] = (this[generation] ?: 0L) + 1
}

@Keep
@Serializable
private data class SavedSearch(
    val key: String,
    val expiresAt: Long,
    val results: List<DocumentationSearchResult>,
)

@Singleton
class DocumentationRepository internal constructor(
    private val remote: DocumentationSearch,
    private val store: DataStore<Preferences>,
    private val json: Json,
    private val userId: () -> String?,
    private val now: () -> Long = System::currentTimeMillis,
) : DocumentationSearch {
    @Inject
    constructor(client: DeveloperKnowledgeClient, store: DataStore<Preferences>, json: Json, accounts: AdMobRepository) :
        this(client, store, json, { accounts.snapshot.value.signedInUser?.id })

    // Google shares the search limit across queries. Saved results still work during a cooldown.
    @Volatile private var retryAt = 0L

    override suspend fun search(query: String): DocumentationResponse = withContext(Dispatchers.IO) {
        val user = userId() ?: return@withContext fetch(query)
        // Match repeated queries without saving the text entered in the search field.
        val key = MessageDigest.getInstance("SHA-256").digest(query.trim().lowercase().toByteArray()).toHexString()
        var hit: SavedSearch? = null
        val preferences = try {
            store.edit { current ->
                if (current.localCacheEnabled && current[owner] == user) {
                    // Prune expired entries even if the next request fails or the device is offline.
                    val saved = current.savedSearches()
                    val fresh = saved.filter { it.expiresAt > now() }
                    if (fresh.size != saved.size) current[searches] = json.encodeToString(fresh)
                    hit = fresh.firstOrNull { it.key == key }
                }
            }
        } catch (_: IOException) {
            return@withContext fetch(query)
        }
        if (!preferences.localCacheEnabled) return@withContext fetch(query)
        hit?.let {
            if (user == userId()) return@withContext DocumentationResponse(results = it.results, fromCache = true)
        }

        val response = fetch(query)
        currentCoroutineContext().ensureActive()
        val seconds = (response.cacheMaxAgeSeconds ?: DAY_SECONDS).coerceAtMost(DAY_SECONDS)
        if (response.problem != null || response.results.isEmpty() || seconds <= 0) return@withContext response
        val entry = SavedSearch(key = key, expiresAt = now() + seconds * 1_000, results = response.results)
        if (json.encodeToString(entry).toByteArray().size > MAX_ENTRY_BYTES) return@withContext response
        try {
            store.edit { latest ->
                // The user can disable and re-enable caching while the request is in flight.
                if (!latest.localCacheEnabled || latest[generation] != preferences[generation] || user != userId()) {
                    return@edit
                }
                val previous = if (latest[owner] == user) latest.savedSearches().filterNot { it.key == key } else emptyList()
                latest[searches] = json.encodeToString((listOf(entry) + previous).take(MAX_SEARCHES))
                latest[owner] = user
            }
        } catch (_: IOException) {
            // A failed cache write must not hide a successful search.
        }
        response
    }

    private fun Preferences.savedSearches(): List<SavedSearch> {
        val saved = this[searches] ?: return emptyList()
        return try {
            json.decodeFromString<List<SavedSearch>>(saved).filter { entry ->
                entry.results.isNotEmpty() &&
                    entry.results.all { !it.isGuide && it.url.isAdMobUrl() && it.snippet.isNotBlank() }
            }
        } catch (_: SerializationException) {
            emptyList()
        }
    }

    private suspend fun fetch(query: String): DocumentationResponse {
        val remaining = retryAt - now()
        if (remaining > 0) return DocumentationResponse(
            problem = SearchProblem.Busy,
            retryAfterSeconds = (remaining + 999) / 1_000,
        )
        val response = remote.search(query = query)
        if (response.problem != SearchProblem.Busy) return response
        val seconds = (response.retryAfterSeconds ?: 60L).coerceIn(1, DAY_SECONDS)
        retryAt = now() + seconds * 1_000
        return response.copy(retryAfterSeconds = seconds)
    }
}
