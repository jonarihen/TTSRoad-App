package dk.perspektiva.ttsroad.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the browse grid narrows itself by.
 *
 * The behaviour here is invisible from the outside when it is wrong — a grid that has quietly
 * ORed its tags looks exactly like a grid that has ANDed them until you count the rows — so it is
 * tested as the pure list-to-list function it is rather than through a rendered grid.
 */
class FictionBrowseTest {

    private fun fiction(
        id: Int,
        title: String = "Untitled",
        author: String? = null,
        tags: List<String> = emptyList(),
        following: Boolean = true,
        sourceType: String? = null,
        sourceLabel: String? = null,
    ) = FictionSummary(
        id = id,
        title = title,
        author = author,
        tags = tags,
        following = following,
        sourceType = sourceType,
        sourceLabel = sourceLabel,
    )

    // ── tags ──────────────────────────────────────────────────────────────────

    @Test
    fun `two tags means both, not either`() {
        // The web console's rule (`Array.from(activeTags).every(...)`). ORing them would widen the
        // list as you add to it, which is the opposite of what ticking a second box looks like.
        val rows = listOf(
            fiction(id = 1, tags = listOf("litrpg", "progression")),
            fiction(id = 2, tags = listOf("litrpg")),
            fiction(id = 3, tags = listOf("progression")),
        )

        val filtered = rows.browseView(tags = setOf("litrpg", "progression"))

        assertEquals(listOf(1), filtered.map { it.id })
    }

    @Test
    fun `tag matching ignores the casing the server happens to use`() {
        // Royal Road sends "LitRPG"; the filter's own vocabulary is lower-cased. Comparing the two
        // raw would make the tag list offer a box that matches nothing.
        val rows = listOf(fiction(id = 1, tags = listOf("LitRPG", " Progression ")))

        assertTrue(rows.first().hasAllTags(setOf("litrpg")))
        assertTrue(rows.first().hasAllTags(setOf("progression")))
        assertEquals(listOf(1), rows.browseView(tags = setOf("litrpg")).map { it.id })
    }

    @Test
    fun `no tags selected hides nothing`() {
        val rows = listOf(fiction(id = 1), fiction(id = 2, tags = listOf("litrpg")))

        assertEquals(listOf(1, 2), rows.browseView(tags = emptySet()).map { it.id }.sorted())
    }

    @Test
    fun `the tag list keeps its first spelling and sorts unique lowercase filter keys`() {
        val rows = listOf(
            fiction(id = 1, tags = listOf(" LitRPG ", "Adventure")),
            fiction(id = 2, tags = listOf("litrpg", "", "  ")),
        )

        val tags = rows.availableTags()
        assertEquals(listOf("adventure", "litrpg"), tags.keys.toList())
        assertEquals(listOf("Adventure", "LitRPG"), tags.values.toList())
    }

    @Test
    fun `a stored tag nothing carries any more is dropped rather than emptying the grid`() {
        // The failure this prevents: unfollow the only xianxia book, restart, and browse comes back
        // empty with no box on screen to un-tick, because the sheet cannot offer a tag that is no
        // longer in the list.
        val available = listOf("litrpg", "progression")

        assertEquals(setOf("litrpg"), setOf("litrpg", "xianxia").retainingKnownTags(available))
        assertEquals(emptySet<String>(), setOf("xianxia").retainingKnownTags(available))
    }

    // ── sources ───────────────────────────────────────────────────────────────

    @Test
    fun `the ordinary source is named here even though the badge leaves it blank`() {
        // sourceTypeLabel returns null for Royal Road on purpose: a badge on every row saying so
        // distinguishes nothing. A filter is the opposite case — the source most of the shelf comes
        // from is the one worth excluding, and an unnamed blank box cannot be ticked meaningfully.
        val royalRoad = fiction(id = 1, sourceType = SourceType.RoyalRoad)

        assertEquals(null, royalRoad.sourceTypeLabel)
        assertEquals("Royal Road", royalRoad.sourceFilterLabel)
    }

    @Test
    fun `the source list is alphabetical by label with the unknown group last`() {
        val rows = listOf(
            fiction(id = 1, sourceType = SourceType.RoyalRoad),
            fiction(id = 2, sourceType = SourceType.Epub),
            fiction(id = 3, sourceType = null),
            fiction(id = 4, sourceType = SourceType.RoyalRoad),
        )

        // "Unknown" is not a source, it is the absence of one, so it sits at the end rather than
        // sorting under U between real names.
        assertEquals(
            listOf("EPUB", "Royal Road", UnknownSourceLabel),
            rows.availableSources().map { it.label },
        )
        assertEquals(
            listOf(SourceType.Epub, SourceType.RoyalRoad, UnknownSourceKey),
            rows.availableSources().map { it.key },
        )
    }

