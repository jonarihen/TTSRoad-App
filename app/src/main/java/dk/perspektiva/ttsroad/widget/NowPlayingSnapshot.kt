package dk.perspektiva.ttsroad.widget

import android.content.Context
import androidx.core.util.AtomicFile
import androidx.media3.common.C
import androidx.media3.common.Player
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dk.perspektiva.ttsroad.core.deleteUnderLock
import dk.perspektiva.ttsroad.core.readUtf8OrNull
import dk.perspektiva.ttsroad.core.writeUtf8
import dk.perspektiva.ttsroad.player.PendingProgress
import dk.perspektiva.ttsroad.player.waitingForAudio
import java.io.File
import kotlin.math.roundToLong
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The last thing the player was doing, written where a dead process can still be asked about it.
 *
 * A home-screen widget cannot hold a [androidx.media3.session.MediaController]: it is rendered by
 * the launcher, on demand, long after this app's process has been reaped. So the service leaves a
 * note behind instead. Everything the widget draws comes from here, and nothing it draws requires
 * the player to be alive.
 *
 * [dk.perspektiva.ttsroad.player.PlaybackHistoryStore] keeps listening history for Jump back.
 * The widget needs one record of the current selection and whether playback is active.
 *
 * [speed] is here so the widget can extrapolate honestly. Someone listening at 1.75x covers
 * twenty-six seconds of a chapter in fifteen seconds of wall clock, and a progress bar that assumed
 * 1.0x would fall behind by nearly half.
 */
data class NowPlayingSnapshot(
    val mediaId: String = "",
    val fictionId: Int = 0,
    val chapterId: Int = 0,
    val chapterTitle: String = "",
    val fictionTitle: String? = null,
    val coverUrl: String? = null,
    val positionMs: Long = 0L,
    /** Zero when the player has not resolved one yet, which is normal for the first second. */
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val speed: Float = 1f,
    /** Wall clock when this was written. The whole staleness argument rests on it. */
    val updatedAt: Long = 0L,
    /** Only an account-stamped note is eligible for offline playback. */
    val ownerKey: String? = null,
    /** When the position was observed. Zero means display only. Fresh playback uses [updatedAt]. */
    val positionRecordedAt: Long? = null,
    /** Buffering or recovering. The Pause button is live but the position is stationary. */
    val waitingForAudio: Boolean = false,
)

/**
 * A redraw of a paused chapter (metadata, speed, yielding to a different device) is not
 * listening. Only a matching pause or intentional seek can supply an offline position. A
 * delayed write for the chapter just left must never lend its timestamp to the current one.
 */
internal fun NowPlayingSnapshot.observedPositionTime(saved: PendingProgress?): Long? = when {
    isPlaying -> null
    saved != null && saved.chapterId == chapterId && saved.fictionId == fictionId &&
        (saved.positionSeconds * 1_000.0).roundToLong() == positionMs -> saved.recordedAtMillis
    else -> 0L
}

/**
 * Take the small, durable slice of the real player that a launcher is able to render later.
 *
 * Kept here rather than in the service so the mapping can be tested against a real Media3
 * [Player] contract. In particular, an unresolved duration is [C.TIME_UNSET], not zero, and a
 * position can briefly be negative around a discontinuity. Neither value belongs in the file the
 * widget reads.
 */
internal fun nowPlayingSnapshotOf(
    player: Player,
    isPlaying: Boolean = player.isPlaying,
    updatedAt: Long = System.currentTimeMillis(),
): NowPlayingSnapshot? {
    val item = player.currentMediaItem ?: return null
    val metadata = item.mediaMetadata
    val extras = metadata.extras
    val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
    return NowPlayingSnapshot(
        mediaId = item.mediaId,
        fictionId = extras?.getInt("fiction_id")?.takeIf { it > 0 } ?: 0,
        chapterId = extras?.getInt("chapter_id")?.takeIf { it > 0 } ?: 0,
        chapterTitle = metadata.title?.toString()?.takeIf { it.isNotBlank() } ?: "Chapter",
        fictionTitle = metadata.albumTitle?.toString()?.takeIf { it.isNotBlank() },
        coverUrl = metadata.artworkUri?.toString(),
        positionMs = player.currentPosition.coerceAtLeast(0L),
        durationMs = duration,
        isPlaying = isPlaying,
        waitingForAudio = player.waitingForAudio,
        speed = player.playbackParameters.speed.takeIf { it > 0f } ?: 1f,
        updatedAt = updatedAt,
    )
}

