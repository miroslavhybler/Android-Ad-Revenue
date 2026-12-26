package mir.oslav.adrevenue.ads

import android.app.Activity
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import mir.oslav.adrevenue.R

@Composable
internal fun rememberAdPrivacy(activity: Activity): AdPrivacy {
    val consent = remember(activity) {
        AdConsent(activity = activity) {
            Toast.makeText(activity, R.string.settings_ad_privacy_error, Toast.LENGTH_LONG).show()
        }
    }
    DisposableEffect(consent) {
        consent.start()
        onDispose { consent.close() }
    }
    val state = consent.state
    return AdPrivacy(
        canRequestAds = state.canRequestAds,
        openOptions = if (state.showPrivacyOptions) consent::showPrivacyOptions else null,
        busy = state.busy,
    )
}
