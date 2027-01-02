package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.ChapterNotificationEntry
import dk.perspektiva.ttsroad.data.ChapterNotificationState
import dk.perspektiva.ttsroad.data.SessionState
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
import dk.perspektiva.ttsroad.ui.lastErrorDetailsFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

/** The whole list waits for one request. Only its originating control shows progress. */
private sealed interface NoticeAction {
    data class PlayNew(val book: String) : NoticeAction
    data class OpenBook(val book: String) : NoticeAction
    data class Play(val id: Int) : NoticeAction
    data class Open(val id: Int) : NoticeAction
    data class Retry(val id: Int) : NoticeAction
    data class Queue(val id: Int) : NoticeAction
    data class Dismiss(val id: Int) : NoticeAction
    data object Clear : NoticeAction
}

private enum class QueueOffer { Checking, Retry, Add, Added, View }

/**
 * The server moves repeat additions to the tail. Check membership again when returning
 * from the queue, where the listener could also have removed the chapter. Serialize
 * resume checks with a pending add so a late GET cannot undo its acknowledgement.
 */
private class NoticeQueue(private val repository: TtsRoadRepository) {
    private val request = Mutex()
    private var queued by mutableStateOf<Set<Int>?>(null)
    private var added by mutableStateOf<Set<Int>>(emptySet())
    private var failed by mutableStateOf(false)

    fun offer(chapterId: Int): QueueOffer = when {
        failed -> QueueOffer.Retry
        queued == null -> QueueOffer.Checking
        chapterId !in queued.orEmpty() -> QueueOffer.Add
        chapterId in added -> QueueOffer.Added
        else -> QueueOffer.View
    }

