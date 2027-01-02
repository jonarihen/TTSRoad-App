package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.player.BookmarkMarker
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.player.QueueItem
import dk.perspektiva.ttsroad.player.SleepTimerMode
import dk.perspektiva.ttsroad.player.SleepTimerState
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
 * #101: every control below the cover was laid out past the bottom of a short window.
 *
 * The cover was the only weighted child of the player's root `Column`, so it absorbed whatever
 * height was spare — and when there was none spare it collapsed to zero and Compose had nothing
 * left to try. Title, scrubber, buffer bar, the 68 dp transport row and the whole tertiary action
 * area were simply placed below the window, with no scroll and no alternative layout.
 *
 * On a player that is not a cosmetic problem. Pause, the sleep timer and chapter navigation being
 * unreachable in landscape is the failure, and landscape is where a phone spends its time in a car
 * mount.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerLayoutTest {
    @get:Rule val compose = createComposeRule()

    /** Every action the player offers, by the content description or label a user would hit. */
    private val transportControls = listOf(
        "Previous chapter",
        "Back 30s",
        "Pause",
        "Forward 30s",
        "Next chapter",
    )

    /** The icon actions, which carry no visible label — the head group and the scrubber group. */
    private val iconActions = listOf(
        "Read along",
        "Chapters, 2 of 12",
        "Up next",
        "Jump back to where you were",
        "Bookmark this moment",
        "Report a mispronunciation",
    )

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h360dp")
    fun `every player action is reachable in landscape`() {
        renderPlayer()

        for (description in transportControls + iconActions) {
            compose.onNodeWithContentDescription(description).performScrollTo().assertIsDisplayed()
        }
        // What is left with a written label is the three settings, and they say their own state.
        for (label in listOf("Speed 1×", "Sleep", "Skip silence")) {
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h152dp-land")
    fun `landscape transport fits between the phone bars without scrolling`() {
        checkLandscapePlayer(640, 152)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w560dp-h216dp-land")
    fun `the navigation rail leaves room for the cover and immediate transport`() {
        checkLandscapePlayer(560, 216)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34], qualifiers = "w480dp-h152dp-land", fontScale = 2f)
    fun `the narrowest landscape layout keeps transport and seeking visible at double text size`() {
        checkLandscapePlayer(480, 152)
        compose.onNodeWithText(ChapterTitle).performScrollTo().assertIsDisplayed().assertWidthIsAtLeast(300.dp)
        compose.onNodeWithText("Some Very Long Serial Indeed").performScrollTo().assertIsDisplayed()
            .assertWidthIsAtLeast(300.dp)
    }

    private fun checkLandscapePlayer(width: Int, height: Int) {
        val actions = mutableListOf<String>()
        renderPlayer(
            onOpenCover = { actions += "cover" },
            onPreviousChapter = { actions += "previous" },
            onSkipBack = { actions += "back" },
            onTogglePlayPause = { actions += "pause" },
            onSkipForward = { actions += "forward" },
            onNextChapter = { actions += "next" },
        )

        compose.onRoot().assertWidthIsEqualTo(width.dp).assertHeightIsEqualTo(height.dp)
        // Check clipped bounds before any interaction. performScrollTo would hide this regression.
        checkTransportBounds()
        compose.onNodeWithContentDescription("Position").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            .assert(hasStateDescription("1 minute 1 second of 30 minutes, 40 percent buffered"))
        compose.onNodeWithContentDescription(CoverLabel).assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        for (description in transportControls) compose.onNodeWithContentDescription(description).performClick()
        assertEquals(listOf("cover", "previous", "back", "pause", "forward", "next"), actions)
        for (description in iconActions + listOf("Speed 1 times", "Sleep timer", "Skip silence")) {
            compose.onNodeWithContentDescription(description).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h520dp")
    fun `wrapped settings remain reachable with a long title, a bookmark and a running timer`() {
        checkWrappedSettings()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h528dp")
    fun `a regular phone with three-button navigation can scroll to the final player row`() {
        checkWrappedSettings()
    }

    private fun checkWrappedSettings() {
        val actions = mutableListOf<String>()
        renderPlayer(
            fictionTitle = "The Sea at Midnight and the Long Way Back Across the Mountains",
            skipSilence = true,
            sleepTimerState = SleepTimerState(mode = SleepTimerMode.Duration, remainingMs = 3_600_000L),
            bookmarkMarkers = listOf(BookmarkMarker(1, "Opening", 60_000L, 1f / 30f)),
            actionFeedback = PlayerActionFeedback("Bookmarked at 1:00"),
            onOpenSleepTimer = { actions += "sleep" },
            onToggleSkipSilence = { actions += "silence" },
        )

        compose.onNodeWithContentDescription("1 bookmark in this chapter").performScrollTo().assertIsDisplayed()
        for (description in listOf("Sleep timer, 1 hour left", "Skip silence")) {
            compose.onNodeWithContentDescription(description).performScrollTo()
                .assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        }
        assertEquals(listOf("sleep", "silence"), actions)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h560dp")
    fun `a regular phone with room for artwork keeps the wide cover`() {
        renderPlayer()

        compose.onNode(hasScrollAction()).assertDoesNotExist()
        compose.onNodeWithTag(PlayerArtworkTag).assertWidthIsEqualTo(312.dp).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription("Skip silence").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h800dp")
    fun `transport controls remain full size in bounds and do not overlap at 320dp`() {
        renderPlayer()
        checkTransportBounds()
    }

    private fun checkTransportBounds() {
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val bounds = transportControls.map {
            compose.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot
        }
        bounds.forEach {
            assertTrue("transport target $it must be at least 48dp", it.width >= 48f && it.height >= 48f)
            assertTrue("transport target $it must remain inside $root", root.contains(it.topLeft) && root.contains(it.bottomRight))
        }
        bounds.indices.forEach { first ->
            ((first + 1) until bounds.size).forEach { second ->
                assertTrue("transport targets overlap: ${bounds[first]} and ${bounds[second]}", !bounds[first].overlaps(bounds[second]))
            }
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    fun `the chapter position survives the move to an icon`() {
        // The count was the one thing "CHAPTERS 53/246" said that a list glyph cannot, so it rides
        // along as a badge. Losing it would make the player the only screen that cannot say how far
        // through the book you are.
        renderPlayer()

        compose.onNodeWithText("2/12").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    fun `marking the moment sits nearer the thumb than leaving the player does`() {
        // #159's split, kept but re-expressed for the layout that replaced the eight-button wall.
        //
        // The rule is still "changes or marks what is playing right now" against "takes me
        // somewhere else". What changed is how rank is spent: the marking group moved *down* onto
        // the scrubber, beside the transport row where the thumb already is, and the navigation
        // group moved up into the player's head, deliberately out of reach. Bottom is the prize on
        // a phone, so this asserts the opposite ordering to the one #159 left behind — and it is
        // the same rule, not a reversal of it.
        renderPlayer()

        val markTop = listOf("Bookmark this moment", "Report a mispronunciation")
            .map { compose.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot.top }
            .min()
        val leaveTop = listOf("Read along", "Chapters, 2 of 12", "Up next")
            .map { compose.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot.top }
            .max()

        assertTrue(
            "marking actions ($markTop) must sit below navigation actions ($leaveTop)",
            markTop > leaveTop,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    fun `the marking group stays within reach of the transport row`() {
        // The other half of the claim above, and the one that would quietly rot: "below the head"
        // is satisfied by anything, including a control pushed under the toolbar at the very foot.
        // What the split is actually buying is adjacency to the controls the thumb is already on.
        renderPlayer()

        val bookmarkBottom = compose.onNodeWithContentDescription("Bookmark this moment")
            .fetchSemanticsNode().boundsInRoot.bottom
        val pauseTop = compose.onNodeWithContentDescription("Pause")
            .fetchSemanticsNode().boundsInRoot.top
        val screenHeight = compose.onRoot().fetchSemanticsNode().boundsInRoot.height

        assertTrue(
            "the bookmark ($bookmarkBottom) must sit above the transport row ($pauseTop)",
            bookmarkBottom <= pauseTop,
        )
        assertTrue(
            "the bookmark ($bookmarkBottom) must be in the lower half of an 891 dp window",
            bookmarkBottom > screenHeight / 2,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    fun `the foot of the player holds three settings and nothing else`() {
        renderPlayer()

        val pause = compose.onNodeWithContentDescription("Pause").fetchSemanticsNode().boundsInRoot
        for (label in listOf("Speed 1×", "Sleep", "Skip silence")) {
            val setting = compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$label overlaps the transport", setting.top >= pause.bottom)
        }
        for (gone in listOf("Read", "Bookmark", "Said wrong", "Jump back", "Up next", "Chapters 2/12")) {
            compose.onNodeWithText(gone).assertDoesNotExist()
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp")
    fun `skip silence says which way it is set`() {
        // It moved out of the speed sheet, where it was a switch, onto a button that has to carry
        // its own state — a toggle you cannot read is one people press twice to find out.
        renderPlayer(skipSilence = true)

        compose.onNodeWithText("Skip silence on").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun `one timeline announces buffer progress and seeks once on release`() {
        val seeks = mutableListOf<Long>()
        renderPlayer(onSeek = { seeks += it }, speed = 1.5f)
        compose.onNodeWithText("Now playing", ignoreCase = true, substring = true).assertDoesNotExist()
        compose.onNodeWithText("19:19 left").assertIsDisplayed()
        compose.onNodeWithContentDescription("Position")
            .assert(hasStateDescription("1 minute 1 second of 30 minutes, 40 percent buffered"))
            .performTouchInput { swipe(centerLeft, center, durationMillis = 250) }
        compose.waitForIdle()
        assertEquals(1, seeks.size)
        assertTrue("seek should land near the midpoint", seeks.single() in 780_000L..1_020_000L)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun `the full height of the timeline accepts a tap above the visible handle`() {
        val seeks = mutableListOf<Long>()
        renderPlayer(onSeek = { seeks += it })

        compose.onNodeWithContentDescription("Position")
            .assertHeightIsAtLeast(48.dp)
            .performTouchInput { click(Offset(center.x, 3.dp.toPx())) }
        compose.waitForIdle()
        assertTrue("expected one seek to the midpoint, got $seeks", seeks.single() in 870_000L..930_000L)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun `pending playback offers pause before the first sound`() {
        var toggles = 0
        renderPlayer(waitingForAudio = true, onTogglePlayPause = { toggles++ })
        compose.onNodeWithText("Buffering").assertIsDisplayed()
        compose.onNodeWithContentDescription("Pause").assert(hasStateDescription("Buffering")).performClick()
        assertEquals(1, toggles)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h360dp")
    fun `the primary control still works once scrolled to in landscape`() {
        var toggled = 0
        renderPlayer(onTogglePlayPause = { toggled++ })

        compose.onNodeWithContentDescription("Pause").performScrollTo().performClick()

        assertEquals(1, toggled)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h360dp")
    fun `a short window scrolls`() {
        renderPlayer()

        compose.onNode(hasScrollAction()).assertExists()
    }

    /**
     * Portrait must *not* scroll. The tall layout gives its leftover height to the cover, and a
     * scrolling container has no leftover height to give — so if this ever starts passing, the
     * artwork has silently stopped filling the screen on every phone held the normal way.
     */
    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun `portrait keeps the tall layout and does not scroll`() {
        renderPlayer()

        compose.onNode(hasScrollAction()).assertDoesNotExist()
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
    }

    /**
     * The second way to run out of room, and the one a viewport-only breakpoint misses entirely: an
     * ordinary portrait phone at a large display size. The window is a perfectly normal 640 dp and
     * the text in it is half again as tall, so the fixed content outgrows the screen exactly as it
     * does in landscape.
     */
    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp", fontScale = 1.5f)
    fun `a large display size takes the same exit as a short window`() {
        renderPlayer()

        compose.onNode(hasScrollAction()).assertExists()
        compose.onNodeWithContentDescription("Pause").performScrollTo().assertIsDisplayed()
    }

    /** 200 %, the largest font Android offers and the size WCAG 1.4.4 asks to survive (#354). */
    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the largest font keeps transport in view on first entry even with bars and long titles`() {
        renderPlayer(
            fictionTitle = "The Clockwork Forest and the Astonishing Return of the Lost Cartographer",
            onOpenBook = {},
            availableHeight = 440,
        )
        compose.onNode(hasScrollAction()).assertExists()
        checkTransportBounds()
        for (description in transportControls) {
            compose.onNodeWithContentDescription(description).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithContentDescription("Skip silence").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun `the single chapter player opens the book separately from the cover and play control`() {
        val actions = mutableListOf<String>()
        renderPlayer(
            onOpenBook = { actions += "book" },
            onOpenCover = { actions += "cover" },
            onTogglePlayPause = { actions += "play" },
            queueSize = 1,
        )
        compose.onNodeWithText("Some Very Long Serial Indeed")
            .assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("book"), actions)
        compose.onNodeWithContentDescription(CoverLabel).performClick()
        assertEquals(listOf("book", "cover"), actions)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp")
    fun `a short book title still has a full size touch target`() {
        var opened = false
        renderPlayer(fictionTitle = "It", onOpenBook = { opened = true })
        compose.onNodeWithText("It")
            .assertIsDisplayed().assertHasClickAction()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(opened)
    }

    /**
     * #564: a book-shaped cover was "really small and centered". The frame kept the cover's 7:10
     * shape inside whatever height the controls left, so on a phone its width was a function of
     * that height alone. It now takes the width and crops the cover to the room.
     */
    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun `the artwork fills the width of a phone`() {
        renderPlayer()

        // 360 dp less the player's 24 dp margins.
        compose.onNodeWithTag(PlayerArtworkTag).assertWidthIsEqualTo(312.dp)
        // And it did not buy that width by pushing the transport off the screen.
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
        compose.onNode(hasScrollAction()).assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun `tapping the artwork opens the cover`() {
        var opened = 0
        renderPlayer(onOpenCover = { opened++ })

        compose.onNodeWithContentDescription(CoverLabel).performClick()

        assertEquals(1, opened)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h360dp")
    fun `the landscape thumbnail opens the cover too`() {
        var opened = 0
        renderPlayer(onOpenCover = { opened++ })

        compose.onNodeWithContentDescription(CoverLabel).performScrollTo().performClick()

        assertEquals(1, opened)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun `artwork with nothing to open is not offered as a control`() {
        // No cover, so no callback: the frame stays the decoration it always was (#355) rather
        // than a button that opens an empty viewer.
        renderPlayer()

        compose.onNodeWithContentDescription(CoverLabel).assertDoesNotExist()
    }

    private fun renderPlayer(
        onTogglePlayPause: () -> Unit = {},
        onPreviousChapter: () -> Unit = {},
        onSkipBack: () -> Unit = {},
        onSkipForward: () -> Unit = {},
        onNextChapter: () -> Unit = {},
        skipSilence: Boolean = false,
        onOpenCover: (() -> Unit)? = null,
        onOpenBook: (() -> Unit)? = null,
        availableHeight: Int? = null,
        queueSize: Int = 12,
        waitingForAudio: Boolean = false,
        onSeek: (Long) -> Unit = {},
        speed: Float = 1f,
        fictionTitle: String = "Some Very Long Serial Indeed",
        sleepTimerState: SleepTimerState = SleepTimerState(),
        bookmarkMarkers: List<BookmarkMarker> = emptyList(),
        actionFeedback: PlayerActionFeedback? = null,
        onOpenSleepTimer: () -> Unit = {},
        onToggleSkipSilence: () -> Unit = {},
    ) {
        compose.setContent {
            TtsRoadTheme {
                PlayerScreenBody(
                    modifier = availableHeight?.let { Modifier.height(it.dp) } ?: Modifier,
                    onOpenBook = onOpenBook,
                    playerState = PlayerUiState(
                        title = ChapterTitle,
                        fictionTitle = fictionTitle,
                        isPlaying = !waitingForAudio,
                        waitingForAudio = waitingForAudio,
                        speed = speed,
                        hasMedia = true,
                        positionMs = 61_000L,
                        durationMs = 1_800_000L,
                        bufferedPercentage = 40,
                        queue = List(queueSize) { QueueItem(mediaId = "chapter:$it", title = "Chapter $it") },
                        currentIndex = if (queueSize == 1) 0 else 1,
                        hasNext = queueSize > 1,
                    ),
                    skipIntervalMs = 30_000L,
                    sleepTimerState = sleepTimerState,
                    actionFeedback = actionFeedback,
                    bookmarkMarkers = bookmarkMarkers,
                    canRead = true,
                    canBookmark = true,
                    canReportPronunciation = true,
                    canJumpBack = true,
                    canOpenQueue = true,
                    skipSilence = skipSilence,
                    onRetry = {},
                    onSeek = onSeek,
                    onPreviousChapter = onPreviousChapter,
                    onSkipBack = onSkipBack,
                    onTogglePlayPause = onTogglePlayPause,
                    onSkipForward = onSkipForward,
                    onNextChapter = onNextChapter,
                    onOpenSpeed = {},
                    onOpenSleepTimer = onOpenSleepTimer,
                    onToggleSkipSilence = onToggleSkipSilence,
                    onRead = {},
                    onBookmark = {},
                    onReportPronunciation = {},
                    onOpenJumpBack = {},
                    onOpenChapters = {},
                    onOpenQueue = {},
                    onOpenCover = onOpenCover,
                )
            }
        }
    }

    private companion object {
        const val ChapterTitle = "Chapter 47: The Lighthouse Keeper Does Not Sleep"

        /** What the artwork is called once it does something: the book's title, not the chapter's. */
        const val CoverLabel = "Cover of Some Very Long Serial Indeed"
    }
}
