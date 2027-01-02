package dk.perspektiva.ttsroad

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import dk.perspektiva.ttsroad.data.AddFictionRequest
import dk.perspektiva.ttsroad.data.FictionAddResult
import dk.perspektiva.ttsroad.data.MobileVoice
import dk.perspektiva.ttsroad.data.VoiceCatalogue
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class BookImportTest {
    @get:Rule val compose = createComposeRule()

    private val first = "https://example.com/fiction/5"
    private val next = "https://example.com/fiction/6"
    private val voice = "en-US-SampleNeural"

    @After
    fun clearInbox() = SharedFictionInbox.clear()

    private fun click(text: String) {
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun `portrait restores the entire draft and the same scope beside Add`() = checkDraft()

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h360dp-land")
    fun `landscape restores the entire draft and the same scope beside Add`() = checkDraft()

    private fun checkDraft() {
        val requests = mutableListOf<AddFictionRequest>()
        val restore = StateRestorationTester(compose)
        restore.setContent {
            TtsRoadTheme {
                AddFictionSection(
                    canPickVoice = true,
                    canStripRepeated = true,
                    loadVoices = {
                        VoiceCatalogue(
                            voices = listOf(MobileVoice(voice, "en-US", "Female")),
                            defaultVoice = "en-US-BackupNeural",
                        )
                    },
                    onAdd = { url, options ->
                        requests += options.toRequest(url)
                        FictionAddResult.Refused("Try that book again")
                    },
                )
            }
        }
        compose.onNodeWithContentDescription("Add book").performClick()
        compose.onNodeWithText("Book URL or ID").performTextReplacement(first)
        click("Voice · Backup (default)")
        click("Sample")
        click("Only import")
        compose.onNodeWithText("How many chapters").performTextReplacement("5")
        click("First")
        compose.onNodeWithText("Speech rate").performTextReplacement("+10%")
        click("Check for new chapters")
        click("Skip announcement posts")
        compose.onNodeWithTag("add-strip-repeated").performSemanticsAction(SemanticsActions.OnClick)
        restore.emulateSavedInstanceStateRestore()

        compose.onNodeWithText(first).assertExists()
        compose.onNodeWithText("Only import").assertIsSelected()
        compose.onNodeWithText("Voice · Sample").assertExists()
        compose.onNodeWithText("+10%").assertExists()
        compose.onNodeWithText("Check for new chapters").assertIsOff()
        compose.onNodeWithText("Skip announcement posts").assertIsOff()
        compose.onNodeWithTag("add-strip-repeated").assertIsOn()
        click("Only recent chapters")
        click("Only import")
        compose.onNodeWithText("First").assertIsSelected()
        compose.onNodeWithText("5").assertExists()
        compose.onNodeWithTag("add-book-submit").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("The first 5 chapters").assertIsDisplayed()
        assertEquals(0, requests.size)
        val expected = AddFictionRequest(
            fictionUrl = first, voice = voice, rate = "+10%", enabled = false,
            syncLimit = 5, syncDirection = "first", skipAnnouncements = false, stripRepeatedSections = true,
        )
        repeat(2) {
            compose.onNodeWithTag("add-book-submit").performSemanticsAction(SemanticsActions.OnClick)
            compose.onNodeWithText("Try that book again").assertExists()
        }
        assertEquals(listOf(expected, expected), requests)
    }

    @Test
    fun `an empty zero or oversized count never falls back to another window`() {
        val restore = StateRestorationTester(compose)
        restore.setContent { TtsRoadTheme { AddFictionSection() } }
        compose.onNodeWithContentDescription("Add book").performClick()
        compose.onNodeWithText("Book URL or ID").performTextReplacement(first)
        click("Only import")
        for (invalid in listOf("0", "10000", "")) {
            compose.onNodeWithText("How many chapters").performTextReplacement(invalid)
            compose.onNodeWithTag("add-book-submit").assertIsNotEnabled()
            compose.onNodeWithText("The last 25 chapters").assertDoesNotExist()
        }
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("add-book-submit").assertIsNotEnabled()
        compose.onNodeWithText("How many chapters").performTextReplacement("8")
        compose.onNodeWithText("The last 8 chapters").assertExists()
        compose.onNodeWithTag("add-book-submit").assertIsEnabled()
    }

    @Test
    fun `a pending add survives recreation and a second share waits through refusal and retry`() {
        val pending = CompletableDeferred<Unit>()
        val sent = mutableListOf<String>()
        val restore = StateRestorationTester(compose)
        SharedFictionInbox.offer(first)
        restore.setContent {
            TtsRoadTheme {
                AddFictionSection(onAdd = { url, _ ->
                    sent += url
                    pending.await()
                    FictionAddResult.Refused("Already in your library")
                })
            }
        }
        val press = requireNotNull(compose.onNodeWithTag("add-book-submit")
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle {
            press()
            press()
            SharedFictionInbox.offer(next)
        }
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("add-book-submit").assertIsNotEnabled()
        compose.onNodeWithText(first).assertExists()
        assertEquals(listOf(first), sent)
        pending.complete(Unit)
        compose.onNodeWithText("Already in your library").assertExists()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Already in your library").assertExists()
        compose.onNodeWithText(first).assertExists()
        compose.onNodeWithTag("add-book-submit").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Already in your library").assertExists()
        assertEquals(listOf(first, first), sent)
        assertEquals(next, SharedFictionInbox.pending.value)
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        compose.onNodeWithText(next).assertExists()
        compose.onNodeWithText("Already in your library").assertDoesNotExist()
        assertNull(SharedFictionInbox.pending.value)
    }

    @Test
    fun `server recovery leaves a share visibly waiting until resumed or cancelled`() {
        val resolved = mutableStateOf(false)
        var resumed = 0
        SharedFictionInbox.offer(first)
        SharedFictionInbox.defer(first)
        compose.setContent {
            TtsRoadTheme {
                DeferredShareBanner(
                    resolved = resolved.value,
                    canAdd = resolved.value,
                    retry = { resolved.value = true },
                    onResume = { resumed++; it() },
                )
            }
        }
        compose.onNodeWithText("Shared link waiting for server").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        compose.onNodeWithText("Resume").assertIsDisplayed()
        assertEquals(0, resumed)
        assertNull(SharedFictionInbox.pending.value)
        compose.onNodeWithContentDescription("Cancel shared link").performClick()
        compose.onNodeWithText("Resume").assertDoesNotExist()
        assertNull(SharedFictionInbox.deferred.value)
        SharedFictionInbox.offer(next)
        SharedFictionInbox.defer(next)
        compose.onNodeWithText("Resume").performClick()
        assertEquals(1, resumed)
        assertEquals(next, SharedFictionInbox.take())
    }
}
