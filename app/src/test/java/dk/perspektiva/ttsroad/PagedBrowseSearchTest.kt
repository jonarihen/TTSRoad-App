package dk.perspektiva.ttsroad

import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.BrowseCatalogue
import dk.perspektiva.ttsroad.data.BrowseScope
import dk.perspektiva.ttsroad.data.FakeSessionStore
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.ReadAlongDocument
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TextSpan
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.browseCandidates
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PagedBrowseSearchTest {
    private val server = MockWebServer()
    private lateinit var sessions: FakeSessionStore
    private lateinit var repository: TtsRoadRepository
    private val visit = BrowseSearch("pine")
    private val catalogue = BrowseCatalogue(
        listOf(
            FictionSummary(1, "The glade", tags = listOf("Forest"), sourceType = "epub"),
            FictionSummary(2, "Stopped", following = false),
            FictionSummary(3, "Excluded", following = false),
            FictionSummary(4, "Ordinary unfollow", following = false, sourceType = "royalroad"),
        ),
        mapOf(2 to BookEnding.Dnf, 3 to BookEnding.NeverAgain),
    )
    private val regular = catalogue.books(null)

    @Before
    fun setup() {
        server.start()
        sessions = FakeSessionStore(SessionState(server.url("/").toString(), "token"))
        repository = TtsRoadRepository(sessions)
        visit.request()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun page(ids: List<Int>, more: Boolean = false, offset: Int = 0): MockResponse {
        val hits = ids.mapIndexed { index, id ->
            """{"kind":"text","fiction_id":$id,"fiction_title":"Book $id","chapter_id":${offset + index + 1},
                "char_offset":2321,"snippet":"Passage in book $id"}"""
        }
        return MockResponse().setBody(
            """{"indexed":true,"total":500,
                "text":{"items":[${hits.joinToString()}],"total":500,"has_more":$more}}""",
        )
    }

    @Test
    fun `a full hidden page cannot conceal the next hit or leak hidden totals`() = runBlocking {
        server.enqueue(page(List(20) { 2 + it % 2 }, more = true))
        server.enqueue(page(listOf(1, 4), offset = 20))
        visit.load(repository, regular)
        assertNull(server.takeRequest().requestUrl!!.queryParameter("offset"))
        assertEquals("20", server.takeRequest().requestUrl!!.queryParameter("offset"))
        assertFalse(visit.more)
        val all = requireNotNull(visit.visible(regular))
        assertEquals(2, all.total)
        assertEquals(2, all.text.total)
        assertEquals(listOf(1, 4), all.text.items.map { it.fictionId })
        assertEquals(2321, all.text.items.first().charOffset)
        assertFalse(all.toString().contains("Book 2"))
        assertFalse(all.toString().contains("Book 3"))
        for ((ending, id) in listOf(BookEnding.Dnf to 2, BookEnding.NeverAgain to 3)) {
            val stopped = requireNotNull(visit.visible(catalogue.books(ending)))
            assertEquals(10, stopped.total)
            assertTrue(stopped.text.items.all { it.fictionId == id })
        }
        fun filtered(scope: BrowseScope, tag: String? = null, source: String? = null): List<Int?> {
            val books = regular.browseCandidates(scope, setOfNotNull(tag), setOfNotNull(source))
            return requireNotNull(visit.visible(books)).text.items.map { it.fictionId }
        }
        assertEquals(listOf(1), filtered(BrowseScope.Following))
        assertEquals(listOf(1), filtered(BrowseScope.All, tag = "forest"))
        assertEquals(listOf(4), filtered(BrowseScope.All, source = "royalroad"))
        assertTrue(filtered(BrowseScope.All, tag = "forest", source = "royalroad").isEmpty())
    }

    @Test
    fun `a bounded scan can continue and retry just the failed page`() = runBlocking {
        repeat(4) { server.enqueue(page(List(20) { 2 }, more = true, offset = it * 20)) }
        visit.load(repository, regular)
        assertEquals(4, server.requestCount)
        assertEquals(0, visit.visible(regular)?.total)
        assertTrue(visit.more)
        assertEquals(80, visit.savedDepth)
        repeat(4) { server.takeRequest() }
        server.enqueue(MockResponse().setResponseCode(400))
        visit.request(next = true)
        visit.load(repository, regular)
        assertNotNull(visit.error)
        assertEquals("80", server.takeRequest().requestUrl!!.queryParameter("offset"))
        server.enqueue(page(listOf(1), offset = 80))
        visit.request(next = true)
        visit.load(repository, regular)
        assertEquals("80", server.takeRequest().requestUrl!!.queryParameter("offset"))
        assertEquals(81, visit.visible(regular)?.text?.items?.single()?.chapterId)
        assertNull(visit.error)
        assertFalse(visit.more)
    }

    @Test
    fun `a server ignoring offset stops with an incomplete message and no hidden counts`() = runBlocking {
        repeat(2) { server.enqueue(page(List(20) { 2 }, more = true)) }
        visit.load(repository, regular)
        assertEquals(2, server.requestCount)
        assertEquals(0, visit.visible(regular)?.total)
        assertFalse(visit.more)
        assertTrue(visit.error.orEmpty().contains("incomplete"))
        assertFalse(visit.error.orEmpty().contains("20"))
    }

    @Test
    fun `a superseded term cannot overwrite the current request`() = runBlocking {
        server.enqueue(page(listOf(4)))
        val old = async(start = CoroutineStart.UNDISPATCHED) { visit.load(repository, regular) }
        visit.edit("fir")
        visit.request()
        old.await()
        assertNull(visit.visible(regular))
        assertEquals("fir", visit.pending?.term)
        server.enqueue(page(listOf(1)))
        visit.load(repository, regular)
        assertEquals(1, visit.visible(regular)?.text?.items?.single()?.fictionId)
        visit.edit("")
        assertEquals(0, visit.savedDepth)
        assertNull(visit.visible(regular))
    }

    @Test
    fun `an account switch while a page is in flight discards the response`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                sessions.replace(sessions.currentBlocking().copy(token = "another"))
                return page(listOf(1))
            }
        }
        visit.load(repository, regular)
        assertNull(visit.visible(regular))
        assertNull(visit.pending)
        assertEquals("", visit.query)
    }

    @Test
    fun `passage offsets count Unicode code points and never need audio timing`() {
        val before = "🦉".repeat(2320) + "\n"
        val document = ReadAlongDocument(
            text = before + "pine",
            paragraphs = listOf(TextSpan(0, before.lastIndex), TextSpan(before.length, before.length + 4)),
        )
        assertFalse(document.hasTimings)
        assertEquals(1, document.paragraphForSearch(2321))
        assertEquals(0, document.paragraphForSearch(0))
        assertEquals(-1, document.paragraphForSearch(-1))
        assertEquals(-1, document.paragraphForSearch(2325))
    }
}
