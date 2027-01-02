package dk.perspektiva.ttsroad

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.core.audioAuthSnapshot
import dk.perspektiva.ttsroad.data.FakeSessionStore
import dk.perspektiva.ttsroad.data.ReadAlongFileStore
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.media.withAudioOrigin
import dk.perspektiva.ttsroad.nav.AppScreen
import dk.perspektiva.ttsroad.nav.activeRoot
import dk.perspektiva.ttsroad.nav.navigateTo
import dk.perspektiva.ttsroad.nav.popScreen
import dk.perspektiva.ttsroad.nav.replaceTop
import dk.perspektiva.ttsroad.nav.switchToRoot
import dk.perspektiva.ttsroad.player.ControllerConnector
import dk.perspektiva.ttsroad.player.InProcessPlayer
import dk.perspektiva.ttsroad.player.PlaybackController
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Position advances without an event, as happens between real controller UI updates. */
private class ReaderTestPlayer(owner: SessionState) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val entries = listOf(10, 11).map { id ->
        val extras = Bundle().apply {
            putInt("fiction_id", 7)
            putInt("chapter_id", id)
            putString("queue_session_key", notificationSessionKey(owner))
        }
        val metadata = MediaMetadata.Builder()
            .setTitle("Chapter $id").setAlbumTitle("Story").setExtras(extras).build()
        val uri = Uri.parse("${owner.serverUrl.trimEnd('/')}/audio/$id.mp3")
        val entry = MediaItem.Builder().setMediaId("chapter:$id").setMediaMetadata(metadata).setUri(uri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build()).build()
        MediaItemData.Builder(entry.mediaId).setMediaItem(withAudioOrigin(entry, owner.audioAuthSnapshot()))
            .setDurationUs(120_000_000L).setIsSeekable(true).build()
    }
    val seeks = mutableListOf<Pair<Int, Long>>()
    private var index = 0
    var position = 3_000L
    var playing = false
    var speed = 2f
    private var transitioning = false

    override fun getState(): State = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
        .setPlaylist(entries)
        .setCurrentMediaItemIndex(index)
        .setContentPositionMs(PositionSupplier { position })
        .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .setPlaybackState(Player.STATE_READY)
        .setPlaybackParameters(PlaybackParameters(speed))
        .apply { if (transitioning) setPositionDiscontinuity(Player.DISCONTINUITY_REASON_AUTO_TRANSITION, position) }
        .build()

    fun advance() {
        index = 1
        position = 0L
        transitioning = true
        invalidateState()
        transitioning = false
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        seeks += mediaItemIndex to positionMs
        index = mediaItemIndex
        position = positionMs
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        playing = playWhenReady
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease() = Futures.immediateVoidFuture()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w412dp-h892dp")
class ReaderPlaybackFlowTest {
    @get:Rule val compose = createComposeRule()
    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private val session = SessionState(serverUrl = "https://reader.invalid/", username = "reader", token = "test")
    private val reports = CopyOnWriteArrayList<String>()
    private val bookmarks = CopyOnWriteArrayList<String>()
    private var savedBookmark = ""
    private val release = CountDownLatch(1)
    private val started = CountDownLatch(1)
    @Volatile private var stall = false
    private var stack by mutableStateOf(listOf<AppScreen>(AppScreen.Listening, AppScreen.Reader(10, "Chapter 10")))
    private var queueOwner = session
    private val player by lazy { ReaderTestPlayer(queueOwner) }
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private lateinit var mediaSession: MediaSession
    private lateinit var controller: PlaybackController

    private fun text(id: Int): String {
        val words = (0..119).map { when (it) {
            3 -> "Aster."
            4 -> "Bruno."
            else -> "Sentence $id-$it."
        } }
        var offset = 0
        val cues = words.mapIndexed { i, word ->
            "[$offset,${offset + word.length},$i]".also { offset += word.length + 2 }
        }
        return """{"chapter":{"id":$id,"fiction_id":7,"title":"Chapter $id","has_timings":true},"text":"${words.joinToString("\\n\\n")}","cues":$cues}"""
    }

    private val repository by lazy {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            val result = when (path) {
                "/api/mobile/capabilities" ->
                    """{"capabilities":{"readalong":true,"bookmarks":true,"pronunciation_reports":true}}"""
                "/api/mobile/chapters/10/readalong", "/api/mobile/chapters/11/readalong" -> {
                    if (stall) {
                        started.countDown()
                        release.await(20, TimeUnit.SECONDS)
                        throw IOException("offline after waiting")
                    }
                    text(if ("/10/" in path) 10 else 11)
                }
                "/api/mobile/bookmarks" -> if (request.method == "GET") {
                    """{"bookmarks":[$savedBookmark]}"""
                } else {
                    bookmarks.add(Buffer().apply { requireNotNull(request.body).writeTo(this) }.readUtf8())
                    """{"bookmark":{"id":9,"chapter_id":10}}"""
                }
                "/api/mobile/pronunciation-reports" -> {
                    reports.add(Buffer().apply { requireNotNull(request.body).writeTo(this) }.readUtf8())
                    """{"report":{"id":7,"chapter_id":10}}"""
                }
                else -> throw IOException("Unexpected fixture path $path")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .header("ETag", "fixture")
                .body(result.toResponseBody("application/json".toMediaType())).build()
        }.build()
        TtsRoadRepository(
            FakeSessionStore(session),
            readAlongStore = ReadAlongFileStore(File(context.filesDir, "test-readalong")),
            httpClient = client,
        )
    }

    @Before
    fun prepare() {
        ServiceLocator.disableDownloadManagerForTest()
        runBlocking { repository.refreshCurrentCapabilities() }
    }

    private fun show() {
        mediaSession = MediaSession.Builder(context, player).build()
        InProcessPlayer.attach(player)
        val connector = object : ControllerConnector {
            override fun connect(
                context: Context,
                token: SessionToken,
                listener: MediaController.Listener,
            ): ListenableFuture<MediaController> =
                MediaController.Builder(context, mediaSession.token).setListener(listener).buildAsync()
        }
        controller = PlaybackController(
            context, ServiceLocator.tokenStore(context), ServiceLocator.playbackPreferences(context),
            ServiceLocator.fictionSpeedPreferences(context), connector, scope,
        )
        controller.connect()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(controller.state.value.hasMedia)
        compose.setContent {
            TtsRoadTheme {
                MainScaffold(
                    session, stack.last(), stack.activeRoot, stack.size > 1,
                    { stack = stack.navigateTo(it) }, { stack = stack.switchToRoot(it) },
                    { stack = stack.replaceTop(it) }, {}, { stack = stack.popScreen() },
                    repository, controller, remember { NewChaptersState() },
                )
            }
        }
    }

    private fun awaitText(text: String) {
        compose.waitUntil(7_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    @After
    fun finish() {
        release.countDown()
        if (::controller.isInitialized) controller.release()
        InProcessPlayer.detach(player)
        if (::mediaSession.isInitialized) mediaSession.release()
        player.release()
        scope.cancel()
        ServiceLocator.restoreDownloadManagerAfterTest()
    }

    @Test
    fun `pinned text is visible while revalidation is blocked`() {
        runBlocking { assertTrue(repository.pinReadAlong(10)) }
        stall = true
        show()
        compose.waitUntil(7_000) { started.count == 0L }
        awaitText("Sentence 10-0.")
        assertEquals(1L, release.count)
        release.countDown()
        awaitText("Sentence 10-0.")
    }

    @Test
    fun `manual reading stays on this chapter and Back to current rejoins the next one`() {
        player.position = 90_000L
        show()
        awaitText("Sentence 10-90.")
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        awaitText("Back to current")
        compose.runOnIdle { player.advance() }
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            controller.state.value.currentIndex == 1
        }
        compose.waitForIdle()
        assertEquals(10, (stack.last() as AppScreen.Reader).chapterId)
        compose.onNodeWithText("Back to current").performClick()
        awaitText("Sentence 11-0.")
        assertEquals(11, (stack.last() as AppScreen.Reader).chapterId)
    }

    @Test
    fun `a saved passage opens away from the playhead with appearance still reachable`() {
        stack = listOf(AppScreen.Listening, AppScreen.Reader(10, "Chapter 10", savedPositionMs = 90_000L))
        show()
        awaitText("Sentence 10-90.")
        compose.onNodeWithText("Sentence 10-0.").assertDoesNotExist()
        compose.onNodeWithText("Appearance").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        awaitText("Text size")
        assertEquals(3_000L, player.position)
        assertEquals(10, (stack.last() as AppScreen.Reader).chapterId)
    }

    @Test
    fun `Play from a saved mark seeks only an owned queue at its exact time`() {
        savedBookmark = """{"id":7,"chapter_id":11,"fiction_id":7,"position_seconds":12.375,"label":"Remember"}"""
        stack = listOf(AppScreen.Listening, AppScreen.Bookmarks)
        show()
        awaitText("Play from 0:12")
        compose.runOnIdle {
            assertFalse(controller.seekToMediaId("chapter:11", 55_000L, session.copy(token = "another-login")))
            assertTrue(player.seeks.isEmpty())
        }
        compose.onNodeWithText("Play from 0:12").performClick()
        // The MediaController posts the seek and play commands to the main looper.
        compose.runOnIdle {
            assertEquals(AppScreen.Player, stack.last())
            assertEquals(listOf(1 to 12_375L), player.seeks)
            assertTrue(player.playing)
        }
    }

    @Test
    fun `a lingering queue cannot save a note or report on a different sign-in`() {
        queueOwner = session.copy(token = "previous-token")
        stack = listOf(AppScreen.Listening, AppScreen.Player)
        show()

        compose.onNodeWithContentDescription("Report a mispronunciation").performClick()
        awaitText("No chapter to report")
        compose.onNodeWithContentDescription("Bookmark this moment").performClick()
        awaitText("No chapter to bookmark")
        assertTrue(reports.isEmpty())
        assertTrue(bookmarks.isEmpty())
    }

    @Test
    fun `phone report and bookmark use the same live position between ticks at double speed`() {
        player.playing = true
        stack = listOf(AppScreen.Listening, AppScreen.Player)
        runBlocking { requireNotNull(repository.readAlong(10)) }
        show()
        val report = compose.onNodeWithContentDescription("Report a mispronunciation").assertIsDisplayed()
        val mark = compose.onNodeWithContentDescription("Bookmark this moment").assertIsDisplayed()
        assertTrue(controller.state.value.positionMs < 4_000L)
        player.position = 4_440L
        report.performClick()
        compose.waitUntil(5_000) { reports.isNotEmpty() }
        assertTrue(reports.single().contains("\"position_seconds\":4.44"))
        assertTrue(reports.single().contains("Bruno"))
        awaitText("Reported \"Bruno\" at 0:04")
        mark.performClick()
        compose.waitUntil(5_000) { bookmarks.isNotEmpty() }
        assertTrue(bookmarks.single().contains("\"position_seconds\":4.44"))
        awaitText("Bookmarked at 0:04")
    }

    @Test
    fun `a paused tap at normal speed and a chapter transition capture the live item and position together`() {
        player.speed = 1f
        stack = listOf(AppScreen.Listening, AppScreen.Player)
        show()
        player.position = 3_720L
        compose.onNodeWithContentDescription("Bookmark this moment").performClick()
        compose.waitUntil(5_000) { bookmarks.isNotEmpty() }
        assertTrue(bookmarks.single().contains("\"position_seconds\":3.72"))
        assertTrue(bookmarks.single().contains("\"chapter_id\":10"))
        awaitText("Bookmarked at 0:03")
        compose.runOnIdle { player.advance() }
        player.position = 125L
        compose.onNodeWithContentDescription("Report a mispronunciation").performClick()
        compose.waitUntil(5_000) { reports.isNotEmpty() }
        assertTrue(reports.single().contains("\"position_seconds\":0.125"))
        assertTrue(reports.single().contains("\"chapter_id\":11"))
        awaitText("Reported at 0:00")
    }
}
