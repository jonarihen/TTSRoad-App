package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.ChapterNotificationEntry
import dk.perspektiva.ttsroad.data.ChapterNotificationState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.canRetryConversion
import dk.perspektiva.ttsroad.data.chapterNotificationsEmptyNote
import dk.perspektiva.ttsroad.data.chapterNumberText
import dk.perspektiva.ttsroad.data.detailLabel
import dk.perspektiva.ttsroad.data.notificationBody
import dk.perspektiva.ttsroad.data.presentation
import dk.perspektiva.ttsroad.data.rawStateDetail
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.AarisTag
import dk.perspektiva.ttsroad.ui.ErrorDetails
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.ThinProgress
import dk.perspektiva.ttsroad.ui.labelCase
import dk.perspektiva.ttsroad.ui.lastErrorDetailsFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import retrofit2.HttpException

/**
 * New chapters on the serials you follow, from pulled to playable (#175).
 *
 * The screen holds two things that look alike and mean opposite things — a chapter that is coming
 * and one that has arrived — so every row states which it is rather than relying on colour.
 *
 * A converting row offers **no** Dismiss. The server answers 409 to that request, and a control
 * that cannot succeed is worse than no control: the notice is the only record that the chapter is
 * on its way, which is exactly what somebody would be trying to clear.
 */
