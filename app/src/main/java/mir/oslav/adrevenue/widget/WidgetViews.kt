package mir.oslav.adrevenue.widget

import android.app.PendingIntent
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.icu.text.CompactDecimalFormat
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.text.DecimalFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Currency
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.ui.stats.formatStatisticsUpdatedAt

internal fun widgetViews(
    context: Context,
    state: WidgetState,
    widthDp: Int,
    heightDp: Int,
    open: PendingIntent,
    refresh: PendingIntent,
): RemoteViews = WidgetLayout(context, widthDp, heightDp).render(state, open, refresh)

private class WidgetLayout(
    private val context: Context,
    private val width: Int,
    private val height: Int,
) {
    private val configuration = context.resources.configuration
    private val locale = configuration.locales[0]
    private val density = context.resources.displayMetrics.density
    private val scale = configuration.fontScale.coerceAtLeast(1f)
    private val small = width < 100
    private val compact = small && (width < 70 || height < 124)
    private val inset = when {
        small -> 5
        width < 210 -> 9
        else -> 12
    }
    private val inner = width - 2 * inset
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val compactNumbers by lazy {
        CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT)
    }
    private val views = remote(if (compact) R.layout.widget_compact else R.layout.widget_report)
    private fun remote(layout: Int) = RemoteViews(context.packageName, layout)
    private fun dp(value: Int) = (value * density).roundToInt()
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    fun render(state: WidgetState, open: PendingIntent, refresh: PendingIntent): RemoteViews {
        val ready = state as? WidgetState.Ready
        val refreshable = ready != null || state == WidgetState.Unavailable
        val button = refreshable && (width >= 166 && height >= 52 || width >= 108 && height >= 100)
        val square = button && width < 166
        val rowHeight = (44 * scale).roundToInt()
        val columns = when {
            width >= 435 * scale -> 6
            width >= 365 * scale && height < 58 + 2 * rowHeight -> 5
            width >= 210 * scale -> 3
            width >= 154 * scale -> 2
            else -> 1
        }
        val rows = if (compact || ready?.report?.row == null) 0 else {
            val header = when {
                square -> 100
                small -> 76
                else -> 58
            }
            ((height - header) / rowHeight).coerceIn(0, 6 / columns)
        }
        val available = height - rows * rowHeight
        val amountWidth = inner - if (button && !square) 48 else 0
        val titleWidth = inner - if (button) 48 else 0
        val details = available >= 75 || small
        val titleSize = if (small && height < 50) 9 else if (small) 11 else if (available < 88) 12 else 14
        val amountSize = when {
            small && height < 50 -> 11
            small -> if (height >= 75) 22 else 16
            available < 75 -> if (height < 50) 18 else 27
            square -> 25
            available < 112 -> 31
            else -> 40
        }
        views.setOnClickPendingIntent(android.R.id.background, open)
        views.setViewPadding(android.R.id.background, dp(inset), 0, dp(inset), 0)
        if (!compact) {
            views.setViewVisibility(R.id.widget_refresh, if (button) View.VISIBLE else View.GONE)
            views.setOnClickPendingIntent(R.id.widget_refresh, refresh)
            val checking = ready?.refreshing == true
            views.setBoolean(R.id.widget_refresh, "setEnabled", !checking)
            views.setInt(R.id.widget_refresh, "setImageAlpha", if (checking) 128 else 255)
            views.setContentDescription(
                R.id.widget_refresh, text(if (checking) R.string.home_refreshing else R.string.home_refresh),
            )
            views.setViewVisibility(R.id.widget_metrics, if (rows > 0) View.VISIBLE else View.GONE)
            views.removeAllViews(R.id.widget_metrics)
            views.setViewPadding(R.id.widget_header, 0, 0, 0, if (rows > 0) dp(4) else 0)
            val end = if (button) dp(48) else 0
            val top = if (square) dp(15) else 0
            val rtl = configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
            views.setViewPadding(R.id.widget_date, if (rtl) end else 0, top, if (rtl) 0 else end, top)
            val gap = if (square) 0 else end
            views.setViewPadding(R.id.widget_amount, if (rtl) gap else 0, 0, if (rtl) 0 else gap, 0)
        }

        val title: String
        val amount: Reading
        val status: String
        val description: String
        if (ready != null) {
            val report = ready.report
            val zone = adMobReportTimeZone(report.reportingTimeZone)
            val skeleton = if (titleWidth < 42) "Md" else "MMMd"
            val day = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
                .apply { timeZone = zone }.format(Date(report.dateEpochMillis))
            val time = SimpleDateFormat(if (width >= 250) "HH:mm z" else "HH:mm", locale).apply { timeZone = zone }
                .format(Date(report.refreshedAtEpochMillis))
            val checked = when {
                report.dataDelayed -> text(R.string.widget_delayed_time, time)
                ready.refreshing -> text(R.string.widget_checking)
                ready.stale -> text(R.string.widget_stale_time, time)
                else -> text(R.string.widget_checked, time)
            }
            val short = when {
                report.dataDelayed -> text(R.string.widget_delayed)
                ready.refreshing -> text(R.string.widget_checking)
                ready.stale -> text(R.string.widget_stale)
                else -> time
            }
            title = when {
                !details -> text(R.string.widget_day_and_status, day, if (titleWidth >= 148) checked else short)
                titleWidth >= 175 -> text(R.string.widget_estimate_day, day)
                else -> day
            }
            status = if (!details) "" else if (small) short else checked
            amount = report.row?.estimatedEarningsMicros?.let { money(it.toDouble(), report.currencyCode) }
                ?: Reading(text(if (report.row == null) R.string.home_no_data else R.string.home_not_loaded))
            val timestamp = formatStatisticsUpdatedAt(report.refreshedAtEpochMillis, report.reportingTimeZone)
            val spoken = when {
                report.dataDelayed -> text(R.string.report_delayed, timestamp)
                ready.stale -> text(R.string.widget_stale_time, timestamp)
                else -> text(R.string.widget_checked, timestamp)
            }
            val metrics = if (rows > 0) metrics(ready, columns, rows) else ""
            description = text(
                R.string.widget_summary, text(R.string.home_metric_estimated_earnings), amount.full,
                spoken, metrics,
            )
        } else {
            val (action, hint) = when (state) {
                WidgetState.SignedOut -> R.string.widget_sign_in to R.string.widget_sign_in_hint
                WidgetState.ChoosePublisher -> R.string.widget_choose to R.string.widget_choose_hint
                WidgetState.Reconnect -> R.string.account_reconnect to R.string.widget_reconnect_hint
                WidgetState.Loading -> R.string.widget_loading to R.string.home_waiting
                else -> R.string.home_not_loaded to R.string.widget_unavailable_hint
            }
            title = when {
                small && state == WidgetState.Reconnect -> text(R.string.widget_expired)
                small -> ""
                square -> text(R.string.widget_retry)
                else -> text(R.string.widget_name)
            }
            val short = when (state) {
                WidgetState.ChoosePublisher -> R.string.widget_choose_short
                WidgetState.Unavailable -> R.string.widget_retry
                WidgetState.Reconnect -> if (small) R.string.widget_sign_in else action
                else -> action
            }
            amount = Reading(text(action), text(short))
            status = if (details && !small && state != WidgetState.Loading) text(hint) else ""
            description = text(hint)
        }
        views.setContentDescription(android.R.id.background, description)
        views.label(R.id.widget_date, Reading(title), titleWidth, titleSize)
        views.label(R.id.widget_amount, amount, amountWidth, amountSize, medium = true)
        val lines = if (ready == null && available >= 95 && !small) 2 else 1
        views.setInt(R.id.widget_status, "setMaxLines", lines)
        views.label(R.id.widget_status, Reading(status), inner * lines, if (small) 10 else 12)
        return views
    }

    private fun metrics(ready: WidgetState.Ready, columns: Int, rows: Int): String {
        val report = ready.report
        val row = requireNotNull(report.row)
        val integers = NumberFormat.getIntegerInstance(locale)
        fun count(value: Long?) = value?.takeIf { it >= 0 }?.let {
            Reading(integers.format(it), compactNumbers.format(it))
        }
        val ecpm = row.impressions?.takeIf { it > 0L }?.let { impressions ->
            row.estimatedEarningsMicros?.let { money(it * 1000.0 / impressions, report.currencyCode) }
        }
        val percent = NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2 }
        fun rate(value: Double?) = value?.takeIf { it in 0.0..1.0 }?.let {
            if (it > 0 && it < 0.0001) Reading(text(R.string.widget_under, percent.format(0.0001)))
            else Reading(percent.format(it))
        }
        val clickThrough = row.impressions?.takeIf { it > 0 }?.let { impressions ->
            row.clicks?.toDouble()?.div(impressions)
        }
        val fields = listOf(
            R.string.home_metric_impressions to count(row.impressions),
            R.string.widget_requests to count(row.adRequests),
            R.string.home_metric_ecpm to ecpm,
            R.string.home_metric_clicks to count(row.clicks),
            R.string.home_metric_match_rate to rate(row.matchRate.takeIf { row.adRequests != 0L }),
            R.string.widget_ctr to rate(clickThrough),
        ).take(rows * columns)
        val panelPadding = when {
            small -> 4
            columns == 1 -> 7
            else -> 9
        }
        for (group in fields.chunked(columns)) {
            val line = remote(R.layout.widget_row)
            line.setViewPadding(R.id.widget_row, dp(panelPadding), dp(4), dp(panelPadding), dp(4))
            val cellWidth = (inner - panelPadding * 2) / group.size - 3
            for ((name, value) in group) {
                val cell = remote(R.layout.widget_metric)
                cell.label(R.id.widget_label, Reading(text(name)), cellWidth, 12)
                cell.label(R.id.widget_value, value ?: Reading(text(R.string.widget_missing)), cellWidth, 16, medium = true)
                line.addView(R.id.widget_row, cell)
            }
            views.addView(R.id.widget_metrics, line)
        }
        return fields.joinToString(". ") { (name, value) ->
            text(R.string.day_metric, text(name), value?.full ?: text(R.string.day_missing_metric))
        }
    }

    private fun money(micros: Double, code: String): Reading {
        val amount = micros / 1_000_000.0
        val currency = runCatching { Currency.getInstance(code) }.getOrNull()
        val format = if (currency == null) NumberFormat.getNumberInstance(locale)
            else NumberFormat.getCurrencyInstance(locale).apply { this.currency = currency }
        format.minimumFractionDigits = 2
        format.maximumFractionDigits = 2
        if (amount != 0.0 && abs(amount) < 0.01) {
            val message = if (amount > 0) R.string.widget_under else R.string.widget_negative_under_cent
            return Reading(text(message, format.format(0.01)))
        }
        val full = format.format(amount)
        if (format !is DecimalFormat || abs(amount) < 1_000) return Reading(full)
        val number = compactNumbers.format(abs(amount))
        val short = if (amount < 0) format.negativePrefix + number + format.negativeSuffix
            else format.positivePrefix + number + format.positiveSuffix
        return Reading(full, short)
    }

    // RemoteViews must also fit on API 24–25, before TextView gained autosizing.
    private fun RemoteViews.label(id: Int, reading: Reading, space: Int, size: Int, medium: Boolean = false) {
        setViewVisibility(id, if (reading.full.isEmpty()) View.GONE else View.VISIBLE)
        if (reading.full.isEmpty()) return
        paint.typeface = if (medium) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
        paint.textSize = 100f
        fun fit(value: String) = 98f * space / paint.measureText(value).coerceAtLeast(1f)
        val value = if (fit(reading.full) < size * 0.7f) reading.short else reading.full
        val heightLimit = if (height < 75) 1f else 1.15f
        val font = minOf(size * scale, size * heightLimit, fit(value)).coerceAtLeast(9f)
        setTextViewText(id, value)
        setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, font)
    }

    private data class Reading(val full: String, val short: String = full)
}
