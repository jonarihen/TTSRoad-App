package dk.perspektiva.ttsroad.widget

import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.player.historyAccountKeys
import dk.perspektiva.ttsroad.player.remainingMsAtSpeed
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * What the home-screen widget should say, worked out from the note the service left behind (#150).
 *
 * Kept apart from the Glance composable on purpose: everything interesting here is arithmetic and
 * judgement about a possibly-stale record, and none of it needs a launcher to be tested. The
 * composable is the thin part.
 */
sealed interface WidgetView {
    /** No account. The widget must not show the previous user's book. */
    data object SignedOut : WidgetView

    /** Signed in, but this device has not played anything yet. */
    data object NothingPlayed : WidgetView

    data class Playback(
        val chapterTitle: String,
        val fictionTitle: String?,
        /**
         * Whether audio is believed to be playing *now* — not merely what the snapshot recorded.
         * See [StalePlayingThresholdMs].
         */
        val isPlaying: Boolean,
        /** 0..100, or null when the player never reported a duration. */
        val progressPercent: Int?,
        /** "1h 12m left", or null when there is no duration to subtract from. */
        val remainingLabel: String?,
        val coverUrl: String?,
        /**
         * True when the snapshot claimed to be playing but is too old to believe, i.e. the process
         * died mid-chapter. The widget says "last heard" rather than drawing a pause button for
         * audio that stopped hours ago.
         */
        val wentQuiet: Boolean,
        val waitingForAudio: Boolean = false,
    ) : WidgetView {
        val canPause: Boolean get() = isPlaying || waitingForAudio
    }
}

/**
 * How long a snapshot claiming `isPlaying` stays believable.
 *
 * The service rewrites the note on every fifteen-second progress tick while playing, so six missed
 * ticks means nobody has been updating it — the process was reaped, or was killed mid-chapter.
 * Believing it anyway is the specific bug worth designing against: a widget that shows a pause
 * button and a moving progress bar for audio that stopped at 2am is worse than one that shows
 * nothing, because it invites a tap that does the opposite of what it looks like.
 */
const val StalePlayingThresholdMs: Long = 90_000L

/** A launcher redraw can race sign-out or a direct account switch while the service is gone. */
internal fun widgetView(snapshot: NowPlayingSnapshot?, session: SessionState?, now: Long): WidgetView =
    widgetView(
        snapshot = snapshot?.takeIf { session != null && it.ownerKey != null && it.ownerKey in historyAccountKeys(session) },
        signedIn = session?.isLoggedIn == true,
        now = now,
    )

/** The view for an open widget session, which has to follow both the note and the sign-in. */
internal fun widgetViews(
    notes: Flow<NowPlayingSnapshot?>,
    sessions: Flow<SessionState?>,
    now: () -> Long = System::currentTimeMillis,
): Flow<WidgetView> =
    combine(notes, sessions.catch { emit(null) }) { note, session -> widgetView(note, session, now()) }
        .distinctUntilChanged()

/**
 * Turn the stored note into a view.
 *
 * [now] is passed in rather than read, so the staleness rule is testable at the boundary rather
 * than approximately.
 */
fun widgetView(
    snapshot: NowPlayingSnapshot?,
    signedIn: Boolean,
    now: Long,
    staleAfterMs: Long = StalePlayingThresholdMs,
): WidgetView {
    if (!signedIn) return WidgetView.SignedOut
    if (snapshot == null || snapshot.chapterTitle.isBlank()) return WidgetView.NothingPlayed

    val age = (now - snapshot.updatedAt).coerceAtLeast(0L)
    val stillPlaying = snapshot.isPlaying && age <= staleAfterMs
    val position = estimatedPositionMs(snapshot, now, staleAfterMs)
    val duration = snapshot.durationMs.takeIf { it > 0L }

    return WidgetView.Playback(
        chapterTitle = snapshot.chapterTitle,
        fictionTitle = snapshot.fictionTitle?.takeIf { it.isNotBlank() },
        isPlaying = stillPlaying,
        progressPercent = duration?.let {
            ((position.toDouble() / it) * 100).roundToLong().coerceIn(0L, 100L).toInt()
        },
        remainingLabel = duration?.let { remainingLabel(remainingMsAtSpeed(position, it, snapshot.speed)) },
        coverUrl = snapshot.coverUrl?.takeIf { it.isNotBlank() },
        wentQuiet = (snapshot.isPlaying || snapshot.waitingForAudio) && age > staleAfterMs,
        waitingForAudio = snapshot.waitingForAudio && age <= staleAfterMs,
    )
}

/**
 * Where the audio has got to by [now].
 *
 * Only extrapolated while the snapshot is both playing and fresh; a paused player has not moved,
 * and a stale one stopped at an unknown moment, so in both cases the recorded position is the last
 * thing actually known to be true. Scaled by [NowPlayingSnapshot.speed], and never past the end.
 */
fun estimatedPositionMs(
    snapshot: NowPlayingSnapshot,
    now: Long,
    staleAfterMs: Long = StalePlayingThresholdMs,
): Long {
    val elapsed = (now - snapshot.updatedAt).coerceAtLeast(0L)
    val advancing = snapshot.isPlaying && elapsed <= staleAfterMs
    val speed = snapshot.speed.takeIf { it.isFinite() && it > 0f } ?: 1f
    val advanced = if (advancing) {
        snapshot.positionMs + (elapsed * speed).roundToLong()
    } else {
        snapshot.positionMs
    }
    val ceiling = snapshot.durationMs.takeIf { it > 0L } ?: return advanced.coerceAtLeast(0L)
    return advanced.coerceIn(0L, ceiling)
}

/**
 * "1h 12m left" / "4m left" / "under a minute left".
 *
 * Coarse by choice: this is a glance at a home screen, and a second-accurate countdown on something
 * redrawn only when the player changes state would be precise and wrong within a minute.
 */
fun remainingLabel(remainingMs: Long): String {
    if (remainingMs <= 0L) return "finished"
    val totalMinutes = remainingMs / 60_000L
    if (totalMinutes < 1L) return "under a minute left"
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0L && minutes > 0L -> "${hours}h ${minutes}m left"
        hours > 0L -> "${hours}h left"
        else -> "${minutes}m left"
    }
}

