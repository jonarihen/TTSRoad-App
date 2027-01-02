package dk.perspektiva.ttsroad

import dk.perspektiva.ttsroad.data.ChapterNotificationEntry
import dk.perspektiva.ttsroad.data.ChapterNotificationState
import dk.perspektiva.ttsroad.data.ChapterNotificationsResponse
import dk.perspektiva.ttsroad.data.presentation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One advertised notice. Only an action may contain playable targets. */
internal data class ChapterAlertTarget(val noticeId: Int, val fictionId: Int, val chapterId: Int)

internal fun ChapterNotificationEntry.alertTarget() = ChapterAlertTarget(id, fiction.id, if (playable) chapter.id else 0)

internal fun List<ChapterAlertTarget>.packed(): IntArray =
    flatMap { listOf(it.noticeId, it.fictionId, it.chapterId) }.toIntArray()

internal fun unpackAlertTargets(raw: IntArray?): List<ChapterAlertTarget> {
    if (raw == null || raw.size % 3 != 0) return emptyList()
    return (raw.indices step 3).map { ChapterAlertTarget(raw[it], raw[it + 1], raw[it + 2]) }
}

/**
 * Re-read the notices before honoring a shade action. A chapter can retain its audio after the
 * listener has stopped following the book. Its presence in the queue is insufficient proof.
 * Only this explicit tap and the open list may walk beyond the lightweight first page.
 */
internal suspend fun currentAlertTargets(
    route: NotificationRoute.Play,
    loadPage: suspend (Int?) -> ChapterNotificationsResponse?,
    stillAllowed: suspend () -> Boolean,
): List<ChapterAlertTarget>? {
    // Older app versions stored the exact book and chapter but no notice ID.
    val expected = route.targets.ifEmpty { listOf(ChapterAlertTarget(0, route.fictionId, route.chapterId)) }
    val observed = linkedMapOf<Int, ChapterNotificationEntry>()
    val seen = mutableSetOf<Int?>()
    var cursor: Int? = null
    while (seen.add(cursor)) {
        if (!stillAllowed()) return null
        val page = loadPage(cursor) ?: return null
        currentCoroutineContext().ensureActive()
        if (!stillAllowed()) return null
        page.notifications.forEach { observed.putIfAbsent(it.id, it) }
        val playable = observed.values.filter {
            it.playable && it.presentation == ChapterNotificationState.Ready
        }.map { it.alertTarget() }.toSet()
        val matching = expected.mapNotNull { target ->
            if (target.noticeId == 0) {
                playable.firstOrNull { it.fictionId == target.fictionId && it.chapterId == target.chapterId }
            } else target.takeIf { it in playable }
        }
        if (matching.size == expected.size || (page.nextBeforeId == null && observed.size >= page.unread)) {
            return matching
        }
        cursor = page.nextBeforeId ?: return null
        if (page.notifications.isEmpty() || observed.size >= page.unread) return null
    }
    return null
}