    @Test
    fun `a shelf that all came from one place offers no unknown group`() {
        val rows = listOf(
            fiction(id = 1, sourceType = SourceType.RoyalRoad),
            fiction(id = 2, sourceType = SourceType.RoyalRoad),
        )

        assertEquals(listOf("Royal Road"), rows.availableSources().map { it.label })
    }

    @Test
    fun `two sources mean either, unlike two tags which mean both`() {
        // The asymmetry that matters: a book carries many tags but exactly one source, so ANDing
        // two sources would always answer with nothing and make the second tick unusable.
        val rows = listOf(
            fiction(id = 1, sourceType = SourceType.RoyalRoad),
            fiction(id = 2, sourceType = SourceType.Epub),
            fiction(id = 3, sourceType = SourceType.Patreon),
        )

        val both = rows.browseView(sourceKeys = setOf(SourceType.RoyalRoad, SourceType.Epub))

        assertEquals(listOf(1, 2), both.map { it.id })
    }

    @Test
    fun `a fiction the server said nothing about is filterable rather than invisible`() {
        // Dropping it from the choices would make the filter lie by subtraction: tick every box and
        // the grid would still be missing rows, with nothing on screen accounting for them.
        val rows = listOf(
            fiction(id = 1, sourceType = null),
            fiction(id = 2, sourceType = SourceType.Epub),
        )

        assertEquals(listOf(1), rows.browseView(sourceKeys = setOf(UnknownSourceKey)).map { it.id })
    }

    @Test
    fun `an unknown adapter key groups under itself rather than splitting in two`() {
        // A newer server's source this build has never heard of. Two books from it must land under
        // one entry, so the raw key is used when there is no label to prefer.
        val rows = listOf(
            fiction(id = 1, sourceType = "scribblehub"),
            fiction(id = 2, sourceType = "scribblehub"),
        )

        assertEquals(listOf("scribblehub"), rows.availableSources().map { it.label })
        assertEquals(listOf(1, 2), rows.browseView(sourceKeys = setOf("scribblehub")).map { it.id })
    }

    @Test
    fun `the server's label wins over the raw key when it sends one`() {
        val row = fiction(id = 1, sourceType = "ao3", sourceLabel = "Archive of Our Own")

        assertEquals("Archive of Our Own", row.sourceFilterLabel)
    }

    @Test
    fun `renaming a source on the server does not drop the saved filter`() {
        // The reason selections are stored by source_type and not by label. An older server offers
        // "ao3"; the next upgrade starts sending "Archive of Our Own" for the same books. A
        // preference holding the display text would match nothing afterwards and silently turn
        // itself off.
        val before = listOf(fiction(id = 1, sourceType = "ao3"))
        val after = listOf(fiction(id = 1, sourceType = "ao3", sourceLabel = "Archive of Our Own"))

        val stored = setOf(before.availableSources().single().key)

        assertEquals("ao3", stored.single())
        assertEquals(stored, stored.retainingKnownSources(after.availableSources().map { it.key }))
        assertEquals("Archive of Our Own", after.availableSources().single().label)
        assertEquals(listOf(1), after.browseView(sourceKeys = stored).map { it.id })
    }

    @Test
    fun `a labelled and an unlabelled row of the same source are one choice, not two`() {
        val rows = listOf(
            fiction(id = 1, sourceType = "ao3"),
            fiction(id = 2, sourceType = "ao3", sourceLabel = "Archive of Our Own"),
        )

        val options = rows.availableSources()

        assertEquals(1, options.size)
        assertEquals("Archive of Our Own", options.single().label)
    }

    @Test
    fun `the unknown bucket cannot be impersonated by a real adapter named unknown`() {
        // The bucket key is deliberately not a plausible source_type, so a server that one day
        // ships an adapter called "unknown" gets its own group rather than swallowing the books
        // nobody could identify.
        val rows = listOf(
            fiction(id = 1, sourceType = null),
            fiction(id = 2, sourceType = "unknown"),
        )

        assertEquals(listOf(1), rows.browseView(sourceKeys = setOf(UnknownSourceKey)).map { it.id })
        assertEquals(listOf(2), rows.browseView(sourceKeys = setOf("unknown")).map { it.id })
    }

    @Test
    fun `an empty source selection is not a filter`() {
        val rows = listOf(fiction(id = 1, sourceType = SourceType.Epub), fiction(id = 2))

        assertEquals(listOf(1, 2), rows.browseView(sourceKeys = emptySet()).map { it.id })
    }

