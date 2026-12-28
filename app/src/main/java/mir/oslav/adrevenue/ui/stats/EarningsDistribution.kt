package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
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
    selector: @Composable () -> Unit,
) {
    val showChange = contributions.any { it.showChange }
    if (slices.isEmpty()) {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ContributionHeader(selector = selector)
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
    BoxWithConstraints(modifier = modifier) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val stacked = maxWidth < 296.dp * scale
        val diameter = minOf(124.dp, if (stacked) maxWidth else maxWidth * .28f)
        val header = @Composable { modifier: Modifier ->
            Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ContributionHeader(selector = selector)
                if (basis != null) {
                    Text(
                        text = stringResource(basis, formatStatisticsMoney(total, currencyCode)),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (showChange) ChangeLabel()
            }
        }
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
                slices.forEachIndexed { index, slice ->
                    if (index > 0) HorizontalDivider(color = colors.outlineVariant.copy(alpha = .6f))
                    if (slice.contribution != null) {
                        ContributionRow(
                            contribution = slice.contribution,
                            label = labels[index],
                            currencyCode = currencyCode,
                            onAppClick = onAppClick,
                            share = shares[index],
                        )
                    } else {
                        // The individual members of Other follow the chart as separate rows.
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .semantics(mergeDescendants = true) {},
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(10.dp).background(sliceColors[index], CircleShape))
                            Text(text = labels[index], modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(text = shares[index], style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        if (maxWidth >= 600.dp * scale) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                header(Modifier.weight(1f))
                ring(Modifier)
                legend(Modifier.weight(1.6f))
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                header(Modifier.fillMaxWidth())
                if (stacked) {
                    ring(Modifier.align(Alignment.CenterHorizontally))
                    legend(Modifier.fillMaxWidth())
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ring(Modifier)
                        legend(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ContributionHeader(modifier: Modifier = Modifier, selector: @Composable () -> Unit) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.stats_contribution),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(end = 8.dp).semantics { heading() },
        )
        selector()
    }
}

@Composable
private fun ChangeLabel(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.stats_app_change),
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun ContributionRow(
    modifier: Modifier = Modifier,
    contribution: StatisticsContribution,
    label: String,
    currencyCode: String,
    onAppClick: ((String, String) -> Unit)?,
    share: String? = null,
) {
    val appId = contribution.appId
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val amount = contribution.estimatedEarningsMicros?.let { formatStatisticsMoney(it, currencyCode) }
    val value = when {
        amount == null -> AnnotatedString(stringResource(R.string.home_not_loaded))
        contribution.partial -> {
            val subtotal = stringResource(R.string.day_subtotal, amount)
            buildAnnotatedString {
                append(subtotal)
                val start = subtotal.indexOf(amount)
                val caption = type.bodySmall.toSpanStyle().copy(color = colors.onSurfaceVariant)
                if (start > 0) addStyle(style = caption, start = 0, end = start)
                if (start >= 0 && start + amount.length < length) {
                    addStyle(style = caption, start = start + amount.length, end = length)
                }
            }
        }
        else -> AnnotatedString(amount)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (onAppClick != null && appId != null) {
                    Modifier.testTag("stats-app-$appId")
                        .clickable(role = Role.Button) { onAppClick(appId, label) }
                } else Modifier.semantics(mergeDescendants = true) {},
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (share != null) 6.dp else 12.dp),
    ) {
        val palette = statisticsChartColors(colors.surface)
        Box(
            modifier = Modifier.size(10.dp)
                .background(palette.statisticsSeriesColor(contribution.colorIndex), CircleShape),
        )
        if (share == null && appId != null) {
            var loaded by remember(contribution.iconUrl) { mutableStateOf(false) }
            Box(
                modifier = Modifier.size(32.dp).clip(MaterialTheme.shapes.small)
                    .background(colors.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                if (!loaded) {
                    Text(
                        text = label.take(1).uppercase(),
                        modifier = Modifier.clearAndSetSemantics {},
                        color = colors.onSecondaryContainer,
                        style = type.labelLarge,
                    )
                }
                contribution.iconUrl?.let { url ->
                    AsyncImage(
                        model = url,
                        modifier = Modifier.fillMaxSize(),
                        contentDescription = null,
                        onSuccess = { loaded = true },
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f).padding(vertical = 5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Duplicate names may have a distinguishing ID at the end.
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = type.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                if (share != null) {
                    Text(text = share, style = type.bodySmall, color = colors.onSurfaceVariant)
                }
                if (onAppClick != null && appId != null) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        modifier = Modifier.size(18.dp),
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
            Text(text = value, style = type.labelLarge)
            if (contribution.showChange) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = contribution.changeMicros?.let { signedMoney(it, currencyCode) }
                            ?: stringResource(R.string.stats_no_prior),
                        style = type.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (contribution.leading) {
                        Text(
                            text = stringResource(
                                if (checkNotNull(contribution.changeMicros) > 0) R.string.stats_largest_gain
                                else R.string.stats_largest_loss,
                            ),
                            style = type.labelMedium,
                            color = colors.primary,
                        )
                    }
                }
            }
        }
    }
}
