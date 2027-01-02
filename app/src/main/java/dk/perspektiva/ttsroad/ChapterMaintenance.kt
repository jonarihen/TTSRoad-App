package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.chapterNumberText
import dk.perspektiva.ttsroad.data.matchesChapterQuery
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaHeading
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal sealed class ChapterChange(val title: String, val body: String, val confirmLabel: String) {
    class Replace(val chapter: ChapterSummary) : ChapterChange(
        "Replace shared audio?",
        "No one can start “${chapter.resolvedTitle}” while the server converts it again. " +
            "It may stay unavailable if the source is gone or conversion fails.",
        "Convert again",
    )

    class Exclude(val chapter: ChapterSummary) : ChapterChange(
        "Exclude for everyone?",
        "This removes “${chapter.resolvedTitle}” from every listener’s feed and player. " +
            "Its audio is kept. An admin can restore it under Excluded chapters.",
        "Exclude",
    )

    class Filter(bookTitle: String) : ChapterChange(
        "Re-apply chapter filter?",
        "This checks all existing chapters in “$bookTitle”. Those the filter skips leave " +
            "every listener’s feed and player. Audio is kept. An admin can restore chapters " +
            "individually under Excluded chapters.",
        "Apply filter",
    )
}

@Composable
internal fun ChapterChangeDialog(change: ChapterChange, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    ConfirmDialog(
        title = change.title,
        body = change.body,
        confirmLabel = change.confirmLabel,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

@Composable
internal fun ChapterRefusalDialog(message: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Chapter unavailable") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

/** A separate admin list never exposes excluded material to Play, downloads or bulk marks. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExcludedChaptersSheet(
    load: suspend () -> List<ChapterSummary>,
    include: suspend (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var chapters by remember { mutableStateOf<List<ChapterSummary>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var included by remember { mutableStateOf<String?>(null) }
    var restoring by remember { mutableStateOf<Int?>(null) }
    val busy by rememberUpdatedState(restoring != null)
    var refresh by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(refresh) {
        loading = true
        error = null
        try {
            chapters = load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.userMessage("Could not load excluded chapters.")
        } finally {
            loading = false
        }
    }
    val visible = remember(chapters, query) {
        chapters.orEmpty().filter {
            matchesChapterQuery(it.resolvedTitle, chapterNumberText(it.chapterNumber ?: it.displayNumber), query)
        }
    }
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !busy },
        ),
        containerColor = AarisColor.BgRaise,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MetaHeading("Excluded chapters", modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("Close") }
                }
                MetaText("Include a chapter to restore it for everyone. It may still need narration.")
                if (!chapters.isNullOrEmpty()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        label = { Text("Find an excluded chapter") },
                        singleLine = true,
                    )
                }
            }
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            error?.let { reason ->
                item {
                    MetaText(reason, color = AarisColor.Danger, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    TextButton(onClick = { refresh++ }, enabled = !busy && !loading) { Text("Try again") }
                }
            }
            included?.let { title ->
                item {
                    MetaText("Included “$title” for everyone.", color = AarisColor.Ok,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
            if (!loading && error == null && visible.isEmpty()) {
                item {
                    MetaText(if (chapters.isNullOrEmpty()) "No excluded chapters." else "No excluded chapters match.")
                }
            }
            items(visible, key = { it.resolvedChapterId }) { chapter ->
                val id = chapter.resolvedChapterId
                AarisCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        chapterNumberText(chapter.chapterNumber ?: chapter.displayNumber)?.let { MetaText("Chapter $it") }
                        Text(chapter.resolvedTitle)
                        OutlinedButton(
                            enabled = !busy && !loading,
                            modifier = Modifier.heightIn(min = MinTouchTargetSize),
                            onClick = {
                                if (restoring != null) return@OutlinedButton
                                restoring = id
                                error = null
                                included = null
                                scope.launch {
                                    try {
                                        include(id)
                                        chapters = chapters.orEmpty().filterNot { it.resolvedChapterId == id }
                                        included = chapter.resolvedTitle
                                        refresh++
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        error = e.userMessage("Could not include this chapter.")
                                    } finally {
                                        restoring = null
                                    }
                                }
                            },
                        ) {
                            Text(if (restoring == id) "Including…" else "Include this chapter")
                        }
                    }
                }
            }
        }
    }
}
