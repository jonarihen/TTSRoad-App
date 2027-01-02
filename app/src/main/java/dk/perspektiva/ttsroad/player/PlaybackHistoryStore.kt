package dk.perspektiva.ttsroad.player

import android.content.Context
import androidx.core.util.AtomicFile
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dk.perspektiva.ttsroad.core.deleteUnderLock
import dk.perspektiva.ttsroad.core.readUtf8OrNull
import dk.perspektiva.ttsroad.core.writeUtf8
import dk.perspektiva.ttsroad.data.isPlaceholderIdentity
import dk.perspektiva.ttsroad.data.normalizeBaseUrl
import dk.perspektiva.ttsroad.data.SessionState
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** How far back the log reaches: three days covers a heavy listener's yesterday and the day before. */
const val HistoryMaxAgeMs: Long = 72 * 3_600_000L

/**
 * [history] without what is older than [HistoryMaxAgeMs] at [now], then at most
 * [HistorySnapshotCapacity] newest entries. Filters by age rather than trusting the order: after a
 * backwards clock change old entries can sit behind newer ones.
 */
internal fun trimHistory(history: List<HistorySnapshot>, now: Long): List<HistorySnapshot> {
    val cutoff = now - HistoryMaxAgeMs
    val fresh = if (history.any { it.timestamp < cutoff }) history.filter { it.timestamp >= cutoff } else history
    return if (fresh.size > HistorySnapshotCapacity) fresh.takeLast(HistorySnapshotCapacity) else fresh
}

/** A point on the playback timeline: where the audio was at a given wall-clock moment. */
data class HistorySnapshot(
    val timestamp: Long,       // wall-clock epoch millis
    val mediaId: String,       // e.g. "chapter:123" — matches the playback queue item ids
    val fictionId: Int = 0,    // lets us reload the fiction if the queue was cleared/stopped
    val chapterId: Int = 0,
    val title: String,         // chapter title
    val fictionTitle: String?,
    val positionMs: Long,      // position within the chapter when the snapshot was taken
    /**
     * Which server and account recorded this, as [historyAccountKey]. Fiction and chapter ids are
     * only unique per server, so a snapshot from another account would jump back into whatever book
     * happens to share the id there (#368). Null on snapshots written before the key existed.
     */
    val account: String? = null,
    /** Whether audio was playing immediately after this observation. Null on legacy entries. */
    val playing: Boolean? = null,
    /** The first audio after a pause or in a new process. A seek or a stall continues its session. */
    val startsSession: Boolean = false,
    /** Only an automatic transition from unplayed to played can be undone by Jump back. */
    val newlyPlayed: Boolean = false,
)

/**
 * The account a jump-back snapshot belongs to, or null when signed out.
 *
 * Server and username rather than the token: signing in again to the same account — after a token
 * expiry in the middle of the night, say — must keep the very history the sleeper needs. Hashed so
 * the file does not spell out a self-hosted address that is usually a home one.
 *
 * The server is the one it says it is — its `instance_id`, else its reported `base_url` — rather
 * than the address in use, so moving to a saved alternate address keeps the key (#446). Only a
 * session that knows neither falls back to the address.
 */
fun historyAccountKey(session: SessionState): String? = historyAccountKeys(session).firstOrNull()

/**
 * [historyAccountKey] first, then every other key this same account's records may carry: the
 * weaker server identities, and the address-based key of each of the session's known addresses —
 * which is what every key was before #446. Records under any of them are this account's, so they
 * are adopted rather than dropped when the session learns a stronger identity or switches address.
 * Empty when signed out.
 */
fun historyAccountKeys(session: SessionState): List<String> {
    if (!session.isLoggedIn) return emptyList()
    val servers = listOfNotNull(
        session.serverInstanceId?.let { "instance:$it" },
        session.serverIdentity?.takeUnless(::isPlaceholderIdentity)?.let { "identity:$it" },
    ) + session.knownAddresses.map { runCatching { normalizeBaseUrl(it) }.getOrDefault(it) }
    return servers.map { accountHash("$it\u0000${session.username.orEmpty()}") }.distinct()
}

