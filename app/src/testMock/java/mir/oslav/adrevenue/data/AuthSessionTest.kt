package mir.oslav.adrevenue.data

import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.MockAuthClient
import mir.oslav.adrevenue.data.network.AdMobApiException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthSessionTest {
    private val session = AdMobAuthSession(MockAuthClient(MockScenario()))

    @Test
    fun consentBelongsToExactlyOneAttemptEvenForTheSameTarget() {
        val first = session.awaitResolution(requireNotNull(session.begin()), "Refresh")
        assertNull(session.begin())
        session.clear()
        val second = session.awaitResolution(requireNotNull(session.begin()), "Refresh")
        assertFalse(session.acceptsResolution(first))
        assertTrue(session.acceptsResolution(second))
        session.setAccessToken("another")
        assertFalse(session.acceptsResolution(second))
        assertFalse(session.authorizing.value)
    }

    @Test
    fun rejectOnlyCurrentCredentialsAndOnlyForAuthenticationFailures() {
        val token = requireNotNull(session.accessToken.value)
        fun failure(code: Int, body: String = "") = AdMobApiException(code, "", body, "")
        assertFalse(session.rejectIfUnauthorized(token, failure(403, "quota")))
        assertFalse(session.rejectIfUnauthorized(token, failure(503)))
        assertTrue(session.rejectIfUnauthorized(token, failure(401)))
        assertTrue(session.reconnectRequired.value)
        assertNull(session.accessToken.value)
        session.setAccessToken("another")
        assertFalse(session.rejectIfUnauthorized(token, failure(401)))
        assertFalse(session.reconnectRequired.value)
        assertTrue(session.rejectIfUnauthorized("another", failure(403, "ACCESS_TOKEN_SCOPE_INSUFFICIENT")))
        session.clear()
        assertNull(session.rejectedToken)
        assertFalse(session.reconnectRequired.value)
    }
}
