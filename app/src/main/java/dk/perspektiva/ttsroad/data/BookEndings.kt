package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/*
 * Stopping a book: DNF and Never again (server 1.8.0, #573).
 *
 * Until then a book was either on your shelf or not, and the only way to be rid of one was to
 * unfollow it or delete it — neither of which said why. Server 1.8.0 added two personal endings,
 * both written to the account's Hunt memory of the book:
 *
 * - **DNF** — "I stopped here; maybe later." The book leaves the shelf, Up Next and the
 *   new-chapter notices. The audio stays, and Pick back up undoes it.
 * - **Never again** — the same, plus do-not-recommend in Hunt.
 *
 * An admin also gets one switch on each: DNF can stop the server fetching new chapters for
 * everyone, and Never again can delete the book from the server for everyone. The server refuses
 * both switches from anyone else, so the app offers them only to an admin — and the stop switch only
 * for a book that is fetched at all ([FictionSummary.fetchesNewChapters]).
 *
 * The routes are under `/api/fictions/…`, not `/api/mobile`, and take a bearer token like every
 * other `/api/...` route. There is no capability flag: they arrived with Hunt's other 1.8.0 routes,
 * so the version is the test, the same way [defersRenarration] is.
 *
 * Every sentence the app says about them is kept here, beside the rule that chooses it, and is the
 * web's own wording wherever the web has one — the two clients describe one account's books.
 */

/** Each area contains at most the newest 100 entries. The counts cover all entries. */
data class LibraryEndings(
    val totals: Map<String, Int> = emptyMap(),
    val dnf: List<StoppedBook> = emptyList(),
    @param:Json(name = "never_again") val neverAgain: List<StoppedBook> = emptyList(),
) {
    fun books(ending: BookEnding): List<StoppedBook> = if (ending == BookEnding.Dnf) dnf else neverAgain

    fun withoutBook(ending: BookEnding, id: Int): LibraryEndings {
        val previous = books(ending)
        val remaining = previous.filterNot { it.fictionId == id }
        val count = (totals[ending.wire] ?: previous.size) - (previous.size - remaining.size)
        val counts = totals + (ending.wire to count.coerceAtLeast(remaining.size))
        return when (ending) {
            BookEnding.Dnf -> copy(dnf = remaining, totals = counts)
            BookEnding.NeverAgain -> copy(neverAgain = remaining, totals = counts)
        }
    }
}

data class StoppedBook(
    @param:Json(name = "memory_id") val memoryId: String,
    @param:Json(name = "fiction_id") val fictionId: Int? = null,
    val title: String,
    val author: String? = null,
    @param:Json(name = "cover_image_url") val coverImageUrl: String? = null,
    val note: String? = null,
    @param:Json(name = "updated_at") val updatedAt: String? = null,
    @param:Json(name = "on_server") val onServer: Boolean = false,
)

/** Whether this server can stop a book for one listener: DNF, Never again and Pick back up. */
val ServerCapabilities.canStopBooks: Boolean
    get() = fictionHunt && follows && serverAtLeast(1, 8)

/** Servers with the bounded shelves or the original Hunt-backed stop actions. */
internal val ServerCapabilities.hasBrowseEndings: Boolean
    get() = follows && (libraryEndings || canStopBooks)

/** Whether this server can say, before a book is added, that this account has met it before. */
val ServerCapabilities.canCheckKnownBooks: Boolean
    get() = fictionHunt && serverAtLeast(1, 8)

/** The body of all three routes. A null note is left out, so a blank never replaces a saved one. */
data class FictionEndingRequest(
    val note: String? = null,
    /** DNF only, admin only: stop fetching new chapters for everyone. */
    @param:Json(name = "stop_for_everyone") val stopForEveryone: Boolean = false,
    /** Never again only, admin only: delete the book from the server, exactly as Delete does. */
    @param:Json(name = "remove_from_server") val removeFromServer: Boolean = false,
    /** Pick back up only, admin only: start fetching new chapters again. */
    @param:Json(name = "resume_downloads") val resumeDownloads: Boolean = false,
)

