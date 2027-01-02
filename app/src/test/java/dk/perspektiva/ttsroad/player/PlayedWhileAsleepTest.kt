package dk.perspektiva.ttsroad.player

import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.PlaybackInfo
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayedWhileAsleepTest {
    private fun snap(at: Long, id: Int, book: Int = 7, finished: Boolean = false) = HistorySnapshot(
        timestamp = at, mediaId = "chapter:$id", fictionId = book, chapterId = id,
        title = "Chapter $id", fictionTitle = "Book $book", positionMs = 0L, playing = true,
        newlyPlayed = finished,
    )

    private val target = snap(1_000, 10)
    private val completed = snap(2_000, 10, finished = true)

    @Test
    fun `only new completions are eligible including the target when finished later`() {
        val history = listOf(
            snap(500, 9, finished = true), target, completed, snap(3_000, 10),
            snap(4_000, 11, finished = true), snap(5_000, 12),
        )
        val selections = chaptersPlayedAfter(history, target)
        assertEquals(listOf(10, 11), selections.map { it.chapterId })
        assertEquals(setOf(2_000L, 3_000L), selections.first().observedAt)
    }

    @Test
    fun `a continuous advance names the second book and leaves it out of the default selection`() {
        val secondBook = snap(3_000, 20, book = 8, finished = true)
        val offer = chaptersPlayedAfter(listOf(target, completed, secondBook), target)
        assertEquals(listOf("Book 7", "Book 8"), offer.map { it.fictionTitle })
        assertEquals(listOf(true, false), offer.map { it.startingBook })
    }

    @Test
    fun `partial chapters and replaying previously finished chapters provide no automatic marks`() {
        val history = listOf(target, snap(2_000, 11), snap(3_000, 12), snap(4_000, 0, 0, true))
        assertTrue(chaptersPlayedAfter(history, target).isEmpty())
    }

    @Test
    fun `a new session never joins the interrupted one even on a short break`() {
        val next = snap(3_000, 90, 8, true)
        for (resume in listOf(
            next.copy(startsSession = true),
            next.copy(timestamp = 6 * 3_600_000L),
            next.copy(timestamp = 500),
            next.copy(account = "other"),
        )) {
            val offer = chaptersPlayedAfter(listOf(target, completed, resume), target)
            assertEquals(listOf(10), offer.map { it.chapterId })
        }
        val paused = completed.copy(playing = false)
        val offer = chaptersPlayedAfter(listOf(target, paused, next), target)
        assertEquals(listOf(10), offer.map { it.chapterId })
    }

    @Test
    fun `a later revisit protects even the earlier session's chapter`() {
        val history = listOf(target, completed, snap(3_000, 11, finished = true), snap(3_600_000, 10))
        assertEquals(listOf(11), chaptersPlayedAfter(history, target).map { it.chapterId })
    }

    @Test
    fun `an older log or remote jump and previously completed target are always safe`() {
        val history = listOf(target, completed)
        assertTrue(chaptersPlayedAfter(history, target.copy(timestamp = 900)).isEmpty())
        assertTrue(chaptersPlayedAfter(history, completed).isEmpty())
        val old = target.copy(playing = null)
        assertTrue(chaptersPlayedAfter(listOf(old, completed), old).isEmpty())
    }

    @Test
    fun `a server update must still be a played mark from this chapter and time`() {
        val offer = chaptersPlayedAfter(listOf(target, completed, snap(3_000, 10)), target).single()
        fun row(at: Long?, played: Boolean = true) = ChapterSummary(
            id = 10, fictionId = 7,
            playback = PlaybackInfo(isPlayed = played, lastListenedAt = at?.let { Instant.ofEpochMilli(it).toString() }),
        )
        assertTrue(offer.stillAppliesTo(row(2_000L)))
        assertTrue(offer.stillAppliesTo(row(3_000L)))
        assertFalse(offer.stillAppliesTo(row(1_999L)))
        assertFalse(offer.stillAppliesTo(row(3_001L)))
        assertFalse(offer.stillAppliesTo(row(2_500L)))
        assertFalse(offer.stillAppliesTo(row(2_000L, false)))
        assertFalse(offer.stillAppliesTo(row(2_000L).copy(fictionId = 20)))
        assertFalse(offer.stillAppliesTo(row(null)))
        assertFalse(offer.stillAppliesTo(row(2_000L).copy(id = 12)))
    }
}
