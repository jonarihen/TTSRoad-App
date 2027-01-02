package dk.perspektiva.ttsroad.download

import dk.perspektiva.ttsroad.data.SavedBook

/** A historical position is exact. A gap must never substitute the next available chapter. */
internal fun SavedBook.downloadedRun(
    downloads: Map<String, ChapterDownload>,
    chapterId: Int? = null,
): OfflineListening? {
    val rows = chapters.mapNotNull { chapter ->
        when (chapter.resolvedFictionId) {
            fiction.id -> chapter
            0 -> chapter.copy(fictionId = fiction.id)
            else -> null
        }
    }
    val plan = offlineListening(rows, downloads, chapterId) ?: return null
    if (chapterId != null && plan.start.resolvedChapterId != chapterId) return null
    return plan.takeIf { it.available.isNotEmpty() }
}

/**
 * Offer the ordinary resume target if downloaded. Otherwise name the first downloaded chapter
 * explicitly, so a saved excerpt remains useful without presenting it as an uninterrupted resume.
 */
internal fun SavedBook.shelfRun(
    downloads: Map<String, ChapterDownload>,
    chapterIds: Collection<Int>,
): OfflineListening? {
    downloadedRun(downloads)?.let { return it }
    val ids = chapterIds.toSet()
    val first = chapters.firstOrNull { it.resolvedChapterId in ids && it.audio != null && !it.excluded } ?: return null
    return downloadedRun(downloads, first.resolvedChapterId)
}

internal fun savedChapterCount(size: Int) = if (size == 1) "1 chapter" else "$size chapters"
