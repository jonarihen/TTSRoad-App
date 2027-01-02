package dk.perspektiva.ttsroad.media

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.download.offlineLabel
import dk.perspektiva.ttsroad.download.offlineListening
import kotlinx.coroutines.withTimeoutOrNull

internal const val WidgetControllerHint = "dk.perspektiva.ttsroad.widget.controller"
internal const val WidgetPlaybackStartWaitMs = 7_000L

/** Only a widget has a short-lived binding. Leave the download index its full wait and keep
 * 1.5 seconds for disk reads and handing the queue to the player before that binding goes away. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun MediaSession.ControllerInfo.resumeDeadlineMs(): Long =
    if (uid == android.os.Process.myUid() && connectionHints.getBoolean(WidgetControllerHint)) {
        WidgetPlaybackStartWaitMs - DownloadIndexWaitMs - 1_500L
    } else ResumeDeadlineMs

/**
 * Read where to resume only once the offline progress backlog has had its chance (#314).
 *
 * On a cold start from the car or a headset, the service's start-up flush and the resume's library
 * read used to run with no order between them. When the read won, playback resumed at the server's
 * older position, and the first 15s tick then recorded that older position for the same chapter —
 * and because the pending store keeps one entry per chapter, it replaced the newer queued one, which
 * was lost for good.
 *
 * [flush] is serialised behind any flush already running, so this simply waits its turn. A flush
 * that cannot send (offline, capabilities unknown) leaves the queue intact and the read goes ahead:
 * there is then nothing newer the server could have been told.
 */
internal suspend fun <T> afterPendingProgress(flush: suspend () -> Unit, read: suspend () -> T): T {
    flush()
    return read()
}

/** What to do about a resume the server could not be asked about (#327). */
internal sealed interface OfflineResume {
    /** Consecutive downloaded audio, in the same order as the offline estimate. */
    data class Play(val items: List<MediaItem>, val startPositionMs: Long) : OfflineResume

    /** Nothing on this phone to play. [message] says so in words a driver can act on. */
    data class Unavailable(val message: String) : OfflineResume
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PlaybackRequestFailure(val sessionError: SessionError) : Exception(sessionError.message)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun OfflineResume.Unavailable.asRequestFailure(): PlaybackRequestFailure =
    PlaybackRequestFailure(SessionError(SessionError.ERROR_IO, message))

private const val OfflineGap = "offline_gap"
internal const val OfflineGapChapterId = "offline_gap_chapter_id"

internal fun MediaItem.withOfflineGap(chapter: ChapterSummary?): MediaItem {
    if (chapter == null) return this
    val extras = mediaMetadata.extras?.let(::Bundle) ?: Bundle()
    extras.putInt(OfflineGapChapterId, chapter.resolvedChapterId)
    extras.putString(OfflineGap, "Chapter ${chapter.offlineLabel} is not downloaded. Reconnect or choose another downloaded chapter.")
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}

/** Reconnecting may have appended more chapters before this item finished. */
internal fun Player.offlineStopMessage(): String? =
    if (playbackState == Player.STATE_ENDED && !hasNextMediaItem()) {
        currentMediaItem?.mediaMetadata?.extras?.getString(OfflineGap)
    } else null

/** Positions have already been merged with this account's pending saves and dated note. */
internal fun offlineResume(
    chapter: ChapterSummary,
    fiction: FictionSummary?,
    serverUrl: String?,
    downloads: Map<String, ChapterDownload>,
    chapters: List<ChapterSummary>,
): OfflineResume {
    val index = chapters.indexOfFirst { it.resolvedChapterId == chapter.resolvedChapterId }
    val rows = if (index < 0) listOf(chapter) else listOf(chapter) + chapters.drop(index + 1)
    val plan = offlineListening(rows, downloads, chapter.resolvedChapterId)
    val items = mutableListOf<MediaItem>()
    if (plan != null && plan.start.resolvedChapterId == chapter.resolvedChapterId) {
        for (row in plan.available) {
            val item = TtsRoadMediaItems.chapter(row, fiction, serverUrl) ?: break
            items.add(item)
        }
    }
    if (items.isEmpty() || plan == null) {
        val title = chapter.resolvedTitle.takeIf { it.isNotBlank() } ?: "the last chapter"
        return OfflineResume.Unavailable("Can't reach the server, and \"$title\" is not downloaded")
    }
    val gap = plan.available.getOrNull(items.size) ?: plan.gap
    items[items.lastIndex] = items.last().withOfflineGap(gap)
    return OfflineResume.Play(items, (chapter.startPositionSeconds * 1000).toLong())
}

/**
 * Run [online]; if it has not answered within [deadlineMs], or answers nothing, run [offline] (#483).
 *
 * A null from [online] means the network could not build a queue, which is what an offline resume
 * is for too. [offline] may throw to say why nothing can play.
 */
internal suspend fun <T : Any> withinResumeDeadline(
    deadlineMs: Long,
    online: suspend () -> T?,
    offline: suspend () -> T?,
): T? = withTimeoutOrNull(deadlineMs) { online() } ?: offline()

/**
 * The chapter list for a resume: the server's, or [saved] when that fails and [allowSaved] (#483).
 *
 * Resume passes false so that offline it falls to the downloaded-chapter path instead of building
 * a streaming queue from a saved list (#486) whose audio cannot be fetched.
 */
internal suspend fun <T : Any> chaptersOrSaved(
    allowSaved: Boolean,
    fetch: suspend () -> T?,
    saved: suspend () -> T?,
): T? = fetch() ?: if (allowSaved) saved() else null
