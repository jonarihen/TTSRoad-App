package dk.perspektiva.ttsroad.data

/** A listener can repair a failure. Only an administrator can replace a finished recording. */
internal enum class ChapterRepair { RetryFailure, ReplaceAudio }

internal fun ChapterSummary.repairFor(isAdmin: Boolean): ChapterRepair? = when {
    excluded || resolvedChapterId <= 0 -> null
    status == ChapterStatus.Error -> ChapterRepair.RetryFailure
    isAdmin && status == ChapterStatus.Done -> ChapterRepair.ReplaceAudio
    else -> null
}

/** A refusal is actionable at the row even when the chapter has scrolled far past the header. */
internal class ChapterActionRefused(reason: String) : IllegalStateException(reason)
