package dk.perspektiva.ttsroad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SearchGroup
import dk.perspektiva.ttsroad.data.SearchResponse
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.forBrowse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Server search is grouped by books, chapter titles and passages, all sharing a single offset.
 * Keep raw pages in this login's memory so switching filters can reclassify them without losing
 * hits. The UI only receives the filtered rows and counts. Saved state holds the term and how
 * far we read, never the books, titles or snippets.
 */
internal class BrowseSearch(initial: String = "", readThrough: Int = 0) {
    var query by mutableStateOf(initial)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var more by mutableStateOf(false)
        private set
    private var combined by mutableStateOf<SearchResponse?>(null)
    private var offset = 0
    private var submitted = readThrough > 0
    val savedDepth: Int get() = if (submitted) offset.coerceAtLeast(1) else 0

    /** A fresh identity distinguishes retrying the same term from an obsolete, slow response. */
    class Request(val term: String, val through: Int)
    var pending by mutableStateOf<Request?>(if (submitted) Request(query.trim(), readThrough) else null)
        private set

    fun visible(eligible: List<FictionSummary>): SearchResponse? = combined?.forBrowse(eligible)

    fun edit(term: String) {
        if (query == term) return
        query = term
        reset()
    }

    private fun reset() {
        submitted = false
        pending = null
        combined = null
        offset = 0
        more = false
        error = null
    }

    fun request(next: Boolean = false) {
        if (query.isBlank() || pending != null) return
        if (!next) reset()
        submitted = true
        error = null
        pending = Request(query.trim(), offset + 1)
    }

    suspend fun load(repository: TtsRoadRepository, eligible: List<FictionSummary>) {
        val request = pending ?: return
        try {
            val owner = repository.currentSession()
            var pages = 0
            val before = visible(eligible)?.total ?: 0
            do {
                val page = repository.browseSearchPage(request.term, offset, owner)
                currentCoroutineContext().ensureActive()
                if (request !== pending) return
                if (!owner.isSameSession(repository.currentSession())) {
                    query = ""
                    reset()
                    return
                }
                currentCoroutineContext().ensureActive()
                if (request !== pending) return
                val groups = listOf(page.fictions, page.chapters, page.text)
                val width = groups.maxOf { it.items.size }
                more = groups.any { it.hasMore || (it.capped && it.items.size >= PageSize) }
                if (width == 0 && more) {
                    error = "The server skipped a search page. Try again."
                    break
                }
                val next = combine(combined, page, request.term)
                if (more && next.total == combined?.total) {
                    // A server ignoring offset must not keep inviting requests for the same page.
                    error = "The server repeated a search page. Results may be incomplete."
                    more = false
                    break
                }
                combined = next
                offset += width
                pages++
                // Bound automatic network work for a whole library of ineligible books. Keep an
                // explicit continuation until every group has run out. A restore replays only the
                // depth that was loaded when the activity was last visible.
            } while (more && (offset < request.through ||
                    (pages < AutomaticPages && (visible(eligible)?.total ?: 0) - before < PageSize)))
            if (request === pending) pending = null
        } catch (e: CancellationException) {
            // Leaving for the reader can cancel the request. Resume on return, from this offset.
            throw e
        } catch (e: Exception) {
            if (request !== pending) return
            error = e.userMessage("Search failed")
            pending = null
        }
    }

    private fun combine(previous: SearchResponse?, page: SearchResponse, term: String): SearchResponse {
        fun join(before: SearchGroup?, group: SearchGroup): SearchGroup {
            val hits = (before?.items.orEmpty() + group.items).distinct()
            return SearchGroup(items = hits, total = hits.size)
        }
        val books = join(previous?.fictions, page.fictions)
        val titles = join(previous?.chapters, page.chapters)
        val passages = join(previous?.text, page.text)
        return SearchResponse(
            query = term,
            fictions = books,
            chapters = titles,
            text = passages,
            indexed = page.indexed && previous?.indexed != false,
            total = books.total + titles.total + passages.total,
        )
    }

    private companion object {
        const val PageSize = 20
        const val AutomaticPages = 4
    }
}
