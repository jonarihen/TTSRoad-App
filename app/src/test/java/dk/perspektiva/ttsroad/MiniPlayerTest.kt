package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h320dp-land")
    fun `the inline player keeps both titles and playback controls in the top bar`() {
        val actions = mutableListOf<String>()
        compose.setContent {
            TtsRoadTheme {
                Box(Modifier.width(360.dp).testTag("inline-player")) {
                    MiniPlayerContent(
                        state = state.copy(waitingForAudio = true),
                        skipIntervalMs = 15_000L,
                        onExpand = { actions += "open" },
                        onSkipBack = { actions += "back" },
                        onTogglePlayPause = { actions += "pause" },
                        onRetry = {},
                        onOpenGapBook = null,
                        inline = true,
                    )
                }
            }
        }
        val bar = compose.onNodeWithTag("inline-player").getUnclippedBoundsInRoot()
        assertTrue(bar.height in 60.dp..66.dp)
        compose.onNodeWithText(requireNotNull(state.fictionTitle)).assertIsDisplayed()
        val open = compose.onNodeWithText(state.title)
        assertEquals("Open player", open.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        open.performClick()
        compose.onNodeWithContentDescription("Back 15s").performClick()
        compose.onNodeWithContentDescription("Pause").assert(hasStateDescription("Buffering")).performClick()
        assertEquals(listOf("open", "back", "pause"), actions)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h320dp-land", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `inline recovery keeps the chapter number and all four targets at double text size`() {
        val actions = mutableListOf<String>()
        val failure = "The audio connection was interrupted."
        val gap = "Chapter 43 is not downloaded."
        var current by mutableStateOf(state.copy(error = failure))
        compose.setContent {
            TtsRoadTheme(readableText = true) {
                Box(Modifier.width(260.dp).testTag("inline-player")) {
                    MiniPlayerContent(
                        state = current,
                        skipIntervalMs = 30_000L,
                        onExpand = { actions += "open" },
                        onSkipBack = { actions += "back" },
                        onTogglePlayPause = { actions += "play" },
                        onRetry = { actions += "retry" },
                        onOpenGapBook = if (current.offlineGapChapterId != null) ({ actions += "book" }) else null,
                        inline = true,
                    )
                }
            }
        }
        val bar = compose.onNodeWithTag("inline-player").getUnclippedBoundsInRoot()
        assertTrue(bar.height in 60.dp..66.dp)
        val title = compose.onNodeWithText("#42", substring = true, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        assertTrue(title.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true)
        assertTrue(layouts.single().getLineEnd(0, visibleEnd = true) >= "#42".length)
        val targets = listOf(
            compose.onNodeWithContentDescription("${state.title}, ${state.fictionTitle}"),
            compose.onNodeWithContentDescription("Retry").assert(hasStateDescription(failure)),
            compose.onNodeWithContentDescription("Back 30s"),
            compose.onNodeWithContentDescription("Play"),
        )
        var edge = bar.left
        for (target in targets) {
            val bounds = target.assertIsDisplayed().assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
            assertTrue(bounds.left >= edge && bounds.right <= bar.right)
            assertTrue(bounds.top >= bar.top && bounds.bottom <= bar.bottom)
            edge = bounds.right
            target.performClick()
        }
        compose.runOnIdle { current = state.copy(error = gap, offlineGapChapterId = 43, durationMs = 0L) }
        compose.onNodeWithContentDescription("Retry").assertDoesNotExist()
        compose.onNodeWithContentDescription("Open book").assert(hasStateDescription(gap))
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(compose.onNodeWithTag("inline-player").getUnclippedBoundsInRoot().height in 60.dp..66.dp)
        assertEquals(listOf("open", "retry", "back", "play", "book"), actions)
    }
}
