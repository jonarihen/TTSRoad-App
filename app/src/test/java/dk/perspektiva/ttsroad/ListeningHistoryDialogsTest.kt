package dk.perspektiva.ttsroad

import androidx.compose.ui.test.assertIsEnabled
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.PlaybackInfo
import dk.perspektiva.ttsroad.player.PlaybackHistoryStore
import dk.perspektiva.ttsroad.player.SleepCompletion
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class ListeningHistoryDialogsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 1.5f)
    fun `a different book is unchecked and no chapter resets until confirmed`() {
        val first = SleepCompletion(1, "First book", 10, "One", setOf(1L), startingBook = true)
        val second = SleepCompletion(2, "Second book", 20, "Two", setOf(3L), startingBook = false)
        val reset = mutableListOf<SleepCompletion>()
        var kept = false
        compose.setContent {
            TtsRoadTheme {
                SleepCompletionDialog(
                    listOf(first, second),
                    onDismiss = { kept = true },
                    onConfirm = { reset.addAll(it) },
                )
            }
        }
        compose.onNodeWithText("Reset (1)").assertIsEnabled()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        compose.onNodeWithText("First book").assertIsOn()
        compose.onNodeWithText("One").performClick()
        compose.onNodeWithText("Reset (0)").assertIsNotEnabled()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        compose.onNodeWithText("Second book").assertIsOff()
        compose.onNodeWithText("Two").performClick()
        compose.onNodeWithText("Keep all").performClick()
        assertTrue(kept)
        assertTrue(reset.isEmpty())
        compose.onNodeWithText("Reset (1)").performClick()
        assertEquals(listOf(second), reset)
    }

    @Test
    fun `clear states the local count age and impact before deletion`() {
        val history = PlaybackHistoryStore(ApplicationProvider.getApplicationContext())
        history.clear()
        val now = System.currentTimeMillis()
        repeat(42) { hour ->
            history.record(now - (41 - hour) * 3_600_000L, "chapter:1", 1, 1, "C", "Book", hour * 10_000L)
        }
        var dismissed = false
        val count = history.snapshots.value.size
        compose.setContent {
            TtsRoadTheme {
                ClearHistoryDialog(count, onDismiss = { dismissed = true }, onConfirm = history::clear)
            }
        }
        for (detail in listOf("42 saved positions", "three days", "Today", "Recent history", "Server history")) {
            compose.onNodeWithText(detail, substring = true).assertExists()
        }
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(dismissed)
        assertEquals(42, history.snapshots.value.size)
        compose.onNodeWithText("Clear").performClick()
        assertTrue(history.snapshots.value.isEmpty())
    }

    @Test
    fun `a range names both counts and preserves partially heard chapters on reset`() {
        val chapters = listOf(
            ChapterSummary(id = 1, displayNumber = 1.0, playback = PlaybackInfo(isPlayed = true)),
            ChapterSummary(id = 2, displayNumber = 2.0, playback = PlaybackInfo(positionSeconds = 120.0)),
            ChapterSummary(id = 3, displayNumber = 3.0),
        )
        val marks = mutableListOf<Pair<List<Int>, Boolean>>()
        compose.setContent {
            TtsRoadTheme {
                ChapterRangeDialog(chapters, "1", onDismiss = {}) { ids, played -> marks += ids to played }
            }
        }
        compose.onNodeWithText("Played").assertIsNotEnabled()
        compose.onNodeWithText("To chapter").performTextReplacement("3")
        compose.onNodeWithText("2 to mark played · 1 to mark unplayed").assertExists()
        compose.onNodeWithText("Unplayed").performClick()
        compose.onNodeWithText("Played").performClick()
        assertEquals(listOf(listOf(1) to false, listOf(2, 3) to true), marks)
        compose.onNodeWithText("From chapter").performTextReplacement("2")
        compose.onNodeWithText("Unplayed").assertIsNotEnabled()
    }
}