/** What all three routes answer. */
data class FictionEndingResponse(
    /** `dnf`, `never_again` or `listening`. */
    val status: String = "",
    @param:Json(name = "fiction_id") val fictionId: Int = 0,
    /** Whether the book is on the caller's shelf now. */
    val following: Boolean = false,
    /** Whether the server still fetches its new chapters. Absent from Never again. */
    val enabled: Boolean? = null,
    /** Never again only: the book was deleted from the server. */
    val removed: Boolean = false,
)

/** The listener's own notes on a book, as Hunt keeps them. */
data class HuntNotes(
    val worked: String? = null,
    @param:Json(name = "did_not_work") val didNotWork: String? = null,
    /** "Why did you stop?" — what the Stop listening dialog writes. */
    val stopped: String? = null,
)

/** The part of a Hunt memory's feedback the app reads. The rest is decoded past, not dropped. */
data class HuntFeedback(
    val status: String? = null,
    @param:Json(name = "do_not_recommend") val doNotRecommend: Boolean = false,
    val notes: HuntNotes = HuntNotes(),
)

/** `GET /api/me/hunt/fiction/{id}`: this account's memory of one book, or null when it has none. */
data class HuntMemory(
    val id: String? = null,
    @param:Json(name = "fiction_id") val fictionId: Int? = null,
    val feedback: HuntFeedback = HuntFeedback(),
    @param:Json(name = "updated_at") val updatedAt: String? = null,
)

/** Hunt feedback stays in the server's web editor. The browser uses its own login. */
internal fun huntReviewUrl(server: String, fictionId: Int): String? {
    if (fictionId <= 0) return null
    return server.toHttpUrlOrNull()?.newBuilder()?.username("")?.password("")?.query(null)
        ?.addPathSegment("fiction")?.addPathSegment(fictionId.toString())
        ?.fragment("hunt-feedback-title")?.build()?.toString()
}

/** A recent Hunt answer, even a successful empty one, supersedes an older Browse verdict. */
internal fun displayedEnding(
    following: Boolean,
    cached: BookEnding?,
    memory: HuntMemory?,
    answered: Boolean,
): BookEnding? = when {
    following -> null
    answered -> memory?.feedback?.ending
    else -> cached ?: memory?.feedback?.ending
}

/** How a listener ended a book. */
enum class BookEnding(val wire: String, val title: String) {
    Dnf("dnf", "DNF"),
    NeverAgain("never_again", "Never again"),
    ;

    companion object {
        fun fromWire(value: String?): BookEnding? = entries.firstOrNull { it.wire == value }
    }
}

/** The server's rule (`services/dnf.ending_of`): do-not-recommend is Never again, else a DNF status. */
val HuntFeedback.ending: BookEnding?
    get() = when {
        doNotRecommend -> BookEnding.NeverAgain
        status == BookEnding.Dnf.wire -> BookEnding.Dnf
        else -> null
    }

/**
 * The ending to show on a book's screen, or null for none.
 *
 * The server's rule for its own banner (`fiction_ending`): only for a book the listener does **not**
 * follow. A DNF or do-not-recommend set in the feedback editor on a book still followed — "finished
 * it, would not recommend it" — is not a book you stopped, and following it is listening to it.
 */
fun stoppedEnding(memory: HuntMemory?, isFollowing: Boolean): BookEnding? =
    if (isFollowing) null else memory?.feedback?.ending

/** "2026-12-01" from an ISO timestamp — the day the web's banner shows before its clock localises it. */
internal fun endingDay(updatedAt: String?): String? =
    updatedAt?.trim()?.takeIf { it.length >= 10 }?.substring(0, 10)

/**
 * The banner's first sentence: what happened, and when. [stoppedOn] is the day already put in the
 * phone's own date format, or the ISO day when the timestamp could not be read ([endingDay]).
 */
fun stoppedBannerText(ending: BookEnding, stoppedOn: String?): String = buildString {
    append("${ending.title}. You stopped this book")
    stoppedOn?.takeIf { it.isNotBlank() }?.let { append(" on $it") }
    append(".")
    if (ending == BookEnding.NeverAgain) append(" It is marked never to be recommended again.")
}

/** The two choices in the Stop listening dialog, worded as the web words them. */
fun endingChoiceDescription(ending: BookEnding): String = when (ending) {
    BookEnding.Dnf ->
        "Stop for now. It leaves your library, Up Next and new-chapter notices, and goes to your " +
            "DNF list. The audio stays, so you can pick it back up."
    BookEnding.NeverAgain ->
        "Done with it for good. It leaves your library, and Hunt marks it never to be recommended " +
            "again. Your rating, review and listening history are kept."
}

