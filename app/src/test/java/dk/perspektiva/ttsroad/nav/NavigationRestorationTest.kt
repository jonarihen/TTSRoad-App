package dk.perspektiva.ttsroad.nav

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NavigationRestorationTest {
    @get:Rule val compose = createComposeRule()
    private val session = SessionState("https://example.test", "login")
    private val book = FictionSummary(7, "Old title", description = "large".repeat(10_000))

    @Test
    fun `every destination round trips and book rows are resolved by id`() {
        val stack = listOf(
            AppScreen.Library, AppScreen.Fictions, AppScreen.Listening, AppScreen.Fiction(book),
            AppScreen.FictionEdit(book), AppScreen.Player, AppScreen.Reader(11, "Two: Return"),
            AppScreen.Reader(12, "Three: The beginning", searchOffset = 2321),
            AppScreen.Reader(11, "Two: Return", savedPositionMs = 120_500L),
            AppScreen.Settings, AppScreen.Devices, AppScreen.Bookmarks, AppScreen.PronunciationReports,
            AppScreen.Queue, AppScreen.Stats, AppScreen.Wrapped, AppScreen.Logs, AppScreen.NewChapters,
            AppScreen.NewChapterBook("fiction:7"),
        ) + SettingsCategory.entries.map { AppScreen.SettingsDetail(it) }
        val tester = StateRestorationTester(compose)
        lateinit var navigate: () -> Unit
        lateinit var latest: List<AppScreen>
        tester.setContent {
            var screens by rememberNavigationStack(session)
            navigate = { screens = stack }
            latest = screens
        }
        compose.runOnIdle(navigate)
        tester.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertEquals(stack.map { it.saveKey }, latest.map { it.saveKey })
            val detail = latest.filterIsInstance<AppScreen.Fiction>().single()
            assertTrue(detail.reload)
            assertNull(detail.fiction.description)
            assertTrue(latest.filterIsInstance<AppScreen.FictionEdit>().single().reload)
            assertEquals(stack, latest.withFiction(book))
        }
    }

    @Test
    fun `a direct account change resets the current screens even when usernames match`() {
        var current by mutableStateOf(session.copy(username = "Listener", userId = 1))
        lateinit var navigate: () -> Unit
        lateinit var latest: List<AppScreen>
        val edit = listOf(AppScreen.FictionEdit(book))
        compose.setContent {
            var screens by rememberNavigationStack(current)
            navigate = { screens = edit }
            latest = screens
        }
        compose.runOnIdle(navigate)
        compose.runOnIdle { current = current.copy(token = "rotated") }
        compose.runOnIdle {
            assertEquals(edit, latest)
            current = current.copy(serverUrl = "https://second.test", token = "second")
        }
        compose.runOnIdle { assertEquals(rootBackStack, latest) }
        compose.runOnIdle(navigate)
        compose.runOnIdle { current = current.copy(userId = 2, token = "third") }
        compose.runOnIdle { assertEquals(rootBackStack, latest) }
    }

    @Test
    fun `another login cannot inherit a pending screen`() {
        var current = session
        val tester = StateRestorationTester(compose)
        lateinit var navigate: () -> Unit
        lateinit var latest: List<AppScreen>
        tester.setContent {
            var screens by rememberNavigationStack(current)
            navigate = { screens = listOf(AppScreen.FictionEdit(book)) }
            latest = screens
        }
        compose.runOnIdle(navigate)
        compose.runOnIdle { current = session.copy(token = "another") }
        tester.emulateSavedInstanceStateRestore()
        compose.runOnIdle { assertEquals(rootBackStack, latest) }
    }
}
