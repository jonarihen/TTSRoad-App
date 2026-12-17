package dk.perspektiva.ttsroad.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException

/**
 * `GET /api/me/wrapped` from the phone (#573): what is asked, and of which servers.
 *
 * The year is read in the listener's own zone, so "your biggest day" is the phone's midnight. The
 * request carries the zone's name and its current offset — the second for a server whose build
 * cannot read the name — and a server without the capability is never asked at all.
 */
class WrappedRepositoryTest {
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

    private suspend fun repository(wrapped: Boolean): TtsRoadRepository {
        val store = FakeSessionStore(SessionState()).also {
            it.saveLogin(
                server.url("/").toString(),
                LoginResponse(token = "secret", user = MobileUser(id = 1, username = "reader")),
            )
        }
        val repository = TtsRoadRepository(store)
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json").setBody(
                // listening_stats alongside, so a gate on the wrong flag would show up here.
                """{"api_version":1,"server":{"name":"TTSRoad","version":"1.12.0"},""" +
                    """"capabilities":{"wrapped":$wrapped,"listening_stats":true}}""",
            ),
        )
        repository.refreshCurrentCapabilities()
        server.takeRequest()
        return repository
    }

    private fun json(code: Int, body: String) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun `a year is asked for in the phone's zone, with the bearer token`() = runTest {
        val repository = repository(wrapped = true)
        server.enqueue(json(200, WrappedPayloads.Full).setHeader("Cache-Control", "private, no-store"))

        val recap = repository.wrapped(year = 2026, zone = WrappedZone("Europe/Copenhagen", 60))

        val request = server.takeRequest()
        val url = request.requestUrl!!
        assertEquals("GET", request.method)
        assertEquals("/api/me/wrapped", url.encodedPath)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
        assertEquals("2026", url.queryParameter("year"))
        assertEquals("Europe/Copenhagen", url.queryParameter("tz"))
        assertEquals("60", url.queryParameter("offset"))
        assertNotNull(recap)
        assertTrue(recap!!.hasData)
        assertEquals(14, wrappedCards(recap, "reader").size)
    }

    @Test
    fun `no year leaves the choice to the server, and a zone without a name still sends its offset`() = runTest {
        val repository = repository(wrapped = true)
        server.enqueue(json(200, WrappedPayloads.Empty))

        val recap = repository.wrapped(year = null, zone = WrappedZone(name = null, offsetMinutes = -150))

        val url = server.takeRequest().requestUrl!!
        // Absent rather than "null": the route reads a missing year as "the one worth showing".
        assertFalse(url.queryParameterNames.contains("year"))
        assertFalse(url.queryParameterNames.contains("tz"))
        assertEquals("-150", url.queryParameter("offset"))
        assertFalse(recap!!.hasData)
    }

    @Test
    fun `a server without wrapped is never asked`() = runTest {
        val repository = repository(wrapped = false)

        assertNull(repository.wrapped(year = 2026, zone = WrappedZone("UTC", 0)))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a refusal reaches the screen as an error to show`() = runTest {
        val repository = repository(wrapped = true)
        server.enqueue(json(422, """{"detail":"year must be between 2000 and 2100"}"""))

        val failure = runCatching { repository.wrapped(year = 2026, zone = WrappedZone("UTC", 0)) }.exceptionOrNull()

        assertTrue(failure is HttpException)
        assertEquals(422, (failure as HttpException).code())
    }
}
