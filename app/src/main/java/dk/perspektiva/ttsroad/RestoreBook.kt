package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.ui.ErrorLine
import dk.perspektiva.ttsroad.ui.MetaText

/** Wait for the book and for the capabilities used by pending EPUB and cover actions. */
@Composable
internal fun RestoreBook(
    padding: PaddingValues,
    id: Int,
    discoveryFinished: Boolean,
    onLoaded: (FictionSummary) -> Unit,
) {
    val context = LocalContext.current
    val cache = remember { ServiceLocator.libraryCache(context) }
    val chapters by remember(id) { cache.chapters(id) }.collectAsStateWithLifecycle()
    val book by remember(id) { cache.chapterFiction(id) }.collectAsStateWithLifecycle()
    LaunchedEffect(id) { cache.ensureChapters(id) }
    LaunchedEffect(id, book, discoveryFinished) {
        if (!discoveryFinished) return@LaunchedEffect
        val row = book?.takeIf { it.id == id } ?: return@LaunchedEffect
        val shelf = cache.library.value.value?.fictions?.find { it.id == id }
            ?: cache.browseAll.value.value?.fictions?.find { it.id == id }
        onLoaded(if (shelf == null) row else row.copy(following = shelf.following, progress = row.progress ?: shelf.progress))
    }
    Column(Modifier.fillMaxWidth().padding(padding).padding(16.dp)) {
        if (book == null && chapters.error != null && !chapters.isRefreshing) {
            ErrorLine(requireNotNull(chapters.error))
            OutlinedButton(onClick = { cache.refreshChapters(id) }, shape = RectangleShape) { Text("RETRY") }
        } else {
            MetaText("Loading book…")
        }
    }
}
