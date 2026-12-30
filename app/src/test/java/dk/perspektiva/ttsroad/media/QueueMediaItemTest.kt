package dk.perspektiva.ttsroad.media

import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.QueueItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Queue entries as [android.media.MediaMetadata] items for the car.
 *
 * The MediaItem contract is easy to break silently: an item missing its extras plays but never
 * saves progress, and one missing `requestMetadata.mediaUri` comes back from the binder with no
 * URI at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QueueMediaItemTest {

    private val entry = QueueItem(
        id = 11,
        position = 0,
        chapterId = 42,
        chapterTitle = "The Gate",
        chapterNumber = 7.0,
        fictionId = 3,
        fictionTitle = "Ashes of Aether",
        audioDuration = 1_800.0,
        positionSeconds = 120.0,
        audio = AudioInfo(url = "https://server.example.com/audio/ashes/42.mp3"),
    )

    private val serverUrl = "https://server.example.com"

    private fun item(
        entry: QueueItem = this.entry,
        host: String? = serverUrl,
    ) = TtsRoadMediaItems.queueItem(entry, host)

    @Test
    fun `automatic handoff uses the same restart rule as direct play`() {
        fun start(row: QueueItem) = item(row)!!.mediaMetadata.extras!!.getDouble("position_seconds")
        assertEquals(0.0, start(entry.copy(audioDuration = 600.0, positionSeconds = 595.0, isPlayed = true)), 0.0)
        assertEquals(0.0, start(entry.copy(audioDuration = 600.0, positionSeconds = 580.0)), 0.0)
        assertEquals(0.0, start(entry.copy(isPlayed = true)), 0.0)
        assertEquals(120.0, start(entry), 0.0)
    }

    @Test
    fun `the media id is a chapter id like any other`() {
        // An item played from the queue must be indistinguishable downstream from one played from
        // a fiction, or progress sync and queue expansion stop recognising it.
        val item = item(entry)

        assertEquals("chapter:42", item?.mediaId)
    }

    @Test
    fun `the extras progress sync reads are all present`() {
        val extras = item(entry)?.mediaMetadata?.extras

        assertNotNull(extras)
        assertEquals(3, extras?.getInt("fiction_id"))
        assertEquals(42, extras?.getInt("chapter_id"))
        assertEquals(7.0, extras?.getDouble("display_number") ?: 0.0, 0.001)
        assertEquals(120.0, extras?.getDouble("position_seconds") ?: 0.0, 0.001)
    }

    @Test
    fun `the playback uri is also set as request metadata`() {
        // Controllers hand items back across the binder with the playback URI stripped; the
        // request metadata is what BrowserCallback.restoreItem puts back.
        val item = item(entry)

        assertNotNull(item?.requestMetadata?.mediaUri)
        assertEquals(
            item?.localConfiguration?.uri.toString(),
            item?.requestMetadata?.mediaUri.toString(),
        )
    }

    @Test
    fun `the stream version survives the controller without changing the server path or query`() {
        val url = "$serverUrl/audio/ashes/42.mp3?edition=2"
        val hash = "ab".repeat(32)
        val audio = AudioInfo(url = url)
        val nested = item(entry.copy(audio = audio.copy(sha256 = hash)))!!
        val flat = item(entry.copy(audio = audio, audioSha256 = hash.uppercase()))!!
        val uri = nested.requestMetadata.mediaUri!!

        assertEquals(uri, nested.localConfiguration?.uri)
        assertEquals(uri, flat.requestMetadata.mediaUri)
        assertEquals(url, uri.toString().substringBefore('#'))
        assertTrue(uri.fragment.orEmpty().contains(hash))
        assertEquals(url, item(entry.copy(audio = audio.copy(sha256 = "bad")))?.requestMetadata?.mediaUri.toString())
    }

    @Test
    fun `an entry with no audio is not offered`() {
        // Rather than an item that appears in the car and fails on tap.
        assertNull(item(entry.copy(audio = null)))
    }

    @Test
    fun `the fiction is the subtitle, because the list crosses books`() {
        val metadata = item(entry)?.mediaMetadata

        assertEquals("The Gate", metadata?.title)
        assertEquals("Ashes of Aether", metadata?.subtitle)
        assertEquals("Ashes of Aether", metadata?.albumTitle)
    }

    @Test
    fun `it is playable and not browsable`() {
        val metadata = item(entry)?.mediaMetadata

        assertEquals(true, metadata?.isPlayable)
        assertEquals(false, metadata?.isBrowsable)
    }

    @Test
    fun `a duration is carried in milliseconds`() {
        assertEquals(1_800_000L, item(entry)?.mediaMetadata?.durationMs)
    }

    @Test
    fun `an unstarted chapter carries no resume position`() {
        val extras = item(entry.copy(positionSeconds = 0.0))
            ?.mediaMetadata
            ?.extras

        assertTrue(extras?.containsKey("position_seconds") != true)
    }

    @Test
    fun `the audio host is rewritten to the address actually signed in to`() {
        // The backend builds URLs from its own configured BASE_URL, which is not necessarily the
        // address the phone reached it on.
        val item = item(entry, host = "http://10.0.2.2:8000")

        assertTrue(
            item?.localConfiguration?.uri.toString(),
            item?.localConfiguration?.uri.toString().startsWith("http://10.0.2.2:8000"),
        )
    }

    @Test
    fun `an untitled entry still has something to show`() {
        val metadata = item(entry.copy(chapterTitle = null))?.mediaMetadata

        assertEquals("Chapter", metadata?.title)
    }

    @Test
    fun `an entry with an unusable serverUrl is not offered`() {
        assertNull(item(entry, host = null))
        assertNull(item(entry, host = ""))
        assertNull(item(entry, host = "not-a-url"))
    }
}
