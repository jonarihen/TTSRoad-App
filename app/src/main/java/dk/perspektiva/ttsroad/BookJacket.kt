package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dk.perspektiva.ttsroad.core.ServerUrls
import dk.perspektiva.ttsroad.ui.AarisColor
import kotlin.random.Random

@Composable
internal fun CoverFill(imageUrl: String?, fallback: String, modifier: Modifier, bordered: Boolean = true) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .clip(shape)
            .background(AarisColor.BgInput)
            .then(if (bordered) Modifier.border(1.dp, Color.White.copy(alpha = 0.1f), shape) else Modifier),
    ) {
        BookArtwork(ServerUrls.resolveCoverOrNull(imageUrl, LocalServerUrl.current), fallback)
    }
}

/** Show the same decorative artwork on a shelf, a chapter and the player. Drop the illustration
 * after a successful load to avoid drawing two images and to respect transparent cover artwork. */
@Composable
internal fun BookArtwork(
    model: String?,
    title: String,
    alignment: Alignment = Alignment.Center,
    onSize: (Size) -> Unit = {},
) {
    var loaded by remember(model) { mutableStateOf(false) }
    if (!loaded) BookJacket(title, Modifier.fillMaxSize())
    if (model != null) {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            alignment = alignment,
            onLoading = { loaded = false },
            onError = { loaded = false },
            onSuccess = {
                loaded = true
                onSize(it.painter.intrinsicSize)
            },
        )
    }
}

@Composable
internal fun CoverThumb(
    imageUrl: String?,
    fallback: String,
    modifier: Modifier = Modifier,
    size: Int = 64,
) = CoverFill(imageUrl, fallback, Modifier.size(size.dp).then(modifier))

private enum class Scene { City, Forest, Orbit, Balloons, Beacon }

private data class Landscape(val sky: Color, val horizon: Color, val light: Color, val shadow: Color)

private val landscapes = listOf(
    Landscape(Color(0xFF142C56), Color(0xFF7EDDC3), Color(0xFFFFF3C9), Color(0xFF082136)),
    Landscape(Color(0xFF442E60), Color(0xFFFF987B), Color(0xFFFFE6A0), Color(0xFF241A39)),
    Landscape(Color(0xFF0B2745), Color(0xFF85BCF1), Color(0xFFF9EEDD), Color(0xFF101D39)),
    Landscape(Color(0xFF653248), Color(0xFFFFCC77), Color(0xFFFFF3CA), Color(0xFF361C30)),
    Landscape(Color(0xFF1E2450), Color(0xFFCA9CEC), Color(0xFFFBE4F2), Color(0xFF191C3D)),
    Landscape(Color(0xFF124047), Color(0xFFF3D793), Color(0xFFFFF3CB), Color(0xFF102E31)),
    Landscape(Color(0xFF29345D), Color(0xFFFFBCAC), Color(0xFFFFEFD1), Color(0xFF192442)),
    Landscape(Color(0xFF073047), Color(0xFF5CCADC), Color(0xFFFFDC98), Color(0xFF102336)),
)

/**
 * The same book gets the same sky, horizon and silhouettes from shelf to full player. Draw at the
 * actual aspect ratio so the sun stays round even in the player's wide landscape frame. Cache the
 * paths at layout size rather than producing a bitmap per chapter or redrawing on playback ticks.
 */
