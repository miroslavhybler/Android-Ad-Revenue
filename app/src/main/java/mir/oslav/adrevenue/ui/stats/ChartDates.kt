package mir.oslav.adrevenue.ui.stats

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.roundToInt
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.core.adMobReportTimeZone

@Composable
private fun rememberDateLabels(viewport: ChartViewportState, zone: String, monthly: Boolean): List<String> {
    val locale = LocalConfiguration.current.locales[0]
    return remember(viewport, zone, monthly, locale) {
        val pattern = if (monthly) "LLL" else DateFormat.getBestDateTimePattern(locale, "MMMd")
        val formatter = SimpleDateFormat(pattern, locale).apply { timeZone = adMobReportTimeZone(zone) }
        viewport.dates.map { formatter.format(Date(it)) }
    }
}

/** Measure once per calendar, even while the plot width and zoom change. */
@Composable
internal fun rememberChartDates(
    viewport: ChartViewportState,
    zone: String,
    monthly: Boolean,
    style: TextStyle,
): ChartDates {
    val labels = rememberDateLabels(viewport, zone, monthly)
    val measurer = rememberTextMeasurer()
    return remember(labels, measurer, style) {
        ChartDates(labels.map { measurer.measure(text = it, style = style) })
    }
}

internal class ChartDates(private val labels: List<TextLayoutResult>) {
    private val widest = labels.maxOf { it.size.width }
    val height = labels.maxOf { it.size.height }

    fun draw(scope: DrawScope, viewport: ChartViewportState, rtl: Boolean) = with(scope) {
        val visible = viewport.visible
        val gap = 4.dp.toPx()
        var count = minOf(visible.count(), (size.width / (widest + gap)).toInt().coerceAtLeast(1))
        fun indexAt(i: Int): Int {
            val fraction = if (count == 1) 0.5f else i.toFloat() / (count - 1)
            val offset = ((visible.last - visible.first) * fraction).roundToInt()
            return if (rtl) visible.last - offset else visible.first + offset
        }
        fun left(index: Int): Float {
            val width = labels[index].size.width
            return (viewport.xFraction(index, rtl) * size.width - width / 2f)
                .coerceIn(0f, (size.width - width).coerceAtLeast(0f))
        }
        // Prefer fewer evenly spaced dates to dropping the first or last label.
        while ((1 until count).any { i ->
                val previous = indexAt(i - 1)
                left(previous) + labels[previous].size.width + gap > left(indexAt(i))
            }
        ) count--
        repeat(count) { i ->
            val index = indexAt(i)
            val label = labels[index]
            drawText(label, topLeft = Offset(left(index), size.height - label.size.height))
        }
    }
}

@Composable
internal fun ChartZoomControls(
    modifier: Modifier = Modifier,
    viewport: ChartViewportState,
    prefix: String,
    zone: String,
    cursor: Int? = viewport.selectedIndex,
) {
    if (!viewport.zoomable) return
    val visible = viewport.visible
    val labels = rememberDateLabels(viewport, zone, monthly = false)
    val days = pluralStringResource(R.plurals.chart_days, visible.count(), visible.count())
    val window = if (viewport.zoomed) {
        val dates = stringResource(R.string.statistics_date_range, labels[visible.first], labels[visible.last])
        stringResource(R.string.chart_window, dates, days)
    } else days
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = window,
            modifier = Modifier.weight(1f).testTag("$prefix-window"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (viewport.zoomed) {
            TextButton(onClick = viewport::reset, modifier = Modifier.testTag("$prefix-zoom-reset")) {
                Text(stringResource(R.string.chart_reset))
            }
        }
        IconButton(
            modifier = Modifier.size(48.dp).testTag("$prefix-zoom-out"),
            enabled = viewport.zoomed,
            onClick = { viewport.zoom(inward = false, cursor = cursor) },
        ) {
            Icon(Icons.Outlined.ZoomOut, contentDescription = stringResource(R.string.chart_zoom_out))
        }
        IconButton(
            modifier = Modifier.size(48.dp).testTag("$prefix-zoom-in"),
            enabled = viewport.canZoomIn,
            onClick = { viewport.zoom(inward = true, cursor = cursor) },
        ) {
            Icon(Icons.Outlined.ZoomIn, contentDescription = stringResource(R.string.chart_zoom_in))
        }
    }
}