@Composable
internal fun NewChaptersScreen(
    padding: PaddingValues,
    state: NewChaptersState,
    repository: TtsRoadRepository,
    onPlay: suspend (List<ChapterNotificationEntry>) -> Unit,
    onSelectBook: (String) -> Unit,
    selectedKey: String? = null,
    onOpenFiction: suspend (ChapterNotificationEntry) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val library by repository.currentCapabilities.collectAsStateWithLifecycle()
    var actionError by remember { mutableStateOf<String?>(null) }
    var busyId by remember { mutableStateOf<Int?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var readyOnly by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, state, state.pageGeneration) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            state.loadOlder { repository.chapterNotifications(it) }
        }
    }
    val rows = state.rows
    val groups = remember(rows) { newChapterGroups(rows) }
    // A lone notice needs no intervening list. Keep the overview when a filter is active.
    val detail = when {
        selectedKey != null -> groups.firstOrNull { it.key == selectedKey }
        rows.size == 1 && !state.hasOlderPages && query.isEmpty() && !readyOnly -> groups.single()
        else -> null
    }
    val visible = groups.filter {
        (!readyOnly || it.playable.isNotEmpty()) && it.title.contains(query.trim(), ignoreCase = true)
    }
    val clearable = selectedKey == null && state.hasClearable && !clearing
    LaunchedEffect(actionError) {
        if (actionError != null) listState.scrollToItem(0)
    }

    fun refresh() {
        state.refreshRequest += 1
    }

    fun open(entry: ChapterNotificationEntry) {
        scope.launch {
            actionError = null
            runCatching { onOpenFiction(entry) }
                .onFailure {
                    if (it is CancellationException) throw it
                    actionError = it.message ?: "Could not open that book"
                }
        }
    }

    // Awaited here rather than fired into another scope, so a failure lands on this screen as an
    // inline error instead of vanishing (#348).
    fun play(entries: List<ChapterNotificationEntry>) {
        if (busyId != null || entries.isEmpty()) return
        val entry = entries.first()
        scope.launch {
            busyId = entry.id
            actionError = null
            runCatching { onPlay(entries) }
                .onFailure {
                    if (it is CancellationException) throw it
                    actionError = it.message ?: "Could not play that chapter"
                }
            busyId = null
        }
    }

    fun clearReady() {
        if (!clearable) return
        scope.launch {
            clearing = true
            actionError = null
            try {
                if (!repository.dismissReadChapterNotifications()) {
                    actionError = "Could not clear the ready chapters"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                actionError = failure.message ?: "Could not clear the ready chapters"
            } finally {
                clearing = false
                // The poller owns the badge and seen set as well as this list.
                refresh()
            }
        }
    }

    val filterable = selectedKey == null && detail == null && (groups.size > 1 || readyOnly || query.isNotEmpty())
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val searching = filterable && (searchOpen || query.isNotEmpty())
    var focusSearch by remember { mutableStateOf(false) }

    // Keep the summary and controls in the scrolling list. Even a small phone should
    // show several distinct books before the first swipe.
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.loadedOnce && rows.isNotEmpty()) {
            item(key = "summary") {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val summary = when {
                            state.pageError != null -> "Some updates unavailable"
                            state.hasOlderPages -> "Loading older chapters…"
                            state.unread > rows.size -> "Showing ${rows.size} of ${state.unread} updates"
                            selectedKey != null -> "In reading order"
                            readyOnly || query.isNotBlank() -> "${visible.size} of ${groups.size} books"
                            else -> "${groups.size} ${if (groups.size == 1) "book" else "books"} · " +
                                "${rows.size} ${if (rows.size == 1) "update" else "updates"}"
                        }
                        MetaText(summary, modifier = Modifier.weight(1f))
                        if (filterable) {
                            IconButton(onClick = {
                                if (searching) query = ""
                                focusSearch = !searching
                                searchOpen = !searching
                            }) {
                                if (searching) Icon(Icons.Default.Close, contentDescription = "Close book search")
                                else Icon(Icons.Default.Search, contentDescription = "Find a book")
                            }
                        } else if (clearable) {
                            TextButton(onClick = ::clearReady) { Text(labelCase("Clear ${state.ready} ready")) }
                        }
                        IconButton(onClick = ::refresh, enabled = !state.isLoading) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = AarisColor.Accent)
                        }
                    }
                    if (searching) {
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(focusSearch) {
                            if (focusSearch) {
                                focus.requestFocus()
                                focusSearch = false
                            }
                        }
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            label = { Text(labelCase("Find a book")) },
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    }
                    if (filterable) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            val colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AarisColor.Accent.copy(alpha = 0.14f),
                                selectedLabelColor = AarisColor.Accent,
                            )
                            FilterChip(
                                selected = !readyOnly,
                                onClick = { readyOnly = false },
                                label = { Text(labelCase("All books")) },
                                colors = colors,
                                shape = RectangleShape,
                            )
                            FilterChip(
                                selected = readyOnly,
                                onClick = { readyOnly = true },
                                label = { Text(labelCase("Playable")) },
                                colors = colors,
                                shape = RectangleShape,
                            )
                            // The server clears the whole account. Never imply it only applies
                            // to one search result or the currently selected book.
                            if (clearable && !readyOnly && query.isBlank()) {
                                TextButton(
                                    onClick = ::clearReady,
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) { MetaText("Clear ${state.ready} ready") }
                            }
                        }
                    }
                }
            }
        }

        if (state.isLoading) {
            item { ThinProgress(fraction = 1f, modifier = Modifier.fillMaxWidth(), height = 2.dp) }
        }

        if (state.isUnsupported) {
            item {
                MetaText(
                    "This server can't tell the app about new chapters yet. Ask whoever set up your server to update it.",
                    color = AarisColor.Muted,
                )
            }
        } else {
            val visibleError = actionError ?: state.pageError ?: state.error
            visibleError?.let {
                item {
                    Column {
                        Text(it, color = MaterialTheme.colorScheme.error)
                        ErrorDetails(details = lastErrorDetailsFor(it))
                        TextButton(onClick = { actionError = null; refresh() }, enabled = !state.isLoading) {
                            Text(labelCase("Retry"))
                        }
                    }
                }
            }

            if (!state.loadedOnce && state.isLoading) {
                item { MetaText("Loading new chapters…", color = AarisColor.Muted) }
            } else if (!state.loadedOnce && state.error != null) {
                Unit
            } else if (selectedKey != null && detail == null) {
                item {
                    MetaText(
                        if (state.hasOlderPages) "Looking for this book…" else "No more updates for this book",
                        color = AarisColor.Muted,
                    )
                }
            } else if (rows.isEmpty()) {
                item {
                    MetaText(
                        chapterNotificationsEmptyNote(followsAnything = state.followsAnything != false),
                        color = AarisColor.Muted,
                    )
                }
            } else if (detail == null) {
                if (visible.isEmpty()) {
                    item {
                        EmptyCard("No matching books", "Reset filters") {
                            query = ""
                            readyOnly = false
                        }
                    }
                }
                items(visible, key = { "group-${it.key}" }) { book ->
                    BookNotices(
                        group = book,
                        detail = false,
                        busy = busyId != null || state.hasOlderPages,
                        onPlayNew = { play(book.playable) },
                        onOpen = { onSelectBook(book.key) },
                    )
                }
            } else {
                item(key = "book-${detail.key}") {
                    BookNotices(
                        group = detail,
                        detail = true,
                        busy = busyId != null || state.hasOlderPages,
                        onPlayNew = { play(detail.playable) },
                        onOpen = { open(detail.entries.first()) },
                    )
                }
                items(detail.entries, key = { it.id }) { entry ->
                    NewChapterRow(
                        entry = entry,
                        busy = busyId == entry.id,
                        // Awaited here rather than fired into another scope, so a failure lands
                        // on this screen as an inline error instead of vanishing (#348).
                        onPlay = { play(listOf(entry)) },
                        onOpen = { open(entry) },
                        // The same route as "Convert again" on the fiction screen (#350), offered
                        // only on a row whose chapter actually failed: a stalled row can also be an
                        // excluded chapter, which the server answers with a 409.
                        onRetry = if (library.chapterMaintenance && entry.canRetryConversion) {
                            {
                                scope.launch {
                                    busyId = entry.id
                                    actionError = null
                                    runCatching { repository.retryChapter(entry.chapter.id) }
                                        .onSuccess { result ->
                                            if (result == null) {
                                                actionError = "This server cannot retry conversions"
                                            } else {
                                                refresh()
                                            }
                                        }
                                        .onFailure {
                                            if (it is CancellationException) throw it
                                            actionError = if ((it as? HttpException)?.code() == 409) {
                                                "That chapter is already converting, or is excluded"
                                            } else {
                                                it.userMessage("Could not retry that chapter")
                                            }
                                        }
                                    busyId = null
                                }
                            }
                        } else {
                            null
                        },
                        onDismiss = {
                            scope.launch {
                                busyId = entry.id
                                actionError = null
                                runCatching { repository.dismissChapterNotification(entry.id) }
                                    .onSuccess { dismissed ->
                                        if (dismissed) refresh() else actionError = "Could not dismiss that chapter"
                                    }
                                    .onFailure {
                                        if (it is CancellationException) throw it
                                        actionError = it.message ?: "Could not dismiss that chapter"
                                    }
                                busyId = null
                            }
                        },
                    )
                }
            }
        }
    }
}

