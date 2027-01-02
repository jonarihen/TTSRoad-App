package dk.perspektiva.ttsroad

import android.app.Application
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.FakeSessionStore
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.nav.AppScreen
import dk.perspektiva.ttsroad.nav.SettingsCategory
import dk.perspektiva.ttsroad.nav.navigateTo
import dk.perspektiva.ttsroad.nav.rememberNavigationStack
import dk.perspektiva.ttsroad.nav.saveKey
import dk.perspektiva.ttsroad.player.PendingProgressStore
import dk.perspektiva.ttsroad.player.ProgressSync
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class ListeningStatePickerTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()
    private val server = MockWebServer()
    private val original = """{"format":"ttsroad-listening-state","format_version":1,"fictions":[],"future":null}"""
    private val registry = object : ActivityResultRegistry() {
        var code = -1
        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            code = requestCode
        }
    }

    @Before
    fun init() {
        ServiceLocator.disableDownloadManagerForTest()
        server.start()
    }

    @After
    fun done() {
        server.shutdown()
        ServiceLocator.restoreDownloadManagerAfterTest()
    }

    private fun enqueue(json: String) {
        server.enqueue(MockResponse().setHeader("Content-type", "application/json").setBody(json))
    }

    private fun openPicker(button: String): StateRestorationTester {
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val session = SessionState(server.url("/").toString(), "synthetic", "test")
        val repo = TtsRoadRepository(FakeSessionStore(session))
        enqueue("""{"api_version":1,"capabilities":{"listening_state_backup":true},"limits":{}}""")
        runBlocking { assertTrue(repo.refreshCurrentCapabilities().listeningStateBackup) }
        if (button == "Save a copy") enqueue("""{"api_version":1,"document":$original}""")
        val tester = StateRestorationTester(compose)
        tester.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                TtsRoadTheme {
                    var stack by rememberNavigationStack(session)
                    val screen = stack.last()
                    rememberSaveableStateHolder().SaveableStateProvider(screen.saveKey) {
                        if (screen is AppScreen.SettingsDetail) {
                            SettingsScreen(PaddingValues(), session, repo, screen.category, {})
                        } else {
                            TextButton(onClick = {
                                stack = stack.navigateTo(AppScreen.SettingsDetail(SettingsCategory.Library))
                            }) { Text("Open settings") }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Open settings").performClick()
        compose.onNodeWithText(button).performScrollTo().performClick()
        compose.waitUntil(5000) { registry.code != -1 }
        return tester
    }

    private fun deliver(file: java.io.File, success: String) {
        RecordingDocuments.reset(file, refuseTruncate = true)
        Robolectric.setupContentProvider(RecordingDocuments::class.java, RecordingDocuments.Authority)
        val target = Uri.parse("content://${RecordingDocuments.Authority}/backup.json")
        compose.runOnUiThread { registry.dispatchResult(registry.code, target) }
        compose.waitUntil(5000) {
            compose.onAllNodesWithText(success, ignoreCase = true, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun startWithUnsentPosition(): PendingProgressStore {
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val session = SessionState(server.url("/").toString(), "synthetic", "test")
        val repo = TtsRoadRepository(FakeSessionStore(session))
        val queue = PendingProgressStore(RuntimeEnvironment.getApplication())
        val progress = ProgressSync(repo, queue)
        enqueue("""{"api_version":1,"capabilities":{"listening_state_backup":true,"batch_progress":true},"limits":{}}""")
        runBlocking { assertTrue(repo.refreshCurrentCapabilities().listeningStateBackup) }
        queue.record(3, 7, 150.0, false, owner = session)
        server.enqueue(MockResponse().setResponseCode(503))
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                TtsRoadTheme {
                    ListeningStateSettings(repo, session) {
                        progress.checkBackup(session, hasMedia = false) { ticket ->
                            progress.flushForBackup(checkNotNull(progress.backupOwner(ticket)))
                            true
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Save a copy").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Retry sync").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(-1, registry.code)
        assertEquals(2, server.requestCount)
        return queue
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h320dp", fontScale = 2f, application = Application::class)
    fun `backup gap actions are reachable on a short screen using large text`() {
        compose.setContent {
            TtsRoadTheme {
                BackupGapDialog(dk.perspektiva.ttsroad.player.BackupGap(42, 3), {}, {}, {})
            }
        }
        compose.onNodeWithText("42 phone updates", substring = true).performScrollTo().assertIsDisplayed()
        for (label in listOf("Retry sync", "Save server copy", "Cancel")) {
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun `a retry sends the latest position before opening the picker`() {
        val queue = startWithUnsentPosition()
        enqueue("""{"accepted":[{"chapter_id":7}],"rejected":[],"server_state":[]}""")
        val updated = original.replace("[]", """[{"position":150}]""")
        enqueue("""{"document":$updated}""")
        compose.onNodeWithText("Retry sync").performClick()
        compose.waitUntil(5000) { registry.code != -1 }
        val file = temp.newFile()
        deliver(file, "Saved.")
        assertEquals(updated, file.readText())
        assertTrue(queue.isEmpty())
        server.takeRequest()
        assertEquals("/api/mobile/playback/sync", server.takeRequest().path)
        assertTrue(server.takeRequest().body.readUtf8().contains("150"))
        assertEquals("/api/mobile/listening-state", server.takeRequest().path)
    }

    @Test
    fun `an explicitly partial copy retains its warning and leaves the update queued`() {
        val queue = startWithUnsentPosition()
        val older = original.replace("[]", """[{"position":30}]""")
        enqueue("""{"document":$older}""")
        compose.onNodeWithText("Save server copy").performClick()
        compose.waitUntil(5000) { registry.code != -1 }
        val file = temp.newFile()
        deliver(file, "without 1 phone update")
        assertEquals(older, file.readText())
        assertEquals(150.0, queue.pending().single().positionSeconds, 0.001)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `a shorter backup replaces the entire file even when wt is refused`() {
        openPicker("Save a copy")
        val file = temp.newFile().apply { writeText("a".repeat(300)) }
        deliver(file, "Saved.")
        assertEquals(original, file.readText())
        assertEquals(listOf("wt", "w"), RecordingDocuments.modes)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `recreation resumes the picker and revalidates the backup before writing`() {
        val tester = openPicker("Save a copy")
        assertEquals(2, server.requestCount)
        enqueue("""{"document":$original}""")
        tester.emulateSavedInstanceStateRestore()
        val file = temp.newFile()
        deliver(file, "Saved.")
        assertEquals(original, file.readText())
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `restore delivers a web file after recreation and reports the merge`() {
        val tester = openPicker("Restore")
        enqueue("""{"status":"ok","report":{"bookmarks":2}}""")
        tester.emulateSavedInstanceStateRestore()
        deliver(temp.newFile().apply { writeText(original) }, "2 bookmarks")
        server.takeRequest()
        assertEquals("""{"document":$original}""", server.takeRequest().body.readUtf8())
    }

    @Test
    fun `cancelling never writes or claims success`() {
        openPicker("Save a copy")
        compose.runOnUiThread { registry.dispatchResult(registry.code, null as Uri?) }
        compose.waitForIdle()
        compose.onNodeWithText("Saved.", ignoreCase = true).assertDoesNotExist()
        assertEquals(2, server.requestCount)
    }
}
