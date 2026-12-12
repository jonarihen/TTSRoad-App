package dk.perspektiva.ttsroad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The arithmetic behind pinching a cover (#564).
 *
 * This is the part of the viewer that can be wrong without looking wrong in a review: a sign the
 * other way round still zooms, it just zooms somewhere else. The viewport here is 1000 by 2000, so
 * its centre is (500, 1000).
 */
class CoverZoomTest {
    private val width = 1000f
    private val height = 2000f

    private fun CoverZoom.pinch(zoom: Float, atX: Float = 500f, atY: Float = 1000f): CoverZoom =
        after(zoom, 0f, 0f, atX, atY, width, height)

    private fun CoverZoom.drag(x: Float, y: Float): CoverZoom =
        after(1f, x, y, 500f, 1000f, width, height)

    /** Where a point of the unzoomed picture is drawn, which is what `graphicsLayer` does with it. */
    private fun CoverZoom.screenX(pictureX: Float): Float = 500f + (pictureX - 500f) * scale + offsetX
    private fun CoverZoom.screenY(pictureY: Float): Float = 1000f + (pictureY - 1000f) * scale + offsetY

    @Test
    fun `a cover opens whole`() {
        assertEquals(CoverZoom(1f, 0f, 0f), CoverZoom())
        assertFalse(CoverZoom().isZoomed)
    }

    @Test
    fun `pinching at the centre zooms without moving the picture`() {
        val zoomed = CoverZoom().pinch(2f)

        assertEquals(2f, zoomed.scale, 0.0001f)
        assertEquals(0f, zoomed.offsetX, 0.0001f)
        assertEquals(0f, zoomed.offsetY, 0.0001f)
        assertTrue(zoomed.isZoomed)
    }

    @Test
    fun `the point under the fingers stays under the fingers`() {
        // A face a quarter of the way in from the top left. Zooming about the centre instead would
        // send it towards the corner and, at 3x, off the screen.
        val zoomed = CoverZoom().pinch(2f, atX = 250f, atY = 500f)

        assertEquals(250f, zoomed.screenX(250f), 0.01f)
        assertEquals(500f, zoomed.screenY(500f), 0.01f)
    }

    @Test
    fun `it holds for a second pinch somewhere else`() {
        val once = CoverZoom().pinch(2f, atX = 250f, atY = 500f)
        // What is under (700, 1200) on screen now, as a point of the picture.
        val pictureX = 500f + (700f - 500f - once.offsetX) / once.scale
        val pictureY = 1000f + (1200f - 1000f - once.offsetY) / once.scale

        val twice = once.pinch(1.5f, atX = 700f, atY = 1200f)

        assertEquals(3f, twice.scale, 0.0001f)
        assertEquals(700f, twice.screenX(pictureX), 0.01f)
        assertEquals(1200f, twice.screenY(pictureY), 0.01f)
    }

    @Test
    fun `an unzoomed cover cannot be dragged about`() {
        assertEquals(CoverZoom(), CoverZoom().drag(300f, -400f))
    }

    @Test
    fun `a zoomed cover stops at its own edge`() {
        // At 2x the picture is two viewports wide, so it can travel half a viewport each way.
        val farLeft = CoverZoom().pinch(2f).drag(-5000f, 0f)
        val farDown = CoverZoom().pinch(2f).drag(0f, 5000f)

        assertEquals(-500f, farLeft.offsetX, 0.0001f)
        assertEquals(1000f, farDown.offsetY, 0.0001f)
        // The right edge of the picture is on the right edge of the screen, not inside it.
        assertEquals(width, farLeft.screenX(width), 0.01f)
    }

    @Test
    fun `zoom stops at both ends`() {
        assertEquals(MaxCoverZoom, CoverZoom().pinch(100f).scale, 0.0001f)
        assertEquals(MinCoverZoom, CoverZoom().pinch(0.01f).scale, 0.0001f)
    }

    @Test
    fun `pinching against the stop does not walk the picture sideways`() {
        val atMax = CoverZoom().pinch(100f, atX = 250f, atY = 500f)

        // More of the same pinch changes nothing: the scale has nowhere to go, and the offset is
        // worked out from what the scale actually did rather than from what was asked for.
        assertEquals(atMax, atMax.pinch(3f, atX = 250f, atY = 500f))
    }

    @Test
    fun `zooming back out brings the whole cover back to the middle`() {
        val out = CoverZoom().pinch(3f, atX = 100f, atY = 100f).pinch(0.01f, atX = 900f, atY = 1900f)

        assertEquals(CoverZoom(), out)
    }

    @Test
    fun `a double tap goes in on the spot and a second one comes back out`() {
        val inOn = CoverZoom().afterDoubleTap(250f, 500f, width, height)

        assertEquals(DoubleTapCoverZoom, inOn.scale, 0.0001f)
        assertEquals(250f, inOn.screenX(250f), 0.01f)
        assertEquals(500f, inOn.screenY(500f), 0.01f)
        assertEquals(CoverZoom(), inOn.afterDoubleTap(800f, 300f, width, height))
    }

    @Test
    fun `a state from somewhere else is brought back inside the limits`() {
        val clamped = CoverZoom(scale = 9f, offsetX = 99_999f, offsetY = -99_999f).clampedTo(width, height)

        assertEquals(MaxCoverZoom, clamped.scale, 0.0001f)
        assertEquals((MaxCoverZoom - 1f) * width / 2f, clamped.offsetX, 0.0001f)
        assertEquals(-(MaxCoverZoom - 1f) * height / 2f, clamped.offsetY, 0.0001f)
    }

    @Test
    fun `the button names what it will do`() {
        assertEquals("Change cover", coverChangeLabel(isUploading = false, hasCover = true))
        // Nothing to "change" on a book that has no cover yet.
        assertEquals("Choose a cover", coverChangeLabel(isUploading = false, hasCover = false))
        assertEquals("Uploading", coverChangeLabel(isUploading = true, hasCover = true))
    }
}
