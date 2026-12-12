package dk.perspektiva.ttsroad

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How big the player draws its artwork (#564).
 *
 * The complaint was a book cover drawn "really small and centered", and the cause was arithmetic:
 * the frame kept the cover's 7:10 shape inside whatever height the controls left, so its width was
 * seven tenths of a small number. These are the same windows, with the numbers the new frame gives.
 */
class PlayerArtworkSizeTest {

    @Test
    fun `a book cover fills the width of a phone instead of shrinking to fit the height`() {
        // A 360 dp phone: 312 dp between the margins and about 100 dp left over for artwork. The old
        // frame was 70 dp wide here.
        val frame = playerArtworkSize(maxWidth = 312.dp, maxHeight = 100.dp, coverAspect = 0.7f)

        assertEquals(DpSize(312.dp, 100.dp), frame)
    }

    @Test
    fun `a taller phone gets a taller picture at the same width`() {
        val frame = playerArtworkSize(maxWidth = 364.dp, maxHeight = 210.dp, coverAspect = 2f / 3f)

        assertEquals(364.dp, frame.width)
        assertEquals(210.dp, frame.height)
    }

    @Test
    fun `a cover that fits is shown whole, not stretched to the room`() {
        // A square cover on a tall window: the frame is the cover's shape, and the spare height is
        // left empty rather than cropping the sides to fill it.
        val frame = playerArtworkSize(maxWidth = 300.dp, maxHeight = 500.dp, coverAspect = 1f)

        assertEquals(DpSize(300.dp, 300.dp), frame)
    }

    @Test
    fun `a book cover with room for all of it keeps its own shape`() {
        val frame = playerArtworkSize(maxWidth = 280.dp, maxHeight = 600.dp, coverAspect = 0.7f)

        assertEquals(280.dp, frame.width)
        assertEquals(400f, frame.height.value, 0.01f)
    }

    @Test
    fun `a wide window stops widening the frame`() {
        // An unfolded phone or a tablet: past this the picture is all enlargement.
        val frame = playerArtworkSize(maxWidth = 900.dp, maxHeight = 400.dp, coverAspect = 0.7f)

        assertEquals(MaxPlayerArtworkWidth, frame.width)
        assertEquals(400.dp, frame.height)
    }

    @Test
    fun `an image that reports no usable shape is laid out as a book`() {
        val asBook = playerArtworkSize(280.dp, 600.dp, DefaultCoverAspect)

        for (broken in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertEquals(asBook, playerArtworkSize(280.dp, 600.dp, broken))
        }
    }

    @Test
    fun `an absurd shape is bounded rather than laid out literally`() {
        // A one-pixel-tall banner would otherwise make a frame a few dp high, and a hairline the
        // other way round would ask for a frame taller than any screen.
        val banner = playerArtworkSize(300.dp, 600.dp, coverAspect = 300f)
        val hairline = playerArtworkSize(300.dp, 2000.dp, coverAspect = 0.001f)

        assertTrue(banner.height >= 100.dp)
        assertTrue(hairline.height <= 750.dp)
    }

    @Test
    fun `the crop keeps the upper part of the cover`() {
        // Not asserting a taste, only its direction: above the middle and short of the top edge,
        // which is where a cover keeps its subject and not its title.
        assertTrue(PlayerArtworkCropBias < 0f)
        assertTrue(PlayerArtworkCropBias > -1f)
    }
}
