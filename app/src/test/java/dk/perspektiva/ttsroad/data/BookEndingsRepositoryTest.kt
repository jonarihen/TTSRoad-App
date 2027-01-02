package dk.perspektiva.ttsroad.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException

/**
 * The routes behind Stop listening and the add form's warning, from the phone (#573).
 *
 * They have no capability flag — they arrived with server 1.8.0's Hunt — so the version is the
 * gate, and an older server is never asked. The known-book lookup is a courtesy before an add, so
 * everything but a dead session answers null rather than throwing; the memory lookup is not, so a
 * failure there is told apart from "no memory".
 */
class BookEndingsRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var store: FakeSessionStore

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun repository(version: String, fictionHunt: Boolean = true, endings: Boolean = false): TtsRoadRepository {
        store = FakeSessionStore(SessionState()).also {
            it.saveLogin(
                server.url("/").toString(),
                LoginResponse(token = "secret", user = MobileUser(id = 1, username = "reader")),
            )
        }
        val repository = TtsRoadRepository(store)
        server.enqueue(
            json(
                200,
                """{"api_version":1,"server":{"name":"TTSRoad","version":"$version"},""" +
                    """"capabilities":{"fiction_hunt":$fictionHunt,"follows":true,"library_endings":$endings}}""",
            ),
        )
        repository.refreshCurrentCapabilities()
        server.takeRequest()
        return repository
    }

    private fun json(code: Int, body: String) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun `only the new capability enables the two bounded shelves`() = runTest {
        assertNull(repository("1.15.0").libraryEndings())
        val repo = repository("1.15.1", endings = true)
        server.enqueue(json(200, """{"api_version":1,"totals":{"dnf":102,"never_again":1},
            "dnf":[{"memory_id":"one","fiction_id":5,"title":"Back later","note":"Pause","on_server":true}],
            "never_again":[{"memory_id":"two","fiction_id":null,"title":"Gone","on_server":false}]}"""))
        val shelves = requireNotNull(repo.libraryEndings())
        assertEquals("/api/mobile/library/endings", server.takeRequest().path)
        assertEquals("Pause", shelves.dnf.single().note)
        assertNull(shelves.neverAgain.single().fictionId)
        val result = shelves.withoutBook(BookEnding.Dnf, 5)
        assertTrue(result.dnf.isEmpty())
        assertEquals(101, result.totals["dnf"])
        assertEquals(shelves.neverAgain, result.neverAgain)
    }

    @Test
    fun `dnf posts the reason to the book's own route`() = runTest {
        val repository = repository("1.12.0")
        server.enqueue(json(200, BookEndingPayloads.DnfResponse))

        val response = repository.stopBook(3, endingChoice(BookEnding.Dnf, note = "The pacing died."))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/fictions/3/dnf", request.requestUrl!!.encodedPath)
        assertEquals("Bearer secret", request.getHeader("Authorization"))
        assertEquals(
            """{"note":"The pacing died.","stop_for_everyone":false,"remove_from_server":false,"resume_downloads":false}""",
            request.body.readUtf8(),
        )
        assertEquals(FictionEndingResponse(status = "dnf", fictionId = 3, following = false, enabled = true), response)
    }

    @Test
    fun `never again goes to its own route, with the delete switch when an admin chose it`() = runTest {
        val repository = repository("1.8.0")
        server.enqueue(json(200, """{"status":"never_again","fiction_id":2,"following":false,"removed":true}"""))

        val choice = endingChoice(BookEnding.NeverAgain, note = "", removeFromServer = true, canRemoveFromServer = true)
        val response = repository.stopBook(2, choice)

        val request = server.takeRequest()
        assertEquals("/api/fictions/2/never-again", request.requestUrl!!.encodedPath)
        assertEquals(
            """{"stop_for_everyone":false,"remove_from_server":true,"resume_downloads":false}""",
            request.body.readUtf8(),
        )
        assertTrue(response!!.removed)
    }

    @Test
    fun `picking a book back up can resume its downloads`() = runTest {
        val repository = repository("1.12.0")
        server.enqueue(json(200, BookEndingPayloads.PickUpResponse))

        val response = repository.pickUpBook(3, resumeDownloads = true)

        val request = server.takeRequest()
        assertEquals("/api/fictions/3/pick-up", request.requestUrl!!.encodedPath)
        assertEquals(
            """{"stop_for_everyone":false,"remove_from_server":false,"resume_downloads":true}""",
            request.body.readUtf8(),
        )
        assertEquals(true, response?.following)
    }

    @Test
    fun `a different signed in account cannot use the previous follow or pickup action`() = runTest {
        val repository = repository("1.12.0")
        val owner = store.current()
        store.replace(owner.copy(token = "another"))
        val before = server.requestCount
        assertTrue(runCatching { repository.pickUpBook(3, owner = owner) }.exceptionOrNull() is IllegalStateException)
        for (wanted in listOf(true, false)) {
            assertTrue(runCatching { repository.setFollowing(3, wanted, owner) }.exceptionOrNull() is IllegalStateException)
        }
        assertEquals(before, server.requestCount)
    }

    @Test
    fun `a mismatched book or an unconfirmed pickup cannot be presented as a successful shelf change`() = runTest {
        val repository = repository("1.12.0")
        val owner = store.current()
        for (response in listOf(
            """{"fiction_id":5,"following":true}""",
            """{"fiction_id":3,"following":false}""",
            """{"fiction_id":3,"following":true,"removed":true}""",
        )) {
            server.enqueue(json(200, response))
            val failure = runCatching { repository.pickUpBook(3, owner = owner) }.exceptionOrNull()
            assertTrue(failure?.message.orEmpty().contains("did not confirm"))
        }
        server.enqueue(json(200, """{"fiction_id":5,"following":true}"""))
        val failure = runCatching { repository.setFollowing(3, true, owner) }.exceptionOrNull()
        assertTrue(failure?.message.orEmpty().contains("did not confirm"))
    }

    @Test
    fun `the server's refusal reaches the sheet`() = runTest {
        val repository = repository("1.12.0")
        server.enqueue(json(422, """{"detail":"This book's chapters are not downloaded from a source, so there is nothing to stop."}"""))

        val failure = runCatching {
            repository.stopBook(3, endingChoice(BookEnding.Dnf, note = "", stopForEveryone = true, canStopForEveryone = true))
        }.exceptionOrNull()

        assertEquals(422, (failure as HttpException).code())
    }

    @Test
    fun `a server older than 1_8 is never asked`() = runTest {
        val repository = repository("1.7.9")

        assertNull(repository.stopBook(3, endingChoice(BookEnding.Dnf, note = "")))
        assertNull(repository.pickUpBook(3))
        assertNull(repository.huntMemory(3))
        assertNull(repository.knownBook("https://www.royalroad.com/fiction/63759"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a book's memory is read, and json null is no memory`() = runTest {
        val repository = repository("1.12.0")
        server.enqueue(json(200, BookEndingPayloads.MemoryDnf))
        server.enqueue(json(200, "null"))

        val memory = repository.huntMemory(3)
        assertEquals("/api/me/hunt/fiction/3", server.takeRequest().requestUrl!!.encodedPath)
        assertEquals(BookEnding.Dnf, memory?.feedback?.ending)

        assertNull(repository.huntMemory(4))
    }

    @Test
    fun `a memory that could not be read is an error, not an absent memory`() = runTest {
        val repository = repository("1.12.0")
        server.enqueue(json(500, """{"detail":"boom"}"""))

        val failure = runCatching { repository.huntMemory(3) }.exceptionOrNull()

        assertEquals(500, (failure as HttpException).code())
    }

    @Test
    fun `a known book is looked up by the address as typed, trimmed`() = runTest {
        val repository = repository("1.12.0")
        server.enqueue(json(200, BookEndingPayloads.KnownDnf).setHeader("Cache-Control", "private, no-store"))

        val known = repository.knownBook("  https://www.royalroad.com/fiction/63759/super-supportive?x=1&y=2 ")

        val url = server.takeRequest().requestUrl!!
        assertEquals("/api/me/hunt/known", url.encodedPath)
        assertEquals("https://www.royalroad.com/fiction/63759/super-supportive?x=1&y=2", url.queryParameter("url"))
        assertEquals("dnf", known?.ending)
        assertEquals("The pacing died.", known?.notes?.stopped)
    }

    @Test
    fun `nothing known, a failed lookup and an unaskable address all answer null`() = runTest {
        val repository = repository("1.12.0")
        server.enqueue(json(200, "null"))
        server.enqueue(json(500, """{"detail":"boom"}"""))
        server.enqueue(json(200, "not json"))

        assertNull(repository.knownBook("https://www.royalroad.com/fiction/99999"))
        assertNull(repository.knownBook("12345"))
        assertNull(repository.knownBook("12345"))
        // Never sent: blank, and longer than the route's 2048-character limit.
        assertNull(repository.knownBook("   "))
        assertNull(repository.knownBook("https://example.com/" + "x".repeat(MaxKnownBookUrlLength)))
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `a dead session still ends the session, even from the add form's lookup`() = runTest {
        val repository = repository("1.12.0")
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"detail":{"message":"Unknown token.","reason":"invalid_token"}}"""),
        )

        val failure = runCatching { repository.knownBook("12345") }.exceptionOrNull()

        assertEquals(401, (failure as HttpException).code())
        assertNull(store.current().token)
    }
}
