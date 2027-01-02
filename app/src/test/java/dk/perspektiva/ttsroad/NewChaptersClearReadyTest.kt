package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.ChapterNotificationChapter
import dk.perspektiva.ttsroad.data.ChapterNotificationEntry
import dk.perspektiva.ttsroad.data.ChapterNotificationFiction
import dk.perspektiva.ttsroad.data.FakeSessionStore
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * "Clear N ready" used to launch an unguarded coroutine, so a dropped connection or a 500 was an
 * uncaught exception and the process died (#345). Both now surface as an inline error.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class NewChaptersClearReadyTest {
    @get:Rule val compose = createComposeRule()

    private val server = MockWebServer()
    private var dismissResponse: () -> MockResponse = { MockResponse().setResponseCode(204) }
    private val open = mutableStateOf(true)
    private var queueSupported = false
    private var plays = 0
    private var openedQueue = 0
    private val queueBodies = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val queueReads = java.util.concurrent.CopyOnWriteArrayList<String?>()
    @Volatile private var queueLookup = { json("""{"items":[]}""") }
    private var queueResponse = { queuedChapter() }
    private var dismissCalls = 0
    private val dismissed = java.util.concurrent.CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                when (request.requestUrl?.encodedPath) {
                    "/api/mobile/capabilities" -> json("""{"capabilities":{"notifications":true,"follows":true,"queue":$queueSupported}}""")
                    "/api/mobile/queue" -> if (request.method == "GET") {
                        queueReads += request.getHeader("Authorization")
                        queueLookup()
                    } else {
                        queueBodies += request.body.readUtf8()
                        queueResponse()
                    }
                    "/api/mobile/notifications/10/dismiss", "/api/mobile/notifications/11/dismiss" -> {
                        dismissed += request.requestUrl!!.encodedPath
                        dismissCalls++
                        dismissResponse()
                    }
                    else -> MockResponse().setResponseCode(404)
                }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `server error on clear is shown inline and the list is reloaded`() {
        dismissResponse = { MockResponse().setResponseCode(500) }
        val state = show()

        compose.onNodeWithText("Clear 1 ready").performClick()
        compose.waitUntil(5_000) { state.refreshRequest == 1 }

        assertEquals(1, dismissCalls)
        compose.onNodeWithText("HTTP 500", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Refresh").assertIsDisplayed()
        // The rows are untouched until the poller's reload says otherwise.
        compose.onNodeWithText("The Arrival").assertIsDisplayed()
        compose.onNodeWithText("Clear 1 ready").assertIsDisplayed()
    }

    @Test
    fun `dropped connection on clear is shown inline rather than crashing`() {
        dismissResponse = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) }
        val state = show()

        compose.onNodeWithText("Clear 1 ready").performClick()
        compose.waitUntil(15_000) { state.refreshRequest == 1 }

        assertTrue(dismissCalls >= 1)
        compose.onNodeWithText("Refresh").assertExists()
        compose.onNodeWithText("Clear 1 ready").assertExists()
    }

    private fun showTwoBooks(): NewChaptersState {
        val state = show()
        compose.runOnIdle {
            val entry = state.notifications.single()
            state.notifications = listOf(
                entry,
                entry.copy(id = 11, fiction = ChapterNotificationFiction(id = 8, title = "Other Serial")),
            )
            state.ready = 2
            state.unread = 2
        }
        return state
    }

    @Test
    fun `clearing several updates explains account scope and waits for confirmation`() {
        val state = showTwoBooks()
        val clear = compose.onNodeWithText("Clear 2 ready")
        clear.performClick()
        compose.onNodeWithText("across all books", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Clear").assertDoesNotExist()
        assertEquals(0, dismissCalls)
        assertEquals(0, state.refreshRequest)

        clear.performClick()
        compose.onNodeWithText("Clear").performClick()
        compose.waitUntil(5_000) { state.refreshRequest == 1 }
        assertEquals(2, dismissCalls)
        assertEquals(listOf("/api/mobile/notifications/10/dismiss", "/api/mobile/notifications/11/dismiss"), dismissed)
        compose.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun `leaving during a clear still removes previously acknowledged updates`() {
        val gate = CountDownLatch(1)
        dismissResponse = {
            if (dismissed.size == 2) gate.await(10, TimeUnit.SECONDS)
            MockResponse().setResponseCode(204)
        }
        val state = showTwoBooks()
        try {
            compose.onNodeWithText("Clear 2 ready").performClick()
            compose.onNodeWithText("Clear").performClick()
            compose.waitUntil(5_000) { dismissed.size == 2 }
            compose.runOnIdle { open.value = false }
            compose.waitForIdle()
            gate.countDown()
            compose.waitUntil(5_000) { state.refreshRequest == 1 }
            assertEquals(listOf(11), state.rows.map { it.id })
            assertEquals(1, state.unread)
            assertEquals(1, state.ready)
        } finally {
            gate.countDown()
        }
    }

    @Test
    fun `a newly ready book cannot expand a clear already in progress`() {
        val gate = CountDownLatch(1)
        dismissResponse = {
            gate.await(10, TimeUnit.SECONDS)
            MockResponse().setResponseCode(204)
        }
        val state = show()
        try {
            compose.onNodeWithText("Clear 1 ready").performClick()
            compose.waitUntil(5_000) { dismissed.isNotEmpty() }
            compose.runOnIdle {
                val next = state.notifications.single().copy(id = 12, fiction = ChapterNotificationFiction(9, "Newest"))
                state.notifications += next
                state.unread = 2
                state.ready = 2
            }
        } finally {
            gate.countDown()
        }
        compose.waitUntil(5_000) { state.refreshRequest == 1 }
        assertEquals(listOf("/api/mobile/notifications/10/dismiss"), dismissed)
        assertEquals(listOf(12), state.rows.map { it.id })
    }

    @Test
    fun `an unseen page or a nondismissible ready update cannot be cleared`() {
        val state = show()
        compose.runOnIdle {
            state.unread = 201
            state.ready = 2
        }
        compose.onNodeWithText("Clear 2 ready").assertDoesNotExist()
        compose.runOnIdle {
            state.unread = 1
            state.ready = 1
            state.notifications = listOf(state.notifications.single().copy(dismissible = false))
        }
        compose.onNodeWithText("Clear 1 ready").assertDoesNotExist()
        assertTrue(dismissed.isEmpty())
    }

    @Test
    fun `partial failure keeps unresolved notices and reports how many succeeded`() {
        dismissResponse = { MockResponse().setResponseCode(if (dismissCalls == 1) 500 else 204) }
        val state = showTwoBooks()
        compose.onNodeWithText("Clear 2 ready").performClick()
        compose.onNodeWithText("Clear").performClick()
        compose.waitUntil(5_000) { state.refreshRequest == 1 }
        assertEquals(listOf(10), state.rows.map { it.id })
        assertEquals(2, dismissCalls)
        compose.onNodeWithText("Cleared 1 of 2 updates", substring = true).assertExists()
    }

    @Test
    fun `replacement of a ready update closes confirmation even when the count stays the same`() {
        val state = showTwoBooks()
        compose.onNodeWithText("Clear 2 ready").performClick()
        compose.onNodeWithText("Clear").assertIsDisplayed()
        compose.runOnIdle {
            state.notifications = state.notifications.map { if (it.id == 11) it.copy(id = 12) else it }
        }
        compose.onNodeWithText("Clear").assertDoesNotExist()
        compose.onNodeWithText("Clear 2 ready").assertIsEnabled()
        assertEquals(0, dismissCalls)
        assertEquals(0, state.refreshRequest)
    }

    @Test
    fun `a delayed clear blocks row actions and reloads exactly once after a failure`() {
        val release = CountDownLatch(1)
        dismissResponse = {
            release.await(15, TimeUnit.SECONDS)
            MockResponse().setResponseCode(500)
        }
        val state = show()
        val clear = compose.onNodeWithText("Clear 1 ready")
        val controls = listOf(
            clear,
            compose.onNodeWithText("Dismiss"),
            compose.onNodeWithText("Open book"),
            compose.onNodeWithContentDescription("Refresh"),
            compose.onNodeWithContentDescription("Play The Arrival from Test Serial"),
        )
        try {
            clear.performClick()
            controls.forEach { it.assertIsNotEnabled() }
            assertEquals(0, state.refreshRequest)
        } finally {
            release.countDown()
        }
        compose.waitUntil(5_000) { state.refreshRequest == 1 }
        controls.forEach { it.assertIsEnabled() }
        assertEquals(1, dismissCalls)
        compose.onNodeWithText("Refresh").assertIsDisplayed()
    }

    @Test
    fun `queue a playable update once then view the queue without playing or dismissing it`() {
        queueSupported = true
        val gate = CountDownLatch(1)
        queueResponse = {
            gate.await(10, TimeUnit.SECONDS)
            queuedChapter()
        }
        val state = show()
        try {
            awaitQueueAction("Add to queue")
            compose.onNodeWithText("Add to queue").performScrollTo().performClick()
            compose.waitUntil(5_000) { queueBodies.isNotEmpty() }
            compose.onNodeWithText("Adding…").assertIsNotEnabled()
            compose.onNodeWithText("Dismiss").assertIsNotEnabled()
        } finally {
            gate.countDown()
        }
        awaitQueueAction("View queue")
        compose.onNodeWithText("Added to queue").assertExists()
        compose.onNodeWithText("View queue").performScrollTo().performClick()
        assertTrue(""""chapter_ids":[101]""" in queueBodies.single())
        assertTrue(""""mode":"end"""" in queueBodies.single())
        compose.waitUntil(5_000) { openedQueue == 1 }
        assertEquals(0, plays)
        assertEquals(0, dismissCalls)
        assertEquals(1, state.unread)
        assertEquals(0, state.refreshRequest)
    }

    @Test
    fun `returning from Up Next reads actual membership once and never moves a queued chapter`() {
        queueSupported = true
        val state = show()
        awaitQueueAction("Add to queue")
        compose.onNodeWithText("Add to queue").performScrollTo().performClick()
        awaitQueueAction("View queue")
        compose.onNodeWithText("View queue").performScrollTo().performClick()
        compose.waitUntil(5_000) { !open.value }
        queueLookup = { queuedChapter() }
        compose.runOnIdle { open.value = true }
        awaitQueueAction("View queue")
        compose.onNodeWithText("Added to queue").assertDoesNotExist()
        compose.onNodeWithText("Add to queue").assertDoesNotExist()

        // Routine notice polls do not refetch the whole queue or lose the current membership.
        compose.runOnIdle {
            state.acceptPage(dk.perspektiva.ttsroad.data.ChapterNotificationsResponse(
                notifications = state.notifications.map { it.copy(id = it.id + 1) }, unread = 1, ready = 1,
            ))
        }
        compose.onNodeWithText("View queue").performScrollTo().performClick()
        compose.waitUntil(5_000) { !open.value }
        assertEquals(2, queueReads.size)

        // The listener removed it in Up Next on this visit.
        queueLookup = { json("""{"items":[]}""") }
        compose.runOnIdle { open.value = true }
        awaitQueueAction("Add to queue")
        compose.onNodeWithText("View queue").assertDoesNotExist()
        assertEquals(List(3) { "Bearer test-token" }, queueReads)
        assertEquals(1, queueBodies.size)
        assertEquals(0, dismissCalls)
        assertEquals(0, plays)
    }

    @Test
    fun `an unresolved queue read offers a read retry and cannot move an existing entry`() {
        queueSupported = true
        val gate = CountDownLatch(1)
        queueLookup = {
            gate.await(10, TimeUnit.SECONDS)
            MockResponse().setResponseCode(503)
        }
        show()
        try {
            compose.waitUntil(5_000) { queueReads.isNotEmpty() }
            compose.onNodeWithText("Checking queue…").assertIsNotEnabled()
            compose.onNodeWithText("Add to queue").assertDoesNotExist()
            compose.onNodeWithText("Dismiss").assertIsEnabled()
        } finally {
            gate.countDown()
        }
        awaitQueueAction("Retry queue")
        queueLookup = { queuedChapter() }
        compose.onNodeWithText("Retry queue").performScrollTo().performClick()
        awaitQueueAction("View queue")
        assertEquals(2, queueReads.size)
        assertTrue(queueBodies.isEmpty())
    }

    @Test
    fun `an unplayable chapter dropped from a successful queue reply is never shown as added`() {
        queueSupported = true
        queueResponse = { json("""{"status":"ok","items":[],"total":0}""") }
        show()
        awaitQueueAction("Add to queue")
        compose.onNodeWithText("Add to queue").performScrollTo().performClick()
        awaitQueueAction("The server didn't add this chapter. Check that it's still playable.")
        compose.onNodeWithText("View queue").assertDoesNotExist()
        compose.onNodeWithText("Added to queue").assertDoesNotExist()
        assertEquals(1, queueBodies.size)
        assertEquals(0, dismissCalls)
        assertEquals(0, plays)
    }

    @Test
    fun `a waiting update cannot be queued`() {
        queueSupported = true
        show(playable = false)
        compose.onNodeWithText("Add to queue").assertDoesNotExist()
        compose.onNodeWithText("Checking queue…").assertDoesNotExist()
        assertTrue(queueReads.isEmpty())
    }

    @Test
    fun `successful clear asks the poller to reload without an error`() {
        val state = show()
        compose.onNodeWithText("Add to queue").assertDoesNotExist()

        compose.onNodeWithText("Clear 1 ready").performClick()
        compose.waitUntil(5_000) { state.refreshRequest == 1 }

        assertEquals(1, dismissCalls)
        assertEquals(listOf("/api/mobile/notifications/10/dismiss"), dismissed)
        compose.onNodeWithText("Retry Play").assertDoesNotExist()
    }

    @Test
    fun `a row left on screen after switching accounts cannot clear queue or play`() {
        queueSupported = true
        val former = SessionState(serverUrl = server.url("/").toString(), token = "former")
        val state = show(owner = former)

        compose.onNodeWithText("Clear 1 ready").performClick()
        compose.onNodeWithText("Sign-in changed. Open New Chapters again.").assertIsDisplayed()
        awaitQueueAction("Retry queue")
        compose.onNodeWithText("Retry queue").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Play The Arrival from Test Serial").performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals(0, dismissCalls)
        assertEquals(0, plays)
        assertTrue(queueReads.isEmpty())
        assertTrue(queueBodies.isEmpty())
        assertEquals(1, state.unread)
        assertEquals(0, state.refreshRequest)
    }

    private fun awaitQueueAction(label: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun queuedChapter() = json("""{"status":"ok","items":[{"id":37,"chapter_id":101,"fiction_id":7}],"total":1}""")

    private fun show(owner: SessionState? = null, playable: Boolean = true): NewChaptersState {
        val session = SessionState(serverUrl = server.url("/").toString(), token = "test-token")
        val repository = TtsRoadRepository(FakeSessionStore(session))
        runBlocking { repository.refreshCurrentCapabilities() }
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            ready = 1
            unread = 1
            notifications = listOf(
                ChapterNotificationEntry(
                    id = 10,
                    state = "ready",
                    playable = playable,
                    dismissible = true,
                    fiction = ChapterNotificationFiction(id = 7, title = "Test Serial"),
                    chapter = ChapterNotificationChapter(id = 101, title = "The Arrival", chapterNumber = 1.0),
                ),
            )
        }
        compose.setContent {
            TtsRoadTheme {
                if (open.value) NewChaptersScreen(
                    padding = PaddingValues(0.dp),
                    state = state,
                    repository = repository,
                    owner = owner ?: session,
                    onPlay = { plays++ },
                    onOpenQueue = {
                        openedQueue++
                        open.value = false
                    },
                    onSelectBook = {},
                    onOpenFiction = {},
                )
            }
        }
        return state
    }

    private fun json(body: String) =
        MockResponse().setBody(body).setHeader("Content-Type", "application/json")
}
