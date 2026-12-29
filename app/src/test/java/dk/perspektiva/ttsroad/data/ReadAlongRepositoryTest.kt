package dk.perspektiva.ttsroad.data

import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException

/** In-memory [SessionStore] for the read-along calls; named apart from the other fakes in this package. */
private class FakeReaderSessionStore(private var state: SessionState) : SessionStore {
    var clearTokenCalls = 0
        private set

    override suspend fun current(): SessionState = state

    override suspend fun saveLogin(baseUrl: String, response: LoginResponse) {
        state = SessionState(
            serverUrl = normalizeBaseUrl(baseUrl),
            token = response.token,
            username = response.user.username,
        )
    }

    override suspend fun clearToken() {
        clearTokenCalls++
        state = state.copy(token = null)
    }

    /** Sign a different account in, the way a fresh login would. */
    fun adopt(next: SessionState) {
        state = next
    }
}

/** A [ReadAlongStore] that keeps entries in a map, standing in for the on-disk one. */
private class FakeReadAlongStore(
    private val entries: MutableMap<Int, CachedReadAlong> = mutableMapOf(),
) : ReadAlongStore {
    var writes = 0
        private set

    override fun read(chapterId: Int): CachedReadAlong? = entries[chapterId]

    override fun write(chapterId: Int, entry: CachedReadAlong) {
        writes++
        entries[chapterId] = entry
    }

    override fun clear() {
        entries.clear()
        pinned.clear()
    }

    /**
     * Pinned ids, kept separately from [entries] the way the file store keeps them under a prefix
     * eviction cannot see. The fake need not model eviction — [ReadAlongFileStoreTest] does that —
     * only the distinction the repository asks it about.
     */
    private val pinned = mutableSetOf<Int>()

    var pins = 0
        private set

    override fun pin(chapterId: Int, entry: CachedReadAlong): Boolean {
        pins++
        pinned += chapterId
        entries[chapterId] = entry
        return true
    }

    override fun unpin(chapterId: Int) {
        pinned -= chapterId
        entries -= chapterId
    }

    override fun isPinned(chapterId: Int): Boolean = chapterId in pinned

    var touches = 0
        private set

    override fun touch(chapterId: Int) {
        touches++
    }

    override fun remove(chapterId: Int) {
        pinned -= chapterId
        entries -= chapterId
    }

    override fun holds(chapterId: Int): Boolean = chapterId in entries

    /** Drop the file behind the repository's back, the way browse-cache eviction does. */
    fun evict(chapterId: Int) {
        entries -= chapterId
    }

    fun seed(chapterId: Int, entry: CachedReadAlong) {
        entries[chapterId] = entry
    }

    val size: Int get() = entries.size
}

private const val ChapterBody = """
{
  "api_version": 1,
  "chapter": {"id":10,"fiction_id":1,"title":"Chapter 1","chapter_number":1,
              "audio_duration":1420.5,"has_timings":true,"timing_version":1},
  "text": "The knight rode north.\n\nSnow fell on the pass.",
  "paragraphs": [[0,22],[24,45]],
  "cues": [[0,3,0.0],[4,10,0.42],[11,15,0.98]]
}
"""

private const val RevisedBody = """
{
  "api_version": 1,
  "chapter": {"id":10,"fiction_id":1,"title":"Chapter 1","audio_duration":1500.0,"has_timings":true},
  "text": "The knight rode south.",
  "paragraphs": [[0,22]],
  "cues": [[0,3,0.0],[4,10,0.50]]
}
"""

/**
 * The read-along fetch: conditional requests, the 304 path, and the outcomes that are not errors.
 *
 * Chapter text never changes after conversion, so the ETag should hold approximately forever — which
 * makes the 304 path the *normal* one for any chapter re-opened, not an edge case.
 */
class ReadAlongRepositoryTest {
    private lateinit var server: MockWebServer

    @Before
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stop() {
        runCatching { server.shutdown() }
    }

    private fun sessionState() =
        SessionState(serverUrl = server.url("/").toString(), token = "session-token", username = "admin")

    private fun store() = FakeReaderSessionStore(sessionState())

    private fun owner() = readAlongOwnerOf(sessionState())

    private fun repository(
        sessionStore: SessionStore = store(),
        readAlongStore: ReadAlongStore = FakeReadAlongStore(),
    ) = TtsRoadRepository(sessionStore, readAlongStore = readAlongStore)

