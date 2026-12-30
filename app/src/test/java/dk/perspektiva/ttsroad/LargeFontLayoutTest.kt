package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.PlaybackInfo
import dk.perspektiva.ttsroad.nav.AppRoot
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home and navigation at 200 % font on a narrow phone (#354, WCAG 1.4.4).
 *
 * The 2x cases say so per test: Robolectric merges a method's `fontScale = 1f` over a class's 2f
 * as "unset", so the ordinary-size checks cannot be the overrides.
 *
 * The window is 320 dp wide at mdpi, so a pixel is a dp and a quarter of the bar is 80 px. Native
 * graphics, because the legacy shadows do not measure real glyphs and every title fits one line.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class LargeFontLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    @Config(fontScale = 2f)
    fun `the continue card grows to keep its resume button whole`() {
        compose.setContent {
            TtsRoadTheme {
                Column {
                    ContinueHero(chapter = chapter, fiction = fiction, onOpenFiction = {}, onResume = {})
                }
            }
        }

        val cardPx = compose.onRoot().fetchSemanticsNode().size.height
        assertTrue("card is ${cardPx}px, it should have grown past 196", cardPx > 196)
        // Bounds in root are clipped by every ancestor, so a button cut off by the card would
        // report less than its full 48 dp here.
        compose.onNodeWithText("Resume").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        val resume = compose.onNodeWithText("Resume").fetchSemanticsNode().boundsInRoot
        assertTrue("RESUME ends at ${resume.bottom}, card at $cardPx", resume.bottom <= cardPx)
        compose.onNodeWithText("14:00 left").assertIsDisplayed()
    }

    @Test
    @Config(fontScale = 2f)
    fun `a narrow phone gives the chapter its own line and the book title room for whole words`() {
        val name = "The Clockwork Forest"
        val story = "Chapter 42 · Beneath the canopy"
        compose.setContent {
            TtsRoadTheme {
                ContinueHero(
                    chapter.copy(title = story), fiction.copy(title = name),
                    onOpenFiction = {}, onResume = {},
                )
            }
        }

        val book = compose.onNodeWithText(name, useUnmergedTree = true)
        val chapterLabel = compose.onNodeWithText(story, useUnmergedTree = true)
        val title = book.textLayout()
        assertFalse("The book name was cut off", title.hasVisualOverflow)
        assertTrue("Clockwork should fit on a single line", (0 until title.lineCount).any { line ->
            name.substring(title.getLineStart(line), title.getLineEnd(line)).contains("Clockwork")
        })
        val titleBounds = book.fetchSemanticsNode().boundsInRoot
        val chapterBounds = chapterLabel.fetchSemanticsNode().boundsInRoot
        assertTrue(chapterBounds.top >= titleBounds.bottom)
        assertTrue(chapterBounds.left < titleBounds.left)
        compose.onNodeWithText("Resume").assertIsDisplayed()
    }

    /**
     * On a typical phone the floor still sets the height, so nothing moves for most people. (On
     * a 320 dp phone these titles already needed 205 dp at ordinary font, and were being clipped.)
     */
    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `at ordinary font the continue card keeps its 196 dp height`() {
        compose.setContent {
            TtsRoadTheme {
                Column {
                    ContinueHero(chapter = chapter, fiction = fiction, onOpenFiction = {}, onResume = {})
                }
            }
        }

        assertEquals(196, compose.onRoot().fetchSemanticsNode().size.height)
    }

    @Test
    @Config(fontScale = 2f)
    fun `every tab label fits its quarter of the bar`() {
        compose.setContent {
            TtsRoadTheme {
                PrimaryNavigationBar(
                    selected = AppRoot.Home,
                    onSelect = {},
                    badges = mapOf(AppRoot.Listening to 321),
                )
            }
        }

        for (root in AppRoot.entries) {
            val label = compose.onNodeWithText(root.label, useUnmergedTree = true)
            val layout = label.textLayout()
            assertFalse("${root.label} overflows its tab", layout.hasVisualOverflow)
            assertTrue(
                "${root.label} is ${layout.size.width}px wide after the tab’s 5dp side insets",
                layout.size.width <= 70,
            )
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `the new-chapters badge keeps its width beside a shrunk label`() {
        compose.setContent {
            TtsRoadTheme {
                PrimaryNavigationBar(
                    selected = AppRoot.Home,
                    onSelect = {},
                    badges = mapOf(AppRoot.Listening to 321),
                )
            }
        }

        val badge = compose.onNodeWithTag("nav-badge", useUnmergedTree = true).assertIsDisplayed()
        val bounds = badge.fetchSemanticsNode().boundsInRoot
        assertTrue("badge is ${bounds.width}px wide", bounds.width in 1f..31f)
        assertFalse("99+ overflows the count bubble", badge.textLayout().hasVisualOverflow)
        val layout = compose.onNodeWithText("Listening", useUnmergedTree = true).textLayout()
        assertFalse("Listening overflows beside its badge", layout.hasVisualOverflow)
        // Both inside the Listening tab, the third quarter of the bar.
        val label = compose.onNodeWithText("Listening", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("label starts at ${label.left}", label.left >= 160f)
        assertTrue("badge ends at ${bounds.right}", bounds.right <= 240f)
    }

    @Test
    fun `at ordinary font the tab labels are not shrunk`() {
        compose.setContent {
            TtsRoadTheme {
                PrimaryNavigationBar(selected = AppRoot.Home, onSelect = {})
            }
        }

        for (root in AppRoot.entries) {
            val layout = compose.onNodeWithText(root.label, useUnmergedTree = true).textLayout()
            assertEquals(root.label, 12.sp, layout.layoutInput.style.fontSize)
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `a shelf card title wraps to a second line instead of stopping at a word`() {
        compose.setContent {
            TtsRoadTheme {
                ChapterTile(chapter = chapter, fiction = fiction, onOpenFiction = {})
            }
        }

        val layout = compose.onNodeWithText(chapter.title, useUnmergedTree = true).textLayout()
        assertEquals(2, layout.lineCount)
    }

    @Test
    @Config(fontScale = 2f)
    fun `a chapter row title wraps to a second line`() {
        compose.setContent {
            TtsRoadTheme {
                ChapterRow(chapter = chapter, fiction = fiction, onPlay = {})
            }
        }

        val layout = compose.onNodeWithText(chapter.title, useUnmergedTree = true).textLayout()
        assertEquals(2, layout.lineCount)
    }

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val action = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action
        assertTrue("no text layout", action?.invoke(results) == true)
        return results.single()
    }

    private companion object {
        val fiction = FictionSummary(id = 7, title = "Some Very Long Serial Indeed")
        val chapter = ChapterSummary(
            id = 47,
            fictionId = 7,
            title = "Chapter 47: The Lighthouse Keeper Does Not Sleep",
            displayNumber = 47.0,
            status = "ready",
            audio = AudioInfo(url = "https://example.invalid/audio/47.mp3"),
            playback = PlaybackInfo(positionSeconds = 120.0, remainingLabel = "14:00"),
        )
    }
}
