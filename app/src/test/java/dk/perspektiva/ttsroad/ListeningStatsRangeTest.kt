package dk.perspektiva.ttsroad

import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.FakeSessionStore
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp")
class ListeningStatsRangeTest {
    @get:Rule val compose = createComposeRule()

    private fun chart(weeks: Int): String {
        val grid = List(weeks) { week ->
            List(7) { day -> """{"label":"Week $week day $day"}""" }.joinToString(",", "[", "]")
        }.joinToString(",", "[", "]")
        return """{"weeks":$weeks,"stats":{"has_data":true,"activity_weeks":$grid,"time_label":"1h"}}"""
    }

    @Test
    fun `a late four week reply cannot replace the selected year`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val payload = when (request.url.encodedPath) {
                "/api/mobile/capabilities" -> """{"capabilities":{"listening_stats":true}}"""
                "/api/mobile/stats" -> {
                    val weeks = request.url.queryParameter("weeks")?.toInt() ?: 12
                    if (weeks == 4) {
                        started.countDown()
                        check(release.await(30, TimeUnit.SECONDS))
                    }
                    chart(weeks)
                }
                else -> error("Unexpected request")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val account = SessionState(serverUrl = "https://local.invalid/", username = "reader", token = "demo")
        val repository = TtsRoadRepository(FakeSessionStore(account), httpClient = client)
        runBlocking { check(repository.refreshCurrentCapabilities().listeningStats) }
        fun seen(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        compose.setContent { TtsRoadTheme { ListeningStatsScreen(PaddingValues(0.dp), repository) } }

        try {
            compose.waitUntil(10_000) { seen("Last 12 weeks") }
            compose.onNodeWithText("4w").performScrollTo().performClick()
            compose.waitUntil(5_000) { started.count == 0L }
            compose.onNodeWithText("Last 12 weeks").assertDoesNotExist()
            compose.onNodeWithText("52w").performScrollTo().performClick()
            compose.waitUntil(10_000) { seen("Last 52 weeks") }
        } finally {
            release.countDown()
        }
        compose.waitUntil(5_000) { client.dispatcher.runningCallsCount() == 0 }
        compose.waitForIdle()
        compose.onNodeWithText("52w").assertIsSelected()
        compose.onNodeWithText("4w").assertIsNotSelected()
        compose.onNodeWithText("Last 52 weeks").assertExists()
        compose.onNodeWithText("Last 4 weeks").assertDoesNotExist()
    }
}
