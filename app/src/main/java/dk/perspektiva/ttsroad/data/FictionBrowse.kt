package dk.perspektiva.ttsroad.data

/**
 * Everything the browse grid narrows itself by, before [sortedForBrowsing] puts what is left in
 * order.
 *
 * Pure functions over a list rather than logic inside the composable, for the reason every other
 * `data/` view helper is: what a filter *does* is the whole behaviour, it is invisible from the
 * outside when it is wrong, and a Compose test that has to build a grid to find out whether "two
 * tags" means "either" or "both" is testing the wrong thing.
 *
 * The web console's library controls are the contract being matched here (`ttsroadApplyLibrary` in
 * `app/static/app.js`): a text field over title/author/tags, a tag multi-select that ANDs, and a
 * followed/everything split. Where the two could reasonably differ they are kept the same on
 * purpose — someone who has learned the shelf in a browser should not have to learn it again on
 * the phone.
 */

/** Which half of the server the grid is showing. */
enum class BrowseScope(val label: String) {
    /** The caller's own shelf: the fictions they follow. */
    Following("FOLLOWING"),

    /** Every book still in circulation for this listener, including ordinary unfollowed books. */
    All("ALL"),
    ;

    companion object {
        /**
         * What browse opens on: everything.
         *
         * Deliberately the opposite of the web console, whose `/` defaults to `scope=followed` —
         * and the difference is navigation, not taste. There, Library *is* the home page, so the
         * shelf is what home should show. Here HOME is already the shelf, and BROWSE is the
         * separate screen a fiction is found and followed *from*; opening it on the shelf would
         * make it a second copy of home and hide the only list a new book can be discovered in.
         * [Following] is the narrowing this adds, not the starting point.
         */
        val Default: BrowseScope = All
    }
}

/**
 * Split the complete live catalogue before deriving counts, filter choices or hits. A book can
 * belong to just one list. A null ending means the usual catalogue, even for an unfollowed book.
 * A null map means the server has no stopped-book feature.
 */
internal class BrowseCatalogue(fictions: List<FictionSummary>, endings: Map<Int, BookEnding>?) {
    private val byEnding = fictions.groupBy { endings?.get(it.id) }

    fun books(ending: BookEnding?): List<FictionSummary> = byEnding[ending].orEmpty()

    val counts = BrowseScope.entries.associateWith(books(null)::browseScopeCount)
    val stoppedCounts = endings?.let { BookEnding.entries.associateWith { ending -> books(ending).size } }
}

/**
 * The server searches the whole installation. Match its hits to eligible books by ID, without
 * requiring that a passage search also match the book's title. Totals for unseen pages include
 * other shelves, so count only the results shown here.
 */
internal fun SearchResponse.forBrowse(books: List<FictionSummary>): SearchResponse {
    val allowed = books.mapTo(hashSetOf()) { it.id }
    fun SearchGroup.visible(): SearchGroup {
        val hits = items.filter { it.fictionId in allowed }
        return SearchGroup(items = hits, total = hits.size)
    }
    val booksFound = fictions.visible()
    val titlesFound = chapters.visible()
    val passagesFound = text.visible()
    return copy(
        fictions = booksFound, chapters = titlesFound, text = passagesFound,
        total = booksFound.total + titlesFound.total + passagesFound.total,
    )
}

/**
 * Reads a stored scope name back, falling back to [BrowseScope.Default].
 *
 * Same rule as [chapterFilterFromStored]: an unrecognised stored value must land on the *showing*
 * end of the setting rather than the hiding end, because a list that looks empty for reasons
 * nothing on screen explains is the worst outcome available here.
 */
fun browseScopeFromStored(stored: String?): BrowseScope =
    BrowseScope.entries.firstOrNull { it.name == stored } ?: BrowseScope.Default

/** Sorted by filter key. Keep the first spelling on the shelf for labels such as LitRPG. */
fun List<FictionSummary>.availableTags(): Map<String, String> {
    val labels = sortedMapOf<String, String>()
    for (book in this) {
        for (raw in book.tags) {
            val label = raw.trim()
            if (label.isNotEmpty()) labels.putIfAbsent(label.lowercase(), label)
        }
    }
    return labels
}

