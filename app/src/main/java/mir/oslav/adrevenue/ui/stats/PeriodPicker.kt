package mir.oslav.adrevenue.ui.stats

import android.icu.text.DateIntervalFormat
import android.icu.util.DateInterval
import android.icu.util.TimeZone
import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import java.util.Locale
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.animateReportChange

private enum class PeriodPart { Picker, Dates, Arrows }

@Composable
internal fun PeriodPicker(
    modifier: Modifier = Modifier,
    state: StatsUiState,
    compact: Boolean,
    onTimeRangeSelected: (StatisticsTimeRange) -> Unit,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
) {
    val fullDate = state.period.dateLabel()
    val locale = LocalConfiguration.current.locales[0]
    val shortDate = remember(state.period, locale) { state.period.compactDateLabel(locale) }
    val dateStyle = MaterialTheme.typography.bodyMedium
    val measurer = rememberTextMeasurer()
    val dateMotion = Modifier.animateReportChange(state.period)
    val collapse by animateFloatAsState(
        targetValue = if (compact) 1f else 0f,
        animationSpec = tween(durationMillis = 240, easing = LinearEasing),
        label = "Period toolbar",
    )

    // Measure both controls before choosing the date text. The same three slots remain composed
    // as the list moves, keeping the menu anchor and accessibility focus in place.
    SubcomposeLayout(modifier = modifier.fillMaxWidth()) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val menu = subcompose(PeriodPart.Picker) {
            RangeMenu(state = state, onTimeRangeSelected = onTimeRangeSelected)
        }.single()
        val arrows = subcompose(PeriodPart.Arrows) {
            Row {
                IconButton(
                    modifier = Modifier.size(48.dp),
                    onClick = onPreviousPeriod,
                    enabled = state.accountName != null,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.statistics_previous_period),
                    )
                }
                IconButton(
                    modifier = Modifier.size(48.dp),
                    onClick = onNextPeriod,
                    enabled = state.canShowNextPeriod,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = stringResource(R.string.statistics_next_period),
                    )
                }
            }
        }.single().measure(loose)
        val picker = menu.measure(loose.copy(maxWidth = (loose.maxWidth - arrows.width).coerceAtLeast(0)))

        val middleWidth = loose.maxWidth - picker.width - arrows.width
        val fits = measurer.measure(
            text = shortDate,
            style = dateStyle,
            softWrap = false,
        ).size.width + 12.dp.roundToPx() <= middleWidth

        // Crossfade before closing the second row, so the full date never clips or moves
        // across a button. Reversing the scroll opens space before revealing it again.
        val progress = if (fits) collapse else 0f
        val fade = FastOutSlowInEasing.transform((progress * 2f).coerceAtMost(1f))
        val shrink = FastOutSlowInEasing.transform((progress * 2f - 1f).coerceAtLeast(0f))
        val inline = fade >= 0.5f
        val dates = subcompose(PeriodPart.Dates) {
            val tag = dateMotion.testTag("stats-report-dates")
            Text(
                text = if (inline) shortDate else fullDate,
                modifier = if (inline) tag.clearAndSetSemantics { contentDescription = fullDate } else tag,
                style = dateStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Only the first text owns the date's semantics and focus throughout the transition.
            if (progress > 0f && progress < 1f) {
                Text(
                    text = if (inline) fullDate else shortDate,
                    modifier = dateMotion.clearAndSetSemantics {},
                    style = dateStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }.map { it.measure(loose) }
        val below = if (inline) dates.getOrNull(1) else dates.first()
        val between = if (inline) dates.first() else dates.getOrNull(1)
        val rowHeight = maxOf(picker.height, arrows.height, between?.height ?: 0)
        val height = rowHeight + lerp(below?.height ?: 0, 0, shrink)
        layout(width = constraints.maxWidth, height = height) {
            picker.placeRelative(0, (rowHeight - picker.height) / 2)
            if (below != null && fade < 1f) {
                below.placeRelativeWithLayer(0, rowHeight) { alpha = 1f - fade }
            }
            if (between != null && fade > 0f) {
                between.placeRelativeWithLayer(
                    x = picker.width + (middleWidth - between.width) / 2,
                    y = (rowHeight - between.height) / 2,
                ) { alpha = fade }
            }
            arrows.placeRelative(constraints.maxWidth - arrows.width, (rowHeight - arrows.height) / 2)
        }
    }
}

@Composable
private fun RangeMenu(
    modifier: Modifier = Modifier,
    state: StatsUiState,
    onTimeRangeSelected: (StatisticsTimeRange) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier = modifier) {
        TextButton(
            modifier = Modifier.heightIn(min = 48.dp).testTag("stats-period"),
            onClick = { open = true },
            enabled = state.accountName != null,
            contentPadding = PaddingValues(8.dp),
        ) {
            RangeTitle(
                modifier = Modifier.weight(1f, fill = false).animateReportChange(state.period),
                range = state.timeRange,
                offset = state.periodOffset,
            )
            Icon(imageVector = Icons.Outlined.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            StatisticsTimeRange.entries.forEach { range ->
                val current = state.timeRange == range && state.periodOffset == 0
                DropdownMenuItem(
                    text = { RangeTitle(range = range) },
                    modifier = Modifier.testTag("stats-period-" + range.name).semantics { selected = current },
                    trailingIcon = {
                        if (current) Icon(imageVector = Icons.Outlined.Check, contentDescription = null)
                    },
                    onClick = {
                        open = false
                        onTimeRangeSelected(range)
                    },
                )
            }
        }
    }
}

@Composable
private fun RangeTitle(modifier: Modifier = Modifier, range: StatisticsTimeRange, offset: Int = 0) {
    // Let the translated label determine the direction of number-leading text in RTL layouts.
    Text(
        text = stringResource(rangeTitle(range, offset)),
        modifier = modifier,
        style = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
    )
}

@StringRes
private fun rangeTitle(range: StatisticsTimeRange, offset: Int = 0): Int = when (range) {
    StatisticsTimeRange.Today -> when (offset) {
        0 -> R.string.statistics_range_today
        -1 -> R.string.home_yesterday
        else -> R.string.stats_past_day
    }
    StatisticsTimeRange.SevenDays -> R.string.home_full_week
    StatisticsTimeRange.Last30 -> if (offset == 0) R.string.home_month else R.string.stats_past_month
    StatisticsTimeRange.Week -> R.string.statistics_range_week
    StatisticsTimeRange.Month -> R.string.statistics_range_month
    StatisticsTimeRange.Quarter -> R.string.statistics_range_quarter
    StatisticsTimeRange.Year -> R.string.statistics_range_year
}

@Composable
internal fun StatisticsPeriod.dateLabel(): String {
    val start = formatStatisticsDate(epochMillis = startDateEpochMillis, reportingTimeZone = reportingTimeZone)
    val end = formatStatisticsDate(epochMillis = endDateEpochMillis, reportingTimeZone = reportingTimeZone)
    return if (start == end) start else stringResource(R.string.statistics_date_range, start, end)
}

internal fun StatisticsPeriod.compactDateLabel(locale: Locale): String {
    val formatter = DateIntervalFormat.getInstance("yMMMd", locale)
    formatter.timeZone = TimeZone.getTimeZone(reportingTimeZone)
    return formatter.format(DateInterval(startDateEpochMillis, endDateEpochMillis))
}
