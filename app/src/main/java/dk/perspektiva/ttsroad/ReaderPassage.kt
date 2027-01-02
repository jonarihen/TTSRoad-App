package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.ReadAlongDocument
import dk.perspektiva.ttsroad.data.TextSpan
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.copyToClipboard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Offsets in the selection are local to the visible paragraph, in Compose UTF-16 units. */
internal data class ReaderPassage(val paragraph: TextSpan, val range: TextRange)

internal data class SelectedText(val text: String, val positionMs: Long?) {
    val word: String? get() = text.trim { !it.isLetterOrDigit() }
        .takeIf { it.isNotBlank() && it.length <= 200 && it.none(Char::isWhitespace) }
}

internal fun ReadAlongDocument.selectedText(passage: ReaderPassage): SelectedText {
    val text = textIn(passage.paragraph)
    val from = passage.range.min.coerceIn(0, text.length)
    val to = passage.range.max.coerceIn(from, text.length)
    val selection = text.substring(from, to)
    val start = selection.indexOfFirst { !it.isWhitespace() }
    if (start < 0) return SelectedText("", null)
    val offset = passage.paragraph.start + from + start
    return SelectedText(selection.trim(), seekMillisForOffset(offset))
}

/**
 * A hold selects the touched word first. The reader can extend either handle in the read-only
 * text field. All actions refer to this document, even if another chapter is playing.
 */
@Composable
internal fun ReaderPassageDialog(
    document: ReadAlongDocument,
    passage: ReaderPassage,
    onSave: (suspend (SelectedText, String) -> Unit)?,
    onReport: (suspend (SelectedText) -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var field by remember(document.text, passage) {
        mutableStateOf(TextFieldValue(document.textIn(passage.paragraph), passage.range))
    }
    // Compose collapses the read-only field's highlight when focus moves to the note.
    // Keep the last actual selection for Copy, Save and Report, including after a cue refresh.
    var selectedRange by remember(document.text, passage) { mutableStateOf(passage.range) }
    val chosen = remember(selectedRange, document, passage) {
        document.selectedText(passage.copy(range = selectedRange))
    }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    val enabled = !busy && result == null
    fun submit(message: String, action: suspend () -> Unit) {
        if (busy || result != null) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
                result = message
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.userMessage("Could not save this selection")
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Passage", style = MaterialTheme.typography.titleLarge) },
        containerColor = AarisColor.BgRaise,
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = field,
                    onValueChange = {
                        if (it.text == field.text) {
                            field = it
                            if (!it.selection.collapsed) selectedRange = it.selection
                        }
                    },
                    readOnly = true,
                    enabled = enabled,
                    label = { Text("Selected passage") },
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (field.selection.collapsed && chosen.text.isNotEmpty()) {
                    MetaText("Selected “${chosen.text}”", color = AarisColor.Ink, maxLines = 3)
                }
                MetaText(
                    when {
                        chosen.text.isEmpty() -> "Select text above to use these actions."
                        chosen.positionMs == null -> "No linked time. A note will be saved at the start of this chapter."
                        else -> "At ${formatDuration(chosen.positionMs)} in this chapter"
                    },
                    color = AarisColor.Muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { copyToClipboard(context, "Passage", chosen.text) },
                        enabled = chosen.text.isNotBlank() && !busy,
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) { Text("Copy") }
                    if (onReport != null && chosen.positionMs != null) {
                        TextButton(
                            onClick = { submit("Word reported") { onReport(chosen) } },
                            enabled = chosen.word != null && enabled,
                            modifier = Modifier.heightIn(min = MinTouchTargetSize),
                        ) { Text("Report word") }
                    }
                }
                if (onReport != null && chosen.positionMs != null && chosen.word == null) {
                    MetaText("Choose one word to report its pronunciation.", color = AarisColor.Muted)
                }
                if (onSave != null) {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Bookmark note") },
                        enabled = enabled,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (chosen.text.length > 512 || note.length > 4000) {
                        MetaText("Choose up to 512 characters and a note of up to 4,000.", color = AarisColor.Warning)
                    }
                    OutlinedButton(
                        onClick = { submit("Bookmark saved") { onSave(chosen, note) } },
                        enabled = enabled && chosen.text.length in 1..512 && note.length <= 4000,
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) { Text("Save with note") }
                }
                (error ?: result ?: "Saving…".takeIf { busy })?.let {
                    MetaText(
                        text = it,
                        color = if (error == null) AarisColor.Accent else AarisColor.Danger,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(if (result == null) "Close" else "Done")
            }
        },
    )
}
