package dk.perspektiva.ttsroad.data

import dk.perspektiva.ttsroad.core.toUserFacingError
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Local metadata with the listener's most recent known stopped status. */
internal data class SavedBook(val fiction: FictionSummary, val chapters: List<ChapterSummary>, val ending: BookEnding?)

/**
 * A loaded thing, plus whether it is currently being reloaded.
 *
 * The distinction that matters is [hasContent]: it separates "there is nothing to show, so a
 * spinner is the only option" from "we have last time's data, so show it and refresh underneath".
 * Screen-level state used to collapse those two, which is why every back-navigation blanked the
 * screen it returned to.
 */
data class Cached<T>(
    val value: T? = null,
    val error: String? = null,
    val isRefreshing: Boolean = false,
    /** The raw failure behind [error], shown behind a "Details" link (#360). */
    val errorDetails: String? = null,
) {
    val hasContent: Boolean get() = value != null

    /** Keep what is loaded, and say in plain words why refreshing it failed. */
    fun failedWith(failure: Throwable, fallback: String): Cached<T> {
        val described = failure.toUserFacingError(fallback)
        return copy(isRefreshing = false, error = described.message, errorDetails = described.details)
    }

    /** Nothing loaded and nothing failed yet — the only state that justifies a full-screen spinner. */
    val isInitialLoad: Boolean get() = value == null && error == null
}

/**
 * Library and chapter data held above the screens that show it.
 *
 * Screen state lived in `remember` inside each composable, and navigation swaps the composable — so
 * leaving a screen destroyed its state and returning re-ran the initial load, replacing the whole
 * screen with a spinner. Hoisting it here means returning to a screen shows the previous data
 * immediately and refreshes in place.
 *
 * Lifetime is the process, not the composition, so it is a [dk.perspektiva.ttsroad.core.ServiceLocator]
 * singleton like the other shared state. [clear] exists because that lifetime outlives a session.
 */
