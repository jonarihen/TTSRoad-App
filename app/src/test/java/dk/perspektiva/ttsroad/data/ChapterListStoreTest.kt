package dk.perspektiva.ttsroad.data

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** #486: chapter lists survive a dead process, per fiction and per account. */
class ChapterListStoreTest {
    private val dir = Files.createTempDirectory("chapter-lists").toFile()
    private val store = ChapterListStore(File(dir, ChapterListStore.DirName))

    private fun response(vararg ids: Int) = ChaptersResponse(
        fiction = FictionSummary(id = 3, title = "Ashes"),
        total = ids.size,
        chapters = ids.map { ChapterSummary(id = it, fictionId = 3, title = "Ch $it", playable = true) },
        serverTime = "t1",
    )

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `newer playable rows enrich the full phone list without erasing unconverted rows`() {
        store.write("a", 3, false, response(1, 2, 3), savedAt = 10L)
        val newer = response(1, 3, 4)
        store.write("a", 3, true, newer.copy(
            chapters = newer.chapters.map { it.copy(title = "Ready ${it.id}") },
        ), savedAt = 20L)
        val merged = requireNotNull(store.readForPhone("a", 3))
        assertEquals(listOf("Ready 1", "Ch 2", "Ready 3", "Ready 4"), merged.response.chapters.map { it.title })
        assertEquals(4, merged.response.total)
        assertNull(store.readForPhone("b", 3))
        // A subsequent authoritative full pull can remove chapter 4 again.
        store.write("a", 3, false, response(1, 2, 3), savedAt = 30L)
        assertEquals(response(1, 2, 3), store.readForPhone("a", 3)?.response)
    }

    @Test
    fun `stopped choices survive a restart and are confined to their original account`() {
        store.updateEndings("a", emptyList()) { mapOf(3 to BookEnding.Dnf, 5 to BookEnding.NeverAgain) }
        val fresh = ChapterListStore(File(dir, ChapterListStore.DirName))
        assertEquals(mapOf(3 to BookEnding.Dnf, 5 to BookEnding.NeverAgain), fresh.readEndings("a", emptyList()))
        assertEquals(emptyMap<Int, BookEnding>(), fresh.readEndings("b", emptyList()))
        fresh.updateEndings("a2", listOf("a")) { it - 3 }
        assertEquals(mapOf(5 to BookEnding.NeverAgain), fresh.readEndings("a2", emptyList()))
        fresh.clear()
        assertEquals(emptyMap<Int, BookEnding>(), fresh.readEndings("a2", emptyList()))
    }

    @Test
    fun `a saved list reads back whole for its own account`() {
        store.write("a", 3, playableOnly = false, response = response(1, 2), savedAt = 5L)

        val stored = store.read("a", 3, playableOnly = false)

        assertEquals(response(1, 2), stored?.response)
        assertEquals(5L, stored?.savedAt)
    }

    @Test
    fun `another account, another fiction and the other variant see nothing`() {
        store.write("a", 3, playableOnly = false, response = response(1))

        assertNull(store.read("b", 3, playableOnly = false))
        assertNull(store.read(null, 3, playableOnly = false))
        assertNull(store.read("a", 4, playableOnly = false))
        assertNull(store.read("a", 3, playableOnly = true))
    }

    @Test
    fun `a former key of the same account still reads it`() {
        store.write("old", 3, playableOnly = true, response = response(1))

        assertNotNull(store.read("new", 3, playableOnly = true, formerKeys = listOf("old", "new")))
    }

    @Test
    fun `clear removes every list`() {
        store.write("a", 3, playableOnly = false, response = response(1))
        store.write("a", 3, playableOnly = true, response = response(1))

        store.clear()

        assertNull(store.read("a", 3, playableOnly = false))
        assertNull(store.read("a", 3, playableOnly = true))
    }

    @Test
    fun `a file without a response reads as nothing, not an empty list`() {
        store.write("a", 3, playableOnly = false, response = response(1))
        File(dir, "${ChapterListStore.DirName}/3.json").writeText("""{"accountKey":"a","savedAt":1}""")

        assertNull(store.read("a", 3, playableOnly = false))
    }
}
