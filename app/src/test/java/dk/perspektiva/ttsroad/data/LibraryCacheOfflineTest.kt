package dk.perspektiva.ttsroad.data

import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** #327: a cold start with no network shows last time's library, marked as such, not an error page. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCacheOfflineTest {
    private lateinit var server: MockWebServer
    private val dir = Files.createTempDirectory("library-cache-offline").toFile()
    private val snapshots = LibrarySnapshotStore(File(dir, LibrarySnapshotStore.FileName))
    private val chapterLists = ChapterListStore(File(dir, ChapterListStore.DirName))

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
        Dispatchers.resetMain()
        dir.deleteRecursively()
    }

    private fun cache(account: String? = "account-a", pending: List<UnsentPosition> = emptyList()) = LibraryCache(
        repository = TtsRoadRepository(
            FakeSessionStore(SessionState(serverUrl = server.url("/").toString(), token = "token")),
        ),
        snapshots = snapshots,
        chapterLists = chapterLists,
        accountKey = { account },
        unsentPositions = { pending },
    )

    private fun LibraryCache.refreshAndSettle(): Cached<LibraryResponse> {
        refreshLibrary()
        return runBlocking { withTimeout(10_000) { library.first { !it.isRefreshing } } }
    }

    private fun libraryJson() = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(
            """{"scope":"followed","following_ids":[7],"fictions":[{"id":7,"title":"Book"}],
               "continue_listening":[],"recent_chapters":[],"server_time":"t1"}""",
        )

    private val savedRow = ChapterSummary(
        id = 42, fictionId = 7, playable = true, audio = AudioInfo(url = "https://example.test/42.mp3"),
        audioDuration = 900.0, playback = PlaybackInfo(60.0, lastListenedAt = "2026-12-29T04:30:00Z"),
    )

    private fun syncedLibraryJson() = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(
            """{"scope":"followed","following_ids":[7],"fictions":[{"id":7,"title":"Book"}],
               "continue_listening":[{"chapter_id":43,"fiction_id":7,"resume_seconds":12.5,
               "last_listened_at":"2026-12-29T05:35:00Z","audio":{"url":"https://example.test/43.mp3"}}],
               "recent_chapters":[],"server_time":"t2"}""",
        )

    @Test
    fun `a cold offline start keeps each settled book and completion including Android Auto copies`() {
        val owner = SessionState(serverUrl = server.url("/").toString(), token = "token")
        val second = savedRow.copy(id = 52, fictionId = 8)
        val third = savedRow.copy(id = 62, fictionId = 9)
        val books = listOf(savedRow, second, third)
        snapshots.write("account-a", LibraryResponse(
            followingIds = listOf(7, 8, 9), continueListening = books, recentChapters = books,
        ), savedAt = 123L)
        for (row in books) {
            val id = row.resolvedFictionId
            val response = ChaptersResponse(fiction = FictionSummary(id, "Book $id"), chapters = listOf(row))
            for (playableOnly in listOf(false, true)) {
                chapterLists.write("account-a", id, playableOnly, response, savedAt = 456L)
            }
        }
        val cache = cache()
        runBlocking {
            cache.settlePlayback(owner, listOf(UnsentPosition(42, 53.77, false, "2026-12-29T05:30:00Z", 7)))
            cache.settlePlayback(owner, listOf(
                UnsentPosition(52, 40.66, false, "2026-12-29T05:40:00Z", 8),
                UnsentPosition(62, 900.0, true, "2026-12-29T05:50:00Z", 9),
            ))
        }

        val offline = cache()
        server.shutdown()
        val shelf = offline.refreshAndSettle().value!!
        assertEquals(listOf(52, 42), shelf.continueListening.map { it.resolvedChapterId })
        assertEquals(listOf(40.66, 53.77), shelf.continueListening.map { it.resolvedPositionSeconds })
        assertTrue(shelf.recentChapters.last().resolvedIsPlayed)
        assertEquals(53.77, offline.refreshChaptersAndSettle().value!!.single().resolvedPositionSeconds, 0.0)
        assertEquals(123L, snapshots.read("account-a")!!.savedAt)
        for (playableOnly in listOf(false, true)) {
            val stored = chapterLists.read("account-a", 7, playableOnly)!!
            assertEquals(456L, stored.savedAt)
            assertEquals(53.77, stored.response.chapters.single().resolvedPositionSeconds, 0.0)
            assertTrue(chapterLists.read("account-a", 9, playableOnly)!!.response.chapters.single().resolvedIsPlayed)
        }
    }

    @Test
    fun `a newer web rewind wins and another session cannot patch the saved chapter or shelf`() {
        val owner = SessionState(serverUrl = server.url("/").toString(), token = "token")
        val row = savedRow.withRecordedPlayback(13.0, false, "2026-12-29T05:40:00Z")
        chapterLists.write("account-a", 7, false, ChaptersResponse(fiction = FictionSummary(7, "Book"), chapters = listOf(row)))
        // The chapters refreshed on the web before Home could. A stale completion must
        // neither remove the card nor undo the newer rewind on either surface.
        snapshots.write("account-a", LibraryResponse(continueListening = listOf(savedRow)))
        val cache = cache()
        runBlocking {
            cache.settlePlayback(owner, listOf(UnsentPosition(42, 53.77, true, "2026-12-29T05:30:00Z", 7)))
            cache.settlePlayback(owner.copy(token = "other"), listOf(UnsentPosition(42, 90.0, true, "2026-12-29T05:50:00Z", 7)))
        }
        assertEquals(13.0, snapshots.read("account-a")!!.library.continueListening.single().resolvedPositionSeconds, 0.0)
        assertEquals(13.0, chapterLists.read("account-a", 7, false)!!.response.chapters.single().resolvedPositionSeconds, 0.0)
    }

    private fun seedSavedProgress() {
        val row = savedRow.withRecordedPlayback(80.0, true, Instant.EPOCH.toString())
        snapshots.write("account-a", LibraryResponse(
            followingIds = listOf(7), continueListening = listOf(row), recentChapters = listOf(row),
        ))
        for (playable in listOf(false, true)) {
            chapterLists.write("account-a", 7, playable, ChaptersResponse(
                fiction = FictionSummary(7, "Book"), chapters = listOf(row),
            ))
        }
    }

    private fun savedProgressRows(): List<ChapterSummary> = listOf(
        chapterLists.read("account-a", 7, false)!!.response.chapters.single(),
        chapterLists.read("account-a", 7, true)!!.response.chapters.single(),
        snapshots.read("account-a")!!.library.recentChapters.single(),
    )

    @Test
    fun `a newer synced pause follows an unmark even while the old widget is being cleared`() = runBlocking {
        seedSavedProgress()
        val owner = SessionState(server.url("/").toString(), "token")
        val clearing = CompletableDeferred<Long>()
        val resume = CompletableDeferred<Unit>()
        val firstWrite = CompletableDeferred<Unit>()
        val cache = LibraryCache(
            TtsRoadRepository(FakeSessionStore(owner)), snapshots, chapterLists,
            accountKey = { firstWrite.complete(Unit); "account-a" },
            onMarked = { _, _, _, at ->
                clearing.complete(at)
                resume.await()
            },
        )

        cache.applyPlayed(7, listOf(42), played = false)
        val later = Instant.ofEpochMilli(withTimeout(10_000) { clearing.await() } + 1_000).toString()
        val synced = async(start = CoroutineStart.UNDISPATCHED) {
            cache.settlePlayback(owner, listOf(UnsentPosition(42, 19.875, false, later, 7)))
        }
        try {
            // The newer save has reached persistence but cannot overtake the in-flight reset.
            assertFalse(firstWrite.isCompleted)
        } finally {
            resume.complete(Unit)
        }
        withTimeout(10_000) { synced.await() }
        val card = snapshots.read("account-a")!!.library.continueListening.single()
        for (row in savedProgressRows() + card) {
            assertEquals(19.875, row.resolvedPositionSeconds, 0.0)
            assertFalse(row.resolvedIsPlayed)
            assertEquals(later, row.resolvedLastListenedAt)
            assertNull(row.playback?.clientUpdatedAt)
        }
    }

    @Test
    fun `a slow earlier settlement and a late old pause cannot undo a quick mark then unmark`() = runBlocking {
        seedSavedProgress()
        val owner = SessionState(server.url("/").toString(), "token")
        val writing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val undone = CompletableDeferred<Long>()
        var callbacks = 0
        val cache = LibraryCache(
            TtsRoadRepository(FakeSessionStore(owner)), snapshots, chapterLists,
            accountKey = {
                if (writing.complete(Unit)) release.await()
                "account-a"
            },
            onMarked = { _, _, _, at -> if (++callbacks == 2) undone.complete(at) },
        )

        val older = UnsentPosition(42, 24.0, false, Instant.ofEpochMilli(1_000).toString(), 7)
        val first = async(start = CoroutineStart.UNDISPATCHED) { cache.settlePlayback(owner, listOf(older)) }
        withTimeout(10_000) { writing.await() }
        try {
            cache.applyPlayed(7, listOf(42), played = true)
            cache.applyPlayed(7, listOf(42), played = false)
            assertEquals(0, callbacks)
        } finally {
            release.complete(Unit)
        }
        withTimeout(10_000) { first.await() }
        val reset = Instant.ofEpochMilli(withTimeout(10_000) { undone.await() }).toString()
        // The server may finish replying to an earlier pause after the mark calls returned.
        cache.settlePlayback(owner, listOf(older))
        assertTrue(snapshots.read("account-a")!!.library.continueListening.isEmpty())
        for (row in savedProgressRows()) {
            assertEquals(0.0, row.resolvedPositionSeconds, 0.0)
            assertFalse(row.resolvedIsPlayed)
            assertNull(row.resolvedLastListenedAt)
            assertEquals(reset, row.playback?.clientUpdatedAt)
        }
    }

    @Test
    fun `disk settlement returns the original contribution for shelf math and updates both variants`() {
        val rows = listOf(savedRow)
        for (playable in listOf(false, true)) {
            chapterLists.write("account-a", 7, playable, ChaptersResponse(fiction = FictionSummary(7, "Book"), chapters = rows))
        }
        val before = chapterLists.updatePlayback("account-a", emptyList(), 7) {
            it.withUnsent(listOf(UnsentPosition(42, 80.0, false, "2026-12-29T05:40:00Z", 7)))
        }
        assertEquals(60.0, before.single().resolvedPositionSeconds, 0.0)
        for (playable in listOf(false, true)) {
            val after = chapterLists.read("account-a", 7, playable)!!.response.chapters.single()
            assertEquals(80.0, after.resolvedPositionSeconds, 0.0)
        }
    }

    @Test
    fun `a forgotten response clears the open book and shelf as well as both offline copies`() {
        val owner = SessionState(serverUrl = server.url("/").toString(), token = "token")
        val row = savedRow.withRecordedPlayback(150.0, false, "2026-12-29T05:40:00Z")
        chapterLists.write("account-a", 7, false, ChaptersResponse(fiction = FictionSummary(7, "Book"), chapters = listOf(row)))
        snapshots.write("account-a", LibraryResponse(continueListening = listOf(row), recentChapters = listOf(row)))
        val cache = cache()
        server.shutdown()
        cache.refreshAndSettle()
        cache.refreshChaptersAndSettle()
        runBlocking {
            cache.settlePlayback(owner, listOf(
                UnsentPosition(42, 0.0, false, null, 7, superseded = true),
                UnsentPosition(43, 0.0, false, null, 7, superseded = true),
            ))
        }
        assertTrue(cache.library.value.value!!.continueListening.isEmpty())
        val current = cache.chapters(7).value.value!!.single()
        assertEquals(0.0, current.resolvedPositionSeconds, 0.0)
        assertNull(current.resolvedLastListenedAt)
        assertEquals(current, chapterLists.read("account-a", 7, false)!!.response.chapters.single())
        assertTrue(snapshots.read("account-a")!!.library.continueListening.isEmpty())
        assertEquals(current, snapshots.read("account-a")!!.library.recentChapters.single())
    }

    @Test
    fun `a settled sync replaces the pending Home card with the server's newer position`() {
        val pending = mutableListOf(UnsentPosition(42, 75.0, false, "2026-12-29T05:30:00Z", 7))
        val book = FictionSummary(7, "Book")
        chapterLists.write("account-a", 7, false, ChaptersResponse(fiction = book, chapters = listOf(savedRow)))
        val cache = cache(pending = pending)
        server.enqueue(libraryJson())
        val before = cache.refreshAndSettle().value!!.continueListening.single()
        assertEquals(42, before.resolvedChapterId)
        assertEquals(75.0, before.startPositionSeconds, 0.0)

        pending.clear()
        server.enqueue(syncedLibraryJson())
        cache.refreshAfterProgressSync()
        val settled = runBlocking { withTimeout(10_000) { cache.library.first { !it.isRefreshing } } }
        val after = settled.value!!.continueListening.single()
        assertEquals(43, after.resolvedChapterId)
        assertEquals(12.5, after.startPositionSeconds, 0.0)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a sync settling during the first Home request supersedes its pre-sync answer`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (started.count == 0L) return syncedLibraryJson()
                started.countDown()
                release.await(10, TimeUnit.SECONDS)
                return libraryJson()
            }
        }
        val cache = cache()
        cache.ensureLibrary()
        try {
            assertTrue(started.await(10, TimeUnit.SECONDS))
            assertTrue(cache.library.value.isRefreshing)
            assertNull(cache.library.value.value)
            cache.refreshAfterProgressSync()
        } finally {
            release.countDown()
        }
        val settled = runBlocking { withTimeout(10_000) { cache.library.first { !it.isRefreshing } } }
        assertEquals(43, settled.value!!.continueListening.single().resolvedChapterId)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a background progress sync does not load an unopened Home screen`() {
        val cache = cache()
        cache.refreshAfterProgressSync()
        assertEquals(Cached<LibraryResponse>(), cache.library.value)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `cold startup overlays the same pause and rewind on Home and the book`() {
        val book = FictionSummary(7, "Example")
        snapshots.write("account-a", LibraryResponse(fictions = listOf(book), continueListening = listOf(savedRow)))
        chapterLists.write("account-a", 7, false, ChaptersResponse(fiction = book, chapters = listOf(savedRow)))
        val paused = UnsentPosition(42, 450.0, false, "2026-12-29T05:30:00Z", 7)
        val rewind = paused.copy(positionSeconds = 0.0, recordedAt = "2026-12-29T05:31:00Z")
        val caches = listOf(cache(pending = listOf(paused)), cache(pending = listOf(rewind, paused)))
        server.shutdown()
        for ((i, cache) in caches.withIndex()) {
            val home = requireNotNull(cache.refreshAndSettle().value).continueListening.single()
            cache.ensureChapters(7)
            val row = runBlocking {
                withTimeout(10_000) { cache.chapters(7).first { !it.isRefreshing && it.value != null }.value!!.single() }
            }
            assertEquals(if (i == 0) 450.0 else 0.0, home.startPositionSeconds, 0.0)
            assertEquals(home.startPositionSeconds, row.startPositionSeconds, 0.0)
            assertEquals(7, cache.chapterFiction(7).value?.id)
        }
    }

    private fun saveEndedChapterAndNewerResume() {
        val book = FictionSummary(7, "Example")
        val ended = savedRow.copy(
            playback = PlaybackInfo(900.0, isPlayed = true, lastListenedAt = "2026-12-29T04:30:00Z"),
        )
        val resume = ChapterSummary(
            apiChapterId = 42, fictionId = 7, resumeSeconds = 24.5, lastListenedAt = "2026-12-29T05:30:00Z",
        )
        chapterLists.write("account-a", 7, false, ChaptersResponse(fiction = book, chapters = listOf(ended)))
        snapshots.write("account-a", LibraryResponse(fictions = listOf(book), continueListening = listOf(resume)))
    }

    @Test
    fun `opening a book offline before Home resumes from the newer saved card after a replay`() {
        saveEndedChapterAndNewerResume()
        val cache = cache()
        server.shutdown()
        val row = requireNotNull(cache.refreshChaptersAndSettle().value).single()
        assertNull(cache.library.value.value)
        assertEquals(24.5, row.startPositionSeconds, 0.0)
        assertEquals(false, row.resolvedIsPlayed)
        assertEquals("2026-12-29T05:30:00Z", row.resolvedLastListenedAt)
        assertEquals(savedRow.audio, row.audio)
    }

    @Test
    fun `opening a book offline before Home honors a pending rewind newer than the saved card`() {
        saveEndedChapterAndNewerResume()
        val rewind = UnsentPosition(42, 0.0, false, "2026-12-29T05:31:00Z", 7)
        val cache = cache(pending = listOf(rewind))
        server.shutdown()
        val row = requireNotNull(cache.refreshChaptersAndSettle().value).single()
        assertNull(cache.library.value.value)
        assertEquals(0.0, row.resolvedPositionSeconds, 0.0)
        assertEquals(false, row.resolvedIsPlayed)
        assertEquals(rewind.recordedAt, row.resolvedLastListenedAt)
    }

    @Test
    fun `recent stopped choices survive a restart and an unrelated listener cannot replace them`() {
        val owner = SessionState(serverUrl = server.url("/").toString(), token = "token")
        val response = ChaptersResponse(fiction = FictionSummary(7, "Wild Orchard"), chapters = listOf(savedRow))
        chapterLists.write("account-a", 7, false, response)
        val stopped = StoppedBook("memory", 7, "Wild Orchard")
        val first = cache()
        val second = cache()
        runBlocking {
            first.rememberStoppedBooks(owner, LibraryEndings(dnf = listOf(stopped)))
            first.rememberStoppedBooks(owner.copy(token = "other"), LibraryEndings(neverAgain = listOf(stopped)))
            assertEquals(BookEnding.Dnf, second.savedBooks(owner, listOf(7)).single().ending)
            first.rememberStoppedBooks(owner, LibraryEndings(neverAgain = listOf(stopped)))
            assertEquals(BookEnding.NeverAgain, second.savedBooks(owner, listOf(7)).single().ending)
        }
    }

    @Test
    fun `removing a Never again book from the server keeps its download under Stopped`() = runBlocking<Unit> {
        val owner = SessionState(serverUrl = server.url("/").toString(), token = "token")
        val response = ChaptersResponse(fiction = FictionSummary(7, "Wild Orchard"), chapters = listOf(savedRow))
        chapterLists.write("account-a", 7, false, response)
        server.enqueue(MockResponse().setResponseCode(503))
        val current = cache()
        current.removeFiction(7, owner, BookEnding.NeverAgain)
        val reopened = cache()
        withTimeout(10_000) {
            while (reopened.savedBooks(owner, listOf(7)).single().ending != BookEnding.NeverAgain) {
                kotlinx.coroutines.delay(10)
            }
            // The removal also refreshes Home. Let it finish before Main is reset.
            current.library.first { !it.isRefreshing }
        }
    }

    @Test
    fun `a switch during metadata lookup cannot overwrite another listener's saved title`() = runBlocking {
        val owner = SessionState(serverUrl = server.url("/").toString(), token = "token")
        val session = FakeSessionStore(owner)
        val downloaded = ChaptersResponse(fiction = FictionSummary(7, "Wild Orchard"), chapters = listOf(savedRow))
        val replacement = downloaded.copy(fiction = FictionSummary(7, "Summer Tide"))
        chapterLists.write("account-b", 7, true, replacement)
        val cache = LibraryCache(
            repository = TtsRoadRepository(session),
            chapterLists = chapterLists,
            accountKey = {
                session.saveLogin(owner.serverUrl, LoginResponse(token = "other", user = MobileUser(2, "other", false)))
                "account-b"
            },
        )
        cache.rememberDownloadedChapters(owner, downloaded)
        assertEquals(replacement, chapterLists.read("account-b", 7, true)!!.response)
        assertNull(chapterLists.read("account-a", 7, true))
    }

    @Test
    fun `an unfollowed book and a newly auto saved chapter are available on a cold offline phone`() {
        val owner = SessionState(serverUrl = server.url("/").toString(), token = "token")
        val book = FictionSummary(7, "Wild Orchard", following = false)
        val previous = ChaptersResponse(fiction = book, chapters = listOf(savedRow))
        chapterLists.write("account-a", 7, false, previous, savedAt = 1L)
        val next = savedRow.copy(id = 43, title = "The new chapter", playback = null)
        val online = cache()
        val offline = cache()
        runBlocking {
            online.rememberDownloadedChapters(owner, previous.copy(chapters = listOf(savedRow, next)))
            online.rememberDownloadedChapters(owner.copy(token = "other"), previous)
        }
        server.shutdown()
        val saved = runBlocking { offline.savedBooks(owner, listOf(7)) }.single()
        assertEquals("Wild Orchard", saved.fiction.title)
        assertEquals(listOf(42, 43), saved.chapters.map { it.resolvedChapterId })
        assertTrue(runBlocking { offline.savedBooks(owner.copy(token = "other"), listOf(7)) }.isEmpty())
        assertEquals(0, server.requestCount)
        assertEquals(saved.chapters, offline.refreshChaptersAndSettle().value)
    }

    @Test
    fun `a car-only download can resume from the phone after a cold start`() {
        val book = FictionSummary(7, "Example")
        snapshots.write("account-a", LibraryResponse(fictions = listOf(book), continueListening = listOf(savedRow)))
        val rows = listOf(savedRow, savedRow.copy(id = 43))
        chapterLists.write("account-a", 7, true, ChaptersResponse(fiction = book, chapters = rows))
        val moved = UnsentPosition(43, 75.0, false, "2026-12-29T05:30:00Z", 7)
        val cache = cache(pending = listOf(moved))
        server.shutdown()
        val home = requireNotNull(cache.refreshAndSettle().value).continueListening.single()
        assertEquals(43, home.resolvedChapterId)
        assertEquals(75.0, home.startPositionSeconds, 0.0)
        val list = requireNotNull(cache.refreshChaptersAndSettle().value)
        assertEquals(75.0, list.last().startPositionSeconds, 0.0)
    }

    @Test
    fun `a pause and a transition update Home even without a loaded chapter list`() {
        snapshots.write("account-a", LibraryResponse(continueListening = listOf(savedRow)))
        val cache = cache()
        server.shutdown()
        cache.refreshAndSettle()
        cache.applyProgress(7, 42, 450.0, false, "2026-12-29T05:30:00Z")
        assertEquals(450.0, cache.library.value.value!!.continueListening.single().startPositionSeconds, 0.0)
        cache.applyProgress(7, 43, 0.0, false, "2026-12-29T05:31:00Z", savedRow.copy(id = 43))
        cache.applyProgress(7, 42, 899.0, true, "2026-12-29T05:29:00Z")
        val home = cache.library.value.value!!.continueListening.single()
        assertEquals(43, home.resolvedChapterId)
        assertEquals(0.0, home.startPositionSeconds, 0.0)
    }

    @Test
    fun `a stopped book stays off Home after a refresh and an offline restart with saved audio`() {
        val book = FictionSummary(7, "Example")
        chapterLists.write("account-a", 7, false, ChaptersResponse(fiction = book, chapters = listOf(savedRow)))
        val pause = UnsentPosition(42, 75.0, false, "2026-12-29T05:30:00Z", 7)
        val cache = cache(pending = listOf(pause))
        server.enqueue(libraryJson())
        assertEquals(42, cache.refreshAndSettle().value!!.continueListening.single().resolvedChapterId)

        server.enqueue(MockResponse().setBody("""{"scope":"followed","following_ids":[],"fictions":[]}"""))
        cache.applyFollowing(7, false)
        assertTrue(cache.library.value.value!!.continueListening.isEmpty())
        val settled = runBlocking { withTimeout(10_000) { cache.library.first { !it.isRefreshing } } }
        assertNull(settled.error)
        assertTrue(settled.value!!.continueListening.isEmpty())
        cache.applyProgress(7, 42, 80.0, false, "2026-12-29T05:31:00Z", savedRow)
        assertTrue(cache.library.value.value!!.continueListening.isEmpty())

        val cold = cache(pending = listOf(pause.copy(preservePlayed = true)))
        server.shutdown()
        val offline = cold.refreshAndSettle()
        assertTrue(offline.error.orEmpty().startsWith("Saved copy from "))
        assertTrue(offline.value!!.continueListening.isEmpty())
    }

    @Test
    fun `a legacy shelf still promotes a newly heard book but browsing it alone cannot`() = runBlocking {
        val pause = UnsentPosition(42, 75.0, false, "2026-12-29T05:30:00Z", 7)
        val library = LibraryResponse(fictions = listOf(FictionSummary(7, "Example")))
        val home = library.withLocalListening(listOf(pause)) { listOf(savedRow) }
        assertEquals(75.0, home.continueListening.single().startPositionSeconds, 0.0)
        val browse = library.copy(scope = LibraryScopeAll)
        assertEquals(browse, browse.withLocalListening(listOf(pause)) { error("Unfollowed book") })
    }

    @Test
    fun `a fresher remote position beats a queued local save even if it is lower`() = runBlocking {
        val late = UnsentPosition(42, 450.0, false, "2026-12-29T03:30:00Z", 7)
        val library = LibraryResponse(continueListening = listOf(savedRow))
        assertEquals(library, library.withLocalListening(listOf(late)) { emptyList() })
        assertEquals(listOf(savedRow), listOf(savedRow).withUnsent(listOf(late)))
    }

    @Test
    fun `a library that loaded is saved, and a later cold start offline shows it with a notice`() {
        server.enqueue(libraryJson())
        val online = cache().refreshAndSettle()
        assertNull(online.error)
        assertNotNull(snapshots.read("account-a"))

        val offlineCache = cache()
        server.shutdown()
        val offline = offlineCache.refreshAndSettle()

        assertEquals(listOf(7), offline.value?.followingIds)
        assertTrue(offline.error.orEmpty().startsWith("Saved copy from "))
    }

    @Test
    fun `another account starting offline gets the error, not the saved library`() {
        server.enqueue(libraryJson())
        cache().refreshAndSettle()

        val offlineCache = cache(account = "account-b")
        server.shutdown()
        val offline = offlineCache.refreshAndSettle()

        assertNull(offline.value)
        assertNotNull(offline.error)
    }

    private fun LibraryCache.refreshChaptersAndSettle(): Cached<List<ChapterSummary>> {
        refreshChapters(7)
        return runBlocking { withTimeout(10_000) { chapters(7).first { !it.isRefreshing } } }
    }

    private fun chaptersJson() = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(
            """{"fiction":{"id":7,"title":"Book"},"total":1,"server_time":"t1",
               "chapters":[{"id":70,"fiction_id":7,"title":"One","playable":true}]}""",
        )

    @Test
    fun `chapters that loaded are saved, and a cold start offline lists them with a notice`() {
        server.enqueue(chaptersJson())
        assertNull(cache().refreshChaptersAndSettle().error)

        val offlineCache = cache()
        server.shutdown()
        val offline = offlineCache.refreshChaptersAndSettle()

        assertEquals(listOf(70), offline.value?.map { it.resolvedChapterId })
        assertTrue(offline.error.orEmpty().startsWith("Saved copy from "))
    }

    @Test
    fun `reconnect clears a visible book's offline warning and restores streaming`() {
        server.enqueue(chaptersJson())
        assertNull(cache().refreshChaptersAndSettle().error)
        val offlineCache = cache()
        server.enqueue(MockResponse().setResponseCode(503))
        assertTrue(offlineCache.refreshChaptersAndSettle().error.orEmpty().startsWith("Saved copy from "))
        // Don't refetch every book previously opened while offline.
        offlineCache.refreshAfterReconnect()
        assertEquals(2, server.requestCount)
        server.enqueue(chaptersJson())
        runBlocking {
            withTimeout(10_000) {
                val online = async(start = CoroutineStart.UNDISPATCHED) {
                    offlineCache.chapters(7).first { it.error == null && !it.isRefreshing }
                }
                offlineCache.refreshAfterReconnect()
                assertEquals(70, online.await().value?.single()?.resolvedChapterId)
            }
        }
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `another account starting offline gets the chapter error, not the saved list`() {
        server.enqueue(chaptersJson())
        cache().refreshChaptersAndSettle()

        val offlineCache = cache(account = "account-b")
        server.shutdown()
        val offline = offlineCache.refreshChaptersAndSettle()

        assertNull(offline.value)
        assertNotNull(offline.error)
    }
}
