package dk.perspektiva.ttsroad.data

import dk.perspektiva.ttsroad.media.resumeChapterIn
import dk.perspektiva.ttsroad.player.fictionListeningSummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * #562: a fiction screen that follows what happens while it is open.
 *
 * Its chapter list used to keep, for the life of the process, the positions and counts it was first
 * fetched with: hours of listening never moved the header's time remaining, conversions finishing
 * never moved "12 / 40 ready", and RESUME started from a position already listened past. These pin
 * the cache half — what the player's saves, a mark and each pull do to the rows a screen draws.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCacheLiveProgressTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        // As in LibraryCacheDeltaTest: unconfined, because the reply comes back from a real IO thread.
        Dispatchers.setMain(Dispatchers.Unconfined)
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun json(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun cache(unsent: () -> List<UnsentPosition> = { emptyList() }): LibraryCache = runBlocking {
        val repository = TtsRoadRepository(
            FakeSessionStore(SessionState(serverUrl = server.url("/").toString(), token = "token")),
        )
        server.enqueue(json("""{"api_version":1,"capabilities":{"delta_sync":true},"limits":{}}"""))
        repository.refreshCurrentCapabilities()
        server.takeRequest()
        LibraryCache(repository, unsentPositions = { unsent() })
    }

    private fun chapterJson(id: Int, position: Double = 0.0, played: Boolean = false) =
        """{"id":$id,"fiction_id":7,"title":"Chapter $id","audio_duration":600.0,
            "audio":{"url":"https://server.example.com/audio/$id.mp3"},
            "playback":{"position_seconds":$position,"is_played":$played,
                        "remaining_seconds":${600.0 - position},"remaining_label":"x"}}"""

    private fun enqueueChapters(
        chapters: String,
        errorChapters: Int = 0,
        doneChapters: Int = 2,
        serverTime: String = "t1",
        delta: Boolean = false,
    ) = server.enqueue(
        json(
            """{"fiction":{"id":7,"title":"Book","total_chapters":2,"done_chapters":$doneChapters,
                           "error_chapters":$errorChapters},
                "chapters":[$chapters],"server_time":"$serverTime","delta":$delta,"deleted":[]}""",
        ),
    )

    private fun LibraryCache.loaded(): List<ChapterSummary> = runBlocking {
        withTimeout(10_000) { chapters(7).first { it.value != null && !it.isRefreshing } }.value!!
    }

    private fun LibraryCache.rowWhen(chapterId: Int, predicate: (ChapterSummary) -> Boolean): ChapterSummary =
        runBlocking {
            withTimeout(10_000) {
                chapters(7).first { state ->
                    state.value?.firstOrNull { it.resolvedChapterId == chapterId }?.let(predicate) == true
                }
            }.value!!.first { it.resolvedChapterId == chapterId }
        }

    @Test
    fun `a position the player records moves the row, the time remaining and RESUME`() {
        val cache = cache()
        enqueueChapters("${chapterJson(1)},${chapterJson(2)}")
        cache.refreshChapters(7)
        assertEquals(1200.0, fictionListeningSummary(cache.loaded()).remainingSeconds, 0.0)

        cache.applyProgress(7, 1, positionSeconds = 450.0, played = false, listenedAt = "2026-12-07T10:00:00Z")

        val row = cache.rowWhen(1) { it.resolvedPositionSeconds == 450.0 }
        assertEquals(150.0, row.playback?.remainingSeconds ?: -1.0, 0.0)
        assertEquals("2:30", row.playback?.remainingLabel)
        assertEquals("2026-12-07T10:00:00Z", row.playback?.lastListenedAt)
        val chapters = cache.loaded()
        // The header's line, as the screen computes it now.
        assertEquals(750.0, fictionListeningSummary(chapters).remainingSeconds, 0.0)
        // And RESUME picks the chapter up where the player left it, not where the list was loaded.
        val resume = resumeChapterIn(chapters)!!
        assertEquals(1, resume.resolvedChapterId)
        assertEquals(450.0, resume.startPositionSeconds, 0.0)
    }

    @Test
    fun `a chapter the player finishes stops counting toward the time remaining`() {
        val cache = cache()
        enqueueChapters("${chapterJson(1, position = 500.0)},${chapterJson(2)}")
        cache.refreshChapters(7)
        cache.loaded()

        cache.applyProgress(7, 1, positionSeconds = 590.0, played = true, listenedAt = "2026-12-07T10:05:00Z")

        cache.rowWhen(1) { it.resolvedIsPlayed }
        val summary = fictionListeningSummary(cache.loaded())
        assertEquals(1, summary.played)
        assertEquals(600.0, summary.remainingSeconds, 0.0)
    }

    @Test
    fun `a pull that lands before the backlog is sent keeps the newer local position`() {
        // #562 review: listened offline to 450 s, back online, the screen's automatic pull answers
        // before the flush has sent it — the server still says 0. The list must not go back to 0.
        var unsent = emptyList<UnsentPosition>()
        val cache = cache { unsent }
        enqueueChapters(chapterJson(1))
        cache.refreshChapters(7)
        cache.loaded()

        cache.applyProgress(7, 1, positionSeconds = 450.0, played = false, listenedAt = "2026-12-07T10:00:00Z")
        cache.rowWhen(1) { it.resolvedPositionSeconds == 450.0 }
        unsent = listOf(UnsentPosition(1, 450.0, played = false, recordedAt = "2026-12-07T10:00:00Z"))
        enqueueChapters(chapterJson(1, position = 0.0), serverTime = "t2", delta = true)
        cache.refreshChapters(7)

        val row = cache.loaded().single()
        assertEquals(450.0, row.resolvedPositionSeconds, 0.0)
        assertEquals(450.0, resumeChapterIn(listOf(row))!!.startPositionSeconds, 0.0)

        // Once the server holds it the backlog is empty, and the server's answer is the truth again.
        unsent = emptyList()
        enqueueChapters(chapterJson(1, position = 455.0), serverTime = "t3", delta = true)
        cache.refreshChapters(7)
        assertEquals(455.0, cache.rowWhen(1) { it.resolvedPositionSeconds == 455.0 }.resolvedPositionSeconds, 0.0)
    }

    @Test
    fun `the newest unsent position for a chapter is the one laid over the pull`() {
        val rows = listOf(ChapterSummary(id = 1, fictionId = 7, audioDuration = 600.0))
        val overlaid = rows.withUnsent(
            listOf(
                UnsentPosition(1, 100.0, played = false, recordedAt = "a"),
                UnsentPosition(1, 200.0, played = false, recordedAt = "b"),
            ),
        )
        assertEquals(200.0, overlaid.single().resolvedPositionSeconds, 0.0)
        assertEquals("b", overlaid.single().playback?.lastListenedAt)
    }

    @Test
    fun `a position for a list nobody has loaded is ignored`() {
        val cache = cache()

        cache.applyProgress(7, 1, positionSeconds = 450.0, played = false, listenedAt = null)

        assertNull(cache.chapters(7).value.value)
    }

    @Test
    fun `manual marks and bulk undo choose the same Continue target as book details`() {
        val cache = cache()
        val partial = chapterJson(10, position = 150.0)
        val rows = listOf(9, 10, 11, 12).joinToString(",") { if (it == 10) partial else chapterJson(it) }
        server.enqueue(json("""{"following_ids":[7],"continue_listening":[$partial]}"""))
        cache.refreshLibrary()
        runBlocking { withTimeout(10_000) { cache.library.first { !it.isRefreshing } } }
        enqueueChapters(rows)
        cache.refreshChapters(7)
        cache.loaded()
        fun assertTarget(id: Int?) {
            assertEquals(id, resumeChapterIn(cache.loaded())?.resolvedChapterId)
            assertEquals(id, cache.library.value.value!!.continueListening.singleOrNull()?.resolvedChapterId)
        }
        assertTarget(10)
        cache.applyPlayed(7, listOf(10), true)
        assertTarget(11)
        cache.applyPlayed(7, listOf(9, 10, 11), true)
        assertTarget(12)
        cache.applyPlayed(7, listOf(10, 11), false)
        assertTarget(10)
        assertEquals(0.0, cache.library.value.value!!.continueListening.single().resolvedPositionSeconds, 0.0)
        cache.applyPlayed(7, listOf(9), false)
        assertTarget(null)
    }

    @Test
    fun `a quick undo cannot overtake the original mark while a widget update is suspended`() = runBlocking {
        val owner = SessionState(serverUrl = server.url("/").toString(), token = "token")
        val first = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()
        val cache = LibraryCache(
            repository = TtsRoadRepository(FakeSessionStore(owner)),
            onMarked = { _, _, _, _ ->
                if (!first.isCompleted) {
                    first.complete(Unit)
                    resume.await()
                } else second.complete(Unit)
            },
        )
        cache.applyPlayed(7, listOf(1), true)
        withTimeout(10_000) { first.await() }
        cache.applyPlayed(7, listOf(1), false)
        assertFalse(second.isCompleted)
        resume.complete(Unit)
        withTimeout(10_000) { second.await() }
    }

    @Test
    fun `a catalogue opened before Home follows progress and all the completions in a settled batch`() {
        val cache = cache()
        val owner = SessionState(serverUrl = server.url("/").toString(), token = "token")
        server.enqueue(json("""{"scope":"all","following_ids":[7],"continue_listening":[${chapterJson(1)}]}"""))
        cache.refreshBrowseAll()
        runBlocking { withTimeout(10_000) { cache.browseAll.first { !it.isRefreshing && it.hasContent } } }
        assertNull(cache.library.value.value)
        enqueueChapters("${chapterJson(1)},${chapterJson(2)},${chapterJson(3)}")
        cache.refreshChapters(7)
        cache.loaded()
        cache.applyProgress(7, 1, 150.0, false, "2026-12-07T10:01:00Z")
        fun card() = cache.browseAll.value.value!!.continueListening.single()
        assertEquals(150.0, card().resolvedPositionSeconds, 0.0)
        runBlocking {
            cache.settlePlayback(owner, listOf(
                UnsentPosition(2, 600.0, true, "2026-12-07T10:02:00Z", 7),
                UnsentPosition(1, 600.0, true, "2026-12-07T10:03:00Z", 7),
            ))
        }
        assertEquals(3, card().resolvedChapterId)
        cache.applyPlayed(7, listOf(2), false)
        assertEquals(2, card().resolvedChapterId)
        assertNull(cache.library.value.value)
    }

    @Test
    fun `the open shelf retains the exact paused tail until playback advances`() {
        val cache = cache()
        server.enqueue(json("""{"following_ids":[7],"continue_listening":[${chapterJson(1)}]}"""))
        cache.refreshLibrary()
        runBlocking { withTimeout(10_000) { cache.library.first { !it.isRefreshing } } }
        enqueueChapters("${chapterJson(1)},${chapterJson(2)}")
        cache.refreshChapters(7)
        cache.loaded()
        cache.applyProgress(7, 1, 591.0, true, "2026-12-07T10:05:00Z", paused = true)
        val tail = cache.library.value.value!!.continueListening.single()
        assertEquals(1, tail.resolvedChapterId)
        assertEquals(591.0, tail.resolvedPositionSeconds, 0.0)
        cache.applyProgress(7, 1, 600.0, true, "2026-12-07T10:05:10Z")
        assertEquals(2, cache.library.value.value!!.continueListening.single().resolvedChapterId)
    }

    @Test
    fun `marking a chapter unplayed returns it to the start, as the server does`() {
        val cache = cache()
        enqueueChapters(chapterJson(1, position = 300.0, played = true))
        cache.refreshChapters(7)
        cache.loaded()

        cache.applyPlayed(7, listOf(1), played = false)

        val row = cache.loaded().single()
        assertFalse(row.resolvedIsPlayed)
        assertEquals(0.0, row.resolvedPositionSeconds, 0.0)
        assertNull(row.playback?.lastListenedAt)
        assertEquals("10:00", row.playback?.remainingLabel)
        // So the book reads as not started: PLAY, from chapter 1.
        assertNull(resumeChapterIn(listOf(row)))
    }

    @Test
    fun `each chapter pull carries the fiction's counts as they are now`() {
        val cache = cache()
        enqueueChapters(chapterJson(1), errorChapters = 3, doneChapters = 1)
        cache.refreshChapters(7)
        cache.loaded()
        assertEquals(3, cache.chapterFiction(7).value?.errorChapters)
        server.takeRequest()

        // A retry later: the failures were requeued and converted.
        enqueueChapters(chapterJson(1), errorChapters = 0, doneChapters = 2, serverTime = "t2", delta = true)
        cache.refreshChapters(7, quiet = true)

        val fiction = runBlocking {
            withTimeout(10_000) { cache.chapterFiction(7).first { it?.errorChapters == 0 } }
        }
        assertEquals(2, fiction?.doneChapters)
        assertEquals("t1", server.takeRequest().requestUrl?.queryParameter("updated_since"))
    }

    @Test
    fun `an edit reaches the fiction a screen reads its header from`() {
        val cache = cache()
        enqueueChapters(chapterJson(1))
        cache.refreshChapters(7)
        cache.loaded()

        cache.applyFiction(FictionSummary(id = 7, title = "Renamed"))

        assertEquals("Renamed", cache.chapterFiction(7).value?.title)
    }

    @Test
    fun `the row's time left is written the way the server writes it`() {
        assertEquals("0:00", serverClockLabel(0.0))
        assertEquals("0:00", serverClockLabel(-4.0))
        assertEquals("1:05", serverClockLabel(65.9))
        assertEquals("59:59", serverClockLabel(3599.0))
        assertEquals("1:02:03", serverClockLabel(3723.0))
        // No duration means the server reports nothing left rather than a guess.
        val unknown = ChapterSummary(id = 1, fictionId = 7).withRecordedPlayback(120.0, played = false, lastListenedAt = null)
        assertEquals(0.0, unknown.playback?.remainingSeconds ?: -1.0, 0.0)
    }
}
