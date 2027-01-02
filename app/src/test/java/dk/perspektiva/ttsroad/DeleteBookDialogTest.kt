package dk.perspektiva.ttsroad

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.FictionDeletionPreview
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SourceType
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 2f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeleteBookDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `portrait keeps both buttons and a scrollable warning with the file preview`() {
        checkWarning(neverAgain = false)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h320dp-land", fontScale = 2f)
    fun `landscape keeps both buttons and a scrollable warning for never again`() {
        checkWarning(neverAgain = true)
    }

    private fun checkWarning(neverAgain: Boolean) {
        val preview = CompletableDeferred<FictionDeletionPreview?>()
        var cancelled = false
        var sent = false
        val title = "Violet Gears and the Last Cartographer of Silver Bay ".repeat(3)
        compose.setContent {
            TtsRoadTheme(readableText = true) {
                DeleteBookDialog(
                    fiction = FictionSummary(id = 3, title = title, sourceType = SourceType.Epub),
                    neverAgain = neverAgain,
                    hasHunt = true,
                    loadPreview = { preview.await() },
                    onConfirm = { sent = true },
                    onDismiss = { cancelled = true },
                )
            }
        }
        compose.onNodeWithText("Checking files…").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        preview.complete(FictionDeletionPreview(3, sourceDeleted = true, coverDeleted = false, totalLabel = "1 GB"))
        compose.onNodeWithText("Delete for everyone?").assertIsDisplayed()
        val body = compose.onNodeWithText("1 GB", substring = true)
        val layouts = mutableListOf<TextLayoutResult>()
        body.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val text = layouts.single()
        assertTrue(text.layoutInput.text.text.contains(title))
        assertFalse("The last line was cut off", text.hasVisualOverflow)

        val scroll = compose.onNode(hasScrollAction())
        val range = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(range.maxValue() > 0)
        scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, range.maxValue()) }
        compose.waitForIdle()
        assertEquals(range.maxValue(), range.value(), 1f)
        body.assertIsDisplayed()
        compose.onNodeWithText("Delete for everyone").assertIsDisplayed().assertIsEnabled().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Cancel").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(cancelled)
        assertFalse(sent)
    }
}
