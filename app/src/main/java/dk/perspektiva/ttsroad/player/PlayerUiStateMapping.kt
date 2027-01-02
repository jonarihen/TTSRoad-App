package dk.perspektiva.ttsroad.player

import androidx.media3.common.C
import androidx.media3.common.Player
import dk.perspektiva.ttsroad.media.OfflineGapChapterId
import dk.perspektiva.ttsroad.media.TtsRoadMediaIds
import dk.perspektiva.ttsroad.media.canGrowFictionQueue
import dk.perspektiva.ttsroad.media.offlineStopMessage

/**
 * The [Player] → [PlayerUiState] mapping, pulled out of [PlaybackController] so it can be tested.
 *
 * This runs once a second for the whole time anything is playing, and it is the only thing standing
 * between what the player reports and what the screen says — a wrong branch here is a wrong scrubber
 * for an eight-hour night. The controller around it is a [androidx.media3.session.MediaController]
 * connection and a coroutine scope, neither of which can be meaningfully faked; this part is pure
 * and is where the decisions actually are.
 */

internal class QueueSnapshot {
    private var cached: List<QueueItem>? = null

    fun onEvents(events: Player.Events) {
        if (events.contains(Player.EVENT_TIMELINE_CHANGED) ||
            events.contains(Player.EVENT_MEDIA_METADATA_CHANGED)
        ) {
            invalidate()
        }
    }

    fun invalidate() {
        cached = null
    }

    fun queueOf(player: Player): List<QueueItem> = cached ?: buildQueue(player).also { cached = it }
}

/**
 * The queue as the UI shows it.
 *
 * A chapter whose metadata carries no usable title falls back to its 1-based position rather than
 * rendering an empty row — a blank line in the chapter sheet is indistinguishable from a bug.
 */
internal fun buildQueue(player: Player): List<QueueItem> {
    val count = player.mediaItemCount
    if (count <= 0) return emptyList()
    return (0 until count).map { i ->
        val item = player.getMediaItemAt(i)
        QueueItem(
            mediaId = item.mediaId,
            title = item.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
                ?: "Chapter ${i + 1}",
        )
    }
}

/**
 * Whether "next chapter" can be offered: either the queue already holds a successor, or the
 * session advertises next for a fiction queue that the service can grow on demand.
 */
internal fun canRequestNextChapter(player: Player): Boolean = player.hasNextMediaItem() ||
    (player.currentMediaItem?.mediaMetadata?.extras?.getInt("fiction_id", 0)?.let { it > 0 } == true &&
        player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))

// A failed stream is IDLE throughout automatic recovery. A single-fiction queue can also be
// waiting at ENDED while the service polls for a late chapter. Neither clock should advance,
// but both playback requests must remain cancellable. A planned offline gap always stops.
internal val Player.waitingForAudio: Boolean
    get() {
        if (!playWhenReady || isPlaying) return false
        val item = currentMediaItem ?: return false
        return when (playbackState) {
            Player.STATE_BUFFERING, Player.STATE_READY -> true
            Player.STATE_IDLE -> playerError != null
            Player.STATE_ENDED -> item.mediaMetadata.extras?.containsKey(OfflineGapChapterId) != true &&
                canGrowFictionQueue()
            else -> false
        }
    }

// Duration may be unknown, and a paused chapter can be in its last second. Only Media3 knows
// whether a tap should resume the current queue or take the normal replay path.
internal val Player.pausedForResume: Boolean
    get() = !playWhenReady && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

/**
 * Map the player's current state onto the UI state, given an already-resolved [queue].
 *
 * [queue] is passed in rather than derived so the caller can reuse a cached list.
 */
internal fun playerUiStateOf(player: Player, queue: List<QueueItem>): PlayerUiState {
    val metadata = player.currentMediaItem?.mediaMetadata
    // Reconnect clears the warning once the queue grows. The ended item is still the
    // completed chapter, so Resume must continue to point at its successor until a seek.
    val stoppedBefore = metadata?.extras?.getInt(OfflineGapChapterId)?.takeIf {
        it > 0 && player.playbackState == Player.STATE_ENDED && player.playerError == null
    }
    // An unknown duration arrives as C.TIME_UNSET, which is Long.MIN_VALUE. Letting that reach the
    // scrubber would render a negative-width bar, so an unknown or non-positive duration is 0.
    val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
    return PlayerUiState(
        title = metadata?.title?.toString()?.takeIf { it.isNotBlank() } ?: "Nothing playing",
        fictionTitle = metadata?.albumTitle?.toString(),
        // Extras survive the binder (unlike the item's local configuration, which the controller
        // strips), so this is available on the UI side and not only in the service.
        fictionId = metadata?.extras?.getInt("fiction_id")?.takeIf { it > 0 },
        coverImageUrl = metadata?.artworkUri?.toString(),
        isPlaying = player.isPlaying,
        waitingForAudio = player.waitingForAudio,
        waitingDescription = if (player.playbackState == Player.STATE_ENDED) "Waiting for next chapter" else "Buffering",
        pausedForResume = player.pausedForResume,
        hasMedia = player.currentMediaItem != null,
        // Media3 can briefly report a negative position around a seek or a discontinuity.
        positionMs = player.currentPosition.coerceAtLeast(0L),
        durationMs = duration,
        bufferedPercentage = player.bufferedPercentage,
        speed = player.playbackParameters.speed,
        queue = queue,
        currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
        hasNext = canRequestNextChapter(player),
        hasPrevious = player.hasPreviousMediaItem(),
        error = player.playerError?.let(::playbackErrorMessage) ?: player.offlineStopMessage(),
        offlineGapChapterId = stoppedBefore?.let { missing ->
            queue.getOrNull(player.currentMediaItemIndex + 1)?.let { TtsRoadMediaIds.chapterId(it.mediaId) } ?: missing
        },
        errorDetails = player.playerError?.let(::playbackErrorDetails),
    )
}