const val StopForEveryoneLabel = "Stop downloading new chapters for everyone"
const val RemoveFromServerLabel = "Delete it from the server for everyone: audio, chapters and cover"
const val ResumeDownloadsLabel = "Also resume downloading new chapters for everyone"
const val EndingNoteLabel = "Why did you stop? (optional, saved to your review)"
const val EndingNotePlaceholder = "A character died, it changed genre, time travel broke the plot…"

/** The server's limit on the note (`FictionEndingRequest.note`, 4000 characters). */
const val EndingNoteMaxLength = 4000

/**
 * What the dialog will send, worked out from what is ticked — so the button's label, the
 * confirmation and the request cannot disagree (the web's `ttsroadEndingChoice`).
 *
 * A switch that does not belong to the chosen ending is dropped rather than sent: the server
 * answers 422 to a flag its route does not use, and to a stop for a book that is not fetched.
 */
data class EndingChoice(
    val ending: BookEnding,
    val request: FictionEndingRequest,
    val label: String,
) {
    /** Deletes the book for everyone: asked about twice, and drawn as the dangerous thing it is. */
    val destructive: Boolean get() = request.removeFromServer
}

fun endingChoice(
    ending: BookEnding,
    note: String,
    stopForEveryone: Boolean = false,
    removeFromServer: Boolean = false,
    /** Whether the switches are on offer at all: an admin, and for the stop a fetched book. */
    canStopForEveryone: Boolean = false,
    canRemoveFromServer: Boolean = false,
): EndingChoice {
    val stop = ending == BookEnding.Dnf && stopForEveryone && canStopForEveryone
    val remove = ending == BookEnding.NeverAgain && removeFromServer && canRemoveFromServer
    val request = FictionEndingRequest(
        note = note.trim().take(EndingNoteMaxLength).ifEmpty { null },
        stopForEveryone = stop,
        removeFromServer = remove,
    )
    val label = when {
        ending == BookEnding.Dnf && stop -> "DNF and stop downloads"
        ending == BookEnding.Dnf -> "DNF it"
        remove -> "Never again: delete it"
        else -> "Never again"
    }
    return EndingChoice(ending, request, label)
}

/** Optional admin-only estimate for files owned exclusively by this book. */
data class FictionDeletionPreview(
    @param:Json(name = "fiction_id") val fictionId: Int,
    @param:Json(name = "source_deleted") val sourceDeleted: Boolean,
    @param:Json(name = "cover_deleted") val coverDeleted: Boolean,
    @param:Json(name = "total_label") val totalLabel: String? = null,
)

/** Both server removal routes have the same scope. The chapter count omits excluded rows. */
internal fun deleteForEveryoneWarning(
    fiction: FictionSummary,
    preview: FictionDeletionPreview?,
    neverAgain: Boolean,
    hasHunt: Boolean,
): String = buildString {
    append("This cannot be undone. Every listener loses their saved positions and bookmarks.\n\n")
    append("“${fiction.title}” leaves everyone’s library. The server deletes all chapters, ")
    append("including excluded ones, their audio and any completed audiobook exports.")
    if (fiction.sourceType == SourceType.Publisher) {
        append("\n\nThe writer’s manuscript on this server is deleted too.")
    }
    when {
        preview?.sourceDeleted == true -> append("\n\nThe original EPUB on this server is deleted too.")
        fiction.sourceType == SourceType.Epub && preview == null ->
            append("\n\nThe original EPUB on this server is deleted unless another book uses it.")
        fiction.sourceType == SourceType.Epub -> append("\n\nNo original EPUB file is marked for deletion.")
    }
    when (preview?.coverDeleted) {
        true -> append(" The uploaded cover is deleted.")
        false -> append(" No cover file is marked for deletion.")
        null -> append(" The server removes any unshared cover file.")
    }
    preview?.totalLabel?.takeIf { it.isNotBlank() }?.let {
        append("\n\nEstimated storage freed for audio, EPUB and cover files only — $it.")
    }
    if (hasHunt || neverAgain) {
        append("\n\nFiction Hunt keeps each listener’s ratings, reviews and listening history.")
        if (neverAgain) append(" This book stays on your Never again list.")
    }
}

