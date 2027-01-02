package dk.perspektiva.ttsroad

import android.app.NotificationManager
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dk.perspektiva.ttsroad.data.FakeSessionStore
import dk.perspektiva.ttsroad.data.ServerCapabilities
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class NewChaptersGatingTest {
    @get:Rule val compose = createComposeRule()
    private val supported = ServerCapabilities(notifications = true, follows = true)

    @Test
    fun `ordinary composition recreation and fresh launch preserve live system notice until actual transition`() {
        val context = RuntimeEnvironment.getApplication()
        val notifier = NewChapterNotifier(context)
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        val session = SessionState(serverUrl = "https://ttsroad.example.com/", token = "token")
        val repository = TtsRoadRepository(FakeSessionStore(session))
        var mounted by mutableStateOf(true)
        var loadedSession by mutableStateOf<SessionState?>(null)
        var resolved by mutableStateOf(false)
        var capabilities by mutableStateOf(supported)
        var lifetime by mutableStateOf(ChapterNotificationLifetime())
        notifier.notifyReady("Still unread", "Ready", null)
        compose.setContent {
            if (mounted) rememberNewChapters(repository, loadedSession, capabilities, { session }, resolved, lifetime)
        }
        compose.waitForIdle()
        assertEquals(1, manager.allNotifications.size)
        compose.runOnIdle { loadedSession = session }
        compose.waitForIdle()
        assertEquals(1, manager.allNotifications.size)
        compose.runOnIdle { mounted = false }
        compose.waitForIdle()
        compose.runOnIdle { mounted = true }
        compose.waitForIdle()
        assertEquals(1, manager.allNotifications.size)
        compose.runOnIdle { mounted = false }
        compose.waitForIdle()
        compose.runOnIdle { lifetime = ChapterNotificationLifetime(); mounted = true }
        compose.waitForIdle()
        assertEquals(1, manager.allNotifications.size)
        compose.runOnIdle { resolved = true; capabilities = ServerCapabilities.Baseline }
        compose.waitForIdle()
        assertEquals(1, manager.allNotifications.size)
        compose.runOnIdle { loadedSession = session.copy(token = null) }
        compose.waitForIdle()
        assertEquals(0, manager.allNotifications.size)
    }

    @Test
    fun `initial signed out session clears surviving notice before login and never carries old account data`() {
        val context = RuntimeEnvironment.getApplication()
        val notifier = NewChapterNotifier(context)
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        val repository = TtsRoadRepository(FakeSessionStore(SessionState()))
        var session by mutableStateOf<SessionState?>(null)
        val lifetime = ChapterNotificationLifetime()
        notifier.notifyReady("Old account", "Ready", null)
        compose.setContent { rememberNewChapters(repository, session, supported, { session ?: SessionState() }, false, lifetime) }
        compose.waitForIdle()
        assertEquals(1, manager.allNotifications.size)
        compose.runOnIdle { session = SessionState(serverUrl = "https://ttsroad.example.com/") }
        compose.waitForIdle()
        assertEquals(0, manager.allNotifications.size)
        compose.runOnIdle { session = session!!.copy(token = "new-account") }
        compose.waitForIdle()
        assertEquals(0, manager.allNotifications.size)
    }

    @Test
    fun `lifetime compares only actual accounts and resolved capability answers`() {
        val lifetime = ChapterNotificationLifetime()
        val session = SessionState(serverUrl = "https://ttsroad.example.com/", token = "token")
        assertFalse(lifetime.changed(null, supported, false))
        assertFalse(lifetime.changed(session, supported, false))
        assertFalse(lifetime.changed(session, supported, true))
        assertFalse(lifetime.changed(null, supported, false))
        assertFalse(lifetime.changed(session, supported.copy(notifications = false), false))
        assertFalse(lifetime.changed(session, supported, true))
        org.junit.Assert.assertTrue(lifetime.changed(session, supported.copy(follows = false), true))
        org.junit.Assert.assertTrue(lifetime.changed(session.copy(token = "new-token"), supported, false))
    }

    @Test
    fun `poller and Listening entry require both capabilities and valid session and reset on changes`() {
        val polls = CopyOnWriteArrayList<Pair<String?, String?>>()
        var ready = false
        val manager = shadowOf(RuntimeEnvironment.getApplication().getSystemService(NotificationManager::class.java))
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = when (request.requestUrl?.encodedPath) {
                    "/api/mobile/capabilities" -> """{"capabilities":{"notifications":true,"follows":true}}"""
                    "/api/mobile/notifications", "/other/api/mobile/notifications" -> {
                        polls.add(request.requestUrl?.encodedPath to request.getHeader("Authorization"))
                        """{"notifications":[{"id":1,"state":"${if (ready) "ready" else "pulled"}","playable":$ready,"fiction":{"id":7},"chapter":{"id":102}}],"unread":1,"ready":${if (ready) 1 else 0}}"""
                    }
                    else -> """{"fictions":[]}"""
                }
                return MockResponse().setBody(body).setHeader("Content-Type", "application/json")
            }
        }
        server.start()
        try {
            val original = SessionState(serverUrl = server.url("/").toString(), token = "test-token")
            val store = FakeSessionStore(original)
            val repository = TtsRoadRepository(store)
            runBlocking { repository.refreshCurrentCapabilities() }
            var session by mutableStateOf<SessionState?>(null)
            var capabilities by mutableStateOf(supported)
            var resolved by mutableStateOf(false)
            val lifetime = ChapterNotificationLifetime()
            lateinit var state: NewChaptersState
            compose.setContent {
                state = rememberNewChapters(repository, session, capabilities, currentSession = { session ?: SessionState() },
                    capabilitiesResolved = resolved, lifetime = lifetime)
                TtsRoadTheme {
                    ListeningScreenBody(
                        padding = PaddingValues(), hasMedia = false, hasHistory = false,
                        canOpenQueue = false, canOpenBookmarks = false, canOpenPronunciationReports = false,
                        canOpenLogs = false, canOpenNewChapters = canUseChapterNotifications(capabilities, session, resolved),
                        unreadNewChapters = state.unread,
                    )
                }
            }
            compose.waitForIdle()
            assertEquals(0, polls.size)
            compose.onNodeWithText("New chapters").assertDoesNotExist()
            val initial = state
            compose.runOnIdle { session = original }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(120_000)
            compose.waitForIdle()
            assertEquals(0, polls.size)
            compose.onNodeWithText("New chapters").assertDoesNotExist()
            compose.runOnIdle { resolved = true }
            compose.waitForIdle()
            compose.waitUntil(5_000) { state.loadedOnce && !state.isLoading }
            assertNotSame(initial, state)
            assertEquals(1, polls.size)
            compose.onNodeWithText("New chapters").assert(hasText("1 waiting"))
            assertEquals(0, manager.allNotifications.size)
            ready = true
            compose.runOnIdle { state.refreshRequest++ }
            compose.waitForIdle()
            compose.waitUntil(5_000) { state.ready == 1 && !state.isLoading }
            assertEquals(1, manager.allNotifications.size)
            compose.runOnIdle { state.refreshRequest++ }
            compose.waitForIdle()
            compose.waitUntil(5_000) { polls.size == 3 && !state.isLoading }
            assertEquals(1, manager.allNotifications.size)

            var previous = state
            for (change in listOf<() -> Unit>(
                { capabilities = supported.copy(follows = false) },
                { capabilities = supported.copy(notifications = false) },
                { capabilities = supported; session = original.copy(token = null) },
                { session = original.copy(serverUrl = " ") },
            )) {
                compose.runOnIdle { change() }
                compose.waitForIdle()
                assertNotSame(previous, state)
                assertEquals(0, state.unread)
                assertFalse(state.loadedOnce)
                compose.onNodeWithText("New chapters").assertDoesNotExist()
                compose.mainClock.advanceTimeBy(120_000)
                compose.waitForIdle()
                assertEquals(3, polls.size)
                assertEquals(0, manager.allNotifications.size)
                previous = state
            }
            compose.runOnIdle {
                session = original.copy(token = "other-account").also(store::replace)
                resolved = false
            }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(120_000)
            compose.waitForIdle()
            assertEquals(3, polls.size)
            compose.onNodeWithText("New chapters").assertDoesNotExist()
            compose.runOnIdle { resolved = true }
            compose.waitForIdle()
            compose.waitUntil(5_000) { state.loadedOnce && !state.isLoading }
            assertEquals(4, polls.size)
            assertEquals("/api/mobile/notifications" to "Bearer other-account", polls.last())
            assertEquals(0, manager.allNotifications.size)
            val account = state
            compose.runOnIdle {
                session = original.copy(serverUrl = server.url("/other/").toString()).also(store::replace)
            }
            compose.waitForIdle()
            compose.waitUntil(5_000) { state.loadedOnce && !state.isLoading }
            assertNotSame(account, state)
            assertEquals(5, polls.size)
            assertEquals("/other/api/mobile/notifications" to "Bearer test-token", polls.last())
            assertEquals(0, manager.allNotifications.size)
        } finally {
            server.shutdown()
        }
    }
}
