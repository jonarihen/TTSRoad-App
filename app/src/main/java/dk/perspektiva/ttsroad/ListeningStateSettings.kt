package dk.perspektiva.ttsroad

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.ListeningStateBackup
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.listeningStateFileName
import dk.perspektiva.ttsroad.data.listeningStateImportSummary
import dk.perspektiva.ttsroad.player.BackupGap
import dk.perspektiva.ttsroad.player.ProgressSync
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.ErrorLine
import dk.perspektiva.ttsroad.ui.MetaText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Fetch and check a backup before the system creates a file. Never put it in saved state. */
@Composable
internal fun ListeningStateSettings(repository: TtsRoadRepository, session: SessionState) {
    ListeningStateSettings(repository, session, ServiceLocator.progressSync(LocalContext.current))
}

@Composable
internal fun ListeningStateSettings(
    repository: TtsRoadRepository,
    session: SessionState,
    progress: ProgressSync,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember(session) { mutableStateOf<ListeningStateBackup?>(null) }
    var gap by remember(session) { mutableStateOf(BackupGap()) }
    var showGap by remember(session) { mutableStateOf(false) }
    var destination by remember(session) { mutableStateOf<Uri?>(null) }
    var backupNote by remember { mutableStateOf<String?>(null) }
    var backupError by remember { mutableStateOf<String?>(null) }
    var isBackupBusy by remember { mutableStateOf(false) }
    DisposableEffect(session) { onDispose { pending?.close() } }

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

    suspend fun fetch(uri: Uri?, acceptGap: Boolean = false): ListeningStateBackup? {
        if (!acceptGap) {
            val result = progress.flushForBackup(session)
            gap = result.copy(refused = result.refused + gap.refused)
            if (gap.total > 0) {
                destination = uri
                showGap = true
                return null
            }
        }
        return repository.exportListeningState(context.cacheDir, session)
            ?: error("This server cannot export listening state.")
    }

    suspend fun save(uri: Uri, backup: ListeningStateBackup) {
        backup.use {
            pending = null
            withContext(Dispatchers.IO) {
                check(session.isSameSession(repository.currentSession())) { "Sign-in changed. Start again." }
                writeReplacing(context.contentResolver, uri, backup::writeTo)
            }
        }
        backupNote = when (gap.total) {
            0 -> "Saved."
            1 -> "Saved the server copy without 1 phone update."
            else -> "Saved the server copy without ${gap.total} phone updates."
        }
        gap = BackupGap()
    }

    val saveListeningState = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) {
            pending?.close()
            pending = null
        } else {
            runAction("Could not save your listening state") {
                // A restored launcher lost its open descriptor. Recheck sync and fetch again
                // before touching the destination, including when a new warning is needed.
                val backup = pending ?: fetch(uri) ?: return@runAction
                save(uri, backup)
            }
        }
    }

    fun startSave(uri: Uri? = null, acceptGap: Boolean = false) {
        runAction("Could not get your listening state") {
            val backup = fetch(uri, acceptGap) ?: return@runAction
            if (uri != null) {
                save(uri, backup)
            } else {
                pending = backup
                saveListeningState.launch(listeningStateFileName())
            }
        }
    }

    if (showGap) {
        BackupGapDialog(
            gap = gap,
            dismiss = { showGap = false },
            retry = {
                showGap = false
                startSave(destination)
            },
            saveServerCopy = {
                showGap = false
                startSave(destination, acceptGap = true)
            },
        )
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
                    onClick = { startSave() },
                    shape = RectangleShape,
                    enabled = !isBackupBusy,
                ) {
                    Text("Save a copy")
                }
                OutlinedButton(
                    // Not restricted to application/json: a file manager that stored the
                    // backup as octet-stream would otherwise be unable to hand it back, and
                    // the parse below is what actually decides whether a file is one.
                    onClick = { restoreListeningState.launch(arrayOf("*/*")) },
                    shape = RectangleShape,
                    enabled = !isBackupBusy,
                ) {
                    Text("Restore")
                }
            }
            MetaText(
                text = "Restoring keeps newer positions and adds missing bookmarks.",
                color = AarisColor.Dim,
            )
        }
    }
}

@Composable
internal fun BackupGapDialog(gap: BackupGap, dismiss: () -> Unit, retry: () -> Unit, saveServerCopy: () -> Unit) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(12.dp).widthIn(max = 560.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = AarisColor.BgRaise,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Some positions are missing",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    buildString {
                        if (gap.queued == 1) append("1 phone update is still waiting to sync. ")
                        if (gap.queued > 1) append("${gap.queued} phone updates are still waiting to sync. ")
                        if (gap.refused == 1) append("The server declined 1 update. ")
                        if (gap.refused > 1) append("The server declined ${gap.refused} updates. ")
                        append("A server copy leaves these updates out of the backup.")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = AarisColor.Muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = dismiss) { Text("Cancel") }
                    TextButton(onClick = saveServerCopy) { Text("Save server copy") }
                    if (gap.queued > 0) Button(onClick = retry, shape = RectangleShape) { Text("Retry sync") }
                }
            }
        }
    }
}