private fun accountHash(identity: String): String = MessageDigest.getInstance("SHA-256")
    .digest(identity.toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it) }

/**
 * Where the history lives between launches.
 *
 * An interface so the ordering of writes against deletes can be tested without a filesystem, and
 * without depending on which of two IO threads happens to win.
 */
internal interface HistoryPersistence {
    fun read(): String?
    fun write(json: String)
    fun delete()
}

/** The real one: an [AtomicFile], so a kill mid-write cannot truncate it. */
internal class FileHistoryPersistence(file: File) : HistoryPersistence {
    private val file = AtomicFile(file)

    override fun read(): String? = file.readUtf8OrNull()

    override fun write(json: String) {
        runCatching { file.writeUtf8(json) }
    }

    override fun delete() {
        runCatching { file.deleteUnderLock() }
    }
}

/**
 * What the next persist should make the file say, and which mutation asked for it.
 *
 * The generation is the whole point: every mutation orders itself against the others, so a persist
 * that starts late can tell that it has nothing left to say rather than writing what it captured.
 */
private sealed interface PendingPersist {
    val generation: Long

    data class Write(override val generation: Long, val snapshots: List<HistorySnapshot>) : PendingPersist
    data class Delete(override val generation: Long) : PendingPersist
}

/**
 * Records a rolling history of playback positions over real time so the user can "jump back to
 * where they fell asleep" — even though playback kept going. Snapshots are taken by the media
 * service while playing (so it keeps logging with the app backgrounded) and persisted to disk so
 * they survive process death. Inspired by Audiobookshelf's listening-history rewind.
 *
 * Mutations are ordered by a generation counter rather than by which IO job reaches the write lock
 * first. Two jobs launched in order can arrive in either order — they run on a multi-threaded
 * dispatcher — so a job that wrote the list it captured could put an older history back over a
 * newer one, and a `clear` could delete a file that a later `record` had just written. Each persist
 * instead performs the newest pending intent and skips entirely if a newer one has already landed.
 */
