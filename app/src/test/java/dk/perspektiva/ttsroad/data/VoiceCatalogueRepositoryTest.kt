package dk.perspektiva.ttsroad.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

private class FakeVoiceSessionStore(
    private var state: SessionState = SessionState(),
) : SessionStore {
    override suspend fun current(): SessionState = state

    override suspend fun saveLogin(baseUrl: String, response: LoginResponse) {
        state = SessionState(
            serverUrl = normalizeBaseUrl(baseUrl),
            token = response.token,
            username = response.user.username,
            isAdmin = response.user.isAdmin,
        )
    }

    override suspend fun clearToken() {
        state = state.copy(token = null)
    }
}

/** Capability gating and the exact authenticated request for `GET /api/mobile/voices`. */
class VoiceCatalogueRepositoryTest {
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

    private fun json(body: String) = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private suspend fun repository(
        voiceCatalogue: Boolean,
        playerPreferences: Boolean = false,
    ): TtsRoadRepository {
        val store = FakeVoiceSessionStore()
        store.saveLogin(
            server.url("/").toString(),
            LoginResponse(
                token = "t0ken",
                user = MobileUser(id = 1, username = "admin", isAdmin = true),
            ),
        )
        val repository = TtsRoadRepository(store)
        server.enqueue(
            json(
                """{"api_version":1,"capabilities":{"voice_catalogue":$voiceCatalogue,
                    "player_preferences":$playerPreferences}}""",
            ),
        )
        repository.refreshCurrentCapabilities()
        return repository
    }

    @Test
    fun `an advertised catalogue is fetched with the bearer token and decoded`() = runTest {
        val repository = repository(voiceCatalogue = true)
        server.enqueue(
            json(
                """{"api_version":1,"voices":[
                    {"name":"en-US-BrianNeural","locale":"en-US","gender":"Male"}
                ]}""",
            ),
        )

        val voices = repository.voices()

        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("/api/mobile/voices", request.path)
        assertEquals("Bearer t0ken", request.getHeader("Authorization"))
        assertEquals("en-US-BrianNeural", voices?.single()?.name)
    }

