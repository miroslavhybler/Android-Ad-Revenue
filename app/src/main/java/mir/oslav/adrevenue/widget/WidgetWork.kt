package mir.oslav.adrevenue.widget

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import mir.oslav.adrevenue.data.network.AdMobApiException

internal object WidgetWork {
    const val Periodic = "revenue-widget-hourly"
    const val Immediate = "revenue-widget-refresh"
    const val Connected = "revenue-widget-on-reconnect"

    fun schedule(context: Context) {
        // Even when offline, re-evaluate the publisher date and the age of the result.
        val hourly = PeriodicWorkRequestBuilder<RevenueWidgetWorker>(1, TimeUnit.HOURS)
            .addTag(Periodic)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.MINUTES)
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(Periodic, ExistingPeriodicWorkPolicy.KEEP, hourly)
    }

    fun whenConnected(context: Context) {
        val request = OneTimeWorkRequestBuilder<RevenueWidgetWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(Connected, ExistingWorkPolicy.KEEP, request)
    }

    fun refresh(context: Context) {
        // A tap should give feedback even offline. Repeated taps share the same work.
        WorkManager.getInstance(context).enqueueUniqueWork(
            Immediate, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<RevenueWidgetWorker>().build(),
        )
    }

    fun cancel(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork(Periodic)
        manager.cancelUniqueWork(Immediate)
        manager.cancelUniqueWork(Connected)
    }
}

class RevenueWidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (applicationContext.revenueWidgetIds().isEmpty()) return Result.success()
        return try {
            val controller = widgetController(applicationContext)
            if (controller.isOnline()) {
                controller.refresh()
            } else {
                controller.render()
                if (controller.hasPublisher()) WidgetWork.whenConnected(applicationContext)
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // Periodic work will try again on schedule. Do not retry quota or
            // permission errors in a tight loop or block the next explicit tap.
            val transient = failure !is AdMobApiException || failure.responseCode >= 500
            if (WidgetWork.Periodic in tags && transient && runAttemptCount < 1) Result.retry()
            else Result.failure()
        }
    }
}
