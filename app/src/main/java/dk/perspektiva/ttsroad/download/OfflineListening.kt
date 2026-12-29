package dk.perspektiva.ttsroad.download

import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.chapterNumberText
import dk.perspektiva.ttsroad.media.TtsRoadMediaIds
import dk.perspektiva.ttsroad.media.resumeChapterIn
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.player.listeningSpanAtSpeed

/** The uninterrupted run from Play and the actual next manual transfer, in reading order. */
internal data class OfflineListening(
    val start: ChapterSummary,
    val available: List<ChapterSummary>,
    val gap: ChapterSummary?,
    val gapState: ChapterDownloadState,
    val batch: List<ChapterSummary>,
    val stale: Boolean,
) {
    fun secondsAt(speed: Float, positionSeconds: Double = start.startPositionSeconds): Double? {
        if (available.isEmpty()) return null
        var total = 0.0
        for ((index, chapter) in available.withIndex()) {
            val duration = chapter.audioDuration?.takeIf { it.isFinite() && it > 0 } ?: return null
            total += if (index == 0) duration - positionSeconds.coerceIn(0.0, duration) else duration
        }
        return listeningSpanAtSpeed(total, speed)
    }

    val downloadLabel: String
        get() = when {
            batch.isNotEmpty() -> "Download from ${batch.first().offlineLabel}"
            gapState == ChapterDownloadState.Removing -> "Removing"
            gapState.isBusy -> "Download queued"
            else -> "Downloaded ahead"
        }
}

internal val ChapterSummary.offlineLabel: String
    get() = chapterNumberText(displayNumber ?: chapterNumber) ?: resolvedTitle

internal fun PlayerUiState.chapterIn(fictionId: Int): Int? =
    if (this.fictionId == fictionId) queue.getOrNull(currentIndex)?.let { TtsRoadMediaIds.chapterId(it.mediaId) }
    else null

/** Once a download gap stops playback, the player still points at the completed item. */
internal fun PlayerUiState.offlineStartIn(fictionId: Int): Int? =
    offlineGapChapterId?.takeIf { this.fictionId == fictionId } ?: chapterIn(fictionId)

internal fun offlineListening(
    chapters: List<ChapterSummary>,
    downloads: Map<String, ChapterDownload>,
    startChapterId: Int? = null,
    staleIds: Set<Int> = emptySet(),
): OfflineListening? {
    val playable = chapters.filter { it.audio != null && !it.excluded && it.resolvedChapterId > 0 }
        .distinctBy { it.resolvedChapterId }
    val start = playable.find { it.resolvedChapterId == startChapterId }
        ?: resumeChapterIn(playable) ?: playable.firstOrNull() ?: return null
    fun state(chapter: ChapterSummary) = downloads[TtsRoadMediaIds.chapter(chapter.resolvedChapterId)]
        ?.takeIf { it.fictionId == 0 || it.fictionId == chapter.resolvedFictionId || chapter.resolvedFictionId == 0 }
        ?.state ?: ChapterDownloadState.None

    val index = playable.indexOf(start)
    val available = playable.asSequence().drop(index).takeWhile { state(it).isAvailableOffline }.toList()
    val gap = playable.getOrNull(index + available.size)
    val batch = nextChaptersToDownload(
        chapters = playable,
        alreadyHandled = handledChapterIds(playable, downloads),
        limit = DownloadBatchSize,
        startChapterId = start.resolvedChapterId,
    )
    return OfflineListening(
        start, available, gap, gap?.let(::state) ?: ChapterDownloadState.None, batch,
        stale = available.any { it.resolvedChapterId in staleIds },
    )
}
