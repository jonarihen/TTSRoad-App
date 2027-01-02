package dk.perspektiva.ttsroad

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SavedBook
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.download.ChapterDownloadState
import dk.perspektiva.ttsroad.download.OfflineListening
import dk.perspektiva.ttsroad.download.downloadsByFiction
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class SavedBookShelfTest {
    @get:Rule val compose = createComposeRule()

    private fun book(id: Int, title: String, ending: BookEnding?) = SavedBook(
        fiction = FictionSummary(id, title, following = false),
        chapters = (1..3).map {
            ChapterSummary(id = 10 * id + it, fictionId = id, title = "Chapter $it", audio = AudioInfo(url = "https://example.test/$it"))
        },
        ending = ending,
    )

    @Test
    fun `an unfollowed book plays its single saved chapter and stopped books remain opt-in`() {
        val books = listOf(
            book(1, "Wild Orchard", null),
            book(2, "Under the stars", BookEnding.Dnf),
            book(3, "Forest", BookEnding.NeverAgain),
        )
        val downloads = (1..3).associate {
            "chapter:${it * 10 + 2}" to ChapterDownload(ChapterDownloadState.Downloaded, fictionId = it)
        }
        var playback: OfflineListening? = null
        var opened: FictionSummary? = null
        compose.setContent {
            TtsRoadTheme {
                SavedBookShelf(
                    books, downloadsByFiction(downloads), downloads,
                    openBook = { opened = it }, play = { _, plan -> playback = plan },
                )
            }
        }
        compose.onNodeWithText("Wild Orchard").assertIsDisplayed()
        compose.onNodeWithText("1 chapter downloaded").assertIsDisplayed()
        compose.onNodeWithText("through Chapter 2 · Chapter 3 missing", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Under the stars").assertDoesNotExist()
        compose.onNodeWithText("Forest").assertDoesNotExist()
        compose.onNodeWithText("Play from Chapter 2").performScrollTo().performClick()
        assertEquals(12, playback?.start?.resolvedChapterId)
        assertEquals(13, playback?.gap?.resolvedChapterId)
        assertNull(opened)
        compose.onNodeWithText("Open book").performScrollTo().performClick()
        assertEquals(1, opened?.id)
        compose.onNodeWithText("Stopped (2)").performScrollTo().performClick()
        compose.onNodeWithText("Wild Orchard").assertDoesNotExist()
        compose.onNodeWithText("Forest").assertIsDisplayed()
        compose.onNodeWithText("Under the stars").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Play from Chapter 2").assertDoesNotExist()
    }
}
