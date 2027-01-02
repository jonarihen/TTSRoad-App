package dk.perspektiva.ttsroad.data

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Two independent server responses model a change in the browser while a phone shelf is warm. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShelfMembershipTest {
    private val server = MockWebServer()
    private val dir = Files.createTempDirectory("shelf").toFile()
    private val snapshots = LibrarySnapshotStore(File(dir, LibrarySnapshotStore.FileName))
    private lateinit var cache: LibraryCache

    @Volatile private var home = Shelf()
    @Volatile private var all = Shelf()
    @Volatile private var failBrowse = false

    private data class Shelf(
        val following: Boolean = true,
        val ending: BookEnding? = null,
        val time: String = "2026-04-01T10:00:00Z",
        val empty: Boolean = false,
        val left: Int = 1200,
    ) {
        fun library(scope: String): String {
            val books = mutableListOf<String>()
            if (!empty) {
                books += """{"id":2,"title":"Other","following":true,
                    "progress":{"last_listened_at":"2026-04-01T10:01:00Z"}}"""
                if (scope == "all" || following) books += """{"id":7,"title":"Forest","following":$following,
                    "progress":{"chapters_ready":2,"chapters_unplayed":2,"duration_seconds":1200,
                        "remaining_seconds":$left,"remaining_label":"server"}}"""
            }
            val ids = when {
                empty -> "[]"
                following -> "[2,7]"
                else -> "[2]"
            }
            val row = if (!empty && following) """{"id":70,"chapter_id":70,"fiction_id":7,"playable":true,
                "audio_duration":600,"audio":{"url":"https://example.test/70.mp3"}}""" else ""
            return """{"scope":"$scope","following_ids":$ids,"server_time":"$time",
                "fictions":[${books.joinToString()}],"continue_listening":[$row]}"""
        }

        fun endings() = ending?.let {
            """{"${it.wire}":[{"memory_id":"s","fiction_id":7,"title":"Forest","on_server":true}]}"""
        } ?: "{}"
    }

    @Before
    fun setup() {
        // Home and Browse publish to both shelves on Main. Unconfined lets two OkHttp
        // callbacks replace each other's state concurrently, which the phone cannot do.
        Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1))
        server.start()
        val sessions = FakeSessionStore(SessionState(server.url("/").toString(), "token"))
        val repository = TtsRoadRepository(sessions)
        server.enqueue(MockResponse().setBody("""{"capabilities":{"follows":true,"library_endings":true}}"""))
        runBlocking { repository.refreshCurrentCapabilities() }
        server.takeRequest()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = requireNotNull(request.requestUrl)
                if (url.encodedPath.endsWith("/endings")) return MockResponse().setBody(all.endings())
                return when (url.queryParameter("scope")) {
                    "all" -> if (failBrowse) MockResponse().setResponseCode(503)
                    else MockResponse().setBody(all.library("all"))
                    "followed" -> MockResponse().setBody(home.library("followed"))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        cache = LibraryCache(repository, snapshots = snapshots, accountKey = { "reader" })
    }

    @After
    fun tearDown() {
        cache.clear()
        server.shutdown()
        Dispatchers.resetMain()
        dir.deleteRecursively()
    }

    private fun StateFlow<Cached<LibraryResponse>>.loaded(
        predicate: (LibraryResponse) -> Boolean = { true },
    ): LibraryResponse = runBlocking(Dispatchers.Main) {
        // Queue the observation after the refresh or local update that initiated it.
        withTimeout(10_000) {
            requireNotNull(first { !it.isRefreshing && it.value?.let(predicate) == true }.value)
        }
    }

    private fun loadBoth() {
        cache.refreshLibrary()
        cache.library.loaded()
        cache.refreshBrowseAll()
        cache.browseAll.loaded()
    }

    @Test
    fun `a web pickup from either stopped list survives a failed or stale browse pull`() {
        for (ending in BookEnding.entries) {
            cache.clear()
            failBrowse = false
            home = Shelf(following = false, ending = ending)
            all = home
            loadBoth()
            assertEquals(ending, cache.browseAll.loaded().browseEndings?.get(7))
            home = Shelf(time = "2026-04-01T10:02:00Z")
            cache.refreshLibrary()
            cache.library.loaded { 7 in it.followedBooks() }
            val updated = cache.browseAll.loaded { 7 in it.followedBooks() }
            assertTrue(updated.fictions.single { it.id == 7 }.following)
            assertNull(updated.browseEndings?.get(7))
            failBrowse = true
            cache.refreshBrowseAll()
            assertNull(cache.browseAll.loaded().browseEndings?.get(7))
            assertTrue(cache.browseAll.value.error != null)
            failBrowse = false
            cache.refreshBrowseAll()
            assertNull(cache.browseAll.loaded().browseEndings?.get(7))
            assertTrue(7 in cache.library.loaded().followedBooks())
        }
    }

    @Test
    fun `a stop in fresh Browse retires Home and a plain unfollow remains eligible for All`() {
        loadBoth()
        all = Shelf(following = false, ending = BookEnding.NeverAgain, time = "2026-04-01T10:03:00Z")
        cache.refreshBrowseAll()
        assertEquals(BookEnding.NeverAgain, cache.browseAll.loaded().browseEndings?.get(7))
        val after = cache.library.loaded { 7 !in it.followedBooks() }
        assertTrue(after.continueListening.isEmpty())
        assertFalse(after.fictions.any { it.id == 7 })
        cache.refreshLibrary() // older than the stop
        assertFalse(7 in cache.library.loaded().followedBooks())
        assertFalse(7 in requireNotNull(snapshots.read("reader")).library.followedBooks())
        all = all.copy(ending = null)
        cache.refreshBrowseAll()
        val ordinary = cache.browseAll.loaded()
        assertNull(ordinary.browseEndings?.get(7))
        assertFalse(ordinary.fictions.single { it.id == 7 }.following)
    }

    @Test
    fun `a missing Home book stays hidden during a failed classification until Browse recovers`() {
        loadBoth()
        failBrowse = true
        home = Shelf(following = false, time = "2026-04-01T10:03:00Z")
        cache.refreshLibrary()
        cache.library.loaded { 7 !in it.followedBooks() }
        val state = runBlocking { withTimeout(10_000) { cache.browseAll.first { it.error != null } } }
        assertFalse(requireNotNull(state.value).fictions.any { it.id == 7 })
        failBrowse = false
        all = home.copy(ending = BookEnding.Dnf)
        cache.refreshBrowseAll()
        assertEquals(BookEnding.Dnf, cache.browseAll.loaded().browseEndings?.get(7))
        cache.applyEnding(7, BookEnding.NeverAgain)
        assertEquals(BookEnding.NeverAgain, cache.browseAll.loaded().browseEndings?.get(7))
    }

    @Test
    fun `a retained Hunt exclusion names the actual list until pickup`() {
        val retained = HuntMemory(feedback = HuntFeedback(status = "dnf", doNotRecommend = true))
        val actual = requireNotNull(displayedEnding(false, BookEnding.Dnf, retained, answered = true))
        assertEquals(BookEnding.NeverAgain, actual)
        assertEquals("Moved to your Never again list.", endingDoneMessage(actual, FictionEndingResponse(status = "dnf")))
        assertNull(displayedEnding(true, actual, retained, answered = true))
        assertNull(displayedEnding(false, actual, null, answered = true))
        assertEquals(BookEnding.Dnf, displayedEnding(false, BookEnding.Dnf, null, answered = false))
    }

    @Test
    fun `an import refreshes both shelves and overwrites a previously empty offline library`() {
        home = Shelf(empty = true)
        all = home
        loadBoth()
        assertTrue(requireNotNull(snapshots.read("reader")).library.fictions.isEmpty())
        home = Shelf(time = "2026-04-01T10:04:00Z")
        all = home
        cache.refreshAfterImport()
        cache.browseAll.loaded { it.fictions.isNotEmpty() }
        cache.library.loaded { it.fictions.isNotEmpty() }
        assertEquals(listOf(2, 7), requireNotNull(snapshots.read("reader")).library.followingIds)
        assertEquals("Forest", cache.browseAll.loaded().fictions.last().title)
    }

    @Test
    fun `a cold offline pause updates the card to eight minutes left and survives another overlay`() = runBlocking {
        val duration = 600.0
        val row = ChapterSummary(id = 70, fictionId = 7, audioDuration = duration, audio = AudioInfo(url = "/70.mp3"))
        val book = FictionSummary(7, "Forest", progress = LibraryProgress(
            chaptersReady = 1, chaptersUnplayed = 1, durationSeconds = duration, remainingSeconds = duration,
        ))
        val shelf = LibraryResponse(followingIds = listOf(7), fictions = listOf(book))
        snapshots.write("reader", shelf)
        val paused = UnsentPosition(70, 120.0, false, "2026-04-01T10:01:00Z", 7)
        val positions = listOf(paused)
        repeat(2) {
            val old = requireNotNull(snapshots.read("reader")).library
            val updated = old.withLocalListening(positions) { listOf(row) }
            val progress = requireNotNull(updated.fictions.single().progress)
            assertEquals(480.0, progress.remainingSeconds, 0.001)
            assertEquals(0.8, requireNotNull(progress.remainingFraction), 0.001)
            assertEquals(120.0, updated.continueListening.single().resolvedPositionSeconds, 0.001)
            snapshots.write("reader", updated)
        }
    }

    @Test
    fun `a newer aggregate reaches both warm shelves and a late older answer never reverses it`() {
        loadBoth()
        home = Shelf(left = 920, time = "2026-04-01T10:05:00Z")
        cache.refreshLibrary()
        fun StateFlow<Cached<LibraryResponse>>.left(amount: Double) = loaded { library ->
            library.fictions.single { it.id == 7 }.progress?.remainingSeconds == amount
        }
        cache.library.left(920.0)
        cache.browseAll.left(920.0)
        cache.refreshBrowseAll()
        cache.browseAll.left(920.0)
        all = Shelf(left = 1150, time = "2026-04-01T10:06:00Z")
        cache.refreshBrowseAll()
        cache.browseAll.left(1150.0)
        cache.library.left(1150.0)
    }

    @Test
    fun `a browse-only sync replaces an optimistic pause without opening Home`() {
        cache.refreshBrowseAll()
        val row = cache.browseAll.loaded().continueListening.single()
        cache.applyProgress(7, 70, 120.0, false, "2026-04-01T10:01:00Z", row)
        assertEquals(1080.0, cache.browseAll.loaded().fictions.last().progress!!.remainingSeconds, 0.001)
        all = Shelf(left = 1020, time = "2026-04-01T10:04:00Z")
        cache.refreshAfterProgressSync()
        assertEquals(1020.0, cache.browseAll.loaded().fictions.last().progress!!.remainingSeconds, 0.001)
        assertFalse(cache.library.value.hasContent)
    }

    @Test
    fun `an unfollowed book played from All gains progress but never a Continue card`() {
        all = Shelf(following = false)
        cache.refreshBrowseAll()
        cache.browseAll.loaded()
        val row = ChapterSummary(id = 70, fictionId = 7, audioDuration = 600.0, audio = AudioInfo(url = "/70.mp3"))
        cache.applyProgress(7, 70, 120.0, false, "2026-04-01T10:01:00Z", row)
        val browse = cache.browseAll.loaded()
        assertEquals(1080.0, browse.fictions.last().progress!!.remainingSeconds, 0.001)
        assertTrue(browse.continueListening.isEmpty())
    }

    @Test
    fun `listening advances rewinds and finishes on both shelves without counting the same save twice`() {
        loadBoth()
        val row = cache.library.loaded().continueListening.single()
        fun record(chapter: Int, at: Double, finished: Boolean, minute: Int, left: Double, played: Int) {
            val stamp = "2026-04-01T10:0${minute}:00Z"
            cache.applyProgress(7, chapter, at, finished, stamp, playingChapter = row.copy(id = chapter, apiChapterId = chapter))
            for (shelf in listOf(cache.library, cache.browseAll)) {
                val ordered = shelf.loaded().fictions.sortedForBrowsing(FictionSort.RecentlyListened)
                assertEquals(7, ordered.first().id)
                val progress = requireNotNull(ordered.first().progress)
                assertEquals(left, progress.remainingSeconds, 0.001)
                assertEquals(left / 1200, requireNotNull(progress.remainingFraction), 0.0001)
                assertEquals(played, progress.chaptersPlayed)
                assertEquals(2 - played, progress.chaptersUnplayed)
                assertNull(progress.remainingLabel)
            }
        }
        record(70, 120.0, false, 2, 1080.0, 0)
        record(70, 120.0, false, 3, 1080.0, 0)
        record(70, 90.0, false, 4, 1110.0, 0)
        record(70, 600.0, true, 5, 600.0, 1)
        record(70, 600.0, true, 6, 600.0, 1)
        record(71, 100.0, false, 7, 500.0, 1)
        record(70, 120.0, false, 8, 980.0, 0)
    }
}
