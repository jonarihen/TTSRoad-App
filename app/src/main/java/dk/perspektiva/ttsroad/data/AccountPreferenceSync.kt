package dk.perspektiva.ttsroad.data

import android.content.Context
import dk.perspektiva.ttsroad.player.historyAccountKeys
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The same stable server and listener identity as offline history, independent of token rotation. */
internal fun SessionState.preferenceOwners(): List<String> {
    if (username.isNullOrBlank() && userId == null) return emptyList()
    return historyAccountKeys(this).map { "$it.${userId ?: "legacy"}" }
}

internal fun SessionState.preferenceOwner(): String? = preferenceOwners().firstOrNull()

/**
 * The UI reads the local stores immediately. Keep edits pending while capability discovery
 * is unresolved. Store values with their owner, since a second account can change this
 * phone's local settings before the first one reconnects.
 */
class AccountPreferenceSync(
    private val repository: TtsRoadRepository,
    private val playbackPreferences: PlaybackPreferences,
    private val readerPreferences: ReaderPreferenceStore,
    private val chapterListPreferences: ChapterListPreferences,
    private val unsynced: UnsyncedPreferenceKeys,
) {
    /** What the phone currently shows, in the vocabulary the account shares. */
    private suspend fun localSnapshot(): SyncedPreferences {
        val playback = playbackPreferences.current()
        val reader = readerPreferences.current()
        return SyncedPreferences(
            chapterFilter = chapterListPreferences.current(),
            autoMarkPlayed = playback.autoMarkPlayed,
            sleepTimerDefaultMinutes = playback.sleepTimerDefaultMinutes,
            readerFontScale = reader.fontScale,
            readerLineHeight = reader.lineHeight,
            readerTheme = reader.theme,
            readerHighlight = reader.highlight,
            skipAdSegments = playback.skipAdSegments,
        )
    }

    // Never block a local edit on the network. Serialize remote requests so an older PATCH
    // can't finish after a newer one. A pull merges any edits made while its GET was in flight.
    private val localChanges = Mutex()
    private val remote = Mutex()

    suspend fun pull(): SyncedPreferences? {
        val session = repository.currentSession()
        return remote.withLock {
            val owner = localChanges.withLock {
                if (!session.isSameSession(repository.currentSession())) return null
                val owner = unsynced.claim(session) ?: return null
                if (!discoveredFor(session)) return null
                if (!repository.currentCapabilities.value.playerPreferences) {
                    // A provisional edit on a server now known to be local-only stays local.
                    unsynced.acknowledge(owner, unsynced.current(owner))
                    return null
                }
                owner
            }
            val server = repository.accountPreferences(session) ?: return null
            val reconciled = localChanges.withLock {
                if (!session.isSameSession(repository.currentSession())) return null
                val local = localSnapshot()
                val values = reconcileAccountPreferences(server + unsynced.current(owner), local)
                adopt(values, local)
                values
            }
            deliver(session, owner)
            reconciled
        }
    }

    private suspend fun adopt(reconciled: SyncedPreferences, local: SyncedPreferences) {
        // Only what actually moved. Writing an unchanged value would wake every collector on the
        // DataStore and recompose the screens reading it for no reason.
        if (reconciled.chapterFilter != local.chapterFilter) {
            chapterListPreferences.setFilter(reconciled.chapterFilter)
        }
        if (reconciled.autoMarkPlayed != local.autoMarkPlayed) {
            playbackPreferences.setAutoMarkPlayed(reconciled.autoMarkPlayed)
        }
        if (reconciled.sleepTimerDefaultMinutes != local.sleepTimerDefaultMinutes) {
            playbackPreferences.setSleepTimerDefaultMinutes(reconciled.sleepTimerDefaultMinutes)
        }
        if (reconciled.readerFontScale != local.readerFontScale) {
            readerPreferences.setFontScale(reconciled.readerFontScale)
        }
        if (reconciled.readerLineHeight != local.readerLineHeight) {
            readerPreferences.setLineHeight(reconciled.readerLineHeight)
        }
        if (reconciled.readerTheme != local.readerTheme) {
            readerPreferences.setTheme(reconciled.readerTheme)
        }
        if (reconciled.readerHighlight != local.readerHighlight) {
            readerPreferences.setHighlight(reconciled.readerHighlight)
        }
        if (reconciled.skipAdSegments != local.skipAdSegments) {
            playbackPreferences.setSkipAdSegments(reconciled.skipAdSegments)
        }
    }

    private fun discoveredFor(session: SessionState): Boolean =
        repository.currentCapabilitiesResolved.value &&
            repository.currentCapabilities.value.discoveryBaseUrl == session.serverUrl

    private suspend fun change(patch: Map<String, Any?>, applyLocal: suspend () -> Unit) {
        val session = repository.currentSession()
        val target = localChanges.withLock {
            if (!session.isSameSession(repository.currentSession())) return
            applyLocal()
            val owner = unsynced.claim(session) ?: return
            val known = discoveredFor(session)
            if (known && !repository.currentCapabilities.value.playerPreferences) {
                unsynced.acknowledge(owner, unsynced.current(owner))
                return
            }
            unsynced.add(owner, patch)
            if (!known) return
            owner
        }
        remote.withLock { deliver(session, target) }
    }

    private suspend fun deliver(session: SessionState, owner: String) {
        val owed = unsynced.current(owner)
        if (owed.isEmpty()) return
        if (repository.updateAccountPreferences(owed, session) != null) {
            unsynced.acknowledge(owner, owed)
        }
    }

    suspend fun setChapterFilter(filter: ChapterFilter) = change(chapterFilterPatch(filter)) {
        chapterListPreferences.setFilter(filter)
    }

    suspend fun setAutoMarkPlayed(enabled: Boolean) = change(autoMarkPlayedPatch(enabled)) {
        playbackPreferences.setAutoMarkPlayed(enabled)
    }

    suspend fun setSleepTimerDefaultMinutes(minutes: Int) = change(sleepTimerDefaultPatch(minutes)) {
        playbackPreferences.setSleepTimerDefaultMinutes(minutes)
    }

    suspend fun setSkipAdSegments(enabled: Boolean) = change(skipAdSegmentsPatch(enabled)) {
        playbackPreferences.setSkipAdSegments(enabled)
    }

    suspend fun setReaderFontScale(scale: Float) = change(readerFontScalePatch(scale)) {
        readerPreferences.setFontScale(scale)
    }

    suspend fun setReaderLineHeight(height: Float) = change(readerLineHeightPatch(height)) {
        readerPreferences.setLineHeight(height)
    }

    suspend fun setReaderTheme(theme: ReaderTheme) = change(readerThemePatch(theme)) {
        readerPreferences.setTheme(theme)
    }

    suspend fun setReaderHighlight(granularity: HighlightGranularity) = change(readerHighlightPatch(granularity)) {
        readerPreferences.setHighlight(granularity)
    }
}

