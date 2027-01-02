package dk.perspektiva.ttsroad.player

import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.ChaptersResponse
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SavedBook
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.download.downloadedRun
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException

/** Resolve the entire replacement before changing playback. A failed jump leaves the queue alone. */
internal data class MomentPlayback(
    val fiction: FictionSummary,
    val chapters: List<ChapterSummary>,
    val chapterId: Int,
    val positionMs: Long,
    val gap: ChapterSummary? = null,
)

internal suspend fun reloadMoment(
    target: HistorySnapshot,
    connected: Boolean,
    load: suspend (Int) -> ChaptersResponse,
    saved: suspend (Int) -> SavedBook?,
    downloads: suspend () -> Map<String, ChapterDownload>,
): MomentPlayback {
    val response = if (connected) {
        try {
            // A captive or stalled connection should still reach the local copy.
            withTimeoutOrNull(12_000L) { load(target.fictionId) }
        } catch (failure: HttpException) {
            if (failure.code() == 404 || failure.code() == 410) {
                error("This book is no longer available. Choose another book from Home.")
            }
            // A reverse proxy can answer while the server behind it is down.
            if (failure.code() < 500) throw failure
            null
        } catch (_: IOException) {
            // Wi-Fi can be connected while the server is unreachable.
            null
        }
    } else null
    if (response != null) {
        val playable = response.chapters.filter { it.audio != null && !it.excluded }
        check(response.fiction.id == target.fictionId && playable.any { it.resolvedChapterId == target.chapterId }) {
            "This chapter is no longer available. Open the book to choose another chapter."
        }
        return MomentPlayback(response.fiction, playable, target.chapterId, target.positionMs)
    }
    val book = saved(target.fictionId)?.takeIf { it.fiction.id == target.fictionId }
        ?: error("No saved book details. Reconnect and open this book, then try again.")
    val run = book.downloadedRun(downloads(), target.chapterId)
        ?: error("This chapter is not downloaded. Reconnect or choose a saved chapter in On this phone.")
    return MomentPlayback(book.fiction, run.available, target.chapterId, target.positionMs, run.gap)
}

/**
 * Online, seek to [snap] in the loaded queue when possible. A queue built while streaming can
 * still contain unavailable chapters when disconnected, so validate the local run first.
 *
 * Returns null on success, or a message for the listener. The reload can fail — the server
 * unreachable in the morning, a fiction since removed — and a swallowed failure used to leave an
 * empty player with no word of why (#341). The callers keep their sheet or banner up and offer a
 * retry instead.
 */
suspend fun jumpBackTo(
    snap: HistorySnapshot,
    seekInQueue: (mediaId: String, positionMs: Long) -> Boolean,
    connected: Boolean,
    reload: suspend (HistorySnapshot) -> Boolean,
): String? {
    if (connected && seekInQueue(snap.mediaId, snap.positionMs)) return null
    if (snap.fictionId <= 0 || snap.chapterId <= 0) return "This moment can no longer be reloaded"
    return try {
        if (reload(snap)) null else "Could not start playback of ${snap.title}"
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        "Could not load ${snap.fictionTitle ?: snap.title}: ${failure.message ?: "server unreachable"}"
    }
}
