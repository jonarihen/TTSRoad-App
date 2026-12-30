package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.serverClockLabel
import dk.perspektiva.ttsroad.download.chapterIn
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.player.remainingMsAtSpeed
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.ThinProgress
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun ShelfHeading(title: String, onRefresh: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )
        IconButton(onClick = onRefresh, modifier = Modifier.size(MinTouchTargetSize)) {
            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = AarisColor.Muted)
        }
    }
}

@Composable
internal fun EmptyLibrary(onBrowse: () -> Unit) {
    AarisCard {
        val illustrationHeight = if (LocalDensity.current.fontScale > 1.4f) 84.dp else 146.dp
        BookJacket("The first chapter", Modifier.fillMaxWidth().height(illustrationHeight))
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Start your library", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(
                "Choose a book and start listening. Your place will be saved here.",
                style = MaterialTheme.typography.bodyMedium,
                color = AarisColor.Muted,
            )
            Button(onClick = onBrowse, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
                Text(FindSomethingLabel)
            }
        }
    }
}

/** A replay starts at the beginning even when the last saved position was at the very end. */
internal fun ChapterSummary.homeTimeLabel(): String? {
    if (startPositionSeconds > 0.0) {
        val remaining = playback?.remainingLabel?.takeIf { it.isNotBlank() }
            ?: resolvedRemainingSeconds?.takeIf { it.isFinite() && it > 0.0 }?.let(::serverClockLabel)
        if (remaining != null) return "$remaining left"
    }
    return audioDurationLabel?.takeIf { it.isNotBlank() }
        ?: audioDuration?.takeIf { it.isFinite() && it > 0.0 }?.let(::serverClockLabel)
}

private val ChapterSummary.heard: Float?
    get() {
        val duration = audioDuration?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        return (startPositionSeconds / duration).takeIf { it.isFinite() && it > 0.0 }?.toFloat()?.coerceAtMost(1f)
    }

internal data class LiveChapterProgress(val openPlayer: Boolean, val fraction: Float?, val timeLabel: String?)

/** Match both IDs. A paused queue can be ahead of the last save or rewound all the way to zero. */
internal fun ChapterSummary.liveProgress(player: PlayerUiState): LiveChapterProgress? {
    if (!player.hasMedia || resolvedFictionId <= 0 || resolvedChapterId <= 0 ||
        player.chapterIn(resolvedFictionId) != resolvedChapterId ||
        (!player.canPause && !player.canResumePaused(this))
    ) return null

    // The stream may still be loading. Use its known length from the shelf, never the saved position.
    val duration = player.durationMs.takeIf { it > 0L }
        ?: audioDuration?.takeIf { it.isFinite() && it > 0.0 }?.let { (it * 1000).toLong() }?.takeIf { it > 0L }
    return LiveChapterProgress(
        openPlayer = player.canPause,
        fraction = duration?.let { (player.positionMs.toFloat() / it).coerceIn(0f, 1f) },
        timeLabel = duration?.let {
            val left = remainingMsAtSpeed(player.positionMs, it, player.speed)
            "${serverClockLabel(left / 1000.0)} left"
        },
    )
}

