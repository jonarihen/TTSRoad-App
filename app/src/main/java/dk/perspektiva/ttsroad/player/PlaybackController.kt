package dk.perspektiva.ttsroad.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Looper
import androidx.annotation.MainThread
import androidx.annotation.VisibleForTesting
import androidx.glance.appwidget.updateAll
import androidx.media3.common.MediaItem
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
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TokenStore
import dk.perspektiva.ttsroad.data.parseServerInstant as parseListeningInstant
import dk.perspektiva.ttsroad.data.sanitizeSpeed
import dk.perspektiva.ttsroad.media.OfflineGapChapterId
import dk.perspektiva.ttsroad.media.PlaybackFeedbackCommand
import dk.perspektiva.ttsroad.media.PlaybackFeedbackMessage
import dk.perspektiva.ttsroad.media.playbackItemBelongsToSession
import dk.perspektiva.ttsroad.media.QueuedFictionEdit
import dk.perspektiva.ttsroad.media.SessionBoundQueue
import dk.perspektiva.ttsroad.media.TtsRoadMediaIds
import dk.perspektiva.ttsroad.media.TtsRoadMediaItems
import dk.perspektiva.ttsroad.media.TtsRoadMediaService
import dk.perspektiva.ttsroad.media.TtsRoadSessionCommands
import dk.perspektiva.ttsroad.media.withOfflineGap
import dk.perspektiva.ttsroad.notificationSessionKey
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.widget.NowPlayingWidget
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
    /** Playback was requested and will begin automatically when the audio is ready. */
    val waitingForAudio: Boolean = false,
    /** A prepared chapter paused in place, distinct from an ended or failed queue. */
    val pausedForResume: Boolean = false,
    /** Wall clock of an explicit local pause or seek. Merely connecting to a queue cannot date it. */
    val pausedPositionAtMs: Long? = null,
    /** Shown and spoken alongside Pause only while [waitingForAudio]. */
    val waitingDescription: String = "Buffering",
) {
    val canPause: Boolean get() = isPlaying || waitingForAudio
    internal val currentMediaId: String? get() = queue.getOrNull(currentIndex)?.mediaId

    /** A later observation on another device wins even when the listener rewound there. */
    internal fun canResumePaused(chapter: ChapterSummary): Boolean {
        if (!pausedForResume || fictionId != chapter.resolvedFictionId ||
            currentMediaId != TtsRoadMediaIds.chapter(chapter.resolvedChapterId)
        ) return false
        // A first pause can beat the service's disk write. The untouched row is all zeroes,
        // just like an explicit reset, but only a real correction has an update clock.
        val playback = chapter.playback
        if (playback != null && !chapter.resolvedIsPlayed && chapter.resolvedPositionSeconds == 0.0 &&
            chapter.resolvedLastListenedAt == null && positionMs > 0L
        ) {
            val pause = pausedPositionAtMs ?: return false
            val reset = parseListeningInstant(playback.clientUpdatedAt) ?: parseListeningInstant(playback.updatedAt)
            return reset == null || Instant.ofEpochMilli(pause) > reset
        }
        val savedAt = parseListeningInstant(chapter.resolvedLastListenedAt) ?: return true
        if (pausedPositionAtMs != null && savedAt <= Instant.ofEpochMilli(pausedPositionAtMs)) return true
        // The service can stamp the very same pause just after the controller. Keep its exact
        // position (including the end of a chapter) instead of applying the replay threshold.
        // The server rounds playback seconds to two decimal places.
        return abs(chapter.resolvedPositionSeconds * 1000 - positionMs) <= 5.0
    }
}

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
        private var seekAtMs: Long? = null

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            readAlongDiscontinuityGeneration++
            if (reason == Player.DISCONTINUITY_REASON_SEEK) seekAtMs = System.currentTimeMillis()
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
            publishState(player, seekAtMs)
            seekAtMs = null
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

    internal suspend fun requestBackupFlush(ticket: String): Boolean {
        val connected = withTimeoutOrNull(10_000) { controllerOrNull() } ?: return false
        val args = Bundle().apply { putString("ticket", ticket) }
        return connected.sendCustomCommand(TtsRoadSessionCommands.backupProgressCommand, args).await().resultCode ==
            SessionResult.RESULT_SUCCESS
    }

    suspend fun play(chapter: ChapterSummary, fiction: FictionSummary? = chapter.fiction) {
        val owner = tokenStore.current()
        if (!owner.isLoggedIn) return
        val item = TtsRoadMediaItems.chapter(chapter, fiction, owner.serverUrl) ?: return
        val controller = controllerOrNull() ?: return
        currentCoroutineContext().ensureActive()
        if (!tokenStore.current().isSameSession(owner)) return
        if (resumeInPlace(controller, chapter)) return
        // Continue is a request to resume. The service may already have a newer position
        // than this Home card. A bookmark or a historical jump still passes an explicit seek.
        queueSnapshot.invalidate()
        controller.setMediaItem(item)
        controller.prepare()
        controller.play()
        publishState(controller)
    }

    /** A replacement queue must use the same local-pause eligibility as a resume in place. */
    private fun MediaController.pausedPositionFor(chapter: ChapterSummary): Long? {
        val current = currentMediaItem ?: return null
        if (!pausedForResume || current.mediaId != TtsRoadMediaIds.chapter(chapter.resolvedChapterId) ||
            chapter.resolvedFictionId <= 0 ||
            current.mediaMetadata.extras?.getInt("fiction_id") != chapter.resolvedFictionId ||
            !_state.value.canResumePaused(chapter)
        ) return null
        return currentPosition.coerceAtLeast(0L)
    }

    /** Keep a longer live queue, but never let a stale offline stop cut off an online Resume. */
    private fun MediaController.coversQueue(items: List<MediaItem>, startIndex: Int): Boolean {
        val first = currentMediaItemIndex - startIndex
        if (first < 0 || first + items.size > mediaItemCount) return false
        if (getMediaItemAt(mediaItemCount - 1).mediaMetadata.extras?.containsKey(OfflineGapChapterId) == true) {
            return false
        }
        return items.indices.all { getMediaItemAt(first + it).mediaId == items[it].mediaId }
    }

    /** Home and Book details have the same Resume contract, even inside the replay threshold. */
    private fun resumeInPlace(
        controller: MediaController,
        chapter: ChapterSummary,
        keepPause: Boolean = controller.pausedPositionFor(chapter) != null,
    ): Boolean {
        val current = controller.currentMediaItem ?: return false
        if (current.mediaId != TtsRoadMediaIds.chapter(chapter.resolvedChapterId)) return false
        if (controller.isPlaying || controller.waitingForAudio) return true
        if (!keepPause) return false
        controller.play()
        publishState(controller)
        return true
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
        val target = built[startIndex].first

        val controller = withTimeoutOrNull(10_000) { controllerOrNull() } ?: return false
        if (!controller.isConnected || !controller.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) ||
            !controller.isCommandAvailable(Player.COMMAND_PREPARE) || !controller.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)
        ) return false
        currentCoroutineContext().ensureActive()
        val live = tokenStore.current()
        if (!live.isLoggedIn || !live.isSameSession(owner)) return false
        val items = built.mapIndexed { index, (_, item) ->
            if (index == built.lastIndex) item.withOfflineGap(offlineGap) else item
        }
        // Reconnecting near the end of a download can leave less time than the service poll
        // interval. Install the newly available successors now, preserving a valid exact pause.
        val pause = if (startPositionMsOverride == null) controller.pausedPositionFor(target) else null
        val keepPause = pause != null && offlineGap == null && controller.coversQueue(items, startIndex)
        if (startPositionMsOverride == null && resumeInPlace(controller, target, keepPause)) return true
        val startPositionMs = startPositionMsOverride ?: pause ?: (target.startPositionSeconds * 1000).roundToLong()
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
        if (controller.isPlaying || controller.waitingForAudio) return pause()
        controller.play()
        publishState(controller)
    }

    fun pause() {
        val controller = controller ?: return
        // A service pause can mean another device took over. Only our own command is a local
        // listening observation here. The service records pauses from other controls on the shelf.
        val observedAt = if (controller.playWhenReady) System.currentTimeMillis() else null
        controller.pause()
        publishState(controller, observedAt)
    }

    /** Test probe: null exactly when no controller is installed. */
    @VisibleForTesting
    internal fun reportedPositionMs(): Long? = controller?.currentPosition?.coerceAtLeast(0L)

    @MainThread
    internal fun captureMoment(owner: SessionState): PlaybackMoment? =
        controller?.takeIf { it.isConnected }?.let { InProcessPlayer.captureMoment(it, owner) }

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
     * wherever the listener was at a chosen moment. The same numeric ID may occur in another
     * library. Leave a previous login's queue untouched and let the caller reload the right one.
     */
    fun seekToMediaId(mediaId: String, positionMs: Long, owner: SessionState): Boolean {
        val controller = controller?.takeIf { it.isConnected } ?: return false
        for (index in 0 until controller.mediaItemCount) {
            val item = controller.getMediaItemAt(index)
            if (item.mediaId == mediaId && playbackItemBelongsToSession(item, owner)) {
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

    /** Act on the actual current book, which may have changed since the confirmation opened. */
    internal fun fictionDeleted(fictionId: Int, owner: SessionState) {
        val active = controller?.takeIf { it.isConnected }
        val command = TtsRoadSessionCommands.fictionDeletedCommand
        val key = notificationSessionKey(owner)
        if (active != null && active.availableSessionCommands.contains(command)) {
            active.sendCustomCommand(command, Bundle().apply {
                putInt("fiction_id", fictionId)
                putString("owner", key)
            })
            return
        }
        // The service may no longer be running. Do not start it to clear a launcher note.
        val extras = active?.currentMediaItem?.mediaMetadata?.extras
        if (extras?.getInt("fiction_id") == fictionId && extras.getString("queue_session_key", key) == key) {
            stop()
        }
        // Reserve the deletion before dispatching it. A later selection may already have
        // published a different book by the time the launcher update reaches disk.
        val store = ServiceLocator.nowPlayingStore(context)
        val generation = store.nextGeneration()
        scope.launch(Dispatchers.IO) {
            store.removeFictionAt(generation, fictionId, historyAccountKeys(owner))
            runCatching { NowPlayingWidget().updateAll(context) }
        }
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
                        controller?.let { publishState(it) }
                    }
                }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    private fun publishState(player: Player, observedAt: Long? = null) {
        val previous = _state.value
        val next = playerUiStateOf(player, queueSnapshot.queueOf(player))
        _state.value = if (next.pausedForResume) {
            val retained = previous.pausedPositionAtMs?.takeIf {
                previous.currentMediaId == next.currentMediaId && previous.fictionId == next.fictionId
            }
            next.copy(pausedPositionAtMs = observedAt ?: retained)
        } else next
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

