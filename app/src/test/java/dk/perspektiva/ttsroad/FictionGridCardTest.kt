package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.LibraryProgress
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Render the same adaptive columns as Browse and measure real line wrapping. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class FictionGridCardTest {
    @get:Rule val compose = createComposeRule()

    private val short = FictionSummary(id = 1, title = "Dawn", doneChapters = 1, totalChapters = 2)
    private val long =
        FictionSummary(
            id = 2,
            title = "The Last Lighthouse Keeper and the Sea of Stars",
            author = "A writer whose full name runs to several lines",
            doneChapters = 92,
            totalChapters = 102,
            progress = LibraryProgress(
                durationSeconds = 174480.0, remainingSeconds = 130860.0,
                remainingLabel = "36h 21m", chaptersUnplayed = 66,
            ),
            tags = listOf("Adventure", "Progression", "Portal Fantasy", "Magic"),
        )
    private var opened: Int? = null
    private var filter: String? = null

    private fun render(
        first: FictionSummary,
        readable: Boolean = false,
    ) {
        compose.setContent {
            TtsRoadTheme(readableText = readable) {
                LazyVerticalGrid(
                    columns = browseBookColumns(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(listOf(first, long), key = { it.id }) { book ->
                        FictionGridCard(
                            fiction = book,
                            onClick = { opened = book.id },
                            showProgress = true,
                            onTagClick = { filter = it },
                        )
                    }
                }
            }
        }
    }

    private fun bounds(
        text: String,
        unmerged: Boolean = false,
    ) = compose.onNodeWithText(text, useUnmergedTree = unmerged).fetchSemanticsNode().boundsInRoot

    @Test
    fun `missing metadata and tags leave the same space as a full card`() {
        render(short)

        assertEquals(bounds(short.title).bottom, bounds(long.title).bottom)
        compose.onNodeWithText("1 of 2 ready", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("66 chapters left · 36h 21m", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(short.title).performClick()
        assertEquals(short.id, opened)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h1024dp", fontScale = 2f)
    fun `one tag and many share a baseline with large readable text`() {
        render(short.copy(tags = listOf("Drama")), readable = true)

        assertEquals(bounds(short.title).bottom, bounds(long.title).bottom)
        assertEquals(bounds("Drama").top, bounds("Adventure").top)
        compose.onNodeWithText("Drama").assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp")
    fun `two covers fit on a small phone and only personal listening moves the bar`() {
        render(
            short.copy(
                doneChapters = 2,
                progress = LibraryProgress(chaptersUnplayed = 2, durationSeconds = 100.0, remainingSeconds = 100.0),
            ),
        )

        assertEquals(bounds(short.title).top, bounds(long.title).top)
        compose.onNodeWithText("2 chapters · 1m", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("2 chapters ready", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("book-progress-1", useUnmergedTree = true).assertDoesNotExist()
        val progress = compose.onNodeWithTag("book-progress-2", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(.25f, progress.current, .001f)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 2f)
    fun `large text gets a wider card and the remaining time can wrap without clipping`() {
        val sample = LibraryProgress(remainingLabel = "12h 34m", chaptersUnplayed = 23)
        render(short.copy(progress = sample), readable = true)
        val label = libraryProgressMeta(sample)
        val layouts = mutableListOf<TextLayoutResult>()
        val layout = compose.onNodeWithText(label, useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed().fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        assertTrue(layout.action?.invoke(layouts) == true)
        assertTrue(layouts.single().lineCount >= 2)
        assertTrue(!layouts.single().hasVisualOverflow)
    }

    @Test
    fun `a tag beyond the first three can be reached and filters without opening the book`() {
        render(short)

        compose.onNodeWithTag("book-tags-2", useUnmergedTree = true).performScrollToIndex(3)
        compose
            .onNodeWithText("Magic")
            .performScrollTo()
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("magic", filter)
        assertNull(opened)
    }

    @Test
    fun `more tags can be reached without a swipe or opening the book`() {
        render(short.copy(tags = listOf("Ocean", "Forest", "Volume")))
        compose.onNodeWithText("Ocean").assertIsDisplayed()
        compose.onNodeWithContentDescription("Next tag for Dawn")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        compose.onNodeWithText("Forest").assertIsDisplayed().performClick()
        assertEquals("forest", filter)
        assertNull(opened)
    }

    @Test
    fun `a book waiting for its audio never looks finished`() {
        render(short.copy(doneChapters = 0, progress = LibraryProgress()))
        compose.onNodeWithText("No audio yet", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Caught up", useUnmergedTree = true).assertDoesNotExist()
    }
}
