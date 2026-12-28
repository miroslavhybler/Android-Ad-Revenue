package mir.oslav.adrevenue.data.network

import javax.inject.Inject
import mir.oslav.adrevenue.BuildConfig
import mir.oslav.adrevenue.R

/** Use bundled artwork for the presentation apps and initials for the remaining fixtures. */
class PlayStoreIconResolver @Inject constructor() {
    suspend fun resolve(packageName: String): String? = mockAppIconUrl(packageName)
}

internal fun mockAppIconUrl(packageName: String): String? {
    val drawable = when (packageName) {
        "com.example.mock.app1", "com.example.mock.app6" -> R.drawable.mock_app_trail_notes
        "com.example.mock.app2" -> R.drawable.mock_app_focus_timer
        "com.example.mock.app3" -> R.drawable.mock_app_daily_weather
        "com.example.mock.app4" -> R.drawable.mock_app_pocket_budget
        "com.example.mock.app5" -> R.drawable.mock_app_habit_garden
        "com.example.studio.app1" -> R.drawable.mock_app_orbit
        "com.example.studio.app2" -> R.drawable.mock_app_cloud_journal
        else -> return null
    }
    return "android.resource://${BuildConfig.APPLICATION_ID}/$drawable"
}
