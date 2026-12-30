package dk.perspektiva.ttsroad

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.chapterNumberText
import dk.perspektiva.ttsroad.data.serverClockLabel
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.download.ChapterDownloadState
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.ErrorDetails
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.ThinProgress

private const val ChapterActionsLabel = "Chapter actions"

/** Reserve the title line for playback and More, even on a 320 dp phone. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChapterRow(
    chapter: ChapterSummary,
    fiction: FictionSummary?,
    onPlay: () -> Unit,
    onMarkPlayed: ((Boolean) -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onOpenReader: (() -> Unit)? = null,
    isCurrent: Boolean = false,
    download: ChapterDownload? = null,
    onToggleDownload: (() -> Unit)? = null,
    isStale: Boolean = false,
) {
    val playable = chapter.audio != null
    val isPlayed = chapter.resolvedIsPlayed
    val state = download?.state ?: ChapterDownloadState.None
    val tone = if (isCurrent) AarisColor.Accent.copy(alpha = .09f) else Color.Transparent
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(tone)
            .combinedClickable(
                enabled = playable || onLongPress != null,
                role = Role.Button,
                onClickLabel = if (playable) "Play" else ChapterActionsLabel,
                onClick = { if (playable) onPlay() else onLongPress?.invoke() },
                onLongClickLabel = onLongPress?.let { ChapterActionsLabel },
                onLongClick = onLongPress,
            )
            .padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (playable) {
                RowAction("Play", onClick = onPlay) {
                    Box(
                        modifier = Modifier.size(36.dp).background(
                            if (isCurrent) AarisColor.Accent else AarisColor.BgHover,
                            CircleShape,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = if (isCurrent) AarisColor.Bg else AarisColor.Accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            Text(
                text = chapter.resolvedTitle,
                modifier = Modifier.weight(1f).padding(start = if (playable) 6.dp else 12.dp, end = 2.dp),
                style = MaterialTheme.typography.titleMedium,
                color = if (playable && !isPlayed || isCurrent) AarisColor.Ink else AarisColor.Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            onLongPress?.let { open ->
                RowAction(ChapterActionsLabel, onClick = open) {
                    Icon(Icons.Default.MoreVert, contentDescription = null, tint = AarisColor.Muted)
                }
            }
        }

        val meta = listOfNotNull(
            if (isCurrent) "Current" else null,
            chapter.numberOutsideTitle()?.let { "Ch. $it" },
            if (playable) chapter.durationHint() else chapter.statusLabel.replaceFirstChar { it.uppercase() },
            downloadMetaLabel(download, isStale),
        ).joinToString("  ·  ")
        if (meta.isNotEmpty() || onOpenReader != null || playable && (onToggleDownload != null || onMarkPlayed != null)) {
            ChapterRowLayout(
                details = {
                    MetaText(
                        text = meta,
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                        color = when {
                            chapter.hasError || state == ChapterDownloadState.Failed -> AarisColor.Danger
                            isStale && state.isAvailableOffline -> AarisColor.Warning
                            isCurrent -> AarisColor.Accent
                            else -> AarisColor.Muted
                        },
                    )
                },
                actions = {
                    if (onOpenReader != null) {
                        RowAction("Read along", onClick = onOpenReader) {
                            Icon(
                                ImageVector.vectorResource(R.drawable.ic_article),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = AarisColor.Muted,
                            )
                        }
                    }
                    if (playable && onToggleDownload != null) {
                        DownloadAction(state, isStale, onToggleDownload)
                    }
                    if (playable && onMarkPlayed != null) {
                        RowAction(
                            label = if (isPlayed) "Mark unplayed" else "Mark played",
                            onClick = { onMarkPlayed(!isPlayed) },
                        ) {
                            Box(
                                modifier = Modifier.size(20.dp)
                                    .border(1.5.dp, if (isPlayed) AarisColor.Accent else AarisColor.Dim, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                // The tick always means heard. Offline copies have their own
                                // state label and removal action, never a second tick.
                                if (isPlayed) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = AarisColor.Accent,
                                    )
                                }
                            }
                        }
                    }
                },
            )
        }
        chapter.statusSentence?.let { sentence ->
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp)) {
                MetaText(sentence, color = if (chapter.hasError) AarisColor.Danger else AarisColor.Dim)
                ErrorDetails(details = chapter.statusDetail)
            }
        }
        val duration = chapter.audioDuration
        if (playable && !isPlayed && chapter.startPositionSeconds > 0 && duration != null && duration > 0) {
            ThinProgress(
                fraction = (chapter.startPositionSeconds / duration).toFloat().coerceIn(0f, 1f),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth(),
            )
        }
    }
    HorizontalDivider(thickness = 1.dp, color = AarisColor.LineSoft)
}

/** Keep a separate number for named chapters, but avoid repeating “Chapter 12” in two lines. */
internal fun ChapterSummary.numberOutsideTitle(): String? {
    val number = chapterNumberText(displayNumber) ?: return null
    val prefix = "Chapter $number"
    val title = resolvedTitle.trimStart()
    if (!title.startsWith(prefix, ignoreCase = true)) return number
    val next = title.getOrNull(prefix.length)
    // “Chapter 123” or “Chapter 12.5” does not already say “Chapter 12”.
    return number.takeIf { next != null && (next.isDigit() || next == '.') }
}

