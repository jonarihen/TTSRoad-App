package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.PlaybackInfo
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.download.ChapterDownloadState
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * #356: "Queue first", "Add to queue", "Mark all previous" and "Convert again" were behind an
 * unlabelled long press on the chapter row. The press is now named, and a ⋮ button opens the same
 * sheet without a gesture, including on the smallest phones.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class ChapterRowActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `a numbered title is not repeated and distinct display numbers survive`() {
        assertEquals(null, chapter.numberOutsideTitle())
        assertEquals("12", chapter.copy(title = "Chapter 123").numberOutsideTitle())
        assertEquals("12", chapter.copy(title = "Chapter 12.5").numberOutsideTitle())
        assertEquals("12", chapter.copy(title = "A Long Night").numberOutsideTitle())
    }

    @Test
    fun `the long press says what it opens`() {
        renderRow(onLongPress = {})

        val longClick = compose.onNodeWithText(chapter.resolvedTitle, substring = true)
            .fetchSemanticsNode().config[SemanticsActions.OnLongClick]
        assertEquals("Chapter actions", longClick.label)
    }

    @Test
    fun `the overflow button opens the same actions as the long press`() {
        var opened = 0
        renderRow(onLongPress = { opened++ })

        compose.onNodeWithContentDescription("Chapter actions")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(1, opened)
    }

    @Test
    fun `a row with no actions offers no overflow`() {
        renderRow(onLongPress = null)

        compose.onAllNodes(hasContentDescription("Chapter actions")).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `a 320 dp phone keeps the named long press and exposes its button too`() {
        var opened = 0
        renderRow(onLongPress = { opened++ }, withReader = true)

        compose.onNodeWithContentDescription("Chapter actions")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, opened)
        val longClick = compose.onNodeWithText(chapter.resolvedTitle, substring = true)
            .fetchSemanticsNode().config[SemanticsActions.OnLongClick]
        assertEquals("Chapter actions", longClick.label)
    }

    @Test
    fun `the overflow overlaps no other action and leaves the title room`() {
        renderRow(onLongPress = {})

        val names = listOf("Download for offline", "Mark played", "Play", "Chapter actions")
        val bounds = names.map { name ->
            name to compose.onNodeWithContentDescription(name).getUnclippedBoundsInRoot()
                .let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }
        }
        for ((firstName, first) in bounds) {
            for ((secondName, second) in bounds) {
                if (firstName == secondName) continue
                assertFalse("$firstName overlaps $secondName", first.overlaps(second))
            }
        }
        val title = compose.onNodeWithText(chapter.resolvedTitle, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val play = compose.onNodeWithContentDescription("Play").getUnclippedBoundsInRoot()
        val more = compose.onNodeWithContentDescription("Chapter actions").getUnclippedBoundsInRoot()
        assertTrue("title overlaps Play", title.left >= play.right)
        assertTrue("title overlaps More", title.right <= more.left)
        assertTrue("title has too little space", more.left - play.right >= 216.dp)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w384dp-h768dp")
    fun `a chapter with read along has room for its title and every action`() {
        renderRow(onLongPress = {}, withReader = true)

        val node = compose.onNodeWithText(chapter.resolvedTitle, useUnmergedTree = true)
        val title = node.getUnclippedBoundsInRoot()
        // Check the available width, independent of how wide the test font draws this title.
        val layouts = mutableListOf<TextLayoutResult>()
        val measure = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action
        assertTrue(measure?.invoke(layouts) == true)
        val layout = layouts.single().layoutInput
        assertTrue(with(layout.density) { layout.constraints.maxWidth.toDp() >= 240.dp })
        val names = listOf("Read along", "Download for offline", "Mark played", "Play", "Chapter actions")
        for (name in names) {
            val rect = compose.onNodeWithContentDescription(name)
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
            assertTrue(
                "$name covers the title",
                rect.top >= title.bottom || rect.right <= title.left || rect.left >= title.right,
            )
            assertTrue("$name goes off screen", rect.left >= 16.dp && rect.right <= 368.dp)
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 2f)
    fun `a saved played chapter keeps all five actions distinct at large text`() {
        var marked: Boolean? = null
        var opened = 0
        compose.setContent {
            TtsRoadTheme {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    ChapterRow(
                        chapter = chapter.copy(playback = PlaybackInfo(isPlayed = true)),
                        fiction = null,
                        onPlay = {},
                        onMarkPlayed = { marked = it },
                        onLongPress = { opened++ },
                        onToggleDownload = {},
                        onOpenReader = {},
                        download = ChapterDownload(ChapterDownloadState.Downloaded),
                    )
                }
            }
        }
        val controls = listOf("Read along", "Delete download", "Mark unplayed", "Play", "Chapter actions")
        val bounds = controls.map { name ->
            val rect = compose.onNodeWithContentDescription(name)
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
            assertTrue("$name leaves the row", rect.left >= 16.dp && rect.right <= 304.dp)
            Rect(rect.left.value, rect.top.value, rect.right.value, rect.bottom.value)
        }
        bounds.forEachIndexed { index, rect ->
            assertFalse("Overlapping ${controls[index]}", bounds.drop(index + 1).any { it.overlaps(rect) })
        }
        compose.onNodeWithContentDescription("Mark unplayed").performClick()
        assertEquals(false, marked)
        compose.onNodeWithContentDescription("Chapter actions").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `an outdated copy offers an update instead of removal`() {
        var updated = 0
        compose.setContent {
            TtsRoadTheme {
                ChapterRow(
                    chapter = chapter,
                    fiction = null,
                    onPlay = {},
                    onToggleDownload = { updated++ },
                    download = ChapterDownload(ChapterDownloadState.Downloaded),
                    isStale = true,
                )
            }
        }
        compose.onNodeWithContentDescription("Delete download").assertDoesNotExist()
        compose.onNodeWithContentDescription("Update download").performClick()
        assertEquals(1, updated)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 1.5f)
    fun `the full action sheet scrolls from the queue to the final admin action`() {
        var deletes = 0
        compose.setContent {
            TtsRoadTheme {
                ChapterBulkSheet(
                    chapter = chapter,
                    previousIds = emptyList(),
                    allIds = listOf(1, 2),
                    playedIds = listOf(3, 4),
                    onDismiss = {},
                    onMark = {},
                    fromHereIds = listOf(1, 2),
                    onMarkUnplayed = {},
                    onMarkRange = {},
                    onQueue = {},
                    onRetry = {},
                    onSetExcluded = {},
                    onDelete = { deletes++ },
                )
            }
        }
        compose.onNodeWithText("Queue first").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Mark all previous as played").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Delete this chapter").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, deletes)
    }

    private fun renderRow(onLongPress: (() -> Unit)?, withReader: Boolean = false) {
        compose.setContent {
            TtsRoadTheme {
                // The fiction screen's own horizontal padding, so the width is the real one.
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ChapterRow(
                        chapter = chapter,
                        fiction = null,
                        onPlay = {},
                        onMarkPlayed = {},
                        onLongPress = onLongPress,
                        onToggleDownload = {},
                        onOpenReader = if (withReader) ({}) else null,
                    )
                }
            }
        }
    }

    private companion object {
        val chapter = ChapterSummary(
            id = 1,
            fictionId = 7,
            title = "Chapter 12: A Long Enough Title To Take The Width",
            displayNumber = 12.0,
            status = "ready",
            audio = AudioInfo(url = "https://example.invalid/audio/12.mp3"),
            playback = PlaybackInfo(positionSeconds = 30.0),
        )
    }
}
