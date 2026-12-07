package dk.perspektiva.ttsroad

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.FictionSort
import dk.perspektiva.ttsroad.data.LoginResponse
import dk.perspektiva.ttsroad.data.MobileUser
import dk.perspektiva.ttsroad.nav.AppScreen
import dk.perspektiva.ttsroad.nav.saveKey
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * #560: going back to BROWSE from a book has to land on the same books.
 *
 * The grid used to be laid out once in the *default* order on every return — the stored sort had
 * not been read yet — so the restored scroll index picked a book out of the wrong list, and the
 * real order then carried that book, and the view with it, somewhere else. Only visible with a
 * non-default order, so this test uses one, and scrambles it against the title order: a plain
 * reverse would put the wrong book right next to the right one and hide the jump.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp", application = Application::class)
class BrowseScrollRestoreTest {
    @get:Rule val compose = createComposeRule()

    private val context: Application get() = ApplicationProvider.getApplicationContext()

    @Before
    fun keepLayoutTestsOutOfMedia3() {
        ServiceLocator.disableDownloadManagerForTest()
    }

    @After
    fun restore() {
        compose.runOnIdle { ServiceLocator.libraryCache(context).clear() }
        runBlocking {
            ServiceLocator.browsePreferences(context).setSort(FictionSort.Default)
            ServiceLocator.tokenStore(context).clearAll()
            ServiceLocator.repository(context).refreshCurrentCapabilities()
        }
        ServiceLocator.restoreDownloadManagerAfterTest()
    }

    @Test
    fun `going back to browse keeps the book you scrolled to on screen`() {
        MockWebServer().use { server ->
            // Sixty books, titled in id order, with chapter counts that scramble "Most chapters"
            // against "Title A–Z": 37 is coprime with 60, so every count is distinct.
            val fictions = (0 until 60).joinToString(",") { id ->
                """{"id":$id,"title":"Shelf book ${"%02d".format(id)}","total_chapters":${id * 37 % 60}}"""
            }
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val body = when (request.requestUrl!!.encodedPath) {
                        "/api/mobile/capabilities" -> """{"capabilities":{}}"""
                        "/api/mobile/library" ->
                            """{"scope":"followed","following_ids":[],"fictions":[$fictions],"continue_listening":[],"recent_chapters":[],"server_time":"t1"}"""
                        else -> return MockResponse().setResponseCode(404)
                    }
                    return MockResponse().setHeader("Content-Type", "application/json").setBody(body)
                }
            }
            server.start()
            runBlocking {
                ServiceLocator.tokenStore(context).saveLogin(
                    server.url("/").toString(),
                    LoginResponse(token = "test", user = MobileUser(id = 1, username = "Listener")),
                )
                ServiceLocator.browsePreferences(context).setSort(FictionSort.MostChapters)
            }
            val repository = ServiceLocator.repository(context)
            val cache = ServiceLocator.libraryCache(context)
            runBlocking { repository.refreshCurrentCapabilities() }
            compose.runOnIdle { cache.clear() }

            compose.setContent {
                var stack by remember { mutableStateOf(listOf<AppScreen>(AppScreen.Fictions)) }
                val screen = stack.last()
                val holder = rememberSaveableStateHolder()
                TtsRoadTheme {
                    Column(Modifier.fillMaxSize()) {
                        Row {
                            TextButton(onClick = { stack = stack + AppScreen.Queue }) { Text("Open something") }
                            TextButton(onClick = { stack = stack.dropLast(1) }) { Text("Go back") }
                        }
                        Box(Modifier.weight(1f)) {
                            holder.SaveableStateProvider(screen.saveKey) {
                                when (screen) {
                                    AppScreen.Fictions -> FictionsScreen(
                                        padding = PaddingValues(),
                                        repository = repository,
                                        onOpenFiction = {},
                                        onOpenReader = {},
                                    )
                                    else -> Text("Somewhere else")
                                }
                            }
                        }
                    }
                }
            }
            compose.waitUntil(10_000) {
                compose.waitForIdle()
                !cache.library.value.isInitialLoad && !cache.library.value.isRefreshing
            }
            assertNull(cache.library.value.error)

            // Book 30 has 30 chapters: thirtieth in "Most chapters", nowhere near it by title.
            compose.onNode(hasScrollToKeyAction()).performScrollToKey(30)
            compose.onAllNodesWithText("Shelf book 30").onFirst().assertIsDisplayed()

            compose.onNodeWithText("Open something").performClick()
            compose.onNodeWithText("Somewhere else").assertIsDisplayed()
            compose.onNodeWithText("Go back").performClick()
            compose.waitForIdle()

            compose.onAllNodesWithText("Shelf book 30").onFirst().assertIsDisplayed()
        }
    }
}
