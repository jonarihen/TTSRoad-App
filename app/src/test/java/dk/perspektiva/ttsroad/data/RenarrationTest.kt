package dk.perspektiva.ttsroad.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What "Re-narrate every chapter" says about itself (#564).
 *
 * Server 1.6.0 changed what this action takes away while it runs — finished chapters now stay
 * playable until each is redone — and the app kept describing the older, harsher behaviour. The
 * sentences are tested as sentences because they are the whole of the feature on this side.
 */
class RenarrationTest {

    private fun server(version: String?) = ServerCapabilities(serverVersion = version)

    @Test
    fun `a server from 1_6 on defers re-narration`() {
        assertTrue(server("1.6.0").defersRenarration)
        assertTrue(server("1.6.1").defersRenarration)
        assertTrue(server("1.10.0").defersRenarration)
        assertTrue(server("2.0.0").defersRenarration)
        assertTrue(server("v1.7.3-dev").defersRenarration)
    }

    @Test
    fun `an older server does not`() {
        assertFalse(server("1.5.9").defersRenarration)
        assertFalse(server("0.9.0").defersRenarration)
    }

    @Test
    fun `a server that does not say is not promised the newer behaviour`() {
        // Describing the harsher outcome to a server that is kinder is a surprise in the right
        // direction. The other way round is a book that vanishes after being told it would not.
        assertFalse(server(null).defersRenarration)
        assertFalse(server("").defersRenarration)
        assertFalse(server("unknown").defersRenarration)
        assertFalse(ServerCapabilities.Baseline.defersRenarration)
    }

    @Test
    fun `the version is compared as numbers, not as text`() {
        // "1.10" sorts before "1.6" as a string.
        assertTrue(server("1.10.2").serverAtLeast(1, 6))
        assertFalse(server("1.6.0").serverAtLeast(1, 10))
        assertTrue(server("2.0.0").serverAtLeast(1, 99))
    }

    @Test
    fun `the row says the chapters stay playable when they do`() {
        val deferred = renarrateSubtitle(240, deferred = true)
        val immediate = renarrateSubtitle(240, deferred = false)

        assertTrue(deferred.contains("240 chapters"))
        assertTrue(deferred.contains("stays playable"))
        assertTrue(immediate.contains("from scratch"))
        assertFalse(immediate.contains("playable"))
    }

    @Test
    fun `the confirmation names the cost either way`() {
        for (deferred in listOf(true, false)) {
            val warning = renarrateWarning(240, deferred)

            assertTrue(warning.contains("240 conversions"))
            assertTrue(warning.contains("out-of-date copy"))
            assertTrue(warning.contains("Saved positions and bookmarks are not touched."))
        }
    }

    @Test
    fun `the confirmation only promises playback on a server that keeps it`() {
        assertTrue(renarrateWarning(240, deferred = true).contains("keeps playing until its turn"))
        assertTrue(renarrateWarning(240, deferred = false).contains("none of them can be played"))
    }

    @Test
    fun `every chapter deferred is reported as background work`() {
        val said = renarrateConfirmation(MaintenanceResponse(resetCount = 240, deferredCount = 240))

        assertEquals(
            "240 chapters will be narrated again in the background. They stay playable until then.",
            said,
        )
    }

    @Test
    fun `chapters with no audio to keep are reported apart from the ones that had`() {
        // Three had failed or were still waiting: nothing to keep playing, so they are simply queued.
        val said = renarrateConfirmation(MaintenanceResponse(resetCount = 240, deferredCount = 237))

        assertEquals(
            "237 chapters will be narrated again in the background and stay playable until then. " +
                "3 chapters without audio were queued now.",
            said,
        )
    }

    @Test
    fun `one of each reads as a sentence`() {
        assertEquals(
            "1 chapter will be narrated again in the background and stays playable until then. " +
                "1 chapter without audio was queued now.",
            renarrateConfirmation(MaintenanceResponse(resetCount = 2, deferredCount = 1)),
        )
        assertEquals(
            "1 chapter will be narrated again in the background. It stays playable until then.",
            renarrateConfirmation(MaintenanceResponse(resetCount = 1, deferredCount = 1)),
        )
    }

    @Test
    fun `an older server's answer keeps the older sentence`() {
        // No deferred_count at all before 1.6.0, where every chapter really was requeued at once.
        assertEquals(
            "Requeued 240 chapters.",
            renarrateConfirmation(MaintenanceResponse(resetCount = 240)),
        )
        assertEquals(
            "Requeued 12 chapters.",
            renarrateConfirmation(MaintenanceResponse(resetCount = 12, deferredCount = 0)),
        )
    }

    @Test
    fun `a book with nothing to redo says so`() {
        assertEquals(
            "There was nothing to narrate again.",
            renarrateConfirmation(MaintenanceResponse(resetCount = 0, deferredCount = 0)),
        )
        assertEquals("There was nothing to narrate again.", renarrateConfirmation(MaintenanceResponse()))
    }

    @Test
    fun `a deferred count larger than the total is not believed`() {
        assertEquals(
            "5 chapters will be narrated again in the background. They stay playable until then.",
            renarrateConfirmation(MaintenanceResponse(resetCount = 5, deferredCount = 9)),
        )
    }

    @Test
    fun `the deferred count decodes from the wire`() {
        val moshi = com.squareup.moshi.Moshi.Builder()
            .add(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val response = moshi.adapter(MaintenanceResponse::class.java).fromJson(
            """{"api_version":1,"status":"queued","fiction_id":7,"reset_count":40,"deferred_count":38}""",
        )

        assertEquals(40, response?.resetCount)
        assertEquals(38, response?.deferredCount)
    }
}
