package dk.perspektiva.ttsroad.media

import androidx.media3.common.C
import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.LibraryResponse
import dk.perspektiva.ttsroad.data.PlaybackInfo
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.withLocalListening
import dk.perspektiva.ttsroad.data.withUnsent
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.download.ChapterDownloadState
import dk.perspektiva.ttsroad.player.PendingProgress
import dk.perspektiva.ttsroad.player.historyAccountKey
import dk.perspektiva.ttsroad.player.localListeningPositions
import dk.perspektiva.ttsroad.widget.NowPlayingSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** #327: pressing play in an underground car park, with the server out of reach. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineResumeTest {
    private val fiction = FictionSummary(id = 3, title = "Ashes of Aether")
    private val chapter = ChapterSummary(
        id = 42,
        fictionId = 3,
        title = "Chapter 212",
        audio = AudioInfo(url = "https://server.example.com/audio/42.mp3"),
        playback = PlaybackInfo(positionSeconds = 100.0),
    )
    private val server = "https://server.example.com"

    private val session = SessionState(server, "login", "reader")
    private val downloaded = ChapterDownload(ChapterDownloadState.Downloaded, fictionId = 3)
    private fun resume(
        downloaded: Boolean,
        note: NowPlayingSnapshot? = null,
        pending: List<PendingProgress> = emptyList(),
    ): OfflineResume {
        val positions = localListeningPositions(session, pending, note)
        val rows = listOf(chapter).withUnsent(positions)
        val index = if (downloaded) mapOf("chapter:42" to this.downloaded) else emptyMap()
        return offlineResume(rows.single(), fiction, server, index, rows)
    }

    @Test
    fun `a downloaded chapter plays from where the library left it`() {
        val play = resume(downloaded = true) as OfflineResume.Play

        assertEquals("chapter:42", play.items.first().mediaId)
        assertEquals(100_000L, play.startPositionMs)
        assertEquals(42, play.items.first().mediaMetadata.extras?.getInt("chapter_id"))
    }

    @Test
    fun `a single item keeps its own resume if no chapter list could be opened`() {
        val item = requireNotNull(TtsRoadMediaItems.chapter(chapter, fiction, server))
        assertEquals(100_000L, item.fallbackStartPosition(C.TIME_UNSET))
        assertEquals(0L, item.fallbackStartPosition(0L))
        assertEquals(35_000L, item.fallbackStartPosition(35_000L))
    }

    @Test
    fun `the widget's newer note for the same chapter wins`() {
        val note = NowPlayingSnapshot(mediaId = "chapter:42", fictionId = 3, chapterId = 42, positionMs = 130_000L, updatedAt = 5000L, ownerKey = historyAccountKey(session))

        assertEquals(130_000L, (resume(downloaded = true, note = note) as OfflineResume.Play).startPositionMs)
    }

    @Test
    fun `a note about another chapter is ignored`() {
        val note = NowPlayingSnapshot(mediaId = "chapter:7", fictionId = 3, chapterId = 7, positionMs = 130_000L, updatedAt = 5000L, ownerKey = historyAccountKey(session))

        assertEquals(100_000L, (resume(downloaded = true, note = note) as OfflineResume.Play).startPositionMs)
    }

    @Test
    fun `a chapter that is not downloaded says so by name`() {
        val unavailable = resume(downloaded = false)

        assertTrue(unavailable is OfflineResume.Unavailable)
        assertEquals(
            "Can't reach the server, and \"Chapter 212\" is not downloaded",
            (unavailable as OfflineResume.Unavailable).message,
        )
    }

    @Test
    fun `an unsent newer position beats the older saved library`() {
        val pending = PendingProgress(
            3, 42, 250.0, false, "2026-12-29T05:30:00Z", 1798522200000L,
            ownerServerUrl = server, ownerAccount = session.username,
        )
        val oldNote = NowPlayingSnapshot(
            chapterId = 42, fictionId = 3, positionMs = 10L, updatedAt = 100L, ownerKey = historyAccountKey(session),
        )
        val play = resume(true, oldNote, listOf(pending)) as OfflineResume.Play
        assertEquals(250_000L, play.startPositionMs)
        val rewind = resume(true, oldNote, listOf(pending.copy(positionSeconds = 0.0))) as OfflineResume.Play
        assertEquals(0L, rewind.startPositionMs)
    }

    @Test
    fun `a newer account note can move across a chapter while another login cannot`() = runBlocking {
        val rows = (42..45).map { id ->
            chapter.copy(id = id, displayNumber = id.toDouble(), title = "Chapter $id", playback = null)
        }
        val library = LibraryResponse(fictions = listOf(fiction), continueListening = listOf(chapter))
        val note = NowPlayingSnapshot(
            chapterId = 43, fictionId = 3, positionMs = 75_000L, updatedAt = 5000L, ownerKey = historyAccountKey(session),
        )
        val positions = localListeningPositions(session, emptyList(), note)
        assertTrue(localListeningPositions(session.copy(username = "second"), emptyList(), note).isEmpty())
        assertTrue(localListeningPositions(session, emptyList(), note.copy(ownerKey = null)).isEmpty())
        val start = library.withLocalListening(positions) { rows }.continueListening.single()
        val index = listOf(42, 43, 45).associate { "chapter:$it" to downloaded }
        val play = offlineResume(start, fiction, server, index, rows) as OfflineResume.Play
        assertEquals(listOf("chapter:43"), play.items.map { it.mediaId })
        assertEquals(75_000L, play.startPositionMs)
        val from42 = offlineResume(chapter, fiction, server, index, rows) as OfflineResume.Play
        assertEquals(listOf("chapter:42", "chapter:43"), from42.items.map { it.mediaId })
        assertTrue(from42.items.last().mediaMetadata.extras!!.getString("offline_gap")!!.contains("44"))
        val afterDownload = offlineResume(chapter, fiction, server, index + ("chapter:44" to downloaded), rows) as OfflineResume.Play
        assertEquals(4, afterDownload.items.size)
    }
}
