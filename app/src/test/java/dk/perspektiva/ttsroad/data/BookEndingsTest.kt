package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DNF, Never again and the add form's warning (#573): what the server's answers mean, what each
 * choice sends, and what the app says about it.
 *
 * The decoding cases read [BookEndingPayloads], which are the server's own answers. Wording is
 * pinned where it is the web's, because the two clients describe one account's books.
 */
class BookEndingsTest {
    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

    private inline fun <reified T> decode(json: String): T? = moshi.adapter(T::class.java).fromJson(json)

    private fun server(version: String?, fictionHunt: Boolean = true, follows: Boolean = true) =
        ServerCapabilities(serverVersion = version, fictionHunt = fictionHunt, follows = follows)

    @Test
    fun `stopping a book needs a 1_8 server with hunt and follows`() {
        assertTrue(server("1.8.0").canStopBooks)
        assertTrue(server("1.12.0").canStopBooks)
        assertFalse("compared as numbers, not text", server("1.7.9").canStopBooks)
        assertFalse(server(null).canStopBooks)
        assertFalse(server("1.12.0", fictionHunt = false).canStopBooks)
        // The book leaves *your shelf*: a server with no shelves has nothing to take it off.
        assertFalse(server("1.12.0", follows = false).canStopBooks)
    }

    @Test
    fun `asking about a known book needs a 1_8 server with hunt, shelves or not`() {
        assertTrue(server("1.8.0").canCheckKnownBooks)
        assertTrue(server("1.8.0", follows = false).canCheckKnownBooks)
        assertFalse(server("1.7.4").canCheckKnownBooks)
        assertFalse(server("1.12.0", fictionHunt = false).canCheckKnownBooks)
    }

    @Test
    fun `the memory the server keeps of a dnf'd book decodes past everything the app does not read`() {
        val memory = decode<HuntMemory>(BookEndingPayloads.MemoryDnf)!!

        assertEquals("0e4a43d1-b41d-4925-84ff-dc570730f89c", memory.id)
        assertEquals(3, memory.fictionId)
        assertEquals("dnf", memory.feedback.status)
        assertFalse(memory.feedback.doNotRecommend)
        assertEquals("The pacing died.", memory.feedback.notes.stopped)
        assertEquals(BookEnding.Dnf, memory.feedback.ending)
    }

    @Test
    fun `never again is do-not-recommend, whatever the status says`() {
        val memory = decode<HuntMemory>(BookEndingPayloads.MemoryNeverAgain)!!

        // The server leaves the status at dnf; the flag is what makes it Never again.
        assertEquals("dnf", memory.feedback.status)
        assertTrue(memory.feedback.doNotRecommend)
        assertEquals(BookEnding.NeverAgain, memory.feedback.ending)
        assertEquals(BookEnding.NeverAgain, stoppedEnding(memory, isFollowing = false))
    }

    @Test
    fun `a book picked back up has no ending, though its old reason is kept`() {
        val memory = decode<HuntMemory>(BookEndingPayloads.MemoryPickedUp)!!

        assertEquals("listening", memory.feedback.status)
        assertEquals("The pacing died.", memory.feedback.notes.stopped)
        assertNull(memory.feedback.ending)
        assertNull(stoppedEnding(memory, isFollowing = false))
    }

    @Test
    fun `a book you follow is not a book you stopped`() {
        val memory = decode<HuntMemory>(BookEndingPayloads.MemoryDnf)!!

        assertEquals(BookEnding.Dnf, stoppedEnding(memory, isFollowing = false))
        assertNull(stoppedEnding(memory, isFollowing = true))
        assertNull(stoppedEnding(null, isFollowing = false))
    }

    @Test
    fun `the three routes' answers decode`() {
        assertEquals(
            FictionEndingResponse(status = "dnf", fictionId = 3, following = false, enabled = true),
            decode<FictionEndingResponse>(BookEndingPayloads.DnfResponse),
        )
        assertEquals(
            FictionEndingResponse(status = "never_again", fictionId = 2, following = false, removed = false),
            decode<FictionEndingResponse>(BookEndingPayloads.NeverAgainResponse),
        )
        assertEquals(
            FictionEndingResponse(status = "listening", fictionId = 3, following = true, enabled = true),
            decode<FictionEndingResponse>(BookEndingPayloads.PickUpResponse),
        )
    }

