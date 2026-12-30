package dk.perspektiva.ttsroad.player

import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.UnsentPosition
import dk.perspektiva.ttsroad.widget.NowPlayingSnapshot
import java.time.Instant

/**
 * Read the backlog once for the whole library. When offline, a pause or transition saved
 * to the widget can be newer than the last library pull even after the backlog was sent.
 * An older unowned note can still draw the widget, but must never choose someone's audio.
 */
internal fun localListeningPositions(
    session: SessionState,
    pending: List<PendingProgress>,
    note: NowPlayingSnapshot?,
): List<UnsentPosition> {
    val positions = pending.filter { it.ownedBy(session) }.map {
        UnsentPosition(it.chapterId, it.positionSeconds, it.isPlayed, it.clientUpdatedAt, it.fictionId)
    }
    if (note == null || note.ownerKey == null || note.ownerKey !in historyAccountKeys(session) ||
        note.chapterId <= 0 || note.fictionId <= 0
    ) return positions
    val recordedAt = note.positionRecordedAt ?: note.updatedAt
    val previous = positions.lastOrNull { it.fictionId == note.fictionId && it.chapterId == note.chapterId }
    if (recordedAt <= 0 || recordedAt <= (previous?.time ?: 0L)) return positions
    return positions + UnsentPosition(
        note.chapterId,
        note.positionMs.coerceAtLeast(0L) / 1000.0,
        // The widget records a position. Only the service knows whether auto-marking
        // was enabled, a sleep timer intervened or the listener explicitly marked it.
        previous?.played == true,
        Instant.ofEpochMilli(recordedAt).toString(),
        note.fictionId,
        // With no pending decision, keep the chapter's last known played flag.
        preservePlayed = previous == null,
    )
}
