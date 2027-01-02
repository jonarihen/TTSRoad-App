package dk.perspektiva.ttsroad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dk.perspektiva.ttsroad.data.WrappedCardKind
import dk.perspektiva.ttsroad.data.WrappedPayloads
import dk.perspektiva.ttsroad.data.WrappedRecap
import dk.perspektiva.ttsroad.data.wrappedCards
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Wrapped screen's states and its story, rendered (#573).
 *
 * Which cards there are is `WrappedTest`'s business. This is about getting through them — the
 * arrows a screen reader uses, the count that says where you are, Show all cards — and about each
 * state saying something different: no Wrapped on this server, a load that failed, an empty year.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class WrappedScreenTest {
    @get:Rule val compose = createComposeRule()

    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build().adapter(WrappedRecap::class.java)
    private val full: WrappedRecap = requireNotNull(adapter.fromJson(WrappedPayloads.Full))
    private val empty: WrappedRecap = requireNotNull(adapter.fromJson(WrappedPayloads.Empty))

    private fun render(
        recap: WrappedRecap?,
        supported: Boolean = true,
        error: String? = null,
        onRetry: () -> Unit = {},
        onPickYear: (Int) -> Unit = {},
        onOpenFiction: ((Int) -> Unit)? = null,
    ) {
        compose.setContent {
            TtsRoadTheme {
                WrappedContent(
                    supported = supported,
                    recap = recap,
                    isLoading = false,
                    error = error,
                    username = "reader",
                    onRetry = onRetry,
                    onPickYear = onPickYear,
                    onOpenFiction = onOpenFiction,
                )
            }
        }
    }

    private fun next() = compose.onNodeWithTag("wrapped-next").performClick()

    @Test
    fun `a server without wrapped says so instead of loading forever`() {
        render(recap = null, supported = false)

        compose.onNodeWithText("This server does not tell Wrapped", substring = true, ignoreCase = true).assertExists()
        compose.onNodeWithText("Gathering your year", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `a first load that failed can be retried`() {
        var retried = 0
        render(recap = null, error = "Your year could not be loaded.", onRetry = { retried++ })

        compose.onNodeWithText("Your year could not be loaded.", ignoreCase = true).assertExists()
        compose.onNodeWithText("Retry").performClick()

        assertEquals(1, retried)
    }

    @Test
    fun `a year that failed to load can be asked for again, with the last one still on screen`() {
        var retried = 0
        render(recap = full, error = "That year could not be loaded.", onRetry = { retried++ })

        compose.onNodeWithText("That year could not be loaded.", ignoreCase = true).assertExists()
        compose.onNodeWithContentDescription("Card 1 of 14: Wrapped 2026").assertExists()
        compose.onNodeWithText("Retry").performClick()

        assertEquals(1, retried)
    }

    @Test
    fun `switching to a shorter year from its last card starts that year at its first card`() {
        // WrappedTest's thin year, a year earlier: fewer cards than the one being left.
        val thin = full.copy(
            year = 2025,
            years = listOf(2026, 2025),
            firstListen = null,
            persona = null,
            topTags = emptyList(),
            topAuthors = emptyList(),
            topFictions = full.topFictions.drop(1),
            binge = null,
            totals = full.totals.copy(words = 0),
        )
        val thinCards = wrappedCards(thin, "reader")
        assertTrue(thinCards.size < 14)
        var shown by mutableStateOf(full)
        compose.setContent {
            TtsRoadTheme {
                WrappedContent(
                    supported = true,
                    recap = shown,
                    isLoading = false,
                    error = null,
                    username = "reader",
                    onRetry = {},
                    onPickYear = {},
                    onOpenFiction = null,
                )
            }
        }
        repeat(13) { next() }
        compose.onNodeWithContentDescription("Card 14 of 14: Wrapped 2026").assertExists()

        // The card sliding out is card 14 of the old year. It must not be looked up in the new
        // year's list, which has no card 14.
        shown = thin
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Card 1 of ${thinCards.size}: ${thinCards.first().kicker}").assertExists()
    }

    @Test
    fun `the story opens on its first card, and the arrows move through it`() {
        render(recap = full)

        compose.onNodeWithTag("wrapped-card-${WrappedCardKind.Intro.name}").assertExists()
        compose.onNodeWithContentDescription("Card 1 of 14: Wrapped 2026").assertExists()
        compose.onNodeWithText("reader, here is your year in stories so far.").assertExists()
        compose.onNodeWithTag("wrapped-previous").assertIsNotEnabled()

        next()
        compose.onNodeWithContentDescription("Card 2 of 14: Where it began").assertExists()
        compose.onNodeWithText("Your year opened with").assertExists()
        compose.onNodeWithTag("wrapped-card-${WrappedCardKind.Intro.name}").assertDoesNotExist()

        compose.onNodeWithTag("wrapped-previous").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Card 1 of 14: Wrapped 2026").assertExists()
    }

    @Test
    fun `the last card goes back to the first`() {
        render(recap = full)
        repeat(13) { next() }

        compose.onNodeWithContentDescription("Card 14 of 14: Wrapped 2026").assertExists()
        compose.onNodeWithTag("wrapped-next").assertIsNotEnabled()
        compose.onNodeWithText("5 chapters marked as played in bulk this year (1h 15m) are not counted.").assertExists()

        compose.onNodeWithText("Watch again").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Card 1 of 14: Wrapped 2026").assertExists()
    }

    @Test
    fun `show all cards lays the year out as one page`() {
        render(recap = full)

        compose.onNodeWithText("Show all cards").performScrollTo().performClick()

        for (kind in WrappedCardKind.entries) {
            compose.onNodeWithTag("wrapped-card-${kind.name}").assertExists()
        }
        compose.onNodeWithTag("wrapped-next").assertDoesNotExist()
        compose.onNodeWithText("One card at a time").assertExists()
    }

    @Test
    fun `a ranked story opens its book`() {
        val opened = mutableListOf<Int>()
        render(recap = full, onOpenFiction = { opened += it })
        repeat(6) { next() }
        compose.onNodeWithContentDescription("Card 7 of 14: Your top stories").assertExists()

        compose.onNodeWithText("The Wandering Inn").performClick()

        assertEquals(listOf(2), opened)
    }

    @Test
    fun `an empty year says so and offers the years that have something`() {
        val picked = mutableListOf<Int>()
        render(recap = empty, onPickYear = { picked += it })
        compose.onNodeWithText("Preview a summary to share").assertDoesNotExist()

        compose.onNodeWithText("Nothing heard in 2024. Pick another year above.", ignoreCase = true).assertExists()
        compose.onNodeWithTag("wrapped-next").assertDoesNotExist()
        compose.onNodeWithText("2026").performClick()

        assertEquals(listOf(2026), picked)
    }

    @Test
    fun `one year is no choice, so no year picker`() {
        render(recap = full)

        // Headings are read without their `//` mark.
        compose.onNodeWithText("Choose a year", ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `the small print says how the year is counted`() {
        render(recap = full)

        compose.onNodeWithText("How your year is counted", ignoreCase = true).assertExists()
        compose.onNodeWithText("Days, months and the time of day are in Europe/Copenhagen.", ignoreCase = true)
            .assertExists()
    }

    @Test
    fun `the arrows are full-size touch targets`() {
        render(recap = full)

        for (tag in listOf("wrapped-previous", "wrapped-next")) {
            compose.onNodeWithTag(tag).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 1.5f)
    fun `sharing previews anonymous text and title consent ends with that dialog`() {
        val shared = mutableListOf<String>()
        val privateTitle = full.topFictions.first().title
        val custom = full.copy(totals = full.totals.copy(minutes = 65, timeLabel = "Reader heard $privateTitle"))
        assertTrue(custom.shareSummary().contains("1 h 5 min of audio"))
        assertFalse(custom.shareSummary().contains("Reader"))
        assertFalse(custom.shareSummary().contains(privateTitle))
        assertFalse(full.shareSummary().contains(privateTitle))
        assertTrue(full.shareSummary(includeTopBook = true).contains(privateTitle))
        compose.setContent {
            TtsRoadTheme { WrappedSharePreview(full, enabled = true, onShare = { shared += it }) }
        }
        fun open() = compose.onNodeWithText("Preview a summary to share").performClick()
        open()
        compose.onNodeWithText(full.shareSummary()).assertExists()
        compose.onNodeWithText("Include my top book’s title").performScrollTo().performClick()
        compose.onNodeWithText(full.shareSummary(includeTopBook = true)).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(shared.isEmpty())
        open()
        compose.onNodeWithText(full.shareSummary()).assertExists()
        compose.onNodeWithText("Share…").performClick()
        assertEquals(listOf(full.shareSummary()), shared)
    }

    @Test
    fun `the listening screen's way in opens wrapped`() {
        var opened = 0
        compose.setContent { TtsRoadTheme { WrappedEntryCard(onOpen = { opened++ }) } }

        compose.onNodeWithText("Your year in stories", substring = true, ignoreCase = true).performClick()

        assertEquals(1, opened)
    }
}
