package dk.perspektiva.ttsroad.player

import androidx.annotation.VisibleForTesting
import android.content.ComponentName
import android.content.Context
import android.os.Looper
import android.os.Bundle
import androidx.annotation.MainThread
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.FictionSpeedPreferences
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.PlaybackPreferences
import dk.perspektiva.ttsroad.data.TokenStore
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.media.SessionBoundQueue
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import dk.perspektiva.ttsroad.data.sanitizeSpeed
import dk.perspektiva.ttsroad.media.PlaybackFeedbackCommand
import dk.perspektiva.ttsroad.media.PlaybackFeedbackMessage
import dk.perspektiva.ttsroad.media.QueuedFictionEdit
import dk.perspektiva.ttsroad.media.TtsRoadMediaItems
import dk.perspektiva.ttsroad.media.withOfflineGap
import dk.perspektiva.ttsroad.media.TtsRoadMediaService
import dk.perspektiva.ttsroad.media.TtsRoadSessionCommands
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class QueueItem(
    val mediaId: String,
    val title: String,
)

data class PlayerUiState(
    val title: String = "Nothing playing",
    val fictionTitle: String? = null,
    /**
     * Which book is playing, from the item's `fiction_id` extra, or null when nothing is or the
     * item does not carry one. Read by the speed sheet to know whose override it is editing.
     */
    val fictionId: Int? = null,
    val coverImageUrl: String? = null,
    val isPlaying: Boolean = false,
    val hasMedia: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPercentage: Int = 0,
    val speed: Float = 1f,
    val queue: List<QueueItem> = emptyList(),
    val currentIndex: Int = 0,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    /**
     * Set while the player is stopped on an error. Clears on its own once playback recovers —
     * including when the service's automatic retry succeeds, which is the common case for a tunnel
     * or a Wi-Fi handover.
     */
    val error: String? = null,
    val errorDetails: String? = null,
    /** The next chapter after a deliberate stop at a missing download. */
    val offlineGapChapterId: Int? = null,
)

/**
 * Thin wrapper around a Media3 [MediaController] that connects to [TtsRoadMediaService].
 *
 * The actual player lives in the service, so OS media controls, the foreground notification,
 * audio focus, and Android Auto all share a single playback session. The UI only ever drives
 * the player through this controller — it never owns a player of its own.
 */
