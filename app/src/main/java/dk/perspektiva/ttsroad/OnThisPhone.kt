package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SavedBook
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.download.FictionDownloads
import dk.perspektiva.ttsroad.download.OfflineListening
import dk.perspektiva.ttsroad.download.chapterIn
import dk.perspektiva.ttsroad.download.downloadedRun
import dk.perspektiva.ttsroad.download.downloadsByFiction
import dk.perspektiva.ttsroad.download.offlineLabel
import dk.perspektiva.ttsroad.download.savedChapterCount
import dk.perspektiva.ttsroad.download.shelfRun
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisChoiceRow
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** This shelf is driven by finished downloads, independent of the followed shelf and Browse. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OnThisPhone(
    session: SessionState,
    playerState: PlayerUiState,
    openBook: (FictionSummary) -> Unit,
    openPlayer: () -> Unit,
) {
    val context = LocalContext.current
    val downloads = remember { ServiceLocator.offlineDownloads(context) }
    val state by downloads.downloads.collectAsStateWithLifecycle()
    val groups = remember(state) { downloadsByFiction(state) }
    if (groups.isEmpty()) return
    var open by remember(session) { mutableStateOf(false) }
    AarisCard(Modifier.fillMaxWidth()) {
        DestinationRow(
            "On this phone", "${savedChapterCount(groups.sumOf { it.chapterIds.size })} downloaded",
            R.drawable.ic_download, onClick = { open = true },
        )
    }
    if (!open) return
    val ids = groups.map { it.fictionId }.filter { it > 0 }
    val books by produceState<List<SavedBook>?>(null, session, ids) {
        value = ServiceLocator.libraryCache(context).savedBooks(session, ids)
    }
    val scope = rememberCoroutineScope()
    var starting by remember { mutableStateOf<Int?>(null) }
    var failed by remember { mutableStateOf<Int?>(null) }
    ModalBottomSheet(
        onDismissRequest = { open = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AarisColor.Bg,
    ) {
        SavedBookShelf(
            books = books, groups = groups, downloads = state, starting = starting, failed = failed,
            playerState = playerState,
            speed = { bookSpeed(it) },
            openBook = { open = false; openBook(it) },
            play = { book, plan ->
                if (starting != null) return@SavedBookShelf
                if (playerState.canPause && playerState.chapterIn(book.fiction.id) == plan.start.resolvedChapterId) {
                    open = false
                    openPlayer()
                    return@SavedBookShelf
                }
                starting = book.fiction.id
                failed = null
                scope.launch {
                    // A cleanup can remove a file while this sheet is open.
                    val run = book.downloadedRun(downloads.downloads.value, plan.start.resolvedChapterId)
                    val installed = try {
                        run != null && ServiceLocator.playbackController(context).playQueue(
                            chapters = run.available,
                            startChapterId = run.start.resolvedChapterId,
                            fiction = book.fiction,
                            expectedSession = session,
                            offlineGap = run.gap,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        false
                    } finally {
                        starting = null
                    }
                    if (installed) {
                        open = false
                        openPlayer()
                    } else {
                        failed = book.fiction.id
                    }
                }
            },
        )
    }
}

@Composable
internal fun SavedBookShelf(
    books: List<SavedBook>?,
    groups: List<FictionDownloads>,
    downloads: Map<String, ChapterDownload>,
    starting: Int? = null,
    failed: Int? = null,
    playerState: PlayerUiState = PlayerUiState(),
    speed: @Composable (Int) -> Float = { 1f },
    openBook: (FictionSummary) -> Unit,
    play: (SavedBook, OfflineListening) -> Unit,
) {
    val stopped = books.orEmpty().count { it.ending != null }
    var showStopped by remember(stopped) { mutableStateOf(false) }
    val visible = books.orEmpty().filter { (it.ending != null) == showStopped }.sortedBy { it.fiction.title.lowercase() }
    val byId = remember(groups) { groups.associateBy { it.fictionId } }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("On this phone", style = MaterialTheme.typography.headlineSmall)
                if (stopped > 0) {
                    AarisChoiceRow(
                        options = listOf(false, true),
                        selected = showStopped,
                        label = { if (it) "Stopped ($stopped)" else "Listening" },
                        onSelect = { showStopped = it },
                    )
                }
                when {
                    books == null -> MetaText("Loading saved books…")
                    groups.size > books.size -> MetaText("Some downloads need book details. Reconnect and open Downloads in Settings.")
                    visible.isEmpty() -> MetaText("Your downloaded books are under Stopped.")
                }
            }
        }
        items(visible, key = { it.fiction.id }) { book ->
            val group = byId[book.fiction.id] ?: return@items
            val current = playerState.chapterIn(book.fiction.id)
            val live = current?.let { id ->
                book.chapters.firstOrNull { it.resolvedChapterId == id }?.liveProgress(playerState)
            }
            val preferred = current.takeIf { live != null }
            val plan = remember(book, group, downloads, preferred) {
                preferred?.let { book.downloadedRun(downloads, it) } ?: book.shelfRun(downloads, group.chapterIds)
            }
            AarisCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CoverFill(book.fiction.coverImageUrl, book.fiction.title, Modifier.size(60.dp, 86.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(book.fiction.title, style = MaterialTheme.typography.titleMedium)
                            MetaText("${savedChapterCount(group.chapterIds.size)} downloaded")
                            book.ending?.let { MetaText(it.title, color = AarisColor.Warning) }
                            if (plan != null) {
                                val position = playerState.positionMs.takeIf { preferred == plan.start.resolvedChapterId }
                                MetaText(plan.description(speed(book.fiction.id), position))
                            } else {
                                MetaText("Reconnect and refresh this book to play its downloads.")
                            }
                        }
                    }
                    if (failed == book.fiction.id) {
                        MetaText("Could not play this download. Open the book to check its saved chapters.", color = AarisColor.Danger)
                    }
                    if (plan != null && book.ending == null) {
                        val chapter = if ((plan.start.displayNumber ?: plan.start.chapterNumber) != null) {
                            "chapter ${plan.start.offlineLabel}"
                        } else plan.start.resolvedTitle
                        Button(
                            onClick = { play(book, plan) },
                            enabled = starting == null,
                            modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
                        ) {
                            Text(
                                when {
                                    starting == book.fiction.id -> "Starting…"
                                    preferred == plan.start.resolvedChapterId && playerState.canPause -> "Open player"
                                    preferred == plan.start.resolvedChapterId -> "Resume $chapter"
                                    else -> "Play from $chapter"
                                },
                            )
                        }
                    }
                    TextButton(
                        onClick = { openBook(book.fiction) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
                    ) { Text("Open book") }
                }
            }
        }
    }
}