class PlaybackHistoryStore internal constructor(
    private val persistence: HistoryPersistence,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(
        FileHistoryPersistence(File(context.applicationContext.filesDir, "playback_history.json")),
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter<List<HistorySnapshot>>(
        Types.newParameterizedType(List::class.java, HistorySnapshot::class.java),
    )
    private val lock = Any()
    private val writeMutex = Mutex()

    /** Guarded by [lock]: the newest intent, and how many mutations have been ordered. */
    private var generation = 0L
    private var pending: PendingPersist? = null
    private var persistJob: Job? = null

    /** Guarded by [writeMutex]: the newest generation that has actually reached the disk. */
    private var persistedGeneration = 0L

    /** The account new snapshots are stamped with; see [bindAccount]. */
    @Volatile
    private var account: String? = null

    private val _snapshots = MutableStateFlow(load())
    val snapshots: StateFlow<List<HistorySnapshot>> = _snapshots.asStateFlow()

    init {
        trimExpired()
    }

    /** Also called when the app returns to the foreground after days without playback. */
    fun trimExpired() {
        synchronized(lock) {
            val current = _snapshots.value
            val fresh = trimHistory(current, now())
            if (fresh === current) return
            _snapshots.value = fresh
            pending = if (fresh.isEmpty()) PendingPersist.Delete(++generation)
                else PendingPersist.Write(++generation, fresh)
        }
        scope.launch { persistPending() }
    }

    fun record(
        timestamp: Long,
        mediaId: String,
        fictionId: Int,
        chapterId: Int,
        title: String,
        fictionTitle: String?,
        positionMs: Long,
        playing: Boolean? = null,
        startsSession: Boolean = false,
        newlyPlayed: Boolean = false,
    ) {
        if (mediaId.isBlank()) return
        synchronized(lock) {
            val snap = HistorySnapshot(
                timestamp, mediaId, fictionId, chapterId, title, fictionTitle, positionMs.coerceAtLeast(0L), account,
                playing, startsSession, newlyPlayed,
            )
            val current = _snapshots.value
            val last = current.lastOrNull()
            // The row that ends a stall is where counting resumes, so a tick must not replace it.
            val endsStall = last?.playing == true && current.getOrNull(current.lastIndex - 1)?.playing == false
            // Coalesce duplicate ticks, never a play/pause boundary or the one sample that
            // proves this phone marked the chapter during the interrupted session.
            val updated = if (last != null && last.mediaId == mediaId && timestamp - last.timestamp in 0L..4_999L &&
                last.playing == playing && !endsStall && !last.startsSession && !startsSession && !last.newlyPlayed && !newlyPlayed
            ) {
                current.dropLast(1) + snap
            } else {
                current + snap
            }
            val list = trimHistory(updated, timestamp)
            _snapshots.value = list
            pending = PendingPersist.Write(++generation, list)
            schedulePersist()
        }
    }

    /**
     * Scope the history to the signed-in account [key] (#368).
     *
     * Snapshots another account recorded are dropped — they name fiction ids that mean a different
     * book here, or none. Unstamped ones from before the key existed are adopted by the first account
     * bound, which on an upgrade is the account that recorded them.
     *
     * Signing out ([key] null) keeps everything: the next sign-in is usually the same account, and
     * only then is it known whether the history still applies.
     *
     * Snapshots stamped with one of [formerKeys] are this account's under an older key (see
     * [historyAccountKeys]) and are restamped with [key].
     */
    fun bindAccount(key: String?, formerKeys: Collection<String> = emptyList()) {
        synchronized(lock) {
            account = key
            if (key == null) return
            val current = _snapshots.value
            val scoped = current.mapNotNull { snapshot ->
                when (snapshot.account) {
                    key -> snapshot
                    null, in formerKeys -> snapshot.copy(account = key)
                    else -> null
                }
            }
            if (scoped == current) return
            _snapshots.value = scoped
            pending = if (scoped.isEmpty()) {
                PendingPersist.Delete(++generation)
            } else {
                PendingPersist.Write(++generation, scoped)
            }
            persistJob?.cancel()
            persistJob = null
        }
        scope.launch { persistPending() }
    }

    /** A late service callback must never stamp the next listener's history. */
    internal fun withBoundAccount(keys: Collection<String>, block: () -> Unit) {
        synchronized(lock) {
            if (account in keys) block()
        }
    }

    fun clear() {
        synchronized(lock) {
            _snapshots.value = emptyList()
            pending = PendingPersist.Delete(++generation)
            persistJob?.cancel()
            persistJob = null
        }
        scope.launch { persistPending() }
    }

    suspend fun flush() {
        synchronized(lock) {
            persistJob?.cancel()
            persistJob = null
        }
        withContext(scope.coroutineContext.minusKey(Job)) { persistPending() }
    }

    private fun schedulePersist() {
        if (persistJob != null) return
        persistJob = scope.launch(start = CoroutineStart.LAZY) {
            delay(PERSIST_INTERVAL_MS)
            synchronized(lock) {
                if (persistJob !== coroutineContext[Job]) return@launch
                persistJob = null
            }
            persistPending()
        }.also { it.start() }
    }

    /**
     * Carry out the newest pending intent, or nothing at all.
     *
     * Deliberately reads [pending] *inside* the lock rather than being handed a list: that read is
     * what makes a late job write the current history instead of the one it was queued with.
     */
    internal suspend fun persistPending() {
        writeMutex.withLock {
            val action = synchronized(lock) { pending } ?: return@withLock
            if (action.generation <= persistedGeneration) return@withLock
            when (action) {
                is PendingPersist.Write -> persistence.write(adapter.toJson(action.snapshots))
                is PendingPersist.Delete -> persistence.delete()
            }
            persistedGeneration = action.generation
        }
    }

    private fun load(): List<HistorySnapshot> =
        runCatching { persistence.read()?.let { adapter.fromJson(it) } }
            .getOrNull()
            ?: emptyList()

    private companion object {
        const val PERSIST_INTERVAL_MS = 300_000L
    }
}
