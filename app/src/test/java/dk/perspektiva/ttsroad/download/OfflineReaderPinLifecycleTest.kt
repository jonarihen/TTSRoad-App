package dk.perspektiva.ttsroad.download

import android.content.Intent
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.offline.ProgressiveDownloader
import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.DownloadPrefs
import dk.perspektiva.ttsroad.data.LoginResponse
import dk.perspektiva.ttsroad.data.ReadAlongFileStore
import dk.perspektiva.ttsroad.data.ServerCapabilities
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.SessionStore
import dk.perspektiva.ttsroad.data.TokenStore
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.readAlongOwnerOf
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineReaderPinLifecycleTest {
    private lateinit var server: MockWebServer
    private lateinit var directory: File
    private lateinit var repository: TtsRoadRepository
    private lateinit var disk: ReadAlongFileStore
    private var downloads: OfflineDownloads? = null
    private val release = CountDownLatch(1)
    private val results = mutableListOf<CompletableDeferred<Boolean>>()
    private val capabilities = MutableStateFlow(ServerCapabilities(readAlong = true))
    private val network = MutableStateFlow<Boolean?>(true)
    private val preferences = MutableStateFlow(DownloadPrefs())
    private val session = MutableStateFlow(SessionState())
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        server = MockWebServer().apply { start() }
        session.value = SessionState(server.url("/").toString(), "reader-token", "admin")
        capabilities.value = ServerCapabilities(readAlong = true, discoveryBaseUrl = session.value.serverUrl)
        directory = kotlin.io.path.createTempDirectory("offline-reader").toFile()
        disk = ReadAlongFileStore(directory)
        repository = TtsRoadRepository(sessionStore(), readAlongStore = disk)
    }

    @After
    fun tearDown() {
        release.countDown()
        downloads?.closeWithoutManagerForTest()
        server.shutdown()
        directory.deleteRecursively()
        Dispatchers.resetMain()
    }

    private fun sessionStore() = object : SessionStore {
        override suspend fun current() = session.value
        override suspend fun saveLogin(baseUrl: String, response: LoginResponse) = Unit
        override suspend fun clearToken() { session.value = session.value.copy(token = null) }
    }

    private fun createDownloads(
        ignoreCancellation: Boolean = false,
        forgetAllAudioHashes: () -> Unit = {},
        unpinReadAlong: (Int) -> Unit = repository::unpinReadAlong,
        replacementHash: (Int) -> String? = { null },
        sendRemoveAllDownloads: () -> Unit = {
            DownloadService.sendRemoveAllDownloads(context, TtsRoadDownloadService::class.java, false)
        },
    ): OfflineDownloads = OfflineDownloads(
        context = context,
        tokenStore = TokenStore(context),
        capabilities = capabilities,
        downloadPrefs = preferences,
        readerNetworkUnmetered = network,
        readerRecordingChanged = repository::readerRecordingChanged,
        pinReadAlong = { chapterId ->
            val result = CompletableDeferred<Boolean>()
            synchronized(results) { results += result }
            try {
                val held = if (ignoreCancellation) {
                    withContext(NonCancellable) { repository.pinReadAlong(chapterId) }
                } else {
                    repository.pinReadAlong(chapterId)
                }
                result.complete(held)
                held
            } catch (e: Exception) {
                result.completeExceptionally(e)
                throw e
            }
        },
        unpinReadAlong = unpinReadAlong,
        forgetAllAudioHashes = forgetAllAudioHashes,
        initializeManager = false,
        replacementHash = replacementHash,
        sendRemoveAllDownloads = sendRemoveAllDownloads,
        session = session,
    ).also { downloads = it }

    private fun chapter(hasTimings: Boolean? = true, id: Int = 10) = ChapterSummary(
        id = id,
        fictionId = 1,
        playable = true,
        hasTimings = hasTimings,
        audio = AudioInfo(url = server.url("/audio/$id.mp3").toString()),
    )

    private fun body(text: String = "Original text.", id: Int = 10, timed: Boolean = true) = """
        {"chapter":{"id":$id,"fiction_id":1,"has_timings":$timed,"audio_duration":60},
         "text":"$text","paragraphs":[[0,${text.length}]],"cues":${if (timed) "[[0,3,0.0]]" else "[]"}}
    """.trimIndent()

    private suspend fun result(index: Int = 0): Boolean = withTimeout(10_000) {
        while (synchronized(results) { results.size } <= index) delay(5)
        synchronized(results) { results[index] }.await()
    }

    private fun nextService(): Intent = requireNotNull(shadowOf(context).nextStartedService)

    private fun deferFirstResponse() {
        val requests = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (requests.getAndIncrement() == 0) {
                    check(release.await(10, SECONDS)) { "reader response was never released" }
                    return MockResponse().setBody(body()).setHeader("ETag", "\"old\"")
                }
                return MockResponse().setBody(body("New intent.")).setHeader("ETag", "\"new\"")
            }
        }
    }

    private fun awaitReaderRequest() {
        assertEquals("/api/mobile/chapters/10/readalong", server.takeRequest(10, SECONDS)?.path)
    }

    @Test
    fun `capable servers prefetch timed untimed and unknown chapters`() = runBlocking {
        val downloads = createDownloads()
        listOf(false, true, null).forEachIndexed { index, timing ->
            val id = 10 + index
            server.enqueue(MockResponse().setBody(body(id = id, timed = timing == true)))
            downloads.download(chapter(timing, id), server.url("/").toString())
            assertEquals("androidx.media3.exoplayer.downloadService.action.ADD_DOWNLOAD", nextService().action)
            assertTrue(result(index))
            assertEquals("/api/mobile/chapters/$id/readalong", server.takeRequest(10, SECONDS)?.path)
            assertTrue(ReadAlongFileStore(directory).isPinned(id))
        }
    }

    @Test
    fun `an untimed chapter downloaded before opening its reader reads offline after restart`() = runBlocking {
        val downloads = createDownloads()
        server.enqueue(MockResponse().setBody(body(timed = false)))
        downloads.download(chapter(false), server.url("/").toString())
        nextService()
        assertTrue(result())
        awaitReaderRequest()
        assertNull(repository.loadedReadAlong(10))
        downloads.closeWithoutManagerForTest()
        this@OfflineReaderPinLifecycleTest.downloads = null

        val restarted = TtsRoadRepository(sessionStore(), readAlongStore = ReadAlongFileStore(directory))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val document = restarted.readAlong(10)

        assertNotNull(document)
        assertEquals("Original text.", document!!.text)
        assertTrue(document.paragraphs.isNotEmpty())
        assertFalse(document.hasTimings)
        assertTrue(document.cues.isEmpty())
    }

    @Test
    fun `a server without readalong queues audio without a reader request`() {
        capabilities.value = ServerCapabilities.Baseline
        createDownloads().download(chapter(false), server.url("/").toString())

        assertNotNull(nextService())
        assertTrue(results.isEmpty())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `reader 404 and failure leave the audio request queued`() = runBlocking {
        val downloads = createDownloads()
        listOf(404, 500).forEachIndexed { index, code ->
            server.enqueue(MockResponse().setResponseCode(code))
            downloads.download(chapter(id = 10 + index), server.url("/").toString())
            assertEquals("androidx.media3.exoplayer.downloadService.action.ADD_DOWNLOAD", nextService().action)
            assertFalse(result(index))
            assertFalse(disk.isPinned(10 + index))
            assertNull(repository.sessionEnd.value)
            assertNull(shadowOf(context).nextStartedService)
        }
    }

    @Test
    fun `audio finishes successfully while reader prefetch fails`() = runBlocking {
        val audio = ByteArray(4096) { (it % 251).toByte() }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path == "/audio/10.mp3") {
                    MockResponse().setBody(Buffer().write(audio))
                } else {
                    MockResponse().setResponseCode(500)
                }
        }
        val downloads = createDownloads()
        downloads.download(chapter(), server.url("/").toString())
        val request = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
        val cache = SimpleCache(File(directory, "audio"), NoOpCacheEvictor(), StandaloneDatabaseProvider(context))
        try {
            val downloader = ProgressiveDownloader(
                request.toMediaItem(),
                CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory()),
            )
            withContext(Dispatchers.IO) { downloader.download(null) }

            assertFalse(result())
            assertEquals(audio.size.toLong(), cache.cacheSpace)
            assertTrue(cache.isCached(requireNotNull(request.customCacheKey), 0, audio.size.toLong()))
            assertFalse(disk.isPinned(10))
        } finally {
            cache.release()
        }
    }

    @Test
    fun `remove all releases a completed pin not yet published in the download index`() = runBlocking {
        server.enqueue(MockResponse().setBody(body()))
        val downloads = createDownloads()
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        assertTrue(result())
        assertTrue(downloads.downloads.value.isEmpty())

        downloads.removeAll()
        nextService()

        assertFalse(ReadAlongFileStore(directory).isPinned(10))
        assertNull(ReadAlongFileStore(directory).read(10))
    }

    @Test
    fun `a refused remove all retains pinned text and hashes until a successful retry`() = runBlocking {
        val hashes = AudioHashRecord(context).apply { merge(mapOf(10 to "audio-hash")) }
        var refuse = true
        var dispatches = 0
        val downloads = createDownloads(
            forgetAllAudioHashes = hashes::clear,
            sendRemoveAllDownloads = {
                dispatches++
                assertTrue(disk.isPinned(10))
                assertEquals(mapOf(10 to "audio-hash"), hashes.current())
                if (refuse) throw IllegalStateException("injected service dispatch failure")
                DownloadService.sendRemoveAllDownloads(context, TtsRoadDownloadService::class.java, false)
            },
        )
        server.enqueue(MockResponse().setBody(body()))
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        assertTrue(result())

        assertTrue(runCatching { downloads.removeAll() }.exceptionOrNull() is IllegalStateException)

        assertTrue(ReadAlongFileStore(directory).isPinned(10))
        assertEquals("Original text.", ReadAlongFileStore(directory).read(10)?.response?.text)
        assertEquals(mapOf(10 to "audio-hash"), AudioHashRecord(context).current())
        assertNull(shadowOf(context).nextStartedService)
        refuse = false
        downloads.removeAll()

        nextService()
        assertEquals(2, dispatches)
        assertFalse(ReadAlongFileStore(directory).isPinned(10))
        assertTrue(AudioHashRecord(context).current().isEmpty())
    }

    @Test
    fun `a refused remove all leaves the in flight pin active and retryable`() = runBlocking {
        deferFirstResponse()
        val hashes = AudioHashRecord(context).apply { merge(mapOf(10 to "audio-hash")) }
        var refuse = true
        val downloads = createDownloads(
            forgetAllAudioHashes = hashes::clear,
            sendRemoveAllDownloads = {
                if (refuse) throw IllegalStateException("injected service dispatch failure")
                DownloadService.sendRemoveAllDownloads(context, TtsRoadDownloadService::class.java, false)
            },
        )
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        awaitReaderRequest()

        assertTrue(runCatching { downloads.removeAll() }.exceptionOrNull() is IllegalStateException)
        release.countDown()

        assertTrue(result())
        assertTrue(ReadAlongFileStore(directory).isPinned(10))
        assertEquals(mapOf(10 to "audio-hash"), AudioHashRecord(context).current())
        assertNull(shadowOf(context).nextStartedService)
        refuse = false
        downloads.removeAll()

        nextService()
        assertFalse(ReadAlongFileStore(directory).isPinned(10))
        assertTrue(AudioHashRecord(context).current().isEmpty())
    }

    @Test
    fun `remove prevents a delayed successful pin from recreating the document`() = runBlocking {
        deferFirstResponse()
        val downloads = createDownloads(ignoreCancellation = true)
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        awaitReaderRequest()
        downloads.remove(10)
        nextService()
        release.countDown()

        assertFalse(result())
        assertFalse(ReadAlongFileStore(directory).isPinned(10))
        assertNull(ReadAlongFileStore(directory).read(10))
    }

    @Test
    fun `remove all invalidates a pin before its download reaches the index`() = runBlocking {
        deferFirstResponse()
        val downloads = createDownloads(ignoreCancellation = true)
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        awaitReaderRequest()
        assertTrue(downloads.downloads.value.isEmpty())
        downloads.removeAll()
        nextService()
        release.countDown()

        assertFalse(result())
        assertFalse(ReadAlongFileStore(directory).isPinned(10))
        assertNull(ReadAlongFileStore(directory).read(10))
    }

    @Test
    fun `remove and redownload retain the new pin when the old response completes last`() = runBlocking {
        deferFirstResponse()
        val downloads = createDownloads(ignoreCancellation = true)
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        awaitReaderRequest()
        downloads.remove(10)
        nextService()
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        assertTrue(result(1))
        release.countDown()

        assertFalse(result())
        val restarted = ReadAlongFileStore(directory)
        assertTrue(restarted.isPinned(10))
        assertEquals("New intent.", restarted.read(10)?.response?.text)
        assertEquals("\"new\"", restarted.read(10)?.etag)
    }

    @Test
    fun `switching server identity rejects the pending pin without adopting stale reader capabilities`() = runBlocking {
        deferFirstResponse()
        capabilities.value = capabilities.value.copy(serverBaseUrl = "https://canonical-a.example/")
        val downloads = createDownloads(ignoreCancellation = true)
        downloads.download(chapter(), session.value.serverUrl)
        val first = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
        awaitReaderRequest()
        val second = MockWebServer().apply { start() }
        try {
            session.value = SessionState(second.url("/").toString(), "other-token", "other")
            downloads.download(chapter(id = 11), session.value.serverUrl)
            val next = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
            assertEquals(DownloadCacheKeys.forUrl(first.uri.toString(), "canonical-a.example"), first.customCacheKey)
            assertEquals(
                DownloadCacheKeys.forUrl(next.uri.toString(), "address:${session.value.serverUrl}"),
                next.customCacheKey,
            )
            assertEquals(second.port, next.uri.port)
            assertEquals(1, synchronized(results) { results.size })
            release.countDown()

            assertFalse(result())
            assertFalse(ReadAlongFileStore(directory).isPinned(10))
            assertNull(ReadAlongFileStore(directory).read(10))
            assertEquals(0, second.requestCount)
        } finally {
            release.countDown()
            second.shutdown()
        }
    }

    @Test
    fun `a new server pin survives the old identity response then remove all prevents resurrection`() = runBlocking {
        deferFirstResponse()
        capabilities.value = capabilities.value.copy(serverBaseUrl = "https://canonical-a.example/")
        val downloads = createDownloads(ignoreCancellation = true)
        downloads.download(chapter(), session.value.serverUrl)
        val first = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
        awaitReaderRequest()
        val second = MockWebServer().apply { start() }
        try {
            session.value = SessionState(second.url("/").toString(), "other-token", "other")
            capabilities.value = ServerCapabilities(
                readAlong = true,
                discoveryBaseUrl = session.value.serverUrl,
                serverBaseUrl = "https://canonical-b.example/",
            )
            second.enqueue(MockResponse().setBody(body("New server text.", timed = false)))
            downloads.download(chapter(false), session.value.serverUrl)
            val next = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
            assertEquals(DownloadCacheKeys.forUrl(next.uri.toString(), "canonical-b.example"), next.customCacheKey)
            assertFalse(first.customCacheKey == next.customCacheKey)
            assertTrue(result(1))
            val request = requireNotNull(second.takeRequest(10, SECONDS))
            assertEquals("/api/mobile/chapters/10/readalong", request.path)
            assertEquals("Bearer other-token", request.getHeader("Authorization"))
            assertEquals(readAlongOwnerOf(session.value), disk.read(10)?.owner)
            release.countDown()

            assertFalse(result())
            assertEquals("New server text.", ReadAlongFileStore(directory).read(10)?.response?.text)
            downloads.removeAll()
            nextService()

            assertFalse(ReadAlongFileStore(directory).isPinned(10))
            assertNull(ReadAlongFileStore(directory).read(10))
        } finally {
            release.countDown()
            second.shutdown()
        }
    }

    @Test
    fun `remove cancels a cooperative prefetch without sending an audio retry`() = runBlocking {
        deferFirstResponse()
        val downloads = createDownloads()
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        awaitReaderRequest()
        downloads.remove(10)
        nextService()
        release.countDown()

        assertTrue(runCatching { result() }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertFalse(disk.isPinned(10))
        assertNull(shadowOf(context).nextStartedService)
    }

    @Test
    fun `replacing stale audio keeps the pinned reader document held throughout`() = runBlocking {
        val unpinned = mutableListOf<Int>()
        val downloads = createDownloads(
            unpinReadAlong = { id -> unpinned += id; repository.unpinReadAlong(id) },
            replacementHash = { "replacement-hash" },
        )
        server.enqueue(MockResponse().setBody(body()))
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        assertTrue(result())
        awaitReaderRequest()

        downloads.download(chapter(), server.url("/").toString(), replaceExisting = true)
        val replacement = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
        assertEquals("replacement-hash", decodeDownloadIds(replacement.data)?.replacementHash)
        withTimeout(5_000) { repository.readerRecordings.first { it[10]?.completed == false } }
        assertEquals("Original text.", repository.readAlong(10)?.text)
        assertEquals(1, synchronized(results) { results.size })

        assertTrue(unpinned.isEmpty())
        assertEquals(1, server.requestCount)
        val restarted = ReadAlongFileStore(directory)
        assertTrue(restarted.isPinned(10))
        assertEquals("Original text.", restarted.read(10)?.response?.text)
    }

    @Test
    fun `a replacement issued while the first pin is in flight pins only after completion`() = runBlocking {
        deferFirstResponse()
        val downloads = createDownloads(ignoreCancellation = true, replacementHash = { "replacement-hash" })
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        awaitReaderRequest()

        downloads.download(chapter(), server.url("/").toString(), replaceExisting = true)
        val replacement = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
        withTimeout(5_000) { repository.readerRecordings.first { it[10]?.completed == false } }
        assertEquals(1, server.requestCount)
        downloads.recordReplacement(completed(replacement))
        assertTrue(result(1))
        release.countDown()

        assertFalse(result())
        val restarted = ReadAlongFileStore(directory)
        assertTrue(restarted.isPinned(10))
        assertEquals("New intent.", restarted.read(10)?.response?.text)
    }

    private fun completed(request: DownloadRequest) =
        Download(request, Download.STATE_COMPLETED, 0, 0, 4_000L, 0, Download.FAILURE_REASON_NONE)

    @Test
    fun `wifi policy defers text and retries after a transient failure without repeating audio`() = runBlocking {
        network.value = false
        val downloads = createDownloads()
        downloads.download(chapter(), session.value.serverUrl)
        nextService()
        assertTrue(results.isEmpty())
        server.enqueue(MockResponse().setResponseCode(503))
        network.value = true
        assertFalse(result())
        network.value = null
        network.value = false
        assertEquals(1, synchronized(results) { results.size })
        server.enqueue(MockResponse().setBody(body("On Wi-Fi.")))
        network.value = true
        assertTrue(result(1))
        assertEquals("On Wi-Fi.", ReadAlongFileStore(directory).read(10)?.response?.text)
        assertNull(shadowOf(context).nextStartedService)
    }

    @Test
    fun `mobile data opt in starts waiting text but never resurrects a removed chapter`() = runBlocking {
        network.value = false
        val downloads = createDownloads()
        downloads.download(chapter(), session.value.serverUrl)
        downloads.download(chapter(id = 11), session.value.serverUrl)
        nextService()
        nextService()
        assertTrue(results.isEmpty())
        downloads.remove(11)
        nextService()
        server.enqueue(MockResponse().setBody(body()))
        preferences.value = DownloadPrefs(wifiOnly = false)
        assertTrue(result())
        assertEquals(1, synchronized(results) { results.size })
        assertNull(disk.read(11))
    }

    @Test
    fun `recording completion replaces pinned and memory cues before a cold offline opening`() = runBlocking {
        val downloads = createDownloads(replacementHash = { "new-audio" })
        server.enqueue(MockResponse().setBody(body("Old narrator.")))
        downloads.download(chapter(), session.value.serverUrl)
        nextService()
        assertTrue(result())
        assertEquals("Old narrator.", repository.localReadAlong(10, session.value)?.text)
        awaitReaderRequest()

        downloads.download(chapter(), session.value.serverUrl, replaceExisting = true)
        val replacement = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
        withTimeout(5_000) { repository.readerRecordings.first { it[10]?.completed == false } }
        assertEquals("Old narrator.", repository.readAlong(10)?.text)
        assertEquals(1, server.requestCount)
        server.enqueue(MockResponse().setBody(body("New narrator.")))
        downloads.recordReplacement(completed(replacement))
        assertTrue(result(1))
        val restarted = TtsRoadRepository(sessionStore(), readAlongStore = ReadAlongFileStore(directory))
        val fresh = requireNotNull(restarted.localReadAlong(10, session.value))
        assertEquals("New narrator.", fresh.text)
        assertTrue(fresh.hasTimings)
        assertEquals(fresh, repository.loadedReadAlong(10))
        assertEquals(fresh, repository.localReadAlong(10, session.value))
        assertEquals("new-audio", disk.read(10)?.recordingHash)
        assertTrue(disk.isPinned(10))
        downloads.recordReplacement(completed(replacement))
        assertEquals(2, server.requestCount)
    }

    private fun inState(request: DownloadRequest, state: Int) = Download(
        request, state, 0, 0, 4_000L, 0,
        if (state == Download.STATE_FAILED) Download.FAILURE_REASON_UNKNOWN else Download.FAILURE_REASON_NONE,
    )

    @Test
    fun `a replacement that started retires old timing even if it then fails and is queued again`() = runBlocking {
        for (state in listOf(Download.STATE_DOWNLOADING, Download.STATE_FAILED)) {
            val id = 20 + state
            val downloads = createDownloads(replacementHash = { "new-audio" })
            val first = synchronized(results) { results.size }
            server.enqueue(MockResponse().setBody(body("Old narrator.", id)))
            downloads.download(chapter(id = id), session.value.serverUrl)
            nextService()
            assertTrue(result(first))
            downloads.download(chapter(id = id), session.value.serverUrl, replaceExisting = true)
            val replacement = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
            withTimeout(5_000) { repository.readerRecordings.first { it[id]?.completed == false } }
            assertTrue(repository.readAlong(id)?.hasTimings == true)

            server.enqueue(MockResponse().setResponseCode(500))
            downloads.recordReplacement(inState(replacement, state))
            assertFalse(result(first + 1))
            assertFalse(requireNotNull(repository.localReadAlong(id, session.value)).hasTimings)

            // After a restart the row is queued again, but its old audio is still gone.
            val restarted = TtsRoadRepository(sessionStore(), readAlongStore = ReadAlongFileStore(directory))
            restarted.readerRecordingChanged(session.value, id, "new-audio", completed = false)
            assertTrue(requireNotNull(restarted.readerRecordings.value[id]).completed)
            server.enqueue(MockResponse().setBody(body("New narrator.", id)))
            assertEquals("New narrator.", restarted.readAlong(id)?.text)
            assertTrue(restarted.localReadAlong(id, session.value)?.hasTimings == true)
            downloads.closeWithoutManagerForTest()
        }
    }

    @Test
    fun `a queued replacement with no saved text shows the server text without its timing`() = runBlocking {
        repository.readerRecordingChanged(session.value, 10, "new-audio", completed = false)
        server.enqueue(MockResponse().setBody(body("New narrator.")))
        val shown = requireNotNull(repository.readAlong(10))
        assertEquals("New narrator.", shown.text)
        assertFalse(shown.hasTimings)
        assertNull(repository.loadedReadAlong(10))
        assertNull(disk.read(10))
    }

    @Test
    fun `a later successful retry tells an open reader that new text was saved`() = runBlocking {
        repository.readerRecordingChanged(session.value, 10, "new-audio", completed = true)
        val before = repository.readerRecordings.value[10]
        server.enqueue(MockResponse().setResponseCode(500))
        assertFalse(repository.pinReadAlong(10))
        assertEquals(before, repository.readerRecordings.value[10])
        server.enqueue(MockResponse().setBody(body("New narrator.")))
        assertTrue(repository.pinReadAlong(10))
        val after = repository.readerRecordings.value[10]
        assertFalse(before == after)
        // The index can replay the same completion without discarding the saved text.
        repository.readerRecordingChanged(session.value, 10, "new-audio", completed = true)
        assertEquals(after, repository.readerRecordings.value[10])
    }

    @Test
    fun `a newer server recording cannot replace the timing saved with downloaded audio`() = runBlocking {
        server.enqueue(MockResponse().setBody(body("Downloaded narrator.")).setHeader("ETag", "\"old\""))
        assertTrue(repository.pinReadAlong(10))
        server.enqueue(MockResponse().setBody(body("Newer narrator.")).setHeader("ETag", "\"new\""))
        val shown = requireNotNull(repository.readAlong(10))
        assertEquals("Downloaded narrator.", shown.text)
        assertTrue(shown.hasTimings)
        assertEquals("Downloaded narrator.", disk.read(10)?.response?.text)
        assertEquals("\"old\"", disk.read(10)?.etag)
    }

    @Test
    fun `a delayed completion cannot displace a newer pending recording`() = runBlocking {
        var hash = "earlier"
        val downloads = createDownloads(replacementHash = { hash })
        downloads.download(chapter(), session.value.serverUrl, replaceExisting = true)
        val earlier = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
        withTimeout(5_000) { repository.readerRecordings.first { it[10]?.hash == hash } }

        hash = "current"
        downloads.download(chapter(), session.value.serverUrl, replaceExisting = true)
        val current = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
        withTimeout(5_000) { repository.readerRecordings.first { it[10]?.hash == hash } }

        server.enqueue(MockResponse().setBody(body("Current text.")))
        downloads.recordReplacement(completed(earlier))
        assertEquals(hash, repository.readerRecordings.value[10]?.hash)
        assertFalse(requireNotNull(repository.readerRecordings.value[10]).completed)
        downloads.recordReplacement(completed(current))
        assertTrue(result())
        assertEquals("current", disk.read(10)?.recordingHash)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `failed transcript refresh retains text without stale timing across restart until wifi returns`() = runBlocking {
        val downloads = createDownloads(replacementHash = { "new-audio" })
        server.enqueue(MockResponse().setBody(body("Old narrator.")).setHeader("ETag", "\"old\""))
        downloads.download(chapter(), session.value.serverUrl)
        nextService()
        assertTrue(result())
        assertTrue(repository.localReadAlong(10, session.value)?.hasTimings == true)
        awaitReaderRequest()
        downloads.download(chapter(), session.value.serverUrl, replaceExisting = true)
        val replacement = requireNotNull(nextService().getParcelableExtra("download_request", DownloadRequest::class.java))
        server.enqueue(MockResponse().setResponseCode(500))
        downloads.recordReplacement(completed(replacement))
        assertFalse(result(1))
        assertNull(server.takeRequest(5, SECONDS)?.getHeader("If-None-Match"))
        val restarted = TtsRoadRepository(sessionStore(), readAlongStore = ReadAlongFileStore(directory))
        val offline = requireNotNull(restarted.localReadAlong(10, session.value))
        assertEquals("Old narrator.", offline.text)
        assertFalse(offline.hasTimings)
        assertEquals(offline, repository.loadedReadAlong(10))
        assertEquals(offline, repository.localReadAlong(10, session.value))
        assertTrue(disk.read(10)?.needsRefresh == true)
        network.value = false
        server.enqueue(MockResponse().setBody(body("New narrator.")))
        network.value = true
        assertTrue(result(2))
        assertEquals("New narrator.", repository.loadedReadAlong(10)?.text)
        assertTrue(repository.loadedReadAlong(10)?.hasTimings == true)
        assertTrue(disk.read(10)?.needsRefresh == false)
    }

    @Test
    fun `a replacement with no recorded hash neither queues audio nor touches the pin`() = runBlocking {
        val unpinned = mutableListOf<Int>()
        val downloads = createDownloads(unpinReadAlong = { id -> unpinned += id; repository.unpinReadAlong(id) })
        server.enqueue(MockResponse().setBody(body()))
        downloads.download(chapter(), server.url("/").toString())
        nextService()
        assertTrue(result())

        downloads.download(chapter(), server.url("/").toString(), replaceExisting = true)

        assertNull(shadowOf(context).nextStartedService)
        assertEquals(1, synchronized(results) { results.size })
        assertTrue(unpinned.isEmpty())
        assertTrue(ReadAlongFileStore(directory).isPinned(10))
    }
}
