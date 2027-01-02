package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.player.SleepCompletion
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize

internal fun clearHistoryMessage(count: Int): String =
    "Permanently delete all ${listeningPlural(count, "saved position")} from the last three days on this phone? " +
        "This removes local Jump back entries and resets Today and Recent history. " +
        "Server history and listening progress stay unchanged. Synced jump points may still appear."

@Composable
internal fun ClearHistoryDialog(count: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    ConfirmDialog(
        title = "Clear jump-back history?",
        body = clearHistoryMessage(count),
        confirmLabel = "Clear",
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

/** A chapter in another book always requires its own opt-in, even on continuous auto-advance. */
@Composable
internal fun SleepCompletionDialog(
    completions: List<SleepCompletion>,
    onDismiss: () -> Unit,
    onConfirm: (List<SleepCompletion>) -> Unit,
) {
    var checked by remember(completions) {
        mutableStateOf(completions.filter { it.startingBook }.map { it.chapterId }.toSet())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AarisColor.BgRaise,
        title = { Text("Mark as unplayed?", style = MaterialTheme.typography.titleLarge) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(
                        "This phone recorded these finishes during the same playback session. " +
                            "Resetting a chapter clears its position and listening date on your account. " +
                            "Newer progress is kept.",
                    )
                }
                items(completions, key = { it.chapterId }) { chapter ->
                    val id = chapter.chapterId
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize)
                            .toggleable(
                                value = id in checked,
                                role = Role.Checkbox,
                                onValueChange = { checked = if (it) checked + id else checked - id },
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(checked = id in checked, onCheckedChange = null)
                        Column {
                            Text(chapter.fictionTitle, style = MaterialTheme.typography.titleSmall)
                            Text(chapter.chapterTitle, color = AarisColor.Muted)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = checked.isNotEmpty(),
                onClick = { onConfirm(completions.filter { it.chapterId in checked }) },
            ) { Text("Reset (${checked.size})") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep all") } },
    )
}
