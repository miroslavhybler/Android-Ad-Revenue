package mir.oslav.adrevenue.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdConsentTest {
    private val forms = FakeForms()
    private var errors = 0
    private val consent = AdConsent(forms = forms, onPrivacyError = { errors++ })

    @Test
    fun launchWaitsForUpdateAndFormCompletionBeforeAllowingAds() {
        forms.result = AdConsentState(canRequestAds = true)
        consent.start()
        consent.start()
        assertEquals(1, forms.updates)
        assertFalse(consent.state.canRequestAds)
        forms.updated(true)
        assertTrue(consent.state.busy)
        assertFalse(consent.state.canRequestAds)
        forms.collected()
        assertEquals(forms.result, consent.state)

        consent.showPrivacyOptions()
        assertEquals(0, forms.privacyRequests)
    }

    @Test
    fun updateFailureDoesNotAssumeConsentOnFirstLaunch() {
        consent.start()
        forms.updated(false)
        assertEquals(0, forms.collections)
        assertEquals(AdConsentState(), consent.state)
    }

    @Test
    fun updateFailureHonorsValidPriorSessionReportedByUmp() {
        forms.result = AdConsentState(canRequestAds = true, showPrivacyOptions = true)
        consent.start()
        forms.updated(false)
        assertEquals(0, forms.collections)
        assertEquals(forms.result, consent.state)
    }

    @Test
    fun privacyFormBlocksDuplicateRequestsAndRechecksPermissionOnDismissal() {
        forms.result = AdConsentState(canRequestAds = true, showPrivacyOptions = true)
        consent.start()
        forms.updated(true)
        forms.collected()
        consent.showPrivacyOptions()
        consent.showPrivacyOptions()
        assertEquals(1, forms.privacyRequests)
        assertTrue(consent.state.busy)
        assertFalse(consent.state.canRequestAds)
        forms.result = AdConsentState(showPrivacyOptions = true)
        forms.dismissed(true)
        assertEquals(forms.result, consent.state)
        assertEquals(0, errors)
    }

    @Test
    fun privacyErrorAllowsRetryEvenWhenAdsAreUnavailable() {
        forms.result = AdConsentState(showPrivacyOptions = true)
        consent.start()
        forms.updated(true)
        forms.collected()
        consent.showPrivacyOptions()
        forms.dismissed(false)
        assertEquals(1, errors)
        assertEquals(forms.result, consent.state)
        consent.showPrivacyOptions()
        assertEquals(2, forms.privacyRequests)
    }

    @Test
    fun lateUpdateCannotPresentAFormOnClosedActivity() {
        consent.start()
        consent.close()
        forms.updated(true)
        assertEquals(0, forms.collections)
        assertEquals(AdConsentState(), consent.state)
    }

    @Test
    fun lateDismissalCannotEnableAdsOrNotifyClosedActivity() {
        forms.result = AdConsentState(canRequestAds = true, showPrivacyOptions = true)
        consent.start()
        forms.updated(true)
        forms.collected()
        consent.showPrivacyOptions()
        consent.close()
        forms.dismissed(false)
        assertEquals(0, errors)
        assertEquals(AdConsentState(), consent.state)
    }

    private class FakeForms : ConsentForms {
        var result = AdConsentState()
        var updates = 0
        var collections = 0
        var privacyRequests = 0
        lateinit var updated: (Boolean) -> Unit
        lateinit var collected: () -> Unit
        lateinit var dismissed: (Boolean) -> Unit

        override fun update(onComplete: (Boolean) -> Unit) {
            updates++
            updated = onComplete
        }

        override fun collectIfRequired(onComplete: () -> Unit) {
            collections++
            collected = onComplete
        }

        override fun showPrivacyOptions(onComplete: (Boolean) -> Unit) {
            privacyRequests++
            dismissed = onComplete
        }

        override fun currentState() = result
    }
}
