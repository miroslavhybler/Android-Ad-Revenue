package mir.oslav.adrevenue.data

import android.app.Activity
import dagger.hilt.android.EntryPointAccessors
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mir.oslav.adrevenue.data.auth.AdMobAuthorizationResult
import mir.oslav.adrevenue.data.auth.GoogleSignInMethod
import mir.oslav.adrevenue.data.auth.MockAuthClient
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.network.PlayStoreIconResolver
import mir.oslav.adrevenue.di.MockEntryPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MockSessionTest {
    @Test
    fun presentationAppsUseDistinctLocalIconsAndRestoreCurrentDrawableIds() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val resolver = PlayStoreIconResolver()
        val backend = MockAdMobBackend(scenario = MockScenario())
        val snapshot = backend.restoreSnapshot(CachedAdMobSnapshot())
        val studio = MockAdMobFixtures.apps(publisher = MockAdMobFixtures.secondAccount, count = 2)
        val apps = snapshot.apps + studio
        val urls = apps.associate { app ->
            val url = requireNotNull(resolver.resolve(packageName = requireNotNull(app.appStoreId)))
            assertTrue(url.startsWith("android.resource://${context.packageName}/"))
            requireNotNull(context.getDrawable(url.substringAfterLast('/').toInt()))
            app.appId to url
        }
        assertEquals(apps.size, urls.values.toSet().size)
        assertNull(resolver.resolve(packageName = "com.example.unknown"))

        val first = snapshot.apps.first().appId
        val cached = snapshot.copy(appIconUrls = mapOf(first to "android.resource://${context.packageName}/1"))
        assertEquals(urls.getValue(first), backend.restoreSnapshot(cached).appIconUrls[first])
    }

    private fun march11(zone: String) = Calendar.getInstance(TimeZone.getTimeZone(zone)).apply {
        clear()
        set(2026, Calendar.MARCH, 11)
    }.timeInMillis

    @Test
    fun persistedSignOutAndNewUserAreIsolatedFromThePreviousUsersLateReports() = runBlocking {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        val application = activity.application
        val entry = EntryPointAccessors.fromApplication(application, MockEntryPoint::class.java)
        val scenario = entry.scenario()
        val auth = entry.authClient()
        val repository = entry.repository()
        val first = MockAdMobFixtures.account
        val token = requireNotNull(auth.initialAccessToken)
        val date = march11(first.reportingTimeZone)
        repository.refreshHome(token, first.name, date, date)
        repository.setRevenueTarget(first.name, amountMicros = 10_000_000L, rangeDays = 7)
        val old = entry.cache().read()
        assertEquals(old, MockAdMobBackend(MockScenario(application)).restoreSnapshot(old))

        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        var requests = 0
        scenario.beforeReport = {
            if (++requests == 2) started.complete(Unit)
            resume.await()
        }
        val pending = launch { repository.refreshStatisticsReport(token, first.name, date, date) }
        withTimeout(10_000L) { started.await() }
        scenario.beforeReport = null
        auth.signOut()
        entry.authSession().clear()
        repository.signOut()
        assertEquals(CachedAdMobSnapshot(), entry.cache().read())
        val signedOut = MockScenario(application)
        assertNull(MockAuthClient(signedOut).initialAccessToken)
        assertEquals(CachedAdMobSnapshot(), MockAdMobBackend(signedOut).restoreSnapshot(old))

        scenario.secondUser = true
        scenario.cancelAuthorization = true
        val cancelledUser = auth.signIn(activity, method = GoogleSignInMethod.Button)
        val cancelled = runCatching { auth.requestAdMobAuthorization(activity, cancelledUser.id) }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        assertNull(MockAuthClient(MockScenario(application)).initialAccessToken)
        scenario.cancelAuthorization = false
        val user = auth.signIn(activity, method = GoogleSignInMethod.Button)
        val accepted = auth.requestAdMobAuthorization(activity, user.id) as AdMobAuthorizationResult.AccessToken
        entry.authSession().setAccessToken(accepted.value)
        repository.discoverAccounts(signedInUser = user, accessToken = accepted.value)
        val next = MockAdMobFixtures.secondAccount
        repository.selectAccount(next.name, accepted.value)
        val nextDate = march11(next.reportingTimeZone)
        repository.refreshHome(accepted.value, next.name, nextDate, nextDate)
        val current = entry.cache().read()
        assertEquals(listOf(next), current.accounts)
        assertEquals("EUR", current.homeReports.single().currencyCode)
        assertTrue(current.revenueTargets.isEmpty())

        resume.complete(Unit)
        pending.join()
        assertEquals(current, repository.snapshot.value)
        assertEquals(current, entry.cache().read())
        val restarted = MockAdMobBackend(MockScenario(application))
        assertEquals(current, restarted.restoreSnapshot(current))
        val stale = restarted.restoreSnapshot(old)
        assertEquals(next, stale.selectedAccount)
        assertTrue(stale.homeReports.isEmpty() && stale.statisticsReports.isEmpty() && stale.revenueTargets.isEmpty())
    }
}
