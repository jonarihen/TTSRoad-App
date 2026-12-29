package dk.perspektiva.ttsroad

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.ListeningStateBackup
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.listeningStateFileName
import dk.perspektiva.ttsroad.data.listeningStateImportSummary
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.ErrorLine
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.labelCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Fetch and check a backup before the system creates a file. Never put it in saved state. */
@Composable
internal fun ListeningStateSettings(repository: TtsRoadRepository, session: SessionState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<ListeningStateBackup?>(null) }
    var backupNote by remember { mutableStateOf<String?>(null) }
    var backupError by remember { mutableStateOf<String?>(null) }
    var isBackupBusy by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { pending?.close() } }

    fun runAction(failure: String, action: suspend () -> Unit) {
        scope.launch {
            isBackupBusy = true
            backupError = null
            backupNote = null
            try {
                check(session.isSameSession(repository.currentSession())) { "Sign-in changed. Start again." }
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pending?.close()
                pending = null
                backupError = e.userMessage(failure)
            } finally {
                isBackupBusy = false
            }
        }
    }

    suspend fun fetch() = repository.exportListeningState(context.cacheDir, session)
        ?: error("This server cannot export listening state.")

    val saveListeningState = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) {
            pending?.close()
            pending = null
        } else {
            runAction("Could not save your listening state") {
                // A restored launcher lost its open descriptor. Re-fetch before touching the destination.
                (pending ?: fetch()).use { backup ->
                    pending = null
                    withContext(Dispatchers.IO) {
                        check(session.isSameSession(repository.currentSession())) { "Sign-in changed. Start again." }
                        writeReplacing(context.contentResolver, uri, backup::writeTo)
                    }
                }
                backupNote = "Saved."
            }
        }
    }

    fun startSave() {
        runAction("Could not get your listening state") {
            pending = fetch()
            saveListeningState.launch(listeningStateFileName())
        }
    }

    val restoreListeningState = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) runAction("Could not restore that backup") {
            val report = withContext(Dispatchers.IO) {
                val input = context.contentResolver.openInputStream(uri) ?: error("Could not open that file.")
                input.use { ListeningStateBackup.read(it, context.cacheDir) }.use { document ->
                    repository.importListeningState(document, session)
                        ?: error("This server cannot restore listening state.")
                }
            }
            if (session.isSameSession(repository.currentSession())) {
                // Both the shelf and any cached chapter lists predate the merge. Let them
                // fetch the restored positions on next use without deleting offline copies.
                ServiceLocator.libraryCache(context).clear()
                backupNote = listeningStateImportSummary(report)
            }
        }
    }

    AarisCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetaText(
                text = "Save positions, bookmarks and Fiction Hunt data in a private JSON file.",
                color = AarisColor.Dim,
            )
            backupError?.let { ErrorLine(it) }
            backupNote?.let { MetaText(text = it, color = AarisColor.Ok) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = ::startSave,
                    enabled = !isBackupBusy,
                    shape = RectangleShape,
                ) {
                    Text(labelCase("Save a copy"))
                }
                OutlinedButton(
                    // Not restricted to application/json: a file manager that stored the
                    // backup as octet-stream would otherwise be unable to hand it back, and
                    // the parse below is what actually decides whether a file is one.
                    onClick = { restoreListeningState.launch(arrayOf("*/*")) },
                    enabled = !isBackupBusy,
                    shape = RectangleShape,
                ) {
                    Text(labelCase("Restore"))
                }
            }
            MetaText(
                text = "Restoring keeps newer positions and adds missing bookmarks.",
                color = AarisColor.Dim,
            )
        }
    }
}