/**
 * Reads and writes the single [NowPlayingSnapshot], as JSON in `filesDir`.
 *
 * A plain file rather than DataStore because the reader is a Glance worker in whatever process the
 * launcher decided to wake, and the write is a fire-and-forget from the media service. There is one
 * record, it is small, and the newest note about what the player is doing supersedes an older one.
 *
 * "Newest" is the subtle part. The service captures a snapshot on the main thread — Media3 requires
 * that — and then persists it off it, from several paths at once: the 15s tick, playing changes,
 * item transitions, discontinuities and speed changes. Whichever coroutine reached the disk last
 * used to win, which is not the same as the newest capture, so a pause could be overwritten by a
 * tick captured before it and the widget would offer a pause button over stopped audio. Sign-out
 * had the same problem in reverse: its delete could be undone by a publish already in flight.
 *
 * So ordering is explicit. A caller takes a [nextGeneration] at capture time, on the thread it
 * captured on, and every persist applies only if no newer generation has already landed.
 *
 * Every failure is swallowed to a null or a no-op. A widget that cannot read its own note should
 * show the empty state; it must never take the media service down with it.
 */
class NowPlayingStore internal constructor(private val persistence: SnapshotPersistence) {
    constructor(context: Context) : this(
        FileSnapshotPersistence(File(context.applicationContext.filesDir, "widget_now_playing.json")),
    )

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(NowPlayingSnapshot::class.java)

    private val mutex = Mutex()
    private val generation = AtomicLong(0L)
    private val revision = MutableStateFlow(0L)

