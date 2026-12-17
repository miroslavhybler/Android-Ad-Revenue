package mir.oslav.adrevenue.data

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import mir.oslav.adrevenue.core.PublisherClock
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures

/** Per-application inputs for unattended mock journeys. All switches default to complete data. */
@Singleton
class MockScenario @Inject constructor() : PublisherClock, NetworkMonitor {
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
    @Volatile var omitDay: Int? = null // Number of calendar days before today.
    @Volatile var omitRequestsDay: Int? = null // Calendar days before the fixed March 11 anchor.
    @Volatile var legacyRequests = false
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
}
