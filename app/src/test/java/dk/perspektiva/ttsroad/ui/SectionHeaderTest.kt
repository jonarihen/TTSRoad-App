package dk.perspektiva.ttsroad.ui

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Visible and accessible headings with room for their actions on narrow phones. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class SectionHeaderTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the title keeps its written case without an ordinal`() {
        compose.setContent {
            TtsRoadTheme { SectionHeader(title = "2 bookmarks") }
        }

        compose.onNodeWithText("§ BM").assertDoesNotExist()
        compose.onNodeWithText("2 bookmarks").assertIsDisplayed()
    }

    @Test
    fun `a header with no action draws no button`() {
        compose.setContent {
            TtsRoadTheme { SectionHeader(title = "Nothing queued") }
        }

        // Both halves of the pair are required before anything clickable appears, so a screen that
        // passes a label and forgets the lambda gets a plain header rather than a dead button.
        val clickable = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertEquals(0, clickable.size)
    }

    @Test
    fun `the trailing action reports taps`() {
        var taps = 0
        compose.setContent {
            TtsRoadTheme {
                SectionHeader(

                    title = "Continue listening",
                    actionLabel = "Refresh",
                    onAction = { taps++ },
                )
            }
        }

        compose.onNodeWithText("Refresh").assertIsDisplayed().performClick()

        assertEquals(1, taps)
    }

    @Test
    fun `the trailing action is a full touch target`() {
        // #104's rule applied to a control that predates it: Material's TextButton stops at 40 dp,
        // and this one sits at the top of a scrolling list, where a near-miss scrolls the page
        // instead of refreshing it. Matched on the clickable node rather than on the glyph — the
        // label inside a 48 dp button reports the label's bounds, not the button's.
        compose.setContent {
            TtsRoadTheme {
                SectionHeader(

                    title = "Continue listening",
                    actionLabel = "Refresh",
                    onAction = {},
                )
            }
        }

        compose.onNode(hasClickAction()).assertHeightIsAtLeast(MinTouchTargetSize)
    }

    @Test
    fun `a long title does not push the action off a narrow screen`() {
        // 320 dp, a title that cannot fit beside anything, and an action that still has to be
        // reachable. assertIsDisplayed is the assertion that cares: it distinguishes
        // composed-and-visible from composed-and-clipped, which is the failure mode here.
        compose.setContent {
            TtsRoadTheme {
                SectionHeader(

                    title = "A fiction title long enough to need the whole width and then some",
                    actionLabel = "Browse all",
                    onAction = {},
                )
            }
        }

        compose.onNodeWithText("Browse all").assertIsDisplayed()
    }
}
