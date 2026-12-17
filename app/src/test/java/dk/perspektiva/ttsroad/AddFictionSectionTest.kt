package dk.perspektiva.ttsroad

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dk.perspektiva.ttsroad.data.AddFictionOptions
import dk.perspektiva.ttsroad.data.FictionAddResult
import dk.perspektiva.ttsroad.data.HuntNotes
import dk.perspektiva.ttsroad.data.KnownBook
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Which ways into the library a server actually offers (#114).
 *
 * The two are separate server capabilities and the backend says why: multipart EPUB import is not
 * the same promise as JSON fiction CRUD, and a deployment may support one without the other. So
 * neither control may assume the other, and drawing a button the server cannot serve is the failure
 * mode this guards — from the user's side, "this server is older than my app" and "this app is
 * broken" look identical.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class AddFictionSectionTest {
    @get:Rule val compose = createComposeRule()

    private fun render(
        canAddByUrl: Boolean,
        canUploadEpub: Boolean,
        maxEpubBytes: Long = 100L * 1024 * 1024,
        canStripRepeated: Boolean = false,
        stripRepeated: Boolean = false,
        onStripRepeated: (Boolean) -> Unit = {},
        onAdd: suspend (String, AddFictionOptions) -> FictionAddResult =
            { _, _ -> FictionAddResult.Unsupported },
        checkKnown: suspend (String) -> KnownBook? = { null },
    ) {
        compose.setContent {
            TtsRoadTheme {
                AddFictionSection(
                    canAddByUrl = canAddByUrl,
                    canUploadEpub = canUploadEpub,
                    maxEpubBytes = maxEpubBytes,
                    canStripRepeated = canStripRepeated,
                    stripRepeated = stripRepeated,
                    onStripRepeated = onStripRepeated,
                    onAdd = onAdd,
                    checkKnown = checkKnown,
                )
            }
        }
    }

    /**
     * Activate a control through its semantics action rather than by a touch at its coordinates.
     *
     * The sheet opens half-height on this window, so a row lower down the form can be composed and
     * still be below the fold. A touch aimed there lands on nothing; the action is what TalkBack
     * would invoke, and it does not care where the row is.
     */
    private fun SemanticsNodeInteraction.select(): SemanticsNodeInteraction =
        performSemanticsAction(SemanticsActions.OnClick)

    @Test
    fun `a server that takes both offers both`() {
        render(canAddByUrl = true, canUploadEpub = true)

        compose.onNodeWithText("ADD BOOK").assertIsDisplayed()
        compose.onNodeWithText("UPLOAD AN EPUB").assertIsDisplayed()
    }

    @Test
    fun `a server without epub upload does not offer a file picker`() {
        render(canAddByUrl = true, canUploadEpub = false)

        compose.onNodeWithText("ADD BOOK").assertIsDisplayed()
        compose.onNodeWithText("UPLOAD AN EPUB").assertDoesNotExist()
    }

    @Test
    fun `the form opens on the whole book, as the web form does`() {
        // The web asks "Where should listening start?" and opens on the beginning. This sheet used
        // to open on the newest 25 — the web's default before the server's #396 — so the same book
        // started in a different place depending on which screen it was added from (#564).
        render(canAddByUrl = true, canUploadEpub = false)
        compose.onNodeWithText("ADD BOOK").performClick()

        compose.onNodeWithText("BOOK URL OR ID").assertIsDisplayed()
        compose.onNodeWithText("From the beginning").assertIsSelected()
        compose.onNodeWithText("Only recent chapters").assertIsNotSelected()
        compose.onNodeWithText("Only import").assertIsNotSelected()
        // The count belongs to "only import" and is not offered while another answer is chosen.
        compose.onNodeWithText("HOW MANY CHAPTERS").assertDoesNotExist()
        // Existence rather than display: on a 640 dp window the sheet does not open tall enough
        // to reach its own summary line, and what this test is about is the value the form starts
        // with, not where that line lands.
        compose.onNodeWithText("EVERY CHAPTER, FROM THE FIRST").assertExists()
    }

    @Test
    fun `only recent chapters is one tap and asks for no number`() {
        render(canAddByUrl = true, canUploadEpub = false)
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithText("Only recent chapters").select()

        compose.onNodeWithText("Only recent chapters").assertIsSelected()
        compose.onNodeWithText("From the beginning").assertIsNotSelected()
        compose.onNodeWithText("HOW MANY CHAPTERS").assertDoesNotExist()
        compose.onNodeWithText("THE LATEST 10 CHAPTERS, THEN NEW ONES AS THEY COME").assertExists()
    }

    @Test
    fun `only import asks how many and from which end`() {
        render(canAddByUrl = true, canUploadEpub = false)
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithText("Only import").select()

        compose.onNodeWithText("Only import").assertIsSelected()
        compose.onNodeWithText("HOW MANY CHAPTERS").assertExists()
        // Last 25, which is what the web's own field holds before anything is typed.
        compose.onNodeWithText("LAST").assertIsSelected()
        compose.onNodeWithText("FIRST").assertIsNotSelected()
        compose.onNodeWithText("THE LAST 25 CHAPTERS").assertExists()

        compose.onNodeWithText("FIRST").select()

        compose.onNodeWithText("FIRST").assertIsSelected()
        compose.onNodeWithText("THE FIRST 25 CHAPTERS").assertExists()
    }

    @Test
    fun `announcement posts are skipped unless the switch is turned off`() {
        // The web form's checkbox, and on like it. The app used to send nothing, which the server
        // reads as on — so this was already the behaviour, with no way to say otherwise.
        render(canAddByUrl = true, canUploadEpub = false)
        compose.onNodeWithText("ADD BOOK").performClick()

        compose.onNodeWithText("Skip announcement posts").assertIsOn()
        compose.onNodeWithText("Check for new chapters").assertIsOn()

        compose.onNodeWithText("Skip announcement posts").select()

        compose.onNodeWithText("Skip announcement posts").assertIsOff()
        compose.onNodeWithText("Check for new chapters").assertIsOn()
    }

    @Test
    fun `removing repeated sections is offered only by a server that can do it`() {
        // An older server ignores the field and narrates straight away, so a switch drawn there
        // would look taken and do nothing (#571).
        render(canAddByUrl = true, canUploadEpub = true, canStripRepeated = false, stripRepeated = true)
        compose.onNodeWithTag("epub-strip-repeated").assertDoesNotExist()
        compose.onNodeWithText("ADD BOOK").performClick()

        compose.onNodeWithTag("add-strip-repeated").assertDoesNotExist()
    }

    @Test
    fun `removing repeated sections starts off and a tap is handed up to be remembered`() {
        var remembered by mutableStateOf(false)
        render(
            canAddByUrl = true,
            canUploadEpub = true,
            canStripRepeated = true,
            stripRepeated = remembered,
            onStripRepeated = { remembered = it },
        )
        // The upload has no sheet, so its copy of the switch is beside the button.
        compose.onNodeWithTag("epub-strip-repeated").assertIsOff()
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithTag("add-strip-repeated").assertIsOff()

        compose.onNodeWithTag("add-strip-repeated").select()

        assertEquals(true, remembered)
    }

    @Test
    fun `a remembered yes is on when the sheet opens, and is what the add sends`() {
        val sent = mutableListOf<AddFictionOptions>()
        render(
            canAddByUrl = true,
            canUploadEpub = true,
            canStripRepeated = true,
            stripRepeated = true,
            onAdd = { _, options ->
                sent += options
                FictionAddResult.Added(null)
            },
        )
        compose.onNodeWithTag("epub-strip-repeated").assertIsOn()
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithTag("add-strip-repeated").assertIsOn()

        compose.onNodeWithText("BOOK URL OR ID").performTextInput("12345")
        compose.onAllNodesWithText("ADD BOOK").onLast().select()
        compose.waitForIdle()

        assertEquals(listOf(true), sent.map { it.stripRepeatedSections })
    }

    @Test
    fun `a remembered yes is not sent where the server cannot keep it`() {
        val sent = mutableListOf<AddFictionOptions>()
        render(
            canAddByUrl = true,
            canUploadEpub = false,
            canStripRepeated = false,
            stripRepeated = true,
            onAdd = { _, options ->
                sent += options
                FictionAddResult.Added(null)
            },
        )
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithText("BOOK URL OR ID").performTextInput("12345")
        compose.onAllNodesWithText("ADD BOOK").onLast().select()
        compose.waitForIdle()

        assertEquals(listOf(false), sent.map { it.stripRepeatedSections })
    }

    @Test
    fun `a rate the server cannot read is caught before the request`() {
        // The PATCH stores whatever string it is handed without checking it, so an unsigned "10"
        // does not fail on save — it fails hours later as a chapter that will not narrate.
        render(canAddByUrl = true, canUploadEpub = false)
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithText("BOOK URL OR ID").performTextInput("12345")
        compose.onNodeWithText("SPEECH RATE").performTextInput("quickly")

        compose.onNodeWithText("A RATE READS LIKE +0%, +25% OR -10%.")
            .performScrollTo()
            .assertIsDisplayed()
        compose.onAllNodesWithText("ADD BOOK").onLast().assertIsNotEnabled()
    }

    @Test
    fun `a server that takes files but not urls offers only the upload`() {
        // The unlikely half of the backend's own distinction, and the one a client gets wrong by
        // assuming: the section still has a reason to exist without the URL field.
        render(canAddByUrl = false, canUploadEpub = true)

        compose.onNodeWithText("UPLOAD AN EPUB").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("ADD BOOK").assertDoesNotExist()
    }

    @Test
    fun `the ceiling shown is the one this server advertised`() {
        // Not the client's assumed 100 MB: a server is free to publish a smaller limit, and the
        // number under the button is the only place a user sees it before picking a file.
        render(canAddByUrl = true, canUploadEpub = true, maxEpubBytes = 20L * 1024 * 1024)

        // MetaText renders in caps, which is the theme's doing and not the copy's.
        compose.onNodeWithText("up to 20 MB", substring = true, ignoreCase = true).assertExists()
    }

    // ── A book you have met before (#573) ─────────────────────────────────────────────────────

    private val swornOff = KnownBook(
        ending = "never_again",
        title = "Delve",
        author = "SenescentSoul",
        statusLabel = "DNF",
        notes = HuntNotes(stopped = "Unforgivable."),
        updatedAt = "2026-12-01T10:00:00Z",
        onServer = false,
    )

    private fun submit() {
        compose.onNodeWithTag("add-book-submit").select()
        compose.waitForIdle()
    }

    @Test
    fun `a book you swore off is shown first, and a second press adds it anyway`() {
        val asked = mutableListOf<String>()
        val added = mutableListOf<String>()
        render(
            canAddByUrl = true,
            canUploadEpub = false,
            onAdd = { url, _ ->
                added += url
                FictionAddResult.Added(null)
            },
            checkKnown = { url ->
                asked += url
                swornOff
            },
        )
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithText("BOOK URL OR ID").performTextInput(" https://www.royalroad.com/fiction/25225 ")

        submit()

        // Asked about the address as it will be added, and nothing added yet.
        assertEquals(listOf("https://www.royalroad.com/fiction/25225"), asked)
        assertEquals(emptyList<String>(), added)
        compose.onNodeWithText("You swore this one off: Never again").assertExists()
        compose.onNodeWithText("Why you stopped: Unforgivable.").assertExists()
        compose.onNodeWithTag("add-book-submit").assertTextEquals("ADD ANYWAY")

        submit()

        // Not asked twice: the second press on the same address is the answer to the warning.
        assertEquals(1, asked.size)
        assertEquals(1, added.size)
    }

    @Test
    fun `editing the address takes the warning away and asks again`() {
        val asked = mutableListOf<String>()
        render(
            canAddByUrl = true,
            canUploadEpub = false,
            checkKnown = { url ->
                asked += url
                swornOff
            },
        )
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithText("BOOK URL OR ID").performTextInput("25225")
        submit()
        compose.onNodeWithText("You swore this one off: Never again").assertExists()

        compose.onNodeWithText("BOOK URL OR ID").performTextReplacement("63759")

        compose.onNodeWithText("You swore this one off: Never again").assertDoesNotExist()
        compose.onNodeWithTag("add-book-submit").assertTextEquals("ADD BOOK")
        submit()
        assertEquals(listOf("25225", "63759"), asked)
    }

    @Test
    fun `the address is locked while it is looked up, and the add is the address that was checked`() {
        val answer = CompletableDeferred<KnownBook?>()
        val asked = mutableListOf<String>()
        val added = mutableListOf<String>()
        render(
            canAddByUrl = true,
            canUploadEpub = false,
            onAdd = { url, _ ->
                added += url
                FictionAddResult.Added(null)
            },
            checkKnown = { url ->
                asked += url
                answer.await()
            },
        )
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithText("BOOK URL OR ID").performTextInput("12345")

        submit()

        // The answer will be about 12345, so 12345 stays in the field until it comes.
        assertEquals(listOf("12345"), asked)
        compose.onNodeWithTag("add-book-submit").assertTextEquals("CHECKING").assertIsNotEnabled()
        compose.onNodeWithText("BOOK URL OR ID").assertIsNotEnabled()
        assertEquals(emptyList<String>(), added)

        answer.complete(null)
        compose.waitForIdle()

        assertEquals(listOf("12345"), added)
    }

    @Test
    fun `a lookup that fails never stops the add`() {
        val added = mutableListOf<String>()
        render(
            canAddByUrl = true,
            canUploadEpub = false,
            onAdd = { url, _ ->
                added += url
                FictionAddResult.Added(null)
            },
            checkKnown = { throw IOException("unreachable") },
        )
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithText("BOOK URL OR ID").performTextInput("12345")

        submit()

        assertEquals(listOf("12345"), added)
    }

    @Test
    fun `a book never met is added on the first press`() {
        val added = mutableListOf<String>()
        render(
            canAddByUrl = true,
            canUploadEpub = false,
            onAdd = { url, _ ->
                added += url
                FictionAddResult.Added(null)
            },
            checkKnown = { null },
        )
        compose.onNodeWithText("ADD BOOK").performClick()
        compose.onNodeWithText("BOOK URL OR ID").performTextInput("12345")

        submit()

        assertEquals(listOf("12345"), added)
        compose.onNodeWithText("You swore this one off", substring = true).assertDoesNotExist()
    }
}
