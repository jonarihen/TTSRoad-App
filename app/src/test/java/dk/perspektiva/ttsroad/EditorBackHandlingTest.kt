package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.FakeSessionStore
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class EditorBackHandlingTest {
    @get:Rule val compose = createComposeRule()

    private val fakeRepo = TtsRoadRepository(FakeSessionStore(SessionState(token = "test", serverUrl = "http://localhost:8080")))

    private fun openEditor(): EditorExit {
        val fiction = FictionSummary(id = 1, title = "Original Title")
        val exit = EditorExit()
        compose.setContent {
            TtsRoadTheme {
                FictionEditScreen(
                    padding = PaddingValues(0.dp),
                    fiction = fiction,
                    repository = fakeRepo,
                    isAdmin = false,
                    onFictionChanged = {},
                    onDone = {},
                    exit = exit,
                )
            }
        }

        return exit
    }

    @Test
    fun `a cleared title cannot be saved or discarded by switching tabs without confirmation`() {
        val exit = openEditor()
        var left = false
        compose.onNodeWithText("Original Title").performTextReplacement("")
        compose.onNodeWithText("Save changes").assertIsNotEnabled()
        compose.runOnIdle { exit.request { left = true } }
        compose.onNodeWithText("Your unsaved title changes", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertFalse(left)
        assertTrue(exit.dirty)
    }

    @Test
    fun `back handling honours dirty and busy state and shows exact changed field names`() {
        val exit = openEditor()
        var playerOpens = 0
        var rootChanges = 0

        assertFalse(exit.dirty)
        compose.onNodeWithText("Original Title").performTextInput(" (Modified)")
        compose.waitForIdle()
        assertTrue(exit.dirty)

        compose.runOnIdle { exit.request { playerOpens++ } }
        compose.onNodeWithText("Discard unsaved changes?", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Your unsaved title changes will be discarded. Cover changes already uploaded are kept.", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Discard unsaved changes?").assertDoesNotExist()
        assertTrue(exit.dirty)
        assertEquals(0, playerOpens)
        compose.runOnIdle { exit.request { rootChanges++ } }
        compose.onNodeWithText("Discard").performClick()
        assertEquals(1, rootChanges)
        assertEquals(0, playerOpens)
    }

    @Test
    fun `a busy editor holds its place and a clean editor leaves without prompting`() {
        val exit = EditorExit()
        var opens = 0
        exit.busy = true
        exit.request { opens++ }
        assertFalse(exit.confirming)
        assertEquals(0, opens)
        exit.busy = false
        exit.request { opens++ }
        assertFalse(exit.confirming)
        assertEquals(1, opens)
    }
}
