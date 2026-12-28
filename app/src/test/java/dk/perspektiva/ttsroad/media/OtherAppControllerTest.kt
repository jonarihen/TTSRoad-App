package dk.perspektiva.ttsroad.media

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The media service is exported, so anything installed can connect to it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OtherAppControllerTest {
    private val addresses = listOf("https://books.example/", "http://192.168.1.10:8787/tts/")

    private fun item(uri: String?, cacheKey: String? = null) = MediaItem.Builder()
        .setMediaId("chapter:7")
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Seven").build())
        .apply {
            if (uri != null) {
                setUri(uri)
                setCustomCacheKey(cacheKey)
            }
        }
        .build()

    @Test
    fun `audio on one of the session's own addresses is accepted, without the caller's cache key`() {
        for (uri in listOf("https://books.example/audio/a/1.mp3", "http://192.168.1.10:8787/tts/audio/a/1.mp3")) {
            val accepted = itemFromAnotherApp(item(uri, cacheKey = "someone-elses"), addresses)

            assertNotNull(uri, accepted)
            assertEquals(Uri.parse(uri), accepted!!.localConfiguration?.uri)
            assertNull(accepted.localConfiguration?.customCacheKey)
            assertEquals("chapter:7", accepted.mediaId)
            assertEquals("Seven", accepted.mediaMetadata.title)
        }
    }

    @Test
    fun `audio from anywhere else is refused, even on a chapter's path`() {
        for (uri in listOf(
            "https://attacker.example/audio/a/1.mp3",
            "https://books.example/api/mobile/me",
            "http://books.example/audio/a/1.mp3",
            "file:///data/data/dk.perspektiva.ttsroad/files/x",
        )) {
            assertNull(uri, itemFromAnotherApp(item(uri), addresses))
        }
    }

    @Test
    fun `the url a controller sends back in the request metadata is the one checked`() {
        val smuggled = item("https://books.example/audio/a/1.mp3").buildUpon()
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setMediaUri(Uri.parse("https://attacker.example/audio/a/1.mp3"))
                    .build(),
            )
            .build()

        assertNull(itemFromAnotherApp(smuggled, addresses))
    }

    @Test
    fun `a browse selection or a spoken query names no url and passes`() {
        val accepted = itemFromAnotherApp(item(uri = null), addresses)

        assertNotNull(accepted)
        assertNull(accepted!!.localConfiguration)
    }

    private fun controller(name: String, trusted: Boolean, verified: Boolean, version: Int = 1_010_000) =
        MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            name, 1, 10_001, version, 0, trusted, Bundle.EMPTY, verified,
        )

    @Test
    fun `only this app, the system and a verified car may write to the account`() {
        val stranger = controller("com.example.other", trusted = false, verified = true)
        assertFalse(mayWriteToAccount(stranger, own = false, car = false))
        assertTrue(mayWriteToAccount(stranger, own = true, car = false))
        assertTrue(mayWriteToAccount(controller("com.android.systemui", true, true), own = false, car = false))

        val car = "com.google.android.projection.gearhead"
        assertTrue(mayWriteToAccount(controller(car, trusted = false, verified = true), own = false, car = true))
        assertFalse(mayWriteToAccount(controller(car, trusted = false, verified = false), own = false, car = true))
        // Before Android 13 a car on the legacy API is never marked verified.
        val legacy = controller(
            car,
            trusted = false,
            verified = false,
            version = MediaSession.ControllerInfo.LEGACY_CONTROLLER_VERSION,
        )
        assertTrue(mayWriteToAccount(legacy, own = false, car = true))
    }
}
