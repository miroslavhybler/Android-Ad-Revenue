package mir.oslav.adrevenue.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.stats.formatStatisticsMoney

internal enum class HomeBarStage { Title, Earnings, EarningsAndActions }

@Composable
internal fun HomeTopBar(
    modifier: Modifier = Modifier,
    state: HomeUiState,
    stage: HomeBarStage,
    onDetails: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val compact = stage != HomeBarStage.Title
    val background by animateColorAsState(
        targetValue = if (compact) colors.surfaceContainer else colors.background,
        animationSpec = tween(durationMillis = 200),
        label = "Home bar background",
    )
    // Keep the viewport fixed throughout the handoff, including when system text is enlarged.
    val density = LocalDensity.current
    val height = 56.dp * density.fontScale.coerceIn(1f, 1.5f)
    Box(
        modifier = modifier.fillMaxWidth().background(background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .height(height).padding(start = 16.dp, end = 12.dp).testTag("home-topbar"),
        contentAlignment = Alignment.CenterStart,
    ) {
        AnimatedContent(
            targetState = compact,
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterStart,
            transitionSpec = {
                val direction = if (targetState) 1 else -1
                // Match the two curves so the bar never fades to an empty frame.
                val enter = slideInVertically(tween(210)) { direction * it } + fadeIn(tween(210))
                val exit = slideOutVertically(tween(210)) { -direction * it } + fadeOut(tween(210))
                enter.togetherWith(exit)
            },
            label = "Home earnings",
        ) { showEarnings ->
            if (showEarnings) {
                Column(modifier = Modifier.fillMaxWidth().padding(end = 104.dp)) {
                    Text(
                        text = state.compactPeriod(),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = with(density) { 10.sp.toDp().coerceAtMost(14.dp).toSp() },
                            maxFontSize = 12.sp,
                        ),
                    )
                    Text(
                        text = state.earningsAmount(),
                        modifier = Modifier.fillMaxWidth().testTag("home-compact-amount").semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = with(density) { 11.sp.toDp().coerceAtMost(14.dp).toSp() },
                            maxFontSize = 22.sp,
                        ),
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Insights,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 22.sp),
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = stage == HomeBarStage.EarningsAndActions,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInVertically(tween(180)) { it / 2 } + fadeIn(tween(150), initialAlpha = .35f),
            exit = slideOutVertically(tween(120)) { it / 2 } + fadeOut(tween(100)),
        ) {
            EarningsActions(state = state, compact = true, onDetails = onDetails, onRefresh = onRefresh)
        }
    }
}

@Composable
internal fun EarningsActions(
    state: HomeUiState,
    compact: Boolean,
    onDetails: () -> Unit,
    onRefresh: () -> Unit,
) {
    val color = if (compact) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary
    val canRefresh = state.isOnline && !state.isRefreshing
    Row {
        IconButton(
            modifier = Modifier.testTag(if (compact) "home-compact-info" else "home-info"),
            onClick = onDetails,
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.home_information),
                tint = color,
            )
        }
        IconButton(
            modifier = Modifier.testTag(if (compact) "home-compact-refresh" else "home-refresh"),
            onClick = onRefresh,
            enabled = canRefresh,
        ) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = stringResource(
                    if (state.isRefreshing) R.string.home_refreshing else R.string.home_refresh,
                ),
                tint = color.copy(alpha = if (canRefresh) 1f else .55f),
            )
        }
    }
}

private val HomeUiState.isSubtotal get() = !showingWidgetEstimate && report?.subtotal == true

@Composable
internal fun HomeUiState.earningsLabel() = stringResource(
    if (isSubtotal) R.string.report_subtotal else R.string.home_metric_estimated_earnings,
)

@Composable
private fun HomeUiState.compactPeriod(): String {
    val label = when {
        isSubtotal -> R.string.home_compact_subtotal
        dataDelayed -> R.string.widget_delayed
        !isOnline -> R.string.home_compact_offline
        LocalDensity.current.fontScale > 1.25f -> R.string.home_compact_estimate
        else -> R.string.home_metric_estimated_earnings
    }
    return stringResource(R.string.home_compact_period, stringResource(selection.label()), stringResource(label))
}

@Composable
internal fun HomeUiState.earningsAmount() = when {
    totalMicros != null -> formatStatisticsMoney(micros = totalMicros, currencyCode = currencyCode)
    hasReport -> stringResource(R.string.home_no_data)
    isRefreshing -> stringResource(R.string.home_waiting)
    else -> stringResource(R.string.home_not_loaded)
}
