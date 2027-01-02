package dk.perspektiva.ttsroad.player

import dk.perspektiva.ttsroad.data.OtherDevice
import dk.perspektiva.ttsroad.data.PlaybackSyncItem
import dk.perspektiva.ttsroad.data.PlaybackSyncState
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.UnsentPosition
import dk.perspektiva.ttsroad.data.sameServerAddress
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/**
 * A rejection the client should stop retrying.
 *
 * A stale or forgotten position lost to a newer server decision. The others mean the server
 * could not use what was sent, so resending it unchanged would keep the queue from draining.
 */
private val TerminalRejectReasons = setOf(
    "stale",
    "forgotten",
    "not_found",
    "empty",
    "missing_client_updated_at",
    "invalid_client_updated_at",
    "invalid_position",
)

/**
 * True when the server answered and will answer the same way again: a 4xx other than 401 (the
 * session ended — the entry belongs to that account and waits for it, #311) and the two that
 * explicitly mean "try later". Anything else — offline, a 5xx — keeps the entry queued.
 */
private fun Throwable.isPermanentRefusal(): Boolean =
    this is HttpException && code() in 400..499 && code() !in setOf(401, 408, 429)

/** What a flush did, for the caller that wants to react to reconciled state. */
data class ProgressFlushResult(
    val sent: Int = 0,
    val accepted: Int = 0,
    /** Items the server declined *because it held something newer*. */
    val overriddenByServer: List<PlaybackSyncState> = emptyList(),
    /** True when everything queued has now been dealt with one way or the other. */
    val drained: Boolean = false,
    /** Nothing was tried because the owner's server capabilities are not known yet. */
    val capabilitiesUnresolved: Boolean = false,
    /**
     * Per fiction the server answered for: who else is listening there, or null for nobody (#526).
     * A fiction missing from the map was not answered for, which is not the same as "nobody".
     */
    val otherDevices: Map<Int, OtherDevice?> = emptyMap(),
    /** Entries the server could not use. A newer server position is a valid reconciliation. */
    val refused: Int = 0,
)

/** Keep retryable changes distinct from permanent rejections when exporting a backup. */
internal data class BackupGap(val queued: Int = 0, val refused: Int = 0) {
    val total get() = queued + refused
}

/** How long [ProgressSync.flushUntilCapabilitiesResolve] waits between attempts: about four minutes in all. */
val CapabilityRetryDelaysMs: List<Long> = listOf(5_000L, 15_000L, 45_000L, 180_000L)

/**
 * Drains [PendingProgressStore] to the server.
 *
 * The ordering problem this solves is the server's, not the client's: `/playback/progress` writes
 * whatever it is handed, so a phone reconnecting after two hours offline overwrites a position the
 * browser reached in the meantime. `/playback/sync` takes a `client_updated_at` per item and
 * applies only a strictly newer one, which is why every queued entry carries the wall-clock moment
 * it was *recorded* rather than the moment it is sent.
 *
 * On a server without `batch_progress` this falls back to the single-item endpoint, still stamped:
 * server 1.5.11+ orders it the same way, an older one ignores the stamp and stays unordered. The
 * queue still helps there — a position recorded offline is retried rather than dropped.
 *
 * ## On trusting the device clock
 *
 * `client_updated_at` is this phone's wall clock, and a phone whose clock is wrong could in
 * principle stamp a write into the future and win every comparison until real time catches up. The
 * backend already defends the forward direction — it clamps each stamp with `min(stamp, now)`
 * before storing it, so a fast clock cannot push a watermark past the server's own time. A *slow*
 * clock loses conflicts it should have won, which costs a position rather than corrupting one. For
 * a single-user private install that is the right trade, and it matches the contract as written, so
 * the app trusts the device clock rather than trying to detect jumps.
 */
