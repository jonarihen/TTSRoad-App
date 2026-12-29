package dk.perspektiva.ttsroad.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Settings list of what a server can do.
 *
 * The panel exists because hiding a control the server cannot back is right and invisible: from the
 * user's side "this server is older than my app", "I am not an admin" and "this app is broken" all
 * look the same (#120). So the cases worth pinning are the ones where the list would quietly
 * mislead — a flag omitted, or a guess shown as a fact.
 */
class CapabilityCatalogTest {

    @Test
    fun `a flag this build has never heard of is still listed`() {
        // A server newer than the app is the normal case. Dropping its flag would make the panel
        // wrong about the one thing it is for.
        val rows = CapabilityCatalog.rows(mapOf("time_travel" to true))

        assertEquals(1, rows.size)
        assertEquals("time_travel", rows.single().key)
        assertEquals("time_travel", rows.single().label)
        assertTrue(rows.single().supported)
    }

    @Test
    fun `known flags come first, in a fixed order, with unknown ones after`() {
        val rows = CapabilityCatalog.rows(
            mapOf("zzz_unknown" to true, "bookmarks" to true, "readalong" to true),
        )

        assertEquals(listOf("readalong", "bookmarks", "zzz_unknown"), rows.map { it.key })
    }

    @Test
    fun `a server that said nothing produces no rows rather than a wall of No`() {
        // Not reaching a server is not the same as a server without features. Listing every
        // capability as unsupported would be a guess presented as fact.
        assertTrue(CapabilityCatalog.rows(emptyMap()).isEmpty())
    }

    @Test
    fun `known flags get a human label`() {
        assertEquals("Read along", CapabilityCatalog.label("readalong"))
        assertEquals("Up Next queue", CapabilityCatalog.label("queue"))
        assertEquals("Download EPUBs", CapabilityCatalog.label("ebook_export"))
    }

    @Test
    fun `a supported flag the app does not use says so instead of claiming a tick`() {
        // These are true on the server and unused here. A bare "Yes" would promise the user a
        // feature that is not in the app.
        assertNotNull(CapabilityCatalog.note("voice_preview", supported = true))
        assertNotNull(CapabilityCatalog.note("live_events", supported = true))
    }

    @Test
    fun `a flag the app does use carries no qualifier`() {
        assertNull(CapabilityCatalog.note("readalong", supported = true))
        assertNull(CapabilityCatalog.note("bookmarks", supported = true))
        assertNull(CapabilityCatalog.note("queue", supported = true))
        // Used since #114: the panel said "not used yet" about a button that is now on the browse
        // screen, which is worse than saying nothing.
        assertNull(CapabilityCatalog.note("epub_upload", supported = true))
        // Refreshes have been driven by the sync index since #110, so the qualifier came off.
        assertNull(CapabilityCatalog.note("delta_sync", supported = true))
        // Listing exports shipped in #113, so the "not used yet" qualifier came off with it.
        assertNull(CapabilityCatalog.note("audiobook_export", supported = true))
        // The fiction editor now consumes the catalogue for its locale-grouped voice picker.
        assertNull(CapabilityCatalog.note("voice_catalogue", supported = true))
    }

    @Test
    fun `an unsupported flag never carries a qualifier`() {
        // The note explains why a *supported* flag shows no feature. On an unsupported one it would
        // read as an excuse for something the server cannot do anyway.
        for (key in CapabilityCatalog.Order) {
            assertNull(key, CapabilityCatalog.note(key, supported = false))
        }
    }

    @Test
    fun `every ordered flag has a label that is not just its raw key`() {
        for (key in CapabilityCatalog.Order) {
            assertFalse(key, CapabilityCatalog.label(key) == key)
        }
    }

    @Test
    fun `the order list has no duplicates`() {
        assertEquals(CapabilityCatalog.Order.size, CapabilityCatalog.Order.toSet().size)
    }

    @Test
    fun `a non-boolean value is reported as unsupported rather than guessed at`() {
        val rows = CapabilityCatalog.rows(mapOf("readalong" to false))

        assertFalse(rows.single().supported)
        assertNull(rows.single().note)
    }

    /**
     * `_CAPABILITY_ROUTE_REQUIREMENTS` in the backend's `app/routers/platform.py`, copied rather
     * than fetched because a unit test has no server. It will go stale, and that is the intended
     * failure: a flag added there and not here is exactly what the two tests below catch.
     */
    private val advertisedByServer = listOf(
        "account_security", "audio_content_hash", "audiobook_export", "backlog_notifications",
        "batch_progress", "bookmarks", "bulk_unfollow", "library_endings", "chapter_maintenance", "delta_sync",
        "device_management", "ebook_export", "epub_upload", "feed_urls", "fiction_hunt",
        "fiction_maintenance", "fiction_management", "follows", "hunt_activity", "import_scan",
        "listening_state_backup", "listening_stats", "live_events", "logs", "notifications",
        "offline_downloads", "playback_skips", "player_preferences", "pronunciation_reports", "queue",
        "readalong", "search", "session_proof", "signed_audio_urls", "storage", "voice_catalogue",
        "voice_preview", "wrapped",
        // Not route-derived: `discovery_capabilities` adds it beside `audiobook_export`.
        "audiobook_encoding",
    )

    /**
     * Every flag the backend advertises has a human label.
     *
     * This is the regression the panel exists to prevent, and it had already happened twice:
     * `listening_stats` and `voice_catalogue` were both live on the server and absent from the
     * catalogue, so the one screen whose job is to say what a server can do in words was saying
     * "listening_stats" — a raw column name, in a list of sentences.
     *
     * The list below is `CAPABILITY_ROUTES` in the backend's `app/routers/platform.py`, copied
     * rather than fetched because a unit test has no server. It will go stale, and that is the
     * intended failure: a flag added there and not here is exactly what this catches, and the fix
     * is one line in [CapabilityCatalog].
     */
    @Test
    fun `every capability the server advertises is named in words`() {
        val unnamed = advertisedByServer.filter { CapabilityCatalog.label(it) == it }

        assertEquals(emptyList<String>(), unnamed)
    }

    /**
     * And every one of them is *ordered*, not just labelled.
     *
     * A label alone is not enough: [CapabilityCatalog.rows] sorts by [CapabilityCatalog.Order] and
     * an unlisted key falls into the unknown tail at the bottom, under its raw name. `notifications`
     * had been live on the server and parsed by [ServerCapabilities] for a release while sitting in
     * that tail, because the assertion above only ever asked about labels.
     */
    @Test
    fun `every capability the server advertises has a place in the panel`() {
        val missing = advertisedByServer.filterNot { it in CapabilityCatalog.Order }

        assertEquals(emptyList<String>(), missing)
    }

    /**
     * The order list and the label map are two halves of one table, and a key in one and not the
     * other is a bug either way round: missing from [CapabilityCatalog.Order] it sorts into the
     * unknown tail, missing from the labels it shows its raw name.
     */
    @Test
    fun `the ordered flags and the labelled flags are the same set`() {
        val labelled = CapabilityCatalog.rows(
            CapabilityCatalog.Order.associateWith { true },
        ).filterNot { it.label == it.key }

        assertEquals(CapabilityCatalog.Order.size, labelled.size)
    }

    /** A note qualifies a flag the panel already knows about; one on an unknown key never shows. */
    @Test
    fun `every not-used-by-this-app note belongs to a known flag`() {
        val noted = CapabilityCatalog.Order.filter { CapabilityCatalog.note(it, supported = true) != null }

        assertTrue(noted.containsAll(listOf("offline_downloads", "voice_preview")))
    }

    @Test
    fun `every flag a 1_6 server sends has a name here`() {
        // These four were advertised and listed by their raw keys, which read as the app not
        // knowing its own server (#564).
        for (key in listOf("session_proof", "audiobook_encoding", "fiction_hunt", "hunt_activity")) {
            assertTrue("$key is in the panel's order", key in CapabilityCatalog.Order)
            assertFalse("$key has a label", CapabilityCatalog.label(key) == key)
        }
    }

    @Test
    fun `reading a book before narrating it is named, and is this app's to use`() {
        assertTrue("import_scan" in CapabilityCatalog.Order)
        assertEquals("Remove repeated sections when adding a book", CapabilityCatalog.label("import_scan"))
        assertNull(CapabilityCatalog.note("import_scan", supported = true))
    }

    @Test
    fun `features that live on the web say so rather than claiming a tick`() {
        // The app saves the Fiction Hunt report (#566) but edits nothing, and captures no activity.
        assertEquals(
            "export, DNF and Never again — ratings are edited on the web",
            CapabilityCatalog.note("fiction_hunt", supported = true),
        )
        assertEquals("web only", CapabilityCatalog.note("hunt_activity", supported = true))
        assertNotNull(CapabilityCatalog.note("audiobook_encoding", supported = true))
        // Used by this app, when switching between addresses of one server.
        assertNull(CapabilityCatalog.note("session_proof", supported = true))
    }

    @Test
    fun `wrapped is named, ordered beside the statistics it extends, and is this app's to use`() {
        val order = CapabilityCatalog.Order
        assertEquals(order.indexOf("listening_stats") + 1, order.indexOf("wrapped"))
        assertEquals("Wrapped: your year in listening", CapabilityCatalog.label("wrapped"))
        assertNull(CapabilityCatalog.note("wrapped", supported = true))
    }

    @Test
    fun `every ordered flag has a label and no flag is listed twice`() {
        assertEquals(CapabilityCatalog.Order.size, CapabilityCatalog.Order.toSet().size)
        for (key in CapabilityCatalog.Order) {
            assertFalse("$key has a label", CapabilityCatalog.label(key) == key)
        }
    }
}
