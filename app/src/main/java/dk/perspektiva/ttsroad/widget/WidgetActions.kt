package dk.perspektiva.ttsroad.widget

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import dk.perspektiva.ttsroad.media.PlaybackFeedbackMessage
import dk.perspektiva.ttsroad.media.TtsRoadMediaService
import dk.perspektiva.ttsroad.media.TtsRoadSessionCommands
import dk.perspektiva.ttsroad.media.WidgetControllerHint
import dk.perspektiva.ttsroad.media.WidgetPlaybackStartWaitMs
import dk.perspektiva.ttsroad.player.waitingForAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The widget's buttons, issued against the one real playback session (#150).
 *
 * Every action here connects a short-lived [MediaController], sends one command and releases it.
 * That is not a second playback path: it is the same session the notification, the lockscreen and
 * Android Auto drive, so a widget tap and a notification tap are indistinguishable to the player.
 *
 * Binding alone does not *start* the service, so from a cold home screen the play command asks
 * `onPlaybackResumption` to restore the newest continue-listening item, exactly as it does for a
 * media-button press — and the play branch then holds the controller until audio actually starts,
 * so the unbind in the `finally` below cannot destroy the service mid-resumption. Once media3
 * reaches a ready state it foregrounds the service itself.
 *
 * All of it runs on [Dispatchers.Main]. Media3 verifies the application thread on every
 * [MediaController] call — `isPlaying`, `play`, `sendCustomCommand` and `release` alike — and Glance
 * dispatches [ActionCallback.onAction] on a background worker, so doing this anywhere else throws.
 * `player/PlaybackController` connects the same way for the same reason.
 *
 * The controller is released in a `finally`. A leaked one keeps a bound service alive for a widget
 * that has already finished drawing.
 */
private suspend fun dispatchWidgetAction(context: Context, command: suspend (MediaController) -> Unit) {
    // The Glance receiver must finish promptly, including binding and the final redraw.
    withTimeoutOrNull(9_000L) {
        withController(context, command)
        runCatching { NowPlayingWidget().updateAll(context) }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun widgetControllerBuilder(context: Context, token: SessionToken): MediaController.Builder =
    MediaController.Builder(context.applicationContext, token)
        .setConnectionHints(Bundle().apply { putBoolean(WidgetControllerHint, true) })

private suspend fun withController(context: Context, block: suspend (MediaController) -> Unit) {
    withContext(Dispatchers.Main) {
        val token = SessionToken(
            context.applicationContext,
            ComponentName(context.applicationContext, TtsRoadMediaService::class.java),
        )
        val controller = runCatching {
            widgetControllerBuilder(context, token).buildAsync().await()
        }.getOrNull() ?: return@withContext
        try {
            block(controller)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A disconnected session cannot accept commands. Redraw from its last note.
        } finally {
            controller.release()
        }
    }
}

/**
 * Hold the bound controller after a cold play until audio actually starts.
 *
 * A bind does not start the service, and `play()` returns as soon as the resumption request is
 * sent while the network fetch runs on. Releasing immediately would unbind the only client before
 * the service foregrounds itself, destroying it mid-resumption. Once media3 reaches a playing or
 * buffering state it has foregrounded the service, so the `finally` in [withController] is safe.
 * On timeout it degrades to the old behaviour: release and let the widget still show Play.
 *
 * Resumes at most once (#320). Buffering and `isPlaying` usually arrive as two separate events, and
 * a second one can land on the main looper before the resumed coroutine has run; resuming again
 * would throw "Already resumed" inside a Media3 listener. So the first matching event detaches the
 * listener and every callback checks [kotlinx.coroutines.CancellableContinuation.isActive].
 *
 * Declared on [Player] rather than [MediaController] so a test can fire the events itself.
 */
internal suspend fun Player.awaitPlaybackStart(timeoutMs: Long = WidgetPlaybackStartWaitMs) {
    if (isPlaying || playbackState == Player.STATE_BUFFERING) return
    withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { cont ->
            val listener = object : Player.Listener {
                fun started() {
                    removeListener(this)
                    if (cont.isActive) cont.resume(Unit) { _, _, _ -> }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) started()
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_BUFFERING) started()
                }
            }
            addListener(listener)
            cont.invokeOnCancellation { removeListener(listener) }
        }
    }
}

/** Ask the live session, as the widget note may have been drawn before playback was requested. */
internal suspend fun Player.toggleWidgetPlayback() {
    if (isPlaying || waitingForAudio) {
        pause()
    } else {
        play()
        awaitPlaybackStart()
    }
}

class TogglePlayPauseAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        dispatchWidgetAction(context) { it.toggleWidgetPlayback() }
    }
}

/**
 * The same skips the notification offers, sent as the session's own custom commands.
 *
 * Media3 has no built-in transport command for "seek by N inside the current item", which is why
 * [TtsRoadSessionCommands] exists; reusing it here means the widget and the notification cannot
 * drift into meaning different amounts.
 */
private suspend fun sendSkip(context: Context, command: SessionCommand) {
    dispatchWidgetAction(context) { controller ->
        controller.sendCustomCommand(command, Bundle.EMPTY).await()
    }
}

class SkipBackAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        sendSkip(context, TtsRoadSessionCommands.skipBackCommand)
    }
}

class SkipForwardAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        sendSkip(context, TtsRoadSessionCommands.skipForwardCommand)
    }
}

/** Same button the notification has: arms the default, steps up through presets, then turns off (#500). */
class SleepTimerToggleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        // The widget has no persistent notification label. Confirm this exact command's result.
        dispatchWidgetAction(context) { controller ->
            val result = controller.sendCustomCommand(TtsRoadSessionCommands.sleepTimerCommand, Bundle.EMPTY).await()
            result.extras.getString(PlaybackFeedbackMessage)?.let {
                Toast.makeText(context.applicationContext, it, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
