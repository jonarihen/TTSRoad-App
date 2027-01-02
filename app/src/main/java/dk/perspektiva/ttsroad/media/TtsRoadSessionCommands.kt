package dk.perspektiva.ttsroad.media

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import dk.perspektiva.ttsroad.R
import dk.perspektiva.ttsroad.data.DefaultSkipIntervalMs
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The transport controls offered to everything outside the app UI: the notification, the lockscreen,
 * and the Android Auto transport row.
 *
 * Media3 has no built-in player command for "seek by N inside the current item" that surfaces as
 * a transport button, and none at all for "bookmark this" or "that word was pronounced wrong", so
 * these are custom session commands handled in [TtsRoadMediaService]'s session callback.
 */
object TtsRoadSessionCommands {
    const val SkipBack = "dk.perspektiva.ttsroad.SKIP_BACK"
    const val SkipForward = "dk.perspektiva.ttsroad.SKIP_FORWARD"
    const val Bookmark = "dk.perspektiva.ttsroad.BOOKMARK"
    const val ReportPronunciation = "dk.perspektiva.ttsroad.REPORT_PRONUNCIATION"
    const val SleepTimer = "dk.perspektiva.ttsroad.SLEEP_TIMER"

    internal val installQueueCommand = SessionCommand("dk.perspektiva.ttsroad.INSTALL_QUEUE", Bundle.EMPTY)
    internal val backupProgressCommand = SessionCommand("dk.perspektiva.ttsroad.BACKUP_PROGRESS", Bundle.EMPTY)
    internal val verifyQueueCommand = SessionCommand("dk.perspektiva.ttsroad.VERIFY_QUEUE", Bundle.EMPTY)

    /**
     * "This book was just edited": its cover, title and author, to be written into the queue's
     * items of it (#568). The arguments are a [QueuedFictionEdit]. The app's own controller only,
     * like the two above — it rewrites what every other controller is shown.
     */
    internal val adoptFictionEditCommand =
        SessionCommand("dk.perspektiva.ttsroad.ADOPT_FICTION_EDIT", Bundle.EMPTY)

    /** App-only notice of a completed server deletion. Never initiates a delete request. */
    internal val fictionDeletedCommand =
        SessionCommand("dk.perspektiva.ttsroad.FICTION_DELETED", Bundle.EMPTY)

    @OptIn(UnstableApi::class)
    internal fun verifyQueue(player: Player, args: Bundle): SessionResult {
        val expected = args.getStringArrayList("media_ids") ?: return SessionResult(SessionError.ERROR_BAD_VALUE)
        val matches = expected.size == player.mediaItemCount && expected.indices.all {
            player.getMediaItemAt(it).mediaId == expected[it]
        } && player.currentMediaItem?.mediaId == args.getString("start_media_id") && player.playWhenReady
        return SessionResult(if (matches) SessionResult.RESULT_SUCCESS else SessionError.ERROR_INVALID_STATE)
    }

    @OptIn(UnstableApi::class)
    internal suspend fun awaitQueue(player: Player, args: Bundle): SessionResult = withTimeoutOrNull(5_000) {
        var result = verifyQueue(player, args)
        while (result.resultCode == SessionError.ERROR_INVALID_STATE) {
            delay(50)
            result = verifyQueue(player, args)
        }
        result
    } ?: SessionResult(SessionError.ERROR_INVALID_STATE)

    val skipBackCommand = SessionCommand(SkipBack, Bundle.EMPTY)
    val skipForwardCommand = SessionCommand(SkipForward, Bundle.EMPTY)
    val bookmarkCommand = SessionCommand(Bookmark, Bundle.EMPTY)
    val reportPronunciationCommand = SessionCommand(ReportPronunciation, Bundle.EMPTY)
    val sleepTimerCommand = SessionCommand(SleepTimer, Bundle.EMPTY)

