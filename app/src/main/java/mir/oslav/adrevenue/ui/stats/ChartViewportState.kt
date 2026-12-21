package mir.oslav.adrevenue.ui.stats

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

private const val MinimumDays = 7

/** Calendar slots include gaps and unfinished dates. Publisher days can be 23 or 25 hours long. */
@Stable
internal class ChartViewportState(
    val dates: List<Long>,
    range: StatisticsTimeRange,
    private val scope: CoroutineScope,
) {
    val monthly = range == StatisticsTimeRange.Year
    val zoomable = dates.size > MinimumDays && when (range) {
        StatisticsTimeRange.Month, StatisticsTimeRange.Last30, StatisticsTimeRange.Quarter -> true
        else -> false
    }
    private var start by mutableFloatStateOf(0f)
    var span by mutableFloatStateOf(dates.size.toFloat())
        private set
    val zoomed get() = span < dates.size
    val canZoomIn get() = zoomable && span > MinimumDays
    private var animation: Job? = null
    private var targetDays = dates.size

    // Keep motion continuous inside the gesture. Labels and selections use whole dates.
    val visible by derivedStateOf { start.roundToInt() until (start + span).roundToInt().coerceAtMost(dates.size) }
    private var selectedDate by mutableStateOf<Long?>(null)
    val selectedIndex: Int? get() = selectedDate?.let { dates.binarySearch(it).coerceIn(visible) }

    fun xFraction(index: Int, rtl: Boolean): Float {
        val x = (index + 0.5f - start) / span
        return if (rtl) 1f - x else x
    }

    fun indexAt(fraction: Float, rtl: Boolean): Int {
        val x = if (rtl) 1f - fraction else fraction
        return (start + x * span).toInt().coerceIn(visible)
    }

    /** Arrow navigation can cross a window edge without changing the zoom level. */
    fun select(index: Int) {
        if (index !in dates.indices) return
        stopAnimation()
        selectedDate = dates[index]
        if (index < visible.first) start = index.toFloat()
        if (index > visible.last) start = index + 1 - span
    }

    /** Anchor and pan are fractions of the plot measured in chronological order. */
    fun transform(zoom: Float, anchor: Float, pan: Float) {
        if (!zoomable || zoom <= 0f || !zoom.isFinite()) return
        val next = (span / zoom).coerceIn(MinimumDays.toFloat(), dates.size.toFloat())
        val left = start + anchor * (span - next) - pan * next
        start = left.coerceIn(0f, dates.size - next)
        span = next
    }

    fun settle() {
        span = span.roundToInt().toFloat()
        start = start.roundToInt().toFloat().coerceIn(0f, dates.size - span)
        selectedIndex?.let { selectedDate = dates[it] }
    }

    fun stopAnimation() {
        if (animation == null) return
        animation?.cancel()
        animation = null
        settle()
    }

    /** Symmetric steps, e.g. 30 → 15 → 7 days, including after an arbitrary pinch. */
    fun zoom(inward: Boolean, cursor: Int?) {
        if (!zoomable) return
        val current = if (animation != null) targetDays else span.roundToInt()
        val levels = generateSequence(dates.size) {
            if (it <= MinimumDays) null else maxOf(MinimumDays, it / 2)
        }
        val next = if (inward) levels.firstOrNull { it < current } else levels.lastOrNull { it > current }
        if (next != null) animateTo(next, cursor)
    }

    fun reset() = animateTo(dates.size, null)

    private fun animateTo(days: Int, cursor: Int?) {
        animation?.cancel()
        targetDays = days
        val anchor = cursor?.let { xFraction(it, rtl = false) } ?: 1f
        val from = start
        val width = span
        val to = (from + anchor * (width - days)).roundToInt().coerceIn(0, dates.size - days)
        animation = scope.launch {
            animate(0f, 1f, animationSpec = tween(180)) { fraction, _ ->
                start = from + (to - from) * fraction
                span = width + (days - width) * fraction
            }
            if (animation === coroutineContext.job) {
                animation = null
                settle()
            }
        }
    }

    companion object {
        fun saver(dates: List<Long>, range: StatisticsTimeRange, scope: CoroutineScope) = listSaver<ChartViewportState, Long>(
            save = { state ->
                buildList {
                    add(state.dates[state.visible.first])
                    add(state.dates[state.visible.last])
                    state.selectedIndex?.let { add(state.dates[it]) }
                }
            },
            restore = { saved ->
                ChartViewportState(dates, range, scope).apply {
                    val first = dates.binarySearch(saved[0])
                    val last = dates.binarySearch(saved[1])
                    if (zoomable && first >= 0 && last - first + 1 >= MinimumDays) {
                        start = first.toFloat()
                        span = (last - first + 1).toFloat()
                    }
                    saved.getOrNull(2)?.let { select(dates.binarySearch(it)) }
                }
            },
        )
    }
}

@Composable
internal fun rememberChartViewportState(state: StatsUiState): ChartViewportState {
    val trend = state.monthlyTrend ?: state.trend
    val dates = remember(trend) { trend?.days.orEmpty().map { it.dateEpochMillis } }
    val range = state.timeRange
    val scope = rememberCoroutineScope()
    // Wait for the dated report before consuming saved state on a cold restore.
    if (dates.isEmpty()) return remember { ChartViewportState(emptyList(), range, scope) }
    return key(state.accountName, state.appId, state.period, range) {
        rememberSaveable(dates, saver = ChartViewportState.saver(dates, range, scope)) {
            ChartViewportState(dates, range, scope)
        }
    }
}
