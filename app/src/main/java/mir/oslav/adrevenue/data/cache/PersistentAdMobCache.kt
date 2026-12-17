package mir.oslav.adrevenue.data.cache

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
        dataStore.data
            .map { preferences ->
                preferences[snapshotPreferenceKey]
                    ?.let { encodedSnapshot ->
                        runCatching {
                            json.decodeFromString<CachedAdMobSnapshot>(encodedSnapshot)
                        }.getOrNull()
                    }
                    ?: CachedAdMobSnapshot()
            }
            .first()
    }

    suspend fun write(snapshot: CachedAdMobSnapshot) = withContext(Dispatchers.IO) {
        dataStore.edit { preferences ->
            preferences[snapshotPreferenceKey] = json.encodeToString(snapshot)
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
