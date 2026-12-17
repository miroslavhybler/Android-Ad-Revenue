package mir.oslav.adrevenue.data.network

import javax.inject.Inject

/** Exercise the built-in app artwork fallback without querying the Play Store. */
class PlayStoreIconResolver @Inject constructor() {
    suspend fun resolve(packageName: String): String? = null
}
