package dk.perspektiva.ttsroad.media

import android.os.Bundle
import androidx.media3.common.MediaItem
import dk.perspektiva.ttsroad.core.AudioAuthSnapshot
import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.LibraryResponse
import dk.perspektiva.ttsroad.data.PlaybackInfo
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.download.ChapterDownloadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CarSelectionTest {
    private val server = "https://books.example.org"
    private val fiction = FictionSummary(id = 9, title = "Clockwork")
    private val chapters = (1..4).map { id ->
        ChapterSummary(
            id = id, fictionId = 9, title = "Part $id",
            audio = AudioInfo(url = "$server/audio/$id.mp3"),
            playback = PlaybackInfo(positionSeconds = if (id == 1) 35.0 else 0.0),
        )
    }
    private val downloads = listOf(1, 2, 4).associate { id ->
        TtsRoadMediaIds.chapter(id) to ChapterDownload(ChapterDownloadState.Downloaded, fictionId = 9)
    }
    private val saved = PlaybackBook(fiction, chapters, emptyList(), chapters.first(), offline = true)

    private fun requested(id: String, extras: Bundle? = null) = MediaItem.Builder()
        .setMediaId(id)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setExtras(extras).build())
        .build()

    @Test
    fun `framework id only playback remembers the book but drops it on account change`() {
        val history = BrowsedChapters()
        val item = requested("chapter:1")
        val browse = saved.browseRows(server, downloads)
        history.remember(browse)
        assertEquals(CarSelection(9, 1), history.selection(item))
        assertEquals(CarSelection(9, 1), history.selection(browse[1]))
        history.clear()
        assertEquals(CarSelection(chapterId = 1), history.selection(item))
        assertNull(history.selection(requested("chapter:-1")))
        assertNull(history.selection(requested("1")))
    }

    @Test
    fun `a legacy request bundle can supply the fiction but cannot override a different chapter or account`() {
        val history = BrowsedChapters()
        val row = withAudioOrigin(saved.browseRows(server, downloads)[1], AudioAuthSnapshot(server, account = "one"))
        val extras = row.mediaMetadata.extras
        val request = requested("chapter:1", extras)
        assertEquals(CarSelection(9, 1), history.selection(request))
        val partial = requested("", extras).buildUpon().setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder().setExtras(Bundle().apply { putInt("other", 1) }).build(),
        ).build()
        assertEquals(CarSelection(9, 1), history.selection(partial))
        assertEquals(CarSelection(chapterId = 4), history.selection(requested("chapter:4", extras)))
        assertFalse(audioItemFromSession(request, AudioAuthSnapshot(server, account = "two")))
        assertEquals(CarSelection(9), history.selection(requested("resume:9", extras)))
        assertEquals(CarSelection(9), history.selection(requested("fiction:9")))
    }

    @Test
    fun `permanent removal cannot trigger stale fallback but a server outage can`() {
        fun unavailable(status: Int) = retrofit2.HttpException(
            retrofit2.Response.error<Any>(status, okhttp3.ResponseBody.create(null, "")),
        ).bookUnavailable()
        assertEquals(true, unavailable(404))
        assertEquals(true, unavailable(410))
        assertEquals(false, unavailable(503))
    }

    @Test
    fun `a voice request is separate from resume and an empty request has no target`() {
        val history = BrowsedChapters()
        val request = MediaItem.RequestMetadata.Builder().setSearchQuery("Play Clockwork").build()
        assertEquals(CarSelection(query = "Play Clockwork"), history.selection(MediaItem.Builder().setRequestMetadata(request).build()))
        assertNull(history.selection(MediaItem.EMPTY))
    }

    @Test
    fun `offline folders never advertise an unavailable resume or chapter`() {
        assertEquals(emptyList<MediaItem>(), saved.browseRows(server, emptyMap()))
        val withoutFirst = downloads - "chapter:1"
        assertEquals(listOf("chapter:2", "chapter:4"), saved.browseRows(server, withoutFirst).map { it.mediaId })
        val shelf = LibraryResponse(continueListening = listOf(chapters.first()), recentChapters = chapters)
        val filtered = shelf.playableOffline(withoutFirst)
        assertEquals(emptyList<ChapterSummary>(), filtered.continueListening)
        assertEquals(listOf(2, 4), filtered.recentChapters.map { it.resolvedChapterId })
        assertFalse(chapters.first().availableIn(mapOf("chapter:1" to downloads.getValue("chapter:1").copy(fictionId = 8))))
    }

    @Test
    fun `the folder shows a deliberate restart after a gap but the queue stops before it`() {
        assertEquals(listOf("resume:9", "chapter:1", "chapter:2", "chapter:4"), saved.browseRows(server, downloads).map { it.mediaId })
        fun queue(index: Int) = offlineResume(saved.chapters[index], fiction, server, downloads, saved.chapters) as OfflineResume.Play
        assertEquals(listOf("chapter:1", "chapter:2"), queue(0).items.map { it.mediaId })
        assertEquals(35_000L, queue(0).startPositionMs)
        assertEquals(listOf("chapter:4"), queue(3).items.map { it.mediaId })
    }
}