    @Test
    fun `a stored source from a different server is dropped rather than emptying the grid`() {
        // Sharper than the tag case: a source selection survives signing into another server, where
        // Patreon may name nothing at all. The caller persists what this returns — masking it
        // without writing it back would leave the selection dormant, to switch itself on again the
        // day the shelf gains its first Patreon book.
        val available = listOf(SourceType.RoyalRoad, SourceType.Epub)

        assertEquals(
            setOf(SourceType.Epub),
            setOf(SourceType.Epub, SourceType.Patreon).retainingKnownSources(available),
        )
        assertEquals(emptySet<String>(), setOf(SourceType.Patreon).retainingKnownSources(available))
    }

    // ── scope ─────────────────────────────────────────────────────────────────

    @Test
    fun `following shows the shelf and all shows the server`() {
        val rows = listOf(
            fiction(id = 1, following = true),
            fiction(id = 2, following = false),
            fiction(id = 3, following = true),
        )

        assertEquals(listOf(1, 3), rows.browseView(scope = BrowseScope.Following).map { it.id })
        assertEquals(listOf(1, 2, 3), rows.browseView(scope = BrowseScope.All).map { it.id }.sorted())
    }

    @Test
    fun `on a server without per-user libraries both tabs hold the same list`() {
        // `following` defaults to true precisely so that a server with no shelf concept does not
        // read as "you follow nothing" and hand back an empty FOLLOWING tab.
        val rows = listOf(fiction(id = 1), fiction(id = 2))

        assertEquals(
            rows.browseView(scope = BrowseScope.All).map { it.id },
            rows.browseView(scope = BrowseScope.Following).map { it.id },
        )
    }

    @Test
    fun `the tab counts are over the whole list, not over what the filters left`() {
        // A tab says what it switches *to*. Recomputing it against the active filter would make
        // both tabs read as whatever is currently drawn.
        val rows = listOf(
            fiction(id = 1, tags = listOf("litrpg"), following = true),
            fiction(id = 2, following = true),
            fiction(id = 3, following = false),
        )

        assertEquals(2, rows.browseScopeCount(BrowseScope.Following))
        assertEquals(3, rows.browseScopeCount(BrowseScope.All))
    }

    @Test
    fun `browse opens on everything, unlike the web console's library page`() {
        // Deliberate divergence, recorded so it is not "fixed" back: HOME is already this app's
        // shelf, so opening BROWSE on the shelf too would hide the only list a new book can be
        // found in. See BrowseScope.Default.
        assertEquals(BrowseScope.All, BrowseScope.Default)
    }

    // ── text ──────────────────────────────────────────────────────────────────

    @Test
    fun `the search field looks at title, author and tags`() {
        val rows = listOf(
            fiction(id = 1, title = "The Lighthouse"),
            fiction(id = 2, author = "Lighthouse Keeper"),
            fiction(id = 3, tags = listOf("lighthouse")),
            fiction(id = 4, title = "Something else"),
        )

        assertEquals(listOf(1, 2, 3), rows.browseView(query = "lighthouse").map { it.id }.sorted())
    }

    @Test
    fun `a blank search matches everything, whitespace included`() {
        val rows = listOf(fiction(id = 1), fiction(id = 2))

        assertEquals(2, rows.browseView(query = "   ").size)
    }

    // ── the three together ────────────────────────────────────────────────────

    @Test
    fun `scope, tags and text all apply, and the result is still ordered`() {
        val rows = listOf(
            fiction(id = 1, title = "Zed", tags = listOf("litrpg"), following = true),
            fiction(id = 2, title = "Alpha", tags = listOf("litrpg"), following = true),
            fiction(id = 3, title = "Beta", tags = listOf("litrpg"), following = false),
            fiction(id = 4, title = "Gamma", tags = listOf("romance"), following = true),
        )

        val filtered = rows.browseView(
            scope = BrowseScope.Following,
            tags = setOf("litrpg"),
            query = "",
            sort = FictionSort.Title,
        )

        assertEquals(listOf(2, 1), filtered.map { it.id })
    }

    @Test
    fun `filtering does not disturb the caller's list`() {
        val rows = listOf(fiction(id = 1, title = "Zed"), fiction(id = 2, title = "Alpha"))

        rows.browseView(query = "zed", sort = FictionSort.Title)

        assertEquals(listOf(1, 2), rows.map { it.id })
    }

