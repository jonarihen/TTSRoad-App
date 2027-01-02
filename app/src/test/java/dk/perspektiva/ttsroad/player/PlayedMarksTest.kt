package dk.perspektiva.ttsroad.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `is_played` is written by the server exactly as sent, so whatever this answers is what the chapter
 * becomes (#325). The web player keeps the flag sticky while a played chapter is re-listened to.
 */
class PlayedMarksTest {
    @Test
    fun `replaying a chapter loaded as played keeps it played below the threshold`() {
        val marks = PlayedMarks()
        assertTrue(marks.resolve(chapterId = 1, loadedAsPlayed = true, thresholdReached = false))
    }

    @Test
    fun `an unplayed chapter below the threshold stays unplayed`() {
        assertFalse(PlayedMarks().resolve(chapterId = 1, loadedAsPlayed = false, thresholdReached = false))
    }

    @Test
    fun `an automatic mark survives seeking back in the same item`() {
        val marks = PlayedMarks()
        assertTrue(marks.resolve(chapterId = 1, loadedAsPlayed = false, thresholdReached = true))
        assertTrue(marks.resolve(chapterId = 1, loadedAsPlayed = false, thresholdReached = false))
    }

    @Test
    fun `unticking in the app outranks the stale played flag on the loaded item`() {
        val marks = PlayedMarks()
        marks.remember(listOf(1), played = false)
        assertFalse(marks.resolve(chapterId = 1, loadedAsPlayed = true, thresholdReached = false))
    }

    @Test
    fun `an explicit mark outranks an item loaded as unplayed`() {
        val marks = PlayedMarks()
        marks.remember(listOf(1, 2), played = true)
        assertTrue(marks.resolve(chapterId = 2, loadedAsPlayed = false, thresholdReached = false))
    }

    @Test
    fun `a newer queue can reverse either mark without losing the correction for an old queue`() {
        for (manual in listOf(true, false)) {
            val marks = PlayedMarks()
            val old = marks.revision
            marks.remember(listOf(10), manual)
            val fresh = marks.revision
            marks.remember(listOf(11), !manual)

            assertTrue(marks.resolve(10, !manual, false, old) == manual)
            assertTrue(marks.resolve(10, !manual, false, fresh) == !manual)
            assertTrue(marks.resolve(10, !manual, false, old) == manual)
        }
    }

    @Test
    fun `an auto completion only overrides items already in the queue`() {
        val marks = PlayedMarks()
        val atStart = marks.revision
        marks.resolve(7, false, true, atStart)
        assertTrue(marks.resolve(7, false, false, atStart))
        assertFalse(marks.resolve(7, false, false, marks.revision))
    }

    @Test
    fun `an explicit mark arriving before the save is never attributed to the automatic threshold`() {
        for (auto in listOf(false, true)) {
            val marks = PlayedMarks()
            val oldQueue = marks.revision
            assertFalse(marks.resolve(7, false, false, oldQueue))
            // The service was awaiting preferences while a manual mark completed.
            marks.remember(listOf(7), true)
            val manualRevision = marks.revision
            assertEquals(PlayedDecision(true, false, manualRevision), marks.resolveObservation(7, false, auto, oldQueue))
            assertEquals(manualRevision, marks.revision)
        }
    }

    @Test
    fun `an automatic mark is attributed only once including after an explicit undo and a fresh queue`() {
        val marks = PlayedMarks()
        val initial = marks.revision
        assertEquals(PlayedDecision(true, false, initial), marks.resolveObservation(7, true, true, initial))
        marks.remember(listOf(7), false)
        assertEquals(PlayedDecision(false, false, initial + 1), marks.resolveObservation(7, true, false, initial))
        assertEquals(PlayedDecision(true, true, initial + 2), marks.resolveObservation(7, true, true, initial))
        assertEquals(PlayedDecision(true, false, initial + 2), marks.resolveObservation(7, true, true, initial))
        val fresh = marks.revision
        assertEquals(PlayedDecision(false, false, fresh), marks.resolveObservation(7, false, false, fresh))
        assertEquals(PlayedDecision(true, true, fresh + 1), marks.resolveObservation(7, false, true, fresh))
        assertEquals(PlayedDecision(true, false, fresh + 1), marks.resolveObservation(7, false, true, fresh))
    }

    @Test
    fun `sign-out forgets what was known`() {
        val marks = PlayedMarks()
        marks.remember(listOf(1), played = true)
        marks.clear()
        assertFalse(marks.resolve(chapterId = 1, loadedAsPlayed = false, thresholdReached = false))
    }
}
