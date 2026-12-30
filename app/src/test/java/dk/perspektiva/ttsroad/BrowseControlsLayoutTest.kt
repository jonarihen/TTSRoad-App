package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.BrowseScope
import dk.perspektiva.ttsroad.data.FictionSort
import dk.perspektiva.ttsroad.data.SourceOption
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The controls that narrow the browse grid, on the narrow phone they have to survive.
 *
 * What these cover is the half of the behaviour that the pure functions in `FictionBrowseTest`
 * cannot reach: whether the state a filter is in is *legible*, and whether it is announced to
 * anything but the eye. A filter that is hiding rows while looking exactly like one that is not is
 * the failure mode worth a test — the grid comes back short after a restart and reads as the
 * server having lost the shelf.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class BrowseControlsLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val MinimumTarget = 48.dp

    @Test
    fun `the scope tabs carry their counts and report which is chosen`() {
        compose.setContent {
            TtsRoadTheme {
                BrowseScopeTabs(
                    selected = BrowseScope.All,
                    counts = mapOf(BrowseScope.Following to 12, BrowseScope.All to 240),
                    onSelect = {},
                )
            }
        }

        compose.onNodeWithText("Following  12").assertIsDisplayed()
        compose.onNodeWithText("All  240").assertIsDisplayed()
        // The accent rule is colour alone, so selection has to reach TalkBack some other way.
        compose.onNodeWithText("All  240").assertIsSelected()
        compose.onNodeWithText("Following  12").assertIsNotSelected()
    }

    @Test
    fun `a scope tab is a 48 dp target`() {
        compose.setContent {
            TtsRoadTheme {
                BrowseScopeTabs(
                    selected = BrowseScope.All,
                    counts = mapOf(BrowseScope.Following to 1, BrowseScope.All to 2),
                    onSelect = {},
                )
            }
        }

        compose.onNodeWithText("Following  1").assertHeightIsAtLeast(MinimumTarget)
    }

    /**
     * The scope tabs are an item of a LazyVerticalGrid, where the height constraint is unbounded —
     * so the weighted-spacer pattern these were first written with is worse here than it was in
     * the navigation bar that inspired it. Measured rather than merely displayed, because
     * "displayed" is true of a control that has swallowed the whole grid.
     */
    @Test
    fun `the scope tabs are a strip, not the whole screen`() {
        compose.setContent {
            TtsRoadTheme {
                BrowseScopeTabs(
                    selected = BrowseScope.All,
                    counts = mapOf(BrowseScope.Following to 12, BrowseScope.All to 240),
                    onSelect = {},
                )
            }
        }

        // 800 dp tall window in this class's qualifiers; a tab strip is nowhere near half of it.
        val stripPx = compose.onRoot().fetchSemanticsNode().size.height
        assertTrue("scope tabs are ${stripPx}px tall on an 800px screen", stripPx < 200)
    }

    @Test
    fun `switching tabs reports the tab that was pressed, not the one that was on`() {
        var chosen: BrowseScope? = null
        compose.setContent {
            TtsRoadTheme {
                BrowseScopeTabs(
                    selected = BrowseScope.All,
                    counts = mapOf(BrowseScope.Following to 12, BrowseScope.All to 240),
                    onSelect = { chosen = it },
                )
            }
        }

        compose.onNodeWithText("Following  12").performClick()

        assertEquals(BrowseScope.Following, chosen)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `large text wraps scope counts and long sort names while filter actions remain reachable`() {
        var opened = ""
        compose.setContent {
            TtsRoadTheme(readableText = true) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    BrowseScopeTabs(
                        selected = BrowseScope.All,
                        counts = mapOf(BrowseScope.Following to 1234, BrowseScope.All to 1500),
                        onSelect = {},
                    )
                    BrowseShelfTools(
                        shown = 7,
                        total = 1500,
                        sort = FictionSort.NewChapters,
                        onSort = { opened = "sort" },
                        tags = setOf("Mystery", "Adventure"),
                        onTags = { opened = "tags" },
                        onClearTags = {},
                        sources = setOf("Royal Road"),
                        onSources = { opened = "source" },
                        onClearSources = {},
                        onReset = { opened = "reset" },
                    )
                }
            }
        }

        for (text in listOf("Following  1234", FictionSort.NewChapters.label, "Tags 2", "Source 1")) {
            val result = mutableListOf<TextLayoutResult>()
            val action = compose.onNodeWithText(text, useUnmergedTree = true)
                .performScrollTo().assertIsDisplayed().fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
            assertTrue(action.action?.invoke(result) == true)
            val layout = result.single()
            assertTrue(
                "$text has ${layout.lineCount} lines at ${layout.size}, paragraph " +
                    "${layout.multiParagraph.width} x ${layout.multiParagraph.height}, " +
                    "constraints ${layout.layoutInput.constraints}",
                !layout.hasVisualOverflow,
            )
        }
        for ((control, name) in listOf("Clear tags" to "Mystery", "Clear sources" to "Royal Road")) {
            val clear = compose.onNodeWithContentDescription(control).performScrollTo().getUnclippedBoundsInRoot()
            val tag = compose.onNodeWithText(name).getUnclippedBoundsInRoot()
            assertTrue("$name must have its own row below $control", tag.top >= clear.bottom)
        }
        compose.onNodeWithTag("source-filter-open").performScrollTo().performClick()
        assertEquals("source", opened)
        compose.onNodeWithTag("tags-filter-open").performScrollTo().performClick()
        assertEquals("tags", opened)
        compose.onNodeWithText("Reset filters").performScrollTo().performClick()
        assertEquals("reset", opened)
    }

    @Test
    fun `the tag bar says nothing is filtered when nothing is`() {
        compose.setContent {
            TtsRoadTheme {
                TagFilterBar(active = emptySet(), onOpen = {}, onClear = {})
            }
        }

        compose.onNodeWithText("Tags").assertIsDisplayed()
        // Nothing to undo, so nothing offers to undo it.
        compose.onNodeWithText("Clear").assertDoesNotExist()
    }

    @Test
    fun `an active tag filter says so, names itself, and offers a way out`() {
        // The whole reason this is a bar rather than a row in the sort sheet. A filter that hides
        // rows without saying it is on sends the next reader looking for a bug in the server.
        var cleared = 0
        compose.setContent {
            TtsRoadTheme {
                TagFilterBar(
                    active = setOf("LitRPG", "Progression"),
                    onOpen = {},
                    onClear = { cleared++ },
                )
            }
        }

        compose.onNodeWithText("Tags 2").assertIsDisplayed()
        compose.onNodeWithText("LitRPG").assertIsDisplayed()
        compose.onNodeWithText("Progression").assertIsDisplayed()
        compose.onNodeWithText("Clear").performClick()

        assertEquals(1, cleared)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `selecting the first tag keeps the next one under the same finger`() {
        var selection by mutableStateOf(emptySet<String>())
        compose.setContent {
            TtsRoadTheme(readableText = true) {
                TagFilterSheet(
                    tags = mapOf("litrpg" to "LitRPG", "romance" to "Romance", "adventure" to "Adventure"),
                    selected = selection,
                    onToggle = { selection = selection + it },
                    onClear = { selection = emptySet() },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Clear").assertIsNotEnabled()
        val second = compose.onNodeWithText("Romance").performScrollTo()
        val top = second.getUnclippedBoundsInRoot().top
        compose.onNodeWithText("LitRPG").performClick()
        compose.onNodeWithText("LitRPG").assertIsOn()
        assertEquals(top, second.getUnclippedBoundsInRoot().top)
        second.performClick()
        assertEquals(setOf("litrpg", "romance"), selection)
    }

    @Test
    fun `a tag row is a checkbox that says which way it is set`() {
        // Ticking is ANDing, and a checkbox is the one control everybody reads that way. The state
        // has to be in the semantics tree, not only in the accent colour.
        compose.setContent {
            TtsRoadTheme {
                TagFilterSheet(
                    tags = mapOf("litrpg" to "LitRPG", "romance" to "Romance"),
                    selected = setOf("litrpg"),
                    onToggle = {},
                    onClear = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("LitRPG").assertIsOn()
        compose.onNodeWithText("Romance").assertIsOff()
    }

    @Test
    fun `a tag row is a 48 dp target and toggles the tag it names`() {
        var toggled: String? = null
        compose.setContent {
            TtsRoadTheme {
                TagFilterSheet(
                    tags = mapOf("litrpg" to "LitRPG", "romance" to "Romance"),
                    selected = emptySet(),
                    onToggle = { toggled = it },
                    onClear = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("LitRPG").assertHeightIsAtLeast(MinimumTarget).performClick()

        assertEquals("litrpg", toggled)
    }

    @Test
    fun `the source bar exposes the active labels and a way to clear them`() {
        var cleared = 0
        compose.setContent {
            TtsRoadTheme {
                SourceFilterBar(
                    active = setOf("Royal Road", "EPUB"),
                    onOpen = {},
                    onClear = { cleared++ },
                )
            }
        }

        compose.onNodeWithTag("source-filter-open").assertIsDisplayed().assertHeightIsAtLeast(MinimumTarget)
        compose.onNodeWithText("Royal Road").assertIsDisplayed()
        compose.onNodeWithText("EPUB").assertIsDisplayed()
        compose.onNodeWithText("Clear").performClick()

        assertEquals(1, cleared)
    }

    @Test
    fun `a source row reports its key selection and toggles the option it names`() {
        val royalRoad = SourceOption(key = "royalroad", label = "Royal Road")
        val epub = SourceOption(key = "epub", label = "EPUB")
        var toggled: SourceOption? = null
        compose.setContent {
            TtsRoadTheme {
                SourceFilterSheet(
                    sources = listOf(royalRoad, epub),
                    selected = setOf(royalRoad.key),
                    onToggle = { toggled = it },
                    onClear = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("Royal Road").assertIsOn().assertHeightIsAtLeast(MinimumTarget)
        compose.onNodeWithText("EPUB").assertIsOff().performClick()

        assertEquals(epub, toggled)
    }
}
