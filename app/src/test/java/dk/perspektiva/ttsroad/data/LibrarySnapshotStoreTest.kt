package dk.perspektiva.ttsroad.data

import java.io.File
import java.nio.file.Files
import java.time.ZoneOffset
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** #327: the library survives a process with no network, for the account that saved it only. */
class LibrarySnapshotStoreTest {
    private val dir = Files.createTempDirectory("library-snapshot").toFile()
    private val file = File(dir, LibrarySnapshotStore.FileName)
    private val store = LibrarySnapshotStore(file)

    private val library = LibraryResponse(
        followingIds = listOf(3),
        fictions = listOf(FictionSummary(id = 3, title = "Ashes of Aether", author = "Someone")),
        continueListening = listOf(
            ChapterSummary(
                id = 42,
                fictionId = 3,
                title = "Chapter 212",
                audio = AudioInfo(url = "https://server.example.com/audio/42.mp3"),
                playback = PlaybackInfo(positionSeconds = 1_740.0),
            ),
        ),
        serverTime = "2026-10-16T07:00:00Z",
    )

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `a saved library reads back whole for its own account`() {
        store.write("account-a", library, savedAt = 1_000L)

        val stored = store.read("account-a")

        assertEquals(1_000L, stored?.savedAt)
        assertEquals(library, stored?.library)
        // The snake_case fields the wire uses must survive the round trip, not just the defaults.
        assertEquals(42, stored?.library?.continueListening?.single()?.resolvedChapterId)
        assertEquals(1_740.0, stored?.library?.continueListening?.single()?.resolvedPositionSeconds ?: 0.0, 0.0)
    }

    @Test
    fun `the latest shared shelf wins including books removed while the car was open`() {
        val next = LibraryResponse(serverTime = "2026-10-16T07:01:00Z")
        assertEquals(next, library.withSavedLibrary(next))
        assertEquals(next, next.withSavedLibrary(library))
        assertEquals(library, library.withSavedLibrary(null))
        assertEquals(next, null.withSavedLibrary(next))
        assertEquals(next, library.copy(serverTime = null).withSavedLibrary(next))
    }

    @Test
    fun `a cursor-only car poll cannot revive a Continue row cleared on the phone`() {
        val poll = library.copy(serverTime = "2026-10-16T07:01:00Z")
        val inCar = library.withRefreshedContents(poll)
        assertEquals(library.serverTime, inCar.serverTime)

        // Local playback edits retain the shared snapshot's original age and cursor.
        val cleared = library.copy(continueListening = emptyList())
        store.write("account-a", cleared, savedAt = 1_000L)
        val saved = store.read("account-a")?.library
        assertEquals(cleared, inCar.withSavedLibrary(saved))

        // A genuine change still advances the content timestamp and wins over an older file.
        val changed = poll.copy(continueListening = listOf(library.continueListening.single().copy(id = 43)))
        assertEquals(changed, inCar.withRefreshedContents(changed).withSavedLibrary(saved))
        assertEquals(changed, null.withRefreshedContents(changed))
    }

    @Test
    fun `a car refresh started before deletion cannot restore the removed book to disk`() {
        val car = LibrarySnapshotStore(file)
        val pending = LibrarySnapshotStore.removalGeneration
        store.write("account-a", library, savedAt = 1_000L)
        store.removeFiction("account-a", emptyList(), 3)
        car.writeAfterRefresh("account-a", library, pending)
        val saved = store.read("account-a")
        assertEquals(1_000L, saved?.savedAt)
        assertEquals(library.withoutFiction(3), saved?.library)

        val fresh = library.copy(serverTime = "2026-10-16T08:00:00Z")
        car.writeAfterRefresh("account-a", fresh, LibrarySnapshotStore.removalGeneration)
        assertEquals(fresh, store.read("account-a")?.library)
    }

    @Test
    fun `another account never sees it`() {
        store.write("account-a", library)

        assertNull(store.read("account-b"))
        assertNull(store.read(null))
    }

    @Test
    fun `a library saved under a former key of the same account is still read (#446)`() {
        store.write("old-address-key", library)

        assertEquals(library, store.read("instance-key", listOf("instance-key", "old-address-key"))?.library)
        assertNull(store.read("instance-key", listOf("instance-key")))
    }

    @Test
    fun `signed out writes nothing`() {
        store.write(null, library)

        assertFalse(file.exists())
    }

    @Test
    fun `clear deletes it`() {
        store.write("account-a", library)
        store.clear()

        assertNull(store.read("account-a"))
        assertFalse(file.exists())
    }

    @Test
    fun `a damaged file reads as nothing rather than throwing`() {
        file.writeText("{\"accountKey\":\"account-a\",\"library\":")

        assertNull(store.read("account-a"))
    }

    @Test
    fun `the notice says how old the copy is and why`() {
        val zone = ZoneOffset.UTC
        val savedAt = 1_760_598_720_000L // 2025-10-16 07:12 UTC
        assertEquals(
            "Saved copy from 07:12 — Could not reach the server",
            storedLibraryNotice(savedAt, "Could not reach the server", now = savedAt + 3_600_000L, zone = zone, locale = Locale.UK),
        )
        assertEquals(
            "Saved copy from 16 Oct, 07:12",
            storedLibraryNotice(savedAt, null, now = savedAt + 2 * 86_400_000L, zone = zone, locale = Locale.UK),
        )
    }
}
