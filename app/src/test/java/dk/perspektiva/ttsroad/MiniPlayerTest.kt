package dk.perspektiva.ttsroad

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class MiniPlayerTest {
    @get:Rule val compose = createComposeRule()

    private val state = PlayerUiState(
        hasMedia = true,
        title = "Chapter 42 · The long road across the hills",
        fictionTitle = "The Clockwork Forest and the Lake of Forgotten Songs",
        positionMs = 15_000L,
        durationMs = 90_000L,
    )

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a long title stays compact without taking space from rewind or pause`() {
        val actions = mutableListOf<String>()
        compose.setContent {
            TtsRoadTheme {
                MiniPlayerContent(
                    state = state.copy(waitingForAudio = true),
                    skipIntervalMs = 15_000L,
                    onExpand = { actions += "open" },
                    onSkipBack = { actions += "back" },
                    onTogglePlayPause = { actions += "pause" },
                    onRetry = {},
                    onOpenGapBook = null,
                )
            }
        }

        for (text in listOf(state.title, requireNotNull(state.fictionTitle))) {
            val node = compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            assertTrue(node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true)
            assertEquals(1, layouts.single().lineCount)
            if (text == state.title) {
                val visible = layouts.single().getLineEnd(0, visibleEnd = true)
                assertTrue("The chapter number must be visible", visible >= "Chapter 42".length)
            }
        }
        val open = compose.onNodeWithText(state.title).assertHeightIsAtLeast(48.dp)
        val rewind = compose.onNodeWithContentDescription("Back 15s")
        val pause = compose.onNodeWithContentDescription("Pause").assert(hasStateDescription("Buffering"))
        val targets = listOf(open, rewind, pause).map {
            it.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        }
        assertTrue(targets[0].right <= targets[1].left)
        assertTrue(targets[1].right <= targets[2].left)
        assertTrue(targets[2].right <= 320.dp)
        open.performClick()
        rewind.performClick()
        pause.performClick()
        assertEquals(listOf("open", "back", "pause"), actions)
    }

    @Test
    fun `a gap opens the book and keeps retry reserved for stream failures`() {
        var opened = 0
        compose.setContent {
            TtsRoadTheme {
                MiniPlayerContent(
                    state = state.copy(error = "Chapter 43 is not downloaded.", offlineGapChapterId = 43),
                    skipIntervalMs = 30_000L,
                    onExpand = {},
                    onSkipBack = {},
                    onTogglePlayPause = {},
                    onRetry = { error("Offline gaps need a book, not a stream retry") },
                    onOpenGapBook = { opened++ },
                )
            }
        }
        compose.onNodeWithText("Chapter 43 is not downloaded.").assertIsDisplayed()
        compose.onNodeWithText("Retry").assertDoesNotExist()
        compose.onNodeWithText("Open book").performClick()
        assertEquals(1, opened)
    }
}
