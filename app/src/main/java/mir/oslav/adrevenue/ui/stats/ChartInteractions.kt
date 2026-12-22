package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs
import mir.oslav.adrevenue.R

@Composable
internal fun Modifier.chartInteractions(
    viewport: ChartViewportState,
    rtl: Boolean,
    cursor: Int = viewport.selectedIndex ?: viewport.visible.last,
): Modifier {
    val previous = stringResource(if (viewport.monthly) R.string.metric_prev_month else R.string.metric_prev_day)
    val next = stringResource(if (viewport.monthly) R.string.metric_next_month else R.string.metric_next_day)
    fun step(delta: Int): Boolean {
        val index = cursor + delta
        if (index !in viewport.dates.indices) return false
        viewport.select(index)
        return true
    }
    return this
        .semantics {
            customActions = buildList {
                if (cursor > 0) add(CustomAccessibilityAction(previous) { step(-1) })
                if (cursor < viewport.dates.lastIndex) add(CustomAccessibilityAction(next) { step(1) })
            }
        }
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (event.key) {
                Key.DirectionLeft -> step(if (rtl) 1 else -1)
                Key.DirectionRight -> step(if (rtl) -1 else 1)
                else -> false
            }
        }
        .focusable()
        .pointerInput(viewport, rtl) {
            var previousTapTime = 0L
            var previousTap = Offset.Unspecified
            var previousIndex = -1
            val slop = viewConfiguration.touchSlop
            val direction = if (rtl) -1f else 1f
            awaitEachGesture {
                val down = awaitFirstDown()
                viewport.stopAnimation()
                val width = size.width.toFloat().coerceAtLeast(1f)
                var transforming = false
                var pinching = false
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.any { it.isConsumed }) break
                    val change = event.changes.first()
                    val distance = change.position - down.position
                    if (event.changes.none { it.pressed }) {
                        if (!transforming && distance.getDistance() <= slop &&
                            change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                        ) {
                            // Adjacent dates can be closer than touch slop on a quarter chart.
                            val index = viewport.indexAt(change.position.x / width, rtl)
                            val doubleTap = viewport.zoomed && previousTapTime != 0L && index == previousIndex &&
                                down.uptimeMillis - previousTapTime in
                                viewConfiguration.doubleTapMinTimeMillis..viewConfiguration.doubleTapTimeoutMillis &&
                                (previousTap - down.position).getDistance() <= 2 * slop
                            if (doubleTap) {
                                viewport.reset()
                                previousTapTime = 0L
                            } else {
                                viewport.select(index)
                                previousIndex = index
                                previousTapTime = change.uptimeMillis
                                previousTap = change.position
                            }
                            change.consume()
                        }
                        break
                    }
                    val fingers = event.changes.count { it.pressed }
                    if (fingers > 1) {
                        if (!viewport.zoomable) break
                        pinching = true
                    }
                    if (!transforming && !pinching) {
                        if (distance.getDistance() <= slop) continue
                        // A vertical swipe belongs to the enclosing lazy list and pull-to-refresh.
                        if (abs(distance.y) >= abs(distance.x) || !viewport.zoomed) break
                    }
                    transforming = true
                    previousTapTime = 0L
                    if (!pinching || fingers > 1) {
                        val anchor = event.calculateCentroid(useCurrent = false).x / width
                        if (anchor.isFinite()) {
                            viewport.transform(
                                zoom = event.calculateZoom(),
                                anchor = if (rtl) 1f - anchor else anchor,
                                pan = direction * event.calculatePan().x / width,
                            )
                        }
                    }
                    event.changes.forEach { it.consume() }
                }
                if (transforming) viewport.settle()
            }
        }
}