/**
 * One source the shelf actually holds: the stable key it is filtered and stored by, and the name
 * to put on the checkbox.
 *
 * The two are separate on purpose. [key] comes from `source_type`, which the backend picks from the
 * adapter and does not reword; [label] is presentation, and the server can start sending a nicer
 * one for the same source at any upgrade. Storing the label would mean an upgrade that renames
 * `ao3` to "Archive of Our Own" silently drops a saved filter, because the stored text would no
 * longer match anything on offer.
 */
data class SourceOption(val key: String, val label: String)

/**
 * The sources the shelf holds, as filter choices.
 *
 * A fiction the server said nothing about is counted under [UnknownSourceKey] rather than dropped.
 * Silently omitting those would make the filter lie by subtraction — tick every box and the grid
 * would still be missing rows, with no box on screen accounting for them.
 *
 * Where a key appears with a label on one row and without on another — a server labelling only
 * what it has an adapter name for — the label wins, so the group is named rather than showing a
 * raw key next to a friendly one.
 *
 * Alphabetical by label, with the unknown group last wherever it falls: it is not a source, it is
 * the absence of one, and sorting it under "U" would bury it among real names.
 */
fun List<FictionSummary>.availableSources(): List<SourceOption> {
    val labels = LinkedHashMap<String, String>()
    forEach { fiction ->
        val key = fiction.sourceFilterKey
        val label = fiction.sourceFilterLabel?.trim()?.takeIf(String::isNotEmpty)
            ?: if (key == UnknownSourceKey) UnknownSourceLabel else key
        val existing = labels[key]
        // A label equal to the key is `sourceFilterLabel` having fallen back to the raw adapter
        // name because this row carried none. It is a placeholder, so any real name beats it —
        // otherwise whichever row happened to come first would decide, and a shelf where only some
        // rows are labelled would show "ao3" purely because of payload order.
        if (existing == null || (existing == key && label != key)) labels[key] = label
    }
    val options = labels.map { (key, label) -> SourceOption(key = key, label = label) }
    return options.filter { it.key != UnknownSourceKey }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label }) +
        options.filter { it.key == UnknownSourceKey }
}

/**
 * The stored key for a fiction whose source the server never reported.
 *
 * Deliberately not a plausible `source_type`: a server that one day ships an adapter literally
 * called "unknown" must not collide with the bucket for books it said nothing about.
 */
const val UnknownSourceKey: String = "__unknown__"

/** What the unknown bucket is called on screen. See [availableSources] for why it exists. */
const val UnknownSourceLabel: String = "Unknown"

/**
 * Whether [this] came from any of [sourceKeys].
 *
 * **OR, unlike the tag filter's AND** — and the difference is not an inconsistency. A book carries
 * many tags at once, so "both of these" is a meaningful narrowing; it has exactly one source, so
 * ANDing two sources would always match nothing. Ticking two boxes here means "either", which is
 * the only reading that leaves the control usable. The web console's source filter behaves the
 * same way for the same reason.
 */
fun FictionSummary.hasAnySource(sourceKeys: Set<String>): Boolean {
    if (sourceKeys.isEmpty()) return true
    return sourceFilterKey in sourceKeys
}

/**
 * Drop source selections that nothing on the shelf carries any more.
 *
 * The counterpart to [retainingKnownTags]. **The caller has to persist what this returns**, not
 * merely filter the grid with it: a masked-but-stored selection is dormant rather than gone, and
 * the day the shelf gains its first EPUB a filter nobody remembers setting would switch itself on
 * and hide everything else. See the write-back in the browse screen.
 */
fun Set<String>.retainingKnownSources(available: Collection<String>): Set<String> {
    if (isEmpty()) return this
    val known = available.toSet()
    return filterTo(mutableSetOf()) { it in known }
}

/**
 * Whether [this] carries every one of [tags].
 *
 * AND, not OR, matching the web console. Two tags selected means "books that are both", which is
 * the reading that makes a second tag useful: ORing them widens the list, and a filter that grows
 * the list when you add to it is a filter nobody uses twice.
 */
fun FictionSummary.hasAllTags(tags: Set<String>): Boolean {
    if (tags.isEmpty()) return true
    val own = this.tags.mapTo(mutableSetOf()) { it.trim().lowercase() }
    return own.containsAll(tags)
}

/** Whether [this] matches free text typed into the browse field: title, author or any tag. */
fun FictionSummary.matchesBrowseQuery(query: String): Boolean {
    val needle = query.trim().lowercase()
    if (needle.isEmpty()) return true
    if (title.lowercase().contains(needle)) return true
    if (author?.lowercase()?.contains(needle) == true) return true
    return tags.any { it.lowercase().contains(needle) }
}