    suspend fun refresh(owner: SessionState?) = request.withLock {
        failed = false
        queued = null
        added = emptySet()
        try {
            val result = checkNotNull(repository.queue(owner = owner ?: repository.currentSession()))
            queued = result.items.mapTo(mutableSetOf()) { it.chapterId }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }

    suspend fun add(chapterId: Int, owner: SessionState) = request.withLock {
        if (offer(chapterId) != QueueOffer.Add) return@withLock
        val result = try {
            checkNotNull(repository.addToQueue(listOf(chapterId), owner = owner))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // If the connection dropped after the write, retry the read before another add.
            failed = true
            throw error
        }
        queued = result.items.mapTo(mutableSetOf()) { it.chapterId }
        check(chapterId in queued.orEmpty()) { "The server didn't add this chapter. Check that it's still playable." }
        added += chapterId
    }
}

private fun List<ChapterNotificationEntry>.readyIds() =
    filter { it.id > 0 && it.dismissible && it.presentation == ChapterNotificationState.Ready }.map { it.id }.toSet()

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
    onOpenQueue: (() -> Unit)? = null,
    owner: SessionState? = null,
    onOpenFiction: suspend (ChapterNotificationEntry) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val library by repository.currentCapabilities.collectAsStateWithLifecycle()
    var actionError by remember { mutableStateOf<String?>(null) }
    var failedPlay by remember(state) { mutableStateOf<Pair<List<ChapterNotificationEntry>, NoticeAction>?>(null) }
    var pending by remember { mutableStateOf<NoticeAction?>(null) }
    val idle = pending == null
    val narrow = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() < 360.dp }
    val largeText = LocalDensity.current.fontScale >= 1.4f
    var query by rememberSaveable { mutableStateOf("") }
    var readyOnly by rememberSaveable { mutableStateOf(false) }
    val savedList = rememberLazyListState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, state, state.pageGeneration, owner) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!state.hasOlderPages) return@repeatOnLifecycle
            val listOwner = owner ?: repository.currentSession()
            if (!listOwner.isSameSession(repository.currentSession())) return@repeatOnLifecycle
            val observed = state.loadOlder {
                repository.chapterNotifications(it, owner = listOwner)
            } ?: return@repeatOnLifecycle
            processChapterNotices(
                context, observed, listOwner, NewChapterSeenStore(context), NewChapterNotifier(context),
                complete = !state.hasOlderPages && observed.size == state.unread,
            ) { listOwner.isSameSession(repository.currentSession()) }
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
    // A routine notice poll can change the rows without changing the open book.
    // Read Up Next only on entering or resuming a playable detail with queue support.
    val queueBook = detail?.takeIf { book ->
        library.queue && onOpenQueue != null && book.playable.any { it.chapter.id > 0 }
    }?.key
    val queue = remember(state, repository, owner, queueBook) {
        queueBook?.let { NoticeQueue(repository) }
    }
    LaunchedEffect(lifecycle, queue) {
        if (queue != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { queue.refresh(owner) }
    }
    // Loading, retry and partial results must not clamp a restored position to the first page.
    // Once measured, keep the same list through later polls, including while they fetch older rows.
    val restoringScroll by remember(savedList) {
        derivedStateOf { savedList.layoutInfo.totalItemsCount == 0 && savedList.firstVisibleItemIndex > 0 }
    }
    val waitingForBook = selectedKey != null && detail == null && state.hasOlderPages
    val listState = if (!state.loadedOnce || waitingForBook || (state.hasOlderPages && restoringScroll)) {
        remember { LazyListState() }
    } else savedList
    val visible = groups.filter {
        (!readyOnly || it.playable.isNotEmpty()) && it.title.contains(query.trim(), ignoreCase = true)
    }
    // A poll can replace one ready update with another without changing the total.
    val readyCount = state.ready
    val readyIds = remember(rows) { rows.readyIds() }
    fun canClearReady() = selectedKey == null && state.hasClearable && !readyOnly && query.isBlank() &&
        readyIds.size == readyCount
    var confirmingClear by remember(readyCount, readyIds, canClearReady()) { mutableStateOf(false) }
    LaunchedEffect(actionError, listState) {
        if (actionError != null) listState.scrollToItem(0)
    }

    fun refresh() {
        if (pending != null || state.isLoading) return
        failedPlay = null
        actionError = null
        state.refreshRequest += 1
    }

    // Reserve the action before launch. A second tap can reach the old callbacks before
    // recomposition disables them, so check the live state here as well as in the controls.
    fun runAction(source: NoticeAction, action: suspend (SessionState) -> Unit) {
        if (pending != null) return
        pending = source
        actionError = null
        failedPlay = null
        scope.launch {
            try {
                // A stale row can survive until Compose sees the new sign-in. Never adopt
                // its replacement account, even when both libraries use the same IDs.
                val current = repository.currentSession()
                if (owner != null && !owner.isSameSession(current)) {
                    actionError = "Sign-in changed. Open New Chapters again."
                    return@launch
                }
                action(owner ?: current)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                actionError = error.userMessage("Could not update new chapters")
            } finally {
                pending = null
            }
        }
    }

    fun open(entry: ChapterNotificationEntry, source: NoticeAction) {
        runAction(source) {
            runCatching { onOpenFiction(entry) }
                .onFailure {
                    if (it is CancellationException) throw it
                    actionError = it.message ?: "Could not open that book"
                }
        }
    }

    // Awaited here rather than fired into another scope, so a failure lands on this screen as an
    // inline error instead of vanishing (#348).
    fun play(entries: List<ChapterNotificationEntry>, source: NoticeAction) {
        if (entries.isEmpty()) return
        runAction(source) {
            runCatching { onPlay(entries) }
                .onFailure {
                    if (it is CancellationException) throw it
                    failedPlay = entries.toList() to source
                    actionError = it.message ?: "Could not play that chapter"
                }
        }
    }

    fun retry() {
        val failed = failedPlay
        if (failed == null) {
            refresh()
            return
        }
        val (entries, source) = failed
        val current = state.rows.associateBy { it.id }
        val selected = entries.mapNotNull { old -> current[old.id]?.takeIf { it.alertTarget() == old.alertTarget() } }
        if (selected.size == entries.size) {
            play(selected, source)
        } else {
            // A refresh may have replaced some of the rows. Do not silently substitute
            // another episode or skip the beginning of a serial on a retry.
            failedPlay = null
            actionError = "These updates changed. Choose a chapter to play."
        }
    }

    // The account-wide endpoint clears anything ready when the server receives the request.
    // Send only the reviewed IDs. Other books may finish converting while the dialog is open.
    suspend fun dismissNotices(ids: Set<Int>, actionOwner: SessionState) {
        val removed = mutableSetOf<Int>()
        var failure: String? = null
        try {
            try {
                for (id in ids) {
                    if (!actionOwner.isSameSession(repository.currentSession())) return
                    try {
                        if (repository.dismissChapterNotification(id, actionOwner)) removed += id
                        else failure = "Could not dismiss that chapter"
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        failure = error.message ?: "Could not dismiss that chapter"
                    }
                }
            } finally {
                // Leaving this screen can cancel the next request. Keep the acknowledged
                // removals in the account's own list and its existing Android notification.
                state.removeNotices(removed)
                NewChapterNotifier(context).removeNotices(actionOwner, removed)
            }
            if (!actionOwner.isSameSession(repository.currentSession())) return
            failure?.let {
                actionError = if (ids.size == 1) it else "Cleared ${removed.size} of ${ids.size} updates. $it"
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            actionError = error.userMessage("Could not clear the ready chapters")
        } finally {
            // A closed connection can still mean the server applied the change.
            state.refreshRequest += 1
        }
    }

    fun clearReady(confirmed: Boolean = false) {
        if (pending != null || !canClearReady()) return
        if (state.ready != readyCount || state.rows.readyIds() != readyIds) return
        if (readyCount > 1 && !confirmed) {
            confirmingClear = true
            return
        }
        runAction(NoticeAction.Clear) { dismissNotices(readyIds, it) }
    }

    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            containerColor = AarisColor.BgRaise,
            title = { Text("Clear $readyCount ready updates?") },
            text = { Text("This clears the $readyCount ready updates shown across all books. New arrivals stay here. You can’t undo this.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmingClear = false
                    clearReady(confirmed = true)
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmingClear = false }) { Text("Cancel") } },
        )
    }

    val filterable = selectedKey == null && detail == null && (groups.size > 1 || readyOnly || query.isNotEmpty())
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val searching = filterable && (searchOpen || query.isNotEmpty())
    var focusSearch by remember { mutableStateOf(false) }
    val visibleError = actionError ?: state.pageError ?: state.error

    // Keep the summary and controls in the scrolling list. Even a small phone should
    // show several distinct books before the first swipe.
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // An action can fail at the very bottom of a long book. Put the notice before
        // even the cover so scrollToItem(0) always reveals the message and recovery.
        if (!state.isUnsupported && visibleError != null) {
            item(key = "notice-error") {
                Column {
                    Text(
                        text = visibleError,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    ErrorDetails(details = lastErrorDetailsFor(visibleError))
                    TextButton(
                        onClick = ::retry,
                        enabled = idle && (!state.isLoading || failedPlay != null),
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) {
                        Text(if (failedPlay == null) "Refresh" else "Retry Play")
                    }
                }
            }
        }
        if (detail != null && state.loadedOnce && !state.isUnsupported) {
            item(key = "book-${detail.key}") {
                BookUpdateHeader(
                    group = detail,
                    pending = pending,
                    playEnabled = idle && state.canPlayGroup,
                    onPlayNew = { play(detail.playable, NoticeAction.PlayNew(detail.key)) },
                    onOpen = { open(detail.entries.first(), NoticeAction.OpenBook(detail.key)) },
                )
            }
        }
        // The last dismissal can empty the selected book while other books still have notices.
        // In that case the account totals do not belong above this book's empty state.
        if (state.loadedOnce && rows.isNotEmpty() && (selectedKey == null || detail != null)) {
            item(key = "summary") {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val summary = when {
                            state.pageError != null -> "Some updates unavailable"
                            state.hasOlderPages -> "Loading older chapters…"
                            state.unread > rows.size -> "Showing ${rows.size} of ${state.unread} updates"
                            detail != null -> if (detail.entries.size > 1) "In reading order" else "1 update"
                            readyOnly || query.isNotBlank() -> "${visible.size} of ${groups.size} books"
                            else -> "${groups.size} ${if (groups.size == 1) "book" else "books"} · " +
                                "${rows.size} ${if (rows.size == 1) "update" else "updates"}"
                        }
                        Text(
                            text = summary,
                            style = if (detail == null) MaterialTheme.typography.titleMedium
                            else MaterialTheme.typography.bodyMedium,
                            color = if (detail == null) AarisColor.Ink else AarisColor.Muted,
                            modifier = Modifier.weight(1f),
                        )
                        if (filterable) {
                            IconButton(modifier = Modifier.size(MinTouchTargetSize), onClick = {
                                if (searching) query = ""
                                focusSearch = !searching
                                searchOpen = !searching
                            }) {
                                if (searching) Icon(Icons.Default.Close, contentDescription = "Close book search")
                                else Icon(Icons.Default.Search, contentDescription = "Find a book")
                            }
                        } else if (canClearReady()) {
                            ClearReadyButton(readyCount, pending) { clearReady() }
                        }
                        IconButton(
                            onClick = ::refresh,
                            enabled = idle && !state.isLoading,
                            modifier = Modifier.size(MinTouchTargetSize),
                        ) {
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
                            label = { Text("Find a book") },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    }
                    if (filterable) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            NoticeFilter(if (largeText) "All" else "All books", !readyOnly, narrow) { readyOnly = false }
                            NoticeFilter("Playable", readyOnly, narrow) { readyOnly = true }
                            // Clear is for the reviewed list, never a filtered view.
                            if (canClearReady()) {
                                ClearReadyButton(readyCount, pending) { clearReady() }
                            }
                        }
                    }
                    // A refresh should never add an extra list index ahead of the restored row.
                    if (state.isLoading) NoticeLoadingBar()
                }
            }
        } else if (state.isLoading) {
            item { NoticeLoadingBar() }
        }

        if (state.isUnsupported) {
            item {
                MetaText(
                    "This server can't tell the app about new chapters yet. Ask whoever set up your server to update it.",
                    color = AarisColor.Muted,
                )
            }
        } else {
            if (!state.loadedOnce && state.isLoading) {
                item { MetaText("Loading new chapters…", color = AarisColor.Muted) }
            } else if (!state.loadedOnce && state.error != null) {
                Unit
            } else if (waitingForBook) {
                item { MetaText("Looking for this book…", color = AarisColor.Muted) }
            } else if (rows.isEmpty() || (selectedKey != null && detail == null)) {
                item {
                    EmptyCard(
                        message = if (selectedKey != null) "No more updates for this book"
                        else chapterNotificationsEmptyNote(followsAnything = state.followsAnything != false),
                        actionLabel = "Refresh",
                        onAction = if (idle && !state.isLoading && visibleError == null) ::refresh else null,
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
                    BookUpdateCard(
                        group = book,
                        pending = pending,
                        narrow = narrow,
                        playEnabled = idle && state.canPlayGroup,
                        onPlayNew = { play(book.playable, NoticeAction.PlayNew(book.key)) },
                        onOpen = { if (pending == null) onSelectBook(book.key) },
                    )
                }
            } else {
                items(detail.entries, key = { it.id }) { entry ->
                    val chapterId = entry.chapter.id
                    val offer = if (entry.playable && chapterId > 0) queue?.offer(chapterId) else null
                    NewChapterRow(
                        entry = entry,
                        pending = pending,
                        // Awaited here rather than fired into another scope, so a failure lands
                        // on this screen as an inline error instead of vanishing (#348).
                        onPlay = { play(listOf(entry), NoticeAction.Play(entry.id)) },
                        onOpen = { open(entry, NoticeAction.Open(entry.id)) },
                        queueOffer = offer,
                        onQueue = if (offer != null && queue != null && onOpenQueue != null) {
                            {
                                runAction(NoticeAction.Queue(entry.id)) { actionOwner ->
                                    if (offer != queue.offer(chapterId)) return@runAction
                                    when (offer) {
                                        QueueOffer.Checking -> Unit
                                        QueueOffer.Retry -> queue.refresh(actionOwner)
                                        QueueOffer.View, QueueOffer.Added -> onOpenQueue()
                                        QueueOffer.Add -> queue.add(chapterId, actionOwner)
                                    }
                                }
                            }
                        } else null,
                        // The same route as "Convert again" on the fiction screen (#350), offered
                        // only on a row whose chapter actually failed: a stalled row can also be an
                        // excluded chapter, which the server answers with a 409.
                        onRetry = if (library.chapterMaintenance && entry.canRetryConversion) {
                            {
                                runAction(NoticeAction.Retry(entry.id)) { actionOwner ->
                                    runCatching { repository.retryChapter(entry.chapter.id, owner = actionOwner) }
                                        .onSuccess { result ->
                                            if (result == null) {
                                                actionError = "This server cannot retry conversions"
                                            } else {
                                                state.refreshRequest += 1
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
                                }
                            }
                        } else {
                            null
                        },
                        onDismiss = {
                            runAction(NoticeAction.Dismiss(entry.id)) { dismissNotices(setOf(entry.id), it) }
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
private fun NoticeLoadingBar() {
    LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth(),
        color = AarisColor.Accent,
        trackColor = AarisColor.Line,
    )
}

@Composable
private fun NoticeFilter(label: String, active: Boolean, narrow: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = if (narrow) 8.dp else 16.dp),
        colors = ButtonDefaults.textButtonColors(
            containerColor = if (active) AarisColor.Accent.copy(alpha = 0.16f) else AarisColor.BgRaise,
            contentColor = if (active) AarisColor.Accent else AarisColor.Muted,
        ),
        modifier = Modifier.heightIn(min = MinTouchTargetSize).semantics { selected = active },
    ) { Text(label) }
}

@Composable
private fun NoticeProgress() {
    CircularProgressIndicator(
        modifier = Modifier.size(20.dp).testTag("notice-progress"),
        color = AarisColor.Accent,
        strokeWidth = 2.dp,
    )
}

@Composable
private fun ClearReadyButton(count: Int, pending: NoticeAction?, onClear: () -> Unit) {
    TextButton(
        onClick = onClear,
        enabled = pending == null,
        contentPadding = PaddingValues(horizontal = 8.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = AarisColor.Muted),
        modifier = Modifier.heightIn(min = MinTouchTargetSize),
    ) {
        if (pending == NoticeAction.Clear) {
            NoticeProgress()
            Spacer(Modifier.width(6.dp))
        }
        Text("Clear $count ready")
    }
}

/** The jacket, title and counts open the book's updates. Only the circle starts playback. */
@Composable
private fun BookUpdateCard(
    group: NewChapterGroup,
    pending: NoticeAction?,
    narrow: Boolean,
    playEnabled: Boolean,
    onPlayNew: () -> Unit,
    onOpen: () -> Unit,
) {
    val largeText = LocalDensity.current.fontScale >= 1.4f
    val playing = pending == NoticeAction.PlayNew(group.key)
    AarisCard(
        modifier = Modifier.fillMaxWidth().testTag("new-chapter-group")
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                enabled = pending == null,
                role = Role.Button,
                onClickLabel = "View chapters for ${group.title}",
                onClick = onOpen,
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UpdateJacket(group, compact = true)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 18.sp, lineHeight = 22.sp),
                        color = AarisColor.Ink,
                        maxLines = if (largeText || narrow) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!largeText) UpdateSummary(group)
                }
                if (!largeText) BookUpdateAction(group, playEnabled, playing, onPlayNew)
            }
            // With large text, use the whole row under the jacket for the status counts.
            if (largeText) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        UpdateSummary(group)
                    }
                    BookUpdateAction(group, playEnabled, playing, onPlayNew)
                }
            }
        }
    }
}

