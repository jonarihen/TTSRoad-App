package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.LibraryEndings
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.StoppedBook
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.endingDay
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.SectionHeader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Fetch the two bounded shelves only when requested. Notes never enter saved state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StoppedBooksSheet(
    ending: BookEnding,
    repository: TtsRoadRepository,
    onOpen: (FictionSummary) -> Unit,
    onPickedUp: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var owner by remember { mutableStateOf<SessionState?>(null) }
    var data by remember { mutableStateOf<LibraryEndings?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        busy = true
        error = null
        try {
            val current = repository.currentSession()
            val cache = ServiceLocator.libraryCache(context)
            val request = cache.beginStoppedBooksRequest()
            val shelves = repository.libraryEndings() ?: error("Stopped books are unavailable")
            if (!cache.rememberStoppedBooks(current, shelves, request)) {
                if (!current.isSameSession(repository.currentSession())) return@LaunchedEffect onDismiss()
                data = null
                error("Your shelf changed. Reload stopped books.")
            }
            owner = current
            data = shelves
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.userMessage("Could not load stopped books")
        } finally {
            busy = false
        }
    }

    fun act(id: Int, pickUp: Boolean) {
        val session = owner ?: return
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                if (!session.isSameSession(repository.currentSession())) return@launch onDismiss()
                if (pickUp) {
                    val result = repository.pickUpBook(id, owner = session)
                    check(result?.following == true && result.fictionId == id) { "Could not pick this book back up" }
                    if (!session.isSameSession(repository.currentSession())) return@launch onDismiss()
                    data = data?.withoutBook(ending, id)
                    onPickedUp(id)
                    // The server can fill the last visible spot from beyond its 100-book limit.
                    reload++
                } else {
                    val fiction = repository.chapters(id).fiction
                    if (!session.isSameSession(repository.currentSession())) return@launch onDismiss()
                    onOpen(fiction)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.userMessage(if (pickUp) "Could not pick this book back up" else "Could not open this book")
            } finally {
                busy = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AarisColor.BgRaise,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            SectionHeader(ending.title, actionLabel = "Close", onAction = onDismiss)
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { reload++ }, enabled = !busy) { Text("Retry") }
            }
            data?.let { shelves ->
                val books = shelves.books(ending)
                val total = shelves.totals[ending.wire] ?: books.size
                MetaText(
                    when {
                        books.isEmpty() -> "No books here"
                        total > books.size -> "Showing the latest ${books.size} of $total"
                        total == 1 -> "1 book"
                        else -> "$total books"
                    },
                    color = AarisColor.Muted,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(books, key = { it.memoryId }) { book ->
                        StoppedBookCard(book, busy, onOpen = { act(it, false) }, onPickUp = { act(it, true) })
                    }
                }
            } ?: if (busy) MetaText("Loading books…") else Unit
        }
    }
}

@Composable
internal fun StoppedBookCard(book: StoppedBook, busy: Boolean, onOpen: (Int) -> Unit, onPickUp: (Int) -> Unit) {
    AarisCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CoverThumb(book.coverImageUrl, book.title)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(book.title, style = MaterialTheme.typography.titleMedium, color = AarisColor.Ink)
                    book.author?.takeIf { it.isNotBlank() }?.let { Text(it, color = AarisColor.Muted) }
                    endingDay(book.updatedAt)?.let { MetaText(it, color = AarisColor.Dim) }
                }
            }
            book.note?.trim()?.takeIf { it.isNotEmpty() }?.let { Text(it, color = AarisColor.Muted) }
            val id = book.fictionId?.takeIf { book.onServer && it > 0 }
            if (id == null) {
                MetaText("Removed from the server", color = AarisColor.Muted)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onPickUp(id) }, enabled = !busy,
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) { Text("Pick back up") }
                    TextButton(onClick = { onOpen(id) }, enabled = !busy) { Text("Open book") }
                }
            }
        }
    }
}
