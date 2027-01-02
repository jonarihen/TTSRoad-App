package dk.perspektiva.ttsroad

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.util.AtomicFile
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.core.deleteUnderLock
import dk.perspektiva.ttsroad.core.readUtf8OrNull
import dk.perspektiva.ttsroad.core.writeUtf8
import dk.perspektiva.ttsroad.data.ChapterNotificationEntry
import dk.perspektiva.ttsroad.data.ChapterNotificationState
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.presentation
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.newlyReady
import dk.perspektiva.ttsroad.download.newChaptersToDownload
import dk.perspektiva.ttsroad.player.historyAccountKeys
import dk.perspektiva.ttsroad.player.historyAccountKey
import dk.perspektiva.ttsroad.player.parseServerInstant
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Which notices were already ready the last time *anything* looked, kept on disk (#344).
 *
 * In memory, that set was lost with the process, so the first look of every session was silent by
 * necessity — and a chapter that became ready while the app was closed was absorbed into that
 * silent look and never announced. On disk, a cold start (or the background job) compares against
 * what was last seen and announces only the difference.
 *
 * The rule that keeps the backlog quiet survives unchanged: an account this handset has **no**
 * record for reads as null, and [newlyReady] announces nothing on a null. One record, for one
 * account, keyed by `historyAccountKey` — server and account, hashed, so a rotated token keeps the
 * record (#455) and nothing identifying is written here. A different account finds no record and
 * starts silent, which is exactly the "never announce the previous account's chapters" rule.
 *
 * Plain text rather than Moshi on purpose: nothing reflective lives outside `data/` without a
 * proguard line. Keep the first two lines readable by earlier builds.
 */
internal class NewChapterSeenStore(file: File) {
    private val file = AtomicFile(file)

    constructor(context: Context) : this(File(context.applicationContext.filesDir, FileName))

    fun read(account: String): Set<Int>? = record(account)?.ready

    fun record(account: String): NoticeRecord? = synchronized(Lock) {
        val lines = file.readUtf8OrNull()?.lines() ?: return null
        if (lines.firstOrNull() != account) return null
        fun numbers(index: Int) = lines.getOrNull(index).orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }
        val ready = numbers(1).toSet()
        NoticeRecord(
            ready = ready,
            firstPoll = lines.getOrNull(2)?.toLongOrNull() ?: System.currentTimeMillis(),
            highestId = lines.getOrNull(3)?.toIntOrNull() ?: (ready.maxOrNull() ?: 0),
            waiting = numbers(4).toSet(),
            pending = unpackAlertTargets(numbers(5).toIntArray()).toSet(),
        )
    }

    fun write(account: String, ids: Set<Int>) = write(account, NoticeRecord(ready = ids))

    fun write(account: String, record: NoticeRecord) = synchronized(Lock) {
        val text = listOf(
            account, record.ready.sorted().joinToString(","), record.firstPoll, record.highestId,
            record.waiting.sorted().joinToString(","), record.pending.toList().packed().joinToString(","),
        ).joinToString("\n")
        runCatching { file.writeUtf8(text) }
        Unit
    }

    fun clear() = synchronized(Lock) {
        runCatching { file.deleteUnderLock() }
        Unit
    }

    companion object {
        const val FileName: String = "new_chapters_seen.txt"
        private val Lock = Any()
    }
}

/** A silent baseline plus positive evidence for transitions beyond the first page. */
internal data class NoticeRecord(
    val ready: Set<Int>,
    val firstPoll: Long = System.currentTimeMillis(),
    val highestId: Int = ready.maxOrNull() ?: 0,
    val waiting: Set<Int> = emptySet(),
    val pending: Set<ChapterAlertTarget> = emptySet(),
)

private val AnnounceLock = Mutex()
private val DownloadLock = Mutex()

/**
 * A promoted row may be old. Report a genuinely new ID, a previously observed waiting row,
 * or a server readiness time after the first look at this account. The time covers a chapter
 * that finished on a page we had never loaded. An unreadable time proves nothing on its own.
 */
internal suspend fun announceNewlyReady(
    notifications: List<ChapterNotificationEntry>,
    session: SessionState,
    store: NewChapterSeenStore,
    notifier: NewChapterNotifier,
    complete: Boolean = true,
    downloadsEnabled: Boolean? = null,
    now: Long = System.currentTimeMillis(),
    stillOwns: suspend () -> Boolean,
): List<ChapterNotificationEntry> = AnnounceLock.withLock {
    val keys = historyAccountKeys(session)
    val account = keys.firstOrNull() ?: return emptyList()
    val before = keys.firstNotNullOfOrNull { store.record(it) } ?: store.record(notificationSessionKey(session))
    val rows = notifications.distinctBy { it.id }
    val (candidates, seen) = newlyReady(rows, before?.ready)
    val fresh = candidates.filter { entry ->
        before != null && (entry.id in before.waiting || entry.id > before.highestId ||
            (parseServerInstant(entry.readyAt) ?: Long.MIN_VALUE) > before.firstPoll)
    }
    val pulled = rows.filter { it.presentation == ChapterNotificationState.Pulled ||
        it.presentation == ChapterNotificationState.Stalled }.map { it.id }
    val byId = rows.associateBy { it.id }
    val pending = before?.pending.orEmpty().filterTo(mutableSetOf()) { target ->
        val observed = byId[target.noticeId]
        if (observed == null) !complete else observed.alertTarget() == target &&
            observed.presentation == ChapterNotificationState.Ready
    }
    when (downloadsEnabled) {
        false -> pending.clear()
        true -> fresh.filter { it.playable && it.fiction.id > 0 && it.chapter.id > 0 }
            .mapTo(pending) { it.alertTarget() }
        null -> Unit // A failed preference read must not discard an earlier download.
    }
    if (!stillOwns()) return emptyList()
    store.write(account, NoticeRecord(
        ready = seen,
        firstPoll = before?.firstPoll ?: now,
        highestId = maxOf(before?.highestId ?: 0, rows.maxOfOrNull { it.id } ?: 0),
        waiting = (before?.waiting.orEmpty() + pulled) - seen,
        pending = pending,
    ))
    notifier.reconcile(session, rows, fresh, complete)
    fresh
}

/** Both pollers and the open screen's additional pages share the same durable observations. */
internal suspend fun processChapterNotices(
    context: Context,
    observed: List<ChapterNotificationEntry>,
    session: SessionState,
    store: NewChapterSeenStore,
    notifier: NewChapterNotifier,
    complete: Boolean,
    stillOwns: suspend () -> Boolean,
) {
    val enabled = try {
        ServiceLocator.downloadPreferences(context).current().autoDownloadNewChapters
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
    announceNewlyReady(
        observed, session, store, notifier, complete = complete, downloadsEnabled = enabled, stillOwns = stillOwns,
    )
    if (enabled == true) autoDownloadNewlyReady(context, observed, session, store, stillOwns)
}

/** The ordinary manager owns Wi-Fi constraints, resumptions and manual retention. */
internal suspend fun autoDownloadNewlyReady(
    context: Context,
    observed: List<ChapterNotificationEntry>,
    session: SessionState,
    store: NewChapterSeenStore,
    stillOwns: suspend () -> Boolean,
) {
    processPendingDownloads(
        observed, session, store, stillOwns,
        load = { fictionId ->
            val response = ServiceLocator.repository(context).chapters(fictionId, playableOnly = true, asSession = session)
            check(response.fiction.id == fictionId && stillOwns())
            ServiceLocator.libraryCache(context).rememberDownloadedChapters(session, response)
            check(stillOwns())
            response.chapters
        },
        enqueue = { chapters, wanted ->
            withContext(Dispatchers.Main) {
                if (!stillOwns()) return@withContext
                val downloads = ServiceLocator.offlineDownloads(context)
                downloads.download(
                    newChaptersToDownload(chapters, wanted, downloads.downloads.value),
                    session.serverUrl,
                    queueWhenRefused = true,
                )
            }
        },
    )
}

/**
 * Notification delivery and download delivery are separate acknowledgements. A failed
 * lookup stays pending, while a later book can proceed. Never hold the alert lock over IO.
 */
internal suspend fun processPendingDownloads(
    observed: List<ChapterNotificationEntry>,
    session: SessionState,
    store: NewChapterSeenStore,
    stillOwns: suspend () -> Boolean,
    load: suspend (Int) -> List<ChapterSummary>,
    enqueue: suspend (List<ChapterSummary>, Set<Int>) -> Unit,
) = DownloadLock.withLock {
    val account = historyAccountKey(session) ?: return@withLock
    val current = observed.mapTo(mutableSetOf()) { it.alertTarget() }
    val eligible = store.record(account)?.pending.orEmpty().intersect(current)
    for ((fictionId, targets) in eligible.groupBy { it.fictionId }) {
        if (!stillOwns()) return@withLock
        try {
            val chapters = load(fictionId)
            if (!stillOwns()) return@withLock
            // A newer poll can resolve this notice or turn downloads off during a slow
            // lookup. Recheck the acknowledged account record before queueing any audio.
            val remaining = store.record(account)?.pending.orEmpty()
            val wanted = targets.filter { it in remaining }.mapTo(mutableSetOf()) { it.chapterId }
            val available = chapters.filter { it.audio != null && it.resolvedChapterId in wanted }
                .mapTo(mutableSetOf()) { it.resolvedChapterId }
            if (available.isEmpty()) continue
            enqueue(chapters, available)
            if (!stillOwns()) return@withLock
            AnnounceLock.withLock acknowledge@ {
                val record = store.record(account) ?: return@acknowledge
                val sent = targets.filter { it.chapterId in available }.toSet()
                store.write(account, record.copy(pending = record.pending - sent))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Retain this book for the next eligible poll and continue with the rest.
        }
    }
}

/**
 * The check that runs with the app closed (#344).
 *
 * A platform [JobService] rather than WorkManager: the job is one periodic, network-constrained
 * request, the platform scheduler does exactly that, and the app gains no dependency (and no
 * reflective initializer for R8 to worry about) for it.
 *
 * Gated exactly as the in-app poller is — signed in, capabilities resolved, and both
 * `notifications` and `follows` — because discovery is unauthenticated and a capable server says
 * `notifications: true` to a phone with nobody signed in. Signed out, the job cancels itself; the
 * next sign-in schedules it again.
 */
class NewChapterPollJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        scope.launch {
            try {
                runCheck(applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A failed poll is not an error worth surfacing from the background: the next
                // period tries again, and the in-app poll shows failures where someone is looking.
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        scope.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        internal const val JobId: Int = 4176

        /** Thirty minutes: well inside a reading session, and gentle on a phone left in a drawer. */
        internal val Period: Long = TimeUnit.MINUTES.toMillis(30)

        /**
         * Schedules the periodic check unless it already is. Idempotent, and deliberately does not
         * re-register an existing job: that would restart its period on every launch.
         */
        fun schedule(context: Context) {
            val scheduler = ContextCompat.getSystemService(context, JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(JobId) != null) return
            val job = JobInfo.Builder(JobId, ComponentName(context, NewChapterPollJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(Period)
                .setPersisted(true)
                .build()
            runCatching { scheduler.schedule(job) }
        }

        fun cancel(context: Context) {
            val scheduler = ContextCompat.getSystemService(context, JobScheduler::class.java) ?: return
            runCatching { scheduler.cancel(JobId) }
        }

        /** The body of one run, separate from the service so it is callable from a test. */
        internal suspend fun runCheck(
            context: Context,
            repository: TtsRoadRepository = ServiceLocator.repository(context),
            currentSession: suspend () -> SessionState = { ServiceLocator.tokenStore(context).current() },
            store: NewChapterSeenStore = NewChapterSeenStore(context),
            notifier: NewChapterNotifier = NewChapterNotifier(context.applicationContext),
            hasStoredToken: suspend () -> Boolean = { ServiceLocator.tokenStore(context).hasStoredToken() },
        ) {
            val session = currentSession()
            if (!session.isLoggedIn) {
                // A token that is stored but could not be opened is a Keystore failure, not a
                // sign-out: stay scheduled and let the next period try again (#448).
                if (!hasStoredToken()) {
                    cancel(context)
                    notifier.clear()
                }
                return
            }
            repository.refreshCurrentCapabilities()
            val resolved = repository.currentCapabilitiesResolved.value
            val capabilities = repository.currentCapabilities.value
            if (!canUseChapterNotifications(capabilities, session, resolved)) {
                // A resolved "no" is this server's answer and will not change under us; an
                // unresolved one is a dropped request, and the next period asks again.
                if (resolved) {
                    cancel(context)
                    notifier.clear()
                }
                return
            }
            val response = repository.chapterNotifications(owner = session) ?: return
            val stillOwns: suspend () -> Boolean = {
                val live = currentSession()
                live.isLoggedIn && live.isSameSession(session)
            }
            processChapterNotices(
                context, response.notifications, session, store, notifier,
                complete = response.nextBeforeId == null && response.notifications.distinctBy { it.id }.size == response.unread,
                stillOwns = stillOwns,
            )
        }
    }
}
