package dk.perspektiva.ttsroad.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The body `POST /api/mobile/fictions` actually receives.
 *
 * Worth testing as arithmetic rather than through the form, because the failure it guards is
 * silent: an omitted `sync_limit` is not an error, it is the server converting the whole backlog.
 * Nothing on the phone reports that, and the bill arrives hours later as a queue full of chapters.
 */
class InitialSyncTest {

    @Test
    fun `the form opens on the whole book, matching the web`() {
        // The web form's "Where should listening start?" opens on "From the beginning". This used to
        // open on the newest 25, which was the web's default until the server's #396 — so the same
        // book added from the phone and from the browser started in different places.
        assertEquals(SyncMode.All, InitialSync.Default.mode)
        assertTrue(InitialSync.Default.isEverything)
        assertEquals(AddFictionOptions().sync, InitialSync.Default)
    }

    @Test
    fun `everything sends no limit, which is exactly what the server reads as all`() {
        val body = AddFictionOptions(sync = InitialSync(SyncMode.All)).toRequest("12345")

        assertNull(body.syncLimit)
        // Meaningless without a limit, and sending it would imply a direction was in play.
        assertNull(body.syncDirection)
    }

    @Test
    fun `only recent chapters is the web's latest ten`() {
        // The number and the direction are the form's, not the field's: whatever was last typed
        // into "only import" must not leak into a choice that never showed it.
        val body = AddFictionOptions(sync = InitialSync(SyncMode.Recent, 300, SyncDirection.First))
            .toRequest("https://example.test/fiction/1")

        assertEquals(10, body.syncLimit)
        assertEquals("last", body.syncDirection)
    }

    @Test
    fun `only import sends both the count and the end it counts from`() {
        val body = AddFictionOptions(sync = InitialSync(SyncMode.Partial, 50, SyncDirection.First))
            .toRequest("https://example.test/fiction/1")

        assertEquals(50, body.syncLimit)
        assertEquals("first", body.syncDirection)
    }

    @Test
    fun `only import opens on the last 25, as the web field does`() {
        val body = AddFictionOptions(sync = InitialSync(SyncMode.Partial)).toRequest("1")

        assertEquals(25, body.syncLimit)
        assertEquals("last", body.syncDirection)
    }

    @Test
    fun `the typed count survives a look at another choice`() {
        // Tapping "From the beginning" and back again should find the number that was typed.
        val typed = InitialSync(SyncMode.Partial, 40, SyncDirection.First)
        val away = typed.copy(mode = SyncMode.All)

        assertNull(away.wireLimit)
        assertEquals(typed, away.copy(mode = SyncMode.Partial))
    }

    @Test
    fun `the wire value is the enum's own, not its label`() {
        // The labels are display text and will get reworded; "NEWEST" is not a value the API takes.
        assertEquals("last", SyncDirection.Last.wire)
        assertEquals("first", SyncDirection.First.wire)
    }

    @Test
    fun `a blank or unreadable chapter count keeps the last number rather than becoming all`() {
        // These are one backspace apart and one of them starts hours of narration.
        assertEquals(25, parseSyncLimit("", 25))
        assertEquals(25, parseSyncLimit("   ", 25))
        assertEquals(40, parseSyncLimit("not a number", 40))
    }

    @Test
    fun `the chapter count is clamped to the range the web input declares`() {
        assertEquals(InitialSync.MaxLimit, parseSyncLimit("99999", 25))
        assertEquals(InitialSync.MinLimit, parseSyncLimit("0", 25))
        assertEquals(300, parseSyncLimit("300", 25))
    }

    @Test
    fun `the summary says what will actually happen`() {
        assertEquals("Every chapter, from the first", InitialSync(SyncMode.All).summary)
        assertEquals(
            "The latest 10 chapters, then new ones as they come",
            InitialSync(SyncMode.Recent).summary,
        )
        assertEquals("The last 25 chapters", InitialSync(SyncMode.Partial, 25, SyncDirection.Last).summary)
        assertEquals("The first chapter only", InitialSync(SyncMode.Partial, 1, SyncDirection.First).summary)
    }

    @Test
    fun `voice and rate are omitted when untouched, so the server's defaults apply`() {
        val body = AddFictionOptions().toRequest("12345")

        assertNull(body.voice)
        assertNull(body.rate)
        assertEquals(true, body.enabled)
    }

    @Test
    fun `a rate is normalised before it is sent`() {
        // The server stores the string without checking it, so an unsigned "10" would not fail on
        // save — it would fail at conversion time as a chapter that never narrates.
        assertEquals("+10%", AddFictionOptions(rate = "10").toRequest("1").rate)
        assertEquals("-5%", AddFictionOptions(rate = " -5% ").toRequest("1").rate)
        assertNull(AddFictionOptions(rate = "  ").toRequest("1").rate)
    }

    @Test
    fun `a rate the server cannot read is reported rather than sent`() {
        assertEquals("A rate reads like +0%, +25% or -10%.", AddFictionOptions(rate = "fast").rateProblem)
        assertNull(AddFictionOptions(rate = "+25%").rateProblem)
        // Blank is not a problem: it means "leave it to the server".
        assertNull(AddFictionOptions(rate = "").rateProblem)
        assertNull(AddFictionOptions().rateProblem)
    }

    @Test
    fun `turning off polling is sent, because the server defaults it on`() {
        assertEquals(false, AddFictionOptions(enabled = false).toRequest("1").enabled)
    }

    @Test
    fun `announcement posts are skipped unless the switch is turned off`() {
        // On by default, like the web's checkbox — and always stated rather than left to the server,
        // so that "off" is something the request says and not something an absence might mean.
        assertEquals(true, AddFictionOptions().toRequest("1").skipAnnouncements)
        assertEquals(false, AddFictionOptions(skipAnnouncements = false).toRequest("1").skipAnnouncements)
    }

    @Test
    fun `removing repeated sections is asked for or not mentioned`() {
        // Off by default, and off is the *absence* of the field: an add with the switch untouched
        // has to stay readable by a server from before the field existed (#571).
        assertEquals(null, AddFictionOptions().toRequest("1").stripRepeatedSections)
        assertEquals(true, AddFictionOptions(stripRepeatedSections = true).toRequest("1").stripRepeatedSections)
    }
}
