package dk.perspektiva.ttsroad

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import dk.perspektiva.ttsroad.data.AddFictionOptions
import dk.perspektiva.ttsroad.data.AddFictionRequest
import dk.perspektiva.ttsroad.data.FictionAddResult
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class BookImportTestActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TtsRoadTheme {
                AddFictionSection(
                    onAdd = { url, options -> requireNotNull(send)(url, options) },
                    onAdded = { refreshes++ },
                )
            }
        }
    }

    companion object {
        internal var send: (suspend (String, AddFictionOptions) -> FictionAddResult)? = null
        internal var refreshes = 0
    }
}

/** Real activity replacement exercises the retained ViewModel in addition to Compose's saver. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp", application = Application::class)
class ActivityBookImportTest {
    private val compose = createAndroidComposeRule<BookImportTestActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            val application = RuntimeEnvironment.getApplication()
            shadowOf(application.packageManager).addActivityIfNotPresent(
                ComponentName(application, BookImportTestActivity::class.java),
            )
        }
    }).around(compose)

    @After
    fun cleanup() {
        BookImportTestActivity.send = null
        BookImportTestActivity.refreshes = 0
        SharedFictionInbox.clear()
    }

    private fun rotate(qualifiers: String) {
        val old = compose.activity
        RuntimeEnvironment.setQualifiers(qualifiers)
        compose.activityRule.scenario.recreate()
        compose.activityRule.scenario.onActivity { assertNotSame(old, it) }
    }

    @Test
    fun `rotation before and during a five chapter import sends one request and consumes one receipt`() {
        val requests = mutableListOf<AddFictionRequest>()
        val pending = CompletableDeferred<FictionAddResult>()
        BookImportTestActivity.send = { url, options ->
            requests += options.toRequest(url)
            pending.await()
        }
        compose.onNodeWithContentDescription("Add book").performClick()
        compose.onNodeWithText("Book URL or ID").performTextReplacement("https://example.com/fiction/5")
        compose.onNodeWithText("Only import").performScrollTo().performClick()
        compose.onNodeWithText("How many chapters").performScrollTo().performTextReplacement("5")
        compose.onNodeWithText("First").performScrollTo().performClick()
        rotate("w892dp-h412dp-land")
        val submit = compose.onNodeWithTag("add-book-submit")
        submit.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("The first 5 chapters").assertIsDisplayed()
        submit.performClick()
        compose.waitUntil(7_000) { requests.isNotEmpty() }
        rotate("w412dp-h892dp-port")
        submit.assertIsNotEnabled()
        assertEquals(5, requests.single().syncLimit)
        assertEquals("first", requests.single().syncDirection)
        pending.complete(FictionAddResult.Added(null))
        compose.waitUntil(7_000) { BookImportTestActivity.refreshes == 1 }
        compose.onNodeWithText("Book added.", ignoreCase = true).assertIsDisplayed()
        rotate("w892dp-h412dp-land")
        compose.onNodeWithText("Book added.", ignoreCase = true).assertIsDisplayed()
        assertEquals(1, requests.size)
        assertEquals(1, BookImportTestActivity.refreshes)
    }
}
