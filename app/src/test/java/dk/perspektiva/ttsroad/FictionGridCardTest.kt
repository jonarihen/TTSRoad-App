package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.LibraryProgress
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Two 158 dp columns, the narrowest two-up grid in Browse. Measure real text including wrapping. */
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
            progress = LibraryProgress(remainingLabel = "36h 21m", chaptersUnplayed = 66),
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
                    columns = GridCells.Adaptive(minSize = 158.dp),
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
        assertEquals(bounds("1/2 READY", true).top, bounds("92/102 READY", true).top)
        compose.onNodeWithText(short.title).performClick()
        assertEquals(short.id, opened)
    }

    @Test
    @Config(fontScale = 2f)
    fun `one tag and many share a baseline with large readable text`() {
        render(short.copy(tags = listOf("Drama")), readable = true)

        assertEquals(bounds(short.title).bottom, bounds(long.title).bottom)
        assertEquals(bounds("Drama").top, bounds("Adventure").top)
        compose.onNodeWithText("Drama").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `a tag beyond the first three can be reached and filters without opening the book`() {
        render(short)

        compose
            .onNodeWithText("MAGIC")
            .performScrollTo()
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("magic", filter)
        assertNull(opened)
    }
}
