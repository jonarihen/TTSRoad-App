package dk.perspektiva.ttsroad

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionNotificationSettings
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.serverClockLabel
import dk.perspektiva.ttsroad.download.ChapterDownloadState
import dk.perspektiva.ttsroad.download.FictionDownloadSummary
import dk.perspektiva.ttsroad.download.OfflineListening
import dk.perspektiva.ttsroad.download.formatStorageSize
import dk.perspektiva.ttsroad.media.resumeChapterIn
import dk.perspektiva.ttsroad.player.FictionListeningSummary
import dk.perspektiva.ttsroad.player.formatListeningSpan
import dk.perspektiva.ttsroad.player.listeningSpanAtSpeed
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.AarisTag
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.ThinProgress

/**
 * Stopping may leave the player paused hundreds of rows down. Show the decision and pickup action
 * first, even while the note loads. Active books jump to the current chapter only once so auto-advance
 * cannot move the list under the listener's finger. Item zero is the book header.
 */
@Composable
internal fun ChapterListOpeningEffect(
    fictionId: Int,
    listState: LazyListState,
    currentRow: Int,
    stopped: BookEnding?,
    statusKnown: Boolean,
) {
    var positioned by remember(fictionId, listState) { mutableStateOf(false) }
    LaunchedEffect(fictionId, listState, currentRow, stopped, statusKnown) {
        if (positioned) return@LaunchedEffect
        val index = when {
            stopped != null -> 0
            statusKnown && currentRow >= 0 -> currentRow + 1
            else -> return@LaunchedEffect
        }
        positioned = true
        listState.scrollToItem(index)
    }
}

/** The same target drives the chapter preview, offline estimate and play action. */
@Composable
internal fun FictionDetailHeader(
    fiction: FictionSummary,
    chapters: List<ChapterSummary>,
    onPlay: (ChapterSummary) -> Unit,
    downloadSummary: FictionDownloadSummary = FictionDownloadSummary(),
    offline: OfflineListening? = null,
    livePositionMs: Long? = null,
    onDownloadNext: (() -> Unit)? = null,
    onSetFollowing: ((Boolean) -> Unit)? = null,
    isFollowing: Boolean = true,
    isFollowBusy: Boolean = false,
    notificationSettings: FictionNotificationSettings? = null,
    notificationStatusStale: Boolean = false,
    notificationStatusLoading: Boolean = false,
    onNotificationSettings: (() -> Unit)? = null,
    listeningSummary: FictionListeningSummary = FictionListeningSummary(),
    playbackSpeed: Float = 1f,
    onRetryFailed: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    isMaintaining: Boolean = false,
    onOpenCover: (() -> Unit)? = null,
    importScanNote: String? = null,
    stoppedBanner: (@Composable () -> Unit)? = null,
    onReview: (() -> Unit)? = null,
    onStartOver: ((ChapterSummary) -> Unit)? = null,
    openPlayer: Boolean = false,
) {
    // Match Android Auto and the offline queue, including the next unread chapter after a
    // finished one. The chapter list here can be fresher than the library's saved progress.
    val playable = remember(chapters) { chapters.filter { it.audio != null && !it.excluded } }
    val resume = remember(playable) { resumeChapterIn(playable) }
    val target = offline?.start ?: resume ?: playable.firstOrNull()
    val follow = onSetFollowing.takeIf { stoppedBanner == null }
    val notifications = onNotificationSettings.takeIf { isFollowing }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BookIdentity(fiction, onOpenCover, onMore, isMaintaining, onReview)

        if (stoppedBanner != null) {
            stoppedBanner()
        } else if (target != null) {
            BookPlaybackCard(
                chapter = target,
                resume = resume != null || livePositionMs != null,
                position = livePositionMs?.div(1000.0) ?: target.startPositionSeconds,
                summary = listeningSummary,
                speed = playbackSpeed,
                onPlay = { onPlay(target) },
                openPlayer = openPlayer,
                onStartOver = if (onStartOver != null && livePositionMs != null && livePositionMs > 0 && !openPlayer) {
                    { onStartOver(target) }
                } else null,
            )
        }

        if (follow != null || notifications != null || onDownloadNext != null) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (follow != null) {
                    BookAction(
                        label = when {
                            isFollowBusy -> "Working"
                            isFollowing -> "Following"
                            else -> "Follow"
                        },
                        enabled = !isFollowBusy,
                        selected = isFollowing,
                        onClick = { follow(!isFollowing) },
                    )
                }
                if (notifications != null) {
                    FictionNotificationStatusButton(
                        settings = notificationSettings,
                        stale = notificationStatusStale,
                        loading = notificationStatusLoading,
                        onClick = notifications,
                    )
                }
                if (onDownloadNext != null) {
                    BookAction(
                        label = offline?.downloadLabel
                            ?: if (downloadSummary.remaining > 0) "Download" else "Downloaded",
                        enabled = offline?.batch?.isNotEmpty() ?: (downloadSummary.remaining > 0),
                        onClick = onDownloadNext,
                    )
                }
            }
        }

        // Surface a saved run, a transfer or a failure immediately. With no downloads, the
        // Download action already says where the first batch would begin.
        if (onDownloadNext != null && offline != null &&
            (offline.available.isNotEmpty() || offline.gapState != ChapterDownloadState.None)
        ) {
            MetaText(
                text = offline.description(playbackSpeed, livePositionMs),
                color = if (offline.stale || offline.gapState == ChapterDownloadState.Failed) {
                    AarisColor.Warning
                } else AarisColor.Muted,
            )
        }
        importScanNote?.let { note ->
            MetaText(
                text = note,
                color = AarisColor.Accent,
                modifier = Modifier.testTag("import-scan-note").semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (fiction.errorChapters > 0 && onRetryFailed != null) {
            TextButton(
                onClick = onRetryFailed,
                enabled = !isMaintaining,
                modifier = Modifier.heightIn(min = MinTouchTargetSize),
                colors = ButtonDefaults.textButtonColors(contentColor = AarisColor.Warning),
            ) { Text("Retry ${fiction.errorChapters} failed") }
        }
        if (fiction.isPaused) {
            MetaText("Paused — the server is not polling this or converting anything new", color = AarisColor.Warning)
        }
        BookDetails(
            fiction = fiction,
            downloads = downloadSummary.takeIf { onDownloadNext != null },
            following = isFollowing.takeIf { follow != null },
        )
    }
}

