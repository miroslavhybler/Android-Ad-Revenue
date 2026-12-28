package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import mir.oslav.adrevenue.R

// This fictional music campaign has its own palette, independent of the hiking app.
private object Pulse {
    val ink = Color(0xFF14082E)
    val violet = Color(0xFF432078)
    val purple = Color(0xFF8111E5)
    val pink = Color(0xFFF938BD)
    val lilac = Color(0xFFB892FF)
    val aqua = Color(0xFF7CFFF0)
    val paper = Color.White
    val backdrop = Brush.verticalGradient(colors = listOf(violet, purple, pink, purple, ink))
}

/** Everything inside the simulated display is artwork, including the install prompt. */
@Composable
internal fun GalleryFullscreenAd(progress: Float) {
    Column(
        modifier = Modifier.fillMaxSize().background(brush = Pulse.backdrop).padding(top = 24.dp, bottom = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                modifier = Modifier.background(color = Pulse.paper, shape = MaterialTheme.shapes.small)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                text = stringResource(id = R.string.gallery_ad_label),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Pulse.ink,
            )
            Text(
                text = stringResource(id = R.string.gallery_pulse_brand),
                color = Pulse.paper,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                fontStyle = FontStyle.Italic,
            )
        }
        PulseHeadphones(modifier = Modifier.fillMaxWidth().weight(1f), progress = progress)
        Text(
            text = stringResource(id = R.string.gallery_pulse_headline),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Black,
            color = Pulse.paper,
            textAlign = TextAlign.Center,
        )
        Text(
            modifier = Modifier.padding(top = 24.dp).fillMaxWidth(fraction = .8f)
                .background(color = Pulse.aqua, shape = CircleShape).padding(vertical = 14.dp),
            text = stringResource(id = R.string.gallery_pulse_install),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = Pulse.ink,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PulseHeadphones(modifier: Modifier = Modifier, progress: Float) {
    val playback by rememberUpdatedState(newValue = progress)
    Spacer(modifier = modifier.drawWithCache {
        // The illustration uses a square canvas so the headband keeps its shape on shorter screens.
        val scale = size.minDimension / 360f
        val pivot = Offset(180f, 180f)
        val band = Path().apply {
            moveTo(60f, 210f)
            cubicTo(15f, -6f, 345f, -6f, 300f, 210f)
        }
        val bandFinish = Brush.horizontalGradient(
            colors = listOf(Pulse.aqua, Pulse.purple, Pulse.ink, Pulse.violet, Pulse.pink),
            startX = 52f, endX = 308f,
        )
        val cushion = Brush.horizontalGradient(
            colors = listOf(Pulse.ink, Pulse.violet, Pulse.ink),
            startX = 90f, endX = 140f,
        )
        val shell = Brush.linearGradient(
            colors = listOf(Pulse.lilac, Pulse.purple, Pulse.violet, Pulse.ink),
            start = Offset(42f, 184f), end = Offset(94f, 284f),
        )
        onDrawBehind {
            val phase = playback * (2 * PI).toFloat()
            withTransform({
                translate(left = center.x, top = center.y)
                scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
                translate(left = -pivot.x, top = -pivot.y)
            }) {
                for (i in -15..15) {
                    val x = pivot.x + i * 12f
                    val amplitude = 45f + 24f * sin(phase * 5 + i) + 15f * sin(phase * 3 - i * .6f)
                    drawLine(
                        color = Pulse.paper, alpha = .6f, strokeWidth = 6f, cap = StrokeCap.Round,
                        start = Offset(x, pivot.y - amplitude), end = Offset(x, pivot.y + amplitude),
                    )
                }
                withTransform({
                    translate(top = 6f * sin(phase * 2))
                    rotate(degrees = -12f + 3f * sin(phase), pivot = pivot)
                }) {
                    drawPath(path = band, color = Pulse.ink, style = Stroke(width = 36f))
                    drawPath(path = band, brush = bandFinish, style = Stroke(width = 26f))
                    drawPath(path = band, color = Pulse.lilac, alpha = .6f, style = Stroke(width = 3f))
                    // Mirrored ear cups with different highlights from the two stage lights.
                    repeat(times = 2) { side ->
                        val rim = if (side == 0) Pulse.aqua else Pulse.pink
                        withTransform({
                            if (side == 1) scale(scaleX = -1f, scaleY = 1f, pivot = pivot)
                            rotate(degrees = -16f, pivot = Offset(86f, 240f))
                        }) {
                            drawRoundRect(
                                brush = cushion, topLeft = Offset(75f, 173f),
                                size = Size(65f, 134f), cornerRadius = CornerRadius(29f),
                            )
                            drawRoundRect(
                                brush = shell, topLeft = Offset(35f, 181f),
                                size = Size(67f, 118f), cornerRadius = CornerRadius(32f),
                            )
                            drawOval(color = Pulse.ink, topLeft = Offset(41f, 195f), size = Size(42f, 90f))
                            drawOval(
                                color = rim, topLeft = Offset(41f, 195f), size = Size(42f, 90f),
                                style = Stroke(width = 4f),
                            )
                            for (i in -1..1) {
                                val x = 62f + i * 8f
                                val bar = if (i == 0) 17f else 8f
                                drawLine(
                                    color = rim, strokeWidth = 4f, cap = StrokeCap.Round,
                                    start = Offset(x, 240f - bar), end = Offset(x, 240f + bar),
                                )
                            }
                        }
                    }
                }
            }
        }
    })
}
