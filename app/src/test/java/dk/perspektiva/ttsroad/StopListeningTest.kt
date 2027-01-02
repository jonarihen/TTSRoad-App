package dk.perspektiva.ttsroad

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.EndingChoice
import dk.perspektiva.ttsroad.data.FictionEndingRequest
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.HuntNotes
import dk.perspektiva.ttsroad.data.KnownBook
import dk.perspektiva.ttsroad.data.RemoveFromServerLabel
import dk.perspektiva.ttsroad.data.StopForEveryoneLabel
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Stop listening, the stopped-book banner and the add form's warning, on screen (#573).
 *
 * What each choice *sends* is pinned in `BookEndingsTest`; this is about what the listener is shown
 * and offered: the admin switches only to an admin and only beside their own choice, and a delete
 * for everyone only after a second question.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class StopListeningTest {
    @get:Rule val compose = createComposeRule()

    private val sent = mutableListOf<EndingChoice>()

    private fun form(canStopForEveryone: Boolean = false, canRemoveFromServer: Boolean = false, error: String? = null) {
        compose.setContent {
            TtsRoadTheme {
                StopListeningForm(
                    fiction = FictionSummary(id = 1, title = "Delve"),
                    loadPreview = { null },
                    canStopForEveryone = canStopForEveryone,
                    canRemoveFromServer = canRemoveFromServer,
                    busy = false,
                    error = error,
                    onCancel = {},
                    onSubmit = { sent += it },
                )
            }
        }
    }

    /** Through the semantics action, as TalkBack would: rows low in the form may be off-screen. */
    private fun SemanticsNodeInteraction.select(): SemanticsNodeInteraction =
        performSemanticsAction(SemanticsActions.OnClick)

    @Test
    fun `a listener gets the two endings and no switches that change the book for anyone else`() {
        form()

        compose.onNodeWithText("DNF").assertIsSelected()
        compose.onNodeWithText(StopForEveryoneLabel).assertDoesNotExist()
        compose.onNodeWithText("Never again").select()
        compose.onNodeWithText(RemoveFromServerLabel).assertDoesNotExist()
    }

    @Test
    fun `dnf sends the reason, and the button says what it will do`() {
        form()
        compose.onNodeWithTag("ending-note").performTextInput("  The pacing died. ")

        compose.onNodeWithText("DNF it").assertExists()
        compose.onNodeWithTag("ending-submit").select()

        assertEquals(
            listOf(EndingChoice(BookEnding.Dnf, FictionEndingRequest(note = "The pacing died."), "DNF it")),
            sent,
        )
    }

    @Test
    fun `an admin's stop switch sits beside dnf only, and starts off`() {
        form(canStopForEveryone = true, canRemoveFromServer = true)

        compose.onNodeWithText(StopForEveryoneLabel).assertIsOff()
        compose.onNodeWithText(RemoveFromServerLabel).assertDoesNotExist()

        compose.onNodeWithText(StopForEveryoneLabel).select()
        compose.onNodeWithText("DNF and stop downloads").assertExists()
        compose.onNodeWithTag("ending-submit").select()

        assertEquals(FictionEndingRequest(stopForEveryone = true), sent.single().request)
    }

    @Test
    fun `deleting for everyone is asked about a second time`() {
        form(canStopForEveryone = true, canRemoveFromServer = true)
        compose.onNodeWithText("Never again").select()
        compose.onNodeWithText(StopForEveryoneLabel).assertDoesNotExist()
        compose.onNodeWithText(RemoveFromServerLabel).assertIsOff().select()

        compose.onNodeWithText("Never again: delete it").assertExists()
        compose.onNodeWithTag("ending-submit").select()

        // Nothing sent yet: the dialog asks first.
        assertTrue(sent.isEmpty())
        compose.onNodeWithText("Delete for everyone?").assertExists()
        compose.onNodeWithText("saved positions and bookmarks", substring = true).assertExists()
        compose.onNodeWithText("This book stays on your Never again list.", substring = true).assertExists()
        compose.onNodeWithText("Delete for everyone").performClick()

        assertEquals(
            EndingChoice(BookEnding.NeverAgain, FictionEndingRequest(removeFromServer = true), "Never again: delete it"),
            sent.single(),
        )
    }

    @Test
    fun `the server's refusal is shown in the sheet`() {
        form(error = "This book's chapters are not downloaded from a source, so there is nothing to stop.")

        compose.onNodeWithText("This book's chapters are not downloaded from a source, so there is nothing to stop.")
            .assertExists()
    }

    @Test
    fun `the banner says what happened and offers the way back`() {
        val picked = mutableListOf<Boolean>()
        compose.setContent {
            TtsRoadTheme {
                StoppedBookBanner(
                    ending = BookEnding.NeverAgain,
                    stoppedOn = "17 Dec 2026",
                    why = "  Too long for me. ",
                    offerResumeDownloads = false,
                    busy = false,
                    onPickUp = { picked += it },
                )
            }
        }

        compose.onNodeWithText(
            "Never again. You stopped this book on 17 Dec 2026. It is marked never to be recommended again.",
        ).assertExists()
        compose.onNodeWithText("Why: Too long for me.").assertExists()
        compose.onNodeWithText("Pick back up").assertHeightIsAtLeast(48.dp).performClick()

        // Not offered, so not sent: resuming downloads is an admin's switch.
        assertEquals(listOf(false), picked)
    }

    @Test
    fun `an admin picking a paused book back up resumes its downloads unless told not to`() {
        val picked = mutableListOf<Boolean>()
        compose.setContent {
            TtsRoadTheme {
                StoppedBookBanner(
                    ending = BookEnding.Dnf,
                    stoppedOn = null,
                    why = null,
                    offerResumeDownloads = true,
                    busy = false,
                    onPickUp = { picked += it },
                )
            }
        }

        compose.onNodeWithText("DNF. You stopped this book.").assertExists()
        compose.onNodeWithText("Pick back up").performClick()
        compose.onNodeWithText("Also resume downloading new chapters for everyone").select()
        compose.onNodeWithText("Pick back up").performClick()

        assertEquals(listOf(true, false), picked)
    }

    @Test
    fun `the add form's warning shows what you wrote, in your own words`() {
        compose.setContent {
            TtsRoadTheme {
                KnownBookNotice(
                    KnownBook(
                        ending = "never_again",
                        title = "The Wandering Inn",
                        author = "pirateaba",
                        statusLabel = "DNF",
                        notes = HuntNotes(stopped = "Too long for me.", worked = "Erin"),
                        updatedAt = "2026-12-17T14:28:00Z",
                        onServer = true,
                    ),
                )
            }
        }

        compose.onNodeWithText("You swore this one off: Never again").assertExists()
        compose.onNodeWithText(
            "The Wandering Inn · pirateaba · DNF · last changed 2026-12-17 · still on this server",
        ).assertExists()
        // Not put in label case: these are the listener's words.
        compose.onNodeWithText("Why you stopped: Too long for me.").assertExists()
        compose.onNodeWithText("What worked: Erin").assertExists()
        compose.onNodeWithText("Adding it again keeps all of that. Press Add anyway to go ahead.").assertExists()
    }
}
