package dk.perspektiva.ttsroad.data

import dk.perspektiva.ttsroad.core.ServerProblemMessage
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
 * `GET /api/me/hunt/report` from the phone (#566): which options reach the server, and what the
 * repository makes of each kind of answer.
 */
class HuntReportRepositoryTest {
    private lateinit var server: MockWebServer

    private val report =
        """{"schema":"ttsroad-fiction-hunt","version":1,"generated_at":"2026-12-12T10:00:00Z",""" +
            """"profile":{"brief":null},"fictions":[],"exclusions":[]}"""

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun loggedInStore() = FakeSessionStore(SessionState()).also { store ->
        store.saveLogin(
            server.url("/").toString(),
            LoginResponse(token = "secret", user = MobileUser(id = 1, username = "reader")),
        )
    }

    private suspend fun repository(enabled: Boolean, store: FakeSessionStore? = null): TtsRoadRepository {
        val repository = TtsRoadRepository(store ?: loggedInStore())
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json").setBody(
                // hunt_activity alongside, so a gate on the wrong flag would show up here.
                """{"capabilities":{"fiction_hunt":$enabled,"hunt_activity":true}}""",
            ),
        )
        repository.refreshCurrentCapabilities()
        server.takeRequest()
        return repository
    }

    private fun json(code: Int, body: String) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun `the default request is the web picker's, with the bearer token`() = runTest {
        val repository = repository(enabled = true)
        server.enqueue(json(200, report).setHeader("Cache-Control", "private, no-store"))

        val result = repository.huntReport() as HuntReportResult.Ready

        val request = server.takeRequest()
        val url = request.requestUrl!!
        assertEquals("/api/me/hunt/report", url.encodedPath)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
        assertEquals("true", url.queryParameter("include_notes"))
        assertEquals("true", url.queryParameter("include_timestamps"))
        assertEquals("false", url.queryParameter("detailed"))
        assertEquals("30", url.queryParameter("window_days"))
        // The account-binding header is the web editor's guard and optional for everyone else.
        assertNull(request.getHeader("X-TTSRoad-Hunt-Account"))
        assertTrue(result.json.startsWith("{\n  \"schema\": \"ttsroad-fiction-hunt\",\n  \"version\": 1,"))
    }

    @Test
    fun `leaving things out is sent as the server's include flags, and all time omits the window`() = runTest {
        val repository = repository(enabled = true)
        server.enqueue(json(200, report))

        repository.huntReport(
            HuntReportOptions(
                window = HuntReportWindow.AllTime,
                excludeNotes = true,
                excludeTimestamps = true,
                detailed = true,
            ),
        )

        val url = server.takeRequest().requestUrl!!
        assertEquals("false", url.queryParameter("include_notes"))
        assertEquals("false", url.queryParameter("include_timestamps"))
        assertEquals("true", url.queryParameter("detailed"))
        // Absent, not "null" and not 0: the route only accepts 30, 90 or nothing.
        assertFalse(url.queryParameterNames.contains("window_days"))
    }

    @Test
    fun `ninety days is sent as ninety`() = runTest {
        val repository = repository(enabled = true)
        server.enqueue(json(200, report))

        repository.huntReport(HuntReportOptions(window = HuntReportWindow.Last90Days))

        assertEquals("90", server.takeRequest().requestUrl!!.queryParameter("window_days"))
    }

    @Test
    fun `a server without fiction hunt is never asked`() = runTest {
        val repository = repository(enabled = false)

        assertEquals(HuntReportResult.Unsupported, repository.huntReport())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a refusal carries the server's own detail`() = runTest {
        val repository = repository(enabled = true)
        server.enqueue(json(422, """{"detail":"window_days must be 30, 90, or absent"}"""))

        assertEquals(
            HuntReportResult.Refused("window_days must be 30, 90, or absent"),
            repository.huntReport(),
        )
    }

    @Test
    fun `a refusal with no detail is worded by status`() = runTest {
        val repository = repository(enabled = true)
        server.enqueue(MockResponse().setResponseCode(502).setBody("Bad Gateway"))

        assertEquals(HuntReportResult.Refused(ServerProblemMessage), repository.huntReport())
    }

    @Test
    fun `a 200 that is not a report is refused rather than saved`() = runTest {
        val repository = repository(enabled = true)
        // What a login wall or a misconfigured proxy in front of the server answers with.
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/html").setBody("<html><body>Sign in</body></html>"),
        )

        assertEquals(HuntReportResult.Refused(NotAHuntReportMessage), repository.huntReport())
    }

    @Test
    fun `a 401 ends the session as it would on any other call`() = runTest {
        val store = loggedInStore()
        val repository = repository(enabled = true, store = store)
        server.enqueue(
            json(401, """{"detail":{"message":"This device session expired. Sign in again.","reason":"token_expired"}}"""),
        )

        val thrown = runCatching { repository.huntReport() }.exceptionOrNull()

        assertEquals(401, (thrown as HttpException).code())
        assertEquals(1, store.clearTokenCalls)
        assertNull(store.current().token)
        assertEquals(SessionEndReason.Expired, repository.sessionEnd.value?.reason)
    }
}