    @Test
    fun `a cold offline reader opens only verified pinned text for this login`() = runTest {
        val disk = FakeReadAlongStore()
        val login = store()
        val reader = repository(login, disk)
        disk.seed(10, cachedEntry(owner = owner()))
        assertFalse(reader.offlineReaderAvailable(10))
        disk.pin(10, cachedEntry(owner = owner()))
        assertTrue(reader.offlineReaderAvailable(10))
        assertFalse(reader.offlineReaderAvailable(11))
        login.adopt(sessionState().copy(username = "someone-else", token = "new"))
        assertFalse(reader.offlineReaderAvailable(10))
        login.adopt(sessionState())
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(reader.readAlong(10))
        assertFalse(reader.offlineReaderAvailable(10))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `an authoritative no from discovery hides even a previously pinned chapter`() = runTest {
        val disk = FakeReadAlongStore()
        disk.pin(10, cachedEntry(owner = owner()))
        val reader = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody("""{"api_version":1,"capabilities":{"readalong":false}}"""))
        reader.refreshCurrentCapabilities()
        assertTrue(reader.currentCapabilitiesResolved.value)
        assertFalse(reader.offlineReaderAvailable(10))
    }

    @Test
    fun `a read-along document is fetched and parsed`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))

        val document = repository.readAlong(chapterId = 10)

        assertNotNull(document)
        assertEquals(10, document!!.chapterId)
        assertEquals(3, document.cues.size)
        assertTrue(document.hasTimings)
        assertEquals("/api/mobile/chapters/10/readalong", server.takeRequest().path)
    }

    @Test
    fun `the request goes to the signed-in host with the session token`() = runTest {
        // Never built from a server-supplied base URL: that is the mistake that made every cover
        // render as a black tile in 0.7.0, and it would 404 the reader the same way.
        val repository = repository()
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))

        repository.readAlong(chapterId = 10)

        val request = server.takeRequest()
        assertEquals("Bearer session-token", request.getHeader("Authorization"))
        assertEquals(server.hostName, request.requestUrl!!.host)
        assertEquals(server.port, request.requestUrl!!.port)
    }

    @Test
    fun `the first fetch stores the ETag and the next one revalidates with it`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        repository.readAlong(chapterId = 10)

        server.enqueue(MockResponse().setResponseCode(304))
        repository.readAlong(chapterId = 10)

        assertNull(server.takeRequest().getHeader("If-None-Match"))
        assertEquals("\"abc\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun `a 304 reuses the cached document without re-parsing it`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        val first = repository.readAlong(chapterId = 10)

        server.enqueue(MockResponse().setResponseCode(304))
        val second = repository.readAlong(chapterId = 10)

        assertSame("a 304 must hand back the very same document, not an equal copy", first, second)
    }

    @Test
    fun `a changed ETag replaces the cached document`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        val first = repository.readAlong(chapterId = 10)

        server.enqueue(MockResponse().setBody(RevisedBody).setHeader("ETag", "\"def\""))
        val second = repository.readAlong(chapterId = 10)

        assertEquals("The knight rode north.\n\nSnow fell on the pass.", first!!.text)
        assertEquals("The knight rode south.", second!!.text)

        // And the new ETag, not the old one, is what the next request revalidates with.
        server.enqueue(MockResponse().setResponseCode(304))
        repository.readAlong(chapterId = 10)
        server.takeRequest()
        server.takeRequest()
        assertEquals("\"def\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun `a mismatched 200 cannot populate memory or disk or become an offline fallback`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"wrong\""))

        assertNotNull(runCatching { repository.readAlong(chapterId = 11) }.exceptionOrNull())
        assertNull(repository.loadedReadAlong(chapterId = 11))
        assertNull(disk.read(11))

        server.enqueue(MockResponse().setResponseCode(503))
        assertNotNull(runCatching { repository.readAlong(chapterId = 11) }.exceptionOrNull())
        assertNull(disk.read(11))
        server.takeRequest()
        assertNull(server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun `a mismatched 200 preserves a valid cached fallback and ETag`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"good\""))
        val valid = repository.readAlong(chapterId = 10)

        server.enqueue(MockResponse().setBody(bodyFor(11)).setHeader("ETag", "\"wrong\""))
        assertSame(valid, repository.readAlong(chapterId = 10))
        assertSame(valid, repository.loadedReadAlong(chapterId = 10))
        assertEquals("\"good\"", disk.read(10)?.etag)

        server.enqueue(MockResponse().setResponseCode(304))
        assertSame(valid, repository.readAlong(chapterId = 10))
        server.takeRequest()
        server.takeRequest()
        assertEquals("\"good\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun `a mismatched disk entry cannot be restored or used to revalidate`() = runTest {
        val disk = FakeReadAlongStore()
        disk.seed(chapterId = 11, entry = cachedEntry(owner = owner()))
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setResponseCode(503))

        assertNotNull(runCatching { repository.readAlong(chapterId = 11) }.exceptionOrNull())
        assertNull(repository.loadedReadAlong(chapterId = 11))
        assertNull(disk.read(11))
        assertNull(server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun `a mismatched pinned entry is not promoted or served offline`() = runTest {
        val disk = FakeReadAlongStore()
        disk.pin(chapterId = 11, entry = cachedEntry(owner = owner()))
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setResponseCode(404))

        assertFalse(repository.pinReadAlong(chapterId = 11))
        assertFalse(disk.isPinned(chapterId = 11))
        assertNull(disk.read(11))
        assertEquals("/api/mobile/chapters/11/readalong", server.takeRequest().path)
    }

    @Test
    fun `a mismatched prefetch response never pins a document`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody))

        assertFalse(repository.pinReadAlong(chapterId = 11))
        assertFalse(disk.isPinned(chapterId = 11))
        assertNull(disk.read(11))
    }

    @Test
    fun `a 404 means this chapter has no read-along, which is not an error`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setResponseCode(404))

        val document = repository.readAlong(chapterId = 10)

        assertNull(document)
        assertNull("a missing read-along must not look like an expired session", repository.sessionEnd.value)
    }

    @Test
    fun `a 401 still expires the session`() = runTest {
        val sessionStore = store()
        val repository = repository(sessionStore)
        server.enqueue(MockResponse().setResponseCode(401))

        val thrown = runCatching { repository.readAlong(chapterId = 10) }.exceptionOrNull()

        assertTrue(thrown is HttpException)
        assertEquals(401, (thrown as HttpException).code())
        assertEquals(1, sessionStore.clearTokenCalls)
        assertNotNull(repository.sessionEnd.value)
    }

    @Test
    fun `a server error surfaces when there is nothing cached to fall back to`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setResponseCode(500))

        val thrown = runCatching { repository.readAlong(chapterId = 10) }.exceptionOrNull()

        assertTrue("the reader has nothing to show, so it must say so", thrown != null)
    }

    @Test
    fun `a chapter read once still reads with no network`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        val online = repository.readAlong(chapterId = 10)

        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val offline = repository.readAlong(chapterId = 10)

        assertSame(online, offline)
    }

    @Test
    fun `a server error falls back to the cached document rather than blanking the reader`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        val online = repository.readAlong(chapterId = 10)

        server.enqueue(MockResponse().setResponseCode(503))
        assertSame(online, repository.readAlong(chapterId = 10))
    }

    @Test
    fun `a fetched document is persisted for the next launch`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))

        repository.readAlong(chapterId = 10)

        assertEquals(1, disk.writes)
        assertEquals("\"abc\"", disk.read(10)!!.etag)
    }

    @Test
    fun `a document persisted by a previous launch is read back and revalidated`() = runTest {
        val disk = FakeReadAlongStore()
        val seeded = TtsRoadRepository(store(), readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        seeded.readAlong(chapterId = 10)

        // A fresh repository, as after a process restart: nothing in memory, everything on disk.
        val restarted = TtsRoadRepository(store(), readAlongStore = disk)
        server.enqueue(MockResponse().setResponseCode(304))
        val document = restarted.readAlong(chapterId = 10)

        assertNotNull(document)
        assertEquals(3, document!!.cues.size)
        server.takeRequest()
        assertEquals("\"abc\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun `a persisted document reads offline with no request possible at all`() = runTest {
        val disk = FakeReadAlongStore()
        val seeded = TtsRoadRepository(store(), readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        seeded.readAlong(chapterId = 10)

        val restarted = TtsRoadRepository(store(), readAlongStore = disk)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val document = restarted.readAlong(chapterId = 10)

        assertNotNull("a chapter already read must not need the network again", document)
        assertEquals("The knight rode north.\n\nSnow fell on the pass.", document!!.text)
    }

    @Test
    fun `different chapters are cached separately, each with its own ETag`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        val ten = repository.readAlong(chapterId = 10)
        server.enqueue(MockResponse().setBody(bodyFor(11)).setHeader("ETag", "\"xyz\""))
        val eleven = repository.readAlong(chapterId = 11)

        assertEquals("The knight rode north.\n\nSnow fell on the pass.", ten!!.text)
        assertEquals("Chapter 11.", eleven!!.text)

        // Revalidating chapter 11 must present chapter 11's tag, not the one cached for chapter 10.
        server.enqueue(MockResponse().setResponseCode(304))
        assertSame(eleven, repository.readAlong(chapterId = 11))

        server.takeRequest()
        assertEquals("/api/mobile/chapters/11/readalong", server.takeRequest().path)
        val revalidation = server.takeRequest()
        assertEquals("/api/mobile/chapters/11/readalong", revalidation.path)
        assertEquals("\"xyz\"", revalidation.getHeader("If-None-Match"))
    }

    @Test
    fun `memory holds only the most recently used documents, and an evicted one reloads from disk`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        val chapters = (1..ReadAlongMemoryLimit + 1).toList()
        for (chapterId in chapters) {
            server.enqueue(MockResponse().setBody(bodyFor(chapterId)).setHeader("ETag", "\"e$chapterId\""))
            repository.readAlong(chapterId)
        }

        assertNull("the least recently used document is evicted from memory", repository.loadedReadAlong(chapters.first()))
        chapters.drop(1).forEach { assertNotNull(repository.loadedReadAlong(it)) }

        // Still on disk, so reopening it revalidates against the stored ETag rather than refetching.
        repeat(chapters.size) { server.takeRequest() }
        server.enqueue(MockResponse().setResponseCode(304))
        val reopened = repository.readAlong(chapters.first())

        assertEquals("Chapter ${chapters.first()}.", reopened!!.text)
        assertEquals("\"e${chapters.first()}\"", server.takeRequest().getHeader("If-None-Match"))
        assertNotNull(repository.loadedReadAlong(chapters.first()))
    }

    @Test
    fun `reading a document keeps it in memory ahead of ones read since`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setBody(bodyFor(1)).setHeader("ETag", "\"e1\""))
        repository.readAlong(1)
        for (chapterId in 2..ReadAlongMemoryLimit + 1) {
            // Touch chapter 1 between each new one, as the reader returning to it would.
            assertNotNull(repository.loadedReadAlong(1))
            server.enqueue(MockResponse().setBody(bodyFor(chapterId)).setHeader("ETag", "\"e$chapterId\""))
            repository.readAlong(chapterId)
        }

        assertNotNull(repository.loadedReadAlong(1))
        assertNull(repository.loadedReadAlong(2))
    }

    @Test
    fun `signing out drops every cached chapter, on disk and in memory`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        repository.readAlong(chapterId = 10)
        assertEquals(1, disk.size)

        server.enqueue(MockResponse().setBody("""{"status":"ok","revoked":true}"""))
        repository.logout()

        assertEquals("the next account must not read the previous one's chapters", 0, disk.size)
    }

    @Test
    fun `a chapter cached under a previous ETag is not served after signing out`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        repository.readAlong(chapterId = 10)
        server.enqueue(MockResponse().setBody("""{"status":"ok","revoked":true}"""))
        repository.logout()

        // Signed out, there is no session to authorise with, so the call cannot silently succeed
        // from a stale cache.
        val thrown = runCatching { repository.readAlong(chapterId = 10) }.exceptionOrNull()
        assertNotNull(thrown)
    }

    @Test
    fun `pinning fetches the document and holds it`() = runTest {
        val store = FakeReadAlongStore()
        val repository = repository(readAlongStore = store)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))

        assertTrue(repository.pinReadAlong(chapterId = 10))

        assertTrue(store.isPinned(chapterId = 10))
        assertEquals(1, store.pins)
        assertEquals("/api/mobile/chapters/10/readalong", server.takeRequest().path)
    }

    @Test
    fun `pinning promotes a document already on disk without spending a request`() = runTest {
        // A chapter read online and then downloaded should cost nothing extra. MockWebServer has
        // nothing enqueued, so a request here would fail the test rather than pass it quietly.
        val store = FakeReadAlongStore()
        val repository = repository(readAlongStore = store)
        store.seed(chapterId = 10, entry = cachedEntry(owner = owner()))

        assertTrue(repository.pinReadAlong(chapterId = 10))

        assertTrue(store.isPinned(chapterId = 10))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `pinning an already pinned chapter is free`() = runTest {
        val store = FakeReadAlongStore()
        val repository = repository(readAlongStore = store)
        store.pin(chapterId = 10, entry = cachedEntry(owner = owner()))

        assertTrue(repository.pinReadAlong(chapterId = 10))

        assertEquals(0, server.requestCount)
        // Not re-written: the pin it already had is the pin it keeps.
        assertEquals(1, store.pins)
    }

    @Test
    fun `a chapter with no read-along pins nothing and does not fail`() = runTest {
        // Plenty of chapters were converted before timings existed. Downloading one must not look
        // like an error, and must not leave a phantom pin behind.
        val store = FakeReadAlongStore()
        val repository = repository(readAlongStore = store)
        server.enqueue(MockResponse().setResponseCode(404))

        assertFalse(repository.pinReadAlong(chapterId = 10))

        assertFalse(store.isPinned(chapterId = 10))
    }

    @Test
    fun `a failed prefetch is swallowed rather than failing the download behind it`() = runTest {
        val store = FakeReadAlongStore()
        val repository = repository(readAlongStore = store)
        server.enqueue(MockResponse().setResponseCode(500))

        assertFalse(repository.pinReadAlong(chapterId = 10))

        assertFalse(store.isPinned(chapterId = 10))
    }

    @Test
    fun `a successful fetch cannot claim an unwritable pin is held`() = runTest {
        val folder = kotlin.io.path.createTempDirectory("reader-pin").toFile()
        try {
            val blocked = File(folder, "blocked").apply { writeText("not a directory") }
            val disk = ReadAlongFileStore(blocked)
            server.enqueue(MockResponse().setBody(ChapterBody))

            assertFalse(repository(readAlongStore = disk).pinReadAlong(chapterId = 10))
            assertFalse(disk.isPinned(chapterId = 10))
            assertNull(ReadAlongFileStore(blocked).read(chapterId = 10))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun `a successful fetch with failed directory sync reports false and can be retried`() = runTest {
        val folder = kotlin.io.path.createTempDirectory("reader-pin").toFile()
        try {
            var syncs = 0
            val disk = ReadAlongFileStore(folder, syncDirectory = {
                syncs++
                throw IOException("injected directory sync failure")
            })
            val repository = repository(readAlongStore = disk)
            repeat(2) {
                server.enqueue(MockResponse().setBody(ChapterBody))

                assertFalse(repository.pinReadAlong(chapterId = 10))
                assertFalse(ReadAlongFileStore(folder).isPinned(chapterId = 10))
                assertNull(ReadAlongFileStore(folder).read(chapterId = 10))
            }

            assertEquals(4, syncs)
            assertEquals(2, server.requestCount)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun `a failed promotion reports false and keeps the readable browse copy`() = runTest {
        val folder = kotlin.io.path.createTempDirectory("reader-pin").toFile()
        try {
            val entry = cachedEntry(owner = owner())
            ReadAlongFileStore(folder).write(chapterId = 10, entry = entry)
            val disk = ReadAlongFileStore(folder, replaceFile = { _, _ -> throw IOException("injected rename failure") })

            assertFalse(repository(readAlongStore = disk).pinReadAlong(chapterId = 10))
            assertFalse(disk.isPinned(chapterId = 10))
            assertEquals(entry, ReadAlongFileStore(folder).read(chapterId = 10))
            assertEquals(0, server.requestCount)
        } finally {
            folder.deleteRecursively()
        }
    }

    private suspend fun withDeferredPin(block: suspend (TtsRoadRepository, FakeReadAlongStore, FakeReaderSessionStore, () -> Unit) -> Unit) {
        val requested = CountDownLatch(1)
        val release = CountDownLatch(1)
        val requests = java.util.concurrent.atomic.AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (requests.getAndIncrement() == 0) {
                    requested.countDown()
                    check(release.await(10, SECONDS)) { "pin response was never released" }
                    return MockResponse().setBody(ChapterBody).setHeader("ETag", "\"old\"")
                }
                return MockResponse().setBody(RevisedBody).setHeader("ETag", "\"new\"")
            }
        }
        val disk = FakeReadAlongStore()
        val session = store()
        val repository = repository(sessionStore = session, readAlongStore = disk)
        try {
            block(repository, disk, session) {
                assertTrue("reader request must reach the barrier", requested.await(10, SECONDS))
                release.countDown()
            }
        } finally {
            release.countDown()
        }
    }

    @Test
    fun `an unpin discards a successful response still in flight`() = runTest {
        withDeferredPin { repository, disk, _, release ->
            val pending = async(Dispatchers.IO) { repository.pinReadAlong(chapterId = 10) }
            assertNotNull(withContext(Dispatchers.IO) { server.takeRequest(10, SECONDS) })
            repository.unpinReadAlong(chapterId = 10)
            release()

            assertFalse(pending.await())
            assertFalse(disk.isPinned(chapterId = 10))
            assertNull(disk.read(10))
        }
    }

    @Test
    fun `an obsolete completion cannot overwrite a newer pin after unpinning`() = runTest {
        withDeferredPin { repository, disk, _, release ->
            val pending = async(Dispatchers.IO) { repository.pinReadAlong(chapterId = 10) }
            assertNotNull(withContext(Dispatchers.IO) { server.takeRequest(10, SECONDS) })
            repository.unpinReadAlong(chapterId = 10)
            assertTrue(repository.pinReadAlong(chapterId = 10))
            release()

            assertFalse(pending.await())
            assertTrue(disk.isPinned(chapterId = 10))
            assertEquals("The knight rode south.", disk.read(10)?.response?.text)
            assertEquals("\"new\"", disk.read(10)?.etag)
        }
    }

    @Test
    fun `a pin completing after sign-out and the same session returning is rejected`() = runTest {
        withDeferredPin { repository, disk, session, release ->
            val pending = async(Dispatchers.IO) { repository.pinReadAlong(chapterId = 10) }
            assertNotNull(withContext(Dispatchers.IO) { server.takeRequest(10, SECONDS) })
            val previous = session.current()
            repository.endSession(SessionEnd(reason = SessionEndReason.Expired, message = "Expired"))
            session.adopt(previous)
            release()

            assertFalse(pending.await())
            assertFalse(disk.isPinned(chapterId = 10))
            assertNull(disk.read(10))
        }
    }

    @Test
    fun `a pin completing under a different account is rejected`() = runTest {
        withDeferredPin { repository, disk, session, release ->
            val pending = async(Dispatchers.IO) { repository.pinReadAlong(chapterId = 10) }
            assertNotNull(withContext(Dispatchers.IO) { server.takeRequest(10, SECONDS) })
            session.adopt(sessionState().copy(token = "other-token", username = "other"))
            release()

            assertFalse(pending.await())
            assertFalse(disk.isPinned(chapterId = 10))
            assertNull(disk.read(10))
        }
    }

    @Test
    fun `a revoked token still expires the session, but the prefetch does not throw`() = runTest {
        // Two halves, and they are easy to conflate. The swallow stops the exception reaching the
        // download that triggered this — a prefetch must never fail that. It does not, and should
        // not, stop the expiry: authorized() clears the token before rethrowing, the token really
        // is invalid, and every other call is about to fail too.
        val sessionStore = store()
        val repository = repository(sessionStore = sessionStore, readAlongStore = FakeReadAlongStore())
        server.enqueue(MockResponse().setResponseCode(401))

        assertFalse(repository.pinReadAlong(chapterId = 10))

        assertEquals(1, sessionStore.clearTokenCalls)
    }

    @Test
    fun `unpinning releases the held document`() = runTest {
        val store = FakeReadAlongStore()
        val repository = repository(readAlongStore = store)
        store.pin(chapterId = 10, entry = cachedEntry())

        repository.unpinReadAlong(chapterId = 10)

        assertFalse(store.isPinned(chapterId = 10))
    }

    /**
     * The lookup the mispronunciation capture uses (#125), and the one thing it must never do.
     *
     * That press runs on the main thread of a possibly locked phone and files with or without a
     * word, so a fetch here would trade the whole point of the action for an optional field.
     */
    @Test
    fun `the loaded document is whatever is already in memory, and nothing else`() = runTest {
        val repository = repository()

        assertNull(
            "nothing may be fetched to answer this",
            repository.loadedReadAlong(chapterId = 10),
        )

        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        repository.readAlong(chapterId = 10)

        val loaded = repository.loadedReadAlong(chapterId = 10)
        assertNotNull(loaded)
        assertTrue(loaded!!.hasTimings)
        // Enqueued nothing for the second call: MockWebServer would have blocked had it asked.
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a document only on disk is not counted as loaded`() = runTest {
        // The on-disk store holds pinned downloads and chapters read in an earlier session. Parsing
        // one back is tens of milliseconds of main thread, which is not a price an optional field
        // gets to charge — the reader's own `readAlong` is where that cost belongs.
        val disk = FakeReadAlongStore()
        disk.seed(chapterId = 10, entry = cachedEntry())

        assertNull(repository(readAlongStore = disk).loadedReadAlong(chapterId = 10))
    }

    /**
     * The transitions a cache keyed on the chapter id alone survives — and must not.
     *
     * Each one is a completion racing a session change, so they are driven through the real
     * suspension points rather than by calling the accessors in sequence.
     */
    @Test
    fun `a fetch that completes after sign-out publishes nothing to the next account`() = runTest {
        val sessionStore = store()
        val disk = FakeReadAlongStore()
        val repository = repository(sessionStore = sessionStore, readAlongStore = disk)
        // Held open so the sign-out lands while the response is still in flight.
        server.enqueue(
            MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\"").setBodyDelay(200, MILLISECONDS),
        )

        val inFlight = launch(Dispatchers.IO) { runCatching { repository.readAlong(chapterId = 10) } }
        withContext(Dispatchers.IO) { server.takeRequest() }
        repository.endSession(SessionEnd(reason = SessionEndReason.Expired, message = "This device session expired. Sign in again."))
        inFlight.join()

        assertEquals("the completion must not repopulate the store", 0, disk.size)
        assertNull(repository.loadedReadAlong(chapterId = 10))

        // The next account asks for the same chapter id, and must be told nothing is held.
        sessionStore.adopt(
            SessionState(serverUrl = server.url("/").toString(), token = "other-token", username = "other"),
        )
        assertNull(repository.loadedReadAlong(chapterId = 10))
    }

    @Test
    fun `the offline fallback never answers a different account with the previous one's chapter`() = runTest {
        val sessionStore = store()
        val repository = repository(sessionStore = sessionStore, readAlongStore = FakeReadAlongStore())
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        assertNotNull(repository.readAlong(chapterId = 10))

        // A different account on the same server: chapter 10 exists for both, and only the id was
        // ever part of the key.
        sessionStore.adopt(
            SessionState(serverUrl = server.url("/").toString(), token = "other-token", username = "other"),
        )
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val thrown = runCatching { repository.readAlong(chapterId = 10) }.exceptionOrNull()

        assertNotNull("the fallback must refuse rather than serve the previous reader", thrown)
        assertNull(repository.loadedReadAlong(chapterId = 10))
    }

    @Test
    fun `a document pinned for one account is not promoted for the next`() = runTest {
        val sessionStore = store()
        val disk = FakeReadAlongStore()
        val repository = repository(sessionStore = sessionStore, readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        assertTrue(repository.pinReadAlong(chapterId = 10))

        sessionStore.adopt(
            SessionState(serverUrl = server.url("/").toString(), token = "other-token", username = "other"),
        )
        // Nothing enqueued: a promotion of the held copy would be a hit, and any fetch would block.
        server.enqueue(MockResponse().setResponseCode(404))

        assertFalse(repository.pinReadAlong(chapterId = 10))
    }

    @Test
    fun `concurrent readers racing a sign-out leave nothing behind`() = runTest {
        val sessionStore = store()
        val disk = FakeReadAlongStore()
        val repository = repository(sessionStore = sessionStore, readAlongStore = disk)
        repeat(4) {
            server.enqueue(
                MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\"").setBodyDelay(150, MILLISECONDS),
            )
        }

        val readers = (0 until 4).map { index ->
            launch(Dispatchers.IO) { runCatching { repository.readAlong(chapterId = 10 + index) } }
        }
        withContext(Dispatchers.IO) { repeat(4) { server.takeRequest() } }
        repository.endSession(SessionEnd(reason = SessionEndReason.Expired, message = "This device session expired. Sign in again."))
        readers.forEach { it.join() }

        assertEquals("no in-flight completion may survive the sign-out", 0, disk.size)
        repeat(4) { assertNull(repository.loadedReadAlong(chapterId = 10 + it)) }
    }

    @Test
    fun `signing out drops what the capture could quote`() = runTest {
        val repository = repository()
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        repository.readAlong(chapterId = 10)

        server.enqueue(MockResponse().setBody("""{"status":"ok","revoked":true}"""))
        repository.logout()

        assertNull(repository.loadedReadAlong(chapterId = 10))
    }
    @Test
    fun `a 304 refreshes disk recency without rewriting the document`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        repository.readAlong(chapterId = 10)

        server.enqueue(MockResponse().setResponseCode(304))
        repository.readAlong(chapterId = 10)

        assertEquals(1, disk.writes)
        assertEquals(1, disk.touches)
    }

    @Test
    fun `a chapter reopened with a 304 outlives one that was not`() = runTest {
        val folder = kotlin.io.path.createTempDirectory("readalong").toFile()
        try {
            var now = 1_000_000L
            val disk = ReadAlongFileStore(folder, maxEntries = 2, clock = { now })
            val repository = repository(readAlongStore = disk)

            server.enqueue(MockResponse().setBody(bodyFor(1)).setHeader("ETag", "\"a\""))
            repository.readAlong(chapterId = 1)
            now += 10_000
            server.enqueue(MockResponse().setBody(bodyFor(2)).setHeader("ETag", "\"b\""))
            repository.readAlong(chapterId = 2)
            now += 10_000
            server.enqueue(MockResponse().setResponseCode(304))
            repository.readAlong(chapterId = 1)
            now += 10_000
            server.enqueue(MockResponse().setBody(bodyFor(3)).setHeader("ETag", "\"c\""))
            repository.readAlong(chapterId = 3)

            assertNull("B was least recently used and must be the one evicted", disk.read(2))

            val restarted = repository(readAlongStore = disk)
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
            val reopened = restarted.readAlong(chapterId = 1)
            assertNotNull("A was reopened most recently and must still read offline", reopened)
            assertEquals(1, reopened!!.chapterId)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun `a 404 retires the held document so a later outage cannot restore it`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        assertNotNull(repository.readAlong(chapterId = 10))

        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(repository.readAlong(chapterId = 10))
        assertNull(disk.read(10))
        assertNull(repository.loadedReadAlong(chapterId = 10))

        server.enqueue(MockResponse().setResponseCode(503))
        val afterOutage = runCatching { repository.readAlong(chapterId = 10) }
        assertTrue("a retired document must not come back", afterOutage.isFailure || afterOutage.getOrNull() == null)
        server.takeRequest()
        server.takeRequest()
        assertNull("nothing left to revalidate", server.takeRequest().getHeader("If-None-Match"))

        val restarted = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val afterRestart = runCatching { restarted.readAlong(chapterId = 10) }
        assertTrue(afterRestart.isFailure || afterRestart.getOrNull() == null)
    }

    @Test
    fun `a 404 retires a pinned copy too`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        assertTrue(repository.pinReadAlong(chapterId = 10))

        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(repository.readAlong(chapterId = 10))

        assertFalse(disk.isPinned(10))
        assertNull(disk.read(10))
    }

    @Test
    fun `a chapter evicted from disk but still in memory is refetched and persisted again`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        repository.readAlong(chapterId = 10)
        disk.evict(10)

        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        assertNotNull(repository.readAlong(chapterId = 10))

        server.takeRequest()
        assertNull("a 304 could not restore the file, so ask for the body", server.takeRequest().getHeader("If-None-Match"))
        assertNotNull(disk.read(10))
    }

    @Test
    fun `a transient failure without a 404 still falls back after restart`() = runTest {
        val disk = FakeReadAlongStore()
        val repository = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setBody(ChapterBody).setHeader("ETag", "\"abc\""))
        val online = repository.readAlong(chapterId = 10)

        server.enqueue(MockResponse().setResponseCode(503))
        assertSame(online, repository.readAlong(chapterId = 10))

        val restarted = repository(readAlongStore = disk)
        server.enqueue(MockResponse().setResponseCode(503))
        assertNotNull(restarted.readAlong(chapterId = 10))
    }
}

private fun bodyFor(chapterId: Int) = """
{
  "api_version": 1,
  "chapter": {"id":$chapterId,"fiction_id":1,"title":"Chapter $chapterId","audio_duration":60.0,"has_timings":true},
  "text": "Chapter $chapterId.",
  "paragraphs": [[0,10]],
  "cues": [[0,3,0.0]]
}
"""

private fun cachedEntry(etag: String? = "\"abc\"", owner: String? = null): CachedReadAlong = CachedReadAlong(
    etag = etag,
    owner = owner,
    response = ReadAlongResponse(
        chapter = ReadAlongChapter(id = 10, fictionId = 1, title = "Chapter 1", audioDuration = 60.0),
        text = "The knight rode north.",
        paragraphs = listOf(listOf(0.0, 22.0)),
        cues = listOf(listOf(0.0, 3.0, 0.0)),
    ),
)
