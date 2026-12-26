package mir.oslav.adrevenue.data

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.data.auth.AdMobAuthClient
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.MockAuthClient
import mir.oslav.adrevenue.data.network.AdMobApiException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthSessionTest {
    private val scenario = MockScenario()
    private val client = MockAuthClient(scenario)
    private val session = AdMobAuthSession(client)

    @Test
    fun lateTokenRenewalCannotResumeAClosedSession() = runBlocking {
        val original = requireNotNull(session.accessToken.value)
        val account = requireNotNull(scenario.signedInUser).id
        val seen = mutableListOf<String>()
        session.readWithRenewal(account, original) { token ->
            seen += token
            if (token == original) throw AdMobApiException(401, "", "", "")
            session.clear()
        }
        assertEquals(2, seen.size)
        assertNotEquals(original, seen.last())
        assertNull(session.accessToken.value)
        assertFalse(session.reconnectRequired.value)
    }

    @Test
    fun providerCancellingSilentRenewalIsRetryable() = runBlocking {
        val interrupted = AdMobAuthSession(object : AdMobAuthClient by client {
            override suspend fun silentAccessToken(accountId: String, rejectedToken: String?): String? =
                throw CancellationException()
        })
        val original = requireNotNull(interrupted.accessToken.value)
        val account = requireNotNull(scenario.signedInUser).id
        val failure = runCatching {
            interrupted.readWithRenewal<Unit>(account, original) { throw AdMobApiException(401, "", "", "") }
        }.exceptionOrNull()
        assertTrue(failure is IOException)
        assertEquals(original, interrupted.accessToken.value)
        assertFalse(interrupted.reconnectRequired.value)
    }

    @Test
    fun publisherSelectionAcquiresAccessForTheRestoredAccountOnly() = runBlocking {
        session.clear()
        val account = requireNotNull(scenario.signedInUser).id
        assertNull(session.tokenForPublisherSelection("other@example.com"))
        assertTrue(session.reconnectRequired.value)
        session.clear()
        val token = requireNotNull(session.tokenForPublisherSelection(account))
        assertEquals(token, session.accessToken.value)
        assertFalse(session.authorizing.value)
        assertFalse(session.reconnectRequired.value)
        assertEquals(0, scenario.authorizationAttempts)
    }

    @Test
    fun silentRenewalLeavesForegroundConsentAndTokenAlone() = runBlocking {
        val account = requireNotNull(scenario.signedInUser).id
        val original = session.accessToken.value
        val pending = session.awaitResolution(requireNotNull(session.begin()), "Refresh")
        val first = requireNotNull(client.silentAccessToken(account))
        val renewed = requireNotNull(client.silentAccessToken(account, rejectedToken = first))

        assertNotEquals(first, renewed)
        assertEquals(0, scenario.authorizationAttempts)
        assertEquals(original, client.initialAccessToken)
        assertEquals(original, session.accessToken.value)
        assertTrue(session.acceptsResolution(pending))
    }

    @Test
    fun silentAuthorizationRequiresTheSavedUserAndDistinguishesTransientFailures() = runBlocking {
        val account = requireNotNull(scenario.signedInUser).id
        assertNull(client.silentAccessToken(""))
        assertNull(client.silentAccessToken("other@example.com"))
        scenario.cancelAuthorization = true
        assertNull(client.silentAccessToken(account))
        scenario.cancelAuthorization = false
        scenario.failAuthorization = true
        val failure = runCatching { client.silentAccessToken(account) }.exceptionOrNull()
        assertTrue(failure is IOException)
        scenario.failAuthorization = false
        client.signOut()
        assertNull(client.silentAccessToken(account))
    }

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
