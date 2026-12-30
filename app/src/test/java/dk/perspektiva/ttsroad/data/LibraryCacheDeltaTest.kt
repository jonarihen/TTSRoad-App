package dk.perspektiva.ttsroad.data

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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * What a refresh actually spends once the server advertises `delta_sync` (#110).
 *
 * The merge rules are unit-tested next door; this is the orchestration around them — which cursor
 * is sent where, and what is skipped entirely when the index says nothing moved.
 *
 * [LibraryCache] launches onto `Dispatchers.Main.immediate` but the repository hops to
 * `Dispatchers.IO` for the call itself, so a refresh is genuinely asynchronous and asserting
 * straight after [LibraryCache.refreshLibrary] would race it. Every test therefore waits for the
 * refresh flag to fall before reading anything.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCacheDeltaTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        // Unconfined rather than a test dispatcher: the continuation comes back from a real IO
        // thread, and a scheduler this test does not drive would leave it queued forever.
        Dispatchers.setMain(Dispatchers.Unconfined)
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun json(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun enqueueCapabilities(deltaSync: Boolean) = server.enqueue(
        json("""{"api_version":1,"capabilities":{"delta_sync":$deltaSync},"limits":{}}"""),
    )

    private fun enqueueLibrary(serverTime: String, delta: Boolean = false, fictions: String = "") =
        server.enqueue(
            json(
                """
                {"scope":"followed","following_ids":[7],"fictions":[$fictions],
                 "continue_listening":[],"recent_chapters":[],
                 "server_time":"$serverTime","delta":$delta,"deleted":[]}
                """.trimIndent(),
            ),
        )

    private fun enqueueChapters(serverTime: String, delta: Boolean = false, chapters: String = "") =
        server.enqueue(
            json(
                """
                {"fiction":{"id":7,"title":"Book"},"chapters":[$chapters],
                 "server_time":"$serverTime","delta":$delta,"deleted":[]}
                """.trimIndent(),
            ),
        )

    private fun enqueueSyncIndex(serverTime: String, libraryChanged: Boolean, fictions: String) =
        server.enqueue(
            json(
                """
                {"server_time":"$serverTime","delta":true,
                 "changed":{"library":$libraryChanged,"fictions":[$fictions],
                            "playback":0,"bookmarks":0},
                 "deleted":{"fictions":[],"chapters":[],"bookmarks":[]}}
                """.trimIndent(),
            ),
        )

    private fun cache(
        deltaSync: Boolean = true,
        pending: List<UnsentPosition> = emptyList(),
    ): LibraryCache = runBlocking {
        val repository = TtsRoadRepository(
            FakeSessionStore(
                SessionState(serverUrl = server.url("/").toString(), token = "token"),
            ),
        )
        enqueueCapabilities(deltaSync)
        repository.refreshCurrentCapabilities()
        server.takeRequest()
        LibraryCache(repository, unsentPositions = { pending })
    }

    /** Block until the launched refresh has written its result back. */
    private fun <T> StateFlow<Cached<T>>.settled(): Cached<T> = runBlocking {
        withTimeout(10_000) { first { !it.isRefreshing } }
    }

    private fun LibraryCache.refreshLibraryAndSettle(): Cached<LibraryResponse> {
        refreshLibrary()
        return library.settled()
    }

    private fun RecordedRequest.query(name: String): String? =
        requestUrl?.queryParameter(name)

    private fun nextRequest(): RecordedRequest = server.takeRequest()

    @Test
    fun `the first refresh has no cursor to spend and asks for everything`() {
        val cache = cache()
        enqueueLibrary(serverTime = "t1")

        val settled = cache.refreshLibraryAndSettle()

        val request = nextRequest()
        assertTrue(request.path.orEmpty().startsWith("/api/mobile/library"))
        assertNull(request.query("updated_since"))
        assertNull(settled.error)
        assertEquals(listOf(7), settled.value?.followingIds)
    }

    @Test
    fun `a chapter delta is taken against that fiction's own cursor, not the library's`() {
        val cache = cache()

        // Full library at t1, then a full chapter list at t2 — the chapter watermark is now
        // *ahead* of the library's, which is the ordinary result of opening a book after a refresh.
        enqueueLibrary(serverTime = "t1")
        cache.refreshLibraryAndSettle()
        enqueueChapters(serverTime = "t2", chapters = """{"id":1,"chapter_number":1.0}""")
        cache.refreshChapters(7)
        cache.chapters(7).settled()
        nextRequest()
        nextRequest()

        enqueueSyncIndex(
            serverTime = "t3",
            libraryChanged = false,
            fictions = """{"fiction_id":7,"changed_chapters":1}""",
        )
        enqueueChapters(
            serverTime = "t3",
            delta = true,
            chapters = """{"id":2,"chapter_number":2.0}""",
        )
        // Naming a fiction moves the shelf too: its row carries the progress aggregate and the
        // done-chapter count, so the index reporting changed chapters implies a sparse library pull.
        enqueueLibrary(serverTime = "t3", delta = true)

        cache.refreshLibraryAndSettle()

        assertEquals("t1", nextRequest().query("updated_since"))
        // The bug this guards: sending the library's t1 here would ask for a window the chapter
        // list already has — and with the two cursors the other way round, skip one it does not,
        // then advance past it for good.
        val chapterPull = nextRequest()
        assertTrue(chapterPull.path.orEmpty().startsWith("/api/mobile/fictions/7/chapters"))
        assertEquals("t2", chapterPull.query("updated_since"))
        assertEquals("t1", nextRequest().query("updated_since"))
        assertEquals(
            listOf(1, 2),
            cache.chapters(7).value.value?.map(ChapterSummary::resolvedChapterId),
        )
    }

    @Test
    fun `an index reporting nothing moved costs exactly one request`() {
        val cache = cache()
        enqueueLibrary(serverTime = "t1")
        cache.refreshLibraryAndSettle()
        nextRequest()
        val before = server.requestCount

        enqueueSyncIndex(serverTime = "t2", libraryChanged = false, fictions = "")

        val settled = cache.refreshLibraryAndSettle()

        assertEquals("/api/mobile/sync?updated_since=t1", nextRequest().path)
        assertEquals(1, server.requestCount - before)
        assertNull(settled.error)
    }

    @Test
    fun `a rejected pending save restores the server's next chapter even when the sync index is unchanged`() {
        val pending = mutableListOf(UnsentPosition(42, 75.0, false, "2026-12-29T05:30:00Z", 7))
        val cache = cache(deltaSync = true, pending = pending)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.requestUrl?.encodedPath) {
                "/api/mobile/library" -> json(
                    """
                    {"scope":"followed","following_ids":[7],"fictions":[{"id":7,"title":"Book"}],
                     "continue_listening":[{"chapter_id":43,"fiction_id":7,"resume_seconds":0.0,
                         "audio":{"url":"https://example.test/43.mp3"}}],
                     "recent_chapters":[{"chapter_id":42,"fiction_id":7,"audio":{"url":"https://example.test/42.mp3"}}],
                     "server_time":"t1"}
                    """.trimIndent(),
                )
                "/api/mobile/sync" -> json(
                    """{"server_time":"t2","delta":true,"changed":{"library":false,"fictions":[],"playback":0,"bookmarks":0},
                       "deleted":{"fictions":[],"chapters":[],"bookmarks":[]}}""",
                )
                else -> MockResponse().setResponseCode(404)
            }
        }
        val before = cache.refreshLibraryAndSettle().value!!.continueListening.single()
        assertEquals(42, before.resolvedChapterId)
        assertEquals(75.0, before.startPositionSeconds, 0.0)
        nextRequest()
        val requests = server.requestCount

        // The server rejected the older save, so dropping it locally produces no server change.
        pending.clear()
        cache.refreshAfterProgressSync()
        val settled = cache.library.settled()
        assertNull(settled.error)
        assertEquals(43, settled.value!!.continueListening.single().resolvedChapterId)
        assertEquals(1, server.requestCount - requests)
        val refresh = nextRequest()
        assertEquals("/api/mobile/library", refresh.requestUrl?.encodedPath)
        assertNull(refresh.query("updated_since"))
    }

    @Test
    fun `a library that moved is pulled sparsely and merged onto what is on screen`() {
        val cache = cache()
        enqueueLibrary(serverTime = "t1", fictions = """{"id":7,"title":"Before"}""")
        cache.refreshLibraryAndSettle()
        nextRequest()

        enqueueSyncIndex(serverTime = "t2", libraryChanged = true, fictions = "")
        enqueueLibrary(serverTime = "t2", delta = true, fictions = """{"id":7,"title":"After"}""")

        val settled = cache.refreshLibraryAndSettle()

        nextRequest()
        assertEquals("t1", nextRequest().query("updated_since"))
        assertEquals(listOf("After"), settled.value?.fictions?.map { it.title })
        assertEquals("t2", settled.value?.serverTime)
    }

    @Test
    fun `editing fiction metadata does not erase its library-only progress`() {
        val cache = cache()
        enqueueLibrary(
            serverTime = "t1",
            fictions = """{"id":7,"title":"Before","progress":{"chapters_ready":4,"chapters_unplayed":3,"duration_seconds":2400.0,"remaining_seconds":1800.0,"remaining_label":"30m"}}""",
        )
        cache.refreshLibraryAndSettle()
        nextRequest()

        // This is the shape PATCH /fictions/{id} returns: a fiction payload, not a library row, so
        // it has no per-user progress object of its own.
        cache.applyFiction(FictionSummary(id = 7, title = "After"))

        val fiction = cache.library.value.value?.fictions?.single()
        assertEquals("After", fiction?.title)
        assertEquals(1800.0, fiction?.progress?.remainingSeconds ?: -1.0, 0.001)
    }

    @Test
    fun `a server without the flag is never probed and keeps refetching in full`() {
        val cache = cache(deltaSync = false)
        enqueueLibrary(serverTime = "t1")
        cache.refreshLibraryAndSettle()
        nextRequest()

        enqueueLibrary(serverTime = "t2")
        cache.refreshLibraryAndSettle()

        val second = nextRequest()
        assertTrue(second.path.orEmpty().startsWith("/api/mobile/library"))
        assertNull(second.query("updated_since"))
    }

    @Test
    fun `signing out drops every cursor so the next session starts from a full pull`() {
        val cache = cache()
        enqueueLibrary(serverTime = "t1")
        cache.refreshLibraryAndSettle()
        nextRequest()

        cache.clear()
        enqueueLibrary(serverTime = "t2")
        cache.refreshLibraryAndSettle()

        assertNull(nextRequest().query("updated_since"))
    }

    @Test
    fun `invalidating follows keeps loaded chapters and their own delta cursor`() {
        val cache = cache()
        enqueueLibrary(serverTime = "t1", fictions = """{"id":7,"title":"Book"}""")
        cache.refreshLibraryAndSettle()
        nextRequest()
        enqueueChapters(serverTime = "t2", chapters = """{"id":1,"chapter_number":1.0}""")
        cache.refreshChapters(7)
        val chapters = cache.chapters(7).settled().value
        nextRequest()

        cache.invalidateFollowing()
        cache.ensureChapters(7)

        assertNull(cache.library.value.value)
        assertEquals(chapters, cache.chapters(7).value.value)
        assertEquals(3, server.requestCount)

        enqueueChapters(serverTime = "t3", delta = true, chapters = """{"id":2,"chapter_number":2.0}""")
        cache.refreshChapters(7)
        cache.chapters(7).settled()

        assertEquals("t2", nextRequest().query("updated_since"))
        assertEquals(listOf(1, 2), cache.chapters(7).value.value?.map { it.resolvedChapterId })
    }

    @Test
    fun `local played change made during in-flight chapter delta is preserved and not overwritten`() {
        val cache = cache()
        enqueueChapters(
            serverTime = "t1",
            chapters = """{"id":1,"chapter_number":1.0,"playback":{"is_played":false}},{"id":2,"chapter_number":2.0,"playback":{"is_played":false}}""",
        )
        cache.refreshChapters(7)
        cache.chapters(7).settled()
        nextRequest()

        // Server will deliver a delta adding chapter 3 with delay
        server.enqueue(
            json(
                """
                {"fiction":{"id":7,"title":"Book"},"chapters":[{"id":3,"chapter_number":3.0,"playback":{"is_played":false}}],
                 "server_time":"t2","delta":true,"deleted":[]}
                """.trimIndent(),
            ).setBodyDelay(100, java.util.concurrent.TimeUnit.MILLISECONDS),
        )

        cache.refreshChapters(7)

        // While request is in-flight on IO thread, mark chapter 1 played locally
        cache.applyPlayed(fictionId = 7, chapterIds = listOf(1), played = true)

        val settled = cache.chapters(7).settled()
        val chapter1 = settled.value?.firstOrNull { it.resolvedChapterId == 1 }
        val chapter3 = settled.value?.firstOrNull { it.resolvedChapterId == 3 }

        assertEquals("chapter 1 played status must be preserved across merge", true, chapter1?.playback?.isPlayed)
        assertEquals("new chapter 3 from delta must be present", 3, chapter3?.resolvedChapterId)
    }

    @Test
    fun `returning from the cover picker keeps the edit when an older chapter pull finishes`() {
        val cache = cache()
        enqueueChapters(serverTime = "t1")
        cache.refreshChapters(7)
        cache.chapters(7).settled()
        nextRequest()

        cache.refreshChapters(7)
        val edited = FictionSummary(id = 7, title = "Book", coverImageUrl = "https://example.test/cover/new.png")
        cache.applyFiction(edited)
        enqueueChapters(serverTime = "t2", chapters = """{"id":42}""")

        assertEquals(42, cache.chapters(7).settled().value?.single()?.resolvedChapterId)
        assertEquals(edited, cache.chapterFiction(7).value)
    }

    @Test
    fun `local fiction edit during in-flight library delta is preserved and not overwritten`() {
        val cache = cache()
        enqueueLibrary(serverTime = "t1", fictions = """{"id":7,"title":"Before"}""")
        cache.refreshLibraryAndSettle()
        nextRequest()

        enqueueSyncIndex(serverTime = "t2", libraryChanged = true, fictions = "")
        // Delta adds fiction 8, delayed
        server.enqueue(
            json(
                """
                {"scope":"followed","following_ids":[7,8],"fictions":[{"id":8,"title":"New Book"}],
                 "continue_listening":[],"recent_chapters":[],
                 "server_time":"t2","delta":true,"deleted":[]}
                """.trimIndent(),
            ).setBodyDelay(100, java.util.concurrent.TimeUnit.MILLISECONDS),
        )

        cache.refreshLibrary()

        // Edit fiction 7 locally while delta fetch is in flight
        cache.applyFiction(FictionSummary(id = 7, title = "Locally Edited"))

        val settled = cache.library.settled()
        val fiction7 = settled.value?.fictions?.firstOrNull { it.id == 7 }
        val fiction8 = settled.value?.fictions?.firstOrNull { it.id == 8 }

        assertEquals("Locally Edited", fiction7?.title)
        assertEquals("New Book", fiction8?.title)
    }
}

