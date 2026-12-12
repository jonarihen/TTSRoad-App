package dk.perspektiva.ttsroad

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import dk.perspektiva.ttsroad.data.FakeSessionStore
import dk.perspektiva.ttsroad.data.HuntReportOptions
import dk.perspektiva.ttsroad.data.HuntReportWindow
import dk.perspektiva.ttsroad.data.LoginResponse
import dk.perspektiva.ttsroad.data.MobileUser
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Fiction Hunt band in Settings > Library (#566).
 *
 * Two halves. The card's own states are drawn from [FictionHuntSection] directly. The order of
 * events, report first and picker second, is checked through [FictionHuntSettings] against a real
 * repository and a registry that records what the card launched.
 *
 * [dk.perspektiva.ttsroad.ui.MetaText] draws in capitals, so text it renders is matched with
 * `ignoreCase`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class FictionHuntSettingsTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `the card opens on the web export's defaults`() {
        drawSection()

        compose.onNodeWithText("30 days").assertIsSelected()
        compose.onNodeWithText("90 days").assertIsNotSelected()
        compose.onNodeWithText("All time").assertIsNotSelected()
        compose.onNodeWithTag(FictionHuntExcludeNotesTag).assertIsOff()
        compose.onNodeWithTag(FictionHuntExcludeTimestampsTag).assertIsOff()
        compose.onNodeWithTag(FictionHuntDetailedTag).assertIsOff()
        compose.onNodeWithTag(FictionHuntSaveTag).performScrollTo().assertIsEnabled()
    }

    @Test
    fun `save asks for exactly what is on screen`() {
        val saved = mutableListOf<HuntReportOptions>()
        drawSection(onSave = { saved += it })

        compose.onNodeWithText("All time").performClick()
        compose.onNodeWithTag(FictionHuntExcludeNotesTag).performScrollTo().performClick()
        compose.onNodeWithTag(FictionHuntDetailedTag).performScrollTo().performClick()
        compose.onNodeWithTag(FictionHuntSaveTag).performScrollTo().performClick()

        compose.onNodeWithText("All time").assertIsSelected()
        compose.onNodeWithTag(FictionHuntExcludeNotesTag).assertIsOn()
        compose.onNodeWithTag(FictionHuntExcludeTimestampsTag).assertIsOff()
        compose.onNodeWithTag(FictionHuntDetailedTag).assertIsOn()
        assertEquals(
            listOf(HuntReportOptions(window = HuntReportWindow.AllTime, excludeNotes = true, detailed = true)),
            saved,
        )
    }

    @Test
    fun `leaving out timestamps warns that it can take the brief with it`() {
        // build.md asks clients to say this rather than promise the brief survives.
        drawSection()

        compose.onNodeWithText("which can include your brief", substring = true, ignoreCase = true).assertExists()
    }

    @Test
    fun `every switch is a full-size touch target`() {
        drawSection()

        listOf(FictionHuntExcludeNotesTag, FictionHuntExcludeTimestampsTag, FictionHuntDetailedTag, FictionHuntSaveTag)
            .forEach { tag ->
                compose.onNodeWithTag(tag).performScrollTo().assertHeightIsAtLeast(MinTouchTargetSize)
            }
    }

    @Test
    fun `while a report is on its way nothing can be changed or pressed again`() {
        drawSection(busy = true)

        compose.onNodeWithText("Preparing the report…", ignoreCase = true).assertExists()
        compose.onNodeWithTag(FictionHuntSaveTag).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag(FictionHuntExcludeNotesTag).assertIsNotEnabled()
        compose.onNodeWithText("90 days").assertIsNotEnabled()
    }

    @Test
    fun `an error replaces the last success note`() {
        drawSection(note = "Saved. Share it only with a service you trust.", error = "Not today.")

        compose.onNodeWithText("Not today.", ignoreCase = true).assertExists()
        compose.onNodeWithText("Saved. Share it only with a service you trust.", ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `a report is fetched first, then the picker opens, then the report is written`() {
        val registry = RecordingRegistry()
        drawSettings(
            registry,
            MockResponse().setHeader("Content-Type", "application/json").setBody(SmallReport),
        )

        compose.onNodeWithTag(FictionHuntExcludeNotesTag).performScrollTo().performClick()
        compose.onNodeWithTag(FictionHuntSaveTag).performScrollTo().performClick()
        compose.waitUntil(5_000) { registry.launched.isNotEmpty() }

        val request = server.takeRequest()
        assertEquals("false", request.requestUrl!!.queryParameter("include_notes"))
        val name = registry.launched.single() as String
        assertTrue(name, name.matches(Regex("""ttsroad-fiction-hunt-\d{4}-\d{2}-\d{2}\.json""")))

        val written = temp.newFile("ttsroad-fiction-hunt.json")
        RecordingDocuments.reset(written)
        Robolectric.setupContentProvider(RecordingDocuments::class.java, RecordingDocuments.Authority)
        val target = Uri.parse("content://${RecordingDocuments.Authority}/ttsroad-fiction-hunt.json")
        compose.runOnUiThread { registry.dispatchResult(registry.requestCode, target) }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Saved. Share it only with a service you trust.", ignoreCase = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        assertEquals(SmallReportFile, written.readText())
        // One request: the report carried across the picker was used, not fetched again.
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a refused report never opens the picker`() {
        // So a failure cannot leave an empty file behind, and there is never a reason to delete
        // the one the picker handed back, which may be an older export the user chose to replace.
        val registry = RecordingRegistry()
        drawSettings(
            registry,
            MockResponse().setResponseCode(422).setHeader("Content-Type", "application/json")
                .setBody("""{"detail":"window_days must be 30, 90, or absent"}"""),
        )

        compose.onNodeWithTag(FictionHuntSaveTag).performScrollTo().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("window_days must be 30, 90, or absent", ignoreCase = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        assertTrue(registry.launched.isEmpty())
    }

    @Test
    fun `saving over a longer, older export leaves none of it behind`() {
        // The picker can hand back an existing file to replace. Opened with plain "w", a provider
        // that does not truncate keeps the old file's tail after the new report.
        val old = temp.newFile("old-export.json").apply { writeText("x".repeat(4_096)) }
        RecordingDocuments.reset(old)
        Robolectric.setupContentProvider(RecordingDocuments::class.java, RecordingDocuments.Authority)

        saveThrough(Uri.parse("content://${RecordingDocuments.Authority}/old-export.json"))

        assertEquals(listOf("wt"), RecordingDocuments.modes)
        assertEquals(SmallReportFile, old.readText())
    }

    @Test
    fun `a provider that refuses to truncate still leaves no tail`() {
        // The fallback to plain "w" is the case where nothing else cuts the old file short, and
        // its tail could hold notes from an export that included them.
        val old = temp.newFile("old-export.json").apply { writeText("x".repeat(4_096)) }
        RecordingDocuments.reset(old, refuseTruncate = true)
        Robolectric.setupContentProvider(RecordingDocuments::class.java, RecordingDocuments.Authority)

        saveThrough(Uri.parse("content://${RecordingDocuments.Authority}/old-export.json"))

        assertEquals(listOf("wt", "w"), RecordingDocuments.modes)
        assertEquals(SmallReportFile, old.readText())
    }

    /** Press Save, answer the picker with [target], and wait for the card to say it is done. */
    private fun saveThrough(target: Uri) {
        val registry = RecordingRegistry()
        drawSettings(
            registry,
            MockResponse().setHeader("Content-Type", "application/json").setBody(SmallReport),
        )
        compose.onNodeWithTag(FictionHuntSaveTag).performScrollTo().performClick()
        compose.waitUntil(5_000) { registry.launched.isNotEmpty() }
        compose.runOnUiThread { registry.dispatchResult(registry.requestCode, target) }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Saved. Share it only with a service you trust.", ignoreCase = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun drawSection(
        busy: Boolean = false,
        note: String? = null,
        error: String? = null,
        onSave: (HuntReportOptions) -> Unit = {},
    ) {
        compose.setContent {
            TtsRoadTheme {
                var options by remember { mutableStateOf(HuntReportOptions()) }
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    FictionHuntSection(
                        options = options,
                        busy = busy,
                        note = note,
                        error = error,
                        onWindow = { options = options.copy(window = it) },
                        onExcludeNotes = { options = options.copy(excludeNotes = it) },
                        onExcludeTimestamps = { options = options.copy(excludeTimestamps = it) },
                        onDetailed = { options = options.copy(detailed = it) },
                        onSave = { onSave(options) },
                    )
                }
            }
        }
    }

    /** Draws the stateful card against [server], which answers the report request with [report]. */
    private fun drawSettings(registry: ActivityResultRegistry, report: MockResponse) {
        // Routed by path rather than queued, so the order the test sets things up in cannot hand
        // the report to the discovery request.
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.requestUrl?.encodedPath) {
                "/api/mobile/capabilities" -> MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("""{"capabilities":{"fiction_hunt":true}}""")
                "/api/me/hunt/report" -> report
                else -> MockResponse().setResponseCode(404)
            }
        }
        val repository = runBlocking {
            val store = FakeSessionStore(SessionState()).also {
                it.saveLogin(
                    server.url("/").toString(),
                    LoginResponse(token = "secret", user = MobileUser(id = 1, username = "reader")),
                )
            }
            TtsRoadRepository(store).also {
                it.refreshCurrentCapabilities()
                server.takeRequest()
            }
        }
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = registry
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                TtsRoadTheme {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        FictionHuntSettings(repository = repository)
                    }
                }
            }
        }
    }

    /** Records each launch instead of starting an activity; the test answers it by hand. */
    private class RecordingRegistry : ActivityResultRegistry() {
        val launched = mutableListOf<Any?>()
        var requestCode = -1

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            this.requestCode = requestCode
            launched += input
        }
    }
}

private const val SmallReport =
    """{"schema":"ttsroad-fiction-hunt","version":1,"profile":{"brief":null},"fictions":[],"exclusions":[]}"""

/** [SmallReport] as the card saves it. */
private const val SmallReportFile =
    "{\n  \"schema\": \"ttsroad-fiction-hunt\",\n  \"version\": 1,\n  \"profile\": {\n" +
        "    \"brief\": null\n  },\n  \"fictions\": [],\n  \"exclusions\": []\n}\n"

/**
 * A documents provider backed by one real file, recording every mode it is opened in.
 *
 * Robolectric's file descriptors truncate only when the mode asks for it, as some real providers
 * do, so a write in plain "w" over a longer file keeps that file's tail, which is the failure under
 * test. [refuseTruncate] stands in for a provider that does not accept "wt" at all.
 */
internal class RecordingDocuments : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        modes += mode
        if (refuseTruncate && 't' in mode) throw FileNotFoundException("Unsupported mode: $mode")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    }

    override fun getType(uri: Uri): String = "application/json"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        const val Authority = "dk.perspektiva.ttsroad.test.documents"
        val modes = mutableListOf<String>()
        lateinit var file: File
        var refuseTruncate = false

        fun reset(backing: File, refuseTruncate: Boolean = false) {
            modes.clear()
            file = backing
            this.refuseTruncate = refuseTruncate
        }
    }
}
