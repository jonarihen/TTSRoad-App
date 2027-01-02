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
    fun `Browse honours the newest reset or pause even without a Continue card`() {
        val progress = LibraryProgress(
            chaptersReady = 1, chaptersUnplayed = 1, durationSeconds = 900.0, remainingSeconds = 840.0,
        )
        val book = FictionSummary(7, "Book 7", following = false, progress = progress)
        val all = LibraryResponse(scope = LibraryScopeAll, fictions = listOf(book))
        val pause = UnsentPosition(42, 180.0, false, "2027-01-02T10:01:00Z", 7)
        val reset = UnsentPosition(42, 0.0, false, null, 7, superseded = true, resetAt = "2027-01-02T10:02:00Z")
        fun LibraryResponse.apply(entry: UnsentPosition) = withLocalListening(listOf(entry)) { listOf(savedRow) }
        fun LibraryResponse.remaining() = requireNotNull(fictions.single().progress).remainingSeconds

        val cleared = all.apply(reset)
        assertEquals(900.0, cleared.apply(pause).remaining(), 0.0)
        // A manual unmark carries the same ordering information even when the chapter list
        // is evicted before an older pause settles on the shelf.
        val manual = ChapterMark(7, setOf(42), false, requireNotNull(reset.resetAt)).applyTo(all, listOf(savedRow))
        assertEquals(900.0, manual.remaining(), 0.0)
        assertEquals(900.0, manual.apply(pause).remaining(), 0.0)
        assertEquals(720.0, manual.apply(pause.copy(recordedAt = "2027-01-02T10:03:00Z")).remaining(), 0.0)
        val later = cleared.apply(pause.copy(recordedAt = "2027-01-02T10:03:00Z"))
        assertEquals(720.0, later.remaining(), 0.0)
        assertEquals(720.0, later.apply(reset).remaining(), 0.0)
        assertTrue(later.continueListening.isEmpty())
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
    fun `settling a completion already in the saved totals does not count it twice`() = runBlocking {
        val owner = savedOwner()
        val finished = UnsentPosition(42, 900.0, true, "2026-12-29T05:30:00Z", 7)
        chapterLists.write("account-a", 7, false, ChaptersResponse(
            fiction = FictionSummary(7, "Book"), chapters = listOf(savedRow),
        ))
        val repository = TtsRoadRepository(FakeSessionStore(owner))
        server.enqueue(MockResponse().setBody("""{"capabilities":{"delta_sync":true}}"""))
        repository.refreshCurrentCapabilities()
        val cache = LibraryCache(
            repository, snapshots = snapshots, chapterLists = chapterLists, accountKey = { "account-a" },
            unsentPositions = { listOf(finished) },
        )
        server.enqueue(MockResponse().setBody(
            """{"scope":"followed","following_ids":[7],"server_time":"2026-12-29T05:20:00Z",
                "fictions":[{"id":7,"title":"Book","following":true,"progress":{"chapters_ready":2,
                "chapters_unplayed":2,"duration_seconds":1800,"remaining_seconds":1740}}]}""",
        ))
        assertNull(cache.refreshAndSettle().error)
        // Nothing moved on the server, so the shelf on screen is saved with the unsent completion.
        server.enqueue(MockResponse().setBody(
            """{"server_time":"2026-12-29T05:31:00Z","delta":true,"changed":{"library":false,"fictions":[]}}""",
        ))
        assertNull(cache.refreshAndSettle().error)
        fun saved() = requireNotNull(snapshots.read("account-a")!!.library.fictions.single().progress)
        assertEquals(900.0, saved().remainingSeconds, 0.0)

        cache.settlePlayback(owner, listOf(finished))
        assertEquals(900.0, saved().remainingSeconds, 0.0)
        assertEquals(1, saved().chaptersPlayed)
        assertTrue(chapterLists.read("account-a", 7, false)!!.response.chapters.single().resolvedIsPlayed)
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
            assertTrue(first.rememberStoppedBooks(owner, LibraryEndings(dnf = listOf(stopped)), first.beginStoppedBooksRequest()))
            assertFalse(first.rememberStoppedBooks(
                owner.copy(token = "other"), LibraryEndings(neverAgain = listOf(stopped)), first.beginStoppedBooksRequest(),
            ))
            assertEquals(BookEnding.Dnf, second.savedBooks(owner, listOf(7)).single().ending)
            assertTrue(first.rememberStoppedBooks(
                owner, LibraryEndings(neverAgain = listOf(stopped)), first.beginStoppedBooksRequest(),
            ))
            assertEquals(BookEnding.NeverAgain, second.savedBooks(owner, listOf(7)).single().ending)
        }
    }

    private fun savedOwner() = SessionState(serverUrl = server.url("/").toString(), token = "token")

    private fun storeDownload(id: Int) {
        val response = ChaptersResponse(
            fiction = FictionSummary(id, "Book $id"),
            chapters = listOf(savedRow.copy(fictionId = id)),
        )
        chapterLists.write("account-a", id, false, response)
    }

    @Test
    fun `the latest stopped sheet reconciles Home and Browse but leaves older stops beyond its cap`() = runBlocking {
        val owner = savedOwner()
        val repository = TtsRoadRepository(FakeSessionStore(owner))
        val current = LibraryCache(repository, snapshots, chapterLists, accountKey = { "account-a" })
        for (id in 7..10) storeDownload(id)
        server.enqueue(MockResponse().setBody("""{"capabilities":{"follows":true,"library_endings":true}}"""))
        repository.refreshCurrentCapabilities()
        val rows = (7..9).joinToString { """{"id":$it,"title":"Book $it","following":true}""" }
        server.enqueue(MockResponse().setBody(
            """{"scope":"followed","following_ids":[7,8,9],"fictions":[$rows],
               "continue_listening":[{"chapter_id":70,"fiction_id":7},{"chapter_id":90,"fiction_id":9}],
               "recent_chapters":[{"chapter_id":80,"fiction_id":8},{"chapter_id":91,"fiction_id":9}]}""",
        ))
        current.refreshLibrary()
        withTimeout(10_000) { current.library.first { !it.isRefreshing } }
        server.enqueue(MockResponse().setBody(
            """{"scope":"all","following_ids":[7,8,9],
               "fictions":[$rows,{"id":10,"title":"Book 10","following":false}]}""",
        ))
        server.enqueue(MockResponse().setBody(
            """{"dnf":[{"memory_id":"older","fiction_id":10,"title":"Book 10","on_server":true}]}""",
        ))
        current.refreshBrowseAll()
        val before = withTimeout(10_000) { current.browseAll.first { !it.isRefreshing } }
        assertEquals(listOf(7, 8, 9), before.value?.followingIds)
        val savedAt = requireNotNull(snapshots.read("account-a")).savedAt
        val stops = LibraryEndings(
            totals = mapOf("dnf" to 101, "never_again" to 1),
            dnf = listOf(StoppedBook("seven", 7, "Book 7", onServer = true)) +
                List(99) { StoppedBook("gone-$it", null, "Removed") },
            neverAgain = listOf(StoppedBook("eight", 8, "Book 8", onServer = true)),
        )
        val old = current.beginStoppedBooksRequest()
        val latest = current.beginStoppedBooksRequest()
        assertFalse(current.rememberStoppedBooks(owner, stops, old))
        assertEquals(before, current.browseAll.value)
        assertTrue(current.rememberStoppedBooks(owner, stops, latest))

        val home = requireNotNull(current.library.value.value)
        assertEquals(listOf(9), home.followingIds)
        assertEquals(listOf(9), home.fictions.map { it.id })
        assertEquals(listOf(9), home.continueListening.map { it.resolvedFictionId })
        assertEquals(listOf(9), home.recentChapters.map { it.resolvedFictionId })
        val disk = requireNotNull(snapshots.read("account-a"))
        assertEquals(savedAt, disk.savedAt)
        assertEquals(home, disk.library)
        val browse = requireNotNull(current.browseAll.value.value)
        assertEquals(listOf(9), browse.followingIds)
        assertEquals(listOf(9), browse.fictions.filter { it.following }.map { it.id })
        val catalogue = BrowseCatalogue(browse.fictions, browse.browseEndings)
        assertEquals(listOf(9), catalogue.books(null).map { it.id })
        assertEquals(listOf(7, 10), catalogue.books(BookEnding.Dnf).map { it.id })
        assertEquals(listOf(8), catalogue.books(BookEnding.NeverAgain).map { it.id })
        assertEquals(
            listOf(BookEnding.Dnf, BookEnding.NeverAgain, null, BookEnding.Dnf),
            cache().savedBooks(owner, (7..10).toList()).map { it.ending },
        )
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `a local pickup supersedes an older stopped request even while it waits on disk`() = runBlocking {
        val owner = savedOwner()
        val received = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val current = LibraryCache(
            TtsRoadRepository(FakeSessionStore(owner)), snapshots, chapterLists,
            accountKey = {
                if (received.complete(Unit)) resume.await()
                "account-a"
            },
        )
        storeDownload(7)
        val request = current.beginStoppedBooksRequest()
        val old = LibraryEndings(dnf = listOf(StoppedBook("seven", 7, "Book 7", onServer = true)))
        val suspended = async(start = CoroutineStart.UNDISPATCHED) { current.rememberStoppedBooks(owner, old, request) }
        try {
            withTimeout(5_000) { received.await() }
            server.enqueue(libraryJson())
            current.applyFollowing(7, true)
            withTimeout(10_000) { current.library.first { it.value?.followingIds == listOf(7) && !it.isRefreshing } }
        } finally {
            resume.complete(Unit)
        }
        assertFalse(suspended.await())
        assertFalse(current.rememberStoppedBooks(owner, old, request))
        assertEquals(listOf(7), current.library.value.value?.followingIds)
        assertEquals(listOf(7), snapshots.read("account-a")?.library?.followingIds)
        assertNull(cache().savedBooks(owner, listOf(7)).single().ending)

        val beforeClear = current.beginStoppedBooksRequest()
        current.clear()
        assertFalse(current.rememberStoppedBooks(owner, old, beforeClear))
        assertNull(cache().savedBooks(owner, listOf(7)).single().ending)
    }

    @Test
    fun `a Home pickup clears a downloaded DNF without erasing a removed Never again book`() {
        val owner = savedOwner()
        val listening = cache()
        val current = cache()
        storeDownload(7)
        storeDownload(8)
        val initial = mapOf(7 to BookEnding.Dnf, 8 to BookEnding.NeverAgain)
        chapterLists.updateEndings("account-a", emptyList()) { initial }
        fun saved() = runBlocking {
            listening.savedBooks(owner, listOf(7, 8)).associate { it.fiction.id to it.ending }
        }
        server.enqueue(MockResponse().setResponseCode(400))
        assertNotNull(current.refreshAndSettle().error)
        assertEquals(initial, saved())

        server.enqueue(libraryJson())
        assertNull(current.refreshAndSettle().error)
        assertNull(current.browseAll.value.value)
        assertEquals(mapOf(7 to null, 8 to BookEnding.NeverAgain), saved())
    }

    @Test
    fun `an older Browse response cannot restore a stopped download after a newer Home pickup`() = runBlocking {
        val owner = savedOwner()
        val repository = TtsRoadRepository(FakeSessionStore(owner))
        val current = LibraryCache(repository, chapterLists = chapterLists, accountKey = { "account-a" })
        storeDownload(7)
        storeDownload(8)
        chapterLists.updateEndings("account-a", emptyList()) { mapOf(7 to BookEnding.Dnf, 8 to BookEnding.NeverAgain) }
        server.enqueue(MockResponse().setBody(
            """{"capabilities":{"follows":true,"library_endings":true}}""",
        ))
        repository.refreshCurrentCapabilities()
        server.enqueue(MockResponse().setBody(
            """{"scope":"followed","server_time":"2027-01-02T03:00:00Z","following_ids":[7],
                "fictions":[{"id":7,"title":"Book 7","following":true}]}""",
        ))
        current.refreshLibrary()
        withTimeout(10_000) { current.library.first { !it.isRefreshing } }
        server.enqueue(MockResponse().setBody(
            """{"scope":"all","server_time":"2027-01-02T02:00:00Z","following_ids":[],
                "fictions":[{"id":7,"title":"Book 7","following":false}]}""",
        ))
        server.enqueue(MockResponse().setBody(
            """{"dnf":[{"memory_id":"seven","fiction_id":7,"title":"Book 7","on_server":true}]}""",
        ))
        current.refreshBrowseAll()
        val browse = withTimeout(10_000) { current.browseAll.first { !it.isRefreshing } }
        assertNull(browse.error)
        assertEquals(emptyMap<Int, BookEnding>(), browse.value?.browseEndings)
        assertEquals(listOf(7), browse.value?.followingIds)
        assertEquals(
            listOf(null, BookEnding.NeverAgain),
            cache().savedBooks(owner, listOf(7, 8)).map { it.ending },
        )
    }

    @Test
    fun `a fresh Hunt answer updates downloads even if neither shelf opened`() = runBlocking {
        val owner = savedOwner()
        val current = cache()
        storeDownload(7)
        val listening = cache()
        for (verdict in listOf(BookEnding.Dnf, BookEnding.NeverAgain, null)) {
            current.applyEnding(7, verdict)
            withTimeout(5_000) {
                while (listening.savedBooks(owner, listOf(7)).single().ending != verdict) {
                    kotlinx.coroutines.delay(10)
                }
            }
        }
        assertNull(current.browseAll.value.value)
        assertNull(current.library.value.value)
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
