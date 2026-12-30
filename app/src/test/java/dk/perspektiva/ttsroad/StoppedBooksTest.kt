package dk.perspektiva.ttsroad

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dk.perspektiva.ttsroad.data.StoppedBook
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class StoppedBooksTest {
    @get:Rule val compose = createComposeRule()

    @Test fun removedBookKeepsItsNoteWithoutDeadActions() {
        val book = StoppedBook("memory", title = "Gone", note = "Lost interest")
        compose.setContent { TtsRoadTheme { StoppedBookCard(book, false, {}, {}) } }
        compose.onNodeWithText("Lost interest").assertIsDisplayed()
        compose.onNodeWithText("REMOVED FROM THE SERVER").assertIsDisplayed()
        compose.onNodeWithText("OPEN BOOK").assertDoesNotExist()
        compose.onNodeWithText("PICK BACK UP").assertDoesNotExist()
    }

    @Test fun pickUpUsesFictionIdAndKeepsOpenSeparate() {
        var pickedUp = 0
        val book = StoppedBook("other", 15, "Read again", onServer = true)
        compose.setContent {
            TtsRoadTheme { StoppedBookCard(book, false, { error("Opened") }, { pickedUp = it }) }
        }
        compose.onNodeWithText("PICK BACK UP").performClick()
        assertEquals(15, pickedUp)
    }
}
