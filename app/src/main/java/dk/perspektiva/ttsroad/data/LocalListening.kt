package dk.perspektiva.ttsroad.data

/** A local observation. The timestamp, never the furthest position, orders deliberate rewinds. */
data class UnsentPosition(
    val chapterId: Int,
    val positionSeconds: Double,
    val played: Boolean,
    val recordedAt: String?,
    val fictionId: Int = 0,
    val preservePlayed: Boolean = false,
) {
    internal val time = parseServerInstant(recordedAt)?.toEpochMilli()
}

internal fun List<UnsentPosition>.forBook(id: Int) = filter { it.fictionId == id || it.fictionId == 0 }

private val ChapterSummary.heardAt: Long?
    get() = parseServerInstant(resolvedLastListenedAt)?.toEpochMilli()

private fun UnsentPosition.olderThan(row: ChapterSummary?) =
    time != null && time < (row?.heardAt ?: Long.MIN_VALUE)

/** Keep the chapter's audio and metadata, using the fresher of two reports for this same row. */
internal fun ChapterSummary.withLatestPlaybackFrom(other: ChapterSummary): ChapterSummary {
    if (other.resolvedChapterId != resolvedChapterId || other.resolvedFictionId != resolvedFictionId) return this
    if ((heardAt ?: Long.MIN_VALUE) > (other.heardAt ?: Long.MIN_VALUE)) return this
    return withRecordedPlayback(other.resolvedPositionSeconds, other.resolvedIsPlayed, other.resolvedLastListenedAt)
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
    val last = parseServerInstant(known?.lastListenedAt)?.toEpochMilli()
    if (last != null && local.time != null && last > local.time) return this
    val previousPlayed = known?.isPlayed ?: row.resolvedIsPlayed
    val previousPosition = known?.positionSeconds ?: row.resolvedPositionSeconds
    val newPlayed = local.played || (local.preservePlayed && previousPlayed)
    val next = PlaybackInfo(positionSeconds = local.positionSeconds, isPlayed = newPlayed, lastListenedAt = local.recordedAt)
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
internal suspend fun LibraryResponse.withLocalListening(
    positions: List<UnsentPosition>,
    chapters: suspend (Int) -> List<ChapterSummary>,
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
    val shelf = if (scope == LibraryScopeFollowed && followingIds.isEmpty()) {
        fictions.filter { it.following }.mapTo(mutableSetOf()) { it.id }
    } else followingIds.toSet()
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
        if (!onShelf || local.olderThan(existing)) continue
        val source = known ?: same ?: recentChapters.find {
            it.resolvedFictionId == id && it.resolvedChapterId == local.chapterId
        } ?: continue
        if (local.olderThan(source)) continue
        val observed = source.withPosition(local)
        val next = if (observed.resolvedIsPlayed) {
            // Finishing chapter 42 should offer 43, never replay the last seconds of 42.
            val index = rows.indexOfFirst { it.resolvedChapterId == local.chapterId }
            if (index < 0) null else rows.asSequence().drop(index + 1)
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
