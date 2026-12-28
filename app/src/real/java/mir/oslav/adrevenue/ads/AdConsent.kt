package mir.oslav.adrevenue.ads

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.ump.ConsentInformation.PrivacyOptionsRequirementStatus
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

internal data class AdConsentState(
    val canRequestAds: Boolean = false,
    val showPrivacyOptions: Boolean = false,
    val busy: Boolean = false,
)

/** One consent check per activity. Only UMP decides whether ads may be requested. */
internal class AdConsent(
    private val forms: ConsentForms,
    private val onPrivacyError: () -> Unit,
) {
    constructor(activity: Activity, onPrivacyError: () -> Unit) : this(
        forms = UmpForms(activity = activity),
        onPrivacyError = onPrivacyError,
    )

    var state by mutableStateOf(AdConsentState())
        private set

    private var started = false
    private var closed = false

    fun start() {
        if (started || closed) return
        started = true
        state = AdConsentState(busy = true)
        forms.update { updated ->
            if (closed) return@update
            if (updated) {
                forms.collectIfRequired(onComplete = ::refreshState)
            } else {
                // UMP may still allow requests based on a previous session.
                refreshState()
            }
        }
    }

    fun showPrivacyOptions() {
        if (closed || state.busy || !state.showPrivacyOptions) return
        state = state.copy(canRequestAds = false, busy = true)
        forms.showPrivacyOptions { success ->
            if (!closed) {
                refreshState()
                if (!success) onPrivacyError()
            }
        }
    }

    fun close() {
        closed = true
        state = AdConsentState()
    }

    private fun refreshState() {
        if (!closed) state = forms.currentState()
    }
}

internal interface ConsentForms {
    fun update(onComplete: (updated: Boolean) -> Unit)
    fun collectIfRequired(onComplete: () -> Unit)
    fun showPrivacyOptions(onComplete: (success: Boolean) -> Unit)
    fun currentState(): AdConsentState
}

private class UmpForms(private val activity: Activity) : ConsentForms {
    private val information = UserMessagingPlatform.getConsentInformation(activity)

    override fun update(onComplete: (Boolean) -> Unit) {
        information.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            { onComplete(true) },
            { onComplete(false) },
        )
    }

    override fun collectIfRequired(onComplete: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { onComplete() }
    }

    override fun showPrivacyOptions(onComplete: (Boolean) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error -> onComplete(error == null) }
    }

    override fun currentState() = AdConsentState(
        canRequestAds = information.canRequestAds(),
        showPrivacyOptions = information.privacyOptionsRequirementStatus == PrivacyOptionsRequirementStatus.REQUIRED,
    )
}