    @Test
    fun `a server without the capability is never probed for the route`() = runTest {
        val repository = repository(voiceCatalogue = false)

        assertNull(repository.voices())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `an empty published catalogue is distinct from no catalogue`() = runTest {
        val repository = repository(voiceCatalogue = true)
        server.enqueue(json("""{"api_version":1,"voices":[]}"""))

        assertEquals(emptyList<MobileVoice>(), repository.voices())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `the catalogue names the server's default voice and rate`() = runTest {
        // Server 1.6.1 on. The add-book form opens with nothing chosen, and until this it could
        // only call that state "server default" — which names nothing (#564).
        val repository = repository(voiceCatalogue = true)
        server.enqueue(
            json(
                """{"api_version":1,"voices":[
                    {"name":"en-GB-SoniaNeural","locale":"en-GB","gender":"Female"}
                ],"default_voice":"en-GB-SoniaNeural","default_rate":"+0%"}""",
            ),
        )

        val catalogue = repository.voiceCatalogue()

        assertEquals("en-GB-SoniaNeural", catalogue?.defaultVoice)
        assertEquals("+0%", catalogue?.defaultRate)
        assertEquals("en-GB-SoniaNeural", catalogue?.voices?.single()?.name)
    }

    @Test
    fun `an older server's catalogue simply has no default to name`() = runTest {
        val repository = repository(voiceCatalogue = true)
        server.enqueue(json("""{"api_version":1,"voices":[{"name":"en-US-BrianNeural"}]}"""))

        val catalogue = repository.voiceCatalogue()

        assertNull(catalogue?.defaultVoice)
        assertNull(catalogue?.defaultRate)
        assertEquals(1, catalogue?.voices?.size)
    }

    @Test
    fun `a blank default is no default`() = runTest {
        // An unset DEFAULT_VOICE would otherwise tag a row that does not exist and print an empty
        // name on the add form's button.
        val repository = repository(voiceCatalogue = true)
        server.enqueue(json("""{"api_version":1,"voices":[],"default_voice":"  ","default_rate":""}"""))

        val catalogue = repository.voiceCatalogue()

        assertNull(catalogue?.defaultVoice)
        assertNull(catalogue?.defaultRate)
    }

    @Test
    fun `starred voices are read from the account's preferences`() = runTest {
        val repository = repository(voiceCatalogue = true, playerPreferences = true)
        server.enqueue(
            json(
                """{"preferences":{"hide_played":true,
                    "voice_favourites":["en-GB-SoniaNeural","en-US-BrianNeural"]}}""",
            ),
        )

        val favourites = repository.voiceFavourites()

        server.takeRequest()
        val request = server.takeRequest()
        // The same blob the web picker reads: /api/me, not /api/mobile.
        assertEquals("/api/me/preferences", request.path)
        assertEquals("GET", request.method)
        assertEquals("Bearer t0ken", request.getHeader("Authorization"))
        assertEquals(listOf("en-GB-SoniaNeural", "en-US-BrianNeural"), favourites)
    }

    @Test
    fun `an account that has starred nothing is an empty list, not an unreadable one`() = runTest {
        // The difference is whether the picker draws stars at all.
        val repository = repository(voiceCatalogue = true, playerPreferences = true)
        server.enqueue(json("""{"preferences":{}}"""))

        assertEquals(emptyList<String>(), repository.voiceFavourites())
    }

    @Test
    fun `a server without account preferences is never asked for favourites`() = runTest {
        val repository = repository(voiceCatalogue = true, playerPreferences = false)

        assertNull(repository.voiceFavourites())
        assertNull(repository.setVoiceFavourites(listOf("en-GB-SoniaNeural")))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `starring writes only the favourites key and adopts what the server kept`() = runTest {
        val repository = repository(voiceCatalogue = true, playerPreferences = true)
        // The server canonicalises and de-duplicates; its echo is the list, not the request.
        server.enqueue(
            json("""{"preferences":{"hide_played":true,"voice_favourites":["en-GB-SoniaNeural"]}}"""),
        )

        val stored = repository.setVoiceFavourites(listOf("en-GB-SoniaNeural", "en-GB-SoniaNeural"))

        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("/api/me/preferences", request.path)
        assertEquals("PATCH", request.method)
        assertEquals(
            """{"voice_favourites":["en-GB-SoniaNeural","en-GB-SoniaNeural"]}""",
            request.body.readUtf8(),
        )
        assertEquals(listOf("en-GB-SoniaNeural"), stored)
    }

    @Test
    fun `un-starring the last voice stores an empty list`() = runTest {
        val repository = repository(voiceCatalogue = true, playerPreferences = true)
        server.enqueue(json("""{"preferences":{"voice_favourites":[]}}"""))

        val stored = repository.setVoiceFavourites(emptyList())

        server.takeRequest()
        assertEquals("""{"voice_favourites":[]}""", server.takeRequest().body.readUtf8())
        assertEquals(emptyList<String>(), stored)
    }

    @Test
    fun `a server that accepts the write and keeps nothing is reported as not saved`() = runTest {
        // One that holds account preferences but predates this key drops it and still answers 200.
        // Calling that a success would leave a star that is gone the next time the picker opens.
        val repository = repository(voiceCatalogue = true, playerPreferences = true)
        server.enqueue(json("""{"preferences":{"hide_played":true}}"""))

        assertNull(repository.setVoiceFavourites(listOf("en-GB-SoniaNeural")))
    }

    @Test
    fun `a failed write is not saved either`() = runTest {
        val repository = repository(voiceCatalogue = true, playerPreferences = true)
        server.enqueue(MockResponse().setResponseCode(500))

        assertNull(repository.setVoiceFavourites(listOf("en-GB-SoniaNeural")))
    }
}
