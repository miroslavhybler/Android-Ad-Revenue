package mir.oslav.adrevenue.ui

import android.content.ActivityNotFoundException
import androidx.compose.ui.platform.UriHandler

internal fun UriHandler.openExternalLink(url: String): Boolean = try {
    openUri(uri = url)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: IllegalArgumentException) {
    false
} catch (_: SecurityException) {
    false
}
