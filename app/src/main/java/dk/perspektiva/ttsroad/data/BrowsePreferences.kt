package dk.perspektiva.ttsroad.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * How the browse grid was last left: its order, its tag filter and which scope tab was open.
 *
 * These were `rememberSaveable` before, which survives rotation and a trip into a fiction and back
 * — and nothing else. A sort order picked on Monday was gone by Tuesday because Android had reaped
 * the process overnight, which is the one time you would notice, and the web console has persisted
 * exactly these three in `localStorage` all along. Somebody who browses by "Recently updated" in a
 * browser and by "Title A–Z" on their phone did not choose that.
 *
 * Its own DataStore, alongside [ChapterListPreferences] and [DownloadPreferences], for the reason
 * given there: this is a view setting rather than session state, so it has no business being
 * cleared by signing out — nor being carried to the account, where the server has no concept of it.
 */
private val Context.browseDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ttsroad_browse",
)

/**
 * Orders that no longer exist, mapped to what the person who chose them was asking for.
 *
 * `RecentlyUpdated` sorted on `updated_at`, a row clock the poller bumped on every sweep, so it
 * ordered the shelf by the last poll rather than by news. Anyone who picked it meant *show me what
 * got a new chapter*, which is now [FictionSort.NewChapters] — so that is where it lands, rather
 * than falling through to the alphabetical default and silently discarding the choice. The web
 * console aliases its own `updated` → `last_chapter` for the same reason (#189).
 */
private val RenamedSorts: Map<String, FictionSort> = mapOf(
    "RecentlyUpdated" to FictionSort.NewChapters,
)

/**
 * Reads a stored sort name back into a [FictionSort], falling back to [FictionSort.Default].
 *
 * An order this build does not recognise — one renamed in an upgrade, or a corrupt store — must
 * land somewhere sensible rather than throw, because this is read while the first frame of the
 * browse grid is being composed. A *renamed* one is not unrecognised, though: see [RenamedSorts].
 */
fun fictionSortFromStored(stored: String?): FictionSort =
    FictionSort.entries.firstOrNull { it.name == stored }
        ?: RenamedSorts[stored]
        ?: FictionSort.Default

/** The browse settings, read and written together because they are set from one screen. */
data class BrowseSettings(
    val sort: FictionSort = FictionSort.Default,
    val tags: Set<String> = emptySet(),
    val scope: BrowseScope = BrowseScope.Default,
    val sources: Set<String> = emptySet(),
    /**
     * Whether the last book added from this screen asked for its repeated sections to be removed
     * before narration. Kept here because the add form lives on the browse screen and, like the
     * web form's tick box (which the browser remembers), somebody who wants it wants it for the
     * next book too. False until it has been switched on once.
     */
    val stripRepeatedOnAdd: Boolean = false,
)

class BrowsePreferences(private val context: Context) {
    private object Keys {
        val Sort = stringPreferencesKey("browse_sort")
        val Tags = stringSetPreferencesKey("browse_tags")
        val Scope = stringPreferencesKey("browse_scope")
        val Sources = stringSetPreferencesKey("browse_sources")
        val StripRepeatedOnAdd = booleanPreferencesKey("add_strip_repeated")
    }

    val settings: Flow<BrowseSettings> = context.browseDataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { stored ->
            BrowseSettings(
                sort = fictionSortFromStored(stored[Keys.Sort]),
                // Lower-cased on the way out as well as in: the set is compared against
                // `availableTags()`, which lower-cases, and a value written by an older build has
                // no guarantee of having been normalised.
                tags = stored[Keys.Tags].orEmpty().mapTo(mutableSetOf()) { it.lowercase() },
                scope = browseScopeFromStored(stored[Keys.Scope]),
                // Stable adapter keys (`source_type`), never the server's presentation labels.
                // Exact membership is intentional: unlike free-text tags, these are identifiers
                // selected from the current shelf, and normalising them would create a second
                // identity scheme beside the backend's own.
                sources = stored[Keys.Sources].orEmpty().toSet(),
                stripRepeatedOnAdd = stored[Keys.StripRepeatedOnAdd] ?: false,
            )
        }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * [settings] as last read, kept for the life of the process: null only until the store has been
     * read once, and from then on the answer is there on the first frame (#560).
     *
     * That first frame is the whole point. BROWSE and HOME lay their lists out in this order, and
     * Compose restores a saved scroll index onto whatever list that frame holds. Collected straight
     * off [settings] with a null initial value, every return from a book laid the list out once in
     * the *default* order, put the restored index into it, and then — the real order arriving a
     * moment later — kept that wrong book in view as the list re-sorted under it. With a non-default
     * sort, scope or filter that is a random place in the list, every time.
     *
     * Stopped a few seconds after the last screen lets go, as any stateIn; the value is kept.
     */
    val loaded: StateFlow<BrowseSettings?> = settings.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = null,
    )

    suspend fun current(): BrowseSettings = settings.first()

    suspend fun setSort(sort: FictionSort) {
        context.browseDataStore.edit { it[Keys.Sort] = sort.name }
    }

    suspend fun setTags(tags: Set<String>) {
        context.browseDataStore.edit { preferences ->
            val normalised = tags.mapTo(mutableSetOf()) { it.trim().lowercase() }
            // Removed rather than written empty, so a shelf that has never been filtered and one
            // that has just been cleared read back identically.
            if (normalised.isEmpty()) {
                preferences.remove(Keys.Tags)
            } else {
                preferences[Keys.Tags] = normalised
            }
        }
    }

    /** Both filters change in one emission, preserving the selected shelf and sort order. */
    suspend fun clearFilters() {
        context.browseDataStore.edit {
            it.remove(Keys.Tags)
            it.remove(Keys.Sources)
        }
    }

    suspend fun setScope(scope: BrowseScope) {
        context.browseDataStore.edit { it[Keys.Scope] = scope.name }
    }

    suspend fun setStripRepeatedOnAdd(enabled: Boolean) {
        context.browseDataStore.edit { it[Keys.StripRepeatedOnAdd] = enabled }
    }

    suspend fun setSources(sources: Set<String>) {
        context.browseDataStore.edit { preferences -> writeSources(preferences, sources) }
    }

    suspend fun toggleSource(source: String) {
        context.browseDataStore.edit { preferences ->
            val current = preferences[Keys.Sources].orEmpty()
            val next = if (source in current) current - source else current + source
            writeSources(preferences, next)
        }
    }

    private fun writeSources(preferences: androidx.datastore.preferences.core.MutablePreferences, sources: Set<String>) {
        val normalised = sources.mapTo(mutableSetOf()) { it.trim() }.filterTo(mutableSetOf()) {
            it.isNotEmpty()
        }
        if (normalised.isEmpty()) {
            preferences.remove(Keys.Sources)
        } else {
            preferences[Keys.Sources] = normalised
        }
    }
}