/**
 * Only primitive account fields are persisted. Ignore the old unowned key list on upgrade.
 * Its current local values stay on the device, but they cannot be attributed to an account.
 */
class UnsyncedPreferenceKeys(context: Context) {
    private val prefs = context.getSharedPreferences("account_preferences_unsynced", Context.MODE_PRIVATE)

    /** Adopt the verified aliases of this login when discovery learns a stronger identity.
     * Merge each field independently. A value already stored under the stronger key wins. */
    @Synchronized
    internal fun claim(session: SessionState): String? {
        val owners = session.preferenceOwners()
        val owner = owners.firstOrNull() ?: return null
        val earlier = owners.drop(1).filter { current(it).isNotEmpty() }
        if (earlier.isNotEmpty()) {
            val values = (earlier.asReversed() + owner).flatMap { current(it).toList() }.toMap()
            write(owner, values, earlier)
        }
        return owner
    }

    @Synchronized
    fun current(owner: String): Map<String, Any> {
        val values = prefs.all
        return AccountPreferenceKeys.Synced.mapNotNull { key ->
            values["$owner.$key"]?.let { key to it }
        }.toMap()
    }

    @Synchronized
    fun add(owner: String, patch: Map<String, Any?>) = write(owner, patch, emptyList())

    private fun write(owner: String, patch: Map<String, Any?>, earlier: List<String>) {
        val edit = prefs.edit().remove("keys")
        earlier.forEach { alias -> AccountPreferenceKeys.Synced.forEach { edit.remove("$alias.$it") } }
        for ((key, value) in patch) {
            require(key in AccountPreferenceKeys.Synced)
            val name = "$owner.$key"
            when (value) {
                is Boolean -> edit.putBoolean(name, value)
                is String -> edit.putString(name, value)
                is Int -> edit.putInt(name, value)
                is Float -> edit.putFloat(name, value)
                else -> error("Invalid preference value for $key")
            }
        }
        edit.apply()
    }

    @Synchronized
    fun acknowledge(owner: String, sent: Map<String, Any>) {
        val latest = current(owner)
        val edit = prefs.edit()
        sent.forEach { (key, value) ->
            if (latest[key] == value) edit.remove("$owner.$key")
        }
        edit.apply()
    }
}
