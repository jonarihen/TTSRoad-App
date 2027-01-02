package dk.perspektiva.ttsroad.media

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.QueueItem
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A book edited while it is playing (#568).
 *
 * Against a real [ExoPlayer] rather than a fake, because the claim worth testing is Media3's and
 * not this app's: that an item replaced by a copy with the same URI is updated where it stands.
 * If it were removed and added instead, the chapter that is playing would start again — and a
 * stand-in player would have agreed with whatever the test supposed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QueuedFictionEditTest {

    private val server = "https://server.example.com"
    private val oldCover = "$server/cover/3.jpg?v=1"
    private val newCover = Uri.parse("$server/cover/3.jpg?v=2")

    private val book = FictionSummary(
        id = 3,
        title = "Magic Smithing",
        author = "Kosnik4",
        coverImageUrl = oldCover,
    )
    private val otherBook = FictionSummary(
        id = 9,
        title = "Ashes of Aether",
        author = "Someone Else",
        coverImageUrl = "$server/cover/9.jpg?v=1",
    )
    private val edit = QueuedFictionEdit(
        fictionId = 3,
        title = "Magic-Smithing",
        author = "kosnik4",
        coverImageUrl = "/cover/3.jpg?v=2",
    )

    private lateinit var player: ExoPlayer

    @Before
    fun setUp() {
        player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()
    }

    @After
    fun tearDown() {
        player.release()
    }

    private fun chapter(fiction: FictionSummary, chapterId: Int): MediaItem = TtsRoadMediaItems.chapter(
        ChapterSummary(
            id = chapterId,
            fictionId = fiction.id,
            title = "Chapter $chapterId",
            audioDuration = 2_460.0,
            audioDurationLabel = "41 min",
            audio = AudioInfo(url = "$server/audio/${fiction.id}/$chapterId.mp3"),
        ),
        fiction,
        server,
    )!!

    private fun upNext(fiction: FictionSummary, chapterId: Int): MediaItem = TtsRoadMediaItems.queueItem(
        QueueItem(
            id = chapterId,
            position = 0,
            chapterId = chapterId,
            chapterTitle = "Chapter $chapterId",
            fictionId = fiction.id,
            fictionTitle = fiction.title,
            coverImageUrl = fiction.coverImageUrl,
            audio = AudioInfo(url = "$server/audio/${fiction.id}/$chapterId.mp3"),
        ),
        server,
    )!!

    private fun queue(): List<MediaItem> =
        (0 until player.mediaItemCount).map(player::getMediaItemAt)

    private fun windowUids(): List<Any> {
        val timeline = player.currentTimeline
        return (0 until timeline.windowCount).map { timeline.getWindow(it, Timeline.Window()).uid }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun idle() {
        // ExoPlayer processes playlist changes on its own looper. A main-only drain
        // can deliver the first edit's acknowledgements to the listener for the repeat.
        val processed = CountDownLatch(1)
        check(Handler(player.playbackLooper).post { processed.countDown() })
        assertTrue("ExoPlayer did not finish updating the queue", processed.await(10, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `confirmed deletion clears a matching paused or playing queue only for its owner`() {
        for (playing in listOf(false, true)) {
            player.setMediaItems(listOf(chapter(book, 1), chapter(book, 2)), 1, 23_000L)
            player.playWhenReady = playing
            val original = queue()
            clearDeletedFiction(player, otherBook.id) { true }
            clearDeletedFiction(player, book.id) { false }
            idle()
            assertEquals(original, queue())
            assertEquals(playing, player.playWhenReady)
            assertEquals(23_000L, player.currentPosition)

            clearDeletedFiction(player, book.id) { true }
            idle()
            assertTrue(queue().isEmpty())
            assertNull(player.currentMediaItem)
            assertEquals(false, player.playWhenReady)
        }
    }

    @Test
    fun `deleting a different book removes its queued chapters without replacing what is playing`() {
        val other = upNext(otherBook, 12)
        val later = upNext(otherBook, 15)
        player.setMediaItems(
            listOf(upNext(book, 11), other, upNext(book, 13), upNext(book, 14), later),
            1, 23_000L,
        )
        player.playWhenReady = true
        idle()
        val currentWindow = windowUids()[1]
        clearDeletedFiction(player, book.id) { true }
        idle()
        assertEquals(listOf(other, later), queue())
        assertEquals(currentWindow, windowUids().first())
        assertEquals(other, player.currentMediaItem)
        assertTrue(player.playWhenReady)
        assertEquals(23_000L, player.currentPosition)
    }

    @Test
    fun `every chapter of the edited book takes the new cover title and author`() {
        player.setMediaItems(listOf(chapter(book, 1), chapter(book, 2), chapter(book, 3)))

        assertEquals(3, adoptFictionEdit(player, edit, newCover))

        queue().forEach { item ->
            assertEquals(newCover, item.mediaMetadata.artworkUri)
            assertEquals("Magic-Smithing", item.mediaMetadata.albumTitle.toString())
            assertEquals("kosnik4", item.mediaMetadata.artist.toString())
        }
        // What the mini player, the notification and the widget are drawn from.
        assertEquals(newCover, player.mediaMetadata.artworkUri)
        assertEquals("Magic-Smithing", player.mediaMetadata.albumTitle.toString())
    }

    @Test
    fun `the chapter that is playing is updated where it stands`() {
        player.setMediaItems(listOf(chapter(book, 1), chapter(book, 2), chapter(book, 3)), 1, 42_000L)
        idle()
        val before = windowUids()
        val events = mutableListOf<String>()
        player.addListener(
            object : Player.Listener {
                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    events += "discontinuity"
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    events += "transition"
                }

                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                    events += "metadata"
                }
            },
        )

        adoptFictionEdit(player, edit, newCover)
        idle()

        // The same windows: updated, not taken out and put back. That is what keeps the audio
        // going, and what keeps GrowingPlaybackQueue from reading the edit as a new queue.
        assertEquals(before, windowUids())
        assertEquals(1, player.currentMediaItemIndex)
        assertEquals(42_000L, player.currentPosition)
        assertEquals(listOf("chapter:1", "chapter:2", "chapter:3"), queue().map { it.mediaId })
        // And the listeners that redraw "now playing" are told, once, with nothing else.
        assertEquals(listOf("metadata"), events)
    }

    @Test
    fun `nothing but the book's own details changes on an item`() {
        val original = chapter(book, 2)
        player.setMediaItems(listOf(original))

        adoptFictionEdit(player, edit, newCover)

        val item = queue().single()
        assertEquals(original.mediaId, item.mediaId)
        assertEquals(original.localConfiguration?.uri, item.localConfiguration?.uri)
        // Without this the item comes back from a controller with no URI at all.
        assertEquals(original.requestMetadata.mediaUri, item.requestMetadata.mediaUri)
        assertEquals("Chapter 2", item.mediaMetadata.title.toString())
        // A chapter in its own book's queue is subtitled with its length, not its book.
        assertEquals("41 min", item.mediaMetadata.subtitle.toString())
        assertEquals(original.mediaMetadata.durationMs, item.mediaMetadata.durationMs)
        val extras = item.mediaMetadata.extras!!
        assertEquals(3, extras.getInt("fiction_id"))
        assertEquals(2, extras.getInt("chapter_id"))
        assertEquals(server, extras.getString(AudioServerUrlExtra))
    }

    @Test
    fun `another book in the same queue keeps its own cover`() {
        player.setMediaItems(listOf(upNext(book, 1), upNext(otherBook, 50), upNext(book, 2)))

        assertEquals(2, adoptFictionEdit(player, edit, newCover))

        val (first, other, last) = queue()
        assertEquals(newCover, first.mediaMetadata.artworkUri)
        assertEquals(newCover, last.mediaMetadata.artworkUri)
        assertEquals(Uri.parse("$server/cover/9.jpg?v=1"), other.mediaMetadata.artworkUri)
        assertEquals("Ashes of Aether", other.mediaMetadata.albumTitle.toString())
        // An Up Next row is subtitled with its book, so the subtitle follows a renamed book.
        assertEquals("Magic-Smithing", first.mediaMetadata.subtitle.toString())
        assertEquals("Ashes of Aether", other.mediaMetadata.subtitle.toString())
    }

    @Test
    fun `a book that lost its cover does not keep the old one`() {
        player.setMediaItems(listOf(chapter(book, 1)))

        assertEquals(1, adoptFictionEdit(player, edit.copy(coverImageUrl = null), artwork = null))

        assertNull(queue().single().mediaMetadata.artworkUri)
    }

    @Test
    fun `items another account queued are left alone`() {
        val mine = chapter(book, 1)
        val theirs = chapter(book, 2)
        player.setMediaItems(listOf(mine, theirs))

        val changed = adoptFictionEdit(player, edit, newCover) { it.mediaId == mine.mediaId }

        assertEquals(1, changed)
        assertEquals(newCover, queue()[0].mediaMetadata.artworkUri)
        assertEquals(Uri.parse(oldCover), queue()[1].mediaMetadata.artworkUri)
    }

    @Test
    fun `an edit already in the queue changes nothing and tells nobody`() {
        player.setMediaItems(listOf(chapter(book, 1), chapter(book, 2)))
        adoptFictionEdit(player, edit, newCover)
        idle()
        var told = false
        player.addListener(
            object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    told = true
                }
            },
        )

        assertEquals(0, adoptFictionEdit(player, edit, newCover))
        idle()

        assertTrue(!told)
    }

    @Test
    fun `a book that is not in the queue changes nothing`() {
        player.setMediaItems(listOf(chapter(otherBook, 50)))

        assertEquals(0, adoptFictionEdit(player, edit, newCover))
        player.clearMediaItems()
        assertEquals(0, adoptFictionEdit(player, edit, newCover))
    }

    @Test
    fun `the edit survives the trip to the service`() {
        val sent = QueuedFictionEdit.of(book.copy(title = "Magic-Smithing", coverImageUrl = "/cover/3.jpg?v=2"))

        assertEquals(sent, QueuedFictionEdit.from(sent.toBundle()))
        // A book with neither author nor cover is still an edit: it says there are none.
        val bare = QueuedFictionEdit(fictionId = 3, title = "Magic-Smithing", author = null, coverImageUrl = null)
        assertEquals(bare, QueuedFictionEdit.from(bare.toBundle()))
    }

    @Test
    fun `the cover is resolved the way the queue's own items were`() {
        // A server-owned cover goes to the address the listener signed in to, whatever BASE_URL
        // the server believes it has.
        assertEquals(newCover, edit.artworkFor(server))
        assertEquals(
            newCover,
            edit.copy(coverImageUrl = "https://configured.example.org/cover/3.jpg?v=2").artworkFor(server),
        )
        // Artwork that lives elsewhere stays there; it is never moved onto the server's origin.
        val cdn = "https://www.royalroadcdn.com/public/covers-large/12345-magic-smithing.jpg"
        assertEquals(Uri.parse(cdn), edit.copy(coverImageUrl = cdn).artworkFor(server))
        assertNull(edit.copy(coverImageUrl = null).artworkFor(server))
    }

    @Test
    fun `a bundle that names no book or no title is refused`() {
        assertNull(QueuedFictionEdit.from(Bundle()))
        assertNull(QueuedFictionEdit.from(edit.copy(fictionId = 0).toBundle()))
        assertNull(QueuedFictionEdit.from(edit.copy(title = " ").toBundle()))
    }
}
