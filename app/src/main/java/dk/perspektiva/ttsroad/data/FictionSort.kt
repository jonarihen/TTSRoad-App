package dk.perspektiva.ttsroad.data

/**
 * How the browse grid is ordered (#164).
 *
 * The shelf could not be ordered by anything until this existed: "All fictions" offered a text
 * filter and rendered the server's own order, so finding the book that gained a chapter yesterday
 * meant remembering its name.
 *
 * ## Why the dates are trustworthy as strings
 *
 * [FictionSummary.createdAt] and [FictionSummary.updatedAt] arrive from the backend's `_utc_iso`,
 * which is `isoformat(timespec="seconds") + "Z"` — always UTC, always second precision, always the
 * same width, e.g. `2026-07-01T09:15:00Z`. For that shape, lexicographic order *is* chronological
 * order, so these compare as strings rather than being parsed. That is a deliberate choice and not
 * a shortcut: parsing introduces a failure path on every row of a list that has to scroll smoothly,
 * to answer a question the format already answers. It holds only while every value comes from that
 * one formatter, which is why it is written down here rather than left to be rediscovered.
 *
 * A value that is null — an older server that never sent the field — sorts **last** in every date
 * order, rather than first or wherever a null happens to land. "We were not told" is not "a long
 * time ago", and letting it read as the latter would put a whole shelf of unknowns above the book
 * that actually just updated.
 */
enum class FictionSort(val label: String) {
    /**
     * The books that gained a chapter most recently, first — the shelf's "what's new".
     *
     * Sorts on [FictionSummary.lastChapterAt], which is `max(created_at)` over the fiction's
     * chapters and therefore moves only when a chapter actually arrived. This replaces an order
     * that read [FictionSummary.updatedAt]: an `onupdate` row clock the poller bumps on every sweep
     * before it knows whether anything was found, which ordered the shelf by the last poll rather
     * than by news. The web console made the same correction in #189, down to aliasing the stored
     * value — see [fictionSortFromStored].
     *
     * A fiction with no chapters, and every fiction on a server too old to send the field, sorts to
     * the tail: null here is *unknown*, and the two cases are not distinguishable from the payload.
     */
    NewChapters("New chapters first"),

    /**
     * The fictions this caller heard most recently, first.
     *
     * Reads [LibraryProgress.lastListenedAt], not any fiction row clock: listening is per-account
     * state, and another listener hearing the same book must not move this shelf. A never-heard book
     * and every book on a server predating TTSRoad#339 both carry null and sort to the tail.
     */
    RecentlyListened("Recently listened"),

    /** Most recently tracked first — the shelf in the order it was built, newest end first. */
    RecentlyAdded("Recently added"),

    /** The default, and the order everything before #164 was stuck with. */
    Title("Title A–Z"),

    /** Author name, with the unattributed sorted last rather than under an empty heading. */
    Author("Author A–Z"),

    /** Greatest absolute listening time still unheard first. Missing aggregates sort last. */
    MostLeft("Most left to hear"),

    /** Greatest unheard share first: an untouched short book precedes a mostly-heard long one. */
    LeastFinished("Least finished"),

    /** Highest rated first. Unrated books sort last, for the same reason nulls do everywhere here. */
    Rating("Source rating"),

    /**
     * Longest book first, by the number of chapters the server has tracked.
     *
     * Counts every chapter, converted or not, because that is what "how long is this" asks. The
     * order the web console calls "Most chapters", and the reason it is not derived from
     * [FictionSummary.doneChapters] is that a book halfway through its first conversion is still a
     * long book.
     */
    MostChapters("Most chapters"),

    /**
     * Furthest through conversion first — the share of chapters that have audio.
     *
     * About the *pipeline*, not about listening: [LeastFinished] is how much of a book is left to
     * hear, this is how much of it the server has finished narrating. A book with no chapters at
     * all reads as 0% and sorts to the bottom, which is where a book with nothing to play belongs.
     */
    PercentConverted("% converted"),
    ;

    companion object {
        /** What a fresh install browses with. Alphabetical is the order nobody has to be taught. */
        val Default: FictionSort = Title
    }
}

/**
 * Order [this] by [sort], leaving the caller's list untouched.
 *
 * Ties keep the order they arrived in: `sortedWith` is stable, so two books added in the same
 * second, or two unrated books, stay in the server's order instead of shuffling between
 * recompositions. That matters more than it sounds — an unstable comparator here would make a grid
 * appear to reorder itself while the user was looking at it.
 */
fun List<FictionSummary>.sortedForBrowsing(sort: FictionSort): List<FictionSummary> =
    when (sort) {
        FictionSort.NewChapters -> sortedWith(descendingNullsLast { it.lastChapterAt })
        // In-flight listening also supplies ISO instants with offsets and fractional seconds.
        // Parse each value once per sort. A string comparison misorders 01.5Z before 01Z.
        FictionSort.RecentlyListened -> map { it to parseServerInstant(it.progress?.lastListenedAt) }
            .sortedByDescending { it.second }
            .map { it.first }
        FictionSort.RecentlyAdded -> sortedWith(descendingNullsLast { it.createdAt })
        FictionSort.Title -> sortedWith(
            compareBy(String.CASE_INSENSITIVE_ORDER) { it.title },
        )

        FictionSort.Author -> sortedWith(
            ascendingNullsLast { it.author?.takeIf(String::isNotBlank) },
        )

        FictionSort.MostLeft -> sortedWith(descendingNullsLast { it.progress?.remainingSeconds })
        FictionSort.LeastFinished -> sortedWith(descendingNullsLast { it.progress?.remainingFraction })
        FictionSort.Rating -> sortedWith(descendingNullsLast { it.rating })
        FictionSort.MostChapters -> sortedWith(descendingNullsLast { it.totalChapters })
        FictionSort.PercentConverted -> sortedWith(descendingNullsLast { it.readyFraction })
    }

/** Biggest first, with anything the server did not tell us about at the end. */
private fun <T : Comparable<T>> descendingNullsLast(
    key: (FictionSummary) -> T?,
): Comparator<FictionSummary> = Comparator { left, right ->
    val a = key(left)
    val b = key(right)
    when {
        a == null && b == null -> 0
        a == null -> 1
        b == null -> -1
        else -> b.compareTo(a)
    }
}

/** Smallest first — used for names — with the unknown at the end rather than at the top. */
private fun ascendingNullsLast(
    key: (FictionSummary) -> String?,
): Comparator<FictionSummary> = Comparator { left, right ->
    val a = key(left)
    val b = key(right)
    when {
        a == null && b == null -> 0
        a == null -> 1
        b == null -> -1
        else -> String.CASE_INSENSITIVE_ORDER.compare(a, b)
    }
}