@Composable
internal fun BookJacket(title: String, modifier: Modifier) {
    Box(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        if (w == 0f || h == 0f) return@drawWithCache onDrawBehind {}
        val unit = size.minDimension
        val seed = title.trim().hashCode()
        val random = Random(seed)
        // Separate bits keep two books with the same setting from sharing the whole palette.
        val scene = Scene.entries[(seed ushr 19) % Scene.entries.size]
        val colors = landscapes[(seed ushr 8) % landscapes.size]
        val sky = Brush.verticalGradient(
            0f to colors.sky, 0.48f to colors.horizon, 0.65f to colors.light, 1f to colors.shadow,
        )
        val water = Brush.verticalGradient(
            listOf(colors.horizon, colors.sky, colors.shadow), startY = h * 0.65f, endY = h,
        )
        val sun = when (scene) {
            Scene.Orbit -> Offset(0.5f * w, h * 0.34f)
            Scene.Beacon -> Offset(0.68f * w, h * 0.43f)
            Scene.Balloons -> Offset(0.28f * w, h * 0.36f)
            else -> Offset(w * (0.25f + random.nextFloat() * 0.5f), h * (0.27f + random.nextFloat() * 0.12f))
        }
        val radius = when (scene) {
            Scene.Orbit -> unit * 0.21f
            Scene.City -> unit * 0.18f
            else -> unit * (0.09f + random.nextFloat() * 0.085f)
        }
        val glow = Brush.radialGradient(
            listOf(colors.light.copy(alpha = 0.55f), colors.light.copy(alpha = 0f)), sun, radius * 2.5f,
        )
        val stars = Path().apply {
            repeat(30) {
                val x = w * random.nextFloat()
                val y = h * random.nextFloat() * 0.34f
                val r = unit * random.nextFloat() * 0.008f
                moveTo(x, y - r)
                lineTo(x + r * 0.65f, y)
                lineTo(x, y + r)
                lineTo(x - r * 0.65f, y)
                close()
            }
        }
        // Three overlapping, broken ridgelines with a valley towards the light.
        fun ridge(level: Float, height: Float, steps: Int, trees: Boolean = false) = Path().apply {
            moveTo(0f, h)
            for (i in 0..steps) {
                val x = w * i / steps
                val slope = kotlin.math.abs(x - sun.x) / w
                val y = h * (level - height * (slope + random.nextFloat() * 0.35f))
                lineTo(x, y)
                if (trees) {
                    val tree = unit * (0.025f + (slope + 0.08f) * random.nextFloat() * 0.36f)
                    for (tier in 0..2) {
                        val span = tree * (0.17f - tier * 0.035f)
                        val base = y - tree * tier * 0.27f
                        lineTo(x - span, base)
                        lineTo(x, base - tree * 0.46f)
                        lineTo(x + span, base)
                    }
                    lineTo(x, y)
                }
            }
            lineTo(w, h)
            close()
        }
        val distant = ridge(0.57f, 0.38f, 18)
        val near = ridge(0.65f, 0.32f, 13)
        val shore = ridge(0.69f, 0.22f, 28)
        val reflection = Path().apply {
            repeat(28) {
                val x = sun.x + (random.nextFloat() - 0.5f) * radius * 1.6f
                val y = h * (0.65f + random.nextFloat() * 0.23f)
                moveTo(x, y)
                lineTo(x + random.nextFloat() * radius * 0.65f, y)
            }
        }
        val foreground = ridge(0.99f, 0.24f, 36, trees = scene == Scene.Forest)
        val skyline = if (scene == Scene.City) Path().apply {
            for (i in 0..15) {
                val x = i * w / 16f
                val y = h * 0.66f - unit * (0.09f + random.nextFloat() * 0.37f)
                val width = w / 15f
                moveTo(x, h * 0.66f)
                lineTo(x, y)
                if (i % 3 == 0) lineTo(x + width / 2, y - unit * 0.14f)
                lineTo(x + width, y)
                lineTo(x + width, h * 0.66f)
                close()
            }
        } else null
        val spine = Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = 0.3f), 0.045f to Color.White.copy(alpha = 0.12f),
            0.062f to Color.Black.copy(alpha = 0.13f), 0.10f to Color.Transparent,
        )
        onDrawBehind {
            drawRect(sky)
            drawPath(stars, colors.light.copy(alpha = 0.85f))
            drawRect(glow)
            if (scene == Scene.Orbit) {
                drawPlanet(sun, radius, colors)
            } else {
                drawCircle(colors.light, radius, sun)
            }
            drawPath(distant, lerp(colors.horizon, colors.shadow, 0.38f))
            drawPath(near, lerp(colors.horizon, colors.shadow, 0.57f))
            if (skyline != null) drawPath(skyline, lerp(colors.horizon, colors.shadow, 0.69f))
            drawPath(shore, lerp(colors.horizon, colors.shadow, 0.78f))
            drawRect(water, Offset(0f, h * 0.65f), Size(w, h * 0.35f))
            drawPath(reflection, colors.light.copy(alpha = 0.55f), style = Stroke(unit * 0.004f))
            when (scene) {
                Scene.Beacon -> drawBeacon(colors, unit)
                Scene.Balloons -> {
                    drawBalloon(Offset(w * 0.62f, h * 0.26f), unit * 0.14f, colors)
                    drawBalloon(Offset(w * 0.22f, h * 0.46f), unit * 0.055f, colors)
                }
                else -> Unit
            }
            drawPath(foreground, colors.shadow)
            if (h > w) drawRect(spine)
        }
    })
}

