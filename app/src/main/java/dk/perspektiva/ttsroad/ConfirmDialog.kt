package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dk.perspektiva.ttsroad.data.FictionDeletionPreview
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.deleteForEveryoneWarning
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** A long book title must scroll with the message, leaving both actions in reach. */
@Composable
internal fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(12.dp).widthIn(max = 560.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = AarisColor.BgRaise,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = AarisColor.Muted)
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = onConfirm,
                        enabled = confirmEnabled,
                        colors = if (destructive) {
                            ButtonDefaults.buttonColors(
                                containerColor = AarisColor.Danger,
                                contentColor = MaterialTheme.colorScheme.onError,
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

@Composable
internal fun DeleteBookDialog(
    fiction: FictionSummary,
    neverAgain: Boolean,
    hasHunt: Boolean,
    loadPreview: suspend (Int) -> FictionDeletionPreview?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    var loading by remember(fiction.id) { mutableStateOf(true) }
    var preview by remember(fiction.id) { mutableStateOf<FictionDeletionPreview?>(null) }
    LaunchedEffect(fiction.id) {
        // A server without a preview still has a delete route. Never leave the question
        // blocked on a slow filesystem scan. A failed preview cannot promise files are safe.
        preview = try {
            withTimeoutOrNull(3_000) { loadPreview(fiction.id) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        loading = false
    }
    ConfirmDialog(
        title = "Delete for everyone?",
        body = deleteForEveryoneWarning(fiction, preview, neverAgain, hasHunt),
        confirmLabel = if (loading) "Checking files…" else "Delete for everyone",
        destructive = true,
        confirmEnabled = !loading,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}
