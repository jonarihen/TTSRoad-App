package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.nav.AppRoot
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The stable chrome and compact-height coexistence introduced by #161. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h360dp")
class PrimaryNavigationLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `all four roots fit on a narrow phone and report the selected one`() {
        var selected: AppRoot? = null
        compose.setContent {
            TtsRoadTheme {
                PrimaryNavigationBar(
                    selected = AppRoot.Browse,
                    onSelect = { selected = it },
                )
            }
        }

        for (label in listOf("Home", "Browse", "Listening", "Settings")) {
            compose.onNodeWithText(label).assertIsDisplayed()
        }
        compose.onNodeWithText("Browse").assertIsSelected()
        compose.onNodeWithText("Listening").performClick()
        assertEquals(AppRoot.Listening, selected)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h320dp-land-mdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a short landscape screen keeps every tab in reach beside the top bar at large font`() {
        var selected by mutableStateOf(AppRoot.Browse)
        compose.setContent {
            TtsRoadTheme(readableText = true) {
                Row {
                    PrimaryNavigationRail(
                        selected = selected,
                        onSelect = { selected = it },
                        badges = mapOf(AppRoot.Listening to 250),
                    )
                    AppTopBar(
                        title = "TTSRoad",
                        canGoBack = false,
                        onBack = {},
                        onOpenNewChapters = {},
                        trailing = { Text("Pause") },
                    )
                }
            }
        }

        var bottom = 0f
        for (root in AppRoot.entries) {
            val tab = compose.onNodeWithText(root.label).assertIsDisplayed().assertWidthIsEqualTo(80.dp)
            // Check clipped bounds at mdpi so even the last tab is tappable without scrolling.
            val bounds = tab.fetchSemanticsNode().boundsInRoot
            assertTrue(root.label, bounds.top >= bottom && bounds.height >= 48f)
            bottom = bounds.bottom
        }
        compose.onNodeWithText("Browse").assertIsSelected()
        compose.onNodeWithTag("nav-badge", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("99+")
        compose.onNodeWithContentDescription("250 new chapters ready").performClick()
        compose.onNodeWithText("Listening").assertIsSelected()

        val bell = compose.onNodeWithContentDescription("New chapters").fetchSemanticsNode().boundsInRoot
        val pause = compose.onNodeWithText("Pause").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("The mini player follows the bell", pause.left >= bell.right)
    }

    @Test
    fun `the mini player sits above navigation at compact height`() {
        compose.setContent {
            TtsRoadTheme {
                AppBottomBar(
                    selected = AppRoot.Home,
                    onSelect = {},
                    miniPlayer = {
                        Box(modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Text("MINI PLAYER")
                        }
                    },
                )
            }
        }

        val mini = compose.onNodeWithText("MINI PLAYER").fetchSemanticsNode().boundsInRoot
        val home = compose.onNodeWithText("Home").fetchSemanticsNode().boundsInRoot
        assertTrue("mini player must be above primary navigation", mini.bottom <= home.top)
        compose.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun `the top bar has stable back and title chrome only`() {
        var backs = 0
        compose.setContent {
            TtsRoadTheme {
                AppTopBar(title = "Ashes", canGoBack = true, onBack = { backs++ })
            }
        }

        compose.onNodeWithText("Ashes").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
        compose.onNodeWithText("Player").assertDoesNotExist()
        compose.onNodeWithText("Settings").assertDoesNotExist()
    }

    @Test
    fun `Home opens updates with one tap and hides the bell on an unsupported server`() {
        var opened = 0
        var capable by mutableStateOf(true)
        compose.setContent {
            TtsRoadTheme {
                AppTopBar(
                    title = "TTSRoad",
                    home = true,
                    canGoBack = false,
                    onBack = {},
                    readyChapters = 1,
                    onOpenNewChapters = if (capable) ({ opened++ }) else null,
                )
            }
        }
        compose.onNodeWithContentDescription("1 new chapter ready")
            .assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, opened)
        compose.runOnIdle { capable = false }
        compose.onNodeWithContentDescription("1 new chapter ready").assertDoesNotExist()
        compose.onNodeWithContentDescription("New chapters").assertDoesNotExist()
    }

    @Test
    fun `the listening hub keeps local stats but hides unsupported server destinations`() {
        compose.setContent {
            TtsRoadTheme {
                ListeningScreenBody(
                    hasMedia = false,
                    hasHistory = false,
                    canOpenQueue = false,
                    canOpenBookmarks = false,
                    canOpenPronunciationReports = false,
                    canOpenLogs = false,
                )
            }
        }

        compose.onNodeWithText("Player").assertExists().assertIsNotEnabled()
        compose.onNodeWithText("Listening stats").assertExists()
        compose.onNodeWithText("Up next").assertDoesNotExist()
        compose.onNodeWithText("Bookmarks").assertDoesNotExist()
        compose.onNodeWithText("Pronunciation reports").assertDoesNotExist()
        compose.onNodeWithText("Server log").assertDoesNotExist()
        compose.onNodeWithText("New chapters").assertDoesNotExist()
    }

    @Test
    fun `all five content destinations moved from settings live in listening`() {
        compose.setContent {
            TtsRoadTheme {
                ListeningScreenBody(
                    hasMedia = true,
                    hasHistory = true,
                    canOpenQueue = true,
                    canOpenBookmarks = true,
                    canOpenPronunciationReports = true,
                    canOpenLogs = true,
                )
            }
        }

        for (destination in listOf(
            "Up next",
            "Bookmarks",
            "Listening stats",
            "Pronunciation reports",
            "Server log",
        )) {
            compose.onNodeWithText(destination).assertExists()
        }
    }

    @Test
    fun `new chapters appears only where the server can report them, and carries its count`() {
        compose.setContent {
            TtsRoadTheme {
                ListeningScreenBody(
                    hasMedia = false,
                    hasHistory = false,
                    canOpenQueue = false,
                    canOpenBookmarks = false,
                    canOpenPronunciationReports = false,
                    canOpenLogs = false,
                    canOpenNewChapters = true,
                    unreadNewChapters = 3,
                    readyNewChapters = 1,
                )
            }
        }

        // Converting chapters stay counted until they can be played, but apart from the playable
        // ones, so the row does not promise three things to listen to when there is one (#346).
        val updates = compose.onNodeWithText("New chapters").assertIsDisplayed()
        val player = compose.onNodeWithText("Player")
        assertTrue(updates.fetchSemanticsNode().boundsInRoot.bottom <= player.fetchSemanticsNode().boundsInRoot.top)
        compose.onNodeWithText("1 ready · 2 waiting").assertIsDisplayed()
    }

    @Test
    fun `listening tab wears a badge for playable new chapters only`() {
        var badges by mutableStateOf(mapOf(AppRoot.Listening to 0))
        compose.setContent {
            TtsRoadTheme {
                PrimaryNavigationBar(selected = AppRoot.Home, onSelect = {}, badges = badges)
            }
        }

        compose.onNodeWithTag("nav-badge", useUnmergedTree = true).assertDoesNotExist()

        compose.runOnIdle { badges = mapOf(AppRoot.Listening to 2) }
        compose.onNodeWithTag("nav-badge", useUnmergedTree = true).assertIsDisplayed()
            .assertTextEquals("2")
        compose.onNodeWithContentDescription("2 new chapters ready").assertExists()
        // The label still fits beside it on a narrow phone.
        compose.onNodeWithText("Listening").assertIsDisplayed()

        compose.runOnIdle { badges = mapOf(AppRoot.Listening to 250) }
        compose.onNodeWithTag("nav-badge", useUnmergedTree = true).assertTextEquals("99+")
    }

    @Test
    fun `the chapter summary separates ready from waiting`() {
        assertEquals("", chapterCountSummary(unread = 0, ready = 0))
        assertEquals("2 ready", chapterCountSummary(unread = 2, ready = 2))
        assertEquals("3 waiting", chapterCountSummary(unread = 3, ready = 0))
        assertEquals("1 ready · 2 waiting", chapterCountSummary(unread = 3, ready = 1))
        // Never more ready than open.
        assertEquals("1 ready", chapterCountSummary(unread = 1, ready = 4))
        // Beyond the server's 200-row page the counts still come through whole.
        assertEquals("240 ready · 110 waiting", chapterCountSummary(unread = 350, ready = 240))
    }

    @Test
    fun `new chapters wears no count when there is nothing waiting`() {
        compose.setContent {
            TtsRoadTheme {
                ListeningScreenBody(
                    hasMedia = false,
                    hasHistory = false,
                    canOpenQueue = false,
                    canOpenBookmarks = false,
                    canOpenPronunciationReports = false,
                    canOpenLogs = false,
                    canOpenNewChapters = true,
                    unreadNewChapters = 0,
                )
            }
        }

        compose.onNodeWithText("New chapters").assertExists()
        compose.onNodeWithText("New chapters (0)").assertDoesNotExist()
    }

    /**
     * The bar has to be a bar.
     *
     * It shipped in 0.14.0 measuring the full height of the window. Each tab was a `Column` with
     * `Spacer(Modifier.weight(1f))` above and below its label and only a `heightIn(min = 56.dp)`
     * to bound it — and a Column with a weighted child takes its *maximum* height constraint,
     * which in a Scaffold's `bottomBar` slot is the whole screen. The body's bottom inset then
     * became the height of the window and every destination was laid out off-screen, so the app
     * was four giant labels that appeared to do nothing when tapped.
     *
     * Every other test in this file passed throughout: they assert that labels are displayed and
     * that clicks arrive, and all of that is just as true of a bar that is 360 dp tall. Nothing
     * measured it, so nothing caught it.
     */
    @Test
    fun `the navigation bar is a bar, not the whole screen`() {
        compose.setContent {
            TtsRoadTheme {
                AppBottomBar(selected = AppRoot.Home, onSelect = {}, miniPlayer = null)
            }
        }

        // The window is 360 dp tall in this class's qualifiers, and at mdpi that is 360 px.
        val barPx = compose.onRoot().fetchSemanticsNode().size.height
        assertTrue("navigation bar is ${barPx}px tall on a 360px screen", barPx < 180)
    }

    /**
     * The other half of the same claim: a bar that collapses is as broken as one that fills the
     * screen, and a bound with no floor would be satisfied by zero.
     */
    @Test
    fun `the navigation bar still clears a 48 dp touch target`() {
        compose.setContent {
            TtsRoadTheme {
                AppBottomBar(selected = AppRoot.Home, onSelect = {}, miniPlayer = null)
            }
        }

        compose.onNodeWithText("Home").assertHeightIsAtLeast(48.dp)
    }
}
