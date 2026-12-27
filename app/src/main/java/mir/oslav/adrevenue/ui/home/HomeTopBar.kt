package mir.oslav.adrevenue.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.LocalAppSettings
import mir.oslav.adrevenue.ui.stats.formatStatisticsMoney
import mir.oslav.adrevenue.ui.stats.formatStatisticsUpdatedAt
import androidx.compose.ui.graphics.lerp as lerpColor

private const val LabelHandoff = .4f

// Let drags starting on a button reach the list beneath the expanded card. Its spacer
// has no tap targets, and the list never extends into the fixed toolbar.
private data object ShareCardGestures : ModifierNodeElement<ShareCardGestures.Node>() {
    override fun create() = Node()
    override fun update(node: Node) = Unit
    override fun InspectorInfo.inspectableProperties() {
        name = "shareCardGestures"
    }

    class Node : Modifier.Node(), PointerInputModifierNode {
        override fun sharePointerInputWithSiblings() = true
        override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) = Unit
        override fun onCancelPointerInput() = Unit
    }
}

@Composable
internal fun HomeList(
    modifier: Modifier = Modifier,
    state: LazyListState,
    toolbarHeight: Dp,
    topBar: @Composable () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    // Measure the card before restoring the list, including in short landscape windows.
    // Only the space it occupies scrolls. The toolbar sits outside the list's touch area.
    SubcomposeLayout(modifier = modifier.clipToBounds()) { constraints ->
        val bar = toolbarHeight.roundToPx()
        val header = subcompose("toolbar", topBar).single().measure(
            constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity),
        )
        val travel = (header.height - bar).toDp()
        val list = subcompose("apps") {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("home-list"),
                state = state,
                contentPadding = PaddingValues(bottom = 6.dp),
            ) {
                item(key = "home-earnings") { Spacer(Modifier.height(travel)) }
                content()
            }
        }.single().measure(constraints.offset(vertical = -bar))
        layout(constraints.maxWidth, constraints.maxHeight) {
            list.placeRelative(0, bar)
            header.placeRelative(0, 0)
        }
    }
}

private class Collapse(scroll: Int, travel: Int, bar: Int, gap: Int) {
    val titleAlpha = (1f - 2f * scroll / bar).coerceIn(0f, 1f)
    val cardY = (bar + gap - scroll).coerceAtLeast(0)
    val height = travel - gap - (scroll - bar - gap).coerceAtLeast(0)
    val fraction = ((scroll - bar - gap).toFloat() / (travel - gap - bar).coerceAtLeast(1)).coerceIn(0f, 1f)

    fun between(expanded: Int, compact: Int) = lerp(expanded, compact, fraction)
}

private fun ColorScheme.cardBackground(fraction: Float): Color {
    // Keep the period picker on its original surface until it fades out.
    val progress = ((fraction - LabelHandoff) / (1f - LabelHandoff)).coerceAtLeast(0f)
    return lerpColor(primary, background, progress)
}

private fun Color.contrastWith(other: Color): Float {
    val a = luminance() + .05f
    val b = other.luminance() + .05f
    return maxOf(a, b) / minOf(a, b)
}

private fun LazyListState.collapse(travel: Int, bar: Int, gap: Int) = Collapse(
    scroll = if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset.coerceAtMost(travel) else travel,
    travel = travel,
    bar = bar,
    gap = gap,
)

