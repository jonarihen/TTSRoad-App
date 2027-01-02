package dk.perspektiva.ttsroad.media

import androidx.media3.common.MediaItem
import androidx.media3.session.SessionError
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.LibraryResponse
import dk.perspektiva.ttsroad.download.ChapterDownload

/**
 * Framework playFromMediaId may return only the ID from a browse result. Remember its book
 * for this session, without retaining chapter text, playback URLs or a stale position.
 * A fresh chapter list still decides whether the selection can play.
 */
internal class BrowsedChapters {
    private val books = mutableMapOf<Int, Int>()

    fun remember(items: List<MediaItem>) {
        items.forEach { item ->
            val id = item.mediaId.takeIf { it.startsWith(TtsRoadMediaIds.ChapterPrefix) }
                ?.let(TtsRoadMediaIds::chapterId)?.takeIf { it > 0 } ?: return@forEach
            val book = item.mediaMetadata.extras?.getInt("fiction_id") ?: return@forEach
            if (book > 0) books[id] = book
        }
    }

    fun clear() = books.clear()

    fun book(item: MediaItem, chapterId: Int): Int? {
        books[chapterId]?.let { return it }
        for (extras in listOfNotNull(item.mediaMetadata.extras, item.requestMetadata.extras)) {
            if (extras.getInt("chapter_id", chapterId) != chapterId) continue
            extras.getInt("fiction_id").takeIf { it > 0 }?.let { return it }
        }
        return null
    }
}

internal data class CarSelection(
    val fictionId: Int? = null,
    val chapterId: Int? = null,
    val query: String? = null,
)

internal fun BrowsedChapters.selection(item: MediaItem): CarSelection? {
    item.requestMetadata.searchQuery?.takeIf { it.isNotBlank() }?.let { return CarSelection(query = it) }
    val id = item.mediaId
    TtsRoadMediaIds.playableFictionId(id)?.takeIf { it > 0 }?.let { return CarSelection(it) }
    val chapter = when {
        id.startsWith(TtsRoadMediaIds.ChapterPrefix) -> TtsRoadMediaIds.chapterId(id)
        id.isEmpty() -> item.mediaMetadata.extras?.getInt("chapter_id")?.takeIf { it > 0 }
            ?: item.requestMetadata.extras?.getInt("chapter_id")
        else -> null
    }?.takeIf { it > 0 } ?: return null
    return CarSelection(book(item, chapter), chapter)
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun selectionFailure(message: String) =
    PlaybackRequestFailure(SessionError(SessionError.ERROR_INVALID_STATE, message))

/** A confirmed removal is different from a timeout, even if an old download still exists. */
internal fun Throwable.bookUnavailable(): Boolean =
    this is retrofit2.HttpException && code() in setOf(401, 403, 404, 410)

internal fun ChapterSummary.availableIn(downloads: Map<String, ChapterDownload>): Boolean {
    val record = downloads[TtsRoadMediaIds.chapter(resolvedChapterId)] ?: return false
    return record.state.isAvailableOffline &&
        (record.fictionId == 0 || resolvedFictionId == 0 || record.fictionId == resolvedFictionId)
}

internal fun LibraryResponse.playableOffline(downloads: Map<String, ChapterDownload>) = copy(
    continueListening = continueListening.filter { it.availableIn(downloads) },
    recentChapters = recentChapters.filter { it.availableIn(downloads) },
)

/** Filtering the folder must never remove a gap from the playback queue's source list. */
internal fun PlaybackBook.browseRows(
    serverUrl: String,
    downloads: Map<String, ChapterDownload>,
): List<MediaItem> {
    fun row(chapter: ChapterSummary): MediaItem? {
        if (offline && !chapter.availableIn(downloads)) return null
        return TtsRoadMediaItems.chapter(chapter, fiction, serverUrl)
    }
    val rows = chapters.mapNotNull(::row)
    val first = resume?.let(::row) ?: return rows
    return listOf(TtsRoadMediaItems.resumeRow(fiction.id, first)) + rows
}
