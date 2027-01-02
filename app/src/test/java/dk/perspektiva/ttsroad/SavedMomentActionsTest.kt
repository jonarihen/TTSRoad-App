package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.Bookmark
import dk.perspektiva.ttsroad.data.PronunciationReport
import dk.perspektiva.ttsroad.player.HistorySnapshot
import dk.perspektiva.ttsroad.player.bookmarkMarkers
import dk.perspektiva.ttsroad.player.jumpBackTo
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
class SavedMomentActionsTest {
    @get:Rule val compose = createComposeRule()

    private val early = Bookmark(id = 1, chapterId = 12, positionSeconds = 120.125, label = "A")
    private val late = early.copy(id = 2, positionSeconds = 1_080.5, label = "B")

    @Test
    fun `bookmarks without text reload a cold queue at distinct exact positions in the same chapter`() {
        val played = mutableListOf<HistorySnapshot>()
        compose.setContent {
            TtsRoadTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    FictionBookmarksSection(
                        listOf(early, late),
                        fictionId = 7,
                        onOpen = null,
                        onPlay = { target ->
                            jumpBackTo(target, seekInQueue = { _, _ -> false }, connected = false, reload = { played.add(it) })
                        },
                    )
                }
            }
        }
        compose.onNodeWithText("Open text").assertDoesNotExist()
        for (time in listOf("2:00", "18:00")) {
            compose.onNode(hasClickAction() and hasText("Play from $time"))
                .performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
            compose.waitForIdle()
        }
        assertEquals(listOf(120_125L, 1_080_500L), played.map { it.positionMs })
        assertTrue(played.all { it.fictionId == 7 && it.mediaId == "chapter:12" })
    }

    @Test
    fun `report offers a separate text action and retries a failed play in another book`() {
        val report = PronunciationReport(id = 2, chapterId = 9, fictionId = 21, positionSeconds = 120.875)
        val played = mutableListOf<HistorySnapshot>()
        var opened = 0
        compose.setContent {
            TtsRoadTheme {
                PronunciationReportCard(
                    report,
                    onPlay = { played += it; if (played.size == 1) "Offline" else null },
                    onOpen = { opened++ },
                    onDelete = null,
                )
            }
        }
        compose.onNodeWithText("Open text").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(played.isEmpty())
        compose.onNodeWithText("Play from 2:00").performClick()
        compose.onNodeWithText("Offline").assertIsDisplayed()
        compose.onNodeWithText("Play from 2:00").performClick()
        compose.onNodeWithText("Offline").assertDoesNotExist()
        assertEquals(1, opened)
        assertEquals(listOf(report.savedMoment(), report.savedMoment()), played)
        assertTrue(played.all { it.fictionId == 21 && it.positionMs == 120_875L })
    }

    @Test
    fun `overlapping player markers have distinct accessible actions and exact seeks`() {
        val marks = bookmarkMarkers(
            listOf(early, late.copy(positionSeconds = 120.875)), chapterId = 12, durationMs = 1_800_000L,
        )
        val seeks = mutableListOf<Long>()
        compose.setContent { TtsRoadTheme { BookmarkMarkerLane(marks) { seeks += it } } }
        val lane = compose.onNodeWithContentDescription("2 bookmarks in this chapter").fetchSemanticsNode()
        val actions = lane.config[SemanticsActions.CustomActions]
        assertEquals(2, actions.map { it.label }.toSet().size)
        assertTrue(actions.all { "2:00" in it.label })
        compose.runOnIdle { actions.forEach { assertTrue(it.action()) } }
        assertEquals(listOf(120_125L, 120_875L), seeks)
    }
}
