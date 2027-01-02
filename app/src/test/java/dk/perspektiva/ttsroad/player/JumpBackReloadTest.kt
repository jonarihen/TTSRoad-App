package dk.perspektiva.ttsroad.player

import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.ChaptersResponse
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SavedBook
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.download.ChapterDownloadState
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class JumpBackReloadTest {
    private val snap = HistorySnapshot(
        timestamp = 1_700_000_000_000L,
        mediaId = "chapter:7",
        fictionId = 3,
        chapterId = 7,
        title = "Chapter 7",
        fictionTitle = "Ashes of Aether",
        positionMs = 120_000L,
    )

    private val book = SavedBook(
        fiction = FictionSummary(3, "Ashes"),
        chapters = (6..10).map { ChapterSummary(id = it, fictionId = 3, audio = AudioInfo(url = "https://example.test/$it")) },
        ending = null,
    )
    private val local = listOf(7, 8, 10).associate { id ->
        "chapter:$id" to ChapterDownload(ChapterDownloadState.Downloaded, fictionId = 3)
    }

    @Test
    fun `an earlier downloaded moment replaces a shortened queue at the exact position and stops at the gap`() = runBlocking {
        for (connected in listOf(false, true)) {
            var installed: MomentPlayback? = null
            val result = jumpBackTo(snap, seekInQueue = { _, _ -> false }, connected = connected) {
                installed = reloadMoment(
                    it, connected, load = { check(connected); throw IOException("offline") },
                    saved = { book }, downloads = { local },
                )
                true
            }
            assertNull(result)
            val plan = requireNotNull(installed)
            assertEquals(120_000L, plan.positionMs)
            assertEquals(listOf(7, 8), plan.chapters.map { it.resolvedChapterId })
            assertEquals(9, plan.gap?.resolvedChapterId)
            assertEquals(7, plan.chapterId)
        }
    }

    @Test
    fun `a connected phone with a stalled server still reaches its local copy`() = runTest {
        val plan = reloadMoment(
            snap, connected = true, load = { delay(15_000L); error("deadline missed") },
            saved = { book }, downloads = { local },
        )
        assertEquals(7, plan.chapterId)
        assertEquals(9, plan.gap?.resolvedChapterId)
    }

    @Test
    fun `missing audio never substitutes another chapter and leaves the existing queue untouched`() = runBlocking {
        for (saved in listOf(book, null)) {
            var changed = false
            val result = jumpBackTo(snap, seekInQueue = { _, _ -> false }, connected = false) {
                reloadMoment(
                    it, connected = false, load = { error("Offline must skip the network") },
                    saved = { saved }, downloads = { local - "chapter:7" },
                )
                changed = true
                true
            }
            assertTrue(result.orEmpty().contains("Reconnect"))
            assertFalse(changed)
        }
    }

    @Test
    fun `a disconnected streaming queue cannot jump to a chapter that is only on the server`() = runBlocking {
        var changed = false
        val error = jumpBackTo(snap, seekInQueue = { _, _ -> changed = true; true }, connected = false) {
            reloadMoment(
                it, connected = false, load = { error("Offline must skip the network") },
                saved = { book }, downloads = { local - "chapter:7" },
            )
            changed = true
            true
        }
        assertFalse(changed)
        assertTrue(error.orEmpty().contains("not downloaded"))
    }

    @Test
    fun `offline jump into a streamed chapter replaces the queue with its downloaded run`() = runBlocking {
        var replacement: MomentPlayback? = null
        val error = jumpBackTo(snap, seekInQueue = { _, _ -> error("Do not retain a streaming queue") }, connected = false) {
            replacement = reloadMoment(
                it, connected = false, load = { error("Offline must skip the network") },
                saved = { book }, downloads = { local },
            )
            true
        }
        assertNull(error)
        assertEquals(snap.positionMs, replacement?.positionMs)
        assertEquals(listOf(7, 8), replacement?.chapters?.map { it.resolvedChapterId })
        assertEquals(9, replacement?.gap?.resolvedChapterId)
    }

    @Test
    fun `a deleted chapter confirmed by the server never falls back to an old download`() = runBlocking {
        val result = jumpBackTo(snap, seekInQueue = { _, _ -> false }, connected = true) {
            reloadMoment(
                it, connected = true, load = { ChaptersResponse(fiction = book.fiction, chapters = emptyList()) },
                saved = { error("A successful live response wins") }, downloads = { local },
            )
            true
        }
        assertTrue(result.orEmpty().contains("no longer available"))
    }

    @Test
    fun `a removed book has an actionable error and cannot revive an old download`() = runBlocking {
        for (code in listOf(404, 410)) {
            val result = jumpBackTo(snap, seekInQueue = { _, _ -> false }, connected = true) {
                reloadMoment(
                    it, connected = true, load = { throw HttpException(Response.error<Unit>(code, "".toResponseBody(null))) },
                    saved = { error("Do not use the removed book") }, downloads = { local },
                )
                true
            }
            assertTrue(result.orEmpty().contains("Choose another book"))
        }
    }

    @Test
    fun `a proxy answering for a stopped server still reaches the download`() = runBlocking {
        for (code in listOf(502, 503, 504)) {
            val moment = reloadMoment(
                snap, connected = true,
                load = { throw HttpException(Response.error<Unit>(code, "".toResponseBody(null))) },
                saved = { book }, downloads = { local },
            )
            assertEquals(snap.chapterId, moment.chapterId)
            assertEquals(snap.positionMs, moment.positionMs)
        }
        val denied = runCatching {
            reloadMoment(
                snap, connected = true,
                load = { throw HttpException(Response.error<Unit>(403, "".toResponseBody(null))) },
                saved = { error("A refusal is the server's answer") }, downloads = { local },
            )
        }.exceptionOrNull()
        assertEquals(403, (denied as HttpException).code())
    }

    @Test
    fun `a moment still in the queue is a seek, with no reload`() = runBlocking {
        var reloaded = false
        val result = jumpBackTo(snap, seekInQueue = { _, _ -> true }, connected = true) { reloaded = true; true }

        assertNull(result)
        assertFalse(reloaded)
    }

    @Test
    fun `a cleared queue is reloaded at the historical moment`() = runBlocking {
        var reloadedWith: HistorySnapshot? = null
        val result = jumpBackTo(snap, seekInQueue = { _, _ -> false }, connected = true) { reloadedWith = it; true }

        assertNull(result)
        assertEquals(snap, reloadedWith)
    }

    @Test
    fun `an unreachable server is reported rather than swallowed`() = runBlocking {
        val result = jumpBackTo(
            snap,
            seekInQueue = { _, _ -> false },
            connected = true,
            reload = { throw IOException("timeout") },
        )

        assertEquals("Could not load Ashes of Aether: timeout", result)
    }

    @Test
    fun `a queue that could not be installed is reported`() = runBlocking {
        val result = jumpBackTo(snap, seekInQueue = { _, _ -> false }, connected = true) { false }

        assertTrue(result!!.startsWith("Could not start playback"))
    }

    @Test
    fun `a moment with nothing to reload from says so without calling the server`() = runBlocking {
        var reloaded = false
        val result = jumpBackTo(
            snap.copy(fictionId = 0),
            seekInQueue = { _, _ -> false },
            connected = true,
            reload = { reloaded = true; true },
        )

        assertEquals("This moment can no longer be reloaded", result)
        assertFalse(reloaded)
    }
}
