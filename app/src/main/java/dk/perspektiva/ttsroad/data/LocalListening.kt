package dk.perspektiva.ttsroad.data

import dk.perspektiva.ttsroad.media.resumeChapterIn

/** A local observation. The timestamp, never the furthest position, orders deliberate rewinds. */
data class UnsentPosition(
    val chapterId: Int,
    val positionSeconds: Double,
    val played: Boolean,
    val recordedAt: String?,
    val fictionId: Int = 0,
    val preservePlayed: Boolean = false,
    /** The server explicitly rejected this device's previous observation. A null date can be a reset. */
    val superseded: Boolean = false,
    /** Live only. A paused queue can resume its last seconds even after auto-completion. */
    val paused: Boolean = false,
    /** An explicit reset keeps its correction clock even when the listening date was cleared. */
    val resetAt: String? = null,
) {
    internal val time = parseServerInstant(recordedAt)?.toEpochMilli()
    internal val isReset get() = superseded && recordedAt == null && !played && positionSeconds == 0.0
}

internal fun List<UnsentPosition>.forBook(id: Int) = filter { it.fictionId == id || it.fictionId == 0 }

private val ChapterSummary.heardAt: Long?
    get() = parseServerInstant(resolvedLastListenedAt)?.toEpochMilli()

// A reset clears the listening date. Keep its edit clock for comparisons only, so a delayed
// earlier pause cannot restore a position after a manual undo or a confirmed server reset.
private val ChapterSummary.playbackAt: Long?
    get() = heardAt ?: if (!resolvedIsPlayed && resolvedPositionSeconds == 0.0) {
        parseServerInstant(playback?.clientUpdatedAt ?: playback?.updatedAt)?.toEpochMilli()
    } else null

private val UnsentPosition.playbackAt: Long?
    get() = time ?: parseServerInstant(resetAt)?.toEpochMilli()

private fun UnsentPosition.olderThan(row: ChapterSummary?): Boolean {
    val observed = playbackAt ?: return false
    return observed < (row?.playbackAt ?: Long.MIN_VALUE)
}

/** Keep the chapter's audio and metadata, using the fresher of two reports for this same row. */
internal fun ChapterSummary.withLatestPlaybackFrom(other: ChapterSummary): ChapterSummary {
    if (other.resolvedChapterId != resolvedChapterId || other.resolvedFictionId != resolvedFictionId) return this
    if ((playbackAt ?: Long.MIN_VALUE) > (other.playbackAt ?: Long.MIN_VALUE)) return this
    return withRecordedPlayback(
        other.resolvedPositionSeconds, other.resolvedIsPlayed, other.resolvedLastListenedAt,
        resetAt = other.playback?.let { it.clientUpdatedAt ?: it.updatedAt },
    )
}

/** A library pull may have refreshed Continue since the offline chapter list was saved. */
internal fun List<ChapterSummary>.withNewerContinue(fictionId: Int, card: ChapterSummary?): List<ChapterSummary> {
    if (card == null || card.resolvedFictionId != fictionId) return this
    val stamp = card.heardAt ?: return this
    return map { row ->
        if (row.resolvedChapterId == card.resolvedChapterId && stamp > (row.heardAt ?: Long.MIN_VALUE)) {
            row.withLatestPlaybackFrom(card)
        } else row
    }
}

private fun ChapterSummary.withPosition(position: UnsentPosition): ChapterSummary {
    if (position.olderThan(this)) return this
    return withRecordedPlayback(
        position.positionSeconds,
        position.played || (position.preservePlayed && resolvedIsPlayed),
        position.recordedAt,
        resetAt = position.resetAt,
    )
}

internal fun List<ChapterSummary>.withUnsent(positions: List<UnsentPosition>): List<ChapterSummary> {
    if (positions.isEmpty()) return this
    // Keep insertion order as a tie breaker when a server did not supply a timestamp.
    val byChapter = positions.sortedBy { it.time }.associateBy { it.chapterId }
    return map { chapter ->
        val local = byChapter[chapter.resolvedChapterId]
        if (local != null && (local.fictionId == 0 || chapter.resolvedFictionId == 0 ||
                chapter.resolvedFictionId == local.fictionId)
        ) chapter.withPosition(local) else chapter
    }
}

/**
 * The server sums unplayed, playable time. Apply the difference for one chapter, keeping its
 * last contribution even after its Continue card has moved on. A rewind puts time back, and a
 * repeated pause, completion, or progress tick never subtracts the same seconds twice.
 */
