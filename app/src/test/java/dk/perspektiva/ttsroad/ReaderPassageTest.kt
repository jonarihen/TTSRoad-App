package dk.perspektiva.ttsroad

import android.content.ClipboardManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import dk.perspektiva.ttsroad.data.HighlightGranularity
import dk.perspektiva.ttsroad.data.ReadAlongCue
import dk.perspektiva.ttsroad.data.ReadAlongDocument
import dk.perspektiva.ttsroad.data.ReadAlongHighlight
import dk.perspektiva.ttsroad.data.ReaderTheme
import dk.perspektiva.ttsroad.data.TextSpan
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import dk.perspektiva.ttsroad.ui.readerPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderPassageTest {
    @get:Rule val compose = createComposeRule()

    private val span = TextSpan(6, 18)
    private val chapter = ReadAlongDocument(
        chapterId = 8,
        fictionId = 12,
        text = "Top.\n\nBruno waits.",
        paragraphs = listOf(TextSpan(0, 4), span),
        cues = listOf(ReadAlongCue(TextSpan(6, 11), 4.44), ReadAlongCue(TextSpan(12, 17), 5.5)),
    )

    @Test
    fun `selection coordinates are paragraph relative and support reversed handles`() {
        val selection = ReaderPassage(span, TextRange(12, 5))
        assertEquals(SelectedText("waits.", 5500L), chapter.selectedText(selection))
        assertEquals("waits", chapter.selectedText(selection).word)
        assertNull(chapter.selectedText(ReaderPassage(span, TextRange(0, 12))).word)
        assertNull(chapter.copy(cues = emptyList()).selectedText(selection).positionMs)
    }

    @Test
    fun `hold and cancel never seek while tap and the accessible seek use this paragraph`() {
        val choices = mutableListOf<ReaderPassage>()
        val seeks = mutableListOf<Int>()
        compose.setContent {
            TtsRoadTheme {
                ReaderParagraph(
                    chapter, span, ReadAlongHighlight.None, readerPalette(ReaderTheme.Console),
                    HighlightGranularity.Off, TextStyle(fontSize = 17.sp),
                    isActiveParagraph = false, onActiveLayout = {}, onSeekToOffset = { seeks += it },
                    onChoose = { choices += it },
                )
            }
        }
        val row = compose.onNodeWithText("Bruno waits.").assertHasClickAction()
        row.performTouchInput { longClick(position = Offset(8f, center.y), durationMillis = 1_200L) }
        compose.runOnIdle { assertEquals("Bruno", chapter.selectedText(choices.single()).word) }
        row.performTouchInput { down(center); cancel() }
        compose.runOnIdle { assertTrue(seeks.isEmpty()) }
        // performClick on Android sends a short touch. Invoke the non-touch action explicitly.
        row.performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle {
            assertTrue(seeks.isEmpty())
            assertEquals("Bruno waits.", chapter.selectedText(choices.last()).text)
        }
        row.performTouchInput { click(Offset(8f, center.y)) }
        val action = row.fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        assertEquals("Seek to paragraph", action.label)
        compose.runOnIdle {
            assertEquals(4440L, chapter.seekMillisForOffset(seeks.single()))
            assertTrue(action.action())
            assertEquals(span.start, seeks.last())
        }
    }

    @Test
    fun `silent reading copies a phrase and saves its own note without reporting multiple words`() {
        val saved = mutableListOf<Pair<SelectedText, String>>()
        compose.setContent {
            TtsRoadTheme {
                ReaderPassageDialog(
                    chapter, ReaderPassage(span, TextRange(0, 12)),
                    onSave = { picked, note -> saved += picked to note },
                    onReport = { error("multiple words") },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Report word").assertIsNotEnabled()
        compose.onNodeWithText("Copy").performScrollTo().performClick()
        val clipboard = RuntimeEnvironment.getApplication().getSystemService(ClipboardManager::class.java)
        assertEquals("Bruno waits.", clipboard?.primaryClip?.getItemAt(0)?.text?.toString())
        compose.onNodeWithText("Bookmark note").performScrollTo().performTextInput("Review this")
        compose.onNodeWithText("Save with note").performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        compose.onNodeWithText("Bookmark saved").performScrollTo().assertIsDisplayed()
        assertEquals(listOf(SelectedText("Bruno waits.", 4440L) to "Review this"), saved)
    }

    @Test
    fun `a background timing update keeps the note draft and uses the refreshed cues`() {
        val document = mutableStateOf(chapter.copy(cues = emptyList()))
        val saved = mutableListOf<Pair<SelectedText, String>>()
        compose.setContent {
            TtsRoadTheme {
                ReaderPassageDialog(
                    document.value, ReaderPassage(span, TextRange(0, 5)),
                    onSave = { picked, note -> saved += picked to note }, onReport = null, onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Bookmark note").performScrollTo().performTextInput("My note")
        compose.runOnIdle { document.value = chapter }
        compose.onNodeWithText("Save with note").performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(listOf(SelectedText("Bruno", 4440L) to "My note"), saved)
    }

    @Test
    fun `editing a note retains the adjusted selection instead of the original word`() {
        val saved = mutableListOf<Pair<SelectedText, String>>()
        compose.setContent {
            TtsRoadTheme {
                ReaderPassageDialog(
                    chapter, ReaderPassage(span, TextRange(0, 5)),
                    onSave = { picked, note -> saved += picked to note }, onReport = null, onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Selected passage").performTextInputSelection(TextRange(6, 11))
        compose.onNodeWithText("Bookmark note").performScrollTo().performTextInput("Last word")
        compose.onNodeWithText("Save with note").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(listOf(SelectedText("waits", 5500L) to "Last word"), saved)
    }

    @Test
    fun `a timed word can be reported with bookmarks disabled`() {
        var reported: SelectedText? = null
        compose.setContent {
            TtsRoadTheme {
                ReaderPassageDialog(
                    chapter, ReaderPassage(span, TextRange(6, 12)), onSave = null,
                    onReport = { reported = it }, onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Save with note").assertDoesNotExist()
        compose.onNodeWithText("Report word").performClick()
        compose.onNodeWithText("Word reported").assertIsDisplayed()
        assertEquals("waits", reported?.word)
        assertEquals(5500L, reported?.positionMs)
    }
}