/** A card represents a book, even when it has hundreds of new chapters. */
internal class NewChapterGroup(val key: String, val title: String, val entries: List<ChapterNotificationEntry>) {
    val playable = entries.filter { it.playable }
    val ready = entries.count { it.presentation == ChapterNotificationState.Ready }
    val stalled = entries.count { it.presentation == ChapterNotificationState.Stalled }
    val waiting = entries.size - ready - stalled
    val hasBacklog = entries.any { it.kind == "backlog" }
    val chapterLabel: String = run {
        val numbers = entries.mapNotNull { it.chapter.chapterNumber }
        val count = entries.size
        val first = chapterNumberText(numbers.minOrNull())
        val last = chapterNumberText(numbers.maxOrNull())
        when {
            count == 1 && first != null -> "Chapter $first"
            count == 1 -> "1 update"
            first != null && first != last && numbers.size == count -> "$count updates · Ch. $first–$last"
            else -> "$count updates"
        }
    }
}

/** Most recently updated book first. Chapters inside each book follow reading order. */
internal fun newChapterGroups(rows: List<ChapterNotificationEntry>): List<NewChapterGroup> =
    rows.groupBy { if (it.fiction.id > 0) "id:${it.fiction.id}" else "title:${it.fiction.title}" }
        .map { (key, entries) ->
            val ordered = entries.sortedWith(
                compareBy<ChapterNotificationEntry> { it.chapter.chapterNumber ?: Double.MAX_VALUE }
                    .thenBy { it.chapter.id },
            )
            NewChapterGroup(key, entries.first().fiction.title, ordered)
        }

