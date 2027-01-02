package dk.perspektiva.ttsroad.data

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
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

    private fun enqueueCapabilities(deltaSync: Boolean, endings: Boolean) = server.enqueue(
        json("""{"api_version":1,"capabilities":{"delta_sync":$deltaSync,"follows":$endings,"library_endings":$endings}}"""),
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
        endings: Boolean = false,
        snapshots: LibrarySnapshotStore? = null,
        sessions: FakeSessionStore = FakeSessionStore(SessionState(serverUrl = server.url("/").toString(), token = "token")),
    ): LibraryCache = runBlocking {
        val repository = TtsRoadRepository(sessions)
        enqueueCapabilities(deltaSync, endings)
        repository.refreshCurrentCapabilities()
        server.takeRequest()
        LibraryCache(repository, snapshots = snapshots, accountKey = { "account" }, unsentPositions = { pending })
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

    private fun loadBrowse(cache: LibraryCache, endings: String = "{}"): LibraryResponse {
        server.enqueue(json("""{"scope":"all","server_time":"t1","following_ids":[7],"fictions":[
            {"id":7,"title":"Mine","following":true},{"id":8,"title":"Other","following":false}]}"""))
        server.enqueue(json(endings))
        cache.refreshBrowseAll()
        val loaded = cache.browseAll.settled()
        assertNull(loaded.error)
        assertEquals("all", nextRequest().query("scope"))
        val shelves = nextRequest()
        assertEquals("/api/mobile/library/endings", shelves.path)
        assertEquals("Bearer token", shelves.getHeader("Authorization"))
        return requireNotNull(loaded.value)
    }

    @Test
    fun `a failed endings read neither publishes an unfiltered grid nor spends the cursor`() {
        val cache = cache(endings = true)
        val before = loadBrowse(cache, """{"dnf":[{"memory_id":"d","fiction_id":8,"title":"Other","on_server":true}]}""")
        assertEquals(mapOf(8 to BookEnding.Dnf), before.browseEndings)
        val delta = """{"scope":"all","delta":true,"server_time":"t2","following_ids":[8],"fictions":[]}"""
        server.enqueue(json(delta))
        server.enqueue(MockResponse().setResponseCode(503))
        cache.refreshBrowseAll()
        val failed = cache.browseAll.settled()
        assertTrue(failed.error != null)
        assertEquals(before, failed.value)
        assertEquals("t1", nextRequest().query("updated_since"))
        nextRequest()

        // No fiction rows changed, but one book came back and the other moved to Never again.
        server.enqueue(json(delta))
        server.enqueue(json("""{"never_again":[{"memory_id":"n","fiction_id":7,"title":"Mine","on_server":true}]}"""))
        cache.refreshBrowseAll()
        val retry = requireNotNull(cache.browseAll.settled().value)
        assertEquals("t1", nextRequest().query("updated_since"))
        assertEquals("/api/mobile/library/endings", nextRequest().path)
        assertEquals(mapOf(7 to BookEnding.NeverAgain), retry.browseEndings)
        assertEquals(8, retry.fictions.single { it.following }.id)
        assertEquals("t2", retry.serverTime)
    }

    private fun enqueueBrowse(serverTime: String, following: Boolean) {
        server.enqueue(json("""{"scope":"all","server_time":"$serverTime",
            "following_ids":${if (following) "[7,8]" else "[8]"},
            "fictions":[{"id":7,"title":"Left","following":$following},{"id":8,"title":"Kept","following":true}]}"""))
        server.enqueue(json("{}"))
    }

    /** Home already knows that book 7 was unfollowed in the browser. Browse has not loaded yet. */
    private fun cacheWithNewerHome(): LibraryCache {
        val cache = cache(endings = true)
        server.enqueue(json("""{"scope":"followed","server_time":"2026-04-01T10:05:00Z","following_ids":[8],
            "fictions":[{"id":8,"title":"Kept","following":true}]}"""))
        assertNull(cache.refreshLibraryAndSettle().error)
        assertEquals("followed", nextRequest().query("scope"))
        return cache
    }

    @Test
    fun `a stale Browse answer after a web unfollow keeps the book in All through an ordinary pull`() {
        val cache = cacheWithNewerHome()
        enqueueBrowse("2026-04-01T10:04:00Z", following = true)
        enqueueBrowse("2026-04-01T10:06:00Z", following = false)
        cache.refreshBrowseAll()
        val recovered = runBlocking {
            withTimeout(10_000) {
                cache.browseAll.first { state -> !state.isRefreshing && state.value?.fictions?.any { it.id == 7 } == true }
            }
        }
        assertNull(recovered.error)
        assertEquals(listOf(7 to false, 8 to true), recovered.value!!.fictions.map { it.id to it.following })
        repeat(2) {
            assertNull(nextRequest().query("updated_since"))
            assertEquals("/api/mobile/library/endings", nextRequest().path)
        }

        server.enqueue(json("""{"scope":"all","delta":true,"server_time":"2026-04-01T10:07:00Z",
            "following_ids":[8],"fictions":[]}"""))
        server.enqueue(json("{}"))
        cache.refreshBrowseAll()
        val pulled = cache.browseAll.settled()
        assertEquals("2026-04-01T10:06:00Z", nextRequest().query("updated_since"))
        assertNull(pulled.error)
        assertEquals(setOf(7, 8), pulled.value!!.fictions.map { it.id }.toSet())
        assertEquals(listOf(8), cache.library.value.value!!.followingIds)
    }

    @Test
    fun `a Browse answer that stays older than Home is asked for once more and then left to the next pull`() {
        val cache = cacheWithNewerHome()
        repeat(2) { enqueueBrowse("2026-04-01T10:04:00Z", following = true) }
        cache.refreshBrowseAll()
        repeat(4) { nextRequest() }
        // The retry has sent its last request, so the next settled state is its own answer.
        val held = cache.browseAll.settled()
        assertNull(held.error)
        assertEquals(listOf(8), held.value!!.fictions.map { it.id })
        assertNull(server.takeRequest(300, TimeUnit.MILLISECONDS))

        enqueueBrowse("2026-04-01T10:06:00Z", following = false)
        cache.refreshBrowseAll()
        val pulled = cache.browseAll.settled()
        assertNull(nextRequest().query("updated_since"))
        assertEquals(listOf(7, 8), pulled.value!!.fictions.map { it.id })
    }

    @Test
    fun `a new login cannot receive a catalogue or endings loaded for a previous listener`() {
        val url = server.url("/").toString()
        val sessions = FakeSessionStore(SessionState(serverUrl = url, token = "first"))
        val cache = cache(endings = true, sessions = sessions)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.requestUrl?.encodedPath == "/api/mobile/library/endings") {
                    sessions.replace(SessionState(serverUrl = url, token = "second"))
                    return json("""{"dnf":[{"memory_id":"d","fiction_id":7,"title":"Mine","on_server":true}]}""")
                }
                return json("""{"scope":"all","fictions":[{"id":7,"following":false}]}""")
            }
        }
        cache.refreshBrowseAll()
        assertNull(cache.browseAll.settled().value)
        repeat(2) { assertEquals("Bearer first", nextRequest().getHeader("Authorization")) }
    }

    @Test
    fun `a late endings response cannot roll back a book edit`() {
        val cache = cache(endings = true)
        loadBrowse(cache)
        val pending = CountDownLatch(1)
        val release = CountDownLatch(1)
        val lookups = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.requestUrl?.encodedPath != "/api/mobile/library/endings") {
                    return json("""{"scope":"all","delta":true,"server_time":"t2","following_ids":[7]}""")
                }
                if (lookups.incrementAndGet() == 1) {
                    pending.countDown()
                    release.await(10, TimeUnit.SECONDS)
                }
                return json("""{"dnf":[{"memory_id":"d","fiction_id":8,"title":"Other","on_server":true}]}""")
            }
        }
        cache.refreshBrowseAll()
        try {
            assertTrue(pending.await(10, TimeUnit.SECONDS))
            cache.applyFiction(FictionSummary(id = 7, title = "Revised"))
        } finally {
            release.countDown()
        }
        val fresh = requireNotNull(cache.browseAll.settled().value)
        assertEquals("Revised", fresh.fictions.single { it.id == 7 }.title)
        assertEquals(mapOf(8 to BookEnding.Dnf), fresh.browseEndings)
    }

    @Test
    fun `a failed first endings pull cannot briefly turn every stopped book into a browse result`() {
        val cache = cache(endings = true)
        server.enqueue(json("""{"scope":"all","fictions":[{"id":7,"following":false}]}"""))
        server.enqueue(MockResponse().setResponseCode(503))
        cache.refreshBrowseAll()
        val failed = cache.browseAll.settled()
        assertNull(failed.value)
        assertTrue(failed.error != null)
        nextRequest()
        nextRequest()
        assertEquals(emptyMap<Int, BookEnding>(), loadBrowse(cache).browseEndings)
    }

    @Test
    fun `unfollow stop edit pickup and removal update only the right browse list and sign-out clears it`() {
        val cache = cache(deltaSync = false, endings = true)
        loadBrowse(cache)
        fun apply(
            following: Boolean,
            ending: BookEnding? = null,
            removed: Boolean = false,
            actual: BookEnding? = ending,
        ): LibraryResponse {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when {
                    request.requestUrl?.encodedPath == "/api/mobile/library/endings" -> {
                        if (actual == null) json("{}")
                        else json("""{"${actual.wire}":[{"memory_id":"s","fiction_id":7,"title":"Mine","on_server":true}]}""")
                    }
                    request.query("scope") == "all" -> json("""{"scope":"all","fictions":[
                        {"id":7,"title":"Mine","following":false},{"id":8,"title":"Other","following":false}]}""")
                    following -> json("""{"scope":"followed","following_ids":[7],"fictions":[
                        {"id":7,"title":"Changed","following":true}]}""")
                    else -> json("""{"scope":"followed","fictions":[]}""")
                }
            }
            if (removed) cache.removeFiction(7) else cache.applyFollowing(7, following, ending)
            cache.library.settled()
            return requireNotNull(cache.browseAll.settled().value)
        }
        val unfollow = apply(false)
        assertTrue(unfollow.fictions.none { it.following })
        assertTrue(unfollow.browseEndings.orEmpty().isEmpty())
        val dnf = apply(false, BookEnding.Dnf)
        assertEquals(mapOf(7 to BookEnding.Dnf), dnf.browseEndings)
        cache.applyFiction(FictionSummary(id = 7, title = "Changed"))
        assertEquals(dnf.browseEndings, cache.browseAll.value.value?.browseEndings)
        val pickedUp = apply(true)
        assertTrue(pickedUp.browseEndings.orEmpty().isEmpty())
        assertEquals("Changed", pickedUp.fictions.single { it.following }.title)
        val retained = apply(false, actual = BookEnding.NeverAgain)
        assertEquals(mapOf(7 to BookEnding.NeverAgain), retained.browseEndings)
        apply(true)
        val preserved = apply(false, BookEnding.Dnf, actual = BookEnding.NeverAgain)
        assertEquals(mapOf(7 to BookEnding.NeverAgain), preserved.browseEndings)
        val removed = apply(false, BookEnding.NeverAgain, removed = true)
        assertEquals(8, removed.fictions.single().id)
        assertTrue(removed.browseEndings.orEmpty().isEmpty())
        cache.clear()
        assertNull(cache.browseAll.value.value)
    }

    @Test
    fun `server deletion evicts both shelves and offline resume even if every subsequent read fails`() {
        val dir = Files.createTempDirectory("shelf").toFile()
        val store = LibrarySnapshotStore(dir.resolve("saved.json"))
        val cache = cache(deltaSync = false, snapshots = store)
        val rows = """[{"id":11,"fiction_id":7,"title":"Gone"},{"id":12,"fiction_id":8,"title":"Other"}]"""
        val response = """{"following_ids":[7,8],"fictions":[{"id":7,"title":"Gone"},{"id":8,"title":"Other"}],
            "continue_listening":$rows,"recent_chapters":$rows}"""
        try {
            server.enqueue(json(response))
            assertNull(cache.refreshLibraryAndSettle().error)
            server.enqueue(json(response))
            cache.refreshBrowseAll()
            assertNull(cache.browseAll.settled().error)
            enqueueChapters("t1", chapters = """{"id":11,"fiction_id":7,"title":"Gone"}""")
            cache.refreshChapters(7)
            assertNull(cache.chapters(7).settled().error)
            assertEquals(7, cache.chapterFiction(7).value?.id)
            val age = requireNotNull(store.read("account")).savedAt
            server.enqueue(MockResponse().setResponseCode(503))
            cache.removeFiction(7)
            assertEquals(listOf(8), cache.library.value.value?.followingIds)
            assertEquals(listOf(8), cache.browseAll.value.value?.followingIds)
            assertTrue(cache.library.settled().error != null)
            assertNull(cache.chapterFiction(7).value)
            assertTrue(cache.chapters(7).value.value.orEmpty().isEmpty())
            val stored = requireNotNull(store.read("account"))
            assertEquals(age, stored.savedAt)
            listOf(cache.library.value.value, cache.browseAll.value.value, stored.library).forEach {
                val shelf = requireNotNull(it)
                assertEquals(listOf(8), shelf.fictions.map { book -> book.id })
                assertEquals(listOf(8), shelf.followingIds)
                assertEquals(12, shelf.continueListening.single().resolvedChapterId)
                assertEquals(12, shelf.recentChapters.single().resolvedChapterId)
            }
        } finally {
            cache.clear()
            dir.deleteRecursively()
        }
    }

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

