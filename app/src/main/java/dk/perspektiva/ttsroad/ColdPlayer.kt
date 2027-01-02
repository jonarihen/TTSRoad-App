package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.serverClockLabel
import dk.perspektiva.ttsroad.player.historyAccountKeys
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.widget.NowPlayingSnapshot
import dk.perspektiva.ttsroad.widget.NowPlayingStore
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException

/** A widget intent names a destination, never an account, a book, or a request to start audio. */
internal fun NowPlayingSnapshot.belongsTo(session: SessionState): Boolean =
    session.isLoggedIn && ownerKey != null && ownerKey in historyAccountKeys(session) && fictionId > 0 && chapterId > 0

internal suspend fun lastHeardBook(
    id: Int,
    connected: Boolean,
    load: suspend (Int) -> FictionSummary,
    saved: suspend (Int) -> FictionSummary?,
): FictionSummary? {
    val live = if (connected) {
        try {
            withTimeoutOrNull(12_000L) { load(id) }
        } catch (_: IOException) {
            null
        } catch (failure: HttpException) {
            // A reverse proxy can answer while the server behind it is down.
            if (failure.code() < 500) throw failure
            null
        }
    } else null
    return (live ?: saved(id))?.takeIf { it.id == id }
}

@Composable
internal fun ColdPlayer(
    padding: PaddingValues,
    repository: TtsRoadRepository,
    canJumpBack: Boolean,
    onOpenBook: (FictionSummary) -> Unit,
    onHistory: () -> Unit,
    onHome: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val note by produceState<NowPlayingSnapshot?>(null, repository) {
        val snapshot = withContext(Dispatchers.IO) { NowPlayingStore(context).read() }
        value = snapshot?.takeIf { it.belongsTo(repository.currentSession()) }
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    ColdPlayerBody(
        padding = padding, note = note, canJumpBack = canJumpBack, busy = busy, error = error,
        onHistory = onHistory, onHome = onHome,
        onOpen = { target ->
            if (busy) return@ColdPlayerBody
            busy = true
            error = null
            scope.launch {
                try {
                    val session = repository.currentSession()
                    if (!target.belongsTo(session)) return@launch
                    val book = lastHeardBook(
                        id = target.fictionId,
                        connected = context.getSystemService(android.net.ConnectivityManager::class.java)?.activeNetwork != null,
                        load = { repository.chapters(it, asSession = session).fiction },
                        saved = { ServiceLocator.libraryCache(context).savedBooks(session, listOf(it)).singleOrNull()?.fiction },
                    )
                    if (!session.isSameSession(repository.currentSession())) return@launch
                    if (book != null) onOpenBook(book)
                    else error = "This book is not saved on your phone. Reconnect and try again."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = "This book is unavailable. Try again or choose another book from Home."
                } finally {
                    busy = false
                }
            }
        },
    )
}

@Composable
internal fun ColdPlayerBody(
    padding: PaddingValues,
    note: NowPlayingSnapshot?,
    canJumpBack: Boolean,
    busy: Boolean,
    error: String?,
    onOpen: (NowPlayingSnapshot) -> Unit,
    onHistory: () -> Unit,
    onHome: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AarisCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (note != null) {
                    MetaText("Last heard")
                    Text(note.fictionTitle ?: note.chapterTitle, style = MaterialTheme.typography.headlineSmall)
                    if (note.fictionTitle != null) Text(note.chapterTitle)
                    MetaText("Stopped at ${serverClockLabel(note.positionMs.coerceAtLeast(0L) / 1000.0)}")
                    Button(
                        onClick = { onOpen(note) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
                    ) { Text(if (busy) "Opening…" else "Open book") }
                } else {
                    Text("Choose where to listen", style = MaterialTheme.typography.headlineSmall)
                }
                error?.let { MetaText(it, color = AarisColor.Danger) }
                if (canJumpBack) {
                    OutlinedButton(
                        onClick = onHistory,
                        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
                    ) { Text("Jump back") }
                }
                OutlinedButton(
                    onClick = onHome,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
                ) { Text("Open Home") }
            }
        }
    }
}