@Composable
private fun BookNotices(
    group: NewChapterGroup,
    detail: Boolean,
    busy: Boolean,
    onPlayNew: () -> Unit,
    onOpen: () -> Unit,
) {
    val fiction = group.entries.first().fiction
    // A single row already shows status, title and actions. Leave room for them on small phones.
    if (detail && group.entries.size == 1) {
        AarisCard(modifier = Modifier.fillMaxWidth().testTag("new-chapter-group"), onClick = onOpen) {
            Row(
                Modifier.fillMaxWidth().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverThumb(fiction.coverImageUrl, group.title, size = 48)
                Column(modifier = Modifier.weight(1f)) {
                    Text(group.title, style = MaterialTheme.typography.titleMedium, color = AarisColor.Ink)
                    MetaText("Open book", color = AarisColor.Accent)
                }
            }
        }
        return
    }
    if (!detail) {
        AarisCard(
            modifier = Modifier.fillMaxWidth().testTag("new-chapter-group")
                .semantics { onClick(label = "View chapters for ${group.title}", action = null) },
            onClick = onOpen,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverThumb(fiction.coverImageUrl, group.title, size = 56)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            group.title,
                            modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.titleMedium,
                            color = AarisColor.Ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = AarisColor.Muted,
                        )
                    }
                    MetaText(group.chapterLabel)
                    StatusCounts(group)
                }
                if (group.playable.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onPlayNew,
                        enabled = !busy,
                        shape = RectangleShape,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = MinTouchTargetSize)
                            .semantics { onClick(label = "Play new chapters of ${group.title}", action = null) },
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = if (busy) AarisColor.Muted else AarisColor.Accent)
                            MetaText("Play new", color = if (busy) AarisColor.Muted else AarisColor.Accent)
                        }
                    }
                }
            }
        }
        return
    }

    AarisCard(
        modifier = Modifier.fillMaxWidth().testTag("new-chapter-group"),
        onClick = onOpen,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CoverThumb(fiction.coverImageUrl, group.title, size = 76)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(group.title, style = MaterialTheme.typography.titleLarge, color = AarisColor.Ink)
                    MetaText(group.chapterLabel)
                    StatusCounts(group)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (group.playable.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onPlayNew,
                        enabled = !busy,
                        shape = RectangleShape,
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) { Text(labelCase("Play new")) }
                }
                TextButton(onClick = onOpen, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
                    Text(labelCase("Open book"))
                }
            }
        }
    }
}

@Composable
private fun StatusCounts(group: NewChapterGroup) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (group.ready > 0) MetaText("${group.ready} ready", color = AarisColor.Accent)
        if (group.waiting > 0) MetaText("${group.waiting} waiting")
        if (group.stalled > 0) MetaText("${group.stalled} stalled", color = AarisColor.Warning)
        if (group.hasBacklog) MetaText("Backlog")
    }
}

@Composable
private fun NewChapterRow(
    entry: ChapterNotificationEntry,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    busy: Boolean = false,
    onRetry: (() -> Unit)? = null,
) {
    AarisCard(modifier = Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (entry.kind == "backlog") {
                AarisTag("Backlog alert", color = AarisColor.Accent)
            }
            val body = entry.notificationBody()
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = AarisColor.Ink,
            )
            if (body != entry.chapter.title) {
                Text(
                    entry.chapter.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = AarisColor.Muted,
                )
            }
            MetaText(
                entry.detailLabel(),
                color = when (entry.presentation) {
                    ChapterNotificationState.Ready -> AarisColor.Accent
                    ChapterNotificationState.Stalled -> AarisColor.Warning
                    else -> AarisColor.Muted
                },
            )
            // Only a chapter with audio offers Play, and only the server's own `dismissible` offers
            // Dismiss. Neither is inferred from the state name.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onRetry != null) {
                    OutlinedButton(
                        onClick = onRetry,
                        enabled = !busy,
                        shape = RectangleShape,
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) { Text(if (busy) labelCase("Working") else labelCase("Convert again")) }
                }
                if (entry.playable) {
                    OutlinedButton(
                        onClick = onPlay,
                        enabled = !busy,
                        shape = RectangleShape,
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) { Text(if (busy) labelCase("Working") else labelCase("Play")) }
                }
                if (entry.dismissible) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !busy,
                        shape = RectangleShape,
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) { Text(if (busy) labelCase("Working") else labelCase("Dismiss")) }
                }
                ErrorDetails(details = entry.rawStateDetail())
            }
        }
    }
}
