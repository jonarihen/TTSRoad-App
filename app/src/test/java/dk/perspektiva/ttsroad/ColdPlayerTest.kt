package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.player.historyAccountKey
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import dk.perspektiva.ttsroad.widget.NowPlayingSnapshot
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.HttpException
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class ColdPlayerTest {
    @get:Rule val compose = createComposeRule()
    private val session = SessionState(serverUrl = "https://example.test/", username = "reader", token = "token")
    private val note = NowPlayingSnapshot(
        mediaId = "chapter:42", chapterId = 42, fictionId = 7, fictionTitle = "Summer Archive",
        chapterTitle = "The road", positionMs = 48_000L, ownerKey = historyAccountKey(session),
    )

    @Test
    fun `a cold widget opens its book only when requested and leaves history available offline`() {
        var opened: NowPlayingSnapshot? = null
        var history = false
        compose.setContent {
            TtsRoadTheme {
                ColdPlayerBody(
                    PaddingValues(), note, canJumpBack = true, busy = false, error = null,
                    onOpen = { opened = it }, onHistory = { history = true }, onHome = {},
                )
            }
        }
        compose.onNodeWithText("Summer Archive").assertIsDisplayed()
        compose.onNodeWithText("Stopped at 0:48").assertIsDisplayed()
        assertNull(opened)
        compose.onNodeWithText("Jump back").performClick()
        assertTrue(history)
        assertNull(opened)
        compose.onNodeWithText("Open book").performClick()
        assertEquals(note, opened)
    }

    @Test
    fun `without a note Home and account history stay reachable`() {
        var home = false
        compose.setContent {
            TtsRoadTheme {
                ColdPlayerBody(
                    PaddingValues(), null, canJumpBack = true, busy = false, error = null,
                    onOpen = {}, onHistory = {}, onHome = { home = true },
                )
            }
        }
        compose.onNodeWithText("Open book").assertDoesNotExist()
        compose.onNodeWithText("Jump back").assertIsDisplayed()
        compose.onNodeWithText("Open Home").performClick()
        assertTrue(home)
    }

    @Test
    fun `a new phone can open listening history before its first local play`() {
        var opened = false
        compose.setContent {
            TtsRoadTheme {
                ListeningScreenBody(
                    hasMedia = false, hasHistory = false, canOpenQueue = false, canOpenBookmarks = true,
                    canOpenPronunciationReports = false, canOpenLogs = false, onOpenPlayer = { opened = true },
                )
            }
        }
        compose.onNodeWithText("Listening history").performClick()
        assertTrue(opened)
    }

    @Test
    fun `a stalled connection opens the saved book without waiting for the network timeout`() = runTest {
        val saved = FictionSummary(7, "Summer Archive")
        assertEquals(saved, lastHeardBook(7, true, { delay(15_000L); error("late") }, { saved }))
    }

    @Test
    fun `a valid note uses local metadata offline and never redirects to a different book or account`() = runBlocking {
        assertTrue(note.belongsTo(session))
        assertFalse(note.belongsTo(session.copy(username = "other")))
        assertFalse(note.copy(ownerKey = null).belongsTo(session))
        val saved = FictionSummary(7, "Summer Archive")
        assertEquals(saved, lastHeardBook(7, false, { error("Offline") }, { saved }))
        assertEquals(saved, lastHeardBook(7, true, { throw IOException() }, { saved }))
        fun failed(code: Int) = HttpException(Response.error<Unit>(code, "".toResponseBody(null)))
        assertEquals(saved, lastHeardBook(7, true, { throw failed(502) }, { saved }))
        assertTrue(runCatching { lastHeardBook(7, true, { throw failed(404) }, { saved }) }.isFailure)
        assertNull(lastHeardBook(7, false, { error("Offline") }, { null }))
        assertNull(lastHeardBook(7, true, { FictionSummary(3, "Deleted") }, { saved }))
    }
}
