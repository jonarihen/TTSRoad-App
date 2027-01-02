package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.ChapterNotificationChapter
import dk.perspektiva.ttsroad.data.ChapterNotificationEntry
import dk.perspektiva.ttsroad.data.ChapterNotificationFiction
import dk.perspektiva.ttsroad.data.ChapterNotificationState
import dk.perspektiva.ttsroad.data.ChapterNotificationsResponse
import dk.perspektiva.ttsroad.data.FakeSessionStore
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class NewChaptersUiTest {
    @get:Rule val compose = createComposeRule()

    private val fakeRepo = TtsRoadRepository(FakeSessionStore(SessionState()))

    @Test
    fun `a restored book offers retry after offline discovery and stays quiet while checking`() {
        var retries = 0
        var offline by mutableStateOf(false)
        compose.setContent {
            TtsRoadTheme { RestoreChapterNotices(PaddingValues(0.dp), offline) { retries++ } }
        }
        compose.onNodeWithText("Retry").assertDoesNotExist()
        compose.runOnIdle { offline = true }
        compose.onNodeWithText("Reconnect to check for new chapters.").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun `shows loading state initially`() {
        val state = NewChaptersState().apply {
            isLoading = true
            loadedOnce = false
        }
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    padding = PaddingValues(0.dp),
                    state = state,
                    repository = fakeRepo,
                    onPlay = {},
                    onSelectBook = {},
                    onOpenFiction = {},
                )
            }
        }
        compose.onNodeWithText("Loading new chapters…").assertIsDisplayed()
    }

    @Test
    fun `shows honest unsupported state without retry button`() {
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            isUnsupported = true
        }
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    padding = PaddingValues(0.dp),
                    state = state,
                    repository = fakeRepo,
                    onPlay = {},
                    onSelectBook = {},
                    onOpenFiction = {},
                )
            }
        }
        compose.onNodeWithText("This server can't tell the app about new chapters yet. Ask whoever set up your server to update it.").assertIsDisplayed()
        compose.onNodeWithText("Retry").assertDoesNotExist()
    }

    @Test
    fun `shows error state with refresh button`() {
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = false
            error = "Could not reach server"
        }
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    padding = PaddingValues(0.dp),
                    state = state,
                    repository = fakeRepo,
                    onPlay = {},
                    onSelectBook = {},
                    onOpenFiction = {},
                )
            }
        }
        compose.onNodeWithText("Could not reach server").assertIsDisplayed()
        compose.onNodeWithText("Refresh").assertIsDisplayed().assertHasClickAction()
    }

    @Test
    fun `backlog row shows server wording and alert tag while retaining chapter context and actions`() {
        val entry = ChapterNotificationEntry(
            id = 10,
            kind = "backlog",
            backlogSeconds = 7200.5,
            message = "2 hours ready to listen",
            state = "ready",
            playable = true,
            dismissible = true,
            fiction = ChapterNotificationFiction(id = 7, title = "Test Serial"),
            chapter = ChapterNotificationChapter(id = 101, title = "The Arrival", chapterNumber = 1.0),
        )
        var played: ChapterNotificationEntry? = null
        var opened: ChapterNotificationEntry? = null
        showEntry(entry, onPlay = { played = it }, onOpenFiction = { opened = it })

        compose.onNodeWithText("Test Serial").assertIsDisplayed()
        compose.onNodeWithText("Backlog alert").assertIsDisplayed()
        compose.onNodeWithText("2 hours ready to listen").assertIsDisplayed()
        compose.onNodeWithText("The Arrival").assertIsDisplayed()
        compose.onNodeWithText("Chapter 1  ·  ready to listen").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play The Arrival from Test Serial").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(entry, played)
        compose.onNodeWithText("Dismiss").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("Test Serial").performClick()
        assertEquals(entry, opened)
    }

    @Test
    fun `chapter row also prefers server wording without a backlog tag`() {
        val entry = ChapterNotificationEntry(
            id = 10,
            message = "A new chapter is ready",
            state = "ready",
            fiction = ChapterNotificationFiction(title = "Test Serial"),
            chapter = ChapterNotificationChapter(title = "The Arrival", chapterNumber = 1.0),
        )
        showEntry(entry)

        compose.onNodeWithText("A new chapter is ready").assertIsDisplayed()
        compose.onNodeWithText("The Arrival").assertIsDisplayed()
        compose.onNodeWithText("Backlog alert").assertDoesNotExist()
    }

    @Test
    fun `rows fall back to chapter title when server wording is absent or blank`() {
        val entry = ChapterNotificationEntry(
            id = 10,
            state = "ready",
            fiction = ChapterNotificationFiction(title = "Test Serial"),
            chapter = ChapterNotificationChapter(title = "The Arrival", chapterNumber = 1.0),
        )
        val state = showEntry(entry)

        for (kind in listOf("chapter", "backlog")) {
            for (message in listOf(null, "", " \n\t")) {
                compose.runOnIdle {
                    state.notifications = listOf(entry.copy(kind = kind, message = message))
                }
                compose.onNodeWithText("Test Serial").assertIsDisplayed()
                compose.onNodeWithText("The Arrival").assertIsDisplayed()
                compose.onNodeWithText("Chapter 1  ·  ready to listen").assertIsDisplayed()
                if (kind == "backlog") {
                    compose.onNodeWithText("Backlog alert").assertIsDisplayed()
                } else {
                    compose.onNodeWithText("Backlog alert").assertDoesNotExist()
                }
            }
        }
    }

    @Test
    fun `backlog actions follow server flags independently of ready state`() {
        val entry = ChapterNotificationEntry(
            id = 10,
            kind = "backlog",
            message = "2 hours ready to listen",
            state = "ready",
            playable = false,
            dismissible = false,
            fiction = ChapterNotificationFiction(title = "Test Serial"),
            chapter = ChapterNotificationChapter(title = "The Arrival"),
        )
        val state = showEntry(entry)

        compose.onNodeWithText("2 hours ready to listen").assertIsDisplayed()
        compose.onNodeWithText("Details").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play The Arrival from Test Serial").assertDoesNotExist()
        compose.onNodeWithText("Dismiss").assertDoesNotExist()

        compose.runOnIdle {
            state.notifications = listOf(entry.copy(playable = true))
        }
        compose.onNodeWithContentDescription("Play The Arrival from Test Serial").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("Dismiss").assertDoesNotExist()

        compose.runOnIdle {
            state.notifications = listOf(entry.copy(dismissible = true))
        }
        compose.onNodeWithContentDescription("Play The Arrival from Test Serial").assertDoesNotExist()
        compose.onNodeWithText("Dismiss").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun `a numbered waiting chapter shows conversion progress without repeating its number`() {
        val entry = ChapterNotificationEntry(
            id = 12,
            state = "pulled",
            fiction = ChapterNotificationFiction(id = 7, title = "The Garden"),
            chapter = ChapterNotificationChapter(
                id = 112,
                title = "Chapter 12 · The Gate",
                chapterNumber = 12.0,
                status = "converting",
                ttsProgress = 62,
            ),
        )
        showEntry(entry)
        compose.onNodeWithText("Chapter 12 · The Gate").assertIsDisplayed()
        compose.onNodeWithText("Getting ready 62%").assertIsDisplayed()
        compose.onNodeWithText("Dismiss").assertDoesNotExist()
        compose.onNodeWithContentDescription("Play Chapter 12 · The Gate from The Garden").assertDoesNotExist()
        compose.onNodeWithText("Details").performClick()
        compose.onNodeWithText("Converted: 62%", substring = true).assertIsDisplayed()
    }

    @Test
    fun `a failed play is shown inline instead of vanishing`() {
        val entry = ChapterNotificationEntry(
            id = 10,
            state = "ready",
            playable = true,
            dismissible = true,
            fiction = ChapterNotificationFiction(id = 7, title = "Test Serial"),
            chapter = ChapterNotificationChapter(id = 101, title = "The Arrival", chapterNumber = 1.0),
        )
        val events = mutableListOf<Int>()
        val state = showEntry(entry, onPlay = {
            events += it.chapter.id
            if (events.size == 1) throw java.io.IOException("Server unreachable")
        })

        compose.onNodeWithContentDescription("Play The Arrival from Test Serial").performClick()

        compose.onNodeWithText("Server unreachable").assertIsDisplayed()
        compose.onNodeWithText("Retry Play").assertIsDisplayed()
        // The row is usable again once the attempt has finished.
        compose.onNodeWithContentDescription("Play The Arrival from Test Serial").assertIsEnabled()
        compose.onNodeWithText("Retry Play").performClick()
        assertEquals(listOf(101, 101), events)
        assertEquals(0, state.refreshRequest)
        compose.onNodeWithText("Server unreachable").assertDoesNotExist()
    }

    @Test
    fun `a failed open is shown inline instead of vanishing`() {
        val entry = ChapterNotificationEntry(
            id = 10,
            state = "pulled",
            fiction = ChapterNotificationFiction(id = 7, title = "Test Serial"),
            chapter = ChapterNotificationChapter(id = 101, title = "The Arrival", chapterNumber = 1.0),
        )
        showEntry(entry, onOpenFiction = { error("Fiction is gone") })

        compose.onNodeWithText("Test Serial").performClick()

        compose.onNodeWithText("Fiction is gone").assertIsDisplayed()
    }

    private fun showEntry(
        entry: ChapterNotificationEntry,
        onPlay: suspend (ChapterNotificationEntry) -> Unit = {},
        onOpenFiction: suspend (ChapterNotificationEntry) -> Unit = {},
    ): NewChaptersState {
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            notifications = listOf(entry)
        }
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    padding = PaddingValues(0.dp),
                    state = state,
                    repository = fakeRepo,
                    onPlay = { onPlay(it.single()) },
                    onSelectBook = {},
                    onOpenFiction = onOpenFiction,
                )
            }
        }
        return state
    }

    @Test
    fun `play and dismiss buttons are 48dp targets and honour busy state`() {
        var played = 0
        val finish = CompletableDeferred<Unit>()
        val entry = ChapterNotificationEntry(
            id = 10,
            state = ChapterNotificationState.Ready.wire,
            playable = true,
            dismissible = true,
            fiction = ChapterNotificationFiction(title = "Test Serial"),
            chapter = ChapterNotificationChapter(title = "Chapter 1", chapterNumber = 1.0),
        )
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            notifications = listOf(entry)
        }

        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    padding = PaddingValues(0.dp),
                    state = state,
                    repository = fakeRepo,
                    onPlay = {
                        played++
                        finish.await()
                    },
                    onSelectBook = {},
                    onOpenFiction = {},
                )
            }
        }

        val playBtn = compose.onNodeWithContentDescription("Play Chapter 1 from Test Serial")
        val dismissBtn = compose.onNodeWithText("Dismiss")

        playBtn.assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()

        dismissBtn.assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()

        compose.onNodeWithText("Details").assertDoesNotExist()
        playBtn.performClick()
        try {
            assertEquals(1, played)
            playBtn.assertIsNotEnabled()
            dismissBtn.assertIsNotEnabled()
            compose.onNode(
                hasContentDescription("Play Chapter 1 from Test Serial") and hasAnyDescendant(hasTestTag("notice-progress")),
                useUnmergedTree = true,
            ).assertExists()
            compose.onAllNodesWithTag("notice-progress", useUnmergedTree = true).assertCountEquals(1)
        } finally {
            finish.complete(Unit)
        }
        compose.onAllNodesWithTag("notice-progress", useUnmergedTree = true).assertCountEquals(0)
        playBtn.assertIsEnabled()
        dismissBtn.assertIsEnabled()
    }

    private fun ready(id: Int, fictionId: Int, fiction: String) = ChapterNotificationEntry(
        id = id,
        state = ChapterNotificationState.Ready.wire,
        playable = true,
        dismissible = true,
        fiction = ChapterNotificationFiction(id = fictionId, title = fiction),
        chapter = ChapterNotificationChapter(id = 1000 + id, title = "Chapter $id"),
    )

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun `one pending chapter blocks other rows and old callbacks until the action finishes`() {
        val finish = CompletableDeferred<Unit>()
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            notifications = listOf(ready(1, 7, "Oak").copy(dismissible = false), ready(2, 7, "Oak"))
        }
        val played = mutableListOf<Int>()
        var opened = 0
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    PaddingValues(0.dp), state, fakeRepo, selectedKey = "id:7",
                    onSelectBook = {},
                    onOpenFiction = { opened++ },
                    onPlay = { entries ->
                        played += entries.first().id
                        finish.await()
                    },
                )
            }
        }
        val first = compose.onNodeWithContentDescription("Play Chapter 1 from Oak")
        val second = compose.onNodeWithContentDescription("Play Chapter 2 from Oak")
        val open = compose.onNodeWithText("Open book")
        val refresh = compose.onNodeWithContentDescription("Refresh")
        val controls = listOf(first, second, open, refresh, compose.onNodeWithText("Play new"), compose.onNodeWithText("Dismiss"))

        // Capture the enabled handlers to reproduce closely spaced taps before recomposition.
        val taps = listOf(first, second, open, refresh).map {
            requireNotNull(it.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        }
        compose.runOnIdle { taps.forEach { tap -> tap() } }
        try {
            controls.forEach { it.assertIsNotEnabled() }
            compose.runOnIdle {
                assertEquals(listOf(1), played)
                assertEquals(0, opened)
                assertEquals(0, state.refreshRequest)
            }
        } finally {
            finish.complete(Unit)
        }
        controls.forEach { it.assertIsEnabled() }
        second.performClick()
        compose.runOnIdle { assertEquals(listOf(1, 2), played) }
    }

    @Test
    fun `play new shows progress on the book action only even for a single playable chapter`() {
        val finish = CompletableDeferred<Unit>()
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            notifications = listOf(
                ready(1, 7, "Oak").copy(dismissible = true),
                ready(2, 7, "Oak").copy(state = "pulled", playable = false, dismissible = false),
            )
        }
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    PaddingValues(0.dp), state, fakeRepo, selectedKey = "id:7",
                    onSelectBook = {}, onOpenFiction = {}, onPlay = { finish.await() },
                )
            }
        }
        val play = compose.onNodeWithText("Play new")
        play.performClick()
        try {
            play.assertIsNotEnabled()
            compose.onNodeWithText("Dismiss").assertIsNotEnabled()
            compose.onNodeWithContentDescription("Play Chapter 1 from Oak").assertIsNotEnabled()
            compose.onAllNodesWithTag("notice-progress", useUnmergedTree = true).assertCountEquals(1)
            compose.onNode(
                hasClickAction() and hasAnyDescendant(hasText("Play new")) and
                    hasAnyDescendant(hasTestTag("notice-progress")),
                useUnmergedTree = true,
            ).assertExists()
        } finally {
            finish.complete(Unit)
        }
        play.assertIsEnabled()
        compose.onAllNodesWithTag("notice-progress", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `a long shelf filters books and opens just the selected book in reading order`() {
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            notifications = (43 downTo 41).map { ready(it, 7, "Oak") } +
                (1..10).map { ready(it, it + 30, "Book $it").copy(state = "pulled", playable = false) }
        }
        var played = emptyList<Int>()
        var opened = 0
        compose.setContent {
            var key by remember { mutableStateOf<String?>(null) }
            TtsRoadTheme {
                NewChaptersScreen(
                    PaddingValues(0.dp), state, fakeRepo, selectedKey = key,
                    onSelectBook = { key = it },
                    onPlay = { entries -> played = entries.map { it.chapter.id } },
                    onOpenFiction = { opened = it.fiction.id },
                )
            }
        }
        compose.onNodeWithText("Chapter 41").assertDoesNotExist()
        compose.onNodeWithContentDescription("Find a book").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("oAk")
        compose.onNodeWithText("Playable").performClick()
        compose.onNodeWithText("3 ready").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play new chapters of Oak").performScrollTo().performClick()
        assertEquals(listOf(1041, 1042, 1043), played)
        compose.onNodeWithText("Oak").performClick()
        played = emptyList()
        compose.onNodeWithText("Play new").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(1041, 1042, 1043), played)
        compose.onNodeWithText("Open book").performClick()
        assertEquals(7, opened)
        compose.onNodeWithText("Book 1").assertDoesNotExist()
        compose.onNodeWithText("Chapter 41").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play Chapter 41 from Oak").performClick()
        assertEquals(listOf(1041), played)
        compose.runOnIdle { state.notifications = state.notifications.filter { it.fiction.id != 7 } }
        compose.onNodeWithText("No more updates for this book").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp", fontScale = 1.6f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a narrow shelf keeps counts and a named play target apart at large text`() {
        val title = "The Last Cartographer of Silver Bay"
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            notifications = listOf(
                ready(1, 7, title),
                ready(2, 7, title).copy(state = "pulled", playable = false),
                ready(3, 7, title).copy(state = "stalled", playable = false),
                ready(4, 9, "The Crossing").copy(state = "pulled", playable = false),
            )
        }
        var selected: String? = null
        var played = emptyList<Int>()
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    PaddingValues(0.dp), state, fakeRepo,
                    onSelectBook = { selected = it },
                    onPlay = { entries -> played = entries.map { it.id } },
                    onOpenFiction = {},
                )
            }
        }
        val all = compose.onNodeWithText("All").assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        val playable = compose.onNodeWithText("Playable").assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
        assertEquals(all.top, playable.top)
        assertTrue(all.right < playable.left)
        val play = compose.onNodeWithContentDescription("Play new chapters of $title")
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performScrollTo()
        val bounds = play.getUnclippedBoundsInRoot()
        assertTrue("Play leaves the viewport", bounds.left >= 16.dp && bounds.right <= 304.dp)
        val book = hasTestTag("new-chapter-group") and hasAnyDescendant(hasText(title))
        for (label in listOf("1 ready", "1 waiting", "1 stalled")) {
            val text = compose.onNode(hasText(label) and hasAnyAncestor(book), useUnmergedTree = true)
                .assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$label overlaps Play", text.right <= bounds.left)
        }
        play.performClick()
        assertEquals(listOf(1), played)
        assertEquals(null, selected)
        compose.onNodeWithText(title).performClick()
        assertEquals("id:7", selected)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a narrow shelf keeps both filters and the two digit ready count on one line`() {
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            unread = 20
            ready = 20
            notifications = (1..20).map { ready(it, it, "Serial $it") }
        }
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    PaddingValues(0.dp), state, fakeRepo,
                    onSelectBook = {}, onPlay = {}, onOpenFiction = {},
                )
            }
        }
        val clear = compose.onNodeWithText("Clear 20 ready").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        for (label in listOf("Find a book", "Refresh")) {
            compose.onNodeWithContentDescription(label).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        for (filter in listOf("All books", "Playable")) {
            val bounds = compose.onNodeWithText(filter).assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
            assertEquals(bounds.top, clear.getUnclippedBoundsInRoot().top)
        }
    }

    @Test
    fun `search filters and a selected book never expose the account wide clear action`() {
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            unread = 3
            ready = 2
            notifications = listOf(
                ready(1, 7, "Oak"),
                ready(2, 8, "Fir"),
                ready(3, 9, "Pine").copy(state = "pulled", playable = false),
            )
        }
        compose.setContent {
            var key by remember { mutableStateOf<String?>(null) }
            TtsRoadTheme {
                NewChaptersScreen(
                    PaddingValues(0.dp), state, fakeRepo, selectedKey = key,
                    onSelectBook = { key = it }, onPlay = {}, onOpenFiction = {},
                )
            }
        }
        val clear = compose.onNodeWithText("Clear 2 ready")
        clear.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription("Play new chapters of Pine").assertDoesNotExist()
        compose.onNodeWithText("Playable").performClick()
        clear.assertDoesNotExist()
        compose.onNodeWithText("Pine").assertDoesNotExist()
        compose.onNodeWithText("All books").performClick()
        clear.assertIsDisplayed()
        compose.onNodeWithContentDescription("Find a book").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Oak")
        clear.assertDoesNotExist()
        compose.onNodeWithContentDescription("Close book search").performClick()
        clear.assertIsDisplayed()
        compose.onNodeWithText("Oak").performClick()
        compose.onNodeWithText("Open book").assertIsDisplayed()
        clear.assertDoesNotExist()
    }

    @Test
    fun `older pages reach another book without replacing the poller's first page`() = runTest {
        val state = NewChaptersState()
        val first = ChapterNotificationsResponse(
            notifications = listOf(ready(4, 1, "A"), ready(3, 1, "A")), unread = 4, nextBeforeId = 3,
        )
        state.acceptPage(first)
        state.loadOlder {
            assertEquals(3, it)
            ChapterNotificationsResponse(notifications = listOf(ready(2, 2, "B"), ready(1, 3, "C")))
        }
        assertEquals(listOf("A", "B", "C"), newChapterGroups(state.rows).map { it.title })
        assertEquals(first.notifications, state.notifications)
        state.acceptPage(first)
        state.loadOlder {
            state.acceptPage(ChapterNotificationsResponse())
            ChapterNotificationsResponse(notifications = listOf(ready(2, 2, "B")))
        }
        assertEquals(emptyList<ChapterNotificationEntry>(), state.rows)
    }

    @Test
    fun `an older page requested before dismissal cannot restore the notice when refresh fails`() = runTest {
        val state = NewChaptersState()
        val first = ChapterNotificationsResponse(
            notifications = listOf(ready(3, 1, "A")), unread = 3, ready = 3, nextBeforeId = 3,
        )
        val tail = ChapterNotificationsResponse(
            notifications = listOf(ready(2, 2, "B"), ready(1, 3, "C")), unread = 3, ready = 3,
        )
        state.acceptPage(first)
        state.loadOlder { tail }
        state.acceptPage(first)
        val requested = CompletableDeferred<Unit>()
        val response = CompletableDeferred<ChapterNotificationsResponse>()
        val inFlight = async {
            state.loadOlder {
                requested.complete(Unit)
                response.await()
            }
        }
        requested.await()
        state.removeNotices(setOf(2))
        response.complete(tail)
        assertEquals(null, inFlight.await())
        assertEquals(listOf(3, 1), state.rows.map { it.id })
        assertEquals(2, state.unread)
        assertEquals(2, state.ready)
        state.loadOlder { error("Offline") }
        assertEquals(listOf(3, 1), state.rows.map { it.id })
        assertTrue(!state.hasClearable && !state.canPlayGroup)
        state.acceptPage(first.copy(unread = 2, ready = 2))
        state.loadOlder { tail.copy(notifications = tail.notifications.takeLast(1), unread = 2, ready = 2) }
        assertEquals(listOf(3, 1), state.rows.map { it.id })
        assertTrue(state.hasClearable && state.canPlayGroup)
    }

    @Test
    fun `missing rows on a terminal page never enable Play new from the middle of a serial`() = runTest {
        val state = NewChaptersState()
        val first = ChapterNotificationsResponse(
            notifications = listOf(ready(4, 1, "Serial"), ready(3, 1, "Serial")),
            unread = 4, ready = 4, nextBeforeId = 3,
        )
        state.acceptPage(first.copy(nextBeforeId = null))
        assertTrue(!state.canPlayGroup && !state.hasClearable)
        state.acceptPage(first)
        state.loadOlder {
            ChapterNotificationsResponse(
                notifications = listOf(ready(3, 1, "Serial"), ready(2, 1, "Serial")),
                unread = 4, ready = 4,
            )
        }
        assertEquals(3, state.rows.size)
        assertEquals("Could not load older chapters", state.pageError)
        assertTrue(!state.canPlayGroup && !state.hasClearable)
        state.acceptPage(first)
        state.loadOlder {
            ChapterNotificationsResponse(
                notifications = listOf(ready(2, 1, "Serial"), ready(1, 1, "Serial")),
                unread = 4, ready = 4,
            )
        }
        assertTrue(state.canPlayGroup && state.hasClearable)
    }

    @Test
    fun `a third page failure keeps the loaded second page and blocks broad clearing`() = runTest {
        val state = NewChaptersState()
        fun page(from: Int, through: Int, next: Int?) = ChapterNotificationsResponse(
            notifications = (from downTo through).map { ready(it, it, "Serial $it") },
            unread = 401, ready = 401, nextBeforeId = next,
        )
        state.acceptPage(page(401, 202, 202))
        val partial = state.loadOlder { if (it == 202) page(201, 2, 2) else error("offline") }
        assertEquals(400, partial?.size)
        assertEquals(400, state.rows.size)
        assertTrue(state.hasOlderPages && !state.hasClearable)
        assertEquals("Could not load older chapters", state.pageError)
        state.acceptPage(page(401, 202, 202))
        state.loadOlder { if (it == 202) page(201, 2, 2) else page(1, 1, null) }
        assertEquals(401, state.rows.size)
        assertTrue(!state.hasOlderPages && state.hasClearable)
    }

    @Test
    fun `a failed play deep in the list scrolls to the announced recovery and retries only that book`() {
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            notifications = (1..36).map { ready(it, it, "Serial $it") }
        }
        val attempts = mutableListOf<Int>()
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    PaddingValues(0.dp), state, fakeRepo, onSelectBook = {}, onOpenFiction = {},
                    onPlay = { entries ->
                        attempts.add(entries.single().id)
                        if (attempts.size == 1) error("Playback unavailable")
                    },
                )
            }
        }
        val action = hasContentDescription("Play new chapters of Serial 35")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(action)
        compose.onNode(action).performClick()
        val message = compose.onNodeWithText("Playback unavailable").assertIsDisplayed()
        assertEquals(LiveRegionMode.Polite, message.fetchSemanticsNode().config[SemanticsProperties.LiveRegion])
        compose.onNodeWithText("Retry Play").assertIsDisplayed().performClick()
        assertEquals(listOf(35, 35), attempts)
        assertEquals(0, state.refreshRequest)
    }

    @Test
    fun `Retry repeats the failed book selection and never picks a new arrival`() {
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            notifications = listOf(ready(1, 7, "Oak"), ready(2, 8, "Fir"), ready(3, 7, "Oak"))
        }
        val attempts = mutableListOf<List<Int>>()
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(
                    PaddingValues(0.dp), state, fakeRepo, onSelectBook = {}, onOpenFiction = {},
                    onPlay = { entries ->
                        attempts.add(entries.map { it.id })
                        if (attempts.size == 1) error("Offline")
                    },
                )
            }
        }
        compose.onNodeWithContentDescription("Play new chapters of Oak").performClick()
        compose.runOnIdle { state.notifications += ready(4, 7, "Oak") }
        compose.onNodeWithText("Retry Play").performClick()
        assertEquals(listOf(listOf(1, 3), listOf(1, 3)), attempts)
        assertEquals(0, state.refreshRequest)
    }

    @Test
    fun `rows group under their fiction and play new starts at the first chapter`() {
        val played = mutableListOf<Int>()
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            notifications = listOf(ready(1, 7, "Alpha"), ready(2, 8, "Beta"), ready(3, 7, "Alpha"))
        }
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(PaddingValues(0.dp), state, fakeRepo, onSelectBook = {}, onPlay = { played += it.first().id }, onOpenFiction = {})
            }
        }
        // One header per fiction (the title is no longer repeated on every row).
        compose.onAllNodesWithTag("new-chapter-group").assertCountEquals(2)
        compose.onAllNodesWithText("Alpha").assertCountEquals(1)
        compose.onNodeWithContentDescription("Play new chapters of Alpha").performClick()
        assertEquals(listOf(1), played)
    }

    @Test
    fun `a filtered shelf keeps its place through recreation loading and retry`() {
        val tester = StateRestorationTester(compose)
        val rows = (1..80).map { ready(it, it, "Serial $it").copy(playable = it % 2 == 0) }
        lateinit var state: NewChaptersState
        tester.setContent {
            state = remember { NewChaptersState() }
            TtsRoadTheme {
                NewChaptersScreen(
                    PaddingValues(0.dp), state, fakeRepo,
                    onSelectBook = {}, onPlay = {}, onOpenFiction = {},
                )
            }
        }
        compose.runOnIdle {
            state.notifications = rows
            state.loadedOnce = true
            state.isLoading = false
        }
        compose.onNodeWithText("Playable").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        val anchor = compose.onNodeWithText("Serial 40")
        val top = anchor.assertIsDisplayed().getUnclippedBoundsInRoot().top

        tester.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Loading new chapters…").assertIsDisplayed()
        compose.runOnIdle {
            state.isLoading = false
            state.error = "Offline"
        }
        compose.onNodeWithText("Refresh").performClick()
        compose.runOnIdle {
            // The first page is shorter than the saved position. Do not lose the anchor.
            state.error = null
            state.isLoading = true
            state.acceptPage(ChapterNotificationsResponse(notifications = rows.take(20), unread = 80, nextBeforeId = 20))
            state.loadedOnce = true
        }
        compose.onNodeWithText("Serial 2").assertIsDisplayed()
        // The poll can still be finishing after the remaining books arrive.
        compose.runOnIdle {
            state.acceptPage(ChapterNotificationsResponse(notifications = rows, unread = 80))
        }
        assertEquals(top, anchor.assertIsDisplayed().getUnclippedBoundsInRoot().top)
        compose.runOnIdle { state.isLoading = false }
        assertEquals(top, anchor.assertIsDisplayed().getUnclippedBoundsInRoot().top)
    }

    @Test
    fun `a large backlog is lazy and composes only the visible rows`() {
        val state = NewChaptersState().apply {
            isLoading = false
            loadedOnce = true
            notifications = (1..200).map { ready(it, it, "Serial $it") }
        }
        compose.setContent {
            TtsRoadTheme {
                NewChaptersScreen(PaddingValues(0.dp), state, fakeRepo, onSelectBook = {}, onPlay = {}, onOpenFiction = {})
            }
        }
        compose.onNodeWithText("Serial 1").assertIsDisplayed()
        compose.onAllNodesWithText("Serial 200").assertCountEquals(0)
    }

    @Test
    fun `an id-less fiction never merges with a real fiction`() {
        val title = ready(1, 0, "Zeta")
        val groups = newChapterGroups(listOf(title, ready(2, "Zeta".hashCode(), "Other"), ready(3, 0, "Zeta")))
        assertEquals(listOf(2, 1), groups.map { it.entries.size })
    }
}