    /**
     * The note on disk now, then again after each change this instance makes to it. A widget
     * session stays open for a while after drawing and only redraws for state it collects.
     */
    internal val notes: Flow<NowPlayingSnapshot?> =
        revision.map { read() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** Guarded by [mutex]: the newest generation that has actually reached the disk. */
    private var appliedGeneration = 0L

    /**
     * A correction is narrower than a sign-out. It can arrive before a captured pause reaches
     * disk, while another book is visible or before the first note has been written at all.
     * Keep its per-chapter cutoffs only until a newer capture makes those writes obsolete.
     */
    private class Correction(
        val throughGeneration: Long,
        private val owners: Set<String>,
        private val fictionId: Int,
        private val throughMillis: Map<Int, Long>,
    ) {
        fun retires(note: NowPlayingSnapshot): Boolean {
            val cutoff = throughMillis[note.chapterId] ?: return false
            return note.ownerKey in owners && note.fictionId == fictionId &&
                (note.positionRecordedAt ?: note.updatedAt) <= cutoff
        }
    }

    private val corrections = mutableListOf<Correction>()

    private fun advance(generation: Long) {
        appliedGeneration = generation
        corrections.removeAll { it.throughGeneration <= generation }
    }

    fun read(): NowPlayingSnapshot? =
        runCatching { persistence.read()?.let { adapter.fromJson(it) } }
            .getOrNull()
            ?.takeIf { it.mediaId.isNotBlank() }

    /**
     * Claim a place in the order.
     *
     * Called at the moment the player is read, so the sequence the widget ends up agreeing with is
     * the sequence things actually happened in — not the order the IO dispatcher got round to.
     */
    fun nextGeneration(): Long = generation.incrementAndGet()

    fun write(snapshot: NowPlayingSnapshot) {
        runCatching { persistence.write(adapter.toJson(snapshot)) }
        revision.update { it + 1 }
    }

    /** Signing out must not leave the last book's title on the home screen. */
    fun clear() {
        runCatching { persistence.delete() }
        revision.update { it + 1 }
    }

    /**
     * Persist [snapshot] as [generation], or do nothing because something newer already landed.
     *
     * A null [snapshot] means "the queue is empty": the previous record is kept but marked stopped,
     * so "last heard" survives rather than collapsing into "nothing played". That read-modify-write
     * happens under the same lock, or a concurrent publish could land between the two halves.
     */
    suspend fun publish(generation: Long, snapshot: NowPlayingSnapshot?, stoppedAt: Long) {
        mutex.withLock {
            if (generation <= appliedGeneration) return@withLock
            if (snapshot != null && corrections.any { generation <= it.throughGeneration && it.retires(snapshot) }) {
                return@withLock
            }
            advance(generation)
            if (snapshot != null) {
                // A fresh Pause button during a long wait does not mean this position was heard
                // again. Keep its original time through retries and cancellation so it cannot
                // supersede a later server rewind. A cold pending start has no observation yet.
                val previous = if (snapshot.isPlaying) null else read()?.takeIf {
                    it.ownerKey == snapshot.ownerKey && it.mediaId == snapshot.mediaId &&
                        it.positionMs == snapshot.positionMs && !it.isPlaying
                }
                val captured = when {
                    (snapshot.positionRecordedAt ?: 0L) > 0L -> snapshot.positionRecordedAt
                    previous != null -> previous.positionRecordedAt ?: previous.updatedAt
                    snapshot.waitingForAudio -> 0L
                    else -> snapshot.positionRecordedAt
                }
                write(snapshot.copy(positionRecordedAt = captured))
            } else {
                read()?.let { previous ->
                    // A cold start can restore the preferred speed before a queue exists.
                    // Keep the widget current without promoting old progress over a later pause.
                    write(
                        previous.copy(
                            isPlaying = false,
                            waitingForAudio = false,
                            updatedAt = stoppedAt,
                            positionRecordedAt = previous.positionRecordedAt ?: previous.updatedAt,
                        ),
                    )
                }
            }
        }
    }

    /** A manual correction or server reset invalidates only this account's old observation. */
    internal suspend fun clearSuperseded(
        ownerKeys: Collection<String>,
        fictionId: Int,
        throughMillis: Map<Int, Long>,
    ): Boolean {
        val correction = Correction(generation.get(), ownerKeys.toSet(), fictionId, throughMillis.toMap())
        return mutex.withLock {
            if (correction.throughGeneration > appliedGeneration) corrections += correction
            val note = read() ?: return@withLock false
            if (!correction.retires(note)) return@withLock false
            // Do not advance the global cursor: an unrelated capture may still be in flight.
            clear()
            true
        }
    }

    /**
     * A normal empty queue keeps "last heard". A deleted book must disappear, including when
     * only its paused note is left after a process restart. Fence publishes captured before
     * deletion just as on sign-out, preserving a newer book or another account's note.
     */
    internal suspend fun removeFictionAt(generation: Long, fictionId: Int, owners: Collection<String>) {
        mutex.withLock {
            if (generation <= appliedGeneration) return@withLock
            advance(generation)
            val note = read() ?: return@withLock
            if (note.fictionId == fictionId && (note.ownerKey == null || note.ownerKey in owners)) clear()
        }
    }

    /** Remove the note as [generation]. Ordered against [publish], so neither can undo the other. */
    suspend fun clearAt(generation: Long) {
        mutex.withLock {
            if (generation <= appliedGeneration) return@withLock
            advance(generation)
            clear()
        }
    }
}

/**
 * Where the note physically lives.
 *
 * An interface so the ordering above can be tested without a filesystem and without depending on
 * which of two IO threads happens to win.
 */
internal interface SnapshotPersistence {
    fun read(): String?
    fun write(json: String)
    fun delete()
}

/**
 * The real one. Writes through an [AtomicFile]: the launcher may read
 * this file at any moment, and a half-written record is one the widget has to discard.
 */
internal class FileSnapshotPersistence(file: File) : SnapshotPersistence {
    private val file = AtomicFile(file)

    override fun read(): String? = file.readUtf8OrNull()

    override fun write(json: String) {
        runCatching { file.writeUtf8(json) }
    }

    override fun delete() {
        runCatching { file.deleteUnderLock() }
    }
}
