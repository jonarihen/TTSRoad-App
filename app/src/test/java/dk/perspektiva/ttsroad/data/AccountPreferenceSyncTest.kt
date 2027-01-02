package dk.perspektiva.ttsroad.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A setting changed while its PATCH could not go out must not be reverted by the next pull, which
 * would otherwise adopt the value the user had changed away from (#453).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccountPreferenceSyncTest {
    private lateinit var server: MockWebServer
    private lateinit var repository: TtsRoadRepository
    private lateinit var store: FakeSessionStore
    private lateinit var playback: PlaybackPreferences
    private lateinit var unsynced: UnsyncedPreferenceKeys
    private lateinit var sync: AccountPreferenceSync

    @Before
    fun setUp() = runBlocking {
        server = MockWebServer().apply { start() }
        val session = SessionState(serverUrl = server.url("/").toString(), token = "t0ken", username = "reader")
        store = FakeSessionStore(session)
        repository = TtsRoadRepository(store)
        server.enqueue(
            json(
                """{"api_version": 1, "server": {"name": "TTSRoad", "version": "1.5.0"},
                   "capabilities": {"player_preferences": true}, "limits": {}}""",
            ),
        )
        repository.refreshCurrentCapabilities()
        server.takeRequest()

        val context = RuntimeEnvironment.getApplication()
        playback = PlaybackPreferences(context)
        unsynced = UnsyncedPreferenceKeys(context)
        sync = AccountPreferenceSync(
            repository = repository,
            playbackPreferences = playback,
            readerPreferences = InMemoryReaderPreferences(),
            chapterListPreferences = ChapterListPreferences(context),
            unsynced = unsynced,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun json(body: String) = MockResponse().setBody(body).setHeader("Content-Type", "application/json")

    @Test
    fun `optional prefs errors do not escape startup and only 401 ends the session`() = runBlocking {
        repeat(2) {
            server.enqueue(json("""{"preferences":"unreadable"}"""))
            assertNull(sync.pull())
            assertTrue(store.current().isLoggedIn)
        }
        server.enqueue(MockResponse().setResponseCode(503))
        assertNull(sync.pull())
        assertTrue(store.current().isLoggedIn)
        server.enqueue(json("""{"preferences":{"auto_mark_played":false}}"""))
        assertEquals(false, sync.pull()?.autoMarkPlayed)
        server.enqueue(MockResponse().setResponseCode(401))
        assertNull(sync.pull())
        assertFalse(store.current().isLoggedIn)
        assertEquals(1, store.clearTokenCalls)
        assertTrue(repository.sessionEnd.value != null)
    }

    @Test
    fun `an offline change is delivered only to its owner even after other listeners use this phone`() = runBlocking {
        val session = store.current()
        server.enqueue(MockResponse().setResponseCode(503))
        sync.setAutoMarkPlayed(false)
        server.takeRequest()

        store.replace(session.copy(username = "second", token = "second-session"))
        server.enqueue(json("""{"preferences":{"auto_mark_played":true}}"""))
        server.enqueue(json("""{"preferences":{"auto_mark_played":true}}"""))
        assertEquals(true, sync.pull()?.autoMarkPlayed)
        assertTrue(playback.current().autoMarkPlayed)
        assertEquals("GET", server.takeRequest().method)
        assertEquals(3, server.requestCount)

        store.replace(session.copy(token = "renewed"))
        server.enqueue(json("""{"preferences":{"auto_mark_played":false}}"""))
        assertEquals(false, sync.pull()?.autoMarkPlayed)
        assertEquals("GET", server.takeRequest().method)
        val write = server.takeRequest()
        assertEquals("PATCH", write.method)
        assertEquals("Bearer renewed", write.getHeader("Authorization"))
        assertEquals("""{"auto_mark_played":false}""", write.body.readUtf8())
        assertFalse(playback.current().autoMarkPlayed)
    }

    private fun coldSync(fresh: TtsRoadRepository) = AccountPreferenceSync(
        repository = fresh,
        playbackPreferences = playback,
        readerPreferences = InMemoryReaderPreferences(),
        chapterListPreferences = ChapterListPreferences(RuntimeEnvironment.getApplication()),
        unsynced = unsynced,
    )

    @Test
    fun `a cold offline edit survives discovery and wins over the previous server setting`() = runBlocking {
        val fresh = TtsRoadRepository(store)
        val offline = coldSync(fresh)
        server.enqueue(MockResponse().setResponseCode(503))
        fresh.refreshCurrentCapabilities()
        server.takeRequest()
        assertFalse(fresh.currentCapabilitiesResolved.value)
        offline.setAutoMarkPlayed(false)
        val owner = requireNotNull(store.current().preferenceOwner())
        assertEquals(false, unsynced.current(owner)[AccountPreferenceKeys.AutoMarkPlayed])
        assertNull(offline.pull())
        assertEquals(2, server.requestCount)
        server.enqueue(json("""{"api_version":1,"capabilities":{"player_preferences":true},"limits":{}}"""))
        assertTrue(fresh.recoverDiscovery())
        server.takeRequest()
        server.enqueue(json("""{"preferences":{"auto_mark_played":true}}"""))
        server.enqueue(json("""{"preferences":{"auto_mark_played":false}}"""))
        assertEquals(false, offline.pull()?.autoMarkPlayed)
        assertEquals("GET", server.takeRequest().method)
        assertEquals("""{"auto_mark_played":false}""", server.takeRequest().body.readUtf8())
        assertTrue(unsynced.current(owner).isEmpty())
    }

    @Test
    fun `a provisional edit becomes phone only on a confirmed unsupported server`() = runBlocking {
        val fresh = TtsRoadRepository(store)
        val offline = coldSync(fresh)
        val owner = requireNotNull(store.current().preferenceOwner())
        offline.setAutoMarkPlayed(false)
        assertFalse(unsynced.current(owner).isEmpty())
        server.enqueue(MockResponse().setResponseCode(404))
        fresh.refreshCurrentCapabilities()
        assertNull(offline.pull())
        assertTrue(unsynced.current(owner).isEmpty())
        assertFalse(playback.current().autoMarkPlayed)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a verified instance id adopts earlier pending fields and speeds once`() = runBlocking {
        val first = store.current()
        val stronger = first.copy(serverInstanceId = "confirmed")
        val sessions = MutableStateFlow(first)
        val speeds = FictionSpeedPreferences(RuntimeEnvironment.getApplication(), sessions)
        speeds.setSpeed(5, 1.5f)
        speeds.setSpeed(7, 1.75f)
        server.enqueue(MockResponse().setResponseCode(503))
        sync.setAutoMarkPlayed(false)
        server.takeRequest()

        store.replace(stronger)
        sessions.value = stronger
        assertEquals(1.5f, speeds.overrides.first()[5])
        speeds.clearSpeed(5)
        sessions.value = stronger.copy(serverUrl = "https://alternate.invalid/")
        assertEquals(mapOf(7 to 1.75f), speeds.overrides.first())
        server.enqueue(json("""{"preferences":{"auto_mark_played":true}}"""))
        server.enqueue(json("""{"preferences":{"auto_mark_played":false}}"""))
        assertEquals(false, sync.pull()?.autoMarkPlayed)
        assertEquals("GET", server.takeRequest().method)
        assertEquals("""{"auto_mark_played":false}""", server.takeRequest().body.readUtf8())
        assertTrue(unsynced.current(requireNotNull(first.preferenceOwner())).isEmpty())
        assertTrue(unsynced.current(requireNotNull(stronger.preferenceOwner())).isEmpty())
        sessions.value = first.copy(serverInstanceId = "different")
        assertTrue(speeds.overrides.first().isEmpty())
    }

    @Test
    fun `an unsupported server leaves no pending account edits`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        repository.refreshCurrentCapabilities(forceRefresh = true)
        server.takeRequest()
        sync.setAutoMarkPlayed(false)
        assertFalse(playback.current().autoMarkPlayed)
        assertTrue(unsynced.current(requireNotNull(store.current().preferenceOwner())).isEmpty())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `book speed follows the signed in account not a numeric id or an old token`() = runBlocking {
        val first = store.current()
        val sessions = MutableStateFlow(first)
        val speeds = FictionSpeedPreferences(RuntimeEnvironment.getApplication(), sessions)
        speeds.setSpeed(5, 1.5f)
        assertEquals(1.5f, speeds.overrides.first()[5])
        sessions.value = first.copy(serverUrl = "https://second.invalid/")
        assertTrue(speeds.overrides.first().isEmpty())
        speeds.setSpeed(5, 2f)
        sessions.value = first.copy(username = "other", token = "other")
        assertTrue(speeds.overrides.first().isEmpty())
        sessions.value = first.copy(token = "new")
        assertEquals(1.5f, speeds.overrides.first()[5])
        speeds.clearSpeed(5)
        assertTrue(speeds.overrides.first().isEmpty())
        sessions.value = first.copy(serverUrl = "https://second.invalid/")
        assertEquals(2f, speeds.overrides.first()[5])
        sessions.value = first.copy(token = null)
        assertTrue(speeds.overrides.first().isEmpty())
    }

    @Test
    fun `a setting changed offline survives the next pull and is pushed then`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        sync.setAutoMarkPlayed(false)
        server.takeRequest()
        assertEquals(setOf(AccountPreferenceKeys.AutoMarkPlayed), unsynced.current(requireNotNull(repository.currentSession().preferenceOwner())).keys)

        server.enqueue(json("""{"preferences": {"auto_mark_played": true, "reader_theme": "sepia"}}"""))
        server.enqueue(json("""{"preferences": {"auto_mark_played": false, "reader_theme": "sepia"}}"""))
        val reconciled = sync.pull()

        assertEquals("GET", server.takeRequest().method)
        val push = server.takeRequest()
        assertEquals("PATCH", push.method)
        // Only the owed key: everything else on this phone may be the stale copy.
        assertEquals("""{"auto_mark_played":false}""", push.body.readUtf8())
        assertFalse(playback.current().autoMarkPlayed)
        assertEquals(false, reconciled?.autoMarkPlayed)
        // The keys the phone did not owe are still adopted.
        assertEquals(ReaderTheme.Paper, reconciled?.readerTheme)
        assertTrue(unsynced.current(requireNotNull(repository.currentSession().preferenceOwner())).keys.isEmpty())

        // Delivered, so the account is authoritative again.
        server.enqueue(json("""{"preferences": {"auto_mark_played": true}}"""))
        sync.pull()
        assertTrue(playback.current().autoMarkPlayed)
    }

    @Test
    fun `a pull that cannot deliver the owed key keeps it and the local value`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        sync.setAutoMarkPlayed(false)

        server.enqueue(json("""{"preferences": {"auto_mark_played": true}}"""))
        server.enqueue(MockResponse().setResponseCode(503))
        sync.pull()

        assertFalse(playback.current().autoMarkPlayed)
        assertEquals(setOf(AccountPreferenceKeys.AutoMarkPlayed), unsynced.current(requireNotNull(repository.currentSession().preferenceOwner())).keys)
    }
}
