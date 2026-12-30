package dk.perspektiva.ttsroad

import dk.perspektiva.ttsroad.data.LibraryProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryProgressPresentationTest {
    @Test
    fun `the grid uses the server label so its rounding matches the web`() {
        val progress = LibraryProgress(
            chaptersUnplayed = 73,
            remainingSeconds = 196_692.0,
            remainingLabel = "54h 39m",
        )

        assertEquals("73 chapters left · 54h 39m", libraryProgressMeta(progress))
    }

    @Test
    fun `a partial aggregate still has a local label fallback`() {
        val progress = LibraryProgress(chaptersUnplayed = 2, remainingSeconds = 1800.0)

        assertEquals("2 chapters left · 30m", libraryProgressMeta(progress))
    }

    @Test
    fun `a single untouched chapter shows its length and no repeated left count`() {
        val progress = LibraryProgress(chaptersUnplayed = 1, durationSeconds = 120.0, remainingSeconds = 120.0)

        assertEquals("1 chapter · 2m", libraryProgressMeta(progress))
        assertEquals("1 chapter left · 1m", libraryProgressMeta(progress.copy(remainingSeconds = 60.0)))
    }

    @Test
    fun `finished audio and a partial aggregate without the chapter count stay distinct`() {
        assertEquals("Caught up", libraryProgressMeta(LibraryProgress(chaptersPlayed = 1)))
        assertEquals("1m left", libraryProgressMeta(LibraryProgress(remainingSeconds = 60.0)))
    }
}
