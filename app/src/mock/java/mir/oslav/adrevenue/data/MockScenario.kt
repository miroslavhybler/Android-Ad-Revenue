package mir.oslav.adrevenue.data

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import mir.oslav.adrevenue.core.PublisherClock
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.SignedInUser

private const val MOCK_IDENTITY = "identity"
private const val SIGNED_OUT = "signed-out"
private const val STUDIO = "studio"

/** Per-application inputs for unattended mock journeys. All switches default to complete data. */
@Singleton
class MockScenario private constructor(
    private val preferences: SharedPreferences?,
) : PublisherClock, NetworkMonitor {
    // Plain JVM fixtures are independent. Only the installed mock app remembers a session.
    constructor() : this(null)

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        context.getSharedPreferences("mock-session", Context.MODE_PRIVATE),
    )

    private val studio = SignedInUser(id = "studio@example.com", displayName = "Studio")
    @Volatile
    internal var signedInUser = when (preferences?.getString(MOCK_IDENTITY, null)) {
        SIGNED_OUT -> null
        STUDIO -> studio
        else -> MockAdMobFixtures.user
    }
        private set

    @Volatile var secondUser = signedInUser == studio
    @Volatile var expiredAuthorization = false
    @Volatile var expiredDiscovery = false
    @Volatile var expiredSelection = false
    @Volatile var consentRequest: android.app.PendingIntent? = null
    @Volatile var cancelAuthorization = false
    @Volatile var failAuthorization = false
    private val attempts = AtomicInteger()
    val authorizationAttempts: Int get() = attempts.get()

    internal fun recordAuthorization() = attempts.incrementAndGet()
    internal fun selectedUser() = if (secondUser) studio else MockAdMobFixtures.user

    internal suspend fun saveSession(user: SignedInUser?) {
        // This marker contains no credentials. Default to the developer only on a fresh install.
        val marker = when (user) {
            null -> SIGNED_OUT
            studio -> STUDIO
            else -> null
        }
        if (preferences != null) withContext(Dispatchers.IO) {
            check(preferences.edit().putString(MOCK_IDENTITY, marker).commit())
        }
        signedInUser = user
    }

    private val time = MutableStateFlow(MockAdMobFixtures.anchorMillis)
    var nowMillis: Long
        get() = time.value
        set(value) { time.value = value }

    override suspend fun awaitBoundary(now: Long, boundary: Long) {
        time.first { it >= boundary || it < now }
    }

    @Volatile var appCount = 5
    @Volatile var multiplePublishers = false
    @Volatile var detailDeltaMicros = 0L
    @Volatile var detailDeltaFrequency = DetailDeltaFrequency.Once
    @Volatile var omitDay: Int? = null // Number of calendar days before today.
    @Volatile var omitRequestsDay: Int? = null // Calendar days before the fixed March 11 anchor.
    @Volatile var legacyRequests = false
    @Volatile var delayedSummary = false
    @Volatile var zeroImpressions = false
    @Volatile var metricExample = false
    @Volatile var sparseApp = false
    @Volatile var reverseEarnings = false
    @Volatile var weeklyChanges = false
    @Volatile var zeroApp = false
    @Volatile var missingMetric = false
    @Volatile var empty = false
    @Volatile var fail = false
    @Volatile var beforeReport: (suspend (start: Long?) -> Unit)? = null

    private val _online = MutableStateFlow(true)
    override val isOnline = _online.asStateFlow()

    override fun now() = nowMillis

    fun setOnline(online: Boolean) {
        _online.value = online
    }

    enum class DetailDeltaFrequency { Once, Daily, Monthly }
}
