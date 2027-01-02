package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import dk.perspektiva.ttsroad.data.WrappedRecap
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize

/** Only numeric totals leave this device by default, even if a server supplies custom labels. */
internal fun WrappedRecap.shareSummary(includeTopBook: Boolean = false): String = buildString {
    appendLine("TTSRoad Wrapped · $year")
    val minutes = totals.minutes.coerceAtLeast(0)
    val duration = when {
        minutes == 0 && totals.seconds > 0.0 -> "Under 1 min"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0 -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
    appendLine("$duration of audio across ${listeningPlural(totals.stories, "book")}")
    appendLine("${listeningPlural(totals.chaptersFinished, "chapter")} finished")
    append(listeningPlural(totals.listeningDays, "listening day"))
    if (includeTopBook) topFictions.firstOrNull()?.title?.takeIf { it.isNotBlank() }?.let {
        append("\nTop book · $it")
    }
}

@Composable
internal fun WrappedSharePreview(
    recap: WrappedRecap,
    enabled: Boolean,
    onShare: (String) -> Unit,
) {
    var open by remember(recap) { mutableStateOf(false) }
    OutlinedButton(
        onClick = { open = true },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
    ) { Text("Preview a summary to share") }
    if (!open) return
    // Deliberately reset the optional title whenever the preview is closed or recreated.
    var includeTopBook by remember(recap) { mutableStateOf(false) }
    val summary = recap.shareSummary(includeTopBook)
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Share preview", style = MaterialTheme.typography.titleLarge) },
        containerColor = AarisColor.BgRaise,
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Only the text on this card will be shared.")
                AarisCard {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    )
                }
                if (!recap.topFictions.firstOrNull()?.title.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize)
                            .toggleable(
                                value = includeTopBook,
                                role = Role.Checkbox,
                                onValueChange = { includeTopBook = it },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(checked = includeTopBook, onCheckedChange = null)
                        Text("Include my top book’s title")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                open = false
                onShare(summary)
            }) { Text("Share…") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
    )
}
