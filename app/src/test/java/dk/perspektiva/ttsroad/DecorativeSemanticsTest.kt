package dk.perspektiva.ttsroad

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.player.SleepTimerState
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaHeading
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * #355: TalkBack read a stray capital before every cover (the fallback initial drawn behind the
 * artwork) and "slash slash" before every section kicker.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class DecorativeSemanticsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `headings contain only their visible words`() {
        compose.setContent {
            TtsRoadTheme { MetaHeading(text = "Now playing", color = AarisColor.Accent) }
        }

        compose.onNodeWithText("Now playing", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("// NOW PLAYING", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("//", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `ordinary meta text is left alone`() {
        compose.setContent {
            TtsRoadTheme { MetaText(text = "12:03 left") }
        }

        compose.onNodeWithText("12:03 left", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `punctuation in a real title is preserved exactly`() {
        compose.setContent {
            TtsRoadTheme { MetaText(text = "// a/b // c") }
        }
        compose.onNodeWithText("// a/b // c").assertIsDisplayed()
    }

    @Test
    fun `the cover's fallback initial is hidden from accessibility services`() {
        compose.setContent {
            TtsRoadTheme {
                PlayerScreenBody(
                    playerState = PlayerUiState(
                        title = "Chapter 1",
                        fictionTitle = "Quiet Harbour",
                        hasMedia = true,
                        durationMs = 60_000L,
                    ),
                    skipIntervalMs = 30_000L,
                    sleepTimerState = SleepTimerState(),
                    actionFeedback = null,
                    canRead = false,
                    canBookmark = false,
                    canReportPronunciation = false,
                    canJumpBack = false,
                    canOpenQueue = false,
                    onRetry = {},
                    onSeek = {},
                    onPreviousChapter = {},
                    onSkipBack = {},
                    onTogglePlayPause = {},
                    onSkipForward = {},
                    onNextChapter = {},
                    onOpenSpeed = {},
                    onOpenSleepTimer = {},
                    onRead = {},
                    onBookmark = {},
                    onReportPronunciation = {},
                    onOpenJumpBack = {},
                    onOpenChapters = {},
                    onOpenQueue = {},
                )
            }
        }

        compose.onNodeWithText("Chapter 1", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Q", useUnmergedTree = true).assertDoesNotExist()
    }
}
