package dk.perspektiva.ttsroad

import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.BrowseScope
import dk.perspektiva.ttsroad.data.FictionSort
import dk.perspektiva.ttsroad.data.LoginResponse
import dk.perspektiva.ttsroad.data.MobileUser
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class BrowseSearchTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val sent = CountDownLatch(1)
    private val release = CountDownLatch(1)
    private val replied = CountDownLatch(1)
    private val runLabel = "Search chapter titles and text"
    @Volatile private var status = 200
    @Volatile private var fullCatalogue = false

    @Before
    fun setUp() {
        ServiceLocator.disableDownloadManagerForTest()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = requireNotNull(request.requestUrl)
                val body = when (url.encodedPath) {
                    "/api/mobile/capabilities" -> if (fullCatalogue) {
                        """{"capabilities":{"search":true,"follows":true,"fiction_management":true,"epub_upload":true,"import_scan":true}}"""
                    } else {
                        """{"capabilities":{"search":true}}"""
                    }
                    "/api/mobile/library" -> if (fullCatalogue) {
                        """{"scope":"all","following_ids":[7],"fictions":[
                            {"id":7,"title":"River Song","following":true,"tags":["Travel"],"source_type":"epub"},
                            {"id":8,"title":"Moonrise","following":false,"tags":["Space"],"source_type":"royalroad"}
                        ]}"""
                    } else {
                        """{"fictions":[{"id":7,"title":"Test Book"}]}"""
                    }
                    "/api/mobile/search" -> {
                        if (url.queryParameter("q") != "cedar") return MockResponse().setResponseCode(400)
                        sent.countDown()
                        release.await(15, TimeUnit.SECONDS)
                        replied.countDown()
                        if (status != 200) return MockResponse().setResponseCode(status)
                        """{"query":"cedar","indexed":true,"total":1,"chapters":{"total":1,"items":[
                           {"kind":"chapter","fiction_id":7,"chapter_id":712,"chapter_title":"Old cedar result"}
                        ]}}"""
                    }
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setHeader("Content-Type", "application/json").setBody(body)
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        release.countDown()
        compose.runOnIdle { ServiceLocator.libraryCache(context).clear() }
        runBlocking {
            ServiceLocator.tokenStore(context).clearAll()
            ServiceLocator.repository(context).refreshCurrentCapabilities()
        }
        ServiceLocator.restoreDownloadManagerAfterTest()
        server.shutdown()
    }

    private fun login(id: Int) = runBlocking {
        ServiceLocator.tokenStore(context).saveLogin(
            server.url("/").toString(),
            LoginResponse(token = "synthetic-$id", user = MobileUser(id = id, username = "listener-$id")),
        )
    }

    private fun search(switchAccount: Boolean = false, whileWaiting: () -> Unit = {}) {
        val repo = ServiceLocator.repository(context)
        login(1)
        assertTrue(runBlocking { repo.refreshCurrentCapabilities().search })
        compose.runOnIdle { ServiceLocator.libraryCache(context).clear() }
        compose.setContent {
            TtsRoadTheme {
                FictionsScreen(PaddingValues(), repo, onOpenFiction = {}, onOpenReader = {})
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(runLabel).assertDoesNotExist()
        compose.onNodeWithText("Test Book").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("cedar")
        compose.onNodeWithText(runLabel, ignoreCase = true).performClick()
        compose.waitUntil(10_000) { sent.count == 0L }
        whileWaiting()
        release.countDown()
        compose.waitUntil(10_000) { replied.count == 0L }
        if (switchAccount) {
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("cedar", ignoreCase = true).fetchSemanticsNodes().isEmpty()
            }
            compose.onNodeWithText(runLabel).assertDoesNotExist()
        } else waitForButton()
        compose.waitForIdle()
    }

    private fun waitForButton() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(runLabel, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", application = Application::class)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `search filters and two books fit before scrolling even with all import tools available`() {
        fullCatalogue = true
        login(1)
        val repo = ServiceLocator.repository(context)
        assertTrue(runBlocking { repo.refreshCurrentCapabilities().epubUpload })
        compose.runOnIdle { ServiceLocator.libraryCache(context).clear() }
        compose.setContent {
            TtsRoadTheme {
                FictionsScreen(
                    padding = PaddingValues(top = 64.dp, bottom = 72.dp),
                    repository = repo,
                    isAdmin = true,
                    onOpenFiction = {},
                    onOpenReader = {},
                )
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithContentDescription("Add book").assertIsDisplayed()
        compose.onNodeWithText("Choose EPUB").assertDoesNotExist()
        compose.onNodeWithTag("epub-strip-repeated").assertDoesNotExist()
        compose.onNodeWithText(runLabel).assertDoesNotExist()
        compose.onNodeWithText("Following  1").assertIsDisplayed()
        compose.onNodeWithTag("tags-filter-open").assertIsDisplayed()
        compose.onNodeWithTag("source-filter-open").assertIsDisplayed()
        for (book in listOf("River Song", "Moonrise")) {
            compose.onNodeWithText(book, useUnmergedTree = true).assertIsDisplayed()
        }
        compose.onNode(hasSetTextAction()).performTextReplacement("river")
        compose.onNodeWithText("Moonrise").assertDoesNotExist()
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithText("Moonrise", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `a response for the term on screen is shown`() {
        search()
        compose.onNodeWithText("Old cedar result").assertExists()
    }

    @Test
    fun `changing the query retires an outstanding search`() {
        search { compose.onNode(hasSetTextAction()).performTextReplacement("ocean") }
        compose.onNode(hasSetTextAction()).assertTextContains("ocean")
        compose.onNodeWithText("Old cedar result").assertDoesNotExist()
    }

    @Test
    fun `a late failure does not put an error under a new term`() {
        status = 500
        search { compose.onNode(hasSetTextAction()).performTextReplacement("ocean") }
        compose.onNode(hasSetTextAction()).assertTextContains("ocean")
        compose.onNodeWithText("Search failed", substring = true, ignoreCase = true).assertDoesNotExist()
        compose.onNodeWithText("500", substring = true).assertDoesNotExist()
    }

    @Test
    fun `a new login cannot see the previous listener's search`() {
        search(switchAccount = true) { login(2) }
        compose.onNodeWithText("Old cedar result").assertDoesNotExist()
    }

    @Test
    fun `reset clears both kinds of filter but keeps shelf scope and order`() = runBlocking {
        val prefs = ServiceLocator.browsePreferences(context)
        val before = prefs.current()
        try {
            prefs.setSort(FictionSort.NewChapters)
            prefs.setScope(BrowseScope.Following)
            prefs.setTags(setOf("Fantasy"))
            prefs.setSources(setOf("epub"))
            prefs.clearFilters()
            assertEquals(
                before.copy(sort = FictionSort.NewChapters, scope = BrowseScope.Following, tags = emptySet(), sources = emptySet()),
                prefs.current(),
            )
        } finally {
            prefs.setSort(before.sort)
            prefs.setScope(before.scope)
            prefs.setTags(before.tags)
            prefs.setSources(before.sources)
        }
    }

    @Test
    fun `tag search narrows the available choices without changing the active filter`() {
        var picked = ""
        compose.setContent {
            TtsRoadTheme {
                TagFilterSheet(
                    mapOf("adventure" to "Adventure", "mystery" to "Mystery", "fantasy" to "Fantasy"),
                    setOf("adventure"),
                    onToggle = { picked = it }, onClear = {}, onDismiss = {},
                )
            }
        }
        compose.onNode(hasSetTextAction()).performTextReplacement("SteR")
        compose.onNodeWithText("Adventure").assertDoesNotExist()
        compose.onNodeWithText("Mystery").performScrollTo().performClick()
        assertEquals("mystery", picked)
        compose.onNode(hasSetTextAction()).performTextReplacement("nothing")
        compose.onNodeWithText("No matching tags").assertExists()
    }
}
