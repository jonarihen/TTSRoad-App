package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.nav.AppRoot
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Measure the actual space left for the screen with a real mini player and navigation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w640dp-h320dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoadScaffoldTest {
    @get:Rule val compose = createComposeRule()

    private val taps = mutableListOf<String>()

    private fun render() {
        compose.setContent {
            TtsRoadTheme {
                RoadScaffold(
                    title = "New chapters",
                    home = false,
                    canGoBack = true,
                    onBack = { taps += "back" },
                    selected = AppRoot.Listening,
                    onSelect = { taps += it.label },
                    readyChapters = 20,
                    onOpenNewChapters = null,
                    miniPlayer = { inline ->
                        MiniPlayerContent(
                            state = PlayerUiState(
                                hasMedia = true, title = "Chapter 42", fictionTitle = "The Clockwork Forest",
                                isPlaying = true, durationMs = 80_000L, positionMs = 30_000L,
                            ),
                            inline = inline,
                            skipIntervalMs = 30_000L,
                            onExpand = { taps += "expand" },
                            onSkipBack = {},
                            onTogglePlayPause = { taps += "pause" },
                            onRetry = {},
                            onOpenGapBook = null,
                        )
                    },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        Box(Modifier.fillMaxSize().testTag("book-list"))
                    }
                }
            }
        }
    }

    @Test
    fun `landscape leaves room for books and keeps navigation and playback on screen`() {
        render()
        val body = compose.onNodeWithTag("book-list")
            .assertWidthIsAtLeast(500.dp).assertHeightIsAtLeast(190.dp).getUnclippedBoundsInRoot()
        val tab = compose.onNodeWithText("Listening").assertIsSelected()
        assertTrue(tab.getUnclippedBoundsInRoot().right <= body.left)
        val pause = compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
        assertTrue(pause.getUnclippedBoundsInRoot().bottom <= body.top)
        pause.performClick()
        compose.onNodeWithText("Browse").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("pause", "Browse", "back"), taps)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp-port-mdpi")
    fun `portrait keeps the full content width above the player and tabs`() {
        render()
        val body = compose.onNodeWithTag("book-list")
            .assertWidthIsAtLeast(320.dp).assertHeightIsAtLeast(360.dp).getUnclippedBoundsInRoot()
        val pause = compose.onNodeWithContentDescription("Pause").assertIsDisplayed().getUnclippedBoundsInRoot()
        val tab = compose.onNodeWithText("Listening").assertIsSelected().getUnclippedBoundsInRoot()
        assertTrue(body.bottom <= pause.top && pause.bottom <= tab.top)
        compose.onNodeWithText("Chapter 42").performClick()
        assertEquals(listOf("expand"), taps)
    }
}