class PlaybackController internal constructor(
    private val context: Context,
    private val tokenStore: TokenStore,
    private val preferences: PlaybackPreferences,
    private val fictionSpeeds: FictionSpeedPreferences,
    private val connector: ControllerConnector,
    private val scope: CoroutineScope,
) {
    constructor(
        context: Context,
        tokenStore: TokenStore,
        preferences: PlaybackPreferences,
        fictionSpeeds: FictionSpeedPreferences,
    ) : this(
        context,
        tokenStore,
        preferences,
        fictionSpeeds,
        DefaultControllerConnector(),
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    )

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()
    private val _transientFeedback = MutableStateFlow<String?>(null)
    val transientFeedback: StateFlow<String?> = _transientFeedback.asStateFlow()

    private var controller: MediaController? = null
    private var connecting: Deferred<MediaController?>? = null
    private var connectionGeneration = 0L
    private var readAlongDiscontinuityGeneration = 0L
    private var inFlightFuture: ListenableFuture<MediaController>? = null
    private var tickerJob: Job? = null

    private val queueSnapshot = QueueSnapshot()

    private val listener = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            readAlongDiscontinuityGeneration++
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            readAlongDiscontinuityGeneration++
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            readAlongDiscontinuityGeneration++
        }

        override fun onEvents(player: Player, events: Player.Events) {
            queueSnapshot.onEvents(events)
            updateTicker(player)
            publishState(player)
        }
    }

    /** Eagerly establish the session connection (e.g. right after login). */
    fun connect() {
        scope.launch { controllerOrNull() }
    }

    private suspend fun controllerOrNull(): MediaController? {
        controller?.let { return it }
        val pending = connecting ?: run {
            val generation = ++connectionGeneration
            scope.async {
                val token = SessionToken(
                    context,
                    ComponentName(context, TtsRoadMediaService::class.java),
                )
                val sessionListener = object : MediaController.Listener {
                    override fun onDisconnected(controller: MediaController) {
                        if (generation != connectionGeneration) return
                        connectionGeneration++
                        connecting = null
                        this@PlaybackController.controller?.removeListener(listener)
                        this@PlaybackController.controller = null
                        tickerJob?.cancel()
                        tickerJob = null
                        queueSnapshot.invalidate()
                        _transientFeedback.value = null
                        _state.value = PlayerUiState()
                    }

                    override fun onCustomCommand(
                        controller: MediaController,
                        command: SessionCommand,
                        args: android.os.Bundle,
                    ): ListenableFuture<SessionResult> {
                        if (command.customAction == PlaybackFeedbackCommand) {
                            _transientFeedback.value = args.getString(PlaybackFeedbackMessage)
                        }
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                }
                val future = connector.connect(context, token, sessionListener)
                inFlightFuture = future
                val created = try {
                    future.await()
                } catch (_: Throwable) {
                    if (future.isDone && !future.isCancelled) {
                        runCatching { Futures.getDone(future) }.getOrNull()
                    } else {
                        null
                    }
                } finally {
                    if (inFlightFuture === future) {
                        inFlightFuture = null
                    }
                }
                if (created != null) {
                    if (generation == connectionGeneration && isActive && created.isConnected) {
                        controller = created
                        readAlongDiscontinuityGeneration++
                        created.addListener(listener)
                        updateTicker(created)
                        publishState(created)
                    } else {
                        created.release()
                        return@async null
                    }
                }
                created
            }.also { connecting = it }
        }
        val result = runCatching { pending.await() }.getOrNull()
        if (connecting === pending) {
            connecting = null
        }
        return result
    }

    suspend fun play(chapter: ChapterSummary, fiction: FictionSummary? = chapter.fiction) {
        val owner = tokenStore.current()
        if (!owner.isLoggedIn) return
        val item = TtsRoadMediaItems.chapter(chapter, fiction, owner.serverUrl) ?: return
        val controller = controllerOrNull() ?: return
        currentCoroutineContext().ensureActive()
        if (!tokenStore.current().isSameSession(owner)) return
        // Opening the already playing chapter should not seek back to the last 15-second tick.
        if (controller.isPlaying && controller.currentMediaItem?.mediaId == item.mediaId) return
        // Continue is a request to resume. The service may already have a newer position
        // than this Home card. A bookmark or a historical jump still passes an explicit seek.
        queueSnapshot.invalidate()
        controller.setMediaItem(item)
        controller.prepare()
        controller.play()
        publishState(controller)
    }

    /**
     * Play a whole fiction as a playlist, starting at [startChapterId]. Loading the full chapter
     * list (rather than a single item) is what makes next/previous, auto-advance, and the
     * jump-to-chapter list work — and they're shared with the OS controls and Android Auto.
     */
    suspend fun playQueue(
        chapters: List<ChapterSummary>,
        startChapterId: Int,
        fiction: FictionSummary? = null,
        startPositionMsOverride: Long? = null,
        expectedSession: SessionState? = null,
        offlineGap: ChapterSummary? = null,
    ): Boolean {
        val owner = expectedSession ?: tokenStore.current()
        val current = tokenStore.current()
        if (!current.isLoggedIn || !current.isSameSession(owner)) return false
        val serverUrl = owner.serverUrl
        val built = chapters
            .filter { it.audio != null }
            .mapNotNull { chapter ->
                TtsRoadMediaItems.chapter(chapter, fiction ?: chapter.fiction, serverUrl)
                    ?.let { chapter to it }
            }
        if (built.isEmpty()) return false

        val startIndex = built.indexOfFirst { it.first.resolvedChapterId == startChapterId }
        if (startIndex < 0) return false
        // A "jump back" passes the exact historical position; otherwise resume where the server says.
        val startPositionMs = startPositionMsOverride
            ?: built[startIndex].first.startPositionSeconds
                .takeIf { it > 0.0 }
                ?.let { (it * 1000).roundToLong() }
            ?: 0L

        val controller = withTimeoutOrNull(10_000) { controllerOrNull() } ?: return false
        if (!controller.isConnected || !controller.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) ||
            !controller.isCommandAvailable(Player.COMMAND_PREPARE) || !controller.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)
        ) return false
        currentCoroutineContext().ensureActive()
        val live = tokenStore.current()
        if (!live.isLoggedIn || !live.isSameSession(owner)) return false
        if (startPositionMsOverride == null && controller.isPlaying &&
            controller.currentMediaItem?.mediaId == built[startIndex].second.mediaId
        ) return true
        val items = built.mapIndexed { index, (_, item) ->
            if (index == built.lastIndex) item.withOfflineGap(offlineGap) else item
        }
        val ticket = SessionBoundQueue.issue(owner, items, startIndex, startPositionMs)
        try {
            queueSnapshot.invalidate()
            val args = Bundle().apply { putString("ticket", ticket) }
            val installed = withTimeoutOrNull(10_000) {
                controller.sendCustomCommand(TtsRoadSessionCommands.installQueueCommand, args).await().resultCode ==
                    SessionResult.RESULT_SUCCESS
            } ?: false
            currentCoroutineContext().ensureActive()
            val finished = tokenStore.current()
            if (!finished.isLoggedIn || !finished.isSameSession(owner)) return false
            publishState(controller)
            return installed
        } finally {
            SessionBoundQueue.discard(ticket)
        }
    }

    fun togglePlayPause() {
        val controller = controller ?: return
        if (controller.isPlaying) controller.pause() else controller.play()
        publishState(controller)
    }

    fun pause() {
        val controller = controller ?: return
        controller.pause()
        publishState(controller)
    }

    /** Test probe: null exactly when no controller is installed. */
    @VisibleForTesting
    internal fun reportedPositionMs(): Long? = controller?.currentPosition?.coerceAtLeast(0L)

    @MainThread
    internal fun readAlongSample(): ReadAlongPlaybackSample? {
        check(Looper.myLooper() == Looper.getMainLooper())
        val controller = controller?.takeIf { it.isConnected } ?: return null
        InProcessPlayer.sample()?.let { return it }
        val mediaId = controller.currentMediaItem?.mediaId ?: return null
        return ReadAlongPlaybackSample(
            mediaId = mediaId,
            positionMs = controller.currentPosition.coerceAtLeast(0L),
            isPlaying = controller.isPlaying,
            speed = controller.playbackParameters.speed,
            discontinuityGeneration = readAlongDiscontinuityGeneration,
        )
    }

    fun clearTransientFeedback() {
        _transientFeedback.value = null
    }

    fun seekTo(positionMs: Long) {
        val controller = controller ?: return
        controller.seekTo(positionMs.coerceAtLeast(0L))
        publishState(controller)
    }

    fun skipBy(deltaMs: Long) {
        val controller = controller ?: return
        controller.seekTo(skipTargetMs(controller.currentPosition, controller.duration, deltaMs))
        publishState(controller)
    }

    fun skipToNextChapter() {
        val controller = controller ?: return
        if (canRequestNextChapter(controller)) {
            controller.seekToNextMediaItem()
            publishState(controller)
        }
    }

    fun skipToPreviousChapter() {
        val controller = controller ?: return
        // Media3's seekToPrevious restarts the current chapter if we're more than a few seconds
        // in, otherwise jumps to the previous one — the usual audiobook "previous" behaviour.
        controller.seekToPrevious()
        publishState(controller)
    }

    fun skipToQueueIndex(index: Int) {
        val controller = controller ?: return
        if (index in 0 until controller.mediaItemCount) {
            controller.seekTo(index, 0L)
            publishState(controller)
        }
    }

    /**
     * Seek to a specific chapter (by media id) and position — used by "jump back" to land on
     * wherever the listener was at a chosen moment. Returns true if the chapter is in the current
     * queue; if it isn't (a different fiction is loaded), playback is left untouched.
     */
    fun seekToMediaId(mediaId: String, positionMs: Long): Boolean {
        val controller = controller ?: return false
        for (index in 0 until controller.mediaItemCount) {
            if (controller.getMediaItemAt(index).mediaId == mediaId) {
                controller.seekTo(index, positionMs.coerceAtLeast(0L))
                controller.play()
                publishState(controller)
                return true
            }
        }
        return false
    }

    /**
     * Tell the queue that [fiction] was just edited, so what is playing shows the cover, title and
     * author the server now has (#568).
     *
     * The queue's items were built when playback started and say what was true then. Sent whether
     * or not this book is the one playing: the service knows what is in its queue, and an edit to
     * a book that is not there changes nothing. With no controller there is no queue to correct.
     */
    fun adoptFictionEdit(fiction: FictionSummary) {
        val controller = controller?.takeIf { it.isConnected } ?: return
        if (controller.mediaItemCount == 0) return
        controller.sendCustomCommand(
            TtsRoadSessionCommands.adoptFictionEditCommand,
            QueuedFictionEdit.of(fiction).toBundle(),
        )
    }

    /**
     * Re-prepare after a failure the automatic retries gave up on. Does not call play(): prepare()
     * resumes on its own when playWhenReady was set, so a stream that died while paused stays
     * paused rather than starting up unasked.
     */
    fun retry() {
        val controller = controller ?: return
        controller.prepare()
        publishState(controller)
    }

    /**
     * Set the speed and remember it. The service applies the stored value whenever it creates a
     * player, so this also survives a swipe-away, a process kill and a reboot; setting it on the
     * live controller as well just avoids waiting a tick for the label to catch up.
     */
    fun setSpeed(speed: Float) {
        val sanitized = sanitizeSpeed(speed)
        scope.launch { preferences.setSpeed(sanitized) }
        applySpeedNow(sanitized)
    }

    /**
     * Pin [fictionId] to [speed], leaving the global speed and every other book alone.
     *
     * The service applies this too, from the same store — this only makes the change audible before
     * the store's flow has come back round, which is what stops the sheet from feeling laggy.
     */
    fun setSpeedForFiction(fictionId: Int, speed: Float) {
        val sanitized = sanitizeSpeed(speed)
        scope.launch { fictionSpeeds.setSpeed(fictionId, sanitized) }
        applySpeedNow(sanitized)
    }

    /**
     * Hand [fictionId] back to the global speed.
     *
     * Applies the global speed immediately for the same reason, and takes it from the preference
     * store rather than from the player: the player is currently running at the override, which is
     * precisely the value being discarded.
     */
    fun clearSpeedForFiction(fictionId: Int) {
        scope.launch {
            fictionSpeeds.clearSpeed(fictionId)
            applySpeedNow(sanitizeSpeed(preferences.current().speed))
        }
    }

    private fun applySpeedNow(speed: Float) {
        val controller = controller ?: return
        controller.setPlaybackSpeed(speed)
        publishState(controller)
    }

    /** Stop and clear playback, e.g. on logout. */
    fun stop() {
        val controller = controller ?: return
        tickerJob?.cancel()
        tickerJob = null
        controller.pause()
        controller.clearMediaItems()
        queueSnapshot.invalidate()
        _state.value = PlayerUiState()
    }

    fun release() {
        tickerJob?.cancel()
        tickerJob = null
        connectionGeneration++
        val pendingFuture = inFlightFuture
        inFlightFuture = null
        val pendingJob = connecting
        connecting = null
        pendingJob?.cancel()
        pendingFuture?.let { connector.releaseFuture(it) }
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        queueSnapshot.invalidate()
        _state.value = PlayerUiState()
    }

    private fun updateTicker(player: Player) {
        if (player.isPlaying) {
            if (tickerJob?.isActive != true) {
                tickerJob = scope.launch {
                    while (isActive) {
                        delay(1000)
                        controller?.let(::publishState)
                    }
                }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    private fun publishState(player: Player) {
        _state.value = playerUiStateOf(player, queueSnapshot.queueOf(player))
    }
}

internal interface ControllerConnector {
    fun connect(
        context: Context,
        token: SessionToken,
        listener: MediaController.Listener,
    ): ListenableFuture<MediaController>

    fun releaseFuture(future: java.util.concurrent.Future<MediaController>) {
        MediaController.releaseFuture(future)
    }
}

internal class DefaultControllerConnector : ControllerConnector {
    override fun connect(
        context: Context,
        token: SessionToken,
        listener: MediaController.Listener,
    ): ListenableFuture<MediaController> {
        return MediaController.Builder(context, token)
            .setListener(listener)
            .buildAsync()
    }
}

