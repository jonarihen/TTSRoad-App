package dk.perspektiva.ttsroad.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Books whose chapters are not fetched from a source (#573).
 *
 * A Publisher book (server 1.7.0) has its chapters pushed in by its writer, and an EPUB has all of
 * its chapters at upload. Neither is ever polled, which changes what three things on the book's
 * screen can honestly say: its badge, whether "check for new chapters" is offered, and what
 * deleting a chapter leads to.
 */
class PublisherBooksTest {

    @Test
    fun `a publisher book is badged on a server too old to send a label`() {
        assertEquals("Publisher", FictionSummary(id = 1, sourceType = SourceType.Publisher).sourceTypeLabel)
        // The server's own wording still wins when there is one.
        assertEquals(
            "Publisher",
            FictionSummary(id = 1, sourceType = SourceType.Publisher, sourceLabel = "Publisher").sourceTypeLabel,
        )
        assertEquals("Publisher", FictionSummary(id = 1, sourceType = SourceType.Publisher).sourceFilterLabel)
    }

    @Test
    fun `only epub and publisher books go unfetched`() {
        assertFalse(FictionSummary(id = 1, sourceType = SourceType.Epub).fetchesNewChapters)
        assertFalse(FictionSummary(id = 1, sourceType = SourceType.Publisher).fetchesNewChapters)
        assertTrue(FictionSummary(id = 1, sourceType = SourceType.RoyalRoad).fetchesNewChapters)
        assertTrue(FictionSummary(id = 1, sourceType = SourceType.Patreon).fetchesNewChapters)
        assertTrue(FictionSummary(id = 1, sourceType = "ao3").fetchesNewChapters)
        // A server that does not say is a server whose book is a scraped serial: that is the
        // server's own default for a missing source type.
        assertTrue(FictionSummary(id = 1, sourceType = null).fetchesNewChapters)
    }

    @Test
    fun `deleting a fetched chapter warns that the next poll may bring it back`() {
        val warning = chapterDeleteWarning("Chapter 7", SourceType.RoyalRoad)

        assertTrue(warning.startsWith("\"Chapter 7\" and its audio are deleted from the server, for everyone."))
        assertTrue(warning, "next poll may fetch it again" in warning)
        // Unknown and absent sources are fetched ones, so they get the same sentence.
        assertEquals(warning, chapterDeleteWarning("Chapter 7", null))
        assertEquals(
            chapterDeleteWarning("Chapter 7", "ao3"),
            warning,
        )
    }

    @Test
    fun `deleting a publisher chapter says the writer's text goes too and promises no poll`() {
        val warning = chapterDeleteWarning("Chapter 7", SourceType.Publisher)

        assertTrue(warning, "It cannot be undone." in warning)
        assertTrue(warning, "writer's text for this chapter number is deleted with it" in warning)
        assertTrue(warning, "new chapter" in warning)
        assertFalse(warning, "poll" in warning)
    }

    @Test
    fun `deleting an epub chapter promises no poll either`() {
        val warning = chapterDeleteWarning("Chapter 7", SourceType.Epub)

        assertTrue(warning, "It cannot be undone." in warning)
        assertFalse(warning, "poll" in warning)
        assertTrue(warning, "uploaded" in warning)
    }
}
