package dk.perspektiva.ttsroad.media

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import dk.perspektiva.ttsroad.data.PlaybackPreferences
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.SessionStore
import dk.perspektiva.ttsroad.notificationSessionKey
import dk.perspektiva.ttsroad.player.PendingProgress
import dk.perspektiva.ttsroad.player.PendingProgressStore
import dk.perspektiva.ttsroad.player.PlaybackHistoryStore
import dk.perspektiva.ttsroad.player.PlayedMarks
import dk.perspektiva.ttsroad.player.PlayedThreshold
import dk.perspektiva.ttsroad.player.historyAccountKeys
import dk.perspektiva.ttsroad.player.ownedBy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Identity matters when a new seek overtakes a pause in the same millisecond. */
internal class ProgressObservation(
    val item: MediaItem,
    val position: Long,
    val duration: Long?,
    val completed: Boolean,
    val deferMark: Boolean,
    val observedAt: Long,
    val playing: Boolean = false,
) {
    // Written before leaving the recorder's monitor. Cancellation can prevent the result
    // reaching Main even though the disk write has already committed.
    var committed: RecordedProgress? = null
}

/** The stored position and the precise flag transition made by this observation. */
internal data class RecordedProgress(val pending: PendingProgress, val newlyPlayed: Boolean)

internal fun MediaItem.progressBelongsTo(owner: SessionState): Boolean {
    val sessionKey = mediaMetadata.extras?.getString("queue_session_key")
    return audioItemBelongsToSession(this, owner) &&
        (sessionKey == null || notificationSessionKey(owner) == sessionKey)
}

/**
 * The monitor covers only the synchronous mark decision and local file write. A teardown
 * may wait for a disk write to finish, never for a coroutine that must resume on Main.
 */
internal class PlaybackRecording(
    private val pending: PendingProgressStore,
    private val marks: PlayedMarks,
) {
    private var closed = false

    /** Stop late callbacks and retain the queue's corrections without changing another session. */
    @Synchronized
    fun detach(): PlaybackRecording {
        closed = true
        return PlaybackRecording(pending, marks.detachedCopy())
    }

    @OptIn(UnstableApi::class)
    @Synchronized
    fun record(observation: ProgressObservation, owner: SessionState, autoMark: Boolean): RecordedProgress? {
        if (closed || !observation.item.progressBelongsTo(owner)) return null
        observation.committed?.let { return it.takeIf { result -> result.pending.ownedBy(owner) } }
        val extras = observation.item.mediaMetadata.extras ?: return null
        val fictionId = extras.getInt("fiction_id").takeIf { it > 0 } ?: return null
        val chapterId = extras.getInt("chapter_id").takeIf { it > 0 } ?: return null
        // Honor the account preference (#119) without unmarking a replay (#325).
        val decision = marks.resolveObservation(
            chapterId = chapterId,
            snapshotRevision = extras.getLong(PlayedRevisionExtra),
            loadedAsPlayed = extras.getInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS, -1) ==
                MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED,
            thresholdReached = PlayedThreshold.reached(
                positionMs = observation.position,
                durationMs = observation.duration,
                autoMarkEnabled = autoMark,
                queueEnded = observation.completed,
                deferForSleepTimer = observation.deferMark,
            ),
        )
        val entry = pending.record(
            fictionId = fictionId,
            chapterId = chapterId,
            positionSeconds = observation.position / 1000.0,
            isPlayed = decision.isPlayed,
            owner = owner,
            observedAtMillis = observation.observedAt,
            playedRevision = decision.revision,
        )
        return RecordedProgress(entry, decision.newlyPlayed).also { observation.committed = it }
    }

    /**
     * Service destruction blocks Main. SessionBoundQueue.install can hold the token mutation
     * mutex while a DataStore read dispatches back to Main, so teardown must never acquire
     * that mutex. Read the owner independently, retain the account on every pending entry,
     * and use a private copy of the mark state. Only the same listener can receive history.
     */
    suspend fun finish(
        player: Player,
        unrecorded: Collection<ProgressObservation>,
        tokens: SessionStore,
        preferences: PlaybackPreferences,
        ownerKey: String?,
        history: PlaybackHistoryStore,
        deferMark: (MediaItem) -> Boolean,
        onRecorded: (ProgressObservation, RecordedProgress) -> Unit,
    ) {
        val finalWrites = detach()
        if (ownerKey != null && (unrecorded.isNotEmpty() || player.isPlaying)) {
            val owner = tokens.current()
            val keys = historyAccountKeys(owner)
            if (ownerKey in keys) {
                val autoMark = preferences.current().autoMarkPlayed
                recordProgressForTeardown(player, unrecorded, deferMark) { observation ->
                    val result = withContext(Dispatchers.IO) {
                        finalWrites.record(observation, owner, autoMark)
                    } ?: return@recordProgressForTeardown
                    if (owner.isSameSession(tokens.current())) {
                        history.withBoundAccount(keys) { onRecorded(observation, result) }
                    }
                }
            }
        }
        history.flush()
    }
}

/** Only actual playback earns a new timestamp. A pending pause or seek keeps its original one. */
internal suspend fun recordProgressForTeardown(
    player: Player,
    unrecorded: Collection<ProgressObservation>,
    deferMark: (MediaItem) -> Boolean = { false },
    record: suspend (ProgressObservation) -> Unit,
) {
    val live = player.currentMediaItem?.takeIf { player.isPlaying }?.let {
        ProgressObservation(
            it, player.currentPosition.coerceAtLeast(0L), player.duration.takeIf { ms -> ms > 0 },
            completed = false, deferMark = deferMark(it), observedAt = System.currentTimeMillis(), playing = true,
        )
    }
    // Preserve a completion or pause even if the same chapter has already resumed.
    for (saved in unrecorded) record(saved)
    if (live != null) record(live)
}
