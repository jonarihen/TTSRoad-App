package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.PlaybackPrefs
import dk.perspektiva.ttsroad.data.effectiveSpeed
import dk.perspektiva.ttsroad.data.withLatestPlaybackFrom
import dk.perspektiva.ttsroad.download.ChapterDownloadState
import dk.perspektiva.ttsroad.download.OfflineListening
import dk.perspektiva.ttsroad.download.chapterIn
import dk.perspektiva.ttsroad.download.offlineLabel
import dk.perspektiva.ttsroad.download.offlineListening
import dk.perspektiva.ttsroad.download.offlineStartIn
import dk.perspektiva.ttsroad.player.PlaybackController
import dk.perspektiva.ttsroad.player.formatListeningSpan
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize

/** A paused book may have a different pace from the one currently playing. */
@Composable
internal fun bookSpeed(id: Int): Float {
    val context = LocalContext.current
    val prefs by remember { ServiceLocator.playbackPreferences(context).prefs }
        .collectAsStateWithLifecycle(initialValue = PlaybackPrefs())
    val overrides by remember { ServiceLocator.fictionSpeedPreferences(context).overrides }
        .collectAsStateWithLifecycle(initialValue = emptyMap())
    return effectiveSpeed(prefs.speed, overrides, id)
}

internal fun OfflineListening.description(speed: Float, positionMs: Long? = null): String = buildString {
    val offset = positionMs?.div(1000.0) ?: start.startPositionSeconds
    val through = available.lastOrNull()
    if (through != null) {
        secondsAt(speed, offset)?.let { append("${formatListeningSpan(it)} offline at ${formatSpeed(speed)} · ") }
            ?: append("Offline · ")
        val number = through.displayNumber ?: through.chapterNumber
        append(if (number != null) "through chapter ${through.offlineLabel}" else "through ${through.resolvedTitle}")
        if (stale) append(" · older audio")
    } else {
        append("No offline audio ahead")
    }
    if (gap != null) {
        val status = when (gapState) {
            ChapterDownloadState.Downloading -> "downloading"
            ChapterDownloadState.Queued -> "queued"
            ChapterDownloadState.Removing -> "being removed"
            ChapterDownloadState.Failed -> "failed"
            else -> "missing"
        }
        append(" · ${gap.offlineLabel} $status")
    }
}

@Composable
internal fun HomeOfflineListening(
    chapter: ChapterSummary,
    playback: PlaybackController,
    serverUrl: String,
) {
    val id = chapter.resolvedFictionId.takeIf { it > 0 } ?: return
    if (chapter.audio == null) return
    val context = LocalContext.current
    val cache = remember { ServiceLocator.libraryCache(context) }
    val downloads = remember { ServiceLocator.offlineDownloads(context) }
    val state by remember(id) { cache.chapters(id) }.collectAsStateWithLifecycle()
    val indexed by downloads.downloads.collectAsStateWithLifecycle()
    val stale by remember { ServiceLocator.staleDownloads(context).staleChapters }.collectAsStateWithLifecycle()
    val player by playback.state.collectAsStateWithLifecycle()
    val speed = bookSpeed(id)
    val current = player.chapterIn(id)
    val startId = player.offlineStartIn(id) ?: chapter.resolvedChapterId
    var requested by remember(id, startId) { mutableStateOf(false) }
    val hasDownloads = remember(id, indexed) { indexed.values.any { it.fictionId == id || it.fictionId == 0 } }
    // With no audio on this phone the answer is known. Avoid pulling thousands of rows
    // just to say so. Load the real batch on demand and share it with the book page.
    LaunchedEffect(id, hasDownloads, current) {
        if (hasDownloads || current != null) cache.ensureChapters(id)
    }
    val rows = state.value
    val plan = remember(rows, indexed, startId, stale, chapter) {
        rows?.let { list ->
            val start = startId.takeIf { id -> list.any { it.resolvedChapterId == id && it.audio != null && !it.excluded } }
                ?: chapter.resolvedChapterId
            offlineListening(list, indexed, start, stale)?.let { plan ->
                plan.copy(start = plan.start.withLatestPlaybackFrom(chapter))
            }
        }
    }
    LaunchedEffect(requested, plan, state.isRefreshing, state.error) {
        if (requested && !state.isRefreshing) {
            if (plan != null && plan.batch.isNotEmpty()) downloads.download(plan.batch, serverUrl)
            requested = false
        }
    }
    if (plan == null) {
        if (rows == null && !hasDownloads && current == null) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.error?.let { MetaText(it, color = AarisColor.Danger) }
                OfflineDownloadAction(
                    label = "Download from ${chapter.offlineLabel}",
                    onClick = {
                        cache.ensureChapters(id)
                        requested = true
                    },
                    enabled = !state.isRefreshing && !requested,
                )
            }
        }
        return
    }
    val position = player.positionMs.takeIf { current == plan.start.resolvedChapterId }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (plan.available.isNotEmpty() || plan.gapState != ChapterDownloadState.None) {
            MetaText(plan.description(speed, position), color = AarisColor.Muted)
        }
        if (plan.batch.isNotEmpty()) {
            OfflineDownloadAction(label = plan.downloadLabel, onClick = { downloads.download(plan.batch, serverUrl) })
        }
    }
}

@Composable
private fun OfflineDownloadAction(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
        Icon(painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}
