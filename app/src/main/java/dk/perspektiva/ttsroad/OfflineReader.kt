package dk.perspektiva.ttsroad

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.download.ChapterDownloadState

/** The probe runs only for visible rows and the player when discovery has no answer. */
@Composable
internal fun canReadPinned(
    repository: TtsRoadRepository,
    chapterId: Int,
    downloadState: ChapterDownloadState? = null,
): Boolean {
    val resolved by repository.currentCapabilitiesResolved.collectAsStateWithLifecycle()
    if (resolved) return false
    var pinned by remember(repository, chapterId, downloadState) { mutableStateOf(false) }
    LaunchedEffect(repository, chapterId, downloadState) {
        pinned = repository.offlineReaderAvailable(chapterId)
    }
    return pinned
}