/** What to say once the server has answered a stop. */
fun endingDoneMessage(ending: BookEnding, response: FictionEndingResponse): String = when {
    response.removed -> "Deleted. It is on your Never again list."
    ending == BookEnding.NeverAgain -> "Moved to your Never again list."
    response.enabled == false -> "Moved to DNF. New chapters are paused for everyone."
    else -> "Moved to your DNF list."
}

/** What to say once a book is picked back up. */
fun pickUpDoneMessage(response: FictionEndingResponse): String =
    if (response.enabled == false) {
        "Back on your shelf. New chapters are still paused for everyone."
    } else {
        "Back on your shelf."
    }

/**
 * What a book playing when it is stopped should do: nothing for another book, a pause for this one
 * — so it does not go on into its next chapter — and, when it has been deleted, an empty player,
 * since there is no audio left to resume.
 */
enum class StoppedPlayback { Untouched, Pause, Clear }

fun stoppedPlayback(playingFictionId: Int?, stoppedFictionId: Int, removed: Boolean): StoppedPlayback = when {
    playingFictionId == null || playingFictionId != stoppedFictionId -> StoppedPlayback.Untouched
    removed -> StoppedPlayback.Clear
    else -> StoppedPlayback.Pause
}

// ── Adding a book you have met before ─────────────────────────────────────────────────────────

/**
 * `GET /api/me/hunt/known?url=`: this account's memory of the book at a URL, or null.
 *
 * Matched by the source's own id, never by title, so a different book that happens to share a name
 * is not mistaken for this one.
 */
data class KnownBook(
    @param:Json(name = "memory_id") val memoryId: String? = null,
    /** `dnf`, `never_again`, or null for a book simply heard before. */
    val ending: String? = null,
    @param:Json(name = "fiction_id") val fictionId: Int? = null,
    val title: String = "",
    val author: String? = null,
    @param:Json(name = "canonical_url") val canonicalUrl: String? = null,
    @param:Json(name = "cover_image_url") val coverImageUrl: String? = null,
    val status: String? = null,
    @param:Json(name = "status_label") val statusLabel: String? = null,
    @param:Json(name = "do_not_recommend") val doNotRecommend: Boolean = false,
    /** The overall rating, 1–5, or null when unrated. */
    val overall: Int? = null,
    val notes: HuntNotes = HuntNotes(),
    @param:Json(name = "updated_at") val updatedAt: String? = null,
    @param:Json(name = "on_server") val onServer: Boolean = false,
    val enabled: Boolean? = null,
)

/** The route's own limit on `url` (`routers/hunt.known_work`); it answers 422 past it. */
internal const val MaxKnownBookUrlLength = 2048

/** The warning shown in place of adding, as the web's add form shows it. */
data class KnownBookWarning(val heading: String, val facts: String, val notes: List<String>, val foot: String)

fun knownBookWarning(known: KnownBook): KnownBookWarning {
    val heading = when (BookEnding.fromWire(known.ending)) {
        BookEnding.NeverAgain -> "You swore this one off: Never again"
        BookEnding.Dnf -> "You DNF’d this one"
        null -> "You have listened to this before"
    }
    val facts = listOfNotNull(
        known.title.takeIf { it.isNotBlank() },
        known.author?.takeIf { it.isNotBlank() },
        known.statusLabel?.takeIf { it.isNotBlank() },
        known.overall?.takeIf { it > 0 }?.let { "Overall $it/5" },
        endingDay(known.updatedAt)?.let { "last changed $it" },
        if (known.onServer) "still on this server" else "removed from this server",
    ).joinToString(" · ")
    val notes = listOfNotNull(
        known.notes.stopped?.takeIf { it.isNotBlank() }?.let { "Why you stopped: $it" },
        known.notes.didNotWork?.takeIf { it.isNotBlank() }?.let { "What didn’t work: $it" },
        known.notes.worked?.takeIf { it.isNotBlank() }?.let { "What worked: $it" },
    )
    return KnownBookWarning(
        heading = heading,
        facts = facts,
        notes = notes,
        foot = "Adding it again keeps all of that. Press Add anyway to go ahead.",
    )
}