private fun LibraryProgress.record(
    local: UnsentPosition,
    row: ChapterSummary,
    contributions: MutableMap<Int, PlaybackInfo>,
): LibraryProgress {
    if (row.excluded || local.olderThan(row)) return this
    val known = contributions[local.chapterId]
    // The card may already have advanced or disappeared. The last aggregate contribution
    // must remember a reset too, so an older pause cannot subtract the same time again.
    val last = parseServerInstant(known?.lastListenedAt ?: known?.clientUpdatedAt ?: known?.updatedAt)?.toEpochMilli()
    val observed = local.playbackAt
    if (last != null && observed != null && last > observed) return this
    val previousPlayed = known?.isPlayed ?: row.resolvedIsPlayed
    val previousPosition = known?.positionSeconds ?: row.resolvedPositionSeconds
    val newPlayed = local.played || (local.preservePlayed && previousPlayed)
    val next = PlaybackInfo(
        positionSeconds = local.positionSeconds, isPlayed = newPlayed,
        lastListenedAt = local.recordedAt, clientUpdatedAt = local.resetAt,
    )
    val latestTime = parseServerInstant(lastListenedAt)?.toEpochMilli()
    val stamp = if (local.time != null && (latestTime == null || local.time > latestTime)) {
        local.recordedAt
    } else lastListenedAt
    val ready = maxOf(chaptersReady, chaptersPlayed + chaptersUnplayed)
    val seconds = row.audioDuration ?: if (ready == 1) durationSeconds else 0.0
    if (seconds <= 0.0 || durationSeconds <= 0.0 || ready <= 0) return copy(lastListenedAt = stamp)
    fun left(played: Boolean, position: Double) = if (played) 0.0 else (seconds - position).coerceIn(0.0, seconds)
    val before = left(previousPlayed, previousPosition)
    val after = left(newPlayed, local.positionSeconds)
    val remaining = if (ready == 1) after else remainingSeconds + after - before
    val played = when {
        ready == 1 -> if (newPlayed) 1 else 0
        newPlayed == previousPlayed -> chaptersPlayed
        newPlayed -> chaptersPlayed + 1
        else -> chaptersPlayed - 1
    }.coerceIn(0, ready)
    contributions[local.chapterId] = next
    return copy(
        chaptersPlayed = played,
        chaptersUnplayed = ready - played,
        remainingSeconds = remaining.coerceIn(0.0, durationSeconds),
        remainingLabel = null, // Let the card format the new value instead of keeping a stale server label.
        lastListenedAt = stamp,
    )
}

/**
 * The library holds one Continue row per book. A transition may refer to a chapter never on
 * Home, so callers can supply the loaded/saved list or a row from the current media item.
 * Only promote the latest observation per book. Keep newer activity from another device first.
 */
internal inline fun LibraryResponse.withLocalListening(
    positions: List<UnsentPosition>,
    chapters: (Int) -> List<ChapterSummary>,
): LibraryResponse {
    if (positions.isEmpty()) return this
    val current = continueListening.toMutableList()
    val aggregates = mutableMapOf<Int, LibraryProgress>()
    val byBook = positions.groupBy { position ->
        position.fictionId.takeIf { it > 0 }
            ?: continueListening.find { it.resolvedChapterId == position.chapterId }?.resolvedFictionId
    }
    val batches = byBook.mapNotNull { (id, entries) ->
        id?.let { it to entries.sortedBy { entry -> entry.time } }
    }.sortedBy { it.second.last().time }
    // Chapter files and progress survive an unfollow or DNF. Only the server's shelf can
    // grant a new Continue row. Older servers sent the full shelf without following_ids.
    val shelf = continueShelf()
    for ((id, entries) in batches) {
        val local = entries.last()
        val existing = current.find { it.resolvedFictionId == id }
        val progress = fictions.find { it.id == id }?.progress
        val onShelf = existing != null || id in shelf
        if (!onShelf && progress == null) continue
        val same = existing?.takeIf { it.resolvedChapterId == local.chapterId }
        val rows = if (same == null || local.played || (progress != null && entries.size > 1)) chapters(id) else emptyList()
        // A bulk mark can span thousands of chapters. Index each book and copy its previous
        // contributions once per batch. Only the Continue card depends on the latest chapter.
        val indexed = if (entries.size > 1) rows.associateBy { it.resolvedChapterId } else emptyMap()
        val known = indexed[local.chapterId] ?: rows.find { it.resolvedChapterId == local.chapterId }
        if (progress != null) {
            val contributions = progress.appliedPlayback.toMutableMap()
            val recent = recentChapters.filter { it.resolvedFictionId == id }.associateBy { it.resolvedChapterId }
            var updated: LibraryProgress = progress
            for (position in entries) {
                val row = existing?.takeIf { it.resolvedChapterId == position.chapterId }
                    ?: recent[position.chapterId]
                    ?: indexed[position.chapterId]
                    ?: known?.takeIf { it.resolvedChapterId == position.chapterId }
                    ?: continue
                updated = updated.record(position, row, contributions)
            }
            aggregates[id] = updated.copy(appliedPlayback = contributions)
        }
        if (!onShelf) continue
        // Forgotten batches can reset several chapters of a single book.
        val reset = existing != null && entries.any {
            it.isReset && it.chapterId == existing.resolvedChapterId && !it.olderThan(existing)
        }
        if (reset) current.remove(existing)
        if (local.isReset || (!reset && local.olderThan(existing))) continue
        val source = known ?: same ?: recentChapters.find {
            it.resolvedFictionId == id && it.resolvedChapterId == local.chapterId
        } ?: continue
        if (local.olderThan(source)) continue
        val observed = source.withPosition(local)
        val next = if (observed.resolvedIsPlayed && !local.paused) {
            // Finishing chapter 42 should offer 43, never replay the last seconds of 42.
            val index = rows.indexOfFirst { it.resolvedChapterId == local.chapterId }
            if (index < 0) null else rows.withUnsent(entries).asSequence().drop(index + 1)
                .firstOrNull { it.audio != null && !it.excluded && !it.resolvedIsPlayed }
        } else observed
        current.removeAll { it.resolvedFictionId == id }
        if (next == null || next.audio == null) continue
        val card = next.copy(
            fictionId = id,
            fiction = next.fiction ?: existing?.fiction ?: fictions.find { it.id == id },
        )
        val index = current.indexOfFirst { !local.olderThan(it) }
        current.add(if (index < 0) current.size else index, card)
    }
    return copy(
        fictions = if (aggregates.isEmpty()) fictions else fictions.map { book ->
            aggregates[book.id]?.let { book.copy(progress = it) } ?: book
        },
        continueListening = current,
        recentChapters = recentChapters.withUnsent(positions),
    )
}

