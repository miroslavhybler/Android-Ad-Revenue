package mir.oslav.adrevenue.data.auth

import android.app.Activity
import android.content.Intent
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import mir.oslav.adrevenue.data.MockScenario
import mir.oslav.adrevenue.data.model.SignedInUser

class MockAuthClient @Inject constructor(
    private val scenario: MockScenario,
) : AdMobAuthClient {
    private var token = scenario.signedInUser?.let { "mock-access-token" }
    override val initialAccessToken: String? get() = token
    private var pendingUser: SignedInUser? = null

    override suspend fun signIn(activity: Activity, preferAuthorizedAccounts: Boolean) =
        scenario.selectedUser().also { pendingUser = it }

    override suspend fun requestAdMobAuthorization(
        activity: Activity,
        accountId: String?,
        rejectedToken: String?,
    ): AdMobAuthorizationResult {
        val attempt = scenario.recordAuthorization()
        val user = pendingUser ?: scenario.signedInUser
        pendingUser = null
        if (scenario.cancelAuthorization || user == null || (accountId != null && accountId != user.id)) {
            throw CancellationException()
        }
        scenario.consentRequest?.let { return AdMobAuthorizationResult.ResolutionRequired(it) }
        if (scenario.failAuthorization) throw IOException()
        if (user != scenario.signedInUser) scenario.saveSession(user)
        val authorized = token?.takeUnless { it == rejectedToken } ?: "mock-access-token-$attempt"
        token = authorized
        return AdMobAuthorizationResult.AccessToken(authorized)
    }

    override suspend fun silentAccessToken(accountId: String, rejectedToken: String?): String? {
        if (accountId.isBlank() || accountId != scenario.signedInUser?.id) return null
        if (scenario.cancelAuthorization || scenario.consentRequest != null) return null
        if (scenario.failAuthorization) throw IOException()
        return if (rejectedToken == "mock-silent-token") "mock-renewed-token" else "mock-silent-token"
    }

    override fun readAuthorizationResult(data: Intent) = checkNotNull(token)

    override suspend fun signOut() {
        pendingUser = null
        token = null
        scenario.saveSession(null)
    }
}
