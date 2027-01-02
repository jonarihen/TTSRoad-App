package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

class BrowseEndingsTest {
    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val server = MockWebServer()
    private lateinit var api: TtsRoadApi
    private val legacy = ServerCapabilities(serverVersion = "1.8.0", fictionHunt = true, follows = true)
    private val modern = legacy.copy(serverVersion = "1.15.1", libraryEndings = true)

    @Before
    fun setUp() {
        server.start()
        api = Retrofit.Builder().baseUrl(server.url("/"))
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build().create(TtsRoadApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun book(id: Int, following: Boolean = false) = FictionSummary(id = id, following = following)

    @Test
    fun `without support no request is made`() = runTest {
        assertNull(api.browseEndings(listOf(book(1)), legacy.copy(serverVersion = "1.7.9"), moshi))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `complete shelves win over stale following and ignore removed and unknown books`() = runTest {
        server.enqueue(MockResponse().setBody(
            """{"totals":{"dnf":2,"never_again":2},
               "dnf":[{"memory_id":"a","fiction_id":1,"title":"Stopped","on_server":true},
                      {"memory_id":"b","fiction_id":null,"title":"Removed","on_server":false}],
               "never_again":[{"memory_id":"c","fiction_id":2,"title":"Done","on_server":true},
                              {"memory_id":"d","fiction_id":9,"title":"Elsewhere","on_server":true}]}""",
        ))
        val result = api.browseEndings(listOf(book(1, following = true), book(2), book(3)), modern, moshi)
        assertEquals(mapOf(1 to BookEnding.Dnf, 2 to BookEnding.NeverAgain), result)
        assertEquals(1, server.requestCount)
        assertEquals("/api/mobile/library/endings", server.takeRequest().path)
    }

    @Test
    fun `a hundred listed memories do not hide an older ending from the lookup`() = runTest {
        val firstPage = (1..100).joinToString(",") {
            """{"memory_id":"m$it","fiction_id":$it,"title":"Book $it","on_server":true}"""
        }
        server.enqueue(MockResponse().setBody("""{"totals":{"dnf":101},"dnf":[$firstPage]}"""))
        server.enqueue(MockResponse().setChunkedBody(
            """[{"fiction_id":1,"feedback":{"do_not_recommend":true}},
                {"fiction_id":101,"feedback":{"status":"dnf"}}]""",
            13,
        ))
        val result = api.browseEndings(listOf(book(1), book(101)), modern, moshi)
        assertEquals(mapOf(1 to BookEnding.Dnf, 101 to BookEnding.Dnf), result)
        assertEquals(2, server.requestCount)
        assertEquals("/api/mobile/library/endings", server.takeRequest().path)
        assertEquals("/api/me/hunt/fictions", server.takeRequest().path)
    }

    @Test
    fun `a truncated list needs no Hunt lookup when every remaining book is followed`() = runTest {
        server.enqueue(MockResponse().setBody(
            """{"totals":{"never_again":140},"never_again":[{"memory_id":"a","fiction_id":2,"title":"Done"}]}""",
        ))
        val result = api.browseEndings(listOf(book(1, following = true), book(2)), modern, moshi)
        assertEquals(mapOf(2 to BookEnding.NeverAgain), result)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `legacy feedback excludes followed books and never again takes precedence over DNF`() = runTest {
        server.enqueue(MockResponse().setBody(
            """[{"fiction_id":1,"feedback":{"status":"dnf"}},
                {"fiction_id":2,"feedback":{"status":"dnf","do_not_recommend":true,"notes":{"stopped":"private"}}},
                {"fiction_id":3,"feedback":{"do_not_recommend":true}},
                {"fiction_id":4,"feedback":{"status":"rejected"}},
                {"fiction_id":9,"feedback":{"status":"dnf"}}]""",
        ))
        val books = listOf(book(1), book(2), book(3, following = true), book(4))
        assertEquals(mapOf(1 to BookEnding.Dnf, 2 to BookEnding.NeverAgain), api.browseEndings(books, legacy, moshi))
        assertEquals(1, server.requestCount)
        assertEquals("/api/me/hunt/fictions", server.takeRequest().path)
    }

    @Test
    fun `a detached memory needs one live match across its source and aliases`() = runTest {
        val books = requireNotNull(moshi.adapter(LibraryResponse::class.java).fromJson(
            """{"fictions":[
                {"id":5,"source_type":"royalroad","fiction_id":"17","following":false},
                {"id":6,"source_type":"epub","fiction_id":"17","following":false},
                {"id":7,"source_type":"royalroad","fiction_id":"41","following":true}
            ]}""",
        )).fictions
        server.enqueue(MockResponse().setBody(
            """[{"fiction_id":null,"feedback":{"status":"dnf"},"identity":{"source_type":"epub","source_id":"17",
                 "aliases":[{"source_type":"royalroad","source_id":"41"}]}},
                {"fiction_id":99,"feedback":{"status":"dnf"},"identity":{"source_type":"epub","source_id":"17"}},
                {"fiction_id":null,"feedback":{"do_not_recommend":true},"identity":{"source_type":"royalroad",
                 "source_id":"old","aliases":[{"source_type":"royalroad","source_id":"17"}]}}]""",
        ))
        assertEquals(mapOf(5 to BookEnding.NeverAgain), api.browseEndings(books, legacy, moshi))
    }

    @Test
    fun `an incomplete or refused lookup never returns a partial set`() = runTest {
        val books = listOf(book(1), book(2))
        server.enqueue(MockResponse().setResponseCode(401))
        val denied = runCatching { api.browseEndings(books, modern, moshi) }.exceptionOrNull()
        assertEquals(401, (denied as HttpException).code())

        server.enqueue(MockResponse().setBody("""[{"fiction_id":1,"feedback":{"status":"dnf"}}"""))
        assertTrue(runCatching { api.browseEndings(books, legacy, moshi) }.isFailure)

        server.enqueue(MockResponse().setBody("""{"totals":{"dnf":101},"dnf":[]}"""))
        val missing = runCatching { api.browseEndings(books, modern.copy(fictionHunt = false), moshi) }
        assertTrue(missing.exceptionOrNull() is IllegalStateException)
        assertEquals(3, server.requestCount)
    }
}
