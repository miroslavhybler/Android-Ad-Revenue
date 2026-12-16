package mir.oslav.adrevenue.data.model

import kotlin.math.abs

enum class Pattern { Volume, Yield, Offset, Stable, Neutral }

val PeriodSummary.ecpm: Double?
    get() = impressions?.takeIf { it > 0 }?.let { earnings?.times(1000.0)?.div(it) }

val PeriodSummary.ctr: Double?
    get() = impressions?.takeIf { it > 0 }?.let { clicks?.toDouble()?.div(it) }

data class Comparison(
    val current: PeriodSummary,
    val previous: PeriodSummary,
    val difference: Long,
    val percentage: Double?,
    val volumeChange: Double?,
    val yieldChange: Double?,
    val pattern: Pattern,
)

private fun change(current: Number?, previous: Number?): Double? {
    val base = previous?.toDouble()?.takeIf { it > 0 } ?: return null
    return current?.let { (it.toDouble() - base) / base }
}

/** Call with summaries filtered to a single publisher and app (or the publisher total). */
fun comparePeriods(current: PeriodSummary?, previous: PeriodSummary?, now: Long): Comparison? {
    val amount = current?.earnings ?: return null
    val before = previous?.earnings ?: return null
    val window = current.window
    if (current.currency.isBlank() || current.currency != previous.currency ||
        window.reportingTimeZone != previous.window.reportingTimeZone ||
        window.endDateEpochMillis >= reportDay(now, window.reportingTimeZone) ||
        previous.window.endDateEpochMillis >= window.startDateEpochMillis ||
        window.days().count() != previous.window.days().count() ||
        current.coverage != Coverage.Complete || previous.coverage != Coverage.Complete
    ) return null

    val volume = change(current.impressions, previous.impressions)
    val yield = change(current.ecpm, previous.ecpm)
    val revenue = change(amount, before)
    // Avoid interpreting sub-cent changes or sparse samples as a meaningful trend.
    val pattern = when {
        volume == null || yield == null || revenue == null ||
            minOf(current.impressions ?: 0, previous.impressions ?: 0) < 100 ||
            minOf(amount, before) < 10_000 -> Pattern.Neutral
        abs(volume) < .01 && abs(yield) < .01 && abs(revenue) < .01 -> Pattern.Stable
        volume * yield < 0 && minOf(abs(volume), abs(yield)) >= .01 -> Pattern.Offset
        abs(revenue) < .01 -> Pattern.Neutral
        abs(volume) > abs(yield) -> Pattern.Volume
        else -> Pattern.Yield
    }
    return Comparison(current, previous, amount - before, revenue, volume, yield, pattern)
}
