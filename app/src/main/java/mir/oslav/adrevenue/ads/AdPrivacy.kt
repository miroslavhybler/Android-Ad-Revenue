package mir.oslav.adrevenue.ads

import androidx.compose.runtime.compositionLocalOf

internal data class AdPrivacy(
    val canRequestAds: Boolean = false,
    val openOptions: (() -> Unit)? = null,
    val busy: Boolean = false,
)

internal val LocalAdPrivacy = compositionLocalOf { AdPrivacy() }
