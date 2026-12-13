package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.ByteArrayInputStream
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException

/**
 * "Remove repeated sections before narrating", from the phone (#571).
 *
 * The server downloads the whole book, takes out what every chapter repeats — a Patreon plug, a fan
 * fiction's disclaimer — and only then narrates. Two things can go wrong on this side, and both are
 * silent. The field can be sent to a server that does not know it, which ignores it: the switch
 * looks taken and the plug is narrated anyway. And a book that is being read can look stuck, every
 * chapter queued and nothing moving, unless the app says what it has been told.
 */
class ImportScanTest {
    private lateinit var server: MockWebServer
    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setBody(body).setHeader("Content-Type", "application/json")

    private suspend fun repository(importScan: Boolean): TtsRoadRepository {
        val store = FakeSessionStore(SessionState())
        store.saveLogin(
            server.url("/").toString(),
            LoginResponse(token = "t0ken", user = MobileUser(id = 1, username = "admin", isAdmin = true)),
        )
        val repository = TtsRoadRepository(store)
        val flag = if (importScan) ""","import_scan": true""" else ""
        server.enqueue(
            json(
                """{"api_version": 1, "server": {"name": "TTSRoad", "version": "1.6.4"},
                    "capabilities": {"fiction_management": true, "epub_upload": true$flag},
                    "limits": {}}""",
            ),
        )
        repository.refreshCurrentCapabilities()
        return repository
    }

    private val added = """{"api_version": 1, "status": "ok",
        "fiction": {"id": 7, "title": "Ashfall", "import_scan": "pending"}}"""

    private fun book() = PickedEpub.Ready("Ashfall.epub", 2048L) { ByteArrayInputStream(ByteArray(2048)) }

    // ── the capability ───────────────────────────────────────────────────────────────────────

    @Test
    fun `only a server that says so can be asked`() = runTest {
        assertTrue(repository(importScan = true).currentCapabilities.value.importScan)
        assertFalse(repository(importScan = false).currentCapabilities.value.importScan)
    }

    // ── asking for it ────────────────────────────────────────────────────────────────────────

    @Test
    fun `the switch puts the field on the wire`() = runTest {
        val repository = repository(importScan = true)
        server.enqueue(json(added, code = 201))

        val result = repository.addFiction("12345", AddFictionOptions(stripRepeatedSections = true))

        server.takeRequest()
        assertEquals(
            """{"fiction_url":"12345","enabled":true,"skip_announcements":true,""" +
                """"strip_repeated_sections":true}""",
            server.takeRequest().body.readUtf8(),
        )
        assertTrue((result as FictionAddResult.Added).fiction?.isReadingBeforeNarrating == true)
    }

    @Test
    fun `with the switch off the request is what it always was`() = runTest {
        val repository = repository(importScan = true)
        server.enqueue(json(added, code = 201))

        repository.addFiction("12345", AddFictionOptions())

        server.takeRequest()
        assertEquals(
            """{"fiction_url":"12345","enabled":true,"skip_announcements":true}""",
            server.takeRequest().body.readUtf8(),
        )
    }

    @Test
    fun `a remembered yes is not sent to a server that would ignore it`() = runTest {
        // The choice is remembered on the device, so it can outlive the server it was made on.
        val repository = repository(importScan = false)
        server.enqueue(json(added, code = 201))

        repository.addFiction("12345", AddFictionOptions(stripRepeatedSections = true))

        server.takeRequest()
        assertFalse(server.takeRequest().body.readUtf8().contains("strip_repeated_sections"))
    }

