package dk.perspektiva.ttsroad.data

import kotlinx.coroutines.test.runTest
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

private class FakeQueueSessionStore(
    @Volatile private var state: SessionState = SessionState(),
) : SessionStore {
    override suspend fun current(): SessionState = state

    override suspend fun saveLogin(baseUrl: String, response: LoginResponse) {
        state = SessionState(
            serverUrl = normalizeBaseUrl(baseUrl),
            token = response.token,
            username = response.user.username,
        )
    }

    override suspend fun clearToken() = endLogin()

    fun endLogin() {
        state = state.copy(token = null)
    }
}

/**
 * The server-side cross-library queue.
 *
 * The distinction most likely to be got wrong is `id` versus `chapter_id`: `remove` and `reorder`
 * take the *queue row* id, and sending a chapter id would silently remove the wrong thing.
 */
class QueueRepositoryTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun capabilities(queue: Boolean) = """
    {
      "api_version": 1,
      "server": {"name": "TTSRoad", "version": "1.5.0"},
      "capabilities": {"queue": $queue},
      "limits": {}
    }
    """

    private suspend fun repository(queue: Boolean): TtsRoadRepository {
        val store = FakeQueueSessionStore()
        store.saveLogin(
            server.url("/").toString(),
            LoginResponse(token = "t0ken", user = MobileUser(id = 1, username = "reader")),
        )
        val repository = TtsRoadRepository(store)
        server.enqueue(
            MockResponse()
                .setBody(capabilities(queue))
                .setHeader("Content-Type", "application/json"),
        )
        repository.refreshCurrentCapabilities()
        return repository
    }

    private fun json(body: String) =
        MockResponse().setBody(body).setHeader("Content-Type", "application/json")

    @Test
    fun `a car only cold start discovers queue support once even without a library read`() = runTest {
        val owner = SessionState(server.url("/").toString(), "login", "reader")
        val store = FakeQueueSessionStore(owner)
        val repository = TtsRoadRepository(store)
        server.enqueue(json(capabilities(queue = true)))
        server.enqueue(json("""{"status":"empty"}"""))
        repository.ensureCurrentCapabilities()
        repository.ensureCurrentCapabilities()
        assertTrue(repository.currentCapabilities.value.queue)
        assertEquals("empty", repository.advanceQueue(owner)?.status)
        assertEquals(2, server.requestCount)
        assertEquals("GET", server.takeRequest().method)
        assertEquals("/api/mobile/queue", server.takeRequest().path)
        store.clearToken()
        assertNull(repository.advanceQueue(owner))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `car startup respects old servers and retries discovery after a temporary failure`() = runTest {
        val owner = SessionState(server.url("/").toString(), "login", "reader")
        val repository = TtsRoadRepository(FakeQueueSessionStore(owner))
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(404))
        repository.ensureCurrentCapabilities()
        assertNull(repository.advanceQueue(owner))
        repository.ensureCurrentCapabilities()
        repository.ensureCurrentCapabilities()
        assertNull(repository.advanceQueue(owner))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a previous login cannot read play or change the current queue`() = runTest {
        val repository = repository(queue = true)
        val old = repository.currentSession().copy(token = "earlier")
        val reads = server.requestCount
        // Every stale call should stop before HTTP. Bound even an unexpected call in a regression.
        repeat(7) { server.enqueue(MockResponse().setResponseCode(409)) }
        suspend fun rejected(action: suspend () -> Unit) {
            val failure = runCatching { action() }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
        }
        rejected { repository.queue(old) }
        rejected { repository.chapters(4, playableOnly = true, asSession = old) }
        rejected { repository.addToQueue(listOf(8), owner = old) }
        rejected { repository.removeFromQueue(listOf(1), old) }
        rejected { repository.reorderQueue(listOf(2, 1), old) }
        rejected { repository.clearQueue(old) }
        assertFalse(repository.setQueueWhenEmpty("continue", old))
        assertEquals(reads, server.requestCount)
    }

    @Test
    fun `a queue reply arriving after sign out cannot be displayed by the next login`() = runTest {
        val owner = SessionState(server.url("/").toString(), "login", "reader")
        val store = FakeQueueSessionStore(owner)
        val repository = TtsRoadRepository(store)
        server.enqueue(json(capabilities(queue = true)))
        repository.refreshCurrentCapabilities()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                store.endLogin()
                return json("""{"items":[{"id":2,"chapter_id":8,"fiction_id":4}],"total":1}""")
            }
        }
        val failure = runCatching { repository.queue(owner) }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertFalse(store.current().isLoggedIn)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `the queue reads as a flat cross-fiction list`() = runTest {
        val repository = repository(queue = true)
        server.enqueue(
            json(
                """
                {"items": [{"id": 11, "position": 0, "chapter_id": 42, "chapter_title": "The Gate",
                            "fiction_id": 1, "fiction_title": "Ashes",
                            "audio": {"url": "https://s/audio/ashes/42.mp3"}},
                           {"id": 12, "position": 1, "chapter_id": 7, "chapter_title": "Embers",
                            "fiction_id": 2, "fiction_title": "Cinders",
                            "audio": {"url": "https://s/audio/cinders/7.mp3"}}],
                 "total": 2, "when_empty": "continue", "max_items": 200}
                """,
            ),
        )

        val queue = repository.queue()

        server.takeRequest()
        assertEquals("/api/mobile/queue", server.takeRequest().path)
        assertEquals(2, queue?.total)
        // Two different fictions in one list is the whole point of a cross-library queue.
        assertEquals(listOf(1, 2), queue?.items?.map { it.fictionId })
        assertEquals("continue", queue?.whenEmpty)
    }

    @Test
    fun `a queue row id is not the chapter id`() = runTest {
        // Removing by chapter id would take out the wrong row, or none.
        val repository = repository(queue = true)
        server.enqueue(
            json("""{"items": [{"id": 11, "chapter_id": 42}], "total": 1}"""),
        )

        val item = repository.queue()?.items?.first()

        assertEquals(11, item?.id)
        assertEquals(42, item?.chapterId)
    }

    @Test
    fun `play next and add to queue differ only by mode`() = runTest {
        val repository = repository(queue = true)
        server.enqueue(json("""{"status": "ok", "items": [], "total": 0}"""))
        server.enqueue(json("""{"status": "ok", "items": [], "total": 0}"""))

        repository.addToQueue(listOf(42), playNext = true)
        repository.addToQueue(listOf(42), playNext = false)

        server.takeRequest()
        val next = server.takeRequest().body.readUtf8()
        val end = server.takeRequest().body.readUtf8()
        assertTrue(next, """"action":"add"""" in next)
        assertTrue(next, """"mode":"next"""" in next)
        assertTrue(end, """"mode":"end"""" in end)
    }

    @Test
    fun `remove sends item ids`() = runTest {
        val repository = repository(queue = true)
        server.enqueue(json("""{"status": "ok", "items": [], "total": 0}"""))

        repository.removeFromQueue(listOf(11))

        server.takeRequest()
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body, """"action":"remove"""" in body)
        assertTrue(body, """"item_ids":[11]""" in body)
    }

    @Test
    fun `reorder sends the whole order, head first`() = runTest {
        // The endpoint takes the complete order rather than a move instruction, and it takes *row*
        // ids. Sending chapter ids here would rearrange nothing and report success.
        val repository = repository(queue = true)
        server.enqueue(json("""{"status": "ok", "items": [], "total": 0}"""))

        repository.reorderQueue(listOf(12, 11, 13))

        server.takeRequest()
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body, """"action":"reorder"""" in body)
        assertTrue(body, """"item_ids":[12,11,13]""" in body)
    }

    @Test
    fun `queue_when_empty is written to the account, not to a device store`() = runTest {
        // The server acts on this inside `advance`, so the phone's copy would be an opinion about
        // a decision it does not make. It PATCHes the account and re-reads.
        val repository = repository(queue = true)
        server.enqueue(json("""{"preferences": {"queue_when_empty": "continue"}}"""))

        assertTrue(repository.setQueueWhenEmpty(QueueWhenEmptyContinue))

        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("/api/me/preferences", request.path)
        assertEquals("PATCH", request.method)
        val body = request.body.readUtf8()
        assertTrue(body, """"queue_when_empty":"continue"""" in body)
    }

    @Test
    fun `a different saved end choice is not presented as success`() = runTest {
        val repository = repository(queue = true)
        server.enqueue(json("""{"preferences": {"queue_when_empty": "stop"}}"""))
        assertFalse(repository.setQueueWhenEmpty(QueueWhenEmptyContinue))
    }

    @Test
    fun `an unknown queue_when_empty value is never written back`() = runTest {
        // A newer server could grow a third option. Guessing at it here would overwrite that
        // account setting with "stop" the moment someone opened the screen and touched the chips.
        val repository = repository(queue = true)
        server.enqueue(json("""{"preferences": {}}"""))

        repository.setQueueWhenEmpty("shuffle")

        server.takeRequest()
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body, """"queue_when_empty":"stop"""" in body)
    }

    @Test
    fun `advance reports what should play next and where it came from`() = runTest {
        val repository = repository(queue = true)
        server.enqueue(
            json(
                """
                {"status": "playing", "source": "queue",
                 "item": {"id": 11, "chapter_id": 42, "chapter_title": "The Gate",
                          "fiction_id": 1, "fiction_title": "Ashes", "position_seconds": 12.0,
                          "audio": {"url": "https://s/audio/ashes/42.mp3"}},
                 "items": [], "total": 0}
                """,
            ),
        )

        val advanced = repository.advanceQueue()

        server.takeRequest()
        assertTrue(server.takeRequest().body.readUtf8().contains(""""action":"advance""""))
        assertEquals(QueueStatusPlaying, advanced?.status)
        assertEquals(42, advanced?.item?.chapterId)
        assertEquals("queue", advanced?.source)
        // A part-played chapter resumes where it was left, not at zero.
        assertEquals(12.0, advanced?.item?.positionSeconds ?: 0.0, 0.001)
    }

    @Test
    fun `a consumed chapter has no row id while remaining rows retain theirs`() = runTest {
        val repository = repository(queue = true)
        for (source in listOf("queue", "continue")) {
            server.enqueue(json("""
                {"status":"playing","source":"$source","item":{
                    "id":null,"position":0,"chapter_id":3,"fiction_id":2,
                    "chapter_title":"First","fiction_title":"B","audio_duration":600.0,
                    "is_played":false,"position_seconds":120.0,
                    "audio":{"url":"https://s/audio/book-b/0001.mp3"}},
                 "items":[{"id":44,"chapter_id":91,"fiction_id":6}],"total":1}
            """))
            val response = requireNotNull(repository.advanceQueue())
            val chapter = requireNotNull(response.item)
            assertNull(chapter.id)
            assertEquals(3, chapter.chapterId)
            assertEquals(120.0, chapter.startPositionSeconds, 0.0)
            assertEquals(44, response.items.single().rowId)
            assertTrue(runCatching { chapter.rowId }.isFailure)
        }
    }

    @Test
    fun `a retryable reply cannot silently consume a second chapter`() = runTest {
        val repository = repository(queue = true)
        server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
        server.enqueue(json("""{"status":"empty","item":null}"""))

        val failure = runCatching { repository.advanceQueue() }.exceptionOrNull()
        assertEquals(503, (failure as? retrofit2.HttpException)?.code())
        server.takeRequest()
        assertNull(server.takeRequest().getHeader(SingleAttemptHeader))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `an empty advance says so rather than inventing something to play`() = runTest {
        // This is what `queue_when_empty = stop` looks like from here: the book ends and nothing
        // follows, which is the behaviour the app had before the server queue existed.
        val repository = repository(queue = true)
        server.enqueue(json("""{"status": "empty", "item": null, "source": null, "items": []}"""))

        val advanced = repository.advanceQueue()

        assertNull(advanced?.item)
        assertFalse(advanced?.status == QueueStatusPlaying)
    }

    @Test
    fun `advance can continue into another book entirely`() = runTest {
        // `queue_when_empty = continue`: the server picks the oldest unplayed chapter in the
        // library. The decision is the server's, which is why the app calls advance at all.
        val repository = repository(queue = true)
        server.enqueue(
            json(
                """
                {"status": "playing", "source": "continue",
                 "item": {"chapter_id": 99, "fiction_id": 7, "fiction_title": "Something Else",
                          "audio": {"url": "https://s/audio/else/99.mp3"}},
                 "items": []}
                """,
            ),
        )

        val advanced = repository.advanceQueue()

        assertEquals("continue", advanced?.source)
        assertEquals(7, advanced?.item?.fictionId)
    }

    @Test
    fun `an older server is never asked about a queue`() = runTest {
        val repository = repository(queue = false)

        assertNull(repository.queue())
        assertNull(repository.addToQueue(listOf(42)))
        assertNull(repository.removeFromQueue(listOf(11)))
        assertNull(repository.clearQueue())
        assertNull(repository.advanceQueue())
        assertNull(repository.reorderQueue(listOf(11, 12)))
        assertFalse(repository.setQueueWhenEmpty(QueueWhenEmptyContinue))

        server.takeRequest()
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `queueing nothing makes no request`() = runTest {
        val repository = repository(queue = true)

        assertNull(repository.addToQueue(emptyList()))
        assertNull(repository.removeFromQueue(emptyList()))
        assertNull(repository.reorderQueue(emptyList()))

        server.takeRequest()
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `an item with no audio still parses`() = runTest {
        // The MediaItem builder returns null for these rather than the parse failing.
        val repository = repository(queue = true)
        server.enqueue(json("""{"items": [{"id": 11, "chapter_id": 42, "audio": null}], "total": 1}"""))

        val item = repository.queue()?.items?.first()

        assertNull(item?.audio)
        assertEquals("Chapter", item?.resolvedTitle)
    }
}

/** The `queue` capability flag. */
class QueueCapabilityTest {

    @Test
    fun `queue is off at the baseline`() {
        assertFalse(ServerCapabilities.Baseline.queue)
    }

    @Test
    fun `only a literal true enables it`() {
        // The Up Next browse node is only offered when the server can back it; a loose reading
        // would put an empty dead end in the car.
        assertTrue(
            ServerCapabilities.from(
                CapabilitiesResponse(capabilities = mapOf("queue" to true)),
            ).queue,
        )
        assertFalse(
            ServerCapabilities.from(
                CapabilitiesResponse(capabilities = mapOf("queue" to 1.0)),
            ).queue,
        )
        assertFalse(ServerCapabilities.from(CapabilitiesResponse()).queue)
    }
}
