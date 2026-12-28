package mir.oslav.adrevenue.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.retryWhen
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.cache.localCacheEnabled

enum class AppMode(internal val key: String) {
    System("system"), Light("light"), Dark("dark"),
}

data class AppSettings(
    val appMode: AppMode = AppMode.System,
    val dynamicColors: Boolean = false,
    val localCache: Boolean = true,
    val widgetTipDismissed: Boolean = false,
)

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val repository: AdMobRepository,
) {
    private val modeKey = stringPreferencesKey("app_mode")
    private val dynamicColorsKey = booleanPreferencesKey("dynamic_colors")
    private val widgetTipDismissedKey = booleanPreferencesKey("widget_tip_dismissed")

    val settings: Flow<AppSettings> = flow {
        var initialized = false
        dataStore.data.retryWhen { error, _ ->
            if (error !is IOException) return@retryWhen false
            // Start with defaults on a failed first read. Later errors keep the last known choices.
            if (!initialized) emit(emptyPreferences())
            delay(5_000)
            true
        }.collect { preferences ->
            initialized = true
            val mode = preferences[modeKey]
            emit(
                AppSettings(
                    appMode = AppMode.entries.firstOrNull { it.key == mode } ?: AppMode.System,
                    dynamicColors = preferences[dynamicColorsKey] ?: false,
                    localCache = preferences.localCacheEnabled,
                    widgetTipDismissed = preferences[widgetTipDismissedKey] ?: false,
                ),
            )
        }
    }.distinctUntilChanged()

    suspend fun setAppMode(mode: AppMode) {
        dataStore.edit { it[modeKey] = mode.key }
    }

    suspend fun setDynamicColors(enabled: Boolean) {
        dataStore.edit { it[dynamicColorsKey] = enabled }
    }

    suspend fun setLocalCache(enabled: Boolean) = repository.setLocalCache(enabled = enabled)

    suspend fun dismissWidgetTip() {
        dataStore.edit { it[widgetTipDismissedKey] = true }
    }
}
