package dk.perspektiva.ttsroad.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BulkPlaybackMarkTest {
    private val server = MockWebServer()
    private lateinit var store: FakeSessionStore
    private lateinit var repository: TtsRoadRepository

    @Before
    fun start() {
        server.start()
        store = FakeSessionStore(SessionState(serverUrl = server.url("/").toString(), username = "reader", token = "demo"))
        repository = TtsRoadRepository(store)
    }

    @After
    fun finish() = server.shutdown()

    // On the server, a redundant mark retimes finished chapters. An unnecessary unmark
    // erases the position of a partially heard chapter, even when it was already unplayed.
    private fun chapters(thirdPlayed: Boolean = false) = MockResponse().setBody(
        """{
            "fiction":{"id":7,"title":"Book"},
            "chapters":[
                {"id":1,"fiction_id":7,"display_number":1,"playback":{"is_played":true,"last_listened_at":"2026-12-30T12:00:00Z"}},
                {"id":2,"fiction_id":7,"display_number":2,"playback":{"is_played":true,"last_listened_at":"2026-12-31T12:00:00Z"}},
                {"id":3,"fiction_id":7,"display_number":3,"playback":{"is_played":$thirdPlayed,"position_seconds":500}},
                {"id":4,"fiction_id":7,"display_number":4,"playback":{"is_played":false,"position_seconds":360}}
            ]
        }""",
    )

    @Test
    fun `mark previous preserves dates from the prior year and rechecks stale repeated actions`() = runTest {
        server.enqueue(chapters())
        server.enqueue(MockResponse().setBody("""{"status":"ok","chapter_ids":[3],"played":true,"count":1}"""))
        server.enqueue(chapters(thirdPlayed = true))
        server.enqueue(MockResponse().setResponseCode(400)) // fail an unexpected redundant write quickly
        val stale = mapOf(7 to listOf(1, 2, 3))
        assertEquals(listOf(3), repository.markPlayedChanges(stale, played = true))
        assertEquals(emptyList<Int>(), repository.markPlayedChanges(stale, played = true))
        assertEquals(3, server.requestCount)
        assertTrue(server.takeRequest().path!!.startsWith("/api/mobile/fictions/7/chapters"))
        val mark = server.takeRequest()
        assertEquals("/api/mobile/playback/mark", mark.path)
        assertEquals("""{"chapter_ids":[3],"played":true}""", mark.body.readUtf8())
        assertEquals("GET", server.takeRequest().method)
    }

    @Test
    fun `reset leaves unfinished positions and intervening edits alone`() = runTest {
        server.enqueue(chapters())
        server.enqueue(MockResponse().setBody("""{"status":"ok","chapter_ids":[1],"played":false,"count":1}"""))
        val changed = repository.markPlayedChanges(mapOf(7 to listOf(1, 2, 3, 4)), played = false) {
            it.resolvedLastListenedAt != "2026-12-31T12:00:00Z"
        }
        assertEquals(listOf(1), changed)
        server.takeRequest()
        assertEquals("""{"chapter_ids":[1],"played":false}""", server.takeRequest().body.readUtf8())
    }

    @Test
    fun `a confirmation from the prior login cannot touch a chapter with the same id`() = runTest {
        val first = store.currentBlocking()
        store.replace(first.copy(username = "second", token = "another"))
        server.enqueue(MockResponse().setResponseCode(500))
        val bulk = runCatching { repository.markPlayedChanges(mapOf(7 to listOf(3)), true, first) }
        val single = runCatching { repository.markPlayed(listOf(3), false, first) }
        assertTrue(bulk.exceptionOrNull() is IllegalStateException)
        assertTrue(single.exceptionOrNull() is IllegalStateException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a different account cannot inherit an open bulk action`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                store.replace(store.currentBlocking().copy(username = "second", token = "another"))
                return chapters()
            }
        }
        val error = runCatching { repository.markPlayedChanges(mapOf(7 to listOf(3)), played = true) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(1, server.requestCount)
        assertEquals("GET", server.takeRequest().method)
    }

    @Test
    fun `all range and from here affect only real state changes in the chosen set`() {
        val rows = (1..5).map { id ->
            ChapterSummary(
                apiChapterId = id,
                displayNumber = id.toDouble(),
                playback = PlaybackInfo(positionSeconds = id * 20.0, isPlayed = id % 2 == 0),
                excluded = id == 5,
            )
        }.reversed()
        assertEquals(listOf(1, 3), rows.idsNeedingMark(rows.chapterIdsBefore(4), played = true))
        assertEquals(listOf(4), rows.idsNeedingMark(rows.chapterIdsFrom(3), played = false))
        assertEquals(listOf(3), rows.idsNeedingMark(rows.chapterIdsInRange(4.0, 2.0), played = true))
        assertEquals(listOf(2, 4), rows.idsNeedingMark(rows.chapterIdsInRange(4.0, 2.0), played = false))
        assertEquals(listOf(3, 1), rows.idsNeedingMark(rows.allChapterIds() + 1, played = true))
        assertEquals(listOf(4, 2), rows.idsNeedingMark(rows.allChapterIds(), played = false))
        assertTrue(rows.idsNeedingMark(listOf(1, 3), played = false).isEmpty())
    }
}
