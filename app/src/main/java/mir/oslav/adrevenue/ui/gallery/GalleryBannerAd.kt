package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.addSvg
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.R

// A fictional retail campaign. Its artwork and painted CTA belong to the banner, not the feed.
private object Rush {
    val ink = Color(0xFF211332)
    val cream = Color(0xFFFFF8E8)
    val orange = Color(0xFFFF593A)
    val gold = Color(0xFFFFB62F)
    val violet = Color(0xFF6344DD)
    val lilac = Color(0xFFDCD5FF)
}

@Composable
internal fun GalleryBannerAd(modifier: Modifier = Modifier, variant: GalleryVariant) {
    val size = when (variant) {
        GalleryVariant.Anchored -> Modifier.fillMaxWidth().height(56.dp)
        GalleryVariant.LargeAnchored -> Modifier.fillMaxWidth().height(96.dp)
        GalleryVariant.Inline -> Modifier.fillMaxWidth().height(128.dp)
        else -> Modifier.widthIn(max = variant.fixedWidthDp.dp).fillMaxWidth()
            .aspectRatio(ratio = variant.fixedWidthDp.toFloat() / variant.fixedHeightDp)
    }
    BoxWithConstraints(modifier = modifier.then(size).testTag("gallery-banner").raceStripes()) {
        val tall = variant == GalleryVariant.WideSkyscraper
        if (tall || variant == GalleryVariant.MediumRectangle) {
            Column(
                modifier = Modifier.fillMaxSize().padding(vertical = if (tall) 40.dp else 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CampaignTitle(stacked = true, showTagline = tall)
                TrailShoe(modifier = Modifier.fillMaxWidth().weight(1f), tall = tall)
                ShopLabel()
            }
        } else {
            val showTagline = maxHeight >= 80.dp
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CampaignTitle(stacked = false, showTagline = showTagline)
                TrailShoe(modifier = Modifier.fillMaxHeight().weight(1f), tall = false)
                ShopLabel()
            }
        }
    }
}

@Composable
private fun CampaignTitle(modifier: Modifier = Modifier, stacked: Boolean, showTagline: Boolean) {
    val type = MaterialTheme.typography
    Column(
        modifier = modifier,
        horizontalAlignment = if (stacked) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(space = if (stacked) 6.dp else 0.dp),
    ) {
        Text(
            modifier = Modifier.background(color = Rush.cream, shape = MaterialTheme.shapes.extraSmall)
                .padding(horizontal = 4.dp),
            text = stringResource(id = R.string.gallery_ad_label),
            color = Rush.ink,
            style = type.labelSmall,
        )
        Text(
            text = stringResource(id = R.string.gallery_shoe_model),
            color = Rush.ink,
            style = if (stacked) type.headlineLarge else type.titleLarge,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
        )
        if (showTagline) {
            Text(
                text = stringResource(id = R.string.gallery_shoe_tagline),
                color = Rush.ink,
                style = type.labelLarge,
            )
        }
    }
}

@Composable
private fun ShopLabel(modifier: Modifier = Modifier) {
    Text(
        modifier = modifier.background(color = Rush.ink, shape = CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        text = stringResource(id = R.string.gallery_shoe_shop),
        style = MaterialTheme.typography.labelLarge,
        color = Rush.cream,
        fontWeight = FontWeight.Bold,
    )
}

private fun Modifier.raceStripes() = drawWithCache {
    val background = Brush.linearGradient(colors = listOf(Rush.gold, Rush.orange))
    val w = size.width
    val h = size.height
    val stripes = Path()
    fun stripe(start: Float, width: Float) {
        stripes.moveTo(start * w, h)
        stripes.relativeLineTo(.32f * w, -h)
        stripes.relativeLineTo(width * w, 0f)
        stripes.relativeLineTo(-.32f * w, h)
        stripes.close()
    }
    stripe(start = .18f, width = .04f)
    stripe(start = .25f, width = .18f)
    stripe(start = .46f, width = .015f)
    onDrawBehind {
        drawRect(brush = background)
        drawPath(path = stripes, color = Rush.cream, alpha = .3f)
    }
}

@Composable
private fun TrailShoe(modifier: Modifier = Modifier, tall: Boolean) {
    Spacer(modifier = modifier.drawWithCache {
        fun path(data: String) = Path().apply { addSvg(pathData = data) }
        val upper = path(
            "M13 76 Q9 60 23 22 L16 11 L24 7 L34 21 Q68 50 92 12 Q97 4 108 11 " +
                "L160 47 Q175 56 201 58 Q227 60 231 78 L188 96 L27 95 Z",
        )
        val lining = path("M24 7 L34 21 Q68 50 92 12 L103 20 Q73 67 22 22 L16 11 Z")
        val heel = path("M13 76 L15 44 L51 60 L95 43 L68 88 Z")
        val panel = path("M65 82 L95 32 L118 24 L167 53 L201 58 L171 87 Z")
        val bolt = path("M76 76 L111 40 L99 60 L154 50 L109 83 L122 65 Z")
        val lace = path("M93 33 L114 21 M108 39 L127 29 M122 44 L140 37 M137 49 L151 44")
        val toe = path("M186 61 Q216 56 231 78 L206 83 Q211 68 186 61 Z")
        val outsole = path("M9 85 L231 74 Q227 104 169 108 L36 108 Q7 108 9 85 Z")
        val sole = path(
            "M8 70 Q49 84 108 76 T180 75 Q212 80 232 68 L232 81 Q215 101 169 102 " +
                "L102 97 L39 102 Q3 101 8 70 Z",
        )
        val tread = path("M21 86 L54 93 L93 87 L57 99 L26 95 Z M116 84 L175 90 L207 86 L174 98 Z")
        val scale = if (tall) minOf(size.width / 168f, size.height / 258f)
        else minOf(size.width / 248f, size.height / 132f)
        onDrawBehind {
            withTransform({
                translate(left = center.x, top = center.y)
                rotate(degrees = if (tall) -70f else -9f, pivot = Offset.Zero)
                scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
                translate(left = -120f, top = -58f)
            }) {
                drawPath(path = upper, color = Rush.cream)
                drawPath(path = lining, color = Rush.ink)
                drawPath(path = panel, color = Rush.lilac)
                drawPath(path = heel, color = Rush.violet)
                drawPath(path = bolt, color = Rush.ink)
                drawPath(path = toe, color = Rush.orange)
                drawPath(path = lace, color = Rush.ink, style = Stroke(width = 4f, cap = StrokeCap.Round))
                drawPath(path = outsole, color = Rush.ink)
                drawPath(path = sole, color = Rush.cream)
                drawPath(path = tread, color = Rush.violet)
            }
        }
    })
}