    @Test
    fun `endings precede counts sources tags filtering and sorting even when a following flag is stale`() {
        val books = listOf(
            fiction(1, "Zed", tags = listOf("Travel"), sourceType = "epub"),
            fiction(2, "Atlas", tags = listOf("Travel"), sourceType = "epub", following = false),
            fiction(3, "Atlas", tags = listOf("Hidden"), sourceType = "ao3", following = false),
            fiction(4, "Zed", tags = listOf("Hidden"), sourceType = "ao3"),
        )
        val catalogue = BrowseCatalogue(books, mapOf(3 to BookEnding.Dnf, 4 to BookEnding.NeverAgain))
        val regular = catalogue.books(null)
        assertEquals(mapOf(BrowseScope.Following to 1, BrowseScope.All to 2), catalogue.counts)
        assertEquals(mapOf(BookEnding.Dnf to 1, BookEnding.NeverAgain to 1), catalogue.stoppedCounts)
        assertEquals(setOf("travel"), regular.availableTags().keys)
        assertEquals(listOf("epub"), regular.availableSources().map { it.key })
        assertEquals(listOf(2, 1), regular.browseView(sort = FictionSort.Title).map { it.id })
        assertEquals(1, regular.browseView(BrowseScope.Following, query = "Zed").single().id)
        assertEquals(2, regular.browseView(query = "atlas").single().id)
        assertTrue(regular.browseView(tags = setOf("hidden")).isEmpty())
        assertEquals(3, catalogue.books(BookEnding.Dnf).single().id)
        assertEquals(4, catalogue.books(BookEnding.NeverAgain).single().id)
        assertEquals(books, BrowseCatalogue(books, null).books(null))
    }

    @Test
    fun `a server page full of hidden books is empty even with snippets and a capped count`() {
        val page = SearchGroup(
            items = listOf(SearchHit(fictionId = 2), SearchHit(chapterId = 44, snippet = "Unknown owner")),
            total = 500, capped = true, hasMore = true,
        )
        val hits = SearchResponse("words", page, page, page, indexed = true, total = 1500)
        val visible = hits.forBrowse(listOf(fiction(1)))
        assertEquals(SearchResponse(query = "words", indexed = true), visible)
        val explicit = hits.forBrowse(listOf(fiction(2)))
        assertEquals(3, explicit.total)
        assertEquals(1, explicit.text.total)
        assertFalse(explicit.chapters.capped)
        assertEquals(2, explicit.fictions.items.single().fictionId)
    }

    // ── the empty state ───────────────────────────────────────────────────────

    @Test
    fun `an empty grid names the narrowing that emptied it`() {
        // "No fictions found" is a lie in three of these four cases, and the lie is expensive: it
        // reads as the server having lost the shelf rather than as a filter the user can undo.
        assertEquals(
            "No matches for \"lighthouse\"",
            browseEmptyMessage("lighthouse", emptySet(), BrowseScope.All),
        )
        assertEquals(
            "Nothing tagged litrpg",
            browseEmptyMessage("", setOf("litrpg"), BrowseScope.All),
        )
        assertEquals(
            "Nothing carries all 2 tags",
            browseEmptyMessage("", setOf("litrpg", "romance"), BrowseScope.All),
        )
        assertEquals(
            "You are not following anything yet",
            browseEmptyMessage("", emptySet(), BrowseScope.Following),
        )
        assertEquals("No books found", browseEmptyMessage("", emptySet(), BrowseScope.All))
    }

    @Test
    fun `a search names itself even with a tag also on`() {
        // The search is the thing just typed, so it is the cause worth naming first.
        assertEquals(
            "No matches for \"zzz\"",
            browseEmptyMessage("zzz", setOf("litrpg"), BrowseScope.Following),
        )
    }

    @Test
    fun `an empty grid names a source filter as readily as a tag one`() {
        assertEquals(
            "Nothing from EPUB",
            browseEmptyMessage("", emptySet(), BrowseScope.All, setOf("EPUB")),
        )
        assertEquals(
            "Nothing from the 2 selected sources",
            browseEmptyMessage("", emptySet(), BrowseScope.All, setOf("EPUB", "Patreon")),
        )
    }

    @Test
    fun `a tag is named ahead of a source, and a filter ahead of the scope`() {
        // Order of blame: the tag sheet is the likelier of the two to have just been touched, and
        // either beats "you follow nothing", which is a standing condition rather than an action.
        assertEquals(
            "Nothing tagged litrpg",
            browseEmptyMessage("", setOf("litrpg"), BrowseScope.All, setOf("EPUB")),
        )
        assertEquals(
            "Nothing from EPUB",
            browseEmptyMessage("", emptySet(), BrowseScope.Following, setOf("EPUB")),
        )
    }

    @Test
    fun `a whitespace-only search is not treated as a search`() {
        assertFalse(browseEmptyMessage("  ", emptySet(), BrowseScope.All).contains("matches"))
    }
}