class ProgressSync(
    private val repository: TtsRoadRepository,
    private val store: PendingProgressStore,
    /** Reconcile local copies, retiring observations only through each rejected chapter's own stamp. */
    private val onSettled: suspend (SessionState, List<UnsentPosition>, Map<Int, Long>) -> Unit = { _, _, _ -> },
    /** Told which chapters a flush just got the server to hold as played, so open lists can follow (#526). */
    private val onPlayed: (fictionId: Int, chapterIds: Collection<Int>) -> Unit = { _, _ -> },
) {
    // One flush at a time. The 15s ticker, the pause listener and a reconnect can all ask at once,
    // and two overlapping flushes would send the same entries twice and race on resolving them.
    private val flushing = Mutex()

    /**
     * Send everything waiting, in batches the server will accept.
     *
     * Never throws: this runs from the media service, where a failure has no user to report it to
     * and the correct behaviour is to leave the entry queued for next time.
     */
    suspend fun flush(): ProgressFlushResult = flushAs(null)

    // Only opaque request IDs cross the controller boundary. Observe all completions for this
    // session while an export waits, including a flush already holding the mutex when it began.
    private class Export(val owner: SessionState, var refused: Int = 0)
    private val exports = mutableMapOf<String, Export>()

    internal suspend fun checkBackup(
        owner: SessionState,
        hasMedia: Boolean,
        requestServiceFlush: suspend (String) -> Boolean,
    ): BackupGap {
        val ticket = UUID.randomUUID().toString()
        val export = Export(owner)
        synchronized(exports) { exports[ticket] = export }
        try {
            if (!hasMedia && store.pendingFor(owner).isEmpty()) {
                // A flush removes settled rows before publishing its outcome. Wait through
                // that small window before treating an empty queue as a complete backup.
                flushing.withLock {
                    if (store.pendingFor(owner).isEmpty()) {
                        return BackupGap(refused = synchronized(exports) { export.refused })
                    }
                }
            }
            val delivered = requestServiceFlush(ticket)
            check(owner.isSameSession(repository.currentSession())) { "Sign-in changed. Start the export again." }
            val queued = store.pendingFor(owner).size
            val refused = synchronized(exports) { export.refused }
            check(delivered || queued + refused > 0) { "Could not check the current position. Try saving again." }
            return BackupGap(queued, refused)
        } finally {
            synchronized(exports) { exports.remove(ticket) }
        }
    }

    internal fun backupOwner(ticket: String?): SessionState? =
        synchronized(exports) { exports[ticket]?.owner }

    /** Called only by the media service, which also handles another device taking over. */
    internal suspend fun flushForBackup(owner: SessionState): ProgressFlushResult = flushAs(owner)

    private suspend fun flushAs(owner: SessionState?): ProgressFlushResult = flushing.withLock {
        // Only the signed-in account's own entries. Another account's wait for it to come back;
        // posting them here would write that listener's chapter positions into this account.
        val session = repository.currentSession()
        check(owner == null || owner.isSameSession(session)) { "Sign-in changed. Start the export again." }
        val queued = store.pendingFor(session)
        if (queued.isEmpty()) return@withLock ProgressFlushResult(drained = true)

        // The endpoint is chosen by what *this session's* server supports, resolved for it — not by
        // the published flags, which right after a sign-in or an account switch can still be the
        // placeholder or the previous server's. Unknown means wait: the legacy endpoint would drop
        // the stamps and let an offline position overwrite a newer one from the browser.
        val capabilities = repository.resolvedCapabilitiesFor(session.serverUrl)
            ?: return@withLock ProgressFlushResult(drained = false, capabilitiesUnresolved = true)

        val result = if (capabilities.batchProgress) {
            flushBatched(queued, session, repository.playbackSyncBatchLimit(capabilities))
        } else {
            flushOneAtATime(queued, session)
        }
        if (result.refused > 0) synchronized(exports) {
            for (export in exports.values) {
                if (export.owner.isSameSession(session)) export.refused += result.refused
            }
        }
        result
    }

    /**
     * [flush], retried after [delays] for as long as the only obstacle is capability discovery.
     *
     * The owner-return flush runs once, at the moment an account becomes current — often while the
     * network is still settling — and nothing else would retry it with nothing playing. Each
     * attempt is an ordinary [flush], so it stays serialised with every other flush; the wait
     * between attempts holds no lock. Gives up after the last delay, and stops as soon as an
     * attempt gets past discovery, whatever it then sent.
     */
    suspend fun flushUntilCapabilitiesResolve(
        delays: List<Long> = CapabilityRetryDelaysMs,
        sleep: suspend (Long) -> Unit = { delay(it) },
    ): ProgressFlushResult {
        var result = flush()
        for (wait in delays) {
            if (!result.capabilitiesUnresolved) break
            sleep(wait)
            result = flush()
        }
        return result
    }

    /**
     * The last flush before a sign-out (#480): send what this account has waiting and answer how
     * many positions are still unsent, which the sign-out would discard.
     *
     * Only this account's own entries count and are sent, as in [flush]; the backlog is cleared at
     * sign-out rather than kept, so a position can never reach whichever account signs in next.
     */
    suspend fun flushBeforeSignOut(): Int {
        val owner = repository.currentSession()
        flush()
        return store.pendingFor(owner).size
    }

    private suspend fun flushBatched(queued: List<PendingProgress>, session: SessionState, limit: Int): ProgressFlushResult {
        var accepted = 0
        var refusedCount = 0
        var sent = 0
        val overridden = mutableListOf<PlaybackSyncState>()
        val otherDevices = mutableMapOf<Int, OtherDevice?>()

        for (batch in queued.chunked(limit)) {
            if (repository.currentSession() != session) break // Switched account mid-flush.
            val byChapter = batch.associateBy { it.chapterId }
            // Bound to the session the entries were selected for: if another account signs in
            // between the check above and the request, it still goes out as [session] — never with
            // the newcomer's credentials.
            val attempt = runCatching {
                repository.syncProgress(batch.map { it.asSyncItem() }, asSession = session)
            }
            if (attempt.exceptionOrNull()?.isPermanentRefusal() == true) {
                // Refused as a whole: resending it unchanged would fail identically, forever.
                refusedCount += batch.size
                withContext(Dispatchers.IO) { store.resolve(batch) }
                continue
            }
            val response = attempt.getOrNull() ?: break // Offline again, or the call failed: keep the rest queued.

            sent += batch.size
            accepted += response.accepted.size
            refusedCount += response.rejected.count {
                it.reason in TerminalRejectReasons && it.reason != "stale" && it.reason != "forgotten"
            }
            response.otherDevice.forEach { (id, other) -> id.toIntOrNull()?.let { otherDevices[it] = other } }

            // Anything the server accepted is done with. So is anything it rejected for a reason
            // that will not change on a retry — leaving those queued would block the queue forever.
            val settled = buildList {
                response.accepted.forEach { byChapter[it.chapterId]?.let(::add) }
                response.rejected
                    .filter { it.reason in TerminalRejectReasons }
                    .forEach { rejected -> byChapter[rejected.chapterId]?.let(::add) }
            }
            val acceptedIds = response.accepted.mapTo(mutableSetOf()) { it.chapterId }
            val forgotten = response.rejected.filter { it.reason == "forgotten" }.mapTo(mutableSetOf()) { it.chapterId }
            settle(session, settled, acceptedIds, response.serverState, forgotten)

            // A `stale` rejection is the case this whole mechanism exists for: the phone's write
            // lost to a newer one. Hand back what the server actually holds so the caller can show
            // it, rather than letting the phone keep displaying a position that no longer exists.
            val staleChapters = response.rejected
                .filter { it.reason == "stale" || it.reason == "forgotten" }
                .map { it.chapterId }
                .toSet()
            response.serverState
                .filter { it.chapterId in staleChapters }
                .forEach(overridden::add)
        }

        return ProgressFlushResult(
            sent = sent,
            accepted = accepted,
            overriddenByServer = overridden,
            drained = store.pendingFor(session).isEmpty(),
            otherDevices = otherDevices,
            refused = refusedCount,
        )
    }

    /** An in-flight reply may settle only the exact observations it sent, on their own account. */
    private suspend fun settle(
        session: SessionState,
        records: List<PendingProgress>,
        accepted: Set<Int>,
        states: List<PlaybackSyncState>,
        forgotten: Set<Int>,
    ) {
        // Once the server answers, finish reconciling local files even if the service is torn
        // down. No network request or retry belongs inside this section.
        withContext(NonCancellable) {
            val resolved = withContext(Dispatchers.IO) { store.resolve(records) }
            if (resolved.isEmpty()) return@withContext
            val current = repository.currentSession()
            if (!session.isSameSession(current) && !session.sameListenerAfterRotation(current)) return@withContext
            reconcile(current, resolved, accepted, states, forgotten)
        }
    }

    /**
     * A password change can rotate the credential while an accepted response is on its way
     * back. Only the local copies can follow a proven owner across that boundary. Requests and
     * retries remain bound to the exact login that supplied the queued positions.
     */
    private fun SessionState.sameListenerAfterRotation(current: SessionState): Boolean =
        isLoggedIn && current.isLoggedIn && !username.isNullOrBlank() && username == current.username &&
            userId != null && userId == current.userId && sameServerAddress(serverUrl, current.serverUrl) &&
            serverInstanceId == current.serverInstanceId

    private suspend fun reconcile(
        session: SessionState,
        resolved: List<PendingProgress>,
        accepted: Set<Int>,
        states: List<PlaybackSyncState>,
        forgotten: Set<Int>,
    ) {
        val byChapter = states.associateBy { it.chapterId }
        val rejectedThrough = mutableMapOf<Int, Long>()
        val updates = resolved.mapNotNull { entry ->
            val id = entry.chapterId
            val remote = byChapter[id]
            when {
                id in accepted -> UnsentPosition(
                    id, remote?.positionSeconds ?: entry.positionSeconds, remote?.isPlayed ?: entry.isPlayed,
                    remote?.lastListenedAt ?: entry.clientUpdatedAt, entry.fictionId,
                )
                remote != null || id in forgotten -> {
                    rejectedThrough[id] = entry.recordedAtMillis
                    val position = remote?.positionSeconds ?: 0.0
                    val played = remote?.isPlayed == true
                    val resetAt = if (position == 0.0 && !played && remote?.lastListenedAt == null) {
                        remote?.clientUpdatedAt ?: remote?.updatedAt ?: entry.clientUpdatedAt
                    } else null
                    UnsentPosition(
                        id, position, played, remote?.lastListenedAt, entry.fictionId,
                        superseded = true, resetAt = resetAt,
                    )
                }
                else -> null
            }
        }
        resolved.filter { it.chapterId in accepted && it.isPlayed }.groupBy({ it.fictionId }, { it.chapterId })
            .forEach { (fictionId, ids) -> onPlayed(fictionId, ids) }
        if (updates.isNotEmpty()) onSettled(session, updates, rejectedThrough)
    }

    /**
     * The `/playback/progress` path, for a server without `batch_progress`.
     *
     * One call per chapter. Each carries its `client_updated_at`, which a 1.5.11+ server orders
     * like `/playback/sync` (a loser answers `stale` and is dropped, #526); an older one ignores it
     * and stays last-write-wins. A position recorded while offline is retried instead of discarded.
     */
    private suspend fun flushOneAtATime(queued: List<PendingProgress>, session: SessionState): ProgressFlushResult {
        var accepted = 0
        var refusedCount = 0
        var sent = 0
        val overridden = mutableListOf<PlaybackSyncState>()
        val otherDevices = mutableMapOf<Int, OtherDevice?>()
        for (entry in queued) {
            if (repository.currentSession() != session) break // Switched account mid-flush.
            val attempt = runCatching {
                repository.saveProgress(
                    fictionId = entry.fictionId,
                    chapterId = entry.chapterId,
                    positionSeconds = entry.positionSeconds,
                    isPlayed = entry.isPlayed,
                    asSession = session,
                    clientUpdatedAt = entry.clientUpdatedAt,
                )
            }
            val refused = attempt.exceptionOrNull()?.isPermanentRefusal() == true
            if (refused) refusedCount++
            // Still offline; keep this and everything after it. A refused entry (its chapter was
            // deleted, say) is dropped instead — at the head of the queue it would block the rest.
            if (attempt.isFailure && !refused) break
            val response = attempt.getOrNull()
            if (response != null) {
                sent++
                otherDevices[entry.fictionId] = response.otherDevice
            }
            val forgotten = response?.reason == "forgotten"
            val saved = !refused && !forgotten && response?.status !in setOf("stale", "ignored")
            if (saved) accepted++ else response?.serverState?.let(overridden::add)
            settle(
                session, listOf(entry), if (saved) setOf(entry.chapterId) else emptySet(),
                listOfNotNull(response?.serverState), if (forgotten) setOf(entry.chapterId) else emptySet(),
            )
        }
        return ProgressFlushResult(
            sent = sent,
            accepted = accepted,
            overriddenByServer = overridden,
            drained = store.pendingFor(session).isEmpty(),
            otherDevices = otherDevices,
            refused = refusedCount,
        )
    }
}