/** The two skip buttons' text, e.g. "−15" and "+15". */
data class SkipButtonLabels(
    val back: String,
    val forward: String,
    /** What a screen reader says: "\u221230" is read as "minus 30" or not at all (#493). */
    val backDescription: String = "",
    val forwardDescription: String = "",
)

/**
 * Label the skips with the configured interval rather than a fixed 30 (#335).
 *
 * Seconds, always: "+60" fits a widget button where "+1 minute" does not, and the in-app player's
 * glyphs already teach the number-of-seconds reading. The minus is U+2212, not a hyphen, so it is
 * the same width as the plus and the two buttons line up.
 */
fun skipButtonLabels(skipIntervalMs: Long): SkipButtonLabels {
    val seconds = (skipIntervalMs / 1000).coerceAtLeast(1L)
    return SkipButtonLabels(
        back = "\u2212$seconds",
        forward = "+$seconds",
        backDescription = "Skip back $seconds seconds",
        forwardDescription = "Skip forward $seconds seconds",
    )
}

/**
 * How far the progress bar moves before a playing chapter is worth redrawing (#338).
 *
 * The service writes its note every fifteen seconds, and used to have the launcher redraw on every
 * one — about 1900 redraws, each decoding a cover, over an eight-hour night. A few percent is the
 * smallest step a widget-sized bar visibly shows.
 */
const val ProgressRedrawStepPercent: Int = 5

/** The same for the "12m left" text, which would otherwise ask for a redraw every minute. */
const val RemainingRedrawStepMs: Long = 5 * 60_000L

/**
 * Everything about [snapshot] the launcher can see, at the granularity worth a redraw (#338).
 *
 * The service compares this to the last one it drew and only asks the launcher to redraw when it
 * differs: a new chapter, play/pause, a speed change, or the bar or the remaining time crossing a
 * step. The note itself is still written on every tick — staleness is judged against
 * [NowPlayingSnapshot.updatedAt], so a launcher that redraws on its own still sees a fresh note.
 *
 * Null when there is nothing playing, which the caller should always redraw.
 */
fun widgetRedrawKey(snapshot: NowPlayingSnapshot?): WidgetRedrawKey? {
    if (snapshot == null) return null
    val duration = snapshot.durationMs.takeIf { it > 0L }
    val position = snapshot.positionMs.coerceAtLeast(0L)
    return WidgetRedrawKey(
        mediaId = snapshot.mediaId,
        chapterTitle = snapshot.chapterTitle,
        fictionTitle = snapshot.fictionTitle,
        coverUrl = snapshot.coverUrl,
        isPlaying = snapshot.isPlaying,
        waitingForAudio = snapshot.waitingForAudio,
        speed = snapshot.speed,
        progressStep = duration?.let {
            (position.coerceAtMost(it) * 100 / it).toInt() / ProgressRedrawStepPercent
        },
        remainingStep = duration?.let { remainingMsAtSpeed(position, it, snapshot.speed) / RemainingRedrawStepMs },
    )
}

data class WidgetRedrawKey(
    val mediaId: String,
    val chapterTitle: String,
    val fictionTitle: String?,
    val coverUrl: String?,
    val isPlaying: Boolean,
    val speed: Float,
    val progressStep: Int?,
    val remainingStep: Long?,
    val waitingForAudio: Boolean = false,
)
