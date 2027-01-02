package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.QueueItem
import dk.perspektiva.ttsroad.data.QueueWhenEmptyContinue
import dk.perspektiva.ttsroad.data.QueueWhenEmptyStop
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class QueueUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `queue row action buttons have 48dp touch targets without overlapping`() {
        val item = QueueItem(
            id = 1,
            chapterId = 10,
            fictionId = 2,
            chapterTitle = "A Very Long Chapter Title That Fits Over Two Lines On Narrow Devices Easily",
            fictionTitle = "A Super Long Fiction Title",
        )
        compose.setContent {
            TtsRoadTheme {
                QueueRow(
                    item = item,
                    position = 1,
                    onMoveUp = {},
                    onMoveDown = {},
                    onRemove = {},
                    onPlay = {},
                )
            }
        }

        val actions = listOf("Move up", "Move down", "Remove from queue")
        val bounds = actions.map { desc ->
            val node = compose.onNodeWithContentDescription(desc)
            node.assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
            desc to node.getUnclippedBoundsInRoot()
        }

        for (i in bounds.indices) {
            for (j in i + 1 until bounds.size) {
                val b1 = bounds[i].second
                val b2 = bounds[j].second
                val overlaps = b1.left < b2.right && b1.right > b2.left && b1.top < b2.bottom && b1.bottom > b2.top
                assertFalse("action buttons overlap: ${bounds[i].first} and ${bounds[j].first}", overlaps)
            }
        }
    }

    @Test
    fun `QueueWhenEmptyCard disabled state disables choice options`() {
        var selected: String? = null
        compose.setContent {
            TtsRoadTheme {
                QueueWhenEmptyCard(
                    value = QueueWhenEmptyStop,
                    enabled = false,
                    onSelect = { selected = it },
                )
            }
        }

        compose.onNodeWithText("Stop").assertIsNotEnabled()
        compose.onNodeWithText("Keep going").assertIsNotEnabled()

        compose.onNodeWithText("Keep going").performClick()
        assertEquals(null, selected)
    }

    @Test
    fun `QueueWhenEmptyCard enabled state allows selection`() {
        var selected: String? = null
        compose.setContent {
            TtsRoadTheme {
                QueueWhenEmptyCard(
                    value = QueueWhenEmptyStop,
                    enabled = true,
                    onSelect = { selected = it },
                )
            }
        }

        compose.onNodeWithText("Keep going").assertIsEnabled().performClick()
        assertEquals(QueueWhenEmptyContinue, selected)
    }

    @Test
    fun `the drag handle arrows and talkback reorder but only explicit play starts audio`() {
        val actions = mutableListOf<List<Int>>()
        val played = mutableListOf<Int>()
        val first = QueueItem(
            id = 1, fictionId = 2, chapterId = 10, chapterTitle = "One",
            positionSeconds = 120.0, audioDuration = 600.0,
        )
        compose.setContent {
            TtsRoadTheme {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    QueueRows(
                        items = listOf(first, first.copy(id = 2, chapterId = 11, chapterTitle = "Two", positionSeconds = 0.0)),
                        isBusy = false, onReorder = { actions.add(it) }, onRemove = {},
                        onPlay = { played.add(it.chapterId) },
                    )
                }
            }
        }
        compose.onNodeWithText("Resume at 2:00 of 10:00", ignoreCase = true).assertIsDisplayed()
        val handle = compose.onAllNodesWithContentDescription("Drag to reorder")[0]
        handle.assertHasNoClickAction()
        handle.performTouchInput { click() }
        handle.performTouchInput {
            down(center)
            moveBy(Offset(0f, height * 3f))
            cancel()
        }
        compose.waitForIdle()
        assertEquals(emptyList<List<Int>>(), actions)
        handle.performTouchInput {
            down(center)
            moveBy(Offset(0f, height * 3f))
            moveBy(Offset(0f, height.toFloat()))
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(listOf(2, 1)), actions)
        compose.onAllNodesWithContentDescription("Move down")[0].performClick()
        val moveDown = handle.fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        compose.runOnIdle { moveDown.action() }
        assertEquals(List(3) { listOf(2, 1) }, actions)
        assertEquals(emptyList<Int>(), played)
        compose.onNodeWithContentDescription("Play One").performClick()
        assertEquals(listOf(10), played)
    }

    @Test
    fun `a missing row id disables editing without crashing or blocking play`() {
        val played = mutableListOf<Int>()
        compose.setContent {
            TtsRoadTheme {
                Column {
                    QueueRows(
                        items = listOf(QueueItem(chapterId = 11, fictionId = 2, chapterTitle = "One")),
                        isBusy = false, onReorder = { error("unexpected edit") }, onRemove = { error("unexpected edit") },
                        onPlay = { played.add(it.chapterId) },
                    )
                }
            }
        }
        compose.onNodeWithText("Refresh Up Next before editing this queue.", ignoreCase = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove from queue").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Drag to reorder").assertDoesNotExist()
        compose.onNodeWithContentDescription("Play One").performClick()
        assertEquals(listOf(11), played)
    }

    @Test
    fun `a failed action stays visible after scrolling to the last row`() {
        compose.setContent {
            TtsRoadTheme {
                FeedbackColumn(PaddingValues(), "Could not remove the chapter", {}) {
                    repeat(100) { Text("Chapter $it") }
                }
            }
        }
        compose.onNodeWithText("Chapter 99").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Could not remove the chapter", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun `a draggable row has a 48dp handle, and the arrows stay for non-gesture users`() {
        compose.setContent {
            TtsRoadTheme {
                QueueRow(
                    dragHandle = androidx.compose.ui.Modifier,
                    item = QueueItem(id = 1, chapterId = 10, fictionId = 2, chapterTitle = "Ch 1"),
                    position = 1,
                    onMoveUp = {},
                    onMoveDown = {},
                    onRemove = {},
                    onPlay = {},
                )
            }
        }

        compose.onNodeWithContentDescription("Drag to reorder")
            .assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription("Move up").assertIsDisplayed()
    }
}
