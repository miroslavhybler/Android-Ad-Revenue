package mir.oslav.adrevenue.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mir.oslav.adrevenue.core.PublisherClock
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.auth.AdMobAuthClient
import mir.oslav.adrevenue.data.auth.AdMobAuthSession

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface WidgetEntryPoint {
    fun controller(): WidgetController
}

internal fun widgetController(context: Context): WidgetController =
    EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java).controller()

/** All widget instances follow the same selected publisher and share one request. */
@Singleton
internal class WidgetController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: AdMobRepository,
    private val auth: AdMobAuthClient,
    private val session: AdMobAuthSession,
    private val clock: PublisherClock,
    network: NetworkMonitor,
) {
    private val online = network.isOnline.catch { emit(false) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observer: Job? = null
    private val rendering = Mutex()
    private val refresh = Mutex()

    suspend fun isOnline(): Boolean = online.first()

    fun hasPublisher(): Boolean = repository.snapshot.value.selectedAccount != null

    @Synchronized
    fun observe() {
        if (observer?.isActive == true) return
        observer = scope.launch {
            // Foreground account changes, sign-out and reports must reach the launcher
            // even when the next scheduled background check is still an hour away.
            repository.snapshot.combine(session.reconnectRequired) { snapshot, reconnect ->
                snapshot.widgetState(clock.now(), reconnect, refreshing = false)
            }.distinctUntilChanged().collect { render() }
        }
    }

    @Synchronized
    fun stop() {
        observer?.cancel()
        observer = null
    }

    suspend fun refresh() {
        if (!refresh.tryLock()) return
        try {
            render()
            repository.refreshWidget(auth)
        } finally {
            refresh.unlock()
            withContext(NonCancellable) { render() }
        }
    }

    suspend fun render() = rendering.withLock {
        val ids = context.revenueWidgetIds()
        if (ids.isEmpty()) return@withLock
        // Read inside the lock. A queued notification for a previous account must
        // never repaint its numbers after a sign-out or a publisher change.
        val current = try {
            repository.ensureRestored()
            repository.snapshot.value.widgetState(clock.now(), session.reconnectRequired.value, refresh.isLocked)
        } catch (_: IOException) {
            WidgetState.Unavailable
        }
        val state = if (current is WidgetState.Ready && !current.stale && !isOnline()) {
            current.copy(stale = true)
        } else current
        val manager = AppWidgetManager.getInstance(context)
        for (id in ids) {
            val views = revenueWidgetViews(context, state, manager.getAppWidgetOptions(id))
            manager.updateAppWidget(id, views)
        }
    }
}