/** At narrow widths the action moves below the cover so neither the time nor Resume is squeezed. */
@Composable
internal fun ContinueHero(
    chapter: ChapterSummary,
    fiction: FictionSummary?,
    onOpenFiction: () -> Unit,
    onResume: () -> Unit,
    playback: StateFlow<PlayerUiState>? = null,
    onOpenPlayer: () -> Unit = onResume,
) {
    val title = fiction?.title ?: chapter.resolvedFictionTitle
    val gradient = Brush.linearGradient(
        listOf(lerp(AarisColor.BgRaise, AarisColor.Accent, 0.15f), AarisColor.BgRaise),
    )
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(gradient)
            .clickable(enabled = fiction != null, role = Role.Button, onClickLabel = "Open book", onClick = onOpenFiction)
            .heightIn(min = 196.dp)
            .padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        val largeText = LocalDensity.current.fontScale > 1.25f
        val stacked = maxWidth < 308.dp || largeText
        val width = when {
            largeText -> 54.dp
            stacked -> 76.dp
            else -> 114.dp
        }
        val hasChapterTitle = title != null && title != chapter.resolvedTitle
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (stacked) 12.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverFill(
                    imageUrl = fiction?.coverImageUrl ?: chapter.resolvedCoverUrl,
                    fallback = title ?: chapter.resolvedTitle,
                    modifier = Modifier.width(width).aspectRatio(0.7f).shadow(7.dp, MaterialTheme.shapes.small),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title ?: chapter.resolvedTitle,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = if (stacked) 18.sp else 21.sp,
                            lineHeight = if (stacked) 22.sp else 25.sp,
                        ),
                        color = AarisColor.Ink,
                        maxLines = if (stacked) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hasChapterTitle && !largeText) {
                        Spacer(Modifier.height(4.dp))
                        ContinueChapterTitle(chapter)
                    }
                    if (!stacked) {
                        Spacer(Modifier.height(12.dp))
                        ContinueAction(chapter, onResume, playback, onOpenPlayer)
                    }
                }
            }
            if (hasChapterTitle && largeText) ContinueChapterTitle(chapter)
            if (stacked) {
                // Keep the bar and its button together, independent of the spacing between rows.
                Column { ContinueAction(chapter, onResume, playback, onOpenPlayer) }
            }
        }
    }
}

