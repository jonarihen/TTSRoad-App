package dk.perspektiva.ttsroad.player

import dk.perspektiva.ttsroad.data.ChapterSummary

/** A change this phone made during the interrupted session, with the time it could have written. */
internal data class SleepCompletion(
    val fictionId: Int,
    val fictionTitle: String,
    val chapterId: Int,
    val chapterTitle: String,
    val observedAt: Set<Long>,
    val startingBook: Boolean,
    /** The chapter jumped back into. Playing it again retimes it before the listener can answer. */
    val jumpTarget: Boolean = false,
) {
    /** Accept what this phone has recorded in the target since the jump, and no other device's write. */
    fun observedSince(history: List<HistorySnapshot>): SleepCompletion {
        val last = observedAt.maxOrNull()
        if (!jumpTarget || last == null) return this
        return copy(
            observedAt = observedAt + history
                .filter { it.fictionId == fictionId && it.chapterId == chapterId && it.timestamp > last }
                .map { it.timestamp },
        )
    }

    /** Another device or later session may already have changed this chapter. Fail closed. */
    fun stillAppliesTo(chapter: ChapterSummary): Boolean {
        if (chapter.resolvedChapterId != chapterId || !chapter.resolvedIsPlayed) return false
        if (chapter.resolvedFictionId > 0 && chapter.resolvedFictionId != fictionId) return false
        val latest = parseServerInstant(chapter.resolvedLastListenedAt) ?: return false
        return latest in observedAt
    }
}

/**
 * Which starts of audio begin a new listening session: the first in this process, the first after
 * playback was no longer wanted, and the first in a queue the listener chose. A seek, a stall or a handoff at the end of a queue stops
 * the audio for a moment without anyone having paused it.
 */
internal class ListeningSessionStarts {
    private var next = true

    fun onPlayWhenReadyChanged(playWhenReady: Boolean) {
        if (!playWhenReady) next = true
    }

    /** Choosing another chapter mid-playback leaves playWhenReady set, but someone is awake to do it. */
    fun onQueueChosen() {
        next = true
    }

    /** Whether the audio that just became audible starts a session. */
    fun onPlaying(): Boolean = next.also { next = false }
}

/**
 * Only this phone's newly completed chapters during the uninterrupted playback after [from].
 * A remote breadcrumb or an older log cannot establish which flags were already set. They remain
 * valid jump targets but provide no evidence for resetting progress.
 */
internal fun chaptersPlayedAfter(history: List<HistorySnapshot>, from: HistorySnapshot): List<SleepCompletion> {
    val index = history.indexOf(from)
    if (index < 0 || from.playing != true || from.fictionId <= 0 || from.chapterId <= 0) return emptyList()
    val eligible = linkedMapOf<Int, HistorySnapshot>()
    val stamps = mutableMapOf<Int, MutableSet<Long>>()
    var previous = from
    var interrupted = false
    for (i in index + 1 until history.size) {
        val row = history[i]
        val gap = row.timestamp - previous.timestamp
        // Two saves at the end of a queue share a position. A different one is a paused seek.
        val pausedSeek = previous.playing == false && row.playing != true &&
            row.mediaId == previous.mediaId && row.positionMs != previous.positionMs
        if (row.startsSession || pausedSeek || row.account != from.account ||
            gap !in 0L..ContinuousGapMs
        ) interrupted = true
        if (interrupted) {
            // A second visit to the same chapter supersedes the first night's position too.
            eligible.remove(row.chapterId)
        } else if (row.fictionId > 0 && row.chapterId > 0) {
            if (row.newlyPlayed && row.chapterId !in eligible) {
                eligible[row.chapterId] = row
                stamps[row.chapterId] = mutableSetOf()
            }
            // A wall-clock range could also contain another device’s writes. Require a
            // timestamp that this phone actually recorded for this chapter.
            stamps[row.chapterId]?.add(row.timestamp)
        }
        previous = row
    }
    return eligible.values.map { row ->
        SleepCompletion(
            fictionId = row.fictionId,
            fictionTitle = row.fictionTitle?.takeIf { it.isNotBlank() } ?: "Book ${row.fictionId}",
            chapterId = row.chapterId,
            chapterTitle = row.title,
            observedAt = stamps.getValue(row.chapterId),
            startingBook = row.fictionId == from.fictionId,
            jumpTarget = row.chapterId == from.chapterId,
        )
    }
}

/** Offer to unmark only after a successful jump (#342, #484). */
internal suspend fun jumpBackAndOffer(
    snap: HistorySnapshot,
    history: List<HistorySnapshot>,
    onOffer: (List<SleepCompletion>) -> Unit,
    jump: suspend (HistorySnapshot) -> String?,
): String? {
    val failure = jump(snap)
    if (failure == null) onOffer(chaptersPlayedAfter(history, snap))
    return failure
}
