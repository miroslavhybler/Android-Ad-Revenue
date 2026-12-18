package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import mir.oslav.adrevenue.R

@Composable
internal fun StatisticsBreakdownDimension.earningsTitle(): String = stringResource(
    when (this) {
        StatisticsBreakdownDimension.App -> R.string.distribution_app
        StatisticsBreakdownDimension.AdFormat -> R.string.distribution_format
        StatisticsBreakdownDimension.AdUnit -> R.string.distribution_unit
    },
)

internal data class EarningsSlice(val contribution: StatisticsContribution?, val micros: Double)

/** The denominator is the sum of the visible positive detail amounts, never the account estimate. */
internal fun earningsSlices(contributions: List<StatisticsContribution>): List<EarningsSlice> {
    val positive = contributions.mapNotNull { item ->
        item.estimatedEarningsMicros?.takeIf { it > 0L }?.let { EarningsSlice(item, it.toDouble()) }
    }
    // Keep the overview compact. The full breakdown retains every contributor and adjustment.
    if (positive.size <= 5) return positive
    return positive.take(4) + EarningsSlice(null, positive.drop(4).sumOf { it.micros })
}

@Composable
internal fun EarningsDistribution(
    modifier: Modifier = Modifier,
    contributions: List<StatisticsContribution>,
    slices: List<EarningsSlice>,
    dimension: StatisticsBreakdownDimension,
    currencyCode: String,
    partial: Boolean,
    onAppClick: ((String, String) -> Unit)?,
    selector: (@Composable () -> Unit)?,
) {
    val showChange = selector != null && contributions.any { it.showChange }
    if (slices.isEmpty()) {
        Column(modifier = modifier) {
            selector?.invoke()
            Text(
                text = stringResource(
                    if (contributions.any { it.estimatedEarningsMicros != null }) R.string.distribution_no_positive
                    else R.string.distribution_unavailable,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (showChange) ChangeLabel()
        }
        return
    }
    val title = dimension.earningsTitle()
    val total = slices.sumOf { it.micros }
    val colors = MaterialTheme.colorScheme
    val palette = statisticsChartColors(colors.surface)
    val labels = slices.map { slice ->
        slice.contribution?.let { dimension.displayLabel(it.label) } ?: stringResource(R.string.distribution_other)
    }
    val sliceColors = slices.map { slice ->
        slice.contribution?.let { palette.statisticsSeriesColor(it.colorIndex) } ?: colors.outline
    }
    val locale = LocalConfiguration.current.locales[0]
    val percent = remember(locale) { NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 } }
    val shares = slices.map { slice ->
        val fraction = slice.micros / total
        when {
            fraction < 0.001 -> stringResource(R.string.distribution_small, percent.format(0.001))
            fraction > 0.999 && slices.size > 1 -> stringResource(R.string.distribution_large, percent.format(0.999))
            else -> percent.format(fraction)
        }
    }
    val basis = when {
        contributions.any { (it.estimatedEarningsMicros ?: 0L) < 0L } -> R.string.distribution_positive
        partial || contributions.any { it.partial } -> R.string.distribution_reported
        else -> null
    }
    Column(modifier = modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (selector != null) selector()
            else Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (basis != null) {
                Text(
                    text = stringResource(basis, formatStatisticsMoney(total, currencyCode)),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        if (showChange) ChangeLabel()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < 310.dp || LocalDensity.current.fontScale > 1.25f
            val diameter = minOf(124.dp, maxWidth)
            val ring = @Composable { modifier: Modifier ->
                Canvas(
                    modifier = modifier.size(diameter).testTag("stats-distribution").semantics {
                        role = Role.Image
                        contentDescription = title
                    },
                ) {
                    val stroke = size.minDimension * 0.19f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    var start = -90f
                    slices.forEachIndexed { index, slice ->
                        val sweep = (360.0 * slice.micros / total).toFloat()
                        val gap = if (slices.size == 1) 0f else minOf(1.6f, sweep / 5f)
                        drawArc(
                            color = sliceColors[index],
                            startAngle = start + gap / 2f,
                            sweepAngle = sweep - gap,
                            useCenter = false,
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = arcSize,
                            style = Stroke(stroke),
                        )
                        start += sweep
                    }
                }
            }
            val legend = @Composable { modifier: Modifier ->
                Column(modifier = modifier) {
                    slices.indices.forEach { index ->
                        val contribution = slices[index].contribution
                        if (selector != null && contribution != null) {
                            ContributionRow(
                                contribution = contribution,
                                label = labels[index],
                                currencyCode = currencyCode,
                                onAppClick = onAppClick,
                                share = shares[index],
                            )
                            return@forEach
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 25.dp)
                                .semantics(mergeDescendants = true) {},
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(10.dp).background(sliceColors[index], CircleShape))
                            Text(
                                text = labels[index],
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(text = shares[index], style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            if (stacked) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ring(Modifier.align(Alignment.CenterHorizontally))
                    legend(Modifier.fillMaxWidth())
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    ring(Modifier)
                    legend(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ChangeLabel() {
    Text(
        text = stringResource(R.string.stats_app_change),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