/** A chapter refresh can carry a newer web rewind than the saved Home card, even before
 * the library itself refreshes. Use that newer observation on both surfaces. A reset is
 * an explicit server decision with no listening date, so it still wins. */
internal fun LibraryResponse.withSettledListening(
    positions: List<UnsentPosition>,
    before: Map<Int, List<ChapterSummary>>,
): LibraryResponse {
    val latest = positions.map { local ->
        val row = before[local.fictionId]?.firstOrNull { it.resolvedChapterId == local.chapterId }
        if (row != null && local.olderThan(row)) {
            UnsentPosition(
                local.chapterId, row.resolvedPositionSeconds, row.resolvedIsPlayed,
                row.resolvedLastListenedAt, local.fictionId, superseded = true,
                resetAt = row.playback?.let { it.clientUpdatedAt ?: it.updatedAt },
            )
        } else local
    }
    return withLocalListening(latest) { before[it].orEmpty() }
}

private fun LibraryResponse.continueShelf(): Set<Int> =
    if (scope == LibraryScopeFollowed && followingIds.isEmpty()) {
        fictions.filter { it.following }.mapTo(mutableSetOf()) { it.id }
    } else followingIds.toSet()

/** Mirror a successful explicit mark, including the server's removal of all progress on unmark. */
internal class ChapterMark(
    val fictionId: Int,
    val ids: Set<Int>,
    val played: Boolean,
    val at: String,
) {
    fun applyTo(rows: List<ChapterSummary>): List<ChapterSummary> = rows.map { row ->
        when {
            row.resolvedChapterId !in ids || (row.resolvedFictionId != 0 && row.resolvedFictionId != fictionId) -> row
            played -> row.withRecordedPlayback(
                positionSeconds = maxOf(row.resolvedPositionSeconds, row.audioDuration ?: 0.0),
                played = true,
                lastListenedAt = at,
            )
            else -> row.withRecordedPlayback(positionSeconds = 0.0, played = false, lastListenedAt = null, resetAt = at)
        }
    }

    /** Pick the same next playable row as the book header, including after a bulk undo. */
    fun applyTo(
        library: LibraryResponse,
        before: List<ChapterSummary>,
        rows: List<ChapterSummary> = applyTo(before),
    ): LibraryResponse {
        val recent = applyTo(library.recentChapters)
        val observations = rows.ifEmpty { recent }.mapNotNull { row ->
            if (row.resolvedChapterId !in ids || (row.resolvedFictionId != 0 && row.resolvedFictionId != fictionId)) {
                return@mapNotNull null
            }
            UnsentPosition(
                row.resolvedChapterId, row.resolvedPositionSeconds, played, row.resolvedLastListenedAt, fictionId,
                resetAt = at.takeUnless { played },
            )
        }
        // Keep the catalogue's totals in sync using the same previous contributions as a
        // progress acknowledgement. A manual mark chooses its Continue row separately below.
        val updated = library.withLocalListening(observations) { before }.copy(
            continueListening = library.continueListening,
            recentChapters = recent,
        )
        val current = library.continueListening.toMutableList()
        val index = current.indexOfFirst { it.resolvedFictionId == fictionId }
        val previous = current.getOrNull(index)
        if (previous == null && fictionId !in library.continueShelf()) return updated
        if (rows.isEmpty() && (previous == null || previous.resolvedChapterId !in ids)) return updated
        val resume = resumeChapterIn(rows.filter { it.audio != null && !it.excluded })
        if (previous != null) current.removeAt(index)
        if (resume != null && !resume.resolvedIsPlayed) {
            val card = resume.copy(
                fictionId = fictionId,
                fiction = resume.fiction ?: previous?.fiction ?: library.fictions.find { it.id == fictionId },
            )
            current.add(index.coerceAtLeast(0), card)
        }
        return updated.copy(continueListening = current)
    }
}