    /**
     * Buttons for the session's media button preferences. [CommandButton.SLOT_BACK] and
     * [CommandButton.SLOT_FORWARD] are the slots either side of play/pause, which is where this
     * app wants the skips — previous/next chapter fall back to the secondary slots.
     * Each also declares [CommandButton.SLOT_OVERFLOW] so a surface with room for fewer buttons
     * can still reach them.
     *
     * @param skipIntervalMs the configured skip, so the icon and the spoken name say what a press
     *   actually does (#335). The default is what a session built before the preference has been
     *   read gets; the service republishes once it knows.
     * @param bookmarks whether the signed-in server can hold a bookmark. Off by default so a
     *   session built before capability discovery has finished — which is every cold start, and
     *   every start from the car with no UI running — offers nothing it might not be able to honour.
     * @param pronunciationReports whether the server can store a captured mispronunciation. Off by
     *   default for the same reason, and it matters more here: the server gates the write route as
     *   well as the read one, so offering this button before the answer is known would invite a
     *   press that cannot store anything — on the one control whose whole point is being used
     *   without looking at the screen.
     * @param sleepTimerLabel the sleep-timer button's name, which carries its state ("Sleep timer:
     *   30 min"), or null for no button. Each press steps the timer through its presets (#337).
     * @param sleepTimerArmed filled crescent when a timer is running, outlined when not, so the
     *   state shows on surfaces that do not render the button's name (#500).
     */
    @OptIn(UnstableApi::class)
    fun mediaButtonPreferences(
        skipIntervalMs: Long = DefaultSkipIntervalMs,
        bookmarks: Boolean = false,
        pronunciationReports: Boolean = false,
        sleepTimerLabel: String? = null,
        sleepTimerArmed: Boolean = false,
    ): ImmutableList<CommandButton> {
        val buttons = ImmutableList.builder<CommandButton>()
            .add(
                CommandButton.Builder(skipBackIcon(skipIntervalMs))
                    .setSessionCommand(skipBackCommand)
                    .setDisplayName("Back ${skipIntervalWords(skipIntervalMs)}")
                    .setSlots(CommandButton.SLOT_BACK, CommandButton.SLOT_OVERFLOW)
                    .build(),
            )
            .add(
                CommandButton.Builder(skipForwardIcon(skipIntervalMs))
                    .setSessionCommand(skipForwardCommand)
                    .setDisplayName("Forward ${skipIntervalWords(skipIntervalMs)}")
                    .setSlots(CommandButton.SLOT_FORWARD, CommandButton.SLOT_OVERFLOW)
                    .build(),
            )
        // Chapter skip without browsing (#498). The skips own the slots either side of play/pause,
        // so these two are overflow-only: a driver can step over an author's-note chapter from the
        // transport's overflow instead of the browse tree. Player commands, so the player's own
        // queue logic (and its enabled state at either end of the queue) applies.
        buttons.add(
            CommandButton.Builder(CommandButton.ICON_PREVIOUS)
                .setPlayerCommand(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .setDisplayName("Previous chapter")
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build(),
        )
        buttons.add(
            CommandButton.Builder(CommandButton.ICON_NEXT)
                .setPlayerCommand(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .setDisplayName("Next chapter")
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build(),
        )
        if (bookmarks) {
            // Overflow only, and last. The skips are what a driver reaches for constantly
            // and they own the slots either side of play/pause; a bookmark button that displaced one
            // of them would cost more than it adds. Overflow is where the car puts extra actions,
            // which is exactly what this is.
            buttons.add(
                CommandButton.Builder(CommandButton.ICON_BOOKMARK_FILLED)
                    .setSessionCommand(bookmarkCommand)
                    .setDisplayName("Bookmark this moment")
                    .setSlots(CommandButton.SLOT_OVERFLOW)
                    .build(),
            )
        }
        if (pronunciationReports) {
            // Overflow, next to the bookmark, for the same reason and one more: this is pressed far
            // less often than either skip, but it is pressed at a moment nothing else can capture —
            // hearing a name said wrong, forty chapters in, nowhere near a keyboard (#125).
            buttons.add(
                CommandButton.Builder(CommandButton.ICON_FLAG_FILLED)
                    .setSessionCommand(reportPronunciationCommand)
                    .setDisplayName("Report a mispronunciation")
                    .setSlots(CommandButton.SLOT_OVERFLOW)
                    .build(),
            )
        }
        if (sleepTimerLabel != null) {
            // Overflow, last: the sleep timer is set once a night, from bed, with the phone locked —
            // reachable without the app is the whole point, beside play/pause is not (#337).
            // Media3 has no timer icon of its own, hence the custom crescent.
            buttons.add(
                CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setCustomIconResId(sleepTimerIcon(sleepTimerArmed))
                    .setSessionCommand(sleepTimerCommand)
                    .setDisplayName(sleepTimerLabel)
                    .setSlots(CommandButton.SLOT_OVERFLOW)
                    .build(),
            )
        }
        return buttons.build()
    }

    internal fun sleepTimerIcon(armed: Boolean): Int =
        if (armed) R.drawable.ic_sleep_timer else R.drawable.ic_sleep_timer_off

    /**
     * Media3 has numbered glyphs for 5, 10, 15 and 30 seconds only. Any other interval gets the
     * plain, unnumbered skip glyph rather than the nearest number: a "30" on a button that moves
     * 60 seconds is a claim, and the display name is there to carry the actual amount.
     */
    @OptIn(UnstableApi::class)
    internal fun skipBackIcon(skipIntervalMs: Long): Int = when (skipIntervalMs) {
        5_000L -> CommandButton.ICON_SKIP_BACK_5
        10_000L -> CommandButton.ICON_SKIP_BACK_10
        15_000L -> CommandButton.ICON_SKIP_BACK_15
        30_000L -> CommandButton.ICON_SKIP_BACK_30
        else -> CommandButton.ICON_SKIP_BACK
    }

    @OptIn(UnstableApi::class)
    internal fun skipForwardIcon(skipIntervalMs: Long): Int = when (skipIntervalMs) {
        5_000L -> CommandButton.ICON_SKIP_FORWARD_5
        10_000L -> CommandButton.ICON_SKIP_FORWARD_10
        15_000L -> CommandButton.ICON_SKIP_FORWARD_15
        30_000L -> CommandButton.ICON_SKIP_FORWARD_30
        else -> CommandButton.ICON_SKIP_FORWARD
    }

    /** "30 seconds" / "1 minute" — read aloud by the car and by TalkBack, so spelled out. */
    internal fun skipIntervalWords(skipIntervalMs: Long): String {
        val seconds = skipIntervalMs / 1000
        return when {
            seconds == 60L -> "1 minute"
            seconds > 60L && seconds % 60 == 0L -> "${seconds / 60} minutes"
            seconds == 1L -> "1 second"
            else -> "$seconds seconds"
        }
    }
}