fun PendingProgress.asSyncItem(): PlaybackSyncItem = PlaybackSyncItem(
    chapterId = chapterId,
    positionSeconds = positionSeconds,
    isPlayed = isPlayed,
    clientUpdatedAt = clientUpdatedAt,
)

/**
 * Whether another device's listening should pause this one (#526).
 *
 * The server reports `other_device` for two minutes after that device last moved, so its mere
 * presence would pause someone who just put the laptop down and picked the phone up. What counts
 * is the other device *moving while this one plays*: the first report after [reset] (local play
 * started) is the baseline, and a different report for the same fiction later means it is still going.
 */
class OtherDeviceWatch {
    private val seen = mutableMapOf<Int, OtherDevice>()

    fun reset() = seen.clear()

    fun shouldPause(fictionId: Int, other: OtherDevice?): Boolean {
        if (other == null) {
            seen.remove(fictionId)
            return false
        }
        val before = seen.put(fictionId, other)
        return before != null && before != other
    }
}

/**
 * Asks for a flush whenever a signed-in account becomes current: at start, after a sign-in, and
 * when an account comes back after another was signed in over it. [ProgressSync] only ever sends
 * the current account's own entries, so without this a returning account's backlog would sit
 * until its next playback tick. Flushes are serialised inside [ProgressSync], so one triggered here
 * cannot overlap the tick, pause or chapter-end flushes.
 *
 * A new token for the same account counts too. A password change can rotate it while a flush is
 * running on the old one, which then fails or stops at the session check — and with nothing playing
 * and capabilities already resolved, nothing else would ask again. Which entries go out is still
 * decided by server and account in [PendingProgressStore.pendingFor], not by the token.
 */
class OwnerProgressFlush(private val flush: () -> Unit) {
    private var current: Triple<String, String?, String?>? = null

    fun onSession(session: SessionState) {
        val identity = if (session.isLoggedIn) Triple(session.serverUrl, session.username, session.token) else null
        if (identity == current) return
        current = identity
        if (identity != null) flush()
    }
}
