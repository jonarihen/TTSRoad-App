package dk.perspektiva.ttsroad.download

import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.PlaybackInfo
import dk.perspektiva.ttsroad.description
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.player.QueueItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineListeningTest {
    private val chapters = (40..45).map { id ->
        ChapterSummary(
            id = id, fictionId = 7, displayNumber = id.toDouble(), playable = true,
            audio = AudioInfo(url = "https://example.test/audio/$id.mp3"), audioDuration = 4320.0,
            playback = if (id == 42) PlaybackInfo(positionSeconds = 2160.0) else null,
        )
    }

    private fun saved(vararg ids: Int) = ids.associate {
        "chapter:$it" to ChapterDownload(ChapterDownloadState.Downloaded, fictionId = 7)
    }

    @Test
    fun `only continuous audio counts and the batch fills a hole without replacing later chapters`() {
        val plan = offlineListening(chapters, saved(42, 43, 45))!!
        assertEquals(listOf(42, 43), plan.available.map { it.id })
        assertEquals(44, plan.gap?.id)
        assertEquals(listOf(44), plan.batch.map { it.id })
        assertEquals("Download from 44", plan.downloadLabel)
        assertEquals(6480.0, plan.secondsAt(1f)!!, 0.001)
        assertEquals("1h 12m offline at 1.5× · through chapter 43 · 44 missing", plan.description(1.5f))
        assertEquals(4320.0, plan.secondsAt(1f, 4320.0)!!, 0.001)
    }

    @Test
    fun `another book or a removed playing chapter uses this book's resume`() {
        val state = PlayerUiState(fictionId = 8, queue = listOf(QueueItem("chapter:40", "Other")))
        assertNull(state.chapterIn(7))
        for (start in listOf(state.chapterIn(7), 99)) {
            val plan = offlineListening(chapters, emptyMap(), start)!!
            assertEquals(42, plan.start.id)
            assertEquals(listOf(42, 43, 44, 45), plan.batch.map { it.id })
        }
        assertEquals(40, offlineListening(chapters, emptyMap(), state.copy(fictionId = 7).chapterIn(7))?.start?.id)
    }

    @Test
    fun `nothing ahead means no download even with missing earlier chapters`() {
        val plan = offlineListening(chapters, saved(42, 43, 44, 45))!!
        assertTrue(plan.batch.isEmpty())
        assertNull(plan.gap)
        assertEquals("Downloaded ahead", plan.downloadLabel)
    }

    @Test
    fun `waiting audio stops the estimate and is never queued twice`() {
        val waiting = saved(42, 45) + ("chapter:43" to ChapterDownload(ChapterDownloadState.Queued))
        val plan = offlineListening(chapters, waiting)!!
        assertEquals(43, plan.gap?.id)
        assertEquals(listOf(44), plan.batch.map { it.id })
        assertTrue(plan.description(1f).endsWith("43 queued"))
    }

    @Test
    fun `unknown length leaves an honest range and stale audio stays labelled`() {
        val rows = chapters.map { if (it.id == 43) it.copy(audioDuration = null) else it }
        val plan = offlineListening(rows, saved(42, 43), staleIds = setOf(42))!!
        assertNull(plan.secondsAt(1.5f))
        assertEquals("Offline · through chapter 43 · older audio · 44 missing", plan.description(1.5f))
    }
}
