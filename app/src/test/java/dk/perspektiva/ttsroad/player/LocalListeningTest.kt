package dk.perspektiva.ttsroad.player

import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.PlaybackInfo
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.withUnsent
import dk.perspektiva.ttsroad.widget.NowPlayingSnapshot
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
