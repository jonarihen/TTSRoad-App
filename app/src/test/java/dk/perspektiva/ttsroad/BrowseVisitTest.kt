package dk.perspektiva.ttsroad

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.BrowseScope
import dk.perspektiva.ttsroad.data.FictionSort
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.huntReviewUrl
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp", application = Application::class)
class BrowseVisitTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `rotation restores each stopped visit and its own query without changing the regular shelf`() {
        var owner = "one"
        lateinit var visit: StoppedBrowseState
        lateinit var setVisit: (StoppedBrowseState) -> Unit
        val tester = StateRestorationTester(compose)
        tester.setContent {
            var current by rememberSaveable(owner, stateSaver = StoppedBrowseState.saver(owner)) {
                mutableStateOf(StoppedBrowseState())
            }
            visit = current
            setVisit = { current = it }
        }
        for (ending in BookEnding.entries) {
            compose.runOnIdle {
                setVisit(
                    StoppedBrowseState(dnfGrid = LazyGridState(80, 52), neverAgainGrid = LazyGridState(45, 80)).apply {
                        this.ending = ending
                        tags = setOf("forest")
                        sources = setOf("epub")
                        regular.edit("pine")
                        regular.request()
                        stopped.edit("birch")
                        stopped.request()
                    },
                )
            }
            tester.emulateSavedInstanceStateRestore()
            compose.runOnIdle {
                assertEquals(ending, visit.ending)
                assertEquals(setOf("forest"), visit.tags)
                assertEquals(setOf("epub"), visit.sources)
                assertEquals("pine", visit.regular.pending?.term)
                assertEquals("birch", visit.stopped.pending?.term)
                assertEquals(80, visit.gridFor(BookEnding.Dnf).firstVisibleItemIndex)
                assertEquals(52, visit.gridFor(BookEnding.Dnf).firstVisibleItemScrollOffset)
                assertEquals(45, visit.gridFor(BookEnding.NeverAgain).firstVisibleItemIndex)
            }
        }
        owner = "two"
        tester.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertNull(visit.ending)
            assertEquals(emptySet<String>(), visit.tags)
            assertEquals("", visit.regular.query)
            assertEquals("", visit.stopped.query)
            assertEquals(0, visit.gridFor(BookEnding.Dnf).firstVisibleItemIndex)
        }
    }

    @Test
    fun `a paused long serial opens at pickup in both stopped lists and the current chapter otherwise`() {
        var ending by mutableStateOf<BookEnding?>(BookEnding.Dnf)
        var known by mutableStateOf(false)
        var row by mutableIntStateOf(119)
        lateinit var list: LazyListState
        compose.setContent {
            TtsRoadTheme {
                key(ending) {
                    val state = rememberLazyListState(initialFirstVisibleItemIndex = 95)
                    list = state
                    ChapterListOpeningEffect(7, state, row, ending, known)
                    LazyColumn(state = state) {
                        item {
                            ending?.let { StoppedBookBanner(it, null, null, false, false, {}) }
                                ?: Text("Active")
                        }
                        items(300) { Text("Chapter " + (it + 1)) }
                    }
                }
            }
        }
        for (stopped in BookEnding.entries) {
            compose.runOnIdle { ending = stopped }
            compose.onNodeWithText("Pick back up").assertIsDisplayed()
            compose.runOnIdle { assertEquals(0, list.firstVisibleItemIndex) }
        }
        compose.runOnIdle { ending = null }
        compose.runOnIdle {
            assertEquals(95, list.firstVisibleItemIndex)
            known = true
        }
        compose.onNodeWithText("Chapter 120").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(120, list.firstVisibleItemIndex)
            row = 220
        }
        compose.runOnIdle { assertEquals(120, list.firstVisibleItemIndex) }
    }

    @Test
    fun `the compact shelf switch and jump to search stay available at large text`() {
        var jumped = false
        var ending by mutableStateOf<BookEnding?>(null)
        var scope by mutableStateOf(BrowseScope.All)
        compose.setContent {
            TtsRoadTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                    BrowseShelfShortcut(
                        scope, ending, showScopes = true, showStopped = true,
                        chooseScope = { scope = it; ending = null },
                        chooseEnding = { ending = it },
                        onTop = { jumped = true },
                    )
                }
            }
        }
        compose.onNodeWithText("All books").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Never again").performClick()
        compose.onNodeWithText("Never again").assertIsDisplayed()
        compose.onNodeWithContentDescription("Switch shelf").performClick()
        compose.onNodeWithText("Following").performClick()
        compose.onNodeWithText("Following").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back to search and filters")
            .assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle {
            assertNull(ending)
            assertEquals(BrowseScope.Following, scope)
            assertEquals(true, jumped)
        }
    }

    @Test
    fun `empty shelf actions distinguish access role filters follows and hidden books`() {
        var admin by mutableStateOf(false)
        var empty by mutableStateOf(true)
        var query by mutableStateOf("")
        var firstStopped by mutableStateOf<BookEnding?>(null)
        val actions = mutableListOf<String>()
        compose.setContent {
            TtsRoadTheme {
                BrowseEmptyCard(
                    query, emptySet(), emptySet(), BrowseScope.Following, null, empty, firstStopped,
                    onClear = { actions += "clear" }, onRefresh = { actions += "refresh" },
                    onAll = { actions += "all" }, onStopped = { actions += it.wire },
                    onImport = if (admin) ({ actions += "add" }) else null,
                )
            }
        }
        fun tap(label: String) = compose.onNodeWithText(label).assertIsDisplayed().performClick()
        compose.onNodeWithText("server owner", substring = true, ignoreCase = true).assertIsDisplayed()
        tap("Refresh")
        compose.runOnIdle { admin = true }
        tap("Add a book")
        compose.runOnIdle { firstStopped = BookEnding.NeverAgain }
        tap("Show stopped books")
        compose.runOnIdle { empty = false }
        tap("See all books")
        compose.runOnIdle { query = "missing" }
        tap("Clear filters")
        assertEquals(listOf("refresh", "add", "never_again", "all", "clear"), actions)
    }

    @Test
    fun `source rating and personal review remain distinct even without a source score`() {
        var rating by mutableStateOf<Double?>(4.5)
        var reviews = 0
        compose.setContent {
            TtsRoadTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    FictionDetailHeader(
                        FictionSummary(7, "Forest", rating = rating), emptyList(), onPlay = {},
                        onReview = { reviews++ },
                    )
                }
            }
        }
        val score = compose.onNodeWithText("Source rating", substring = true, ignoreCase = true)
        val review = compose.onNodeWithText("My review on the web")
        score.performScrollTo().assertIsDisplayed()
        review.performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { rating = null }
        score.assertDoesNotExist()
        review.performScrollTo().performClick()
        assertEquals(2, reviews)
        assertEquals("Source rating", FictionSort.Rating.label)
        assertEquals(
            "https://example.test/books/fiction/7#hunt-feedback-title",
            huntReviewUrl("https://example.test/books/?old=true", 7),
        )
        assertNull(huntReviewUrl("invalid", 7))
    }
}
