package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterMark
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.PlaybackInfo
import dk.perspektiva.ttsroad.data.UnsentPosition
import dk.perspektiva.ttsroad.data.withUnsent
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.player.QueueItem
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class LibraryChapterNavigationTest {
    @get:Rule val compose = createComposeRule()

    private val saved = ChapterSummary(
        id = 42, fictionId = 7, title = "The road",
        audio = AudioInfo(url = "https://example.test/42.mp3"),
        audioDuration = 90.0,
        playback = PlaybackInfo(positionSeconds = 15.0, remainingLabel = "1:15"),
    )
    private val playing = PlayerUiState(
        hasMedia = true, isPlaying = true, fictionId = 7,
        queue = listOf(QueueItem("chapter:41", "Old"), QueueItem("chapter:42", "The road")),
        currentIndex = 1, durationMs = 100_000L, positionMs = 36_000L, speed = 2f,
    )

    @Test
    fun `the current chapter opens its live player and only requests resume after pause`() {
        val state = MutableStateFlow(playing)
        val actions = mutableListOf<String>()
        compose.setContent {
            TtsRoadTheme {
                ContinueHero(
                    chapter = saved, fiction = FictionSummary(7, "Example"),
                    onOpenFiction = { actions += "book" },
                    onResume = { actions += "resume" },
                    playback = state,
                    onOpenPlayer = { actions += "player" },
                )
            }
        }

        compose.onNodeWithText("0:32 left").assertIsDisplayed()
        compose.onNodeWithText("1:15 left").assertDoesNotExist()
        compose.onNodeWithText("Open player").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("The road").performClick()

        // While waiting for the decoder, use the saved duration with the actual position.
        compose.runOnIdle {
            state.value = playing.copy(isPlaying = false, waitingForAudio = true, durationMs = 0L, positionMs = 40_000L)
        }
        compose.onNodeWithText("0:25 left").assertIsDisplayed()
        compose.onNodeWithText("Open player").performClick()

        // A live rewind to the start is still a paused queue. The saved position must not win.
        compose.runOnIdle {
            state.value = playing.copy(isPlaying = false, pausedForResume = true, positionMs = 0L)
        }
        compose.onNodeWithText("0:50 left").assertIsDisplayed()
        compose.onNodeWithText("Resume").performClick()
        assertEquals(listOf("player", "book", "player", "resume"), actions)
    }

    @Test
    fun `a local unmark and a rejected progress save invalidate an older pause without a listening date`() {
        val stamp = "2026-10-12T10:00:00Z"
        val resetAt = Instant.parse(stamp).toEpochMilli()
        val pause = playing.copy(isPlaying = false, pausedForResume = true, pausedPositionAtMs = resetAt - 1)
        val unmarked = ChapterMark(7, setOf(42), played = false, at = stamp).applyTo(listOf(saved)).single()
        val rejected = listOf(saved).withUnsent(
            listOf(UnsentPosition(42, 0.0, false, null, 7, superseded = true, resetAt = stamp)),
        ).single()
        for (row in listOf(unmarked, rejected)) {
            assertNull(row.resolvedLastListenedAt)
            assertNull(row.liveProgress(pause))
            assertNotNull(row.liveProgress(pause.copy(pausedPositionAtMs = resetAt + 1)))
        }
    }

    @Test
    fun `a newer Home observation beats a local pause even for a rewind on another device`() {
        val paused = playing.copy(
            isPlaying = false, pausedForResume = true,
            pausedPositionAtMs = Instant.parse("2026-10-12T10:00:00Z").toEpochMilli(),
        )
        fun at(stamp: String) = saved.copy(playback = requireNotNull(saved.playback).copy(lastListenedAt = stamp))
        val older = at("2026-10-12T09:59:59.999")
        val newer = at("2026-10-12T12:00:00.001+02:00")
        val card = mutableStateOf(older)
        val playback = MutableStateFlow(paused)
        var resumes = 0
        compose.setContent {
            TtsRoadTheme {
                ContinueHero(
                    chapter = card.value, fiction = FictionSummary(7, "Example"),
                    onOpenFiction = {}, onResume = { resumes++ }, playback = playback,
                    onOpenPlayer = { error("A paused chapter should offer Resume") },
                )
            }
        }

        compose.onNodeWithText("0:32 left").assertIsDisplayed()
        compose.runOnIdle { card.value = newer }
        compose.onNodeWithText("1:15 left").assertIsDisplayed()
        compose.onNodeWithText("0:32 left").assertDoesNotExist()
        compose.onNodeWithText("Resume").performClick()
        assertEquals(1, resumes)

        // A newly attached controller has no evidence its paused position is fresher.
        assertNull(older.liveProgress(paused.copy(pausedPositionAtMs = null)))
        val unheard = saved.copy(playback = PlaybackInfo())
        assertNull(unheard.liveProgress(paused.copy(pausedPositionAtMs = null)))
        assertEquals(LiveChapterProgress(false, 0.36f, "0:32 left"), unheard.liveProgress(paused))
        val reset = saved.copy(playback = PlaybackInfo(updatedAt = "2026-10-12T10:00:00.001Z"))
        assertNull(reset.liveProgress(paused))
        assertNull(saved.copy(playback = PlaybackInfo(clientUpdatedAt = "2026-10-12T10:00:00Z")).liveProgress(paused))
        // A server can apply an older edit after a local pause. Its client clock wins.
        val beforePause = reset.copy(playback = reset.playback!!.copy(clientUpdatedAt = "2026-10-12T09:59:59Z"))
        assertEquals(unheard.liveProgress(paused), beforePause.liveProgress(paused))
        assertEquals(LiveChapterProgress(true, 0.36f, "0:32 left"), newer.liveProgress(playing))
        val rewound = paused.copy(positionMs = 0L)
        assertEquals(LiveChapterProgress(false, 0f, "0:50 left"), older.liveProgress(rewound))
        assertEquals(older.liveProgress(rewound), at("2026-10-12T10:00:00Z").liveProgress(rewound))
        // A service echo of the same pause may have a later stamp, including in the replay tail.
        val tail = paused.copy(positionMs = 88_000L)
        val echo = newer.copy(playback = requireNotNull(newer.playback).copy(positionSeconds = 88.0))
        assertEquals(LiveChapterProgress(false, 0.88f, "0:06 left"), echo.liveProgress(tail))
        assertNotNull(echo.liveProgress(tail.copy(positionMs = 88_004L)))
    }

    @Test
    fun `progress uses the matching queue entry only and never mistakes an ended item for a pause`() {
        assertEquals(LiveChapterProgress(true, 0.36f, "0:32 left"), saved.liveProgress(playing))
        val paused = playing.copy(isPlaying = false, pausedForResume = true, positionMs = 98_000L)
        assertEquals(LiveChapterProgress(false, 0.98f, "0:01 left"), saved.liveProgress(paused))
        assertNull(saved.liveProgress(playing.copy(fictionId = 8)))
        assertNull(saved.liveProgress(playing.copy(currentIndex = 0)))
        assertNull(saved.liveProgress(playing.copy(hasMedia = false)))
        assertNull(saved.liveProgress(playing.copy(isPlaying = false, positionMs = 100_000L)))
        val noDuration = saved.copy(audioDuration = null).liveProgress(playing.copy(durationMs = 0L))
        assertEquals(LiveChapterProgress(true, null, null), noDuration)
    }

    @Test
    fun `a chapter at the end offers to play again without claiming zero seconds left`() {
        val chapter = ChapterSummary(
            id = 42, fictionId = 7, title = "The road",
            audio = AudioInfo(url = "https://example.test/42.mp3"),
            audioDuration = 90.0, audioDurationLabel = "1:30",
            playback = PlaybackInfo(positionSeconds = 90.0, isPlayed = false, remainingLabel = "0:00"),
        )
        var played = false
        compose.setContent {
            TtsRoadTheme {
                ContinueHero(
                    chapter, FictionSummary(7, "Example"), onOpenFiction = {}, onResume = { played = true },
                    playback = MutableStateFlow(playing.copy(isPlaying = false, positionMs = 100_000L)),
                    onOpenPlayer = { error("An ended chapter should offer replay") },
                )
            }
        }
        compose.onNodeWithText("Play").performClick()
        compose.onNodeWithText("0:00 left").assertDoesNotExist()
        compose.onNodeWithText("1:30").assertExists()
        assertEquals(true, played)
    }

    @Test
    fun `without server formatted times the card uses remaining audio and resets on replay`() {
        val chapter = ChapterSummary(audioDuration = 3600.0, playback = PlaybackInfo(positionSeconds = 61.0))
        assertEquals("58:59 left", chapter.homeTimeLabel())
        assertEquals("1:00:00", chapter.copy(playback = PlaybackInfo(positionSeconds = 3599.0)).homeTimeLabel())
        assertEquals(null, ChapterSummary().homeTimeLabel())
    }

    @Test
    fun `a first visit has a single route into Browse`() {
        var opened = 0
        compose.setContent { TtsRoadTheme { EmptyLibrary { opened++ } } }
        compose.onNodeWithText("Start your library").assertExists()
        compose.onNodeWithText("Browse books").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `a lone book uses the full shelf and still opens the correct detail page`() {
        val fiction = FictionSummary(7, "The sea")
        val opened = mutableListOf<Int>()
        compose.setContent {
            TtsRoadTheme {
                Column {
                    HorizontalChapterRail(listOf(saved), { fiction }, "continue", { opened += it.id })
                    HorizontalFictionRail(listOf(FictionSummary(9, "The forest")), { opened += it.id })
                }
            }
        }
        for (label in listOf("The sea", "The forest")) {
            compose.onNodeWithText(label).assertWidthIsEqualTo(288.dp).performClick()
        }
        assertEquals(listOf(7, 9), opened)
    }

    @Test
    fun `home chapter entries open their fiction instead of starting playback`() {
        val fiction = FictionSummary(id = 7, title = "Test Serial")
        val hero = ChapterSummary(
            id = 101,
            fictionId = fiction.id,
            title = "Chapter 101",
            audio = AudioInfo(url = "https://example.test/101.mp3"),
        )
        val tile = hero.copy(id = 102, title = "Chapter 102")
        var opened = 0
        var playbackRequests = 0

        compose.setContent {
            TtsRoadTheme {
                Column {
                    ContinueHero(
                        chapter = hero,
                        fiction = fiction,
                        onOpenFiction = { opened++ },
                        onResume = { playbackRequests++ },
                    )
                    ChapterTile(
                        chapter = tile,
                        fiction = fiction,
                        onOpenFiction = { opened++ },
                    )
                }
            }
        }

        compose.onNodeWithText("Chapter 101").performClick()
        compose.onNodeWithText("Chapter 102").performClick()

        assertEquals(2, opened)
        assertEquals(0, playbackRequests)
    }
}