@Composable
internal fun HomeTopBar(
    modifier: Modifier = Modifier,
    state: HomeUiState,
    listState: LazyListState,
    toolbarHeight: Dp,
    horizontalPadding: Dp,
    reportMotion: Modifier,
    onPeriodSelected: (HomePeriod) -> Unit,
    onDetails: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val bar = with(density) { toolbarHeight.roundToPx() }
    val gap = with(density) { 6.dp.roundToPx() }
    val margin = with(density) { horizontalPadding.roundToPx() }

    val fraction = remember(listState, bar, gap) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) return@derivedStateOf 1f
            val travel = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
            listState.collapse(travel, bar, gap).fraction
        }
    }
    val compact by remember(fraction) {
        derivedStateOf { fraction.value >= LabelHandoff }
    }
    // Blending both colors together would make the amount disappear mid-drag.
    val foreground by remember(fraction, colors) {
        derivedStateOf {
            val surface = colors.cardBackground(fraction.value)
            if (surface.contrastWith(colors.onBackground) > surface.contrastWith(colors.onPrimary)) {
                colors.onBackground
            } else colors.onPrimary
        }
    }
    val expandedContent = if (compact) Modifier.clearAndSetSemantics {} else Modifier
    // Per-pixel changes only affect drawing and placement, keeping the list and text measurements stable.
    Layout(
        modifier = modifier.fillMaxWidth().then(ShareCardGestures).drawBehind {
            val frame = listState.collapse(size.height.toInt() - bar, bar, gap)
            val inset = frame.between(margin, 0).toFloat()
            drawRoundRect(
                color = colors.cardBackground(frame.fraction),
                topLeft = Offset(inset, frame.cardY.toFloat()),
                size = Size(size.width - 2 * inset, frame.height.toFloat()),
                cornerRadius = CornerRadius(28.dp.toPx() * (1f - frame.fraction)),
            )
            if (frame.fraction > .85f) {
                drawRect(
                    color = colors.outlineVariant,
                    topLeft = Offset(inset, frame.cardY + frame.height - 1.dp.toPx()),
                    size = Size(size.width - 2 * inset, 1.dp.toPx()),
                    alpha = (frame.fraction - .85f) / .15f,
                )
            }
        },
        content = {
            Row(
                modifier = Modifier.testTag("home-topbar")
                    .then(expandedContent)
                    .padding(horizontal = horizontalPadding),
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
                    text = stringResource(R.string.home_title),
                    modifier = Modifier.semantics { heading() },
                    style = typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 22.sp),
                )
            }
            CompositionLocalProvider(LocalContentColor provides foreground) {
                FlowRow(
                    modifier = reportMotion.fillMaxWidth().then(expandedContent),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(text = state.earningsLabel(), style = typography.titleSmall)
                    PeriodPicker(selection = state.selection, onSelect = onPeriodSelected)
                }
                Text(
                    text = state.compactPeriod(),
                    modifier = if (compact) Modifier else Modifier.clearAndSetSemantics {},
                    style = typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = with(density) { 10.sp.toDp().coerceAtMost(14.dp).toSp() },
                        maxFontSize = 12.sp,
                    ),
                )
                val hasAmount = state.totalMicros != null
                val amountStyle = if (hasAmount) typography.displayMedium else typography.headlineSmall
                Text(
                    text = state.earningsAmount(),
                    modifier = reportMotion.then(if (hasAmount) Modifier.testTag("home-amount") else Modifier)
                        .semantics { heading() },
                    style = amountStyle,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = typography.bodySmall.fontSize,
                        maxFontSize = amountStyle.fontSize,
                    ),
                    maxLines = 1,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = state.freshness(),
                    modifier = reportMotion.then(expandedContent).testTag("home-freshness"),
                    style = typography.bodySmall,
                )
                EarningsActions(state = state, onDetails = onDetails, onRefresh = onRefresh)
            }
        },
    ) { children, constraints ->
        val width = constraints.maxWidth
        val start = margin + 20.dp.roundToPx()
        val end = 12.dp.roundToPx()
        val contentWidth = (width - start - margin - end).coerceAtLeast(0)
        val title = children[0].measure(Constraints.fixed(width, bar))
        val expandedLabel = children[1].measure(Constraints(maxWidth = contentWidth))
        val actions = children[5].measure(Constraints(maxWidth = contentWidth))
        val compactWidth = (width - margin - end - actions.width - 8.dp.roundToPx()).coerceAtLeast(0)
        val compactLabel = children[2].measure(Constraints(maxWidth = compactWidth))
        val amount = children[3].measure(Constraints(maxWidth = contentWidth))
        val freshness = children[4].measure(Constraints(maxWidth = contentWidth - actions.width))
        val footerHeight = maxOf(freshness.height, actions.height)
        val top = 10.dp.roundToPx()
        val amountTop = top + expandedLabel.height
        val footerTop = amountTop + amount.height
        val travel = gap + footerTop + footerHeight + 8.dp.roundToPx()
        val compactScale = minOf(
            1f,
            compactWidth.toFloat() / amount.width.coerceAtLeast(1),
            minOf(28.sp.toPx(), (bar - compactLabel.height).toFloat()) / amount.height.coerceAtLeast(1),
        )
        val compactTop = ((bar - compactLabel.height - amount.height * compactScale) / 2).toInt()
        val origin = TransformOrigin(if (layoutDirection == LayoutDirection.Ltr) 0f else 1f, 0f)
        layout(width, bar + travel) {
            val frame = listState.collapse(travel, bar, gap)
            val left = frame.between(start, margin)
            // These labels occupy the same space. Do not superimpose them during a slow drag.
            val expandedAlpha = ((LabelHandoff - frame.fraction) / .14f).coerceIn(0f, 1f)
            val compactAlpha = ((frame.fraction - LabelHandoff) / .12f).coerceIn(0f, 1f)
            title.placeRelativeWithLayer(0, 0) { alpha = frame.titleAlpha }
            if (expandedAlpha > 0f) {
                expandedLabel.placeRelativeWithLayer(left, frame.cardY + frame.between(top, compactTop)) {
                    alpha = expandedAlpha
                }
                val timeTop = footerTop + (footerHeight - freshness.height) / 2
                freshness.placeRelativeWithLayer(left, frame.cardY + frame.between(timeTop, bar - freshness.height)) {
                    alpha = expandedAlpha
                }
            }
            val amountY = frame.between(amountTop, compactTop + compactLabel.height)
            if (compactAlpha > 0f) {
                compactLabel.placeRelativeWithLayer(left, frame.cardY + amountY - compactLabel.height) {
                    alpha = compactAlpha
                }
            }
            amount.placeRelativeWithLayer(left, frame.cardY + amountY) {
                transformOrigin = origin
                scaleX = lerp(1f, compactScale, frame.fraction)
                scaleY = scaleX
            }
            val actionsTop = footerTop + (footerHeight - actions.height) / 2
            actions.placeRelative(
                x = width - end - actions.width - frame.between(margin, 0),
                y = frame.cardY + frame.between(actionsTop, (bar - actions.height) / 2),
            )
        }
    }
}

