package mir.oslav.adrevenue.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.descendants
import androidx.test.core.app.ApplicationProvider
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedWidgetReport
import mir.oslav.adrevenue.data.cache.widgetDayStart
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.AdMobReportRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetViewsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val account = MockAdMobFixtures.account
    private val now = MockAdMobFixtures.anchorMillis
    private val today = widgetDayStart(now, account.reportingTimeZone)
    private val row = AdMobReportRow(
        dateLabel = "2026-03-11", dateEpochMillis = today, estimatedEarningsMicros = 8_340_000L,
        impressions = 10_425, adRequests = 12_120, clicks = 104, matchRate = 0.95, impressionRpmMicros = 800_000L,
    )
    private val report = CachedWidgetReport(account.name, today, account.reportingTimeZone, "USD", now, row, false)
    private val snapshot = CachedAdMobSnapshot(
        signedInUser = MockAdMobFixtures.user, accounts = listOf(account), selectedAccountName = account.name,
        widgetReport = report,
    )
    private val ready = WidgetState.Ready(report, stale = false, refreshing = false)

    @Test
    fun signedOutExpiredAndMismatchedAccountsNeverExposeTheSavedAmount() {
        fun CachedAdMobSnapshot.state() = widgetState(now, reconnectRequired = false, refreshing = false)
        assertEquals(WidgetState.SignedOut, snapshot.copy(signedInUser = null).state())
        assertEquals(WidgetState.ChoosePublisher, snapshot.copy(selectedAccountName = null).state())
        assertEquals(WidgetState.Reconnect, snapshot.copy(widgetNeedsReconnect = true).state())
        assertEquals(WidgetState.Reconnect, snapshot.widgetState(now, reconnectRequired = true, refreshing = true))
        assertEquals(WidgetState.Unavailable, snapshot.copy(widgetReport = report.copy(accountName = "another")).state())
        assertEquals(WidgetState.Unavailable, snapshot.copy(widgetReport = report.copy(currencyCode = "EUR")).state())
        assertEquals(WidgetState.Unavailable, snapshot.copy(widgetReport = report.copy(reportingTimeZone = "UTC")).state())
        assertEquals(ready, snapshot.state())
        assertEquals(ready.copy(stale = true), snapshot.copy(widgetRefreshFailed = true).state())
        assertEquals(ready.copy(stale = true), snapshot.widgetState(now + 7_200_000, false, false))
        // Midnight in UTC is still March 11 in the publisher's reporting zone.
        val nextMidnight = today + 86_400_000
        assertEquals(ready.copy(stale = true), snapshot.widgetState(nextMidnight - 1, false, false))
        assertEquals(WidgetState.Unavailable, snapshot.widgetState(nextMidnight, false, false))
        assertEquals(WidgetState.Loading, snapshot.widgetState(nextMidnight, false, true))
    }

    private fun render(state: WidgetState, width: Int, height: Int, exact: Boolean = false): View {
        val options = Bundle().apply {
            if (exact) {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(width.toFloat(), height.toFloat())))
            } else {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
            }
        }
        val root = FrameLayout(context)
        val view = revenueWidgetViews(context, state, options).apply(context, root)
        root.addView(view)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, width, height)
        return view
    }

    @Test
    fun resizingRetainsEarningsAndAddsMetricsAndSeparateRefreshAction() {
        val sizes = listOf(40 to 40, 55 to 55, 78 to 182, 115 to 55, 115 to 110, 250 to 110, 180 to 250, 330 to 210)
        for ((width, height) in sizes) {
            val view = render(ready, width, height, exact = width > 200)
            val amount = view.findViewById<TextView>(R.id.widget_amount)
            assertEquals("$8.34", amount.text.toString())
            assertEquals("Amount clipped at ${width}x$height", 0, amount.layout.getEllipsisCount(0))
            assertTrue(view.findViewById<TextView>(R.id.widget_date).text.contains("11"))
            if (width >= 210 || height > 175) {
                assertTrue(view.findViewById<View>(R.id.widget_metrics).visibility == View.VISIBLE)
                val labels = view.findViewById<android.view.ViewGroup>(R.id.widget_metrics).descendants
                    .filterIsInstance<TextView>().map { it.text.toString() }.toList()
                assertTrue(labels.toString(), labels.containsAll(listOf("Impressions", "Requests")))
                if (width >= 210) assertTrue(labels.toString(), labels.containsAll(listOf("eCPM", "$0.80")))
                if (width == 330) assertTrue(labels.toString(), labels.containsAll(listOf("CTR", "1%")))
            }
            if (width >= 108 && height >= 100) {
                assertTrue(view.findViewById<View>(R.id.widget_refresh).performClick())
                assertEquals(RevenueWidgetProvider::class.java.name, shadowOf(context).broadcastIntents.last().component?.className)
            }
            assertTrue(view.performClick())
            assertEquals(OpenToday, shadowOf(context).nextStartedActivity.action)
        }
    }

    @Test
    fun failedAndDelayedRefreshesAreVisibleAndCheckingDisablesOnlyTheRefreshButton() {
        fun status(state: WidgetState.Ready) =
            render(state, 300, 180).findViewById<TextView>(R.id.widget_status).text.toString()
        assertTrue(status(ready).startsWith("Checked 12:24"))
        assertTrue(status(ready.copy(stale = true)).startsWith("Stale"))
        assertTrue(status(ready.copy(report = report.copy(dataDelayed = true))).startsWith("Delayed"))
        val view = render(ready.copy(refreshing = true), 300, 180)
        assertFalse(view.findViewById<View>(R.id.widget_refresh).isEnabled)
        assertTrue(view.performClick())
    }

    @Test
    fun sessionPromptsReplaceFiguresAndMissingReadingsAreNotZero() {
        for (state in listOf(WidgetState.SignedOut, WidgetState.Reconnect, WidgetState.ChoosePublisher, WidgetState.Unavailable)) {
            val view = render(state, 250, 110)
            assertTrue(view.performClick())
            assertFalse(view.contentDescription.toString().contains("$8.34"))
            if (state == WidgetState.SignedOut) assertTrue(view.contentDescription.toString().contains("sign in", true))
            if (state == WidgetState.Reconnect) assertTrue(view.contentDescription.toString().contains("expired", true))
        }
        fun amount(row: AdMobReportRow?) = render(ready.copy(report = report.copy(row = row)), 250, 110)
            .findViewById<TextView>(R.id.widget_amount).text.toString()
        assertFalse(amount(null).contains("$0.00"))
        assertEquals("$0.00", amount(row.copy(estimatedEarningsMicros = 0)))
    }
}
