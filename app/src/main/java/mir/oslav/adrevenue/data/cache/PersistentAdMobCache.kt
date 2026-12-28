package mir.oslav.adrevenue.data.cache

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mir.oslav.adrevenue.data.search.invalidateSearches

private val localCacheKey = booleanPreferencesKey("local_cache")
internal val Preferences.localCacheEnabled: Boolean get() = this[localCacheKey] ?: true

// Only retain session details and explicit choices when the user has disabled the cache.
private fun CachedAdMobSnapshot.sessionOnly() = CachedAdMobSnapshot(
    signedInUser = signedInUser,
    accounts = accounts,
    selectedAccountName = selectedAccountName,
    revenueTargets = revenueTargets,
    hiddenHomeAppIds = hiddenHomeAppIds,
)

@Singleton
class PersistentAdMobCache(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
    private val pendingRemoval: File? = null,
) {
    @Inject
    constructor(
        dataStore: DataStore<Preferences>,
        json: Json,
        @ApplicationContext context: Context,
    ) : this(dataStore, json, File(context.noBackupFilesDir, "pending-account-removal"))

    // Access is serialized by the repository. If the store becomes unwritable on
    // sign-out, refuse the previous snapshot on relaunch until it is replaced.
    private var blocked = false
    private val snapshotPreferenceKey = stringPreferencesKey(CacheConstants.SnapshotKey)

    suspend fun read(): CachedAdMobSnapshot = withContext(Dispatchers.IO) {
        if (blocked || pendingRemoval?.exists() == true) {
            try {
                clear()
            } catch (_: IOException) {
                // Remain signed out even if storage is still unavailable.
            }
            return@withContext CachedAdMobSnapshot()
        }
        val preferences = dataStore.data.first()
        val snapshot = preferences.decodeSnapshot() ?: return@withContext CachedAdMobSnapshot()
        if (preferences.localCacheEnabled) snapshot else snapshot.sessionOnly()
    }

    private fun Preferences.decodeSnapshot(): CachedAdMobSnapshot? = this[snapshotPreferenceKey]?.let { encoded ->
        runCatching { json.decodeFromString<CachedAdMobSnapshot>(encoded) }.getOrNull()
    }

    suspend fun write(snapshot: CachedAdMobSnapshot, localCache: Boolean? = null) = withContext(Dispatchers.IO) {
        dataStore.edit { preferences ->
            // Commit the policy and the corresponding payload together, even when offline.
            if (localCache != null) preferences[localCacheKey] = localCache
            preferences.invalidateSearches(userId = snapshot.signedInUser?.id)
            if (localCache != null && snapshot.signedInUser == null) {
                preferences.remove(snapshotPreferenceKey)
                return@edit
            }
            val saved = if (preferences.localCacheEnabled) snapshot else snapshot.sessionOnly()
            preferences[snapshotPreferenceKey] = json.encodeToString(saved)
        }
        allowReads()
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        blocked = true
        try {
            pendingRemoval?.createNewFile()
        } catch (_: IOException) {
            // Still attempt to remove the payload. The in-memory guard remains active.
        }
        dataStore.edit { preferences ->
            preferences.remove(snapshotPreferenceKey)
            preferences.invalidateSearches(userId = null)
        }
        allowReads()
    }

    private fun allowReads() {
        if (pendingRemoval?.exists() == true && !pendingRemoval.delete()) {
            throw IOException("Unable to finish local sign-out")
        }
        blocked = false
    }
}
