package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonReader
import com.squareup.moshi.Moshi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Null means the server has no stopped-book support. Only catalogue IDs leave this lookup. */
internal suspend fun TtsRoadApi.browseEndings(
    fictions: List<FictionSummary>,
    capabilities: ServerCapabilities,
    moshi: Moshi,
): Map<Int, BookEnding>? {
    if (!capabilities.hasBrowseEndings) return null
    val catalogue = fictions.filter { it.id > 0 }.associateBy { it.id }
    if (catalogue.isEmpty()) return emptyMap()
    val endings = mutableMapOf<Int, BookEnding>()
    if (capabilities.libraryEndings) {
        val shelves = libraryEndings()
        for (ending in BookEnding.entries) {
            for (book in shelves.books(ending)) {
                val id = book.fictionId ?: continue
                // A fresh shelf can be ahead of Browse's cached following flag.
                if (id in catalogue) endings[id] = ending
            }
        }
        // Count removed books too. They occupy a slot in the latest 100.
        if (BookEnding.entries.none { (shelves.totals[it.wire] ?: 0) > shelves.books(it).size }) return endings
    }

    // Older servers and overflowing shelves need one extra read. Hunt feedback alone cannot
    // stop a book the listener follows. Preserve the server's own verdict for every known ID.
    if (catalogue.values.none { !it.following && it.id !in endings }) return endings
    check(capabilities.fictionHunt) { "This server can’t check the full list of stopped books." }
    val bySource by lazy {
        catalogue.values.filter { !it.sourceType.isNullOrBlank() && !it.sourceId.isNullOrBlank() }
            .groupBy({ it.sourceType to it.sourceId }, { it.id })
    }
    val adapter = moshi.adapter(BrowseMemory::class.java).nonNull()
    val context = currentCoroutineContext()
    huntFictions().use { body ->
        val reader = JsonReader.of(body.source())
        reader.beginArray()
        while (reader.hasNext()) {
            context.ensureActive()
            val memory = checkNotNull(adapter.fromJson(reader))
            val feedback = memory.feedback
            val ending = HuntFeedback(feedback.status, feedback.doNotRecommend).ending ?: continue
            val id = memory.fictionId ?: memory.identity?.resolve(bySource) ?: continue
            if (catalogue[id]?.following == false) endings.putIfAbsent(id, ending)
        }
        reader.endArray()
        if (reader.peek() != JsonReader.Token.END_DOCUMENT) throw JsonDataException("Unexpected data after Hunt memories")
    }
    return endings
}

// The array is unbounded. Decode one row at a time and skip notes, reviews and progress.
private data class BrowseMemory(
    @param:Json(name = "fiction_id") val fictionId: Int? = null,
    val identity: BrowseIdentity? = null,
    val feedback: BrowseFeedback,
)

private data class BrowseFeedback(
    val status: String? = null,
    @param:Json(name = "do_not_recommend") val doNotRecommend: Boolean = false,
)

private data class BrowseIdentity(
    @param:Json(name = "source_type") val sourceType: String? = null,
    @param:Json(name = "source_id") val sourceId: String? = null,
    val aliases: List<BrowseIdentity> = emptyList(),
) {
    // A deleted book can be added back with a different library ID. Match it only if all
    // known source identities point to one live row, as in the server's dnf._resolve_fictions.
    fun resolve(bySource: Map<Pair<String?, String?>, List<Int>>): Int? =
        (aliases + this).flatMap { bySource[it.sourceType to it.sourceId].orEmpty() }.distinct().singleOrNull()
}