private fun DrawScope.drawPlanet(center: Offset, r: Float, colors: Landscape) {
    rotate(-26f, pivot = center) {
        val orbit = Size(4.5f * r, 0.94f * r)
        val origin = center - Offset(orbit.width / 2f, orbit.height / 2f)
        val ring = colors.light.copy(alpha = 0.8f)
        drawOval(ring, origin, orbit, style = Stroke(r * 0.08f))
        drawCircle(
            Brush.radialGradient(
                listOf(colors.light, colors.horizon, colors.sky),
                center - Offset(r * 0.48f, r * 0.64f), radius = r * 1.65f,
            ),
            r, center,
        )
        drawArc(ring, 0f, 180f, false, origin, orbit, style = Stroke(r * 0.08f))
        drawArc(ring, 0f, 180f, false, origin - Offset(r, 0.2f * r), Size(6.5f * r, 1.34f * r), style = Stroke(r * 0.02f))
    }
}

private fun DrawScope.drawBalloon(center: Offset, r: Float, colors: Landscape) {
    // All panels meet at the mouth, with the basket suspended below it.
    fun panel(width: Float) = Path().apply {
        val x = center.x
        val y = center.y
        moveTo(x, y - r)
        cubicTo(x - width, y - r, x - width, y + r * 0.54f, x - r * 0.16f, y + r * 1.4f)
        lineTo(x + r * 0.16f, y + r * 1.4f)
        cubicTo(x + width, y + r * 0.54f, x + width, y - r, x, y - r)
    }
    drawPath(panel(r * 1.28f), colors.shadow)
    drawPath(panel(r * 0.85f), colors.light)
    drawPath(panel(r * 0.36f), colors.sky)
    drawRect(colors.shadow, center + Offset(-r * 0.16f, r * 1.56f), Size(0.32f * r, 0.3f * r))
}

private fun DrawScope.drawBeacon(colors: Landscape, unit: Float) {
    val x = size.width * 0.30f
    val y = size.height * 0.68f
    val tower = Path().apply {
        moveTo(x - unit * 0.09f, y)
        lineTo(x - unit * 0.045f, y - unit * 0.46f)
        lineTo(x + unit * 0.045f, y - unit * 0.46f)
        lineTo(x + unit * 0.09f, y)
        close()
        moveTo(0f, y - unit * 0.1f)
        lineTo(x + unit * 0.12f, y - unit * 0.04f)
        lineTo(x + unit * 0.23f, y + unit * 0.04f)
        lineTo(0f, y + unit * 0.1f)
        close()
    }
    drawPath(tower, colors.shadow)
    val lens = Offset(x, y - unit * 0.51f)
    val beam = Path().apply {
        moveTo(lens.x, lens.y)
        lineTo(size.width, lens.y - unit * 0.22f)
        lineTo(size.width, lens.y + unit * 0.05f)
        close()
    }
    drawPath(beam, Brush.horizontalGradient(listOf(colors.light, Color.Transparent), startX = lens.x))
    drawRect(colors.light, lens - Offset(0.041f, 0.05f) * unit, Size(0.082f, 0.10f) * unit)
    drawLine(colors.shadow, lens - Offset(0.08f, -0.05f) * unit, lens + Offset(0.08f, 0.05f) * unit, unit * 0.025f)
    drawLine(colors.shadow, lens - Offset(0.06f, 0.05f) * unit, lens + Offset(0.06f, -0.05f) * unit, unit * 0.024f)
    drawCircle(colors.shadow, unit * 0.045f, lens - Offset(0f, 0.06f) * unit)
    repeat(3) { drawCircle(colors.light, unit * 0.013f, Offset(x, y - unit * (0.16f + 0.10f * it))) }
}
