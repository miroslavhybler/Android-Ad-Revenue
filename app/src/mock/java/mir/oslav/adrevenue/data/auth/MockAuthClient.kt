package mir.oslav.adrevenue.data.auth

import android.app.Activity
import android.content.Intent
import javax.inject.Inject
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures

class MockAuthClient @Inject constructor() : AdMobAuthClient {
    override val initialAccessToken = "mock-access-token"

    override suspend fun signIn(activity: Activity, preferAuthorizedAccounts: Boolean) =
        MockAdMobFixtures.user

    override suspend fun requestAdMobAuthorization(activity: Activity) =
        AdMobAuthorizationResult.AccessToken(initialAccessToken)

    override fun readAuthorizationResult(data: Intent) = initialAccessToken

    override suspend fun signOut() = Unit
}