@Composable
private fun HomeUiState.freshness(): String {
    val timestamp = refreshedAtEpochMillis ?: return currencyCode
    val label = when {
        dataDelayed -> R.string.report_delayed
        LocalAppSettings.current.localCache && (!isOnline || message != null) -> R.string.home_cached_time
        else -> R.string.home_updated
    }
    return stringResource(label, formatStatisticsUpdatedAt(timestamp, period.reportingTimeZone))
}

@Composable
private fun EarningsActions(
    state: HomeUiState,
    onDetails: () -> Unit,
    onRefresh: () -> Unit,
) {
    val color = LocalContentColor.current
    val canRefresh = state.isOnline && !state.isRefreshing
    Row {
        IconButton(
            modifier = Modifier.testTag("home-info"),
            onClick = onDetails,
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.home_information),
                tint = color,
            )
        }
        IconButton(
            modifier = Modifier.testTag("home-refresh"),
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
private fun HomeUiState.earningsLabel() = stringResource(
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
private fun HomeUiState.earningsAmount() = when {
    totalMicros != null -> formatStatisticsMoney(micros = totalMicros, currencyCode = currencyCode)
    hasReport -> stringResource(R.string.home_no_data)
    isRefreshing -> stringResource(R.string.home_waiting)
    else -> stringResource(R.string.home_not_loaded)
}