class LibraryCache(
    private val repository: TtsRoadRepository,
    /** Where a loaded library is kept for an offline cold start (#327). Null keeps it in memory only. */
    private val snapshots: LibrarySnapshotStore? = null,
    /** Where each fiction's chapter list is kept for browsing offline (#486). Null keeps them in memory only. */
    private val chapterLists: ChapterListStore? = null,
    /** The signed-in account's key for [snapshots]; null when signed out. */
    private val accountKey: suspend () -> String? = { null },
    /** Keys a snapshot of this same account may still carry (see `historyAccountKeys`). */
    private val formerAccountKeys: suspend () -> Collection<String> = { emptyList() },
    /** Discard observations made before a manual mark. New playback must survive the response. */
    private val onMarked: suspend (SessionState, Int, Set<Int>, Long) -> Unit = { _, _, _, _ -> },
    /** Account-owned pending positions, plus a durable playback note for offline reads. */
    private val unsentPositions: suspend (offline: Boolean) -> List<UnsentPosition> = { emptyList() },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _library = MutableStateFlow(Cached<LibraryResponse>())
    val library: StateFlow<Cached<LibraryResponse>> = _library.asStateFlow()

    /**
     * Everything on the server, for the browse screen — a separate list from [library], not a
     * widened one.
     *
     * They answer different questions. [library] is "my shelf", which is what the home screen and
     * the car's browse tree show; this is "everything there is", which is where a fiction gets
     * followed *from*. Sharing one cache would mean opening browse silently replaced the shelf.
     */
    private val _browseAll = MutableStateFlow(Cached<LibraryResponse>())
    val browseAll: StateFlow<Cached<LibraryResponse>> = _browseAll.asStateFlow()

    private var browseAllJob: Job? = null
    private var loadingBrowseEndings = false

    private val chapterStates = mutableMapOf<Int, MutableStateFlow<Cached<List<ChapterSummary>>>>()

    // The fiction as each chapter-list response described it. Every response carries it, with the
    // chapter counts as they are now; the screen otherwise only has the row it was opened from (#562).
    private val chapterFictions = mutableMapOf<Int, MutableStateFlow<FictionSummary?>>()

    // Server-issued cursors only. A device clock can be wrong, and advancing a cursor before every
    // sparse pull succeeds would skip whatever the failed pull was meant to carry (#110).
    private var libraryCursor: String? = null
    private var browseAllCursor: String? = null
    private val chapterCursors = mutableMapOf<Int, String>()

    // One in-flight load per key. A pull-to-refresh landing on top of the initial load should not
    // produce two requests racing to write the same state.
    private var libraryJob: Job? = null
    private var snapshotRemoval: Job? = null
    private val chapterJobs = mutableMapOf<Int, Job>()

    // Marks and settled pauses update the same files. Reserve their order before a widget redraw
    // or an account lookup can suspend, including when a quick undo is already waiting.
    private val playbackWrites = Mutex()
    private var pausedChapter: Pair<Int, Int>? = null
    private val libraryMutex = Mutex()
    private val browseAllMutex = Mutex()
    private val savedEndingsMutex = Mutex()
    private val stoppedBooksGeneration = AtomicLong()
    private val chapterMutexes = mutableMapOf<Int, Mutex>()

    private fun chapterMutex(fictionId: Int): Mutex =
        synchronized(chapterMutexes) {
            chapterMutexes.getOrPut(fictionId) { Mutex() }
        }

    fun chapters(fictionId: Int): StateFlow<Cached<List<ChapterSummary>>> =
        chapterState(fictionId).asStateFlow()

    private fun chapterState(fictionId: Int) =
        chapterStates.getOrPut(fictionId) { MutableStateFlow(Cached()) }

    /**
     * The fiction as of its last chapter pull: title, cover, and the ready / failed counts that move
     * while chapters convert. Null until a pull has answered. A fiction screen reads its counts from
     * here so "12 / 40 ready" and RETRY 3 FAILED follow the conversions instead of staying as they
     * were the moment it was opened (#562).
     */
    fun chapterFiction(fictionId: Int): StateFlow<FictionSummary?> =
        chapterFictionState(fictionId).asStateFlow()

    private fun chapterFictionState(fictionId: Int) =
        chapterFictions.getOrPut(fictionId) { MutableStateFlow(null) }

    private suspend fun writeSnapshot(library: LibraryResponse) {
        val store = snapshots ?: return
        val key = accountKey() ?: return
        withContext(Dispatchers.IO) { store.write(key, library) }
    }

    private suspend fun readSnapshot(): StoredLibrary? {
        val store = snapshots ?: return null
        val key = accountKey() ?: return null
        val former = formerAccountKeys()
        return runCatching { withContext(Dispatchers.IO) { store.read(key, former) } }.getOrNull()
    }

    private suspend fun writeChapters(fictionId: Int, response: ChaptersResponse) {
        val store = chapterLists ?: return
        val key = accountKey() ?: return
        withContext(Dispatchers.IO) { store.write(key, fictionId, playableOnly = false, response = response) }
    }

    private suspend fun readChapters(fictionId: Int): StoredChapters? {
        val store = chapterLists ?: return null
        val key = accountKey() ?: return null
        val former = formerAccountKeys()
        return runCatching {
            withContext(Dispatchers.IO) {
                store.readForPhone(key, fictionId, former)
            }
        }.getOrNull()
    }

    /** Preserve metadata alongside the audio queued by the background chapter poll. */
    internal suspend fun rememberDownloadedChapters(session: SessionState, response: ChaptersResponse) {
        val store = chapterLists ?: return
        if (!session.isLoggedIn || !session.isSameSession(repository.currentSession())) return
        val key = accountKey() ?: return
        withContext(Dispatchers.IO) {
            repository.saveDownloadedBookMetadataIfCurrent(session) {
                store.write(key, response.fiction.id, playableOnly = true, response = response)
            }
        }
    }

    /** Local-only. No network lookup per book when opening Listening or reloading a historical seek. */
    internal suspend fun savedBooks(session: SessionState, ids: Collection<Int>): List<SavedBook> {
        val store = chapterLists ?: return emptyList()
        if (!session.isLoggedIn || !session.isSameSession(repository.currentSession())) return emptyList()
        val key = accountKey() ?: return emptyList()
        val former = formerAccountKeys()
        val positions = unsentPositions(true)
        val shelf = readSnapshot()?.library
        val result = withContext(Dispatchers.IO) {
            val endings = store.readEndings(key, former)
            ids.distinct().mapNotNull { id ->
                val saved = store.readForPhone(key, id, former)?.response ?: return@mapNotNull null
                if (saved.fiction.id != id) return@mapNotNull null
                val card = shelf?.continueListening?.firstOrNull { it.resolvedFictionId == id }
                val rows = saved.chapters.withUnsent(positions.forBook(id)).withNewerContinue(id, card)
                SavedBook(saved.fiction, rows, endings[id])
            }
        }
        return if (session.isSameSession(repository.currentSession())) result else emptyList()
    }

    /** Capture before GET. A newer request, a local pickup or a change of login supersedes it. */
    internal fun beginStoppedBooksRequest(): Long = stoppedBooksGeneration.incrementAndGet()

    /** The recent lists confirm only the rows they contain. Older stops may be beyond the cap. */
    internal suspend fun rememberStoppedBooks(
        owner: SessionState,
        shelves: LibraryEndings,
        request: Long,
    ): Boolean {
        suspend fun current() = owner.isLoggedIn && owner.isSameSession(repository.currentSession()) &&
            request == stoppedBooksGeneration.get()
        if (!current()) return false
        val known = buildMap {
            for (ending in BookEnding.entries) {
                for (book in shelves.books(ending)) book.fictionId?.let { put(it, ending) }
            }
        }
        if (known.isEmpty()) return true
        val ids = known.keys
        val home = _library.value
        val browse = _browseAll.value
        home.value?.let { _library.value = home.copy(value = it.withoutFictions(ids)) }
        browse.value?.let { catalogue ->
            val active = catalogue.withoutFictions(ids)
            // While discovery is still loading, keep the map null so Browse still asks for the
            // complete list. A known catalogue retains these books under their explicit tabs.
            val endings = catalogue.browseEndings
            val updated = if (endings == null) active else {
                val present = catalogue.fictions.mapTo(hashSetOf()) { it.id }
                active.copy(
                    fictions = catalogue.fictions.map { if (it.id in ids) it.copy(following = false) else it },
                    browseEndings = endings + known.filterKeys { it in present },
                )
            }
            _browseAll.value = browse.copy(value = updated)
        }
        // Replace any overlapping reads which could still contain the old following flag.
        if (home.isRefreshing) refreshLibrary()
        if (browse.isRefreshing) refreshBrowseAll()
        if (chapterLists != null || snapshots != null) {
            withSavedEndings(owner) { key, former ->
                if (request == stoppedBooksGeneration.get()) {
                    snapshots?.removeFictions(key, former, ids)
                    chapterLists?.updateEndings(key, former) { it + known }
                }
            }
        }
        return current()
    }

    private suspend fun updateSavedEndings(
        owner: SessionState,
        change: (Map<Int, BookEnding>) -> Map<Int, BookEnding>,
    ) {
        val store = chapterLists ?: return
        withSavedEndings(owner) { key, former -> store.updateEndings(key, former, change) }
    }

    private suspend fun withSavedEndings(owner: SessionState, write: (String, Collection<String>) -> Unit) {
        val key = accountKey() ?: return
        val former = formerAccountKeys()
        if (!owner.isLoggedIn || !owner.isSameSession(repository.currentSession())) return
        // Keep a follow made while a browse result is being written as the final verdict.
        savedEndingsMutex.withLock {
            withContext(Dispatchers.IO) {
                repository.saveDownloadedBookMetadataIfCurrent(owner) { write(key, former) }
            }
        }
    }

    private suspend fun LibraryResponse.withPositions(offline: Boolean): LibraryResponse =
        withLocalListening(unsentPositions(offline)) { id ->
            chapterStates[id]?.value?.value ?: readChapters(id)?.response?.chapters.orEmpty()
        }

    /** Load only if nothing has been loaded yet — the "opening this screen" path. */
    fun ensureLibrary() {
        if (_library.value.hasContent || libraryJob?.isActive == true) return
        refreshLibrary()
    }

    /** Refresh a failed shelf and the lists a listener can see when connectivity returns.
     * An old offline error would otherwise keep the open book in download-only mode. */
    internal fun refreshAfterReconnect() {
        if (_library.value.error != null) refreshLibrary()
        if (_browseAll.value.error != null && _browseAll.subscriptionCount.value > 0) refreshBrowseAll()
        for ((id, state) in chapterStates.toList()) {
            if (state.value.error != null && state.subscriptionCount.value > 0) {
                refreshChapters(id, quiet = true)
            }
        }
    }

    // A cold start can fetch Home before the service sends its backlog. Re-read the
    // authoritative Continue rows, including a newer position from another device.
    // A car-only session should not start loading a phone shelf that nobody opened.
    internal fun refreshAfterProgressSync() {
        // A rejected save changes nothing in the sync index. Drop local overlays on every
        // warm shelf, including the ordinary unfollowed books available only in Browse.
        if (_library.value.hasContent || _library.value.isRefreshing) {
            libraryCursor = null
            refreshLibrary()
        }
        if (_browseAll.value.hasContent || _browseAll.value.isRefreshing) {
            browseAllCursor = null
            refreshBrowseAll()
        }
    }

    /** Both URL and EPUB imports add a followed book, even when Home was previously empty. */
    fun refreshAfterImport() {
        stoppedBooksGeneration.incrementAndGet()
        libraryCursor = null
        browseAllCursor = null
        refreshLibrary()
        if (repository.currentCapabilities.value.follows) refreshBrowseAll()
    }

    /** Refetch, keeping whatever is on screen until the new data arrives. */
    fun refreshLibrary() {
        libraryJob?.cancel()
        libraryJob = scope.launch {
            val recovering = _library.value.error != null
            _library.value = _library.value.copy(isRefreshing = true, error = null, errorDetails = null)
            // A retry can fall back to disk even before the first shelf has loaded.
            snapshotRemoval?.join()
            val owner = chapterLists?.let { repository.currentSession() }
            val next = runCatching { refreshedLibrary() }.fold(
                onSuccess = { library ->
                    // runCatching swallows the cancellation from clear(), so a sign-out mid-write must
                    // be re-checked here or the previous account's shelf is put back (#444).
                    ensureActive()
                    val catalogue = _browseAll.value.value
                    val reconciled = if (catalogue?.scope == LibraryScopeAll && library.olderShelfThan(catalogue)) {
                        library.withCatalogueMembership(catalogue)
                    } else library
                    if (owner != null) {
                        // A web pickup is authoritative even when Browse and the book are closed.
                        // Absence from Home says nothing about unfollows or removed downloads.
                        val active = reconciled.followedBooks()
                        if (active.isNotEmpty()) updateSavedEndings(owner) { it - active }
                    }
                    runCatching { writeSnapshot(reconciled) }
                    Cached(value = reconciled.withPositions(offline = false))
                },
                onFailure = { failure ->
                    // Keep the stale content: a failed refresh should not throw away a library the
                    // user can still read and play from.
                    val current = _library.value
                    if (current.hasContent) return@fold current.failedWith(failure, "Could not load library")
                    // Nothing in memory, as on a cold start offline: last time's library from disk,
                    // with the reason it is not fresh shown above it (#327).
                    val stored = readSnapshot()
                        ?: return@fold current.failedWith(failure, "Could not load library")
                    current.copy(value = stored.library.withPositions(offline = true)).failedWith(failure, "Could not load library").let {
                        it.copy(error = storedLibraryNotice(stored.savedAt, it.error))
                    }
                },
            )
            ensureActive()
            val fresh = next.value
            val catalogue = _browseAll.value.value
            if (next.error == null && fresh != null && catalogue != null && catalogue.scope == LibraryScopeAll) {
                if (fresh.olderShelfThan(catalogue)) {
                    _library.value = next.copy(value = fresh.withCatalogueMembership(catalogue))
                } else {
                    val lost = if (catalogue.browseEndings == null) emptySet() else {
                        catalogue.followedBooks() - fresh.followedBooks()
                    }
                    _library.value = next
                    _browseAll.value = _browseAll.value.copy(value = catalogue.withHomeMembership(fresh, lost))
                    if (lost.isNotEmpty()) {
                        browseAllCursor = null
                        refreshBrowseAll()
                    }
                }
            } else {
                _library.value = next
            }
            // A server or VPN can return without a change of Android network.
            if (recovering && next.error == null) repository.recoverDiscovery()
        }
    }

    /**
     * Use the sync index to update the shelf and every chapter list already held in memory.
     *
     * The cursor is committed last. Sparse merges are idempotent, so a failure after one chapter
     * list was updated simply repeats that row next time instead of advancing past data another
     * list never received.
     */
    private suspend fun refreshedLibrary(): LibraryResponse = libraryMutex.withLock {
        val existing = _library.value.value
        val cursor = libraryCursor
        if (existing == null || cursor == null || !repository.currentCapabilities.value.deltaSync) {
            return repository.library().also { libraryCursor = it.serverTime }
        }

        val index = repository.deltaSync(cursor)
            ?: return repository.library().also { libraryCursor = it.serverTime }

        index.fictionsWithChapterChanges().forEach { fictionId ->
            val state = chapterStates[fictionId] ?: return@forEach
            chapterMutex(fictionId).withLock {
                val chapters = state.value.value ?: return@withLock
                // Each chapter list carries its own watermark, and it is not the library's. A list
                // loaded before the shelf last synced is behind that cursor, so asking with the
                // library's reading would skip everything that moved in between and then advance past
                // it. No watermark at all means no baseline to be sparse against, so that is a full
                // pull rather than a guess.
                val book = chapterFictionState(fictionId)
                val beforePull = book.value
                val update = repository.chapters(
                    fictionId = fictionId,
                    updatedSince = chapterCursors[fictionId],
                )
                val latest = state.value.value ?: chapters
                state.value = Cached(value = mergeChapterDelta(latest, update).withUnsent(unsentPositions(false).forBook(fictionId)))
                book.compareAndSet(beforePull, update.fiction)
                update.serverTime?.let { chapterCursors[fictionId] = it }
            }
        }

        index.deleted.fictions.forEach { fictionId ->
            chapterMutex(fictionId).withLock {
                chapterStates[fictionId]?.value = Cached(value = emptyList())
                chapterCursors.remove(fictionId)
            }
        }

        val refreshed = if (index.libraryMoved()) {
            val delta = repository.library(updatedSince = cursor)
            val latest = _library.value.value ?: existing
            mergeLibraryDelta(latest, delta)
        } else {
            _library.value.value ?: existing
        }
        libraryCursor = index.serverTime
        return refreshed.copy(serverTime = index.serverTime)
    }

    fun ensureBrowseAll() {
        val existing = _browseAll.value.value
        val needsEndings = repository.currentCapabilities.value.hasBrowseEndings
        // Discovery may have finished while an earlier, unclassified request was in flight.
        if (browseAllJob?.isActive == true) {
            if (loadingBrowseEndings == needsEndings) return
        } else if (existing != null && (existing.browseEndings != null) == needsEndings) return
        refreshBrowseAll()
    }

    fun refreshBrowseAll() {
        startBrowseRefresh(retryMissing = true)
    }

    private fun startBrowseRefresh(retryMissing: Boolean) {
        browseAllJob?.cancel()
        loadingBrowseEndings = repository.currentCapabilities.value.hasBrowseEndings
        browseAllJob = scope.launch {
            _browseAll.value = _browseAll.value.copy(isRefreshing = true, error = null, errorDetails = null)
            val next = runCatching { refreshedBrowseAll() }.fold(
                onSuccess = { Cached(value = it.withPositions(offline = false)) },
                onFailure = { failure ->
                    _browseAll.value.failedWith(failure, "Could not load books")
                },
            )
            ensureActive()
            val fresh = next.value
            val home = _library.value.value
            if (next.error == null && fresh != null && home != null && fresh.scope == LibraryScopeAll) {
                if (_library.value.error == null && fresh.olderShelfThan(home)) {
                    _browseAll.value = next.copy(value = fresh.withNewerHome(home))
                    if (fresh.missingFrom(home).isNotEmpty()) {
                        // A delta carries no row for an unfollow, so only a full list can bring a
                        // held book back. Ask once more. If that answer is also older than Home,
                        // leave the cursor clear for the next pull instead of polling in a loop.
                        // The last step: the new request cancels this job after it has published.
                        browseAllCursor = null
                        if (retryMissing) startBrowseRefresh(retryMissing = false)
                    }
                } else {
                    _browseAll.value = next
                    _library.value = _library.value.copy(value = home.withCatalogueMembership(fresh))
                }
            } else {
                _browseAll.value = next
            }
        }
    }

    /** A successful Hunt lookup supersedes a cached verdict. A failed read never calls this. */
    internal fun applyEnding(fictionId: Int, ending: BookEnding?) {
        stoppedBooksGeneration.incrementAndGet()
        val current = _browseAll.value
        val catalogue = current.value
        val following = (catalogue ?: _library.value.value)?.followedBooks().orEmpty()
        val verdict = ending?.takeUnless { fictionId in following }
        catalogue?.browseEndings?.let { endings ->
            val updated = if (verdict == null) endings - fictionId else endings + (fictionId to verdict)
            _browseAll.value = current.copy(value = catalogue.copy(browseEndings = updated))
        }
        // Opening a downloaded title or its Home entry need not have warmed Browse yet.
        if (chapterLists == null) return
        val state = chapterState(fictionId)
        scope.launch {
            val owner = repository.currentSession()
            if (chapterStates[fictionId] !== state) return@launch
            updateSavedEndings(owner) { known ->
                if (verdict == null) known - fictionId else known + (fictionId to verdict)
            }
        }
    }

    /** Followed here but gone from a newer Home: unfollowed or stopped, and not yet known which. */
    private fun LibraryResponse.missingFrom(home: LibraryResponse): Set<Int> =
        if (browseEndings == null) emptySet() else followedBooks() - home.followedBooks()

    private fun LibraryResponse.withNewerHome(home: LibraryResponse): LibraryResponse =
        withHomeMembership(home, missingFrom(home))

    private suspend fun refreshedBrowseAll(): LibraryResponse = browseAllMutex.withLock {
        val owner = repository.currentSession()
        val refreshed = repository.browseLibrary(_browseAll.value.value, browseAllCursor)
        if (refreshed.browseEndings != null) {
            // Compare at write time as well as publication. An older response cannot reinstate
            // a stopped verdict after Home saw its pickup. A deleted book can still have audio.
            updateSavedEndings(owner) { saved ->
                val latest = _library.value
                val home = latest.value
                val visible = if (refreshed.scope == LibraryScopeAll && latest.error == null &&
                    home != null && refreshed.olderShelfThan(home)
                ) refreshed.withNewerHome(home) else refreshed
                val known = visible.fictions.mapTo(mutableSetOf()) { it.id }
                (saved - known) + visible.browseEndings.orEmpty()
            }
        }
        browseAllCursor = refreshed.serverTime ?: browseAllCursor
        refreshed
    }

    fun invalidateFollowing() {
        stoppedBooksGeneration.incrementAndGet()
        libraryJob?.cancel()
        browseAllJob?.cancel()
        libraryCursor = null
        browseAllCursor = null
        _library.value = Cached()
        _browseAll.value = Cached()
    }

    /**
     * A successful server deletion wins over stale reads on both shelves. Keep local downloads
     * independent and remove the book from the saved shelf before it can serve as a fallback.
     */
    fun removeFiction(fictionId: Int, owner: SessionState? = null, ending: BookEnding? = null) {
        stoppedBooksGeneration.incrementAndGet()
        if (owner != null && ending != null) {
            scope.launch { updateSavedEndings(owner) { it + (fictionId to ending) } }
        }
        val inFlight = libraryJob
        inFlight?.cancel()
        chapterJobs.remove(fictionId)?.cancel()
        chapterStates[fictionId]?.value = Cached(value = emptyList())
        chapterFictions[fictionId]?.value = null
        chapterCursors.remove(fictionId)
        _library.value = _library.value.copy(value = _library.value.value?.withoutFiction(fictionId))
        _browseAll.value = _browseAll.value.copy(value = _browseAll.value.value?.withoutFiction(fictionId))
        snapshots?.let { store ->
            val previous = snapshotRemoval
            snapshotRemoval = scope.launch {
                val key = accountKey() ?: return@launch
                val former = formerAccountKeys()
                if (owner != null && !owner.isSameSession(repository.currentSession())) return@launch
                // A cancelled refresh may already be writing its pre-deletion copy.
                previous?.join()
                inFlight?.join()
                withContext(Dispatchers.IO) { store.removeFiction(key, former, fictionId) }
            }
        }
        libraryCursor = null
        browseAllCursor = null
        if (_browseAll.value.isRefreshing) refreshBrowseAll()
        refreshLibrary()
    }

    /**
     * Reflect a follow change immediately and refresh the saved shelf for offline starts.
     *
     * Both are updated: the fiction's row in browse has to show its new state, and the shelf has to
     * gain or lose it — otherwise following something from browse leaves the home screen wrong
     * until the next refresh.
     */
    fun applyFollowing(fictionId: Int, following: Boolean, ending: BookEnding? = null) {
        stoppedBooksGeneration.incrementAndGet()
        _browseAll.value = _browseAll.value.copy(
            value = _browseAll.value.value?.let { response ->
                response.copy(
                    fictions = response.fictions.map {
                        if (it.id == fictionId) it.copy(following = following) else it
                    },
                    browseEndings = response.browseEndings?.let { endings ->
                        when {
                            following -> endings - fictionId
                            ending != null -> endings + (fictionId to ending)
                            else -> endings // An ordinary unfollow still belongs in All.
                        }
                    },
                    followingIds = if (following) {
                        (response.followingIds + fictionId).distinct()
                    } else {
                        response.followingIds - fictionId
                    },
                )
            },
        )
        if (following || ending != null) {
            val state = chapterState(fictionId)
            scope.launch {
                val owner = repository.currentSession()
                if (chapterStates[fictionId] !== state) return@launch
                updateSavedEndings(owner) { current ->
                    if (following || ending == null) current - fictionId else current + (fictionId to ending)
                }
            }
        }
        // Following hides any previous Hunt verdict. Unfollowing can uncover it, and an
        // existing Never again takes precedence even after a DNF. Recheck those cases and
        // restart any overlapping pull that could otherwise roll back this tap.
        val checkEnding = !following && ending != BookEnding.NeverAgain &&
            _browseAll.value.value?.browseEndings != null
        if (checkEnding || _browseAll.value.isRefreshing) refreshBrowseAll()
        // The shelf cannot gain a fiction it has never loaded, so an unfollow is applied in place
        // and a follow falls back to a refetch — the server decides what the shelf contains.
        val shelf = _library.value.value
        if (shelf != null && !following) {
            _library.value = _library.value.copy(value = shelf.withoutFiction(fictionId))
        }
        refreshLibrary()
    }

    /**
     * Put an edited fiction into both lists, keeping each list's own view of the shelf.
     *
     * [fiction] is the server's copy, so its title, cover, description and tags are authoritative —
     * but `following` is not: the browse list and the shelf disagree about it by design, and a
     * PATCH answers with whatever the fiction's row happens to say. Overwriting it here would have
     * an edit made from the browse screen quietly unfollow the book.
     *
     * A fiction neither list holds is left alone rather than inserted: what the shelf contains is
     * the server's decision, not an editor's.
     */
    fun applyFiction(fiction: FictionSummary) {
        _library.value = _library.value.copy(
            value = _library.value.value?.let { response ->
                response.copy(fictions = response.fictions.replacing(fiction))
            },
        )
        _browseAll.value = _browseAll.value.copy(
            value = _browseAll.value.value?.let { response ->
                response.copy(fictions = response.fictions.replacing(fiction))
            },
        )
        // A delta in flight was merged with the pre-edit catalogue.
        if (_browseAll.value.isRefreshing) refreshBrowseAll()
        // The fiction screen reads its header from here, so an edit must land here too or the old
        // title would show until the next pull.
        chapterFictions[fiction.id]?.let { it.value = fiction }
    }

    /** Untouched rows come back by identity, so Compose skips redrawing them. */
    private fun List<FictionSummary>.replacing(fiction: FictionSummary): List<FictionSummary> =
        map { row ->
            if (row.id == fiction.id) {
                // PATCH responses carry the fiction payload but not the library-only per-user
                // aggregate. Preserve the loaded answer just as we preserve this list's shelf
                // membership, or editing a title would make its progress disappear until refresh.
                fiction.copy(
                    following = row.following,
                    progress = fiction.progress ?: row.progress,
                    sourceId = fiction.sourceId ?: row.sourceId,
                )
            } else {
                row
            }
        }

    fun ensureChapters(fictionId: Int) {
        if (chapterState(fictionId).value.hasContent || chapterJobs[fictionId]?.isActive == true) return
        refreshChapters(fictionId)
    }

    /**
     * Pull this fiction's chapters again.
     *
     * [quiet] is for refreshes nobody asked for — opening a screen that already has the list, the
     * app coming back to the front, the timer while chapters convert (#562). It does not draw the
     * progress bar, and a failure leaves the list exactly as it was rather than putting an error
     * over it: being offline is not news every thirty seconds.
     */
    fun refreshChapters(fictionId: Int, quiet: Boolean = false) {
        val state = chapterState(fictionId)
        if (quiet && chapterJobs[fictionId]?.isActive == true) return
        chapterJobs[fictionId]?.cancel()
        chapterJobs[fictionId] = scope.launch {
            // Returning from the photo picker can start a refresh while the upload is
            // already in flight. A response about the old cover must not undo the edit.
            val book = chapterFictionState(fictionId)
            val beforePull = book.value
            if (!quiet) state.value = state.value.copy(isRefreshing = true, error = null, errorDetails = null)
            val next = runCatching {
                chapterMutex(fictionId).withLock {
                    val current = state.value.value
                    val cursor = chapterCursors[fictionId]
                    val response = if (
                        current != null && cursor != null && repository.currentCapabilities.value.deltaSync
                    ) {
                        repository.chapters(fictionId, updatedSince = cursor)
                    } else {
                        repository.chapters(fictionId)
                    }
                    val latest = state.value.value
                    val chapters = if (latest == null) {
                        response.chapters
                    } else {
                        mergeChapterDelta(latest, response)
                    }.withUnsent(unsentPositions(false).forBook(fictionId))
                    response.serverTime?.let { chapterCursors[fictionId] = it }
                    // The merged list, not the delta, is what a later offline open should see.
                    response.copy(
                        fiction = book.value?.takeUnless { it == beforePull } ?: response.fiction,
                        chapters = chapters,
                        total = chapters.size,
                        delta = false,
                    )
                }
            }.fold(
                onSuccess = { response ->
                    // runCatching swallows cancellation from clear(); don't write a signed-out list (#444).
                    ensureActive()
                    runCatching { writeChapters(fictionId, response) }
                    // Again: that runCatching swallows a cancellation from clear() too, and a sign-out
                    // landing during the write must not leave this account's fiction for the next
                    // one to read (#562 review).
                    ensureActive()
                    book.compareAndSet(beforePull, response.fiction)
                    Cached(value = response.chapters)
                },
                onFailure = { failure ->
                    val current = state.value
                    if (quiet && current.hasContent) return@fold current
                    if (current.hasContent) return@fold current.failedWith(failure, "Could not load chapters")
                    // Nothing in memory, as on a cold start offline: the saved list, with the reason
                    // it is not fresh shown above it (#486).
                    val stored = readChapters(fictionId)
                        ?: return@fold current.failedWith(failure, "Could not load chapters")
                    val library = _library.value.value.withSavedLibrary(readSnapshot()?.library)
                    val card = library?.continueListening?.firstOrNull { it.resolvedFictionId == fictionId }
                    val chapters = stored.response.chapters
                        .withUnsent(unsentPositions(true).forBook(fictionId))
                        .withNewerContinue(fictionId, card)
                    ensureActive()
                    book.compareAndSet(beforePull, stored.response.fiction)
                    current.copy(value = chapters)
                        .failedWith(failure, "Could not load chapters")
                        .let { it.copy(error = storedLibraryNotice(stored.savedAt, it.error)) }
                },
            )
            ensureActive()
            // Collectors may immediately request another quiet pull on seeing the settled
            // list. Retire this job before notifying them so we don't drop that request.
            if (chapterJobs[fictionId] === coroutineContext[Job]) chapterJobs.remove(fictionId)
            state.value = next
        }
    }

    /**
     * Apply a played/unplayed change locally instead of refetching.
     *
     * Marking one chapter used to reload the whole list, which tore down a 500-row list and dropped
     * the user back at the top — for the sake of one checkmark. Untouched rows are returned by
     * identity so Compose skips redrawing them.
     */
    fun applyPlayed(fictionId: Int, chapterIds: Collection<Int>, played: Boolean) {
        if (chapterIds.isEmpty()) return
        val now = System.currentTimeMillis()
        val mark = ChapterMark(fictionId, chapterIds.toSet(), played, Instant.ofEpochMilli(now).toString())
        if (pausedChapter?.let { it.first == fictionId && it.second in mark.ids } == true) pausedChapter = null
        val state = chapterState(fictionId)
        val before = state.value.value
        val rows = before?.let(mark::applyTo)
        if (rows != null) state.value = state.value.copy(value = rows)
        for (shelf in listOf(_library, _browseAll)) {
            val previous = shelf.value
            previous.value?.let { shelf.value = previous.copy(value = mark.applyTo(it, before.orEmpty(), rows.orEmpty())) }
        }

        // Reopening a book offline must agree with the in-place change. A sign-out retires
        // the state instance, including if it happens while the session lookup is suspended.
        scope.launch {
            // Clearing a prior note may redraw a widget. A quick undo must still reach disk
            // after the mark it reverses, even if the second call has no widget to refresh.
            playbackWrites.withLock {
                val owner = repository.currentSession()
                if (chapterStates[fictionId] !== state || !owner.isLoggedIn) return@withLock
                onMarked(owner, fictionId, mark.ids, now)
                if (chapterStates[fictionId] !== state) return@withLock
                persistPlaybackLocked(owner, setOf(fictionId), { _, list -> mark.applyTo(list) }) { library, books ->
                    mark.applyTo(library, books[fictionId].orEmpty())
                }
            }
        }
    }

    /**
     * Patch existing copies, including those of books never opened in this process. Own the
     * account keys before hopping to IO, then guard every read-modify-write with the store's
     * file lock. A late reply cannot create a shelf or overwrite a different account's file.
     */
    private suspend fun persistPlaybackLocked(
        session: SessionState,
        fictionIds: Set<Int>,
        updateRows: (Int, List<ChapterSummary>) -> List<ChapterSummary>,
        updateLibrary: (LibraryResponse, Map<Int, List<ChapterSummary>>) -> LibraryResponse,
    ) {
        val key = accountKey() ?: return
        val former = formerAccountKeys()
        if (!session.isSameSession(repository.currentSession())) return
        withContext(Dispatchers.IO) {
            // The shelf still contains the original chapter contributions. Pass the matching
            // pre-update rows to avoid counting the new seconds or completions a second time.
            val books = fictionIds.associateWith { id ->
                chapterLists?.updatePlayback(key, former, id) { updateRows(id, it) }.orEmpty()
            }
            snapshots?.updatePlayback(key, former) { updateLibrary(it, books) }
        }
    }

    /** Apply exactly the observations the server settled, including a web rewind or a reset. */
    internal suspend fun settlePlayback(session: SessionState, positions: List<UnsentPosition>) {
        if (positions.isEmpty() || !session.isSameSession(repository.currentSession())) return
        val byBook = positions.groupBy { it.fictionId }
        withContext(Dispatchers.Main.immediate) {
            if (!session.isSameSession(repository.currentSession())) return@withContext
            val before = byBook.keys.associateWith { chapterStates[it]?.value?.value.orEmpty() }
            for ((id, entries) in byBook) {
                val state = chapterStates[id] ?: continue
                if (state.value.value != null) state.value = state.value.copy(value = before.getValue(id).withUnsent(entries))
            }
            val visible = positions.map {
                if (!it.superseded && pausedChapter == (it.fictionId to it.chapterId)) it.copy(paused = true) else it
            }
            for (shelf in listOf(_library, _browseAll)) {
                val previous = shelf.value
                val library = previous.value ?: continue
                val updated = library.withSettledListening(visible, before)
                shelf.value = previous.copy(value = updated)
            }
        }
        // The visible pause is immediate. Its durable acknowledgement must also follow every
        // earlier mark, including an unmark that is still clearing the old widget snapshot.
        playbackWrites.withLock {
            persistPlaybackLocked(session, byBook.keys, { id, rows -> rows.withUnsent(byBook.getValue(id)) }) { shelf, books ->
                shelf.withSettledListening(positions, books)
            }
        }
    }

    /**
     * Fold in a position the player has just recorded for [chapterId] (#562).
     *
     * The service records one every fifteen seconds while playing and on every pause. Nothing
     * carried it into a loaded chapter list, which kept the positions it was fetched with for as long
     * as the process lived: the header's time remaining stood still through hours of listening, and
     * RESUME or a row's Play started from a position already listened past — whose next save then
     * overwrote the real one on the server. The row is rewritten the way the server will store it,
     * so it reads the same before and after the next pull. A list not loaded is left alone.
     */
    fun applyProgress(
        fictionId: Int,
        chapterId: Int,
        positionSeconds: Double,
        played: Boolean,
        listenedAt: String?,
        playingChapter: ChapterSummary? = null,
        paused: Boolean = false,
    ) {
        scope.launch {
            pausedChapter = if (paused) fictionId to chapterId else null
            val position = UnsentPosition(chapterId, positionSeconds, played, listenedAt, fictionId, paused = paused)
            val state = chapterStates[fictionId]
            val before = state?.value?.value
            if (state != null && before != null) state.value = state.value.copy(value = before.withUnsent(listOf(position)))
            for (shelf in listOf(_library, _browseAll)) {
                val previous = shelf.value
                val library = previous.value ?: continue
                val updated = library.withLocalListening(listOf(position)) {
                    if (before?.any { it.resolvedChapterId == chapterId } == true) before else listOfNotNull(playingChapter)
                }
                shelf.value = previous.copy(value = updated)
            }
        }
    }

    /** Drop everything on sign-out, so the next account does not see the previous one's library. */
    fun clear() {
        stoppedBooksGeneration.incrementAndGet()
        pausedChapter = null
        libraryJob?.cancel()
        browseAllJob?.cancel()
        libraryCursor = null
        browseAllCursor = null
        _browseAll.value = Cached()
        chapterJobs.values.forEach(Job::cancel)
        chapterJobs.clear()
        chapterCursors.clear()
        _library.value = Cached()
        chapterStates.values.forEach { it.value = Cached() }
        chapterStates.clear()
        chapterFictions.values.forEach { it.value = null }
        chapterFictions.clear()
        synchronized(chapterMutexes) { chapterMutexes.clear() }
    }
}