    @Test
    fun `the banner says what happened, and when`() {
        assertEquals("DNF. You stopped this book on 17 Dec 2026.", stoppedBannerText(BookEnding.Dnf, "17 Dec 2026"))
        assertEquals(
            "Never again. You stopped this book. It is marked never to be recommended again.",
            stoppedBannerText(BookEnding.NeverAgain, null),
        )
        assertEquals("DNF. You stopped this book.", stoppedBannerText(BookEnding.Dnf, " "))
        assertEquals("2026-12-17", endingDay("2026-12-17T14:28:00.569814Z"))
        assertNull(endingDay("2026"))
        assertNull(endingDay(null))
    }

    @Test
    fun `a switch that does not belong to the choice, or to this listener, is not sent`() {
        // An admin ticks both, then picks DNF: only the stop goes.
        val dnf = endingChoice(
            BookEnding.Dnf, note = "", stopForEveryone = true, removeFromServer = true,
            canStopForEveryone = true, canRemoveFromServer = true,
        )
        assertEquals(FictionEndingRequest(stopForEveryone = true), dnf.request)
        assertEquals("DNF and stop downloads", dnf.label)
        assertFalse(dnf.destructive)

        val never = endingChoice(
            BookEnding.NeverAgain, note = "", stopForEveryone = true, removeFromServer = true,
            canStopForEveryone = true, canRemoveFromServer = true,
        )
        assertEquals(FictionEndingRequest(removeFromServer = true), never.request)
        assertEquals("Never again: delete it", never.label)
        assertTrue(never.destructive)

        // Not an admin, or not a fetched book: the server would answer 403 or 422, so nothing goes.
        val listener = endingChoice(BookEnding.Dnf, note = "", stopForEveryone = true)
        assertEquals(FictionEndingRequest(), listener.request)
        assertEquals("DNF it", listener.label)
        assertEquals("Never again", endingChoice(BookEnding.NeverAgain, note = "", removeFromServer = true).label)
    }

    @Test
    fun `the reason is trimmed, capped at the server's limit, and left out when blank`() {
        assertEquals("Too slow.", endingChoice(BookEnding.Dnf, note = "  Too slow. \n").request.note)
        assertNull(endingChoice(BookEnding.Dnf, note = "   ").request.note)
        assertEquals(EndingNoteMaxLength, endingChoice(BookEnding.Dnf, note = "x".repeat(5000)).request.note?.length)
    }

    @Test
    fun `the body is snake case and a missing reason is not sent at all`() {
        val adapter = moshi.adapter(FictionEndingRequest::class.java)

        assertEquals(
            """{"stop_for_everyone":true,"remove_from_server":false,"resume_downloads":false}""",
            adapter.toJson(FictionEndingRequest(stopForEveryone = true)),
        )
        assertEquals(
            """{"note":"Why","stop_for_everyone":false,"remove_from_server":false,"resume_downloads":true}""",
            adapter.toJson(FictionEndingRequest(note = "Why", resumeDownloads = true)),
        )
    }

    @Test
    fun `what is said afterwards is what the web says`() {
        assertEquals(
            "Deleted. It is on your Never again list.",
            endingDoneMessage(BookEnding.NeverAgain, FictionEndingResponse(status = "never_again", removed = true)),
        )
        assertEquals(
            "Moved to your Never again list.",
            endingDoneMessage(BookEnding.NeverAgain, FictionEndingResponse(status = "never_again")),
        )
        assertEquals(
            "Moved to DNF. New chapters are paused for everyone.",
            endingDoneMessage(BookEnding.Dnf, FictionEndingResponse(status = "dnf", enabled = false)),
        )
        assertEquals("Moved to your DNF list.", endingDoneMessage(BookEnding.Dnf, FictionEndingResponse(status = "dnf", enabled = true)))
        assertEquals("Back on your shelf.", pickUpDoneMessage(FictionEndingResponse(status = "listening", enabled = true)))
        assertEquals(
            "Back on your shelf. New chapters are still paused for everyone.",
            pickUpDoneMessage(FictionEndingResponse(status = "listening", enabled = false)),
        )
    }