@Composable
private fun BookIdentity(
    fiction: FictionSummary,
    onOpenCover: (() -> Unit)?,
    onMore: (() -> Unit)?,
    isMaintaining: Boolean,
    onReview: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverFill(
            imageUrl = fiction.coverImageUrl,
            fallback = fiction.title,
            modifier = Modifier
                .width(84.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .then(
                    onOpenCover?.let { open ->
                        Modifier
                            .clickable(onClickLabel = "view it larger", role = Role.Button, onClick = open)
                            .semantics { contentDescription = "Cover of ${fiction.title}" }
                    } ?: Modifier,
                ),
            bordered = false,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = fiction.title,
                style = MaterialTheme.typography.headlineSmall,
                color = AarisColor.Ink,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            // The title keeps the whole width above the menu. A long author or a large
            // font can wrap in the space beside the button without displacing it.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    fiction.author?.takeIf(String::isNotBlank)?.let {
                        Text(it, color = AarisColor.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                    fiction.rating?.let { rating ->
                        MetaText(
                            text = buildString {
                                append("Source rating ★ ")
                                append("%.2f".format(rating))
                                fiction.ratingCount?.takeIf { it > 0 }?.let { append("  ·  $it ratings") }
                            },
                            color = AarisColor.Warning,
                        )
                    }
                    onReview?.let { open ->
                        TextButton(onClick = open, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
                            Text("My review on the web")
                        }
                    }
                    MetaText(
                        text = buildString {
                            append("${fiction.doneChapters} of ${fiction.totalChapters} chapters ready")
                            if (fiction.processingChapters > 0) append("  ·  ${fiction.processingChapters} processing")
                            if (fiction.errorChapters > 0) append("  ·  ${fiction.errorChapters} failed")
                        },
                        color = if (fiction.errorChapters > 0) AarisColor.Warning else AarisColor.Dim,
                    )
                }
                if (onMore != null) {
                    IconButton(
                        onClick = onMore,
                        enabled = !isMaintaining,
                        modifier = Modifier
                            .size(MinTouchTargetSize)
                            .background(AarisColor.BgRaise, CircleShape)
                            .semantics {
                                contentDescription = "More actions for ${fiction.title}"
                                if (isMaintaining) stateDescription = "Working"
                            },
                    ) {
                        if (isMaintaining) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.MoreVert, contentDescription = null, tint = AarisColor.Ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookPlaybackCard(
    chapter: ChapterSummary,
    resume: Boolean,
    position: Double,
    summary: FictionListeningSummary,
    speed: Float,
    onPlay: () -> Unit,
    openPlayer: Boolean,
    onStartOver: (() -> Unit)?,
) {
    val duration = chapter.audioDuration?.takeIf { it.isFinite() && it > 0.0 }
    val time = chapter.audioDurationLabel?.takeIf(String::isNotBlank) ?: duration?.let(::serverClockLabel)
    val context = listOfNotNull(
        chapter.numberOutsideTitle()?.let { "Chapter $it" },
        when {
            position > 0.0 && time != null -> "${serverClockLabel(position)} of $time"
            position > 0.0 -> "${serverClockLabel(position)} in"
            else -> time
        },
    ).joinToString("  ·  ")
    AarisCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (context.isNotBlank()) MetaText(context, color = AarisColor.Accent)
            Text(
                text = chapter.resolvedTitle,
                style = MaterialTheme.typography.titleMedium,
                color = AarisColor.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (duration != null && position > 0.0) {
                ThinProgress(
                    fraction = (position / duration).toFloat().coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Button(
                onClick = onPlay,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AarisColor.Accent, contentColor = AarisColor.Bg),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    when {
                        openPlayer -> "Open player"
                        resume -> "Resume"
                        else -> "Play"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (onStartOver != null) {
                TextButton(
                    onClick = onStartOver,
                    modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = MinTouchTargetSize),
                ) { Text("Start over") }
            }
            if (summary.playable > 0) {
                MetaText(
                    text = buildString {
                        append("${summary.played} of ${summary.playable} played")
                        if (summary.hasRemaining) {
                            val remaining = summary.remainingLabel ?: formatListeningSpan(summary.remainingSeconds)
                            append("  ·  $remaining remaining")
                            if (speed != 1f) {
                                val atSpeed = listeningSpanAtSpeed(summary.remainingSeconds, speed)
                                append("  ·  ${formatListeningSpan(atSpeed)} at ${formatSpeed(speed)}")
                            }
                        } else if (summary.unplayed > 0) {
                            append("  ·  ${summary.unplayed} left")
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun BookAction(label: String, enabled: Boolean, selected: Boolean = false, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.heightIn(min = MinTouchTargetSize),
        colors = ButtonDefaults.textButtonColors(
            containerColor = if (selected) AarisColor.Accent.copy(alpha = .12f) else AarisColor.BgRaise,
            contentColor = if (selected) AarisColor.Accent else AarisColor.Ink,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(label)
    }
}

/** Keep long synopses, storage details and tag lists out of the way of the chapter list. */
@Composable
private fun BookDetails(fiction: FictionSummary, downloads: FictionDownloadSummary?, following: Boolean?) {
    val description = fiction.description?.takeIf(String::isNotBlank)
    val production = listOfNotNull(
        fiction.voice?.takeIf(String::isNotBlank),
        fiction.rate?.takeIf(String::isNotBlank),
        fiction.sourceTypeLabel,
        fiction.lastPolledLabel(),
    )
    if (description == null && fiction.tags.isEmpty() && production.isEmpty() &&
        downloads == null && following == null
    ) return
    var expanded by rememberSaveable(fiction.id) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AarisColor.BgRaise)
            .animateContentSize(animationSpec = tween(180)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MinTouchTargetSize)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text("About this book", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = AarisColor.Muted,
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (description != null) {
                    Text(description, style = MaterialTheme.typography.bodyLarge, color = AarisColor.Muted)
                }
                if (fiction.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        fiction.tags.forEach { AarisTag(text = it) }
                    }
                }
                if (production.isNotEmpty()) MetaText(production.joinToString("  ·  "))
                if (downloads != null) {
                    MetaText(
                        text = buildString {
                            append("${downloads.downloaded} offline")
                            if (downloads.inFlight > 0) append("  ·  ${downloads.inFlight} in progress")
                            append("  ·  ${downloads.remaining} not downloaded")
                            if (downloads.bytes > 0) append("  ·  ${formatStorageSize(downloads.bytes)}")
                        },
                    )
                }
                if (following != null) {
                    MetaText(
                        if (following) "In your library. Unfollowing keeps this book on the server."
                        else "Follow this book to see it on Home.",
                    )
                }
            }
        }
    }
}