/** The remaining time has priority over total duration once listening has started. */
private fun ChapterSummary.durationHint(): String? {
    val duration = audioDurationLabel ?: audioDuration?.let(::serverClockLabel)
    if (resolvedIsPlayed) return duration?.let { "Played  ·  $it" } ?: "Played"
    if (startPositionSeconds > 0.0) {
        val remaining = playback?.remainingLabel?.takeIf(String::isNotBlank)
            ?: resolvedRemainingSeconds?.let(::serverClockLabel)
        if (remaining != null) return "$remaining left"
        return "${resumeTimeLabel ?: serverClockLabel(startPositionSeconds)} in"
    }
    return duration
}

@Composable
private fun RowAction(label: String, enabled: Boolean = true, onClick: () -> Unit, content: @Composable () -> Unit) {
    IconButton(
        modifier = Modifier.size(MinTouchTargetSize).semantics { contentDescription = label },
        enabled = enabled,
        onClick = onClick,
        content = content,
    )
}

@Composable
private fun DownloadAction(state: ChapterDownloadState, stale: Boolean, onClick: () -> Unit) {
    // Match the actual transfer in FictionScreen. A stale copy is replaced in place.
    val update = stale && !state.isBusy
    val label = when {
        update -> "Update download"
        state == ChapterDownloadState.None -> "Download for offline"
        state == ChapterDownloadState.Downloaded -> "Delete download"
        state == ChapterDownloadState.Failed -> "Retry download"
        state == ChapterDownloadState.Removing -> "Deleting download"
        else -> "Cancel download"
    }
    RowAction(label, enabled = state != ChapterDownloadState.Removing, onClick = onClick) {
        Icon(
            imageVector = when {
                update || state == ChapterDownloadState.Failed -> Icons.Default.Refresh
                state == ChapterDownloadState.None -> ImageVector.vectorResource(R.drawable.ic_download)
                state == ChapterDownloadState.Downloaded -> Icons.Default.Delete
                else -> Icons.Default.Close
            },
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = when {
                state == ChapterDownloadState.Removing -> AarisColor.Disabled
                update || state == ChapterDownloadState.Failed -> AarisColor.Warning
                else -> AarisColor.Muted
            },
        )
    }
}

/** Measure actual controls. At large text sizes, let the metadata have its own line. */
@Composable
private fun ChapterRowLayout(details: @Composable () -> Unit, actions: @Composable () -> Unit) {
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Box { details() }
            Row(verticalAlignment = Alignment.CenterVertically) { actions() }
        },
    ) { (metadata, buttons), constraints ->
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val controls = buttons.measure(loose)
        val inlineWidth = width - controls.width
        val inline = controls.width == 0 || inlineWidth >= 132.sp.roundToPx()
        val text = metadata.measure(loose.copy(maxWidth = if (inline) inlineWidth else width))
        val height = if (inline) maxOf(text.height, controls.height) else text.height + controls.height
        layout(width, height) {
            text.placeRelative(0, if (inline) (height - text.height) / 2 else 0)
            controls.placeRelative(width - controls.width, if (inline) (height - controls.height) / 2 else text.height)
        }
    }
}

/** Download status folded into the row's meta line, so it costs no extra vertical space. */
private fun downloadMetaLabel(
    download: ChapterDownload?,
    isStale: Boolean = false,
): String? = when (download?.state) {
    null, ChapterDownloadState.None -> null
    // "Offline" is a promise that this plays without the server. That stays true for a stale
    // download, and stops being the useful thing to say — what plays is the old narration (#109).
    ChapterDownloadState.Downloaded -> if (isStale) "Outdated copy" else "Offline"
    ChapterDownloadState.Queued -> "Queued"
    ChapterDownloadState.Downloading -> "Downloading ${download.percent}%"
    ChapterDownloadState.Failed -> "Download failed"
    ChapterDownloadState.Removing -> "Deleting"
}
