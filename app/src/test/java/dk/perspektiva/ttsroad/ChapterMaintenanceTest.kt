package dk.perspektiva.ttsroad

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import dk.perspektiva.ttsroad.data.ChapterFilter
import dk.perspektiva.ttsroad.data.ChapterRepair
import dk.perspektiva.ttsroad.data.ChapterStatus
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.repairFor
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class ChapterMaintenanceTest {
    @get:Rule val compose = createComposeRule()
    private val ready = ChapterSummary(id = 7, fictionId = 1, title = "The Crossing", status = ChapterStatus.Done)

    @Test
    fun `listeners can repair errors while only admins can replace completed audio`() {
        assertNull(ready.repairFor(isAdmin = false))
        assertEquals(ChapterRepair.ReplaceAudio, ready.repairFor(isAdmin = true))
        for (admin in listOf(false, true)) {
            val failure = ready.copy(status = ChapterStatus.Error)
            assertEquals(ChapterRepair.RetryFailure, failure.repairFor(admin))
            assertNull(failure.copy(excluded = true).repairFor(admin))
            assertNull(ready.copy(status = ChapterStatus.Pending).repairFor(admin))
            assertNull(ready.copy(status = ChapterStatus.Processing).repairFor(admin))
            assertNull(ready.copy(status = null).repairFor(admin))
        }
    }

    @Test
    fun `shared changes identify the affected audience and do nothing on cancellation`() {
        val current = mutableStateOf<ChapterChange?>(null)
        val accepted = mutableListOf<ChapterChange>()
        compose.setContent {
            TtsRoadTheme {
                current.value?.let { change ->
                    ChapterChangeDialog(
                        change = change,
                        onDismiss = { current.value = null },
                        onConfirm = { accepted += change; current.value = null },
                    )
                }
            }
        }
        val replace = ChapterChange.Replace(ready)
        listOf(replace, ChapterChange.Exclude(ready), ChapterChange.Filter("Book A")).forEach { change ->
            current.value = change
            compose.onNodeWithText(change.title).assertIsDisplayed()
            compose.onNodeWithText(if (change === replace) "while the server converts" else "every listener",
                substring = true).assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText(change.title).assertDoesNotExist()
            assertEquals(0, accepted.size)
        }
        current.value = replace
        compose.onNodeWithText("Convert again").performClick()
        assertEquals(listOf(replace), accepted)
    }

    @Test
    fun `the excluded collection is opt in and offers only restoration`() {
        val admin = mutableStateOf(false)
        val open = mutableStateOf(false)
        val finish = CompletableDeferred<Unit>()
        val skipped = ready.copy(id = 8, chapterNumber = 31.0, title = "Announcement", excluded = true)
        val manual = ready.copy(excluded = true)
        val excluded = mutableListOf(skipped, manual)
        val sent = mutableListOf<Int>()
        compose.setContent {
            TtsRoadTheme {
                if (open.value) {
                    ExcludedChaptersSheet(
                        load = { excluded.toList() },
                        include = { id ->
                            sent += id
                            finish.await()
                            excluded.removeAll { it.resolvedChapterId == id }
                        },
                        onDismiss = { open.value = false },
                    )
                } else {
                    ChapterListControls(
                        filter = ChapterFilter.All,
                        ascending = true,
                        showJumpToCurrent = false,
                        query = "",
                        onQuery = {},
                        onFilter = {},
                        onToggleSort = {},
                        onJumpToCurrent = {},
                        onShowExcluded = if (admin.value) ({ open.value = true }) else null,
                    )
                }
            }
        }
        compose.onNodeWithText("Excluded chapters").assertDoesNotExist()
        admin.value = true
        compose.onNodeWithText("Excluded chapters").performClick()
        compose.onNodeWithText("Find an excluded chapter").performTextReplacement("31")
        compose.onNodeWithText("Announcement").assertIsDisplayed()
        compose.onNodeWithText("Play").assertDoesNotExist()
        compose.onNodeWithText("Mark all as played").assertDoesNotExist()
        compose.onNodeWithText("Include this chapter").assertIsEnabled().performClick()
        compose.onNodeWithText("Including…").assertIsNotEnabled()
        assertEquals(listOf(8), sent)
        finish.complete(Unit)
        compose.onNodeWithText("Included “Announcement” for everyone.").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Excluded chapters").performClick()
        compose.onNodeWithText("Announcement").assertDoesNotExist()
        compose.onNodeWithText("The Crossing").assertIsDisplayed()
        compose.onNodeWithText("Include this chapter").performClick()
        compose.onNodeWithText("No excluded chapters.").assertIsDisplayed()
        assertEquals(listOf(8, 7), sent)
    }
}
