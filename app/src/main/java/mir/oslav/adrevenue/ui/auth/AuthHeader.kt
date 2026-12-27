package mir.oslav.adrevenue.ui.auth

import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.R

@Composable
internal fun rememberEarningsEntrance(visible: Boolean): State<Float> {
    var started by rememberSaveable { mutableStateOf(value = false) }
    LaunchedEffect(visible) {
        if (visible) started = true
    }
    return animateFloatAsState(
        targetValue = if (started || LocalInspectionMode.current) 1f else 0f,
        // Let the splash fade clear the chart. The system motion scale applies to both timings.
        animationSpec = tween(durationMillis = 1_100, delayMillis = 150, easing = LinearEasing),
        label = "auth-earnings-entrance",
    )
}

@Composable
internal fun AuthHeader(
    modifier: Modifier = Modifier,
    step: AuthStep,
    artworkProgress: State<Float>?,
    artworkHeight: Dp = 78.dp,
) {
    val colors = MaterialTheme.colorScheme
    val showArtwork = artworkProgress != null
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = if (showArtwork) MaterialTheme.shapes.extraLarge else RectangleShape,
        color = if (showArtwork) colors.primary else colors.surfaceContainerLow,
    ) {
        Column {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(
                    horizontal = if (showArtwork) 18.dp else 0.dp,
                ).padding(top = if (showArtwork) 16.dp else 0.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        modifier = Modifier.size(28.dp),
                        imageVector = Icons.Outlined.Insights,
                        contentDescription = null,
                        tint = if (showArtwork) colors.onPrimary else colors.primary,
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = stringResource(R.string.auth_step_indicator, if (step == AuthStep.SignIn) 1 else 2),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (artworkProgress != null) {
                EarningsIllustration(modifier = Modifier.height(artworkHeight), progress = artworkProgress)
            }
        }
    }
}

@Composable
private fun EarningsIllustration(modifier: Modifier = Modifier, progress: State<Float>) {
    val colors = MaterialTheme.colorScheme
    Spacer(modifier = modifier.fillMaxWidth().drawWithCache {
        if (size.isEmpty()) return@drawWithCache onDrawBehind {}
        val w = size.width
        val h = size.height
        val bars = floatArrayOf(.18f, .28f, .22f, .38f, .53f, .44f, .32f, .39f, .56f, .48f, .62f, .8f)
        val slot = w * .92f / bars.size
        val firstX = w * .04f + slot / 2f
        val radius = 8.dp.toPx()
        val endpoint = Offset(firstX + slot * bars.lastIndex, h * (1f - bars.last()))
        val line = Path().apply {
            moveTo(0f, h * .82f)
            cubicTo(w * .20f, h * .86f, w * .25f, h * .13f, w * .44f, h * .43f)
            cubicTo(w * .63f, h * .74f, w * .72f, h * .31f, endpoint.x, endpoint.y)
        }
        val measure = PathMeasure().apply { setPath(path = line, forceClosed = false) }
        val trace = Path()
        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        onDrawBehind {
            val time = progress.value
            // Stagger the bars just ahead of the point tracing the earnings curve.
            bars.forEachIndexed { index, fraction ->
                val start = .42f * index / bars.lastIndex
                val rise = LinearOutSlowInEasing.transform(((time - start) / .34f).coerceIn(0f, 1f))
                val height = h * fraction * (.16f + .84f * rise)
                drawRoundRect(
                    color = colors.onPrimary,
                    alpha = if (index == bars.lastIndex) .26f else .16f,
                    topLeft = Offset(firstX + slot * (index - .33f), h - height),
                    size = Size(slot * .66f, height + radius),
                    cornerRadius = CornerRadius(radius),
                )
            }

            val travel = EaseInOutSine.transform(((time - .08f) / .74f).coerceIn(0f, 1f))
            if (travel == 0f) return@onDrawBehind
            val distance = measure.length * travel
            trace.reset()
            measure.getSegment(startDistance = 0f, stopDistance = distance, destination = trace)
            drawPath(path = trace, color = colors.onPrimary, style = stroke)

            val point = measure.getPosition(distance = distance)
            val arrival = LinearOutSlowInEasing.transform(((time - .80f) / .20f).coerceIn(0f, 1f))
            drawCircle(
                color = colors.tertiaryContainer,
                radius = (8f + 7f * arrival).dp.toPx(),
                center = point,
                alpha = .2f,
            )
            drawCircle(color = colors.primary, radius = 8.dp.toPx(), center = point)
            drawCircle(color = colors.tertiaryContainer, radius = 5.5.dp.toPx(), center = point)
        }
    })
}