@Composable
private fun ContinueChapterTitle(chapter: ChapterSummary) {
    Text(
        text = chapter.resolvedTitle,
        style = MaterialTheme.typography.bodyMedium,
        color = AarisColor.Muted,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ContinueAction(
    chapter: ChapterSummary,
    onResume: () -> Unit,
    playback: StateFlow<PlayerUiState>?,
    onOpenPlayer: () -> Unit,
) {
    // Only this control reads the ticking position. Keep the cover, shelf and title out of it.
    val state = playback?.collectAsStateWithLifecycle()
    val live = remember(chapter, state) { derivedStateOf { state?.value?.let(chapter::liveProgress) } }.value
    val open = live?.openPlayer == true
    val heard = if (live == null) chapter.heard else live.fraction
    val timeLabel = if (live == null) chapter.homeTimeLabel() else live.timeLabel
    heard?.let {
        ThinProgress(it, Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = if (open) onOpenPlayer else onResume,
            enabled = open || chapter.audio != null,
            modifier = Modifier.heightIn(min = MinTouchTargetSize),
            contentPadding = PaddingValues(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        ) {
            if (open) {
                Icon(painterResource(R.drawable.ic_headphones), contentDescription = null, modifier = Modifier.size(22.dp))
            } else {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(4.dp))
            Text(when {
                open -> "Open player"
                live != null || chapter.startPositionSeconds > 0.0 -> "Resume"
                else -> "Play"
            })
        }
        timeLabel?.let { MetaText(it) }
    }
}

/** A single book gets one compact row. Multiple books can scroll all the way to the screen edge. */
@Composable
private fun <T> Shelf(
    items: List<T>,
    key: (Int, T) -> String,
    state: LazyListState = rememberLazyListState(),
    content: @Composable (T, Boolean) -> Unit,
) {
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(items, key = key) { _, item ->
            if (items.size == 1) {
                Box(Modifier.fillParentMaxWidth()) { content(item, true) }
            } else {
                content(item, false)
            }
        }
    }
}

@Composable
internal fun HorizontalChapterRail(
    chapters: List<ChapterSummary>,
    fictionForChapter: (ChapterSummary) -> FictionSummary?,
    keyPrefix: String,
    onOpenFiction: (FictionSummary) -> Unit,
) {
    Shelf(
        items = chapters,
        key = { index, chapter -> "$keyPrefix-${chapter.resolvedChapterId}-${chapter.resolvedFictionId}-$index" },
    ) { chapter, single ->
        val fiction = fictionForChapter(chapter)
        ChapterTile(
            chapter = chapter,
            fiction = fiction,
            onOpenFiction = { fiction?.let(onOpenFiction) },
            single = single,
        )
    }
}

@Composable
internal fun HorizontalFictionRail(
    fictions: List<FictionSummary>,
    onOpenFiction: (FictionSummary) -> Unit,
    state: LazyListState = rememberLazyListState(),
) {
    Shelf(
        items = fictions,
        key = { index, fiction -> "fiction-${fiction.id}-$index" },
        state = state,
    ) { fiction, single ->
        FictionTile(fiction, single, onClick = { onOpenFiction(fiction) })
    }
}

/** A chapter opens its book. The only control that starts audio directly on Home is Resume. */
@Composable
internal fun ChapterTile(
    chapter: ChapterSummary,
    fiction: FictionSummary?,
    onOpenFiction: () -> Unit,
    single: Boolean = false,
) {
    val book = fiction?.title ?: chapter.resolvedFictionTitle
    ShelfTile(
        single = single,
        title = book ?: chapter.resolvedTitle,
        imageUrl = fiction?.coverImageUrl ?: chapter.resolvedCoverUrl,
        heard = chapter.heard,
        enabled = fiction != null,
        onClick = onOpenFiction,
    ) {
        if (book != null) MetaText(chapter.resolvedTitle, maxLines = 2)
        chapter.homeTimeLabel()?.let { MetaText(it, color = AarisColor.Dim) }
    }
}

@Composable
private fun FictionTile(fiction: FictionSummary, single: Boolean, onClick: () -> Unit) {
    ShelfTile(
        single = single,
        title = fiction.title,
        imageUrl = fiction.coverImageUrl,
        heard = fiction.progress?.remainingFraction?.let { 1.0 - it }
            ?.takeIf { it.isFinite() && it > 0.0 }?.toFloat(),
        enabled = true,
        onClick = onClick,
    ) {
        fiction.author?.takeIf(String::isNotBlank)?.let { MetaText(it, maxLines = 1) }
        MetaText(
            text = "${fiction.doneChapters}/${fiction.totalChapters} ready",
            color = AarisColor.Dim,
            modifier = Modifier.semantics {
                contentDescription = spokenTileMeta(null, fiction.doneChapters, fiction.totalChapters)
            },
        )
    }
}

@Composable
private fun ShelfTile(
    single: Boolean,
    title: String,
    imageUrl: String?,
    heard: Float?,
    enabled: Boolean,
    onClick: () -> Unit,
    metadata: @Composable () -> Unit,
) {
    val largeText = LocalDensity.current.fontScale > 1.3f
    val openBook = Modifier.clickable(enabled = enabled, role = Role.Button, onClickLabel = "Open book", onClick = onClick)
    if (single) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(AarisColor.BgRaise)
                .then(openBook)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverFill(imageUrl, title, Modifier.width(58.dp).aspectRatio(0.7f))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                metadata()
                if (heard != null) ThinProgress(heard, Modifier.fillMaxWidth().padding(top = 4.dp))
            }
            if (enabled && !largeText) {
                Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = AarisColor.Muted)
            }
        }
        return
    }

    Column(
        Modifier.width(if (largeText) 164.dp else 128.dp)
            .clip(MaterialTheme.shapes.small)
            .then(openBook),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).clip(MaterialTheme.shapes.small)) {
            CoverFill(imageUrl, title, Modifier.fillMaxSize())
            if (heard != null) ThinProgress(heard, Modifier.fillMaxWidth().align(Alignment.BottomCenter))
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            minLines = 2,
            maxLines = if (largeText) 3 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        metadata()
    }
}