    @Test
    fun `an upload carries the same choice as a form field`() = runTest {
        val repository = repository(importScan = true)
        server.enqueue(json(added, code = 201))

        repository.uploadEpub(book(), stripRepeatedSections = true)

        server.takeRequest()
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("""name="file""""))
        assertTrue(body.contains("""name="strip_repeated_sections""""))
        // The part's own headers, a blank line, then the value FastAPI reads as a boolean.
        val value = body.substringAfter("""name="strip_repeated_sections"""").substringAfter("\r\n\r\n")
        assertTrue(value.startsWith("true\r\n"))
    }

    @Test
    fun `an upload without the choice, or to an older server, has no such part`() = runTest {
        val capable = repository(importScan = true)
        server.enqueue(json(added, code = 201))
        capable.uploadEpub(book())
        server.takeRequest()
        assertFalse(server.takeRequest().body.readUtf8().contains("strip_repeated_sections"))

        val older = repository(importScan = false)
        server.enqueue(json(added, code = 201))
        older.uploadEpub(book(), stripRepeatedSections = true)
        server.takeRequest()
        assertFalse(server.takeRequest().body.readUtf8().contains("strip_repeated_sections"))
    }

    // ── the fiction payload ──────────────────────────────────────────────────────────────────

    @Test
    fun `only pending means nothing is being narrated yet`() {
        val adapter = moshi.adapter(FictionSummary::class.java)
        fun reading(json: String) = adapter.fromJson(json)!!.isReadingBeforeNarrating

        assertTrue(reading("""{"id": 1, "import_scan": "pending"}"""))
        assertFalse(reading("""{"id": 1, "import_scan": "done"}"""))
        assertFalse(reading("""{"id": 1, "import_scan": null}"""))
        // An older server, and a state this build has never heard of: neither is a reason to tell
        // somebody to wait.
        assertFalse(reading("""{"id": 1}"""))
        assertFalse(reading("""{"id": 1, "import_scan": "reconsidering"}"""))
    }

    // ── progress ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun `progress is read from the fiction's own route`() = runTest {
        val repository = repository(importScan = true)
        server.enqueue(
            json("""{"api_version": 1, "fiction_id": 7, "state": "pending", "total": 412, "downloaded": 137}"""),
        )

        val progress = repository.importScanProgress(7)

        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("/api/mobile/fictions/7/import-scan", request.path)
        assertEquals("GET", request.method)
        assertEquals("Bearer t0ken", request.getHeader("Authorization"))
        assertEquals(ImportScanResponse(1, 7, "pending", 412, 137), progress)
        assertTrue(progress!!.isPending)
    }

    @Test
    fun `a server without the route is never asked`() = runTest {
        val repository = repository(importScan = false)

        assertNull(repository.importScanProgress(7))

        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a failed poll is no answer, not a finished scan`() = runTest {
        val repository = repository(importScan = true)
        server.enqueue(json("""{"detail": "Fiction not found"}""", code = 404))
        assertNull(repository.importScanProgress(7))

        server.enqueue(json("""{"detail": "boom"}""", code = 500))
        assertNull(repository.importScanProgress(7))

        // An answer about some other book is not an answer about this one.
        server.enqueue(json("""{"api_version": 1, "fiction_id": 8, "state": "done"}"""))
        assertNull(repository.importScanProgress(7))
    }

    @Test
    fun `an expired session ends the session, not the progress line`() = runTest {
        val repository = repository(importScan = true)
        server.enqueue(json("""{"detail": "Not authenticated"}""", code = 401))

        val failure = runCatching { repository.importScanProgress(7) }.exceptionOrNull()

        assertEquals(401, (failure as HttpException).code())
    }

    // ── what the book screen says ────────────────────────────────────────────────────────────

    @Test
    fun `the note follows the download`() {
        fun note(total: Int, downloaded: Int) =
            importScanNote(ImportScanResponse(state = "pending", total = total, downloaded = downloaded))

        // Before the first answer the screen still says why nothing is moving.
        assertTrue(importScanNote(null).startsWith("Reading the whole book before narrating"))
        assertTrue(note(0, 0).startsWith("Waiting for the chapter list."))
        assertTrue(note(412, 137).contains("137 of 412 chapters"))
        assertTrue(note(412, 412).startsWith("All 412 chapters downloaded."))
        // More downloaded than there are is a count taken mid-change; it is not "513 of 412".
        assertEquals(note(412, 412), note(412, 513))
        assertTrue(note(412, -3).contains("0 of 412 chapters"))
    }
}
