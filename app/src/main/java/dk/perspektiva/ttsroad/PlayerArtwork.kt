package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dk.perspektiva.ttsroad.core.ServerUrls
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize

/*
 * The player's artwork, sized to the room it has rather than to the cover's shape (#564).
 *
 * The cover is the only thing on the player that is not a control, so it is given whatever height
 * the controls leave — and on a phone that is not much: a couple of hundred dp at best, under a
 * hundred on a short one. The old frame kept a book's 7:10 shape inside that, which made its width
 * seven tenths of a small number: a 412 dp wide phone drew a cover 135 dp wide, and a 360 dp one
 * drew it 67 dp wide, a stamp in the middle of an empty band.
 *
 * So the frame now takes the full width and the height that is left, and the cover fills it. When
 * the frame is shorter than the cover, the cover is cropped rather than shrunk. The whole of it is
 * one tap away, in the viewer.
 */

/** A book cover's usual shape, and what the frame assumes before the image has said otherwise. */
internal const val DefaultCoverAspect = 0.7f

/**
 * Past this the frame stops widening.
 *
 * On a tablet or an unfolded phone the full width is several times what a cover's pixels can fill:
 * the picture would be all enlargement. A phone never reaches it.
 */
internal val MaxPlayerArtworkWidth = 480.dp

/**
 * Which part of a cover survives when it is cropped top and bottom: -1 is the top edge, 0 the
 * middle.
 *
 * Above the middle, because that is where the picture is. A cover puts its title in a band across
 * the top or the bottom and its subject between them, head uppermost; the dead centre of a
 * full-length figure is a belt.
 */
internal const val PlayerArtworkCropBias = -0.35f

/** Shapes outside this are treated as a mistake in the image rather than laid out literally. */
private const val NarrowestCoverAspect = 0.4f
private const val WidestCoverAspect = 2.5f

/**
 * The artwork frame for a player with [maxWidth] by [maxHeight] left over.
 *
 * As wide as it is allowed to be, and as tall as the cover is at that width — or as tall as there
 * is room for, whichever is less. So a cover that fits is shown whole, and one that does not is
 * cropped to the frame instead of being scaled down until it does.
 *
 * [coverAspect] is width over height. Anything that is not a usable number falls back to a book's
 * shape rather than dividing by it.
 */
internal fun playerArtworkSize(maxWidth: Dp, maxHeight: Dp, coverAspect: Float): DpSize {
    val width = minOf(maxWidth, MaxPlayerArtworkWidth)
    val aspect = coverAspect
        .takeIf { it.isFinite() && it > 0f }
        ?.coerceIn(NarrowestCoverAspect, WidestCoverAspect)
        ?: DefaultCoverAspect
    return DpSize(width = width, height = minOf(maxHeight, width / aspect))
}

internal const val PlayerArtworkTag = "player-artwork"

/**
 * The cover in the player's tall layout.
 *
 * [onOpen] is the caller's to withhold when there is no cover to open. Here it is only dropped when
 * the frame is too short to be a fair target: on a window where the band is a sliver, a tap there
 * is an accident.
 */
@Composable
internal fun PlayerArtwork(
    imageUrl: String?,
    fallback: String,
    maxWidth: Dp,
    maxHeight: Dp,
    onOpen: (() -> Unit)? = null,
) {
    val model = ServerUrls.resolveCoverOrNull(imageUrl, LocalServerUrl.current)
    // Keyed on the address, so the next chapter of the same book does not go back to guessing.
    var aspect by remember(model) { mutableFloatStateOf(DefaultCoverAspect) }
    val frame = playerArtworkSize(maxWidth, maxHeight, aspect)
    val open = onOpen?.takeIf { frame.height >= MinTouchTargetSize }
    Box(
        modifier = Modifier
            .size(frame)
            .testTag(PlayerArtworkTag)
            .then(
                if (open != null) {
                    Modifier
                        .clickable(onClickLabel = "view it larger", role = Role.Button, onClick = open)
                        .semantics { contentDescription = "Cover of $fallback" }
                } else {
                    Modifier
                },
            )
            .background(AarisColor.BgInput)
            .border(1.dp, AarisColor.Line),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = fallback.trim().take(1).uppercase().ifBlank { "T" },
            style = MaterialTheme.typography.displaySmall,
            color = AarisColor.Accent,
            // Decoration behind the artwork (#355): the title below it is the real label, and a
            // stray capital read before every title is noise.
            modifier = Modifier.clearAndSetSemantics {},
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0f, PlayerArtworkCropBias),
                modifier = Modifier.fillMaxSize(),
                onSuccess = { loaded ->
                    val size = loaded.painter.intrinsicSize
                    if (size.isSpecified && size.width > 0f && size.height > 0f) {
                        aspect = size.width / size.height
                    }
                },
            )
        }
    }
}