/**
 * This chapter with its playback replaced by [positionSeconds] / [played] — the row the server
 * returns for that state, down to `remaining_seconds` and `remaining_label` (`mobile.py`: duration
 * minus position, never negative, zero when the duration is unknown).
 */
internal fun ChapterSummary.withRecordedPlayback(
    positionSeconds: Double,
    played: Boolean,
    lastListenedAt: String?,
    resetAt: String? = null,
): ChapterSummary {
    val duration = audioDuration?.takeIf { it > 0.0 }
    val remaining = if (duration == null) 0.0 else (duration - positionSeconds).coerceAtLeast(0.0)
    return copy(
        lastListenedAt = lastListenedAt,
        resumeSeconds = positionSeconds,
        resumeTimeLabel = serverClockLabel(positionSeconds),
        playback = (playback ?: PlaybackInfo()).copy(
            positionSeconds = positionSeconds,
            isPlayed = played,
            lastListenedAt = lastListenedAt,
            clientUpdatedAt = resetAt,
            updatedAt = null,
            remainingSeconds = remaining,
            remainingLabel = serverClockLabel(remaining),
        ),
    )
}

/** `_format_seconds` in the server's `fictions.py`: "4:07", or "1:02:03" from an hour up. */
internal fun serverClockLabel(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val rest = total % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, rest)
    } else {
        "%d:%02d".format(minutes, rest)
    }
}