/**
 * Whether [this] belongs in [scope].
 *
 * [FictionSummary.following] defaults to true, which is what makes this correct on a server without
 * per-user libraries: there, every fiction is effectively followed, both tabs hold the same list,
 * and the caller does not draw the tabs at all.
 */
fun FictionSummary.inScope(scope: BrowseScope): Boolean = when (scope) {
    BrowseScope.All -> true
    BrowseScope.Following -> following
}

/**
 * The rows the browse grid should draw: narrowed by scope, tags and text, then ordered by [sort].
 *
 * Filter first, then order — the other way round sorts rows that are about to be discarded, which
 * on a large shelf means sorting the whole catalogue to show twelve of it.
 */
fun List<FictionSummary>.browseView(
    scope: BrowseScope = BrowseScope.All,
    tags: Set<String> = emptySet(),
    sourceKeys: Set<String> = emptySet(),
    query: String = "",
    sort: FictionSort = FictionSort.Default,
): List<FictionSummary> = browseCandidates(scope, tags, sourceKeys)
    .filter { it.matchesBrowseQuery(query) }
    .sortedForBrowsing(sort)

/** Local title matching and server passage matching start with exactly the same shelf. */
internal fun List<FictionSummary>.browseCandidates(
    scope: BrowseScope,
    tags: Set<String>,
    sourceKeys: Set<String>,
): List<FictionSummary> {
    if (scope == BrowseScope.All && tags.isEmpty() && sourceKeys.isEmpty()) return this
    return filter { it.inScope(scope) && it.hasAllTags(tags) && it.hasAnySource(sourceKeys) }
}

/**
 * How many fictions each scope tab would show, for the counts on the tabs themselves.
 *
 * Counted over the *unfiltered* list on purpose. A tab saying "FOLLOWING 12" while a tag filter is
 * narrowing the grid to three is telling the truth about what the tab switches to; recomputing it
 * against the active filter would make both tabs read as whatever is on screen, which answers a
 * question nobody asked.
 */
fun List<FictionSummary>.browseScopeCount(scope: BrowseScope): Int = count { it.inScope(scope) }

/**
 * Drop selections that nothing on the shelf carries any more.
 *
 * A tag lives on fictions, not on the account, so unfollowing the only book with `xianxia` — or
 * an admin retagging it — leaves a stored selection that matches nothing. Without this the grid
 * would come back empty after a restart with no visible cause, since the filter sheet cannot show
 * a box for a tag that is no longer in the list.
 */
fun Set<String>.retainingKnownTags(available: Collection<String>): Set<String> {
    if (isEmpty()) return this
    val known = available.toSet()
    return filterTo(mutableSetOf()) { it in known }
}

/**
 * What an empty browse grid says, naming the narrowing that emptied it.
 *
 * "No fictions found" was the only message before, and it is a lie in three of the four ways the
 * grid can come up empty: with a tag ticked, or on the FOLLOWING tab of a server full of books,
 * the shelf is fine and a filter is doing it. Naming the cause is what turns a dead end into a
 * control the user knows to go and undo — the web console draws the same distinction with its
 * "not following anything yet" state.
 *
 */
fun browseEmptyMessage(
    query: String,
    tags: Set<String>,
    scope: BrowseScope,
    sources: Set<String> = emptySet(),
    stopped: BookEnding? = null,
): String {
    val trimmed = query.trim()
    // Most specific cause first: with both a search and a tag on, the search is the one just
    // typed, so it is the one to mention.
    return when {
        trimmed.isNotEmpty() -> "No matches for \"$trimmed\""
        tags.size == 1 -> "Nothing tagged ${tags.first()}"
        tags.size > 1 -> "Nothing carries all ${tags.size} tags"
        // Below tags, because a tag filter is the likelier of the two to have just been touched,
        // and above scope for the same reason the others are: a filter the user set beats a
        // standing condition of the shelf.
        sources.size == 1 -> "Nothing from ${sources.first()}"
        sources.size > 1 -> "Nothing from the ${sources.size} selected sources"
        stopped != null -> "No books in ${stopped.title}"
        scope == BrowseScope.Following -> "You are not following anything yet"
        else -> "No books found"
    }
}
