package dk.perspektiva.ttsroad.player

/** Only a threshold crossing that actually changed the flag belongs to this observation. */
internal data class PlayedDecision(val isPlayed: Boolean, val newlyPlayed: Boolean, val revision: Long)

/**
 * Keeps a chapter's played flag sticky while it is listened to again (#325).
 *
 * `POST /playback/progress` writes `is_played` exactly as sent, so a progress tick that sends
 * `false` for a chapter already marked played *un-marks* it on the server. Re-listening to the
 * start of a finished chapter used to do exactly that on the first 15s tick. The web player never
 * has: it sends the played state it already knows and only ever auto-marks upwards. This makes the
 * service do the same.
 *
 * A queue item is a snapshot. A mark made after it was built takes precedence over its stale
 * flag. An item built after a full refresh or restore must use the new answer, even while the old
 * queue is still live. The process-local revision keeps the two cases distinct, including when a
 * web reset has removed the timestamp from the newer answer.
 *
 * In memory on purpose. After a process death the queue is rebuilt from the server, whose answer
 * is newer than anything this could have persisted.
 */
class PlayedMarks {
    private data class Mark(val played: Boolean, val revision: Long)
    private val known = mutableMapOf<Int, Mark>()

    @Volatile
    var revision = 0L
        private set

    /** The user (or the server, in answer to a mark request) set these chapters' flag. */
    @Synchronized
    fun remember(chapterIds: Collection<Int>, played: Boolean) {
        val mark = Mark(played, ++revision)
        chapterIds.forEach { known[it] = mark }
    }

    /**
     * The `is_played` to send for [chapterId].
     *
     * [loadedAsPlayed] is what the queue item said when it was built; [thresholdReached] is
     * [PlayedThreshold.reached] for this tick. Reaching the threshold marks played and is
     * remembered, so seeking back afterwards does not un-mark what was just marked.
     */
    fun resolve(
        chapterId: Int,
        loadedAsPlayed: Boolean,
        thresholdReached: Boolean,
        snapshotRevision: Long = 0L,
    ): Boolean = resolveObservation(chapterId, loadedAsPlayed, thresholdReached, snapshotRevision).isPlayed

    /** Decide the flag and who set it in the same critical section. A manual correction can
     * arrive while the service waits for preferences and must never look like an auto-mark. */
    @Synchronized
    internal fun resolveObservation(
        chapterId: Int,
        loadedAsPlayed: Boolean,
        thresholdReached: Boolean,
        snapshotRevision: Long,
    ): PlayedDecision {
        val override = known[chapterId]?.takeIf { it.revision > snapshotRevision }
        val alreadyPlayed = override?.played ?: loadedAsPlayed
        val newlyPlayed = thresholdReached && !alreadyPlayed
        if (newlyPlayed) known[chapterId] = Mark(true, ++revision)
        return PlayedDecision(isPlayed = alreadyPlayed || newlyPlayed, newlyPlayed = newlyPlayed, revision = revision)
    }

    /**
     * The server corrected a pending observation. Between retiring it from the outbox and
     * applying this answer, a manual mark or a new completion can have changed that chapter.
     * Compare and update under the same lock as remember(), without relying on wall-clock order.
     */
    @Synchronized
    internal fun applyCorrection(rejected: PendingProgress, played: Boolean): Boolean {
        val chapterId = rejected.chapterId
        if ((known[chapterId]?.revision ?: 0L) > rejected.playedRevision) return false
        known[chapterId] = Mark(played, ++revision)
        return true
    }

    /** A final service save can outlive its session. Its decisions stay private to that queue. */
    @Synchronized
    internal fun detachedCopy(): PlayedMarks = PlayedMarks().also {
        it.known.putAll(known)
        it.revision = revision
    }

    /** Sign-out: the next account's chapter ids mean different chapters. */
    @Synchronized
    fun clear() {
        known.clear()
    }
}
