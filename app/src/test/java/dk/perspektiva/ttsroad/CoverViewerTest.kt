package dk.perspektiva.ttsroad

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Who is offered what in the cover viewer (#564).
 *
 * Rendered without a cover on purpose: an image would be fetched over a network this test does not
 * have, and what is being checked — the button's gate, what an upload says, that Close closes — does
 * not depend on one. The zoom arithmetic has its own test, with no screen at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class CoverViewerTest {
    @get:Rule val compose = createComposeRule()

    private fun render(
        onDismiss: () -> Unit = {},
        onChangeCover: (() -> Unit)? = null,
        isUploading: Boolean = false,
        message: String? = null,
        isError: Boolean = false,
    ) {
        compose.setContent {
            TtsRoadTheme {
                CoverViewerContent(
                    model = null,
                    title = "Quiet Harbour",
                    onDismiss = onDismiss,
                    onChangeCover = onChangeCover,
                    isUploading = isUploading,
                    message = message,
                    isError = isError,
                )
            }
        }
    }

    @Test
    fun `it says which book this is and that there is nothing to show`() {
        render()

        compose.onNodeWithText("QUIET HARBOUR").assertIsDisplayed()
        compose.onNodeWithText("THIS BOOK HAS NO COVER YET.").assertIsDisplayed()
    }

    @Test
    fun `a reader is not offered a way to change it`() {
        // Not a disabled button: the server would refuse, and a control that can never be used is
        // a question the screen should not raise.
        render(onChangeCover = null)

        compose.onNodeWithText("CHOOSE A COVER").assertDoesNotExist()
        compose.onNodeWithText("CHANGE COVER").assertDoesNotExist()
        compose.onNodeWithText("everywhere, for everyone", substring = true, ignoreCase = true)
            .assertDoesNotExist()
    }

    @Test
    fun `an admin can choose one from here`() {
        var asked = 0
        render(onChangeCover = { asked++ })

        compose.onNodeWithText("CHOOSE A COVER").assertIsDisplayed().assertIsEnabled().performClick()

        assertEquals(1, asked)
        // It replaces the cover for every account, which is worth saying before the picker opens.
        compose.onNodeWithText("everywhere, for everyone", substring = true, ignoreCase = true)
            .assertIsDisplayed()
    }

    @Test
    fun `an upload in flight cannot be started twice`() {
        render(onChangeCover = {}, isUploading = true)

        compose.onNodeWithText("UPLOADING").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun `what became of an upload is said where it was started`() {
        render(onChangeCover = {}, message = "That image is over the 10 MB limit. Pick a smaller one.", isError = true)

        compose.onNodeWithText("THAT IMAGE IS OVER THE 10 MB LIMIT. PICK A SMALLER ONE.").assertIsDisplayed()
    }

    @Test
    fun `close closes`() {
        var dismissed = 0
        render(onDismiss = { dismissed++ })

        compose.onNodeWithText("CLOSE").performClick()

        assertEquals(1, dismissed)
    }
}
