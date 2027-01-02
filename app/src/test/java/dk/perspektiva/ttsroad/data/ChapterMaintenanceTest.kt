package dk.perspektiva.ttsroad.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Separate full excluded reads must never move the visible list's delta cursor. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChapterMaintenanceTest {
    @Test
    fun `restoration works on full refreshes`() = checkRecovery(delta = false)

    @Test
    fun `restoration works on sparse refreshes`() = checkRecovery(delta = true)

    private fun checkRecovery(delta: Boolean) {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            MockWebServer().use { server ->
                val repository = TtsRoadRepository(FakeSessionStore(SessionState(
                    serverUrl = server.url("/").toString(), token = "admin", isAdmin = true,
                )))
                val cache = LibraryCache(repository)
                fun send(json: String) {
                    server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(json))
                }
                val manual = """{"id":5,"fiction_id":1,"title":"Chapter 5","status":"done"}"""
                val skipped = """{"id":7,"fiction_id":1,"title":"Announcement","excluded":true}"""
                fun page(rows: String, cursor: String, partial: Boolean = false, removed: String = "") {
                    send("""{"fiction":{"id":1,"title":"Book"},"server_time":"$cursor","delta":$partial,
                         "deleted":[$removed],"chapters":[$rows]}""")
                }
                fun refresh(cursor: String?): List<Int> = runBlocking {
                    cache.refreshChapters(1)
                    val chapters = withTimeout(5_000) { cache.chapters(1).first { !it.isRefreshing } }
                    assertNull(chapters.error)
                    val url = requireNotNull(server.takeRequest().requestUrl)
                    assertEquals("false", url.queryParameter("include_excluded"))
                    assertEquals(cursor.takeIf { delta }, url.queryParameter("updated_since"))
                    chapters.value.orEmpty().allChapterIds()
                }
                send("""{"capabilities":{"chapter_maintenance":true,"delta_sync":$delta}}""")
                runBlocking { repository.refreshCurrentCapabilities() }
                server.takeRequest()
                page(manual, "t1")
                assertEquals(listOf(5), refresh(null))
                send("""{"chapter_id":5,"status":"ok","excluded":true}""")
                runBlocking { repository.setChapterExcluded(5, true) }
                assertTrue(server.takeRequest().body.readUtf8().contains(""""excluded":true"""))
                page("", "t2", partial = delta, removed = if (delta) "5" else "")
                assertTrue(refresh("t1").isEmpty())

                val excluded = manual.dropLast(1) + ""","excluded":true}"""
                page("$excluded,$skipped", "t3")
                assertEquals(listOf(5, 7), runBlocking { repository.excludedChapters(1).allChapterIds() })
                val request = requireNotNull(server.takeRequest().requestUrl)
                assertEquals("true", request.queryParameter("include_excluded"))
                assertNull(request.queryParameter("updated_since"))
                assertTrue(cache.chapters(1).value.value.orEmpty().isEmpty())

                send("""{"chapter_id":5,"status":"ok","excluded":false}""")
                runBlocking { repository.setChapterExcluded(5, false) }
                assertTrue(server.takeRequest().body.readUtf8().contains(""""excluded":false"""))
                page(manual, "t4", partial = delta)
                assertEquals(listOf(5), refresh("t2"))
                page("$manual,$skipped", "t5")
                assertEquals(listOf(7), runBlocking { repository.excludedChapters(1).allChapterIds() })
                assertEquals(listOf(5), cache.chapters(1).value.value.orEmpty().allChapterIds())
                cache.clear()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
