package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.addSvg
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.abs

// The fictional trail guide and its advertiser use different print palettes, independent of the UI theme.
internal enum class TrailScene(
    val sky: Color,
    val light: Color,
    val peaks: Color,
    val hills: Color,
    val shore: Color,
    val trees: Color,
    val water: Color,
) {
    Sunset(
        Color(0xFFFFA577), Color(0xFFFFF1BD), Color(0xFFEC905E), Color(0xFFC66548),
        Color(0xFF884746), Color(0xFF392B3E), Color(0xFFFFB77A),
    ),
    Lake(
        Color(0xFF75CFD6), Color(0xFFFFF5C4), Color(0xFF7AB6AF), Color(0xFF438B89),
        Color(0xFF245F65), Color(0xFF143744), Color(0xFF9DE2D6),
    ),
    Ridge(
        Color(0xFFAB9AE5), Color(0xFFFFE0CE), Color(0xFFAC97D3), Color(0xFF806AAB),
        Color(0xFF594E80), Color(0xFF302D51), Color(0xFFD8C9F8),
    ),
    Forest(
        Color(0xFF97C7AA), Color(0xFFFFEDAB), Color(0xFFA8BD7F), Color(0xFF729766),
        Color(0xFF3B7054), Color(0xFF183D3A), Color(0xFFC4DF98),
    ),
}

/** Decorative scenery. Only the preview player advances the sun and the flock. */
@Composable
internal fun TrailArt(
    modifier: Modifier = Modifier,
    scene: TrailScene = TrailScene.Sunset,
    progress: Float = 0f,
) {
    val landscape = remember(scene) { Landscape(scene = scene) }
    Canvas(modifier = modifier) {
        if (size.isEmpty()) return@Canvas
        // Crop the 400 × 160 drawing around the valley. Keep the peaks and water visible
        // even in a portrait slot, and preserve the sun's circular shape at every aspect ratio.
        val sx = (size.height / 160f).coerceIn(size.width / 400f, size.width / 210f)
        val sy = (size.width / 400f).coerceIn(size.height / 160f, size.height / 120f)
        val sunRadius = minOf(30f, size.width * .15f / sy)
        val t = progress.coerceIn(0f, 1f)
        val mirror = scene == TrailScene.Ridge || scene == TrailScene.Forest
        clipRect {
            withTransform({
                translate(left = center.x, top = center.y)
                scale(scaleX = if (mirror) -sx else sx, scaleY = sy, pivot = Offset.Zero)
                translate(left = -200f, top = -80f)
            }) {
                drawRect(brush = landscape.sky, size = Size(400f, 160f))
                val sun = Offset(261f + 12f * t, 49f + 33f * t)
                withTransform({ scale(scaleX = sy / sx, scaleY = 1f, pivot = sun) }) {
                    drawCircle(color = scene.light, radius = sunRadius, center = sun)
                }
                drawPath(path = landscape.peaks, color = scene.peaks)
                drawPath(path = landscape.snow, color = scene.light, alpha = .85f)
                drawPath(path = landscape.hills, color = scene.hills)
                drawPath(path = landscape.shore, color = scene.shore)
                drawPath(path = landscape.water, color = scene.water)
                translate(left = t * 9f) {
                    drawPath(path = landscape.ripples, color = scene.light)
                }
                drawPath(path = landscape.pines, color = scene.trees)
                translate(left = 52f * t, top = -9f * t) {
                    drawPath(path = landscape.birds, color = scene.trees, style = landscape.stroke)
                }
            }
        }
    }
}

private class Landscape(scene: TrailScene) {
    val sky = Brush.verticalGradient(colors = listOf(scene.sky, scene.light), endY = 96f)
    val peaks = path("M0 74 L52 35 82 59 141 21 181 51 203 44 260 84 346 34 400 56 V160 H0 Z")
    val snow = path("M105 44 L141 21 177 48 150 36 145 43 134 35 127 43 126 37 Z")
    val hills = path("M0 50 L51 63 77 70 126 60 196 88 242 86 319 53 354 61 400 35 V160 H0 Z")
    val shore = path("M0 75 L82 87 100 82 141 99 213 108 270 94 327 74 400 82 V160 H0 Z")
    val water = when (scene) {
        TrailScene.Lake -> path("M60 106 H337 L301 160 H91 Z")
        else -> path("M96 106 H309 L218 131 203 160 H124 L187 135 Z")
    }
    val ripples = path("M190 109 H270 L240 112 H219 Z M201 116 H246 L227 119 Z M184 123 H213 L208 125 Z")
    val birds = path("M177 24 Q183 22 187 27 Q190 21 197 21 M195 32 Q200 31 202 35 Q205 30 210 30")
    val stroke = Stroke(width = 1.8f, cap = StrokeCap.Round)
    val pines = Path().apply {
        // A single silhouette for both banks and their trees. Vary tree heights deterministically.
        addSvg(pathData = "M0 100 L200 172 400 100 V180 H0 Z")
        val treeScale = if (scene == TrailScene.Forest) 1.65f else 1f
        for (i in 0..80) {
            val x = i * 5f
            val distance = abs(x - 200f)
            val y = 175f - distance * .36f
            val height = (9f + (i * 17) % 29) * (distance / 135f) * treeScale
            val halfWidth = height * .18f
            moveTo(x - halfWidth, y)
            lineTo(x - halfWidth * .4f, y - height * .36f)
            lineTo(x - halfWidth * .75f, y - height * .36f)
            lineTo(x, y - height)
            lineTo(x + halfWidth * .75f, y - height * .36f)
            lineTo(x + halfWidth * .4f, y - height * .36f)
            lineTo(x + halfWidth, y)
            close()
        }
    }

    private fun path(data: String) = Path().apply { addSvg(pathData = data) }
}