    @Test
    fun `both delete paths name the shared losses and keep Hunt distinct from resume positions`() {
        val fiction = FictionSummary(id = 12, title = "Delve", totalChapters = 2, sourceType = SourceType.Epub)
        for (neverAgain in listOf(false, true)) {
            val text = deleteForEveryoneWarning(fiction, preview = null, neverAgain, hasHunt = true)
            assertTrue(text.startsWith("This cannot be undone. Every listener loses their saved positions and bookmarks."))
            assertTrue(text.contains("Delve"))
            assertTrue(text.contains("including excluded"))
            assertTrue(!text.contains("all 2 chapters"))
            assertTrue(text.contains("completed audiobook exports"))
            assertTrue(text.contains("EPUB on this server is deleted unless another book uses it"))
            assertTrue(text.contains("unshared cover"))
            assertTrue(text.contains("Fiction Hunt keeps"))
            assertEquals(neverAgain, text.contains("Never again list"))
        }
        val publisher = fiction.copy(sourceType = SourceType.Publisher)
        val text = deleteForEveryoneWarning(publisher, null, neverAgain = false, hasHunt = false)
        assertTrue(text.contains("manuscript"))
        assertTrue(!text.contains("EPUB"))
        assertTrue(!text.contains("Fiction Hunt"))
    }

    @Test
    fun `the file preview distinguishes a shared copy and does not price the exports`() {
        val fiction = FictionSummary(id = 12, title = "Delve", sourceType = SourceType.Epub)
        val preview = FictionDeletionPreview(12, sourceDeleted = true, coverDeleted = false, totalLabel = "6 MB")
        val own = deleteForEveryoneWarning(fiction, preview, neverAgain = false, hasHunt = false)
        assertTrue(own.contains("original EPUB on this server is deleted too"))
        assertTrue(own.contains("No cover file"))
        assertTrue(own.contains("audio, EPUB and cover files only — 6 MB"))
        val shared = deleteForEveryoneWarning(
            fiction,
            preview.copy(sourceDeleted = false, coverDeleted = true),
            neverAgain = true,
            hasHunt = true,
        )
        assertTrue(shared.contains("No original EPUB file"))
        assertTrue(shared.contains("uploaded cover is deleted"))
    }

    @Test
    fun `stopping the book that is playing pauses it, and deleting it empties the player`() {
        assertEquals(StoppedPlayback.Pause, stoppedPlayback(playingFictionId = 3, stoppedFictionId = 3, removed = false))
        assertEquals(StoppedPlayback.Clear, stoppedPlayback(playingFictionId = 3, stoppedFictionId = 3, removed = true))
        assertEquals(StoppedPlayback.Untouched, stoppedPlayback(playingFictionId = 4, stoppedFictionId = 3, removed = true))
        assertEquals(StoppedPlayback.Untouched, stoppedPlayback(playingFictionId = null, stoppedFictionId = 3, removed = false))
    }

    @Test
    fun `a known book is shown with what you wrote about it, as the web's add form shows it`() {
        val dnf = knownBookWarning(decode<KnownBook>(BookEndingPayloads.KnownDnf)!!)
        assertEquals(
            KnownBookWarning(
                heading = "You DNF’d this one",
                facts = "Super Supportive · Sleyca · DNF · last changed 2026-12-17 · still on this server",
                notes = listOf("Why you stopped: The pacing died."),
                foot = "Adding it again keeps all of that. Press Add anyway to go ahead.",
            ),
            dnf,
        )

        val never = decode<KnownBook>(BookEndingPayloads.KnownNeverAgain)!!
        assertEquals("never_again", never.ending)
        assertEquals("You swore this one off: Never again", knownBookWarning(never).heading)
    }

    @Test
    fun `a book heard before with no verdict still warns, and gaps are left out`() {
        val heard = KnownBook(
            title = "Delve",
            overall = 4,
            notes = HuntNotes(worked = "The system", didNotWork = "", stopped = null),
            updatedAt = null,
            onServer = false,
        )

        val warning = knownBookWarning(heard)

        assertEquals("You have listened to this before", warning.heading)
        assertEquals("Delve · Overall 4/5 · removed from this server", warning.facts)
        assertEquals(listOf("What worked: The system"), warning.notes)
        // An unrated book is not "Overall 0/5".
        assertFalse(knownBookWarning(heard.copy(overall = 0)).facts.contains("Overall"))
    }
}
