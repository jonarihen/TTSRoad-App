package dk.perspektiva.ttsroad.player

import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.PlaybackInfo
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.withUnsent
import dk.perspektiva.ttsroad.widget.NowPlayingSnapshot
import dk.perspektiva.ttsroad.widget.observedPositionTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalListeningTest {
    private val session = SessionState("https://server.example.com", "login", "reader")
    private val note = NowPlayingSnapshot(
        fictionId = 3, chapterId = 42, positionMs = 90_000, durationMs = 90_000,
        updatedAt = 5_001, ownerKey = historyAccountKey(session),
    )
    private val chapter = ChapterSummary(id = 42, fictionId = 3, audioDuration = 90.0)
    private val played = chapter.copy(playback = PlaybackInfo(isPlayed = true))

    private fun pending(mark: Boolean) = PendingProgress(
        fictionId = 3, chapterId = 42, positionSeconds = 89.9, isPlayed = mark,
        clientUpdatedAt = iso8601Utc(5_000), recordedAtMillis = 5_000,
        ownerServerUrl = session.serverUrl, ownerAccount = session.username,
    )

    @Test
    fun `a later widget snapshot at the end respects disabled auto marking`() {
        val decision = PlayedThreshold.reached(
            note.positionMs, note.durationMs, autoMarkEnabled = false, queueEnded = true,
        )
        val positions = localListeningPositions(session, listOf(pending(decision)), note)
        val restored = listOf(chapter).withUnsent(positions).single()
        assertEquals(90.0, restored.resolvedPositionSeconds, 0.0)
        assertFalse(restored.resolvedIsPlayed)
        assertFalse(listOf(played).withUnsent(positions).single().resolvedIsPlayed)
    }

    @Test
    fun `republishing an old finished chapter cannot erase a newer local or server pause`() {
        val stopped = note.copy(positionRecordedAt = 1_000L)
        val pause = pending(false).copy(positionSeconds = 24.5)
        val local = localListeningPositions(session, listOf(pause), stopped)
        assertEquals(24.5, local.single().positionSeconds, 0.0)

        val remote = chapter.copy(playback = PlaybackInfo(positionSeconds = 24.5, lastListenedAt = pause.clientUpdatedAt))
        val positions = localListeningPositions(session, emptyList(), stopped)
        assertEquals(24.5, listOf(remote).withUnsent(positions).single().startPositionSeconds, 0.0)
    }

    @Test
    fun `a redraw after yielding to a newer remote reset cannot revive the paused chapter offline`() {
        val saved = pending(mark = false).copy(positionSeconds = 90.0)
        assertEquals(saved.recordedAtMillis, note.observedPositionTime(saved))
        for (different in listOf(null, saved.copy(chapterId = 99), saved.copy(fictionId = 9), saved.copy(positionSeconds = 12.0))) {
            val redrawn = note.copy(positionRecordedAt = note.observedPositionTime(different), updatedAt = 25_000L)
            assertTrue(localListeningPositions(session, emptyList(), redrawn).isEmpty())
        }
        val active = note.copy(isPlaying = true)
        assertEquals(null, active.observedPositionTime(null))
        val rewind = saved.copy(positionSeconds = 0.0)
        assertEquals(rewind.recordedAtMillis, note.copy(positionMs = 0).observedPositionTime(rewind))
    }

    @Test
    fun `a widget snapshot alone cannot mark or unmark a chapter`() {
        val positions = localListeningPositions(session, emptyList(), note)
        assertFalse(listOf(chapter).withUnsent(positions).single().resolvedIsPlayed)
        assertTrue(listOf(played).withUnsent(positions).single().resolvedIsPlayed)
    }

    @Test
    fun `a newer widget position preserves a pending played mark during replay`() {
        val positions = localListeningPositions(session, listOf(pending(true)), note.copy(positionMs = 12_000))
        val restored = listOf(chapter).withUnsent(positions).single()
        assertEquals(12.0, restored.resolvedPositionSeconds, 0.0)
        assertTrue(restored.resolvedIsPlayed)
    }
}
