package dk.perspektiva.ttsroad

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.BrowseScope
import dk.perspektiva.ttsroad.data.FictionSort
import dk.perspektiva.ttsroad.data.LoginResponse
import dk.perspektiva.ttsroad.data.MobileUser
import dk.perspektiva.ttsroad.nav.AppScreen
import dk.perspektiva.ttsroad.nav.activeRoot
import dk.perspektiva.ttsroad.nav.navigateTo
import dk.perspektiva.ttsroad.nav.popScreen
import dk.perspektiva.ttsroad.nav.replaceTop
import dk.perspektiva.ttsroad.nav.switchToRoot
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import java.util.concurrent.atomic.AtomicInteger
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

/** Real navigation, saved state and a synthetic server, including a backlog ahead of a live hit. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp", application = Application::class)
class JourneyBrowseSearchTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val searches = AtomicInteger()
    private val passage = "At last, cedar fills the air."
    private val chapter = (1..110).joinToString("\n\n") { "This is passage $it." } + "\n\n$passage"
    private var stack by mutableStateOf(listOf<AppScreen>(AppScreen.Fictions))
    @Volatile private var pickedUp = false

    private fun library(scope: String?): String {
        val ids = (1..100).toList() + listOfNotNull(101.takeIf { pickedUp })
        val rows = (1..102).filter { scope == "all" || it in ids }.map { id ->
            val title = when (id) {
                101 -> "Old oak"
                102 -> "Night sky"
                else -> "Book " + id.toString().padStart(3, '0')
            }
            """{"id":$id,"title":"$title","following":${id in ids},"tags":["Ocean"]}"""
        }
        return """{"scope":"$scope","following_ids":$ids,"fictions":$rows}"""
    }

    private fun search(offset: String?): String {
        searches.incrementAndGet()
        val hidden = offset == null
        val ids = if (hidden) 1..20 else 21..40
        val hits = ids.map { id ->
            """{"kind":"text","fiction_id":${if (hidden) 101 else 1},"chapter_id":$id,
                "chapter_title":"Chapter $id","snippet":"${if (id == 40) passage else "Part $id"}",
                "char_offset":${chapter.indexOf("cedar")}}"""
        }
        return """{"query":"cedar","indexed":true,"total":40,
            "text":{"total":40,"items":$hits,"has_more":$hidden}}"""
    }

    @Before
    fun setup() {
        ServiceLocator.disableDownloadManagerForTest()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = requireNotNull(request.requestUrl)
                val response = when (url.encodedPath) {
                    "/api/mobile/capabilities" -> """{"server":{"version":"1.15.2"},
                        "capabilities":{"search":true,"follows":true,"fiction_hunt":true,
                        "library_endings":true,"readalong":true}}"""
                    "/api/mobile/library" -> library(url.queryParameter("scope"))
                    "/api/mobile/library/endings" -> {
                        val old = if (pickedUp) "" else """{"memory_id":"a","fiction_id":101,"title":"Old oak","on_server":true}"""
                        """{"dnf":[$old],"never_again":[{"memory_id":"b","fiction_id":102,"title":"Night sky","on_server":true}]}"""
                    }
                    "/api/mobile/search" -> search(url.queryParameter("offset"))
                    "/api/mobile/chapters/40/readalong" -> """{"chapter":{"id":40,"fiction_id":1,"title":"Chapter 40"},
                        "text":"${chapter.replace("\n", "\\n")}"}"""
                    "/api/fictions/101/pick-up" -> if (pickedUp) {
                        """{"fiction_id":101,"following":true,"status":"listening"}"""
                    } else {
                        """{"fiction_id":102,"following":true,"status":"listening"}"""
                    }
                    "/api/mobile/fictions/101/follow" -> """{"fiction_id":102,"following":false}"""
                    "/api/mobile/fictions/101/chapters" -> """{"fiction":{"id":101,"title":"Old oak"},
                        "chapters":[{"id":41,"fiction_id":101,"title":"Autumn","status":"done","audio_duration":600,
                        "audio":{"url":"https://example.test/41"},"playback":{"position_seconds":90}}]}"""
                    "/api/me/hunt/fiction/101" -> if (pickedUp) """{"feedback":{"status":"listening"}}"""
                    else """{"feedback":{"status":"dnf"}}"""
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setBody(response)
            }
        }
        server.start()
    }

    @After
    fun cleanup() {
        compose.runOnIdle { ServiceLocator.libraryCache(context).clear() }
        runBlocking {
            ServiceLocator.tokenStore(context).clearAll()
            ServiceLocator.repository(context).refreshCurrentCapabilities()
        }
        ServiceLocator.restoreDownloadManagerAfterTest()
        server.shutdown()
    }

    private fun render(): StateRestorationTester {
        val repo = ServiceLocator.repository(context)
        val session = runBlocking {
            val store = ServiceLocator.tokenStore(context)
            store.saveLogin(server.url("/").toString(), LoginResponse(token = "test", user = MobileUser(1, "reader")))
            val prefs = ServiceLocator.browsePreferences(context)
            prefs.setSort(FictionSort.Title)
            prefs.setScope(BrowseScope.All)
            prefs.clearFilters()
            assertTrue(repo.refreshCurrentCapabilities().readAlong)
            store.current()
        }
        val tester = StateRestorationTester(compose)
        tester.setContent {
            TtsRoadTheme {
                MainScaffold(
                    session, stack.last(), stack.activeRoot, stack.size > 1,
                    { stack = stack.navigateTo(it) }, { stack = stack.switchToRoot(it) },
                    { stack = stack.replaceTop(it) }, {}, { stack = stack.popScreen() },
                    repo, ServiceLocator.playbackController(context), remember { NewChaptersState() },
                )
            }
        }
        await("All  100")
        return tester
    }

    private fun await(text: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `a hidden page leads to a visible hit and Back restores the last result without another request`() {
        render()
        compose.onNode(hasSetTextAction()).performTextReplacement("cedar")
        compose.onNodeWithText("Search chapter titles and text").performClick()
        await("In the text (20)")
        compose.onNodeWithText("Part 1").assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(passage))
        compose.onNodeWithText(passage).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(chapter.indexOf("cedar"), (stack.last() as AppScreen.Reader).searchOffset)
        }
        await(passage)
        compose.onNodeWithText(passage).assertIsDisplayed()
        compose.onNodeWithText("This is passage 1.").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        await(passage)
        compose.onNodeWithText(passage).assertIsDisplayed()
        compose.onNodeWithText("Chapter 21").assertDoesNotExist()
        // Leaving Stopped ends its opt-in. The ordinary grid keeps the submission and its own anchor.
        compose.onNodeWithContentDescription("Switch shelf").performClick()
        compose.onNodeWithText("DNF").performClick()
        await("DNF  1")
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Browse").performClick()
        await(passage)
        compose.onNodeWithText(passage).assertIsDisplayed()
        compose.onNodeWithText("DNF  1").assertDoesNotExist()
        assertEquals(2, searches.get())
    }

    @Test
    fun `at the end of a long grid switching shelves preserves the original anchor`() {
        render()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(83)
        compose.onNodeWithText("Book 083", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Switch shelf").performClick()
        compose.onNodeWithText("Never again").performClick()
        compose.onNodeWithText("Night sky", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("All  100").performClick()
        compose.onNodeWithText("Book 083", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Back to search and filters").performClick()
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    @Test
    fun `rotating the open DNF tag picker never edits ordinary filters`() = rotatePicker(BookEnding.Dnf)

    @Test
    fun `rotating the open Never again tag picker never edits ordinary filters`() = rotatePicker(BookEnding.NeverAgain)

    private fun rotatePicker(ending: BookEnding) {
        val tester = render()
        compose.onNodeWithText("Stopped").performClick()
        compose.onNodeWithText("${ending.title}  1").performClick()
        compose.onNodeWithTag("tags-filter-open").performClick()
        await("Filter by tag")
        tester.emulateSavedInstanceStateRestore()
        await("Filter by tag")
        compose.onNode(hasText("Ocean") and isToggleable()).performClick().assertIsOn()
        compose.waitForIdle()
        assertEquals(emptySet<String>(), runBlocking { ServiceLocator.browsePreferences(context).current().tags })
    }

    @Test
    fun `a response about another book keeps the current pickup or follow action available`() {
        render()
        compose.onNodeWithText("Stopped").performClick()
        compose.onNodeWithText("Old oak", useUnmergedTree = true).performClick()
        await("Pick back up")
        compose.onNodeWithText("Pick back up").performScrollTo().performClick()
        await("The server did not confirm that this book is on your shelf.")
        compose.onNodeWithText("Resume").assertDoesNotExist()
        val cache = ServiceLocator.libraryCache(context)
        assertEquals(BookEnding.Dnf, cache.browseAll.value.value?.browseEndings?.get(101))

        pickedUp = true
        compose.onNodeWithText("Pick back up").performScrollTo().performClick()
        await("Resume")
        compose.onNodeWithText("Following").performScrollTo().performClick()
        await("The server did not confirm the shelf change for this book.")
        compose.onNodeWithText("Following").assertIsDisplayed()
        assertTrue(101 in cache.browseAll.value.value?.followingIds.orEmpty())
    }

    @Test
    fun `a web pickup from DNF immediately restores Resume when entering via Home`() {
        render()
        compose.onNodeWithText("Stopped").performClick()
        compose.onNodeWithText("Old oak", useUnmergedTree = true).assertIsDisplayed()
        pickedUp = true
        compose.onNodeWithText("Home").performClick()
        val cache = ServiceLocator.libraryCache(context)
        compose.runOnIdle { assertEquals(AppScreen.Library, stack.last()) }
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            val state = cache.library.value
            !state.isInitialLoad && !state.isRefreshing
        }
        assertTrue("Unexpected shelf: " + cache.library.value.error, 101 in cache.library.value.value?.followingIds.orEmpty())
        // The Home rail is horizontal and the newly followed book is outside the viewport.
        val fresh = cache.library.value.value!!.fictions.single { it.id == 101 }
        compose.runOnIdle { stack = stack.navigateTo(AppScreen.Fiction(fresh)) }
        await("Resume")
        compose.onNodeWithText("Pick back up").assertDoesNotExist()
        compose.onNodeWithText("Resume", ignoreCase = true).assertIsDisplayed()
    }
}
