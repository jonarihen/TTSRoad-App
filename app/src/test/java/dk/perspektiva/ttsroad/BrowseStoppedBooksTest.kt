package dk.perspektiva.ttsroad

import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.BrowseScope
import dk.perspektiva.ttsroad.data.BrowseSettings
import dk.perspektiva.ttsroad.data.LoginResponse
import dk.perspektiva.ttsroad.data.MobileUser
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** #597. Both the all-books payload and the server's search hits include stopped books. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class BrowseStoppedBooksTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val preferences get() = ServiceLocator.browsePreferences(context)
    private lateinit var original: BrowseSettings
    private val server = MockWebServer()
    private val browsing = mutableStateOf(true)
    private val opened = mutableListOf<Int>()

    @Before
    fun setUp() {
        ServiceLocator.disableDownloadManagerForTest()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = requireNotNull(request.requestUrl)
                val body = when (url.encodedPath) {
                    "/api/mobile/capabilities" -> """
                        {"server":{"name":"TTSRoad","version":"1.15.2"},
                         "capabilities":{"follows":true,"library_endings":true,"fiction_hunt":true,
                                         "search":true,"readalong":true}}
                    """
                    "/api/mobile/library" -> """
                        {"scope":"all","following_ids":[1],"fictions":[
                          {"id":1,"title":"Blue Harbor","description":"A cedar grove","following":true},
                          {"id":2,"title":"Open Water","description":"A cedar boat","following":false},
                          {"id":3,"title":"Lost City","description":"A cedar forest","following":false},
                          {"id":4,"title":"Lost World","description":"A cedar island","following":false}]}
                    """
                    "/api/mobile/library/endings" -> """
                        {"totals":{"dnf":1,"never_again":1},
                         "dnf":[{"memory_id":"a","fiction_id":3,"title":"Lost City","on_server":true}],
                         "never_again":[{"memory_id":"b","fiction_id":4,"title":"Lost World","on_server":true}]}
                    """
                    "/api/mobile/search" -> {
                        if (url.queryParameter("q") != "cedar") return MockResponse().setResponseCode(400)
                        searchResults()
                    }
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setHeader("Content-Type", "application/json").setBody(body)
            }
        }
        server.start()
        val repository = ServiceLocator.repository(context)
        runBlocking {
            original = preferences.current()
            preferences.clearFilters()
            preferences.setScope(BrowseScope.All)
            ServiceLocator.tokenStore(context).saveLogin(
                server.url("/").toString(),
                LoginResponse(token = "synthetic", user = MobileUser(id = 1, username = "reader")),
            )
            repository.refreshCurrentCapabilities()
        }
        compose.runOnIdle { ServiceLocator.libraryCache(context).clear() }
        compose.setContent {
            if (browsing.value) TtsRoadTheme {
                FictionsScreen(PaddingValues(), repository, onOpenFiction = { opened += it.id }, onOpenReader = {})
            }
        }
        awaitSelected("All  2")
    }

    @After
    fun tearDown() {
        compose.runOnIdle { browsing.value = false }
        compose.runOnIdle { ServiceLocator.libraryCache(context).clear() }
        runBlocking {
            preferences.setScope(original.scope)
            preferences.setTags(original.tags)
            preferences.setSources(original.sources)
            ServiceLocator.tokenStore(context).clearAll()
            ServiceLocator.repository(context).refreshCurrentCapabilities()
        }
        ServiceLocator.restoreDownloadManagerAfterTest()
        server.shutdown()
    }

    private fun awaitSelected(label: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(label) and isSelected()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(label).assertIsDisplayed()
    }

    @Test
    fun `only the two stopped tabs show their books and reopening Browse restores the ordinary scope`() {
        compose.onNodeWithText("Blue Harbor").assertIsDisplayed()
        compose.onNodeWithText("Open Water").assertIsDisplayed()
        compose.onNodeWithText("Lost City").assertDoesNotExist()
        compose.onNodeWithText("Lost World").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("Lost")
        compose.onNodeWithText("No matches for \"Lost\"").assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear search").performClick()

        compose.onNodeWithText("Following  1").performClick()
        awaitSelected("Following  1")
        compose.onNodeWithText("Blue Harbor").assertIsDisplayed()
        compose.onNodeWithText("Open Water").assertDoesNotExist()
        compose.onNodeWithText("Stopped").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Stopped").assertIsSelected()
        compose.onNodeWithText("DNF  1").assertIsSelected()
        compose.onNodeWithText("Lost City").assertIsDisplayed().performClick()
        compose.onNodeWithText("Lost World").assertDoesNotExist()
        compose.onNodeWithText("Blue Harbor").assertDoesNotExist()
        compose.onNodeWithText("Never again  1").performClick()
        compose.onNodeWithText("Never again  1").assertIsSelected()
        compose.onNodeWithText("Lost World").assertIsDisplayed().performClick()
        compose.onNodeWithText("Lost City").assertDoesNotExist()
        assertEquals(listOf(3, 4), opened)
        assertEquals(BrowseScope.Following, runBlocking { preferences.current().scope })

        // A fresh screen gets only the stored preference, with no remembered opt-in.
        compose.runOnIdle { browsing.value = false }
        compose.runOnIdle { browsing.value = true }
        awaitSelected("Following  1")
        compose.onNodeWithText("Never again  1").assertDoesNotExist()
        compose.onNodeWithText("Lost World").assertDoesNotExist()
        compose.onNodeWithText("Stopped").performClick()
        compose.onNodeWithText("All  2").performClick()
        awaitSelected("All  2")
        compose.onNodeWithText("Open Water").assertIsDisplayed()
        compose.onNodeWithText("Lost City").assertDoesNotExist()
    }

    @Test
    fun `searching stopped books leaves the ordinary query intact`() {
        compose.onNode(hasSetTextAction()).performTextReplacement("Water")
        compose.onNodeWithText("Stopped").performClick()
        compose.onNodeWithText("Lost City").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("City")
        compose.onNodeWithText("Lost City").assertIsDisplayed()
        compose.onNodeWithText("All  2").performClick()
        compose.onNodeWithText("Open Water").assertIsDisplayed()
        compose.onNodeWithText("Blue Harbor").assertDoesNotExist()
        compose.onNodeWithText("Lost City").assertDoesNotExist()
        compose.onNodeWithText("No matches for \"City\"").assertDoesNotExist()
    }

    @Test
    fun `server book chapter and text hits and counts follow the active shelf even without local matches`() {
        checkSearch(following = false)
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("find-books")
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithText("Following  1").performClick()
        awaitSelected("Following  1")
        checkSearch(following = true)
    }

    private fun checkSearch(following: Boolean) {
        val count = if (following) 1 else 2
        val grid = compose.onNode(hasScrollToKeyAction())
        compose.onNode(hasSetTextAction()).performTextReplacement("cedar")
        compose.onNodeWithText("Search chapter titles and text").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Books ($count)").fetchSemanticsNodes().isNotEmpty()
        }
        for ((key, heading, prefix) in listOf(
            Triple("fictions", "Books", ""),
            Triple("chapters", "Chapter titles", "Cedar in "),
            Triple("text", "In the text", "Passage in "),
        )) {
            grid.performScrollToKey("search-heading-$key")
            compose.onNodeWithText("$heading ($count)").assertIsDisplayed()
            compose.onNodeWithText("${prefix}Blue Harbor").assertIsDisplayed()
            val unfollowed = compose.onNodeWithText("${prefix}Open Water")
            if (following) unfollowed.assertDoesNotExist() else unfollowed.assertIsDisplayed()
            compose.onNodeWithText("${prefix}Lost City").assertDoesNotExist()
            compose.onNodeWithText("${prefix}Lost World").assertDoesNotExist()
        }
        grid.performScrollToKey("results")
        compose.onNodeWithText("No matches for \"cedar\"").assertDoesNotExist()
    }

    private fun searchResults(): String {
        // Put both excluded results first so lazy composition cannot hide a leaked match.
        val books = mapOf(3 to "Lost City", 4 to "Lost World", 1 to "Blue Harbor", 2 to "Open Water")
        fun group(kind: String, prefix: String): String {
            val items = books.entries.joinToString(",") { (id, name) ->
                if (kind == "fiction") {
                    """{"kind":"fiction","fiction_id":$id,"fiction_title":"$name"}"""
                } else {
                    """{"kind":"$kind","fiction_id":$id,"chapter_id":${id * 10},"chapter_title":"$prefix$name"}"""
                }
            }
            return """{"total":4,"items":[$items]}"""
        }
        return """
            {"query":"cedar","indexed":true,"total":12,
             "fictions":${group("fiction", "")},
             "chapters":${group("chapter", "Cedar in ")},
             "text":${group("text", "Passage in ")}}
        """
    }
}
