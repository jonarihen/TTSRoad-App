package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.Bookmark
import dk.perspektiva.ttsroad.data.PronunciationReport
import dk.perspektiva.ttsroad.media.TtsRoadMediaIds
import dk.perspektiva.ttsroad.player.HistorySnapshot
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal typealias PlaySavedMoment = suspend (HistorySnapshot) -> String?

/** Use the exact same seek and cold-queue reload as Jump back, with no change to listening history. */
internal fun Bookmark.savedMoment(fallbackBook: Int = 0) = HistorySnapshot(
    timestamp = 0L,
    mediaId = TtsRoadMediaIds.chapter(chapterId),
    chapterId = chapterId,
    fictionId = fictionId?.takeIf { it > 0 } ?: fallbackBook,
    title = chapterTitle ?: resolvedLabel,
    fictionTitle = fictionTitle,
    positionMs = savedMillis(positionSeconds),
)

internal fun PronunciationReport.savedMoment() = HistorySnapshot(
    timestamp = 0L,
    mediaId = TtsRoadMediaIds.chapter(chapterId),
    chapterId = chapterId,
    fictionId = fictionId,
    title = chapterTitle ?: "Chapter",
    fictionTitle = fictionTitle,
    positionMs = savedMillis(positionSeconds),
)

internal fun savedMillis(seconds: Double): Long =
    (seconds * 1_000.0).takeIf { it.isFinite() && it >= 0.0 }?.roundToLong() ?: 0L

@Composable
internal fun SavedMomentActions(
    target: HistorySnapshot,
    onPlay: PlaySavedMoment?,
    onOpenText: (() -> Unit)?,
) {
    if (target.chapterId <= 0) return
    val scope = rememberCoroutineScope()
    var waiting by remember(target) { mutableStateOf(false) }
    var failure by remember(target) { mutableStateOf<String?>(null) }
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onPlay != null) {
                OutlinedButton(
                    modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    enabled = !waiting,
                    onClick = {
                        if (waiting) return@OutlinedButton
                        waiting = true
                        failure = null
                        scope.launch {
                            try {
                                failure = onPlay(target)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                failure = error.userMessage("Could not play this moment")
                            } finally {
                                waiting = false
                            }
                        }
                    },
                ) { Text(if (waiting) "Opening…" else "Play from ${formatDuration(target.positionMs)}") }
            }
            if (onOpenText != null) {
                TextButton(
                    modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    onClick = onOpenText,
                    enabled = !waiting,
                ) { Text("Open text") }
            }
        }
        failure?.let { MetaText(it, color = AarisColor.Danger) }
    }
}
