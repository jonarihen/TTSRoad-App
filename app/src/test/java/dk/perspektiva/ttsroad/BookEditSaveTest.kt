package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.FakeSessionStore
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.FictionUpdateRequest
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class BookEditSaveTest {
    @get:Rule val compose = createComposeRule()
    private val server = MockWebServer()
    private lateinit var sessions: FakeSessionStore
    private val initial = FictionSummary(
        id = 7, title = "Book A", author = "Old author", description = "Old synopsis",
        tags = listOf("Old"), metadataOverrides = emptyList(),
    )
    private val displayed = mutableStateOf(initial)
    private var accepted: FictionSummary? = null
    private var done = false

    @After
    fun finish() = server.shutdown()

    private fun respond(body: String) {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(body))
    }

    private fun row(title: String) = """{"id":7,"title":"$title","author":"Corrected author",
        "description":"New synopsis","tags":["Ocean"],"metadata_overrides":[]}"""

    private fun open(): StateRestorationTester {
        val owner = SessionState(serverUrl = server.url("/").toString(), token = "admin", isAdmin = true)
        sessions = FakeSessionStore(owner)
        val repository = TtsRoadRepository(sessions)
        respond("""{"api_version":1,"capabilities":{"fiction_management":true}}""")
        runBlocking { repository.refreshCurrentCapabilities() }
        assertEquals("/api/mobile/capabilities", server.takeRequest().path)
        val exit = EditorExit()
        val restore = StateRestorationTester(compose)
        restore.setContent {
            TtsRoadTheme {
                FictionEditScreen(
                    padding = PaddingValues(0.dp),
                    fiction = displayed.value,
                    repository = repository,
                    isAdmin = true,
                    onFictionChanged = { accepted = it },
                    onDone = { done = true },
                    exit = exit,
                    editorSession = owner,
                )
            }
        }
        compose.onNodeWithText("Book A").performTextReplacement("My title")
        return restore
    }

    private fun clickSave() = compose.onNodeWithText("Save changes").performScrollTo().performClick()

    private fun assertRead() {
        val read = requireNotNull(server.takeRequest(3, TimeUnit.SECONDS))
        assertEquals("GET", read.method)
        assertEquals("/api/mobile/fictions/7/chapters", read.requestUrl?.encodedPath)
        assertEquals("1", read.requestUrl?.queryParameter("limit"))
    }

    private fun assertOnlyTitle() {
        compose.waitUntil(7_000) { done }
        assertRead()
        val write = requireNotNull(server.takeRequest(3, TimeUnit.SECONDS))
        assertEquals("PATCH", write.method)
        assertEquals("/api/mobile/fictions/7", write.path)
        assertEquals("""{"title":"My title"}""", write.body.readUtf8())
        assertEquals("Corrected author", accepted?.author)
    }

    @Test
    fun `a stale editor cannot submit the draft to another signed in account`() {
        open()
        sessions.replace(sessions.currentBlocking().copy(token = "another"))
        clickSave()
        compose.waitUntil(7_000) {
            compose.onAllNodesWithText("Sign-in changed", substring = true, ignoreCase = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, server.requestCount)
        assertNull(accepted)
    }

    @Test
    fun `a recovered title draft adopts intervening changes in every untouched field`() {
        val restore = open()
        displayed.value = initial.copy(author = "Corrected author", description = "New synopsis", tags = listOf("Ocean"))
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("My title").assertExists()
        compose.onNodeWithText("Corrected author").assertExists()
        compose.onNodeWithText("New synopsis").assertExists()
        compose.onNodeWithText("Old author").assertDoesNotExist()
        respond("""{"fiction":${row("Book A")},"chapters":[]}""")
        respond("""{"status":"ok","fiction":${row("My title")}}""")
        clickSave()
        assertOnlyTitle()
    }

    @Test
    fun `a conflicting title needs explicit review and a second concurrent change needs fresh approval`() {
        val restore = open()
        displayed.value = initial.copy(title = "Other title")
        restore.emulateSavedInstanceStateRestore()
        fun review(serverTitle: String, action: () -> Unit) {
            respond("""{"fiction":${row(serverTitle)},"chapters":[]}""")
            action()
            compose.waitUntil(7_000) {
                compose.onAllNodesWithText("on the server\n$serverTitle", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            assertRead()
            assertNull(accepted)
        }
        review("Other title") { clickSave() }
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("My title").assertExists()
        review("Other title") { clickSave() }
        review("Third title") { compose.onNodeWithText("Use my edits").performClick() }
        assertEquals(4, server.requestCount)
        respond("""{"fiction":${row("Third title")},"chapters":[]}""")
        respond("""{"status":"ok","fiction":${row("My title")}}""")
        compose.onNodeWithText("Use my edits").performClick()
        assertOnlyTitle()
    }

    @Test
    fun `a reverted field and an edit already on the server do not become permanent overrides`() {
        val fields = BookEditorFields()
        fields.change(initial, BookField.Author, "Someone")
        fields.change(initial, BookField.Author, "Old author")
        fields.change(initial, BookField.Title, "My title")
        val latest = initial.copy(author = "New author", title = "My title")
        assertEquals("New author", fields.read(latest, BookField.Author))
        val checked = fields.check(latest, FictionUpdateRequest(title = "My title", author = "Old author"))
        assertNull(checked.patch)
        assertTrue(checked.conflicts.isEmpty())
    }
}