@Composable
private fun BookUpdateAction(group: NewChapterGroup, enabled: Boolean, playing: Boolean, onPlayNew: () -> Unit) {
    if (group.playable.isNotEmpty()) {
        NoticePlayButton(
            label = "Play new chapters of ${group.title}",
            enabled = enabled,
            playing = playing,
            onClick = onPlayNew,
        )
    } else {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = AarisColor.Muted,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun UpdateJacket(group: NewChapterGroup, compact: Boolean) {
    CoverFill(
        imageUrl = group.entries.first().fiction.coverImageUrl,
        fallback = group.title,
        modifier = Modifier.width(if (compact) 56.dp else 88.dp).aspectRatio(2f / 3f),
    )
}

/** A selected book gets a single queue action in reading order. One notice already has Play. */
@Composable
private fun BookUpdateHeader(
    group: NewChapterGroup,
    pending: NoticeAction?,
    playEnabled: Boolean,
    onPlayNew: () -> Unit,
    onOpen: () -> Unit,
) {
    val multiple = group.entries.size > 1
    val largeText = LocalDensity.current.fontScale >= 1.4f
    Column(
        modifier = Modifier.fillMaxWidth().testTag("new-chapter-group"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable(
                    enabled = pending == null,
                    role = Role.Button,
                    onClickLabel = "Open ${group.title}",
                    onClick = onOpen,
                )
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UpdateJacket(group, compact = !multiple || largeText)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = AarisColor.Ink,
                    modifier = Modifier.semantics { heading() },
                )
                if (multiple && !largeText) UpdateSummary(group)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Open book", style = MaterialTheme.typography.labelLarge, color = AarisColor.Accent)
                    if (pending == NoticeAction.OpenBook(group.key)) NoticeProgress()
                    else Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = AarisColor.Accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        if (multiple && largeText) UpdateSummary(group)
        if (multiple && group.playable.isNotEmpty()) {
            Button(
                onClick = onPlayNew,
                enabled = playEnabled,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .semantics { onClick(label = "Play new chapters of ${group.title}", action = null) },
                colors = ButtonDefaults.buttonColors(containerColor = AarisColor.Accent, contentColor = AarisColor.Bg),
            ) {
                if (pending == NoticeAction.PlayNew(group.key)) NoticeProgress()
                else Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Play new", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun UpdateSummary(group: NewChapterGroup) {
    MetaText(group.chapterLabel, color = AarisColor.Muted)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (group.ready > 0) UpdateCount("${group.ready} ready", AarisColor.Accent)
        if (group.waiting > 0) UpdateCount("${group.waiting} waiting", AarisColor.Muted)
        if (group.stalled > 0) UpdateCount("${group.stalled} stalled", AarisColor.Warning)
        if (group.hasBacklog) MetaText("Backlog")
    }
}

@Composable
private fun UpdateCount(label: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun NoticePlayButton(label: String, enabled: Boolean, playing: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(MinTouchTargetSize).semantics { contentDescription = label },
    ) {
        Box(
            modifier = Modifier.size(40.dp).background(
                if (enabled) AarisColor.Accent.copy(alpha = .14f) else AarisColor.BgHover,
                CircleShape,
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (playing) NoticeProgress()
            else Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = if (enabled) AarisColor.Accent else AarisColor.Disabled,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** Many serials put the number in the chapter title. Avoid showing that prefix twice. */
private fun ChapterNotificationEntry.noticeStatus(): String {
    val prefix = chapterNumberText(chapter.chapterNumber)?.let { "Chapter $it" } ?: chapter.title
    val inTitle = chapter.title.equals(prefix, ignoreCase = true) ||
        chapter.title.startsWith("$prefix ", ignoreCase = true) ||
        chapter.title.startsWith("$prefix:", ignoreCase = true)
    val label = detailLabel()
    return if (inTitle) label.removePrefix("$prefix  ·  ").replaceFirstChar { it.uppercase() } else label
}

@Composable
private fun NewChapterRow(
    entry: ChapterNotificationEntry,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    queueOffer: QueueOffer?,
    onQueue: (() -> Unit)?,
    pending: NoticeAction?,
    onRetry: (() -> Unit)? = null,
) {
    val enabled = pending == null
    AarisCard(
        modifier = Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = "Open ${entry.fiction.title}",
                onClick = onOpen,
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (entry.kind == "backlog") {
                AarisTag("Backlog alert", color = AarisColor.Accent)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val body = entry.notificationBody()
                    Text(body, style = MaterialTheme.typography.titleMedium, color = AarisColor.Ink)
                    if (body != entry.chapter.title) {
                        Text(
                            entry.chapter.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AarisColor.Muted,
                        )
                    }
                    MetaText(
                        text = entry.noticeStatus(),
                        color = when (entry.presentation) {
                            ChapterNotificationState.Ready -> AarisColor.Accent
                            ChapterNotificationState.Stalled -> AarisColor.Warning
                            else -> AarisColor.Muted
                        },
                    )
                }
                if (pending == NoticeAction.Open(entry.id)) NoticeProgress()
                // The server sets playable and dismissible independently, including on backlog alerts.
                if (entry.playable) {
                    NoticePlayButton(
                        label = "Play ${entry.chapter.title} from ${entry.fiction.title}",
                        enabled = enabled,
                        playing = pending == NoticeAction.Play(entry.id),
                        onClick = onPlay,
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (onQueue != null && queueOffer != null) {
                    if (queueOffer == QueueOffer.Added) MetaText("Added to queue", color = AarisColor.Accent)
                    TextButton(
                        onClick = onQueue,
                        enabled = enabled && queueOffer != QueueOffer.Checking,
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) {
                        Text(
                            when (queueOffer) {
                                QueueOffer.Checking -> "Checking queue…"
                                QueueOffer.Retry -> "Retry queue"
                                QueueOffer.View, QueueOffer.Added -> "View queue"
                                QueueOffer.Add -> if (pending == NoticeAction.Queue(entry.id)) "Adding…" else "Add to queue"
                            },
                        )
                    }
                }
                if (onRetry != null) {
                    TextButton(
                        onClick = onRetry,
                        enabled = enabled,
                        colors = ButtonDefaults.textButtonColors(contentColor = AarisColor.Warning),
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) {
                        Text(if (pending == NoticeAction.Retry(entry.id)) "Retrying…" else "Convert again")
                    }
                }
                if (entry.dismissible) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = enabled,
                        colors = ButtonDefaults.textButtonColors(contentColor = AarisColor.Muted),
                        modifier = Modifier.heightIn(min = MinTouchTargetSize)
                            .semantics { onClick(label = "Dismiss ${entry.chapter.title}", action = null) },
                    ) {
                        Text(if (pending == NoticeAction.Dismiss(entry.id)) "Dismissing…" else "Dismiss")
                    }
                }
                if (!entry.playable || entry.presentation != ChapterNotificationState.Ready ||
                    entry.chapter.status == "error" || entry.chapter.status == "converting"
                ) {
                    ErrorDetails(details = entry.rawStateDetail())
                }
            }
        }
    }
}
