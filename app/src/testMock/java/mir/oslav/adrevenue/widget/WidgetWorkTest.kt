package mir.oslav.adrevenue.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mir.oslav.adrevenue.di.MockEntryPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetWorkTest {
    private val context = RuntimeEnvironment.getApplication()
    private val widgets = AppWidgetManager.getInstance(context)
    private val entry = EntryPointAccessors.fromApplication(context, MockEntryPoint::class.java)
    private val scenario = entry.scenario()
    private val snapshot get() = entry.repository().snapshot.value

    private fun place(id: Int) {
        shadowOf(widgets).bindAppWidgetId(id, ComponentName(context, RevenueWidgetProvider::class.java))
    }

    private suspend fun worker(attempt: Int = 0, periodic: Boolean = true) =
        TestListenableWorkerBuilder<RevenueWidgetWorker>(
            context,
            tags = if (periodic) listOf(WidgetWork.Periodic) else emptyList(),
            runAttemptCount = attempt,
        ).build().doWork()

    @Test
    fun twoWidgetsShareOneScheduleAndATapRefreshesBothUntilDisabled() = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val work = WorkManager.getInstance(context)
        val provider = RevenueWidgetProvider()
        fun jobs(name: String) = work.getWorkInfosForUniqueWork(name).get(5, TimeUnit.SECONDS)
        suspend fun awaitRefresh() = withTimeout(15_000) {
            while (true) {
                shadowOf(Looper.getMainLooper()).idle()
                val jobs = jobs(WidgetWork.Immediate)
                if (jobs.isNotEmpty() && jobs.all { it.state.isFinished }) {
                    assertTrue(jobs.all { it.state == WorkInfo.State.SUCCEEDED })
                    break
                }
                delay(10)
            }
        }

        assertTrue(jobs(WidgetWork.Periodic).isEmpty())
        assertTrue(jobs(WidgetWork.Immediate).isEmpty())
        try {
            for (id in 1..2) {
                place(id)
                provider.onUpdate(context, widgets, intArrayOf(id))
                awaitRefresh()
            }
            val hourly = jobs(WidgetWork.Periodic).single()
            assertEquals(WorkInfo.State.ENQUEUED, hourly.state)
            assertEquals(NetworkType.NOT_REQUIRED, hourly.constraints.requiredNetworkType)
            assertEquals(TimeUnit.HOURS.toMillis(1), hourly.periodicityInfo?.repeatIntervalMillis)
            assertNotNull(snapshot.widgetReport?.row)

            val requests = AtomicInteger()
            scenario.beforeReport = { requests.incrementAndGet() }
            scenario.nowMillis += 60_000
            provider.onReceive(context, Intent("mir.oslav.adrevenue.widget.REFRESH"))
            awaitRefresh()
            assertEquals(1, requests.get())
            assertEquals(scenario.nowMillis, snapshot.widgetReport?.refreshedAtEpochMillis)
            for (id in 1..2) assertNotNull(shadowOf(widgets).getViewFor(id))
            scenario.setOnline(false)
            scenario.nowMillis += TimeUnit.DAYS.toMillis(1)
            assertEquals(Result.success(), worker())
            assertEquals(1, requests.get())
            assertEquals(NetworkType.CONNECTED, jobs(WidgetWork.Connected).single().constraints.requiredNetworkType)
            for (id in 1..2) {
                val view = requireNotNull(shadowOf(widgets).getViewFor(id))
                assertTrue(view.contentDescription.toString().contains("try again"))
            }
        } finally {
            provider.onDisabled(context)
        }
        assertEquals(WorkInfo.State.CANCELLED, jobs(WidgetWork.Periodic).single().state)
        assertEquals(WorkInfo.State.CANCELLED, jobs(WidgetWork.Connected).single().state)
        assertTrue(jobs(WidgetWork.Immediate).none { !it.state.isFinished })
    }

    @Test
    fun workerSkipsAbsentWidgetsAndSignedOutUsersAndOnlyRetriesTransientPeriodicFailuresOnce() = runBlocking {
        val requests = AtomicInteger()
        scenario.beforeReport = { requests.incrementAndGet() }
        assertEquals(Result.success(), worker())
        assertEquals(0, requests.get())

        place(1)
        assertEquals(Result.success(), worker())
        val good = requireNotNull(snapshot.widgetReport)
        scenario.fail = true
        assertEquals(Result.retry(), worker())
        assertEquals(Result.failure(), worker(attempt = 1))
        assertEquals(Result.failure(), worker(periodic = false))
        assertTrue(snapshot.widgetRefreshFailed)
        assertEquals(good, snapshot.widgetReport)

        scenario.fail = false
        scenario.expiredAuthorization = true
        assertEquals(Result.success(), worker())
        assertEquals(WidgetState.Reconnect, snapshot.widgetState(scenario.now(), false, false))
        assertEquals(0, scenario.authorizationAttempts)

        val beforeSignOut = requests.get()
        entry.authClient().signOut()
        entry.repository().signOut()
        assertEquals(Result.success(), worker())
        assertEquals(beforeSignOut, requests.get())
        assertNull(snapshot.widgetReport)
        assertEquals(WidgetState.SignedOut, snapshot.widgetState(scenario.now(), false, false))
    }
}
