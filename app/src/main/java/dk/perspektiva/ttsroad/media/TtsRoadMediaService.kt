package dk.perspektiva.ttsroad.media

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import android.os.Handler
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.content.IntentCompat
import androidx.glance.appwidget.updateAll
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dk.perspektiva.ttsroad.MainActivity
import dk.perspektiva.ttsroad.notificationSessionKey
import dk.perspektiva.ttsroad.core.AudioAuthSnapshot
import dk.perspektiva.ttsroad.core.audioAuthSnapshot
import dk.perspektiva.ttsroad.core.ServerUrls
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.BookmarkKindAuto
import dk.perspektiva.ttsroad.data.ChapterSkips
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.LibraryResponse
import dk.perspektiva.ttsroad.data.UnsentPosition
import dk.perspektiva.ttsroad.data.forBook
import dk.perspektiva.ttsroad.data.withUnsent
import dk.perspektiva.ttsroad.data.withLocalListening
import dk.perspektiva.ttsroad.data.withLatestPlaybackFrom
import dk.perspektiva.ttsroad.data.withRefreshedContents
import dk.perspektiva.ttsroad.data.withSavedLibrary
import dk.perspektiva.ttsroad.data.withoutFiction
import dk.perspektiva.ttsroad.player.localListeningPositions
import dk.perspektiva.ttsroad.data.ChapterListStore
import dk.perspektiva.ttsroad.data.LibrarySnapshotStore
import dk.perspektiva.ttsroad.data.DefaultHeadsetButtonsSeek
import dk.perspektiva.ttsroad.data.SleepAutoArmOff
import dk.perspektiva.ttsroad.data.sleepAutoArmNight
import dk.perspektiva.ttsroad.data.DefaultSkipIntervalMs
import dk.perspektiva.ttsroad.data.DefaultSleepTimerMinutes
import dk.perspektiva.ttsroad.data.DownloadPreferences
import dk.perspektiva.ttsroad.data.FictionSpeedPreferences
import dk.perspektiva.ttsroad.data.PlaybackPreferences
import dk.perspektiva.ttsroad.data.QueueStatusPlaying
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TokenStore
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.VolumeBoost
import dk.perspektiva.ttsroad.data.effectiveSpeed
import dk.perspektiva.ttsroad.data.libraryMoved
import dk.perspektiva.ttsroad.data.mergeLibraryDelta
import dk.perspektiva.ttsroad.data.isAudioUnderServer
import dk.perspektiva.ttsroad.data.normalizeBaseUrl
import dk.perspektiva.ttsroad.data.sameServerAddress
import dk.perspektiva.ttsroad.data.parseSessionEnd
import dk.perspektiva.ttsroad.player.BreadcrumbPruneIntervalMs
import dk.perspektiva.ttsroad.player.InProcessPlayer
import dk.perspektiva.ttsroad.player.historyAccountKey
import dk.perspektiva.ttsroad.player.historyAccountKeys
import dk.perspektiva.ttsroad.player.ListeningSessionStarts
import dk.perspektiva.ttsroad.player.NetworkReturnWatcher
import dk.perspektiva.ttsroad.player.TransientPlaybackRetry
import dk.perspektiva.ttsroad.player.PendingProgress
import dk.perspektiva.ttsroad.player.waitingForAudio
import dk.perspektiva.ttsroad.player.PendingProgressStore
import dk.perspektiva.ttsroad.player.OwnerProgressFlush
import dk.perspektiva.ttsroad.player.adSkipTarget
import dk.perspektiva.ttsroad.player.PlaybackFailure
import dk.perspektiva.ttsroad.player.PlaybackHistoryStore
import dk.perspektiva.ttsroad.player.OtherDeviceWatch
import dk.perspektiva.ttsroad.player.ProgressFlushResult
import dk.perspektiva.ttsroad.player.ProgressSync
import dk.perspektiva.ttsroad.player.ShakeDetector
import dk.perspektiva.ttsroad.player.vibrateExtended
import dk.perspektiva.ttsroad.player.SleepTimerAction
import dk.perspektiva.ttsroad.player.SleepTimerController
import dk.perspektiva.ttsroad.player.SleepTimerMode
import dk.perspektiva.ttsroad.widget.NowPlayingStore
import dk.perspektiva.ttsroad.widget.NowPlayingWidget
import dk.perspektiva.ttsroad.widget.WidgetRedrawKey
import dk.perspektiva.ttsroad.widget.nowPlayingSnapshotOf
import dk.perspektiva.ttsroad.widget.observedPositionTime
import dk.perspektiva.ttsroad.widget.widgetRedrawKey
import dk.perspektiva.ttsroad.player.ServerBreadcrumbIntervalMs
import dk.perspektiva.ttsroad.player.breadcrumbsToPrune
import dk.perspektiva.ttsroad.player.shouldWriteBreadcrumb
import dk.perspektiva.ttsroad.player.classifyPlaybackError
import dk.perspektiva.ttsroad.player.retryDelayMs
import dk.perspektiva.ttsroad.player.skipTargetMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// Media3 marks much of its session and data-source surface @UnstableApi. The whole class works
// against it, so opt in once here rather than annotating each member and still missing the
// constructor and property references lint reports separately.
const val PlaybackFeedbackCommand = "ttsroad.playback_feedback"
const val PlaybackFeedbackMessage = "message"

// See TtsRoadMediaService.speechLoadControl.
private const val SpeechMinBufferMs = 120_000
private const val SpeechMaxBufferMs = 300_000

// How long an offline resume waits for the download index to load (#327).
internal const val DownloadIndexWaitMs = 2_000L

/** How long a cold-start resume waits on the network before serving the saved library (#483). */
internal const val ResumeDeadlineMs = 12_000L

@OptIn(UnstableApi::class)
class TtsRoadMediaService : MediaLibraryService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var tokenStore: TokenStore
    private lateinit var repository: TtsRoadRepository
    private lateinit var preferences: PlaybackPreferences
    private lateinit var downloadPreferences: DownloadPreferences
    private lateinit var player: ExoPlayer
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private lateinit var session: MediaLibrarySession
    private lateinit var browserCallback: BrowserCallback
    private lateinit var sleepTimer: SleepTimerController
    private lateinit var sleepTimerProgress: SleepTimerProgress
    private lateinit var fictionSpeeds: FictionSpeedPreferences
    private lateinit var nowPlayingStore: NowPlayingStore
    private lateinit var librarySnapshots: LibrarySnapshotStore
    private lateinit var chapterLists: ChapterListStore
    private var playbackSessionGeneration = 0L
    private var playbackSessionActive = false

    /** The book currently playing, or null. Drives the per-fiction speed; see [effectiveSpeed]. */
    private val currentFictionId = MutableStateFlow<Int?>(null)
    private lateinit var pendingProgress: PendingProgressStore
    private lateinit var progressSync: ProgressSync
    private var shakeDetector: ShakeDetector? = null
    private var lastLibrary: LibraryResponse? = null
    private var lastLibraryCursor: String? = null
    private var lastSessionIdentity: Pair<String, String?>? = null
    private var noteOwner: String? = null
    private var searchCacheGeneration = 0L

    // Bumped on every account change, so a library fetch that outlives its session is discarded.
    private var librarySessionGeneration = 0L

    // Automatic recovery after a rotated credential was rejected mid-stream; a dropped stream is
    // [transientRetry]'s. Reset once playback is healthy again, so a later rejection gets a fresh
    // set of attempts rather than giving up immediately.
    private var retryJob: Job? = null

    // A seek can immediately follow a pause. Keep disk writes in observation order, without
    // holding this lock over a network call. Retire each observation once history has it too.
    private val recording = Mutex()
    private lateinit var localRecording: PlaybackRecording
    private val unrecorded = mutableListOf<ProgressObservation>()
    private val otherDeviceWatch = OtherDeviceWatch()
    /** Set when this device paused because another took over: the save that pause triggers is skipped (#526). */
    private var yieldedToOtherDevice = false
    private var retryAttempt = 0

    // Re-prepares after a transient failure, fast and then slowly; see NetworkRecovery.kt (#482).
    private lateinit var transientRetry: TransientPlaybackRetry
    private var networkWatcher: NetworkReturnWatcher? = null

    // The chapter, window size and setting generation the window was last planned around.
    private var lastKeepAheadPlan: Triple<Int, Int, Long>? = null
    private var playbackSkips: ChapterSkips? = null
    private var playbackSkipsLoad: Job? = null
    private var playbackSkipsGeneration = 0L
    private var playbackSkipsEnabled = false
    private var playbackSkipsSupported = false
    private val announcedSkipSegments = mutableSetOf<String>()
    private var announcedNeedsTimings = false

    // Throttles for the server-side jump-back trail; see player/PlaybackBreadcrumbs.kt.
    private var lastBreadcrumbAt: Long? = null
    private var lastBreadcrumbPruneAt: Long? = null

    private val sessionStarts = ListeningSessionStarts()

    // What the launcher was last asked to draw; see widgetRedrawKey (#338).
    private var lastWidgetRedraw: WidgetRedrawKey? = null

    private val sessionAudioAuth = dk.perspektiva.ttsroad.core.SessionAudioAuth()

    // Every assignment comes from a real session (the session collector, a bound queue, recovery),
    // so each one also releases the controllers waiting in [currentAudioAuth].
    private var audioAuth: dk.perspektiva.ttsroad.core.AudioAuthSnapshot
        get() = sessionAudioAuth.current
        set(value) = sessionAudioAuth.publish(value)

    /** [audioAuth] once the persisted session has been read; see [dk.perspektiva.ttsroad.core.SessionAudioAuth]. */
    private suspend fun currentAudioAuth() = sessionAudioAuth.awaitCurrent()
    private var boundQueueSession: dk.perspektiva.ttsroad.data.SessionState? = null
    private var ownerProgressRetry: Job? = null
    private val ownerProgressFlush = OwnerProgressFlush { flushOwnedProgress() }

    /**
     * Flush the current account's backlog, retrying with backoff while its server's capabilities
     * cannot be discovered. Replaces any retry still waiting for an earlier session or trigger.
     */
    private fun flushOwnedProgress() {
        ownerProgressRetry?.cancel()
        ownerProgressRetry = serviceScope.launch { syncSavedProgress() }
    }

    // Only session startup and reconnect reconcile the shelf here. The normal playback
    // ticker updates the visible position in place without fetching Home every 15 seconds.
    private suspend fun syncSavedProgress() {
        val owner = tokenStore.current()
        val result = progressSync.flushUntilCapabilitiesResolve()
        if (result.drained && (result.sent > 0 || result.overriddenByServer.isNotEmpty()) &&
            owner.isLoggedIn && owner.isSameSession(tokenStore.current())
        ) {
            ServiceLocator.libraryCache(applicationContext).refreshAfterProgressSync()
        }
    }

    // onCustomCommand is not suspending, so the skip buttons on the notification, lockscreen
    // and car transport read the preference from here rather than the DataStore.
    @Volatile
    private var skipIntervalMs: Long = DefaultSkipIntervalMs

    // Read by the sleep-timer button on the notification for the same reason (#337).
    @Volatile
    private var sleepTimerDefaultMinutes: Int = DefaultSleepTimerMinutes
    @Volatile
    private var sleepAutoArmFromHour: Int = SleepAutoArmOff

    // Read by onMediaButtonEvent, which is not suspending either (#336).
    @Volatile
    private var headsetButtonsSeek: Boolean = DefaultHeadsetButtonsSeek

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        tokenStore = ServiceLocator.tokenStore(this)
        repository = ServiceLocator.repository(this)
        sleepTimer = ServiceLocator.sleepTimer()
        fictionSpeeds = ServiceLocator.fictionSpeedPreferences(this)
        preferences = ServiceLocator.playbackPreferences(this)
        downloadPreferences = ServiceLocator.downloadPreferences(this)
        pendingProgress = ServiceLocator.pendingProgress(this)
        localRecording = PlaybackRecording(pendingProgress, ServiceLocator.playedMarks)
        progressSync = ServiceLocator.progressSync(this)
        nowPlayingStore = ServiceLocator.nowPlayingStore(this)
        librarySnapshots = LibrarySnapshotStore(this)
        chapterLists = ChapterListStore(this)
        // When the app's own discovery for the signed-in server succeeds (after a sign-in, or once
        // the network is back), a backlog that waited on it can go out without waiting for playback.
        serviceScope.launch {
            repository.currentCapabilitiesResolved.collect { resolved -> if (resolved) flushOwnedProgress() }
        }
        serviceScope.launch {
            tokenStore.session.collectLatest { state ->
                playbackSessionGeneration++
                playbackSessionActive = state.isLoggedIn
                // Anything recorded while this account was offline, or while another account was
                // signed in over it, is still waiting and only this account may send it. This also
                // covers service start, so a reconnect settles the backlog rather than deepening it.
                ownerProgressFlush.onSession(state)
                val queueOwner = boundQueueSession
                if (queueOwner != null && (!queueOwner.isSameSession(state) || !state.isLoggedIn)) {
                    boundQueueSession = null
                    if (::player.isInitialized) stopSignedOutPlayback(player)
                }
                val previousAuth = audioAuth
                val newOwner = historyAccountKey(state)
                if (newOwner != noteOwner) {
                    lastBreadcrumbAt = null
                    lastBreadcrumbPruneAt = null
                }
                noteOwner = newOwner
                // Account state and the snapshot are separate files. Remove the latter explicitly
                // on sign-out so a later process can never show the previous account's book, even
                // for the instant before its DataStore read finishes.
                val sessionIdentity = if (state.isLoggedIn) {
                    state.serverUrl to state.username
                } else {
                    null
                }
                if (sessionIdentity != lastSessionIdentity) {
                    if (state.isLoggedIn) serviceScope.launch { repository.ensureCurrentCapabilities() }
                    if (::transientRetry.isInitialized) transientRetry.reset()
                    lastSessionIdentity = sessionIdentity
                    librarySessionGeneration++
                    // A different account's widget is a different picture, whatever its key says.
                    lastWidgetRedraw = null
                    // The car searches and browses off this memo. Never serve one account's
                    // library — or its spoken-search results — to another, or to nobody.
                    val previousFictionIds = lastLibrary?.fictions?.map { it.id }.orEmpty()
                    lastLibrary = null
                    lastLibraryCursor = null
                    searchCacheGeneration++
                    if (::session.isInitialized) {
                        notifyBrowseTreeChanged(session, previousFictionIds)
                        browserCallback.retractSearches(session)
                    }
                }
                // Publishing releases car requests on the immediate Main dispatcher. Finish
                // the identity change first, so even the first request sees the right library.
                audioAuth = state.audioAuthSnapshot()
                if (::player.isInitialized) discardCrossServerPlayback(player, previousAuth, audioAuth)
                if (!state.isLoggedIn) {
                    if (::player.isInitialized) stopSignedOutPlayback(player)
                    // Ordered against the publishes: a tick captured just before the sign-out must
                    // not put the previous account's book back on the home screen.
                    val generation = nowPlayingStore.nextGeneration()
                    lastWidgetRedraw = null
                    withContext(Dispatchers.IO) { nowPlayingStore.clearAt(generation) }
                    runCatching { NowPlayingWidget().updateAll(this@TtsRoadMediaService) }
                }
            }
        }
        player = createPlayer()
        transientRetry = TransientPlaybackRetry(player, serviceScope) { playbackSessionActive }
        player.addListener(transientRetry)
        InProcessPlayer.attach(player)
        startAudioTuning()
        // Speed lives in the service, not the UI: the player is recreated on a swipe-away, a
        // process kill, or a reboot, and the car can start playback with no UI running at all.
        // Applying it here is what makes it survive all three.
        //
        // Three sources, because a book may have a pace of its own: the global speed, the override
        // map, and which book is playing. Combining them here rather than resolving the speed when
        // it is chosen is what makes moving to a different book — by auto-advance, from the car, or
        // from a notification — change the pace without anything having to ask.
        serviceScope.launch {
            combine(
                preferences.prefs.map { it.speed },
                fictionSpeeds.overrides,
                currentFictionId,
            ) { global, overrides, fictionId -> effectiveSpeed(global, overrides, fictionId) }
                .distinctUntilChanged()
                .collect { player.setPlaybackSpeed(it) }
        }
        serviceScope.launch {
            preferences.prefs
                .map { it.skipIntervalMs }
                .distinctUntilChanged()
                .collect { skipIntervalMs = it }
        }
        serviceScope.launch {
            preferences.prefs
                .map { it.sleepAutoArmFromHour }
                .distinctUntilChanged()
                .collect { sleepAutoArmFromHour = it }
        }
        serviceScope.launch {
            preferences.prefs
                .map { it.sleepTimerDefaultMinutes }
                .distinctUntilChanged()
                .collect { sleepTimerDefaultMinutes = it }
        }
        serviceScope.launch {
            preferences.prefs
                .map { it.headsetButtonsSeek }
                .distinctUntilChanged()
                .collect { headsetButtonsSeek = it }
        }
        sleepTimerProgress = SleepTimerProgress(player, sleepTimer)
        player.addListener(sleepTimerProgress)
        player.addListener(
            departingChapterProgressListener(player, serviceScope) { item, position, duration, completed, flushHistory ->
                saveProgressFor(item, position, duration, queueEnded = completed, flushHistory = flushHistory)
            },
        )
        player.addListener(idleHistoryFlushListener(ServiceLocator.playbackHistory(this), serviceScope))
        player.addListener(
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    player.offlineStopMessage()?.let { message ->
                        session.sendError(SessionError(SessionError.ERROR_IO, message))
                    }
                    if (playbackState != Player.STATE_ENDED) {
                        // READY is when duration first becomes trustworthy; BUFFERING also matters
                        // after restoring a queue before isPlaying has changed.
                        serviceScope.launch { publishNowPlaying(forcePlaying = null) }
                    }
                    // Playing again means whatever broke has healed, so the next failure starts
                    // its backoff from the top rather than inheriting an exhausted counter.
                    if (playbackState == Player.STATE_READY) {
                        retryAttempt = 0
                        retryJob?.cancel()
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!isPlaying) {
                        if (yieldedToOtherDevice) {
                            // This pause acknowledges a newer remote position. It is not a new local one.
                            yieldedToOtherDevice = false
                            serviceScope.launch { publishNowPlaying(forcePlaying = false) }
                        } else {
                            serviceScope.launch { saveCurrentProgress(queueEnded = false, flushHistory = true) }
                        }
                    } else {
                        otherDeviceWatch.reset()
                        yieldedToOtherDevice = false
                        autoArmSleepTimer()
                        // Anchor local elapsed time at the start of actual playback. A pause,
                        // buffering or a new process must never add time between two ticks.
                        val startsSession = sessionStarts.onPlaying()
                        player.currentMediaItem?.let { item ->
                            val position = player.currentPosition
                            val observedAt = System.currentTimeMillis()
                            serviceScope.launch {
                                recording.withLock {
                                    if (ownsProgress(item, tokenStore.current())) {
                                        recordHistory(item, position, observedAt, playing = true, startsSession = startsSession)
                                    }
                                }
                            }
                        }
                        // Do not wait for the first 15-second progress tick to turn Play into Pause.
                        serviceScope.launch { publishNowPlaying(forcePlaying = true) }
                    }
                }

                /**
                 * Which book is playing, for the per-fiction speed above.
                 *
                 * Fires for a queue being set and for auto-advance alike, so moving from one book
                 * to another applies the new book's pace without the UI being involved — which is
                 * the case that matters, since the car and the notification can both do it.
                 */
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    currentFictionId.value = mediaItem?.mediaMetadata?.extras
                        ?.getInt("fiction_id")
                        ?.takeIf { it > 0 }
                    // A chapter title and cover should change as soon as auto-advance does. When a
                    // queue is cleared, publishNowPlaying preserves the last item and marks it
                    // stopped, which is the widget's "last heard" state.
                    loadPlaybackSkips(mediaItem)
                    serviceScope.launch {
                        publishNowPlaying(forcePlaying = if (mediaItem == null) false else null)
                    }
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    // Widget skips and seeks should move the progress display immediately.
                    serviceScope.launch { publishNowPlaying(forcePlaying = null) }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    sessionStarts.onPlayWhenReadyChanged(playWhenReady)
                    // A cancelled pending start changes neither isPlaying nor the playback state.
                    serviceScope.launch { publishNowPlaying(forcePlaying = null) }
                }

                override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                    // Extrapolation uses speed, so changing it invalidates the stored baseline.
                    serviceScope.launch { publishNowPlaying(forcePlaying = null) }
                }

                override fun onPlayerError(error: PlaybackException) {
                    handlePlayerError(error)
                }
            },
        )
        val growingQueue = GrowingPlaybackQueue(
            player = player,
            scope = serviceScope,
            sessionKey = { playbackSessionGeneration.takeIf { playbackSessionActive } },
            load = { fictionId ->
                val account = audioAuth.account
                val response = repository.chapters(fictionId = fictionId, playableOnly = true)
                val url = serverUrl()
                response.chapters.mapNotNull { TtsRoadMediaItems.chapter(it, response.fiction, url) }
                    .map { withAudioAccount(it, account) }
            },
            advance = advance@{ canAdvance ->
                val origin = audioAuth
                val account = origin.account
                val owner = tokenStore.current()
                if (!owner.isLoggedIn || owner.audioAuthSnapshot() != origin) return@advance null
                // A short book can finish before the first discovery after a car-only start.
                withTimeoutOrNull(ResumeDeadlineMs) { repository.ensureCurrentCapabilities() }
                if (audioAuth != origin || !canAdvance()) return@advance null
                val response = repository.advanceQueue(owner)
                when (response?.status) {
                    null, "empty" -> null
                    QueueStatusPlaying -> {
                        val item = requireNotNull(response.item)
                        require(item.chapterId > 0 && item.fictionId > 0)
                        withAudioAccount(requireNotNull(TtsRoadMediaItems.queueItem(item, serverUrl())), account)
                    }
                    else -> error("Unexpected queue advance response")
                }
            },
            onAdvanceFailed = {
                val message = "Couldn’t start the next chapter. Check Up Next before playing another."
                publishPlaybackFeedback(message)
                session.sendError(SessionError(SessionError.ERROR_IO, message))
            },
            allowContinuation = {
                tickSleepTimer()
                sleepTimer.state.value.mode != SleepTimerMode.EndOfChapter && player.playWhenReady
            },
            saveEndedProgress = { item, position, duration ->
                saveProgressFor(item, position, duration, queueEnded = true)
            },
        )
        growingQueue.start()
        networkWatcher = NetworkReturnWatcher(
            connectivity = getSystemService(ConnectivityManager::class.java),
            mainHandler = Handler(mainLooper),
            onNetworkReturned = {
                transientRetry.onNetworkReturned()
                serviceScope.launch {
                    repository.recoverDiscovery()
                    if (repository.currentCapabilitiesResolved.value && repository.currentSession().isLoggedIn) {
                        if (::session.isInitialized) {
                            notifyBrowseTreeChanged(session, lastLibrary?.fictions?.map { it.id }.orEmpty())
                        }
                        ServiceLocator.libraryCache(applicationContext).refreshAfterReconnect()
                        // Next is available again, but an offline stop remains paused.
                        if (player.offlineStopMessage() != null) growingQueue.refresh()
                        // The network can return with discovery already resolved. In that case
                        // its StateFlow won't emit again to flush a pause recorded offline.
                        syncSavedProgress()
                    }
                }
            },
        ).also { it.start() }
        startProgressTicker()
        startPlaybackSkipTicker()
        startSleepTimer()
        browserCallback = BrowserCallback(this)
        session = MediaLibrarySession.Builder(this, SessionPlaybackErrors(growingQueue.sessionPlayer), browserCallback)
            .setSessionActivity(playerActivityIntent())
            .setMediaButtonPreferences(
                TtsRoadSessionCommands.mediaButtonPreferences(
                    skipIntervalMs = skipIntervalMs,
                    sleepTimerLabel = SleepTimerController.buttonLabel(sleepTimer.state.value),
                    sleepTimerArmed = sleepTimer.state.value.isArmed,
                ),
            )
            .build()
        serviceScope.launch {
            repository.currentCapabilities.map { it.queue }.distinctUntilChanged().collect {
                session.notifyChildrenChanged(TtsRoadMediaIds.Root, Int.MAX_VALUE, null)
            }
        }
        // The overflow buttons depend on what the server can hold, and that is not known when the
        // session is built — discovery is asynchronous, and a start from the car runs with no UI to
        // have done it. Republishing the buttons when the answer arrives is what makes each one
        // appear on a server that supports it and stay absent on one that does not.
        // The sleep-timer button's name carries the timer's state, so it is republished as that
        // changes too — at most once a minute, since the label counts whole minutes.
        serviceScope.launch {
            // The skip interval rides along for the same reason: the labels and icons have to say
            // what a press does, and the preference can change while the session is up (#335).
            combine(
                repository.currentCapabilities.map { it.bookmarks to it.pronunciationReports },
                sleepTimer.state.map { SleepTimerController.buttonLabel(it) to it.isArmed },
                preferences.prefs.map { it.skipIntervalMs },
            ) { capabilities, sleep, skipInterval -> Triple(capabilities, sleep, skipInterval) }
                .distinctUntilChanged()
                .collect { (capabilities, sleep, skipInterval) ->
                    session.setMediaButtonPreferences(
                        TtsRoadSessionCommands.mediaButtonPreferences(
                            skipIntervalMs = skipInterval,
                            bookmarks = capabilities.first,
                            pronunciationReports = capabilities.second,
                            sleepTimerLabel = sleep.first,
                            sleepTimerArmed = sleep.second,
                        ),
                    )
                }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        networkWatcher?.stop()
        transientRetry.reset()
        serviceScope.cancel()
        runBlocking {
            localRecording.finish(
                player, unrecorded, tokenStore, preferences,
                boundQueueSession?.let(::historyAccountKey) ?: noteOwner,
                ServiceLocator.playbackHistory(this@TtsRoadMediaService),
                sleepTimerProgress::deferPlayedMark,
            ) { observation, entry ->
                applyRecordedProgress(observation, entry, paused = false)
                recordHistory(
                    observation.item, observation.position, entry.pending.recordedAtMillis, observation.playing,
                    newlyPlayed = entry.newlyPlayed,
                )
            }
        }
        shakeDetector?.stop()
        sleepTimer.cancel()
        // Release the effect before the player: it is attached to the player's audio session, and
        // leaking an AudioEffect holds a global slot other apps then cannot use.
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        session.release()
        InProcessPlayer.detach(player)
        player.release()
        super.onDestroy()
    }

    // Content intent for the media notification and the car's "open app" affordance. Without it the
    // notification body is not clickable at all.
    private fun playerActivityIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        MainActivity.playerIntent(this),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createPlayer(): ExoPlayer {
        // The Authorization header is resolved per-request from the latest session token, so the
        // player keeps working across logout/login without being recreated.
        val resolvingFactory = ResolvingDataSource.Factory(
            DefaultHttpDataSource.Factory(),
            object : ResolvingDataSource.Resolver {
                override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                    val snapshot = audioAuth
                    return snapshot.resolve(dataSpec)
                }
            },
        )
        // Read through the offline cache before the network. A downloaded chapter then plays with
        // the server unreachable, and a streamed one is not re-fetched when it is replayed — with no
        // other change to how playback works, because the auth injection above still runs for every
        // byte the cache does not already have.
        val cachingFactory = ServiceLocator.offlineDownloads(this).readThroughFactory(resolvingFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(cachingFactory)
        return ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(speechLoadControl())
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            // Streaming with the screen off is the normal case — in bed, or in a pocket — and
            // without a Wi-Fi lock the radio drops into power save and the buffer runs dry (#338).
            // NETWORK holds a partial wake lock and a Wi-Fi lock only while playing or buffering.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    }

    /**
     * Buffer further ahead than ExoPlayer's 50s default (#326).
     *
     * Speech is a few megabytes an hour, so five minutes of it is cheap, and every minute held is a
     * minute of tunnel or dead zone the listener never hears. The byte cap ExoPlayer derives for
     * audio still applies, so an unusually high-bitrate file cannot run away with memory.
     */
    private fun speechLoadControl(): DefaultLoadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            /* minBufferMs = */ SpeechMinBufferMs,
            /* maxBufferMs = */ SpeechMaxBufferMs,
            /* bufferForPlaybackMs = */ DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
            /* bufferForPlaybackAfterRebufferMs = */ DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
        )
        .build()

    /**
     * Apply the two TTS-specific audio settings, and keep applying them as they change.
     *
     * The player is recreated on a swipe-away, a process kill and a reboot, so this has to live in
     * the service rather than the UI — the car can start playback with no UI running at all.
     *
     * The audio session id is generated here and set on the player rather than read back from it.
     * That way the id is fixed for the life of the service, so [LoudnessEnhancer] is attached once
     * and never has to be torn down and rebuilt when the player switches output.
     *
     * Opted in because setSkipSilenceEnabled and setAudioSessionId are still marked unstable in
     * media3 1.10.0.
     */
    @OptIn(UnstableApi::class)
    private fun startAudioTuning() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val sessionId = audioManager?.generateAudioSessionId()
            ?.takeIf { it != AudioManager.ERROR }
        if (sessionId != null) {
            player.audioSessionId = sessionId
            // Effect creation is genuinely device-dependent — some devices have no spare effect
            // slots, and some ROMs refuse outright. A missing enhancer must not stop playback.
            loudnessEnhancer = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
        }

        serviceScope.launch {
            preferences.prefs
                .map { it.skipSilence }
                .distinctUntilChanged()
                .collect { player.skipSilenceEnabled = it }
        }

        serviceScope.launch {
            preferences.prefs
                .map { it.volumeBoost }
                .distinctUntilChanged()
                .collect(::applyVolumeBoost)
        }
    }

    private fun applyVolumeBoost(boost: VolumeBoost) {
        val enhancer = loudnessEnhancer ?: return
        runCatching {
            enhancer.setTargetGain(boost.gainMillibels)
            enhancer.enabled = boost != VolumeBoost.Off
        }
    }

    /**
     * Decide what a playback failure means and act on it.
     *
     * This has to live in the service: a [PlaybackException] relayed to a controller across the
     * binder keeps its `errorCode` but loses its cause, so the HTTP status — the thing that tells a
     * revoked token apart from a server hiccup — is only readable here.
     *
     * Opted in because HttpDataSource is still marked unstable in media3 1.10.0.
     */
    @OptIn(UnstableApi::class)
    private fun handlePlayerError(error: PlaybackException) {
        val httpFailure = generateSequence(error.cause) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()

        val failure = classifyPlaybackError(error.errorCode, httpFailure?.responseCode)
        transientRetry.onFailure(error, failure)
        when (failure) {
            PlaybackFailure.Unauthorized -> {
                // Same conclusion as a 401 on an API call: the stored token cannot be used again,
                // so drop it and let the session observer fall back to the login screen. Retrying
                // would just burn battery against a server that will keep saying no.
                retryJob?.cancel()
                retryAttempt = 0
                // Bearer-authenticated /audio/... requests carry the same structured 401 body as
                // the JSON API, so go through the repository rather than clearing the token here:
                // that is what carries the reason to the login screen instead of dropping the user
                // there with no explanation.
                serviceScope.launch {
                    handleAudioRejection(repository, httpFailure, tokenStore::current) { rejected, current ->
                        if (player.playerError !== error) return@handleAudioRejection
                        if (!sameAudioAccount(rejected, current)) {
                            recoverAudioPlaybackIfCurrent(player, error, rejected, current, tokenStore::current) {
                                audioAuth = it
                            }
                        } else {
                            scheduleRetry {
                                recoverAudioPlaybackIfCurrent(player, error, rejected, current, tokenStore::current) {
                                    audioAuth = it
                                }
                            }
                        }
                    }
                }
            }

            // Stream recovery owns these. The backoff here is only for a rotated credential.
            is PlaybackFailure.Transient, is PlaybackFailure.Permanent -> {
                retryJob?.cancel()
                retryAttempt = 0
            }
        }
    }

    /**
     * Run [recover] after the fast backoff, for a rejected credential that a rotation may already
     * have replaced. Transient stream failures go through [transientRetry] instead.
     */
    private fun scheduleRetry(recover: suspend () -> Unit) {
        val delayMs = retryDelayMs(retryAttempt + 1) ?: return
        retryAttempt++
        retryJob?.cancel()
        retryJob = serviceScope.launch {
            delay(delayMs)
            recover()
        }
    }

    private fun startProgressTicker() {
        serviceScope.launch {
            while (isActive) {
                delay(15_000)
                if (player.isPlaying) saveCurrentProgress(queueEnded = false)
                else if (player.waitingForAudio) {
                    // A long recovery still needs a live Pause action, without saving progress.
                    publishNowPlaying(forcePlaying = false)
                }
            }
        }
    }

    private fun loadPlaybackSkips(mediaItem: MediaItem?) {
        val generation = ++playbackSkipsGeneration
        playbackSkipsLoad?.cancel()
        playbackSkips = null
        announcedSkipSegments.clear()
        announcedNeedsTimings = false
        if (!playbackSkipsEnabled || !playbackSkipsSupported) return
        val chapterId = mediaItem?.mediaMetadata?.extras?.getInt("chapter_id")?.takeIf { it > 0 }
            ?: return
        playbackSkipsLoad = serviceScope.launch {
            val loaded = repository.playbackSkips(chapterId)
            val currentChapterId = player.currentMediaItem?.mediaMetadata?.extras
                ?.getInt("chapter_id")
                ?.takeIf { it > 0 }
            if (generation == playbackSkipsGeneration && currentChapterId == chapterId) {
                playbackSkips = loaded
                if (loaded.needsTimings && !announcedNeedsTimings) {
                    announcedNeedsTimings = true
                    publishPlaybackFeedback(
                        "This chapter has a matching skip rule, but no timings. " +
                            "Timings can be rebuilt in the web app or on the server.",
                    )
                }
            }
        }
    }

    private fun startPlaybackSkipTicker() {
        serviceScope.launch {
            combine(
                preferences.prefs.map { it.skipAdSegments },
                repository.currentCapabilities.map { it.playbackSkips },
            ) { enabled, supported -> enabled to supported }
                .distinctUntilChanged()
                .collect { (enabled, supported) ->
                    val wasActive = playbackSkipsEnabled && playbackSkipsSupported
                    playbackSkipsEnabled = enabled
                    playbackSkipsSupported = supported
                    val active = enabled && supported
                    if (active && !wasActive) loadPlaybackSkips(player.currentMediaItem)
                    if (!active) loadPlaybackSkips(null)
                }
        }
        serviceScope.launch {
            playerPlayingFlow()
                .distinctUntilChanged()
                .collectLatest { playing ->
                    if (!playing) return@collectLatest
                    while (isActive) {
                        if (playbackSkipsEnabled && playbackSkipsSupported) {
                            val skips = playbackSkips
                            if (skips != null) {
                                adSkipTarget(skips, player.currentPosition, player.duration)?.let { target ->
                                    player.seekTo(target.targetMs)
                                    val key = "${target.segment.startMs}:${target.segment.endMs}"
                                    if (announcedSkipSegments.add(key)) {
                                        publishPlaybackFeedback(
                                            "Skipped ${dk.perspektiva.ttsroad.player.formatAdSkipLength(target.segment.durationMs)} " +
                                                "of advert or author's note.",
                                        )
                                    }
                                }
                            }
                        }
                        delay(500)
                    }
                }
        }
    }

    private fun publishPlaybackFeedback(message: String) {
        if (!::session.isInitialized) return
        session.broadcastCustomCommand(
            SessionCommand(PlaybackFeedbackCommand, Bundle.EMPTY),
            Bundle().apply { putString(PlaybackFeedbackMessage, message) },
        )
    }

    private fun playerPlayingFlow() = kotlinx.coroutines.flow.callbackFlow {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                trySend(isPlaying)
            }
        }
        trySend(player.isPlaying)
        player.addListener(listener)
        awaitClose { player.removeListener(listener) }
    }

    /**
     * Drive the sleep timer from the service, so it keeps counting down with the app backgrounded
     * and the screen off. The controller owns the decisions; this only applies them to the player.
     *
     * Opted in because pauseAtEndOfMediaItems is still marked unstable in media3 1.10.0.
     */
    @OptIn(UnstableApi::class)
    private fun startSleepTimer() {
        // The next tick picks the extension up and lifts the volume back out of the fade.
        shakeDetector = ShakeDetector(this) {
            sleepTimer.extend(SleepTimerController.ExtendMs)
            // The only other cue is the volume returning, which is easy to miss half asleep (#500).
            vibrateExtended(this)
        }

        // Tick only while a timer is actually armed. The fade needs a half-second tick to be
        // smooth, but this app's whole job is playing all night, and waking twice a second for a
        // timer nobody set would cost far more than the fade is worth.
        serviceScope.launch {
            sleepTimer.state
                .map { it.isArmed }
                .distinctUntilChanged()
                .collectLatest { armed ->
                    if (!armed) {
                        // One tick on disarm, so a cancel (or an expiry) mid-fade lifts the volume
                        // back to full instead of leaving the player permanently ducked.
                        tickSleepTimer()
                        return@collectLatest
                    }
                    while (isActive) {
                        tickSleepTimer()
                        delay(SLEEP_TIMER_TICK_MS)
                    }
                }
        }

        // "End of chapter" leans on the player to stop at the boundary rather than auto-advancing.
        serviceScope.launch {
            sleepTimer.state
                .map { it.mode == SleepTimerMode.EndOfChapter }
                .distinctUntilChanged()
                .collect { player.pauseAtEndOfMediaItems = it }
        }

        // Listen for the shake only while the audio is fading — the rest of the night it is off.
        serviceScope.launch {
            sleepTimer.state
                .map { it.isFading }
                .distinctUntilChanged()
                .collect { fading -> if (fading) shakeDetector?.start() else shakeDetector?.stop() }
        }
    }

    /**
     * Arm the default timer when playback starts inside the listener's night window (#503), once a
     * night: cancelling it and carrying on is a decision this must not undo at the next resume.
     */
    private fun autoArmSleepTimer() {
        if (sleepTimer.state.value.isArmed) return
        val zone = java.util.TimeZone.getDefault()
        val now = System.currentTimeMillis()
        val night = sleepAutoArmNight(now + zone.getOffset(now), sleepAutoArmFromHour) ?: return
        serviceScope.launch {
            // Persisted: a reaped service must not re-arm a timer the listener cancelled tonight.
            if (preferences.current().sleepAutoArmedNight == night) return@launch
            preferences.setSleepAutoArmedNight(night)
            if (!sleepTimer.state.value.isArmed) sleepTimer.cyclePreset(sleepTimerDefaultMinutes)
        }
    }

    private fun tickSleepTimer() {
        applySleepTimerAction(
            sleepTimer.tick(
                nowMs = android.os.SystemClock.elapsedRealtime(),
                isPlaying = player.isPlaying,
                chapterRemainingMs = chapterRemainingMs(),
                waitingForAudio = player.waitingForAudio,
            ),
        )
    }

    private fun applySleepTimerAction(action: SleepTimerAction) {
        when (action) {
            SleepTimerAction.None -> Unit
            is SleepTimerAction.SetVolume -> player.volume = action.volume
            SleepTimerAction.Expire -> {
                sleepTimerProgress.expired()
                player.pause()
                // Restore after pausing, so the next play doesn't start silent.
                player.volume = 1f
            }
        }
    }

    /**
     * Mark the current moment, for the bookmark button on the notification, the lockscreen and the
     * Android Auto transport.
     *
     * Hearing a line worth keeping while driving is exactly the moment neither the web's bookmarks
     * page nor an in-app list can serve, and this is the whole point of the feature on a phone: one
     * press, no unlocking, no leaving the current screen, playback untouched.
     *
     * The moment is read here and synchronously — before anything suspends — because that is what
     * makes the mark land where the press did rather than wherever the network round trip finished.
     */
    @OptIn(UnstableApi::class)
    private fun bookmarkCurrentMoment(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<SessionResult> {
        val item = player.currentMediaItem
        val target = bookmarkTargetFor(
            chapterId = item?.mediaMetadata?.extras?.getInt("chapter_id"),
            positionMs = player.currentPosition,
        ) ?: return Futures.immediateFuture(
            bookmarkResult(session, controller, BookmarkOutcome.NothingPlaying),
        )

        return serviceScope.future {
            val outcome = runCatching {
                val owner = tokenStore.current()
                check(playbackItemBelongsToSession(item, owner)) { "Playback belongs to a different sign-in" }
                repository.createBookmark(
                    chapterId = target.chapterId,
                    positionSeconds = target.positionSeconds,
                    owner = owner,
                )
            }.fold(
                // Null is not a failure to report as one: it is this server having no bookmarks
                // capability, which is a different thing to say than "could not save".
                onSuccess = { if (it == null) BookmarkOutcome.Unsupported else BookmarkOutcome.Written },
                onFailure = { BookmarkOutcome.Failed },
            )
            bookmarkResult(session, controller, outcome)
        }
    }

    /**
     * Turn an outcome into a result, telling the controller about it when there is something to say.
     *
     * A failure is sent as a [SessionError] as well as returned, because the two reach different
     * places: the return value answers the controller that issued the command, while [MediaSession
     * .sendError] is what surfaces a message in the car and on the notification.
     */
    private fun bookmarkResult(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        outcome: BookmarkOutcome,
    ): SessionResult {
        if (outcome == BookmarkOutcome.Written) return SessionResult(SessionResult.RESULT_SUCCESS)
        val code = when (outcome) {
            BookmarkOutcome.NothingPlaying -> SessionError.ERROR_INVALID_STATE
            BookmarkOutcome.Unsupported -> SessionError.ERROR_NOT_SUPPORTED
            // Everything else is the network: offline, a dead server, an expired token.
            else -> SessionError.ERROR_IO
        }
        val error = SessionError(code, outcome.message)
        session.sendError(controller, error)
        return SessionResult(error)
    }

    /**
     * Capture "that word was pronounced wrong, here", for the flag button on the notification, the
     * lockscreen and the Android Auto overflow (#125).
     *
     * This is the point of the whole feature rather than a car-shaped extra of it. Wanting a
     * pronunciation rule starts with *hearing* the mispronunciation, which happens in a car, on
     * headphones, forty chapters into a serial — and by the time there is a keyboard the spelling
     * is gone and so is the chapter. So the press stores the moment, not a rule: the rule editor,
     * the dry run and the impact list are desk work and stay on the web.
     *
     * Capture the queue entry and position before anything suspends. Only inspect the transcript
     * cached for that entry's owner, so a sign-in change cannot attach the wrong word to a report.
     */
    @OptIn(UnstableApi::class)
    private fun reportPronunciationHere(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<SessionResult> {
        val item = player.currentMediaItem
        val target = pronunciationReportTargetFor(player) ?: return Futures.immediateFuture(
            pronunciationReportResult(session, controller, PronunciationReportOutcome.NothingPlaying),
        )
        // Null in the ordinary case — a car has no reader open — and the contract expects that: a
        // report with no word still names ten seconds for a human to listen to. Nothing here is
        // allowed to fail the capture, so the lookup neither fetches nor throws.
        return serviceScope.future {
            val outcome = pronunciationReportOutcomeFor(
                runCatching {
                    val owner = tokenStore.current()
                    check(playbackItemBelongsToSession(item, owner)) { "Playback belongs to a different sign-in" }
                    val word = pronunciationWordAt(
                        document = repository.memoryReadAlong(target.chapterId, owner),
                        positionSeconds = target.positionSeconds,
                    )
                    repository.createPronunciationReport(
                        chapterId = target.chapterId,
                        positionSeconds = target.positionSeconds,
                        fictionId = target.fictionId,
                        word = word,
                        owner = owner,
                    )
                },
            )
            pronunciationReportResult(session, controller, outcome)
        }
    }

    /**
     * The [bookmarkResult] shape, with one difference worth the duplication: a refusal carries the
     * server's own sentence. The open-report ceiling is the one failure a listener can act on, and
     * "clear some in the browser" is only useful if it actually reaches them.
     */
    private fun pronunciationReportResult(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        outcome: PronunciationReportOutcome,
    ): SessionResult {
        val code = pronunciationReportErrorCode(outcome)
            ?: return SessionResult(SessionResult.RESULT_SUCCESS)
        val error = SessionError(code, outcome.message)
        session.sendError(controller, error)
        return SessionResult(error)
    }

    private fun chapterRemainingMs(): Long? {
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return null
        return dk.perspektiva.ttsroad.player.remainingMsAtSpeed(
            positionMs = player.currentPosition,
            durationMs = duration,
            speed = player.playbackParameters.speed,
        )
    }

    /**
     * Persist what the launcher needs and ask every placed widget to redraw.
     *
     * There is deliberately no controller kept alive by the widget. The media service is the one
     * source of truth, and this tiny note survives when Android later kills its process. If the
     * queue is cleared, retain the last chapter but mark it stopped so the useful "last heard"
     * state does not collapse into "nothing played".
     */
    private suspend fun publishNowPlaying(forcePlaying: Boolean?, saved: PendingProgress? = null) {
        val now = System.currentTimeMillis()
        // Both the player read and the place in the order are taken here, before anything suspends:
        // Media3 requires the application thread, and a generation claimed after the hop would
        // record the order the IO dispatcher ran in rather than the order things happened in.
        val current = nowPlayingSnapshotOf(
            player = player,
            isPlaying = forcePlaying ?: player.isPlaying,
            updatedAt = now,
        )?.let { snapshot ->
            snapshot.copy(
                ownerKey = noteOwner.takeIf { player.currentMediaItem?.let { item -> audioItemBelongsToAuth(item, audioAuth) } == true },
                positionRecordedAt = snapshot.observedPositionTime(saved),
            )
        }
        val generation = nowPlayingStore.nextGeneration()
        // The note is cheap and is written every time; a launcher redraw decodes a cover and wakes
        // the home screen, so it only happens when something it would show has changed (#338).
        val redraw = widgetRedrawKey(current)
        val visibleChange = redraw == null || redraw != lastWidgetRedraw
        lastWidgetRedraw = redraw
        withContext(Dispatchers.IO) {
            nowPlayingStore.publish(generation, current, stoppedAt = now)
        }
        if (visibleChange) runCatching { NowPlayingWidget().updateAll(this) }
    }

    private fun recordHistory(
        mediaItem: MediaItem,
        position: Long,
        timestamp: Long = System.currentTimeMillis(),
        playing: Boolean = player.isPlaying,
        startsSession: Boolean = false,
        newlyPlayed: Boolean = false,
    ) {
        val extras = mediaItem.mediaMetadata.extras
        ServiceLocator.playbackHistory(this).record(
            timestamp = timestamp,
            mediaId = mediaItem.mediaId,
            fictionId = extras?.getInt("fiction_id") ?: 0,
            chapterId = extras?.getInt("chapter_id") ?: 0,
            title = mediaItem.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() } ?: "Chapter",
            fictionTitle = mediaItem.mediaMetadata.albumTitle?.toString(),
            positionMs = position,
            playing = playing,
            startsSession = startsSession,
            newlyPlayed = newlyPlayed,
        )
    }

    private suspend fun saveCurrentProgress(queueEnded: Boolean, flushHistory: Boolean = queueEnded) {
        val mediaItem = player.currentMediaItem
        if (mediaItem == null) {
            if (flushHistory) ServiceLocator.playbackHistory(this).flush()
            return
        }
        val position = player.currentPosition.coerceAtLeast(0L)
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        saveProgressFor(mediaItem, position, duration, queueEnded, flushHistory)
    }

    private suspend fun saveProgressFor(
        mediaItem: MediaItem,
        position: Long,
        duration: Long?,
        queueEnded: Boolean,
        flushHistory: Boolean = queueEnded,
    ) {
        val observedAt = System.currentTimeMillis()
        val playing = player.isPlaying
        val deferPlayedMark = sleepTimerProgress.deferPlayedMark(mediaItem)
        val observation = ProgressObservation(mediaItem, position, duration, queueEnded, deferPlayedMark, observedAt, playing)
        suspend fun ownsProgress(): Boolean = ownsProgress(mediaItem, tokenStore.current())
        val extras = mediaItem.mediaMetadata.extras
        val fictionId = extras?.getInt("fiction_id")?.takeIf { it > 0 }
        val chapterId = extras?.getInt("chapter_id")?.takeIf { it > 0 }

        unrecorded += observation
        val recorded = recording.withLock {
            val entry = if (ownsProgress()) recordPendingProgress(observation) else null
            val owned = ownsProgress()
            unrecorded.remove(observation)
            if (!owned) return@withLock null
            // Match the exact stamp stored for this observation, including equal-clock edits.
            recordHistory(
                mediaItem, position, entry?.pending?.recordedAtMillis ?: observedAt, playing,
                newlyPlayed = entry?.newlyPlayed == true,
            )
            if (flushHistory) ServiceLocator.playbackHistory(this).flush()
            entry?.pending
        }
        if (!ownsProgress()) return
        publishNowPlaying(forcePlaying = null, saved = recorded)
        if (recorded == null || fictionId == null || chapterId == null || !ownsProgress()) return
        val owner = tokenStore.current()
        if (!this.ownsProgress(mediaItem, owner)) return
        val flushed = progressSync.flush()
        if (!ownsProgress()) return
        handleOtherDevice(flushed, owner, fictionId)
        if (!ownsProgress()) return
        writeBreadcrumb(owner, chapterId = chapterId, positionMs = position)
        if (ownsProgress() && player.currentMediaItem?.mediaId == mediaItem.mediaId) {
            moveKeepAheadWindow(fictionId = fictionId, chapterId = chapterId)
        }
    }

    private suspend fun handleOtherDevice(flushed: ProgressFlushResult, owner: SessionState, expected: Int? = null) {
        if (flushed.otherDevices.isEmpty() || !owner.isSameSession(tokenStore.current())) return
        val item = player.currentMediaItem ?: return
        if (!ownsProgress(item, owner)) return
        val fictionId = item.mediaMetadata.extras?.getInt("fiction_id")?.takeIf { it > 0 } ?: return
        if (expected != null && fictionId != expected) return
        if (fictionId in flushed.otherDevices) {
            val other = flushed.otherDevices[fictionId]
            if (otherDeviceWatch.shouldPause(fictionId, other) && player.isPlaying) {
                yieldedToOtherDevice = true
                player.pause()
                publishPlaybackFeedback("Paused: now playing on ${other?.device?.ifBlank { null } ?: "another device"}.")
            }
        }
    }

    private suspend fun prepareBackup(ticket: String?): SessionResult {
        val owner = progressSync.backupOwner(ticket) ?: return SessionResult(SessionError.ERROR_INVALID_STATE)
        if (!owner.isSameSession(tokenStore.current())) return SessionResult(SessionError.ERROR_INVALID_STATE)
        val current = player.currentMediaItem
        // Capture live audio between progress ticks. Reposting a settled pause could undo a
        // newer remote seek, so an idle player only drains what the service already recorded.
        if (current != null && player.isPlaying && ownsProgress(current, owner)) {
            saveCurrentProgress(queueEnded = false)
        } else {
            // Wait for a pause or seek that started recording just before this request.
            recording.withLock { }
            val result = progressSync.flushForBackup(owner)
            handleOtherDevice(result, owner)
        }
        return SessionResult(SessionResult.RESULT_SUCCESS)
    }

    /**
     * A book edited from the app while it is in the queue: give its items the new cover, title and
     * author (#568).
     *
     * Done here, on the player, rather than by the screen that made the edit, because the player
     * is what the notification, the lockscreen, the car and the widget are all drawn from — a
     * screen could only have corrected itself. The cover is resolved against the signed-in server
     * the way [TtsRoadMediaItems] resolved it when the items were built, and only items this
     * session owns are touched: another account's queue is on its way out, and its fiction ids are
     * not this server's.
     */
    private suspend fun adoptFictionEdit(sessionPlayer: Player, args: Bundle): SessionResult {
        val edit = QueuedFictionEdit.from(args) ?: return SessionResult(SessionError.ERROR_BAD_VALUE)
        val current = tokenStore.current()
        if (!current.isLoggedIn) return SessionResult(SessionError.ERROR_INVALID_STATE)
        val changed = adoptFictionEdit(sessionPlayer, edit, edit.artworkFor(current.serverUrl)) {
            ownsProgress(it, current)
        }
        // The widget is a note written on the playback paths, and a paused player has none coming.
        if (changed > 0) publishNowPlaying(forcePlaying = null)
        return SessionResult(SessionResult.RESULT_SUCCESS)
    }

    /** Invalidate the car's shelf too, including any search or library request still in flight. */
    private suspend fun fictionDeleted(sessionPlayer: Player, args: Bundle): SessionResult {
        val id = args.getInt("fiction_id")
        if (id <= 0) return SessionResult(SessionError.ERROR_BAD_VALUE)
        val current = tokenStore.current()
        if (!current.isLoggedIn || args.getString("owner") != notificationSessionKey(current)) {
            return SessionResult(SessionError.ERROR_INVALID_STATE)
        }
        librarySessionGeneration++
        searchCacheGeneration++
        lastLibrary = lastLibrary?.withoutFiction(id)
        lastLibraryCursor = null
        browserCallback.retractSearches(session)
        notifyBrowseTreeChanged(session, listOf(id))

        clearDeletedFiction(sessionPlayer, id) { ownsProgress(it, current) }
        if (sessionPlayer.currentMediaItem == null) {
            // Reserve the place after all stop events. Normal stop keeps a "last heard" note.
            val generation = nowPlayingStore.nextGeneration()
            lastWidgetRedraw = null
            withContext(Dispatchers.IO) {
                nowPlayingStore.removeFictionAt(generation, id, historyAccountKeys(current))
            }
            runCatching { NowPlayingWidget().updateAll(this) }
        } else {
            // An unrelated book may have started while DELETE was in flight.
            publishNowPlaying(forcePlaying = null)
        }
        return SessionResult(SessionResult.RESULT_SUCCESS)
    }

    private fun ownsProgress(mediaItem: MediaItem, current: SessionState): Boolean = mediaItem.progressBelongsTo(current)

    private suspend fun recordPendingProgress(observation: ProgressObservation): RecordedProgress? {
        val autoMark = preferences.current().autoMarkPlayed
        val recorded = withContext(Dispatchers.IO) {
            val owner = tokenStore.current()
            // Reading preferences can span a sign-out. Serialize both the process-wide mark
            // and its durable observation with session changes so neither crosses accounts.
            tokenStore.withCurrentSession(owner) {
                localRecording.record(observation, owner, autoMark)
            }
        } ?: return null
        // The disk write can outlive a sign-out. Recheck before updating the foreground library.
        if (ownsProgress(observation.item, tokenStore.current())) {
            val paused = !observation.completed && !player.playWhenReady &&
                player.currentMediaItem?.mediaId == observation.item.mediaId
            applyRecordedProgress(observation, recorded, paused)
        }
        return recorded
    }

    private fun applyRecordedProgress(observation: ProgressObservation, recorded: RecordedProgress, paused: Boolean) {
        val pending = recorded.pending
        ServiceLocator.libraryCache(applicationContext).applyProgress(
            fictionId = pending.fictionId,
            chapterId = pending.chapterId,
            positionSeconds = pending.positionSeconds,
            played = pending.isPlayed,
            listenedAt = pending.clientUpdatedAt,
            playingChapter = observation.item.playingChapter(pending.fictionId, pending.chapterId, observation.duration),
            paused = paused,
        )
    }

    /**
     * Drop a coarse jump-back breadcrumb on the server, so the moment is findable from the browser
     * and from any other device on this account.
     *
     * Deliberately much rarer than the local snapshot above — see [ServerBreadcrumbIntervalMs]. The
     * local store keeps its full-resolution trail either way; this is the cross-device overlay.
     *
     * A breadcrumb is optional. Failure must not stop progress saves or follow-up downloads.
     * The point and every prune request stay on the playback session that produced it.
     */
    private suspend fun writeBreadcrumb(owner: SessionState, chapterId: Int, positionMs: Long) {
        if (!owner.isSameSession(tokenStore.current())) return
        val now = System.currentTimeMillis()
        if (!shouldWriteBreadcrumb(lastBreadcrumbAt, now)) return
        // Claim the interval before the call, so the next tick cannot queue a duplicate.
        lastBreadcrumbAt = now
        try {
            repository.createBookmark(
                chapterId = chapterId,
                positionSeconds = positionMs / 1000.0,
                kind = BookmarkKindAuto,
                owner = owner,
            ) ?: return
            if (!owner.isSameSession(tokenStore.current())) return
            if (!shouldWriteBreadcrumb(lastBreadcrumbPruneAt, now, BreadcrumbPruneIntervalMs)) return
            lastBreadcrumbPruneAt = now
            val stale = breadcrumbsToPrune(repository.breadcrumbs(owner).orEmpty())
            for (id in stale) repository.deleteBookmark(id, owner = owner)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The server was unreachable or the listener signed out. A later tick can try again.
        }
    }

    /**
     * Keep the next few chapters on disk, so losing signal mid-book is not the end of playback.
     *
     * Hung off the progress save rather than a listener because this is exactly the set of moments
     * that matter — the 15s tick, a pause, and the end of a chapter — and it needs the same
     * fiction/chapter ids that call has already dug out of the item's extras.
     *
     * Only acts when the chapter changes. The window cannot move within a chapter, so re-planning
     * every 15s would spend a request per tick to reach the same answer.
     *
     * Every failure is swallowed for the reason the whole method is optional: the caller's real job
     * is saving the listening position, and a phone with no signal must not lose that because a
     * chapter listing could not be fetched.
     */
    private suspend fun moveKeepAheadWindow(fictionId: Int, chapterId: Int) {
        val keepAhead = runCatching { downloadPreferences.current().keepAheadChapters }
            .getOrDefault(0)
        // Switching the feature off is handled by OfflineDownloads, which watches the setting and
        // releases every automatic download at once, in every fiction. The setting's generation is
        // part of the key, so any change to it — off and back on included — re-plans on the next tick.
        if (keepAhead <= 0) {
            lastKeepAheadPlan = null
            return
        }
        val plan = Triple(chapterId, keepAhead, ServiceLocator.offlineDownloads(this).keepAheadGeneration.value)
        if (plan == lastKeepAheadPlan) return
        val chapters = fictionChapters(fictionId)?.second ?: return
        // Claimed only once the plan settled, so a failed fetch, a refused start, or removals still in
        // flight from an off-switch are all retried on the next tick.
        val settled = ServiceLocator.offlineDownloads(this).applyKeepAhead(
            chapters = chapters,
            currentChapterId = chapterId,
            keepAhead = keepAhead,
            fictionId = fictionId,
            serverUrl = serverUrl(),
        )
        if (settled) lastKeepAheadPlan = plan
    }

    private suspend fun serverUrl(): String = tokenStore.current().serverUrl

    private suspend fun library(allowSaved: Boolean = true): LibraryResponse? =
        carShelf(allowSaved)?.visible

    private suspend fun carShelf(allowSaved: Boolean = true): CarShelf? {
        val session = librarySessionGeneration
        val snapshotGeneration = LibrarySnapshotStore.removalGeneration
        val previous = lastLibrary
        val cursor = lastLibraryCursor
        var nextCursor = cursor
        val loaded = runCatching {
            if (previous != null && cursor != null &&
                repository.currentCapabilities.value.deltaSync
            ) {
                val index = repository.deltaSync(cursor)
                val refreshed = if (index?.libraryMoved() == true) {
                    mergeLibraryDelta(previous, repository.library(updatedSince = cursor))
                } else {
                    previous
                }
                if (index != null) {
                    nextCursor = index.serverTime
                    refreshed.copy(serverTime = index.serverTime)
                } else {
                    refreshed
                }
            } else {
                repository.library().also { nextCursor = it.serverTime }
            }
        }.getOrNull()
        if (!sessionStillCurrent(session)) return null
        if (loaded != null) {
            if (loaded != lastLibrary) searchCacheGeneration++
            // Kept on disk for a cold start with no network (#327). Only when something other than
            // the cursor moved: a delta that changed nothing is not worth rewriting the file.
            val refreshed = lastLibrary.withRefreshedContents(loaded)
            val changed = refreshed !== lastLibrary
            lastLibrary = refreshed
            lastLibraryCursor = nextCursor
            if (changed) {
                val key = historyAccountKey(tokenStore.current())
                withContext(Dispatchers.IO) {
                    librarySnapshots.writeAfterRefresh(key, loaded, snapshotGeneration)
                }
            }
        } else if (allowSaved) {
            savedLibrary()
        } else {
            return null
        }
        val result = loaded ?: lastLibrary ?: return null
        val merged = libraryWithLocalProgress(result, offline = loaded == null)
        val shelf = CarShelf(merged, if (loaded == null) currentDownloads() else null)
        return shelf.takeIf { sessionStillCurrent(session) }
    }

    private suspend fun folderItems(
        shelf: CarShelf,
        serverUrl: String,
        fictions: List<FictionSummary> = shelf.visible.fictions,
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        shelf.folders(fictions, serverUrl, positions = { localPositions(offline = true) }, chapters = ::savedChapters)
    }

    private suspend fun localPositions(offline: Boolean): List<UnsentPosition> {
        val owner = tokenStore.current()
        return withContext(Dispatchers.IO) {
            localListeningPositions(owner, pendingProgress.pendingFor(owner), if (offline) nowPlayingStore.read() else null)
        }
    }

    private suspend fun libraryWithLocalProgress(library: LibraryResponse, offline: Boolean): LibraryResponse =
        library.withLocalListening(localPositions(offline)) { id -> savedChapters(id)?.second.orEmpty() }

    /** Prefer the newest account-owned list whether it came from the phone or the car. */
    private suspend fun savedChapters(fictionId: Int): Pair<FictionSummary, List<ChapterSummary>>? {
        val keys = historyAccountKeys(tokenStore.current())
        val saved = withContext(Dispatchers.IO) {
            listOfNotNull(
                chapterLists.read(keys.firstOrNull(), fictionId, playableOnly = true, formerKeys = keys),
                chapterLists.read(keys.firstOrNull(), fictionId, playableOnly = false, formerKeys = keys),
            ).maxByOrNull { it.savedAt }?.response
        } ?: return null
        return saved.fiction to saved.chapters.filter { it.audio != null && !it.excluded }
    }

    /** Home can write a newer shelf while the car still has an older one in memory. */
    private suspend fun savedLibrary(): LibraryResponse? {
        val session = librarySessionGeneration
        val keys = historyAccountKeys(tokenStore.current())
        val stored = withContext(Dispatchers.IO) { librarySnapshots.read(keys.firstOrNull(), keys) }
        if (!sessionStillCurrent(session)) return null
        val latest = lastLibrary.withSavedLibrary(stored?.library)
        if (latest != lastLibrary) {
            searchCacheGeneration++
            lastLibrary = latest
            lastLibraryCursor = null
        }
        return lastLibrary
    }

    /**
     * Whether the account that [generation] was captured under is still the signed-in one.
     *
     * Checked right before anything built from a fetch is handed to the car. The generation alone
     * lags a sign-out by one collector hop, so the live token store is read as well.
     */
    private suspend fun sessionStillCurrent(generation: Long): Boolean {
        if (generation != librarySessionGeneration) return false
        val live = tokenStore.current()
        return live.isLoggedIn && (live.serverUrl to live.username) == lastSessionIdentity
    }

    /**
     * [allowSaved] false is for resuming: the saved list would build a streaming queue offline, and
     * resume must instead fall to [offlineResumeQueue], which keeps only downloaded audio (#483).
     */
    private suspend fun fictionChapters(
        fictionId: Int,
        allowSaved: Boolean = true,
    ): Pair<FictionSummary, List<ChapterSummary>>? {
        val generation = librarySessionGeneration
        val keys = historyAccountKeys(tokenStore.current())
        return chaptersOrSaved(
            allowSaved = allowSaved,
            fetch = {
                runCatching { repository.chapters(fictionId = fictionId, playableOnly = true) }
                    .getOrElse { failure ->
                        if (failure is kotlinx.coroutines.CancellationException) throw failure
                        if (!allowSaved && failure.bookUnavailable()) {
                            throw selectionFailure("This book is no longer available. Choose another book.")
                        }
                        null
                    }?.also { response ->
                        // A sign-out mid-fetch has already cleared the store; writing now would recreate it.
                        if (sessionStillCurrent(generation)) {
                            withContext(Dispatchers.IO) {
                                chapterLists.write(keys.firstOrNull(), fictionId, playableOnly = true, response = response)
                            }
                        }
                    }?.let { it.fiction to it.chapters }
            },
            // No network: the list saved by an earlier visit, so the car's folder is not empty (#486).
            // The app's full list is used when the playable-only one was never saved; unplayable rows are dropped.
            saved = { savedChapters(fictionId) },
        )
    }

    private suspend fun playbackBook(fictionId: Int, offline: Boolean): PlaybackBook? {
        val (fiction, raw) = if (offline) savedChapters(fictionId) ?: return null
            else fictionChapters(fictionId, allowSaved = false) ?: return null
        val library = if (offline) savedLibrary() else lastLibrary
        return PlaybackBook(
            fiction,
            raw,
            localPositions(offline),
            library?.continueListening?.firstOrNull { it.resolvedFictionId == fictionId },
            offline = offline,
        )
    }

    /** Expand from the chosen source. The offline fallback must never make another HTTP call. */
    private suspend fun buildFictionQueue(
        fictionId: Int,
        startChapterId: Int?,
        session: Long,
        offline: Boolean,
    ): MediaSession.MediaItemsWithStartPosition? {
        val book = playbackBook(fictionId, offline) ?: return null
        val fiction = book.fiction
        val chapters = book.chapters
        val serverUrl = serverUrl()
        // Null asks for the fiction's own resume point: a fiction played as a whole (#328).
        val resolvedStart = startChapterId
            ?: book.resume?.resolvedChapterId
            ?: chapters.firstOrNull()?.resolvedChapterId ?: return null
        if (!sessionStillCurrent(session)) return null
        if (book.offline) {
            val start = chapters.find { it.resolvedChapterId == resolvedStart } ?: return null
            return offlineResumeQueue(start, fiction, chapters).takeIf { sessionStillCurrent(session) }
        }
        val built = chapters.mapNotNull { chapter ->
            TtsRoadMediaItems.chapter(chapter, fiction, serverUrl)?.let { chapter to it }
        }
        val startIndex = built.indexOfFirst { it.first.resolvedChapterId == resolvedStart }
        if (startIndex < 0) throw selectionFailure("This chapter is no longer available. Choose another chapter.")
        val startPositionMs = built[startIndex].first.startPositionSeconds
            .takeIf { it > 0.0 }
            ?.let { (it * 1000).toLong() }
            ?: 0L

        return MediaSession.MediaItemsWithStartPosition(
            built.map { it.second },
            startIndex,
            startPositionMs,
        )
    }

    /** Both the library and the chapter lookup share the same deadline. */
    private suspend fun selectedQueue(
        target: CarSelection,
        generation: Long,
    ): MediaSession.MediaItemsWithStartPosition? {
        var selectedBook = target.fictionId
        var selectedChapter = target.chapterId
        suspend fun resolve(offline: Boolean): MediaSession.MediaItemsWithStartPosition? {
            if (!sessionStillCurrent(generation)) return null
            if (selectedBook == null) {
                val library = (if (offline) savedLibrary() else library(allowSaved = false)) ?: return null
                if (target.query != null) {
                    val fiction = resolveSpokenFiction(library.fictions, target.query)
                        ?: throw selectionFailure("No single match. Choose a book from the search results.")
                    selectedBook = fiction.id
                    if (!offline) selectedChapter = library.continueListening
                        .firstOrNull { it.resolvedFictionId == fiction.id }?.resolvedChapterId
                } else {
                    val id = target.chapterId ?: return null
                    selectedBook = (library.continueListening + library.recentChapters)
                        .firstOrNull { it.resolvedChapterId == id }?.resolvedFictionId?.takeIf { it > 0 }
                        ?: if (offline) currentDownloads()[TtsRoadMediaIds.chapter(id)]
                            ?.fictionId?.takeIf { it > 0 } else null
                }
            }
            val id = selectedBook ?: return null
            if (!sessionStillCurrent(generation)) return null
            return buildFictionQueue(id, selectedChapter, generation, offline)
        }
        return withinResumeDeadline(ResumeDeadlineMs, online = { resolve(false) }, offline = { resolve(true) })
    }

    private suspend fun searchItems(query: String): SearchResult? {
        // Taken first: if the account changes while this runs, the stamp names the old one and the
        // items fail closed (see [audioItemFromSession]) instead of passing as the new one's.
        val origin = currentAudioAuth()
        val session = librarySessionGeneration
        val shelf = carShelf() ?: return null
        val library = shelf.visible
        val generation = searchCacheGeneration
        val serverUrl = serverUrl()
        if (!sessionStillCurrent(session)) return null
        val fictions = searchFictions(library.fictions, query)
        val chapters = searchChapters(
            library.continueListening + library.recentChapters,
            query,
        ).distinctBy { it.resolvedChapterId }

        val folders = folderItems(shelf, serverUrl, fictions)
        if (!sessionStillCurrent(session)) return null
        val items = folders +
            chapters.mapNotNull { chapter ->
                val fiction = chapter.fiction
                    ?: library.fictions.firstOrNull { it.id == chapter.resolvedFictionId }
                TtsRoadMediaItems.chapter(chapter, fiction, serverUrl, crossFiction = true)
            }
        return SearchResult(items.map { withAudioOrigin(it, origin) }, generation)
    }

    /** The queue to resume when the car (or a media button) asks to play with nothing loaded. */
    private suspend fun resumeQueue(deadlineMs: Long): MediaSession.MediaItemsWithStartPosition? {
        val session = librarySessionGeneration
        // On weak signal each network call waits up to its own connect/read timeout, one after the
        // other; the car would show a spinner for a minute. Past the deadline, serve what is on disk (#483).
        return withinResumeDeadline(
            deadlineMs = deadlineMs,
            online = {
                val library = afterPendingProgress(
                    flush = { progressSync.flush() },
                    read = { library(allowSaved = false) },
                )
                // First is the most recently heard: the server sorts continue_listening by last
                // listening activity, newest first (build.md, "continue_listening[]"). The items
                // carry no documented timestamp to re-sort on, so the server's order is the contract (#330).
                val chapter = library?.continueListening?.firstOrNull()
                val fictionId = chapter?.resolvedFictionId?.takeIf { it > 0 }
                if (fictionId == null) null else buildFictionQueue(fictionId, chapter.resolvedChapterId, session, offline = false)
            },
            offline = {
                if (!sessionStillCurrent(session)) return@withinResumeDeadline null
                val saved = savedLibrary() ?: LibraryResponse()
                val downloads = currentDownloads()
                val library = libraryWithLocalProgress(saved, offline = true)
                val chapter = library.continueListening.firstOrNull { it.availableIn(downloads) }
                    ?: library.continueListening.firstOrNull() ?: return@withinResumeDeadline null
                val id = chapter.resolvedFictionId.takeIf { it > 0 } ?: return@withinResumeDeadline null
                val list = savedChapters(id)
                val rows = list?.second.orEmpty().withUnsent(localPositions(true).forBook(id))
                val start = rows.find { it.resolvedChapterId == chapter.resolvedChapterId }
                    ?.let { it.withLatestPlaybackFrom(chapter) } ?: chapter
                val fiction = list?.first ?: chapter.fiction ?: library.fictions.find { it.id == id }
                offlineResumeQueue(start, fiction, rows, downloads).takeIf { sessionStillCurrent(session) }
            },
        )
    }

    private suspend fun currentDownloads(): Map<String, ChapterDownload> {
        val downloads = ServiceLocator.offlineDownloads(this).downloads
        return downloads.value.ifEmpty {
            withTimeoutOrNull(DownloadIndexWaitMs) { downloads.first { it.isNotEmpty() } }.orEmpty()
        }
    }

    private suspend fun offlineResumeQueue(
        chapter: ChapterSummary,
        fiction: FictionSummary?,
        rows: List<ChapterSummary>,
        downloads: Map<String, ChapterDownload>? = null,
    ): MediaSession.MediaItemsWithStartPosition {
        val known = downloads ?: currentDownloads()
        return when (val resume = offlineResume(chapter, fiction, serverUrl(), known, rows)) {
            is OfflineResume.Play ->
                MediaSession.MediaItemsWithStartPosition(resume.items, 0, resume.startPositionMs)
            is OfflineResume.Unavailable -> throw resume.asRequestFailure()
        }
    }

    @OptIn(UnstableApi::class)
    private class BrowserCallback(
        private val service: TtsRoadMediaService,
    ) : MediaLibrarySession.Callback {
        // The 30-second skips are custom commands, so every controller — the notification, the
        // lockscreen, Android Auto — has to be granted them explicitly or their buttons arrive
        // disabled.
        @OptIn(UnstableApi::class)
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            // The service is exported so the system, the car and Bluetooth can reach it, which
            // means any installed app can too.
            val writes = mayWriteToAccount(
                controller = controller,
                own = controller.uid == android.os.Process.myUid(),
                car = session.isAutoCompanionController(controller) || session.isAutomotiveController(controller),
            )
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                        .buildUpon()
                        .apply {
                            if (controller.uid == android.os.Process.myUid()) {
                                add(TtsRoadSessionCommands.verifyQueueCommand)
                                add(TtsRoadSessionCommands.installQueueCommand)
                                add(TtsRoadSessionCommands.backupProgressCommand)
                                add(TtsRoadSessionCommands.adoptFictionEditCommand)
                                add(TtsRoadSessionCommands.fictionDeletedCommand)
                            }
                        }
                        .add(TtsRoadSessionCommands.skipBackCommand)
                        .add(TtsRoadSessionCommands.skipForwardCommand)
                        // Granted regardless of the bookmarks capability: whether the *button* is
                        // offered is decided by the media button preferences, and a controller that
                        // asks anyway gets a "not supported" it can show rather than silence.
                        // The same split for pronunciation reports: the capability decides the
                        // button, this decides whether an assistant or a stale controller asking
                        // gets an answer. Both write to the account, so not for just any app.
                        .apply {
                            if (writes) {
                                add(TtsRoadSessionCommands.bookmarkCommand)
                                add(TtsRoadSessionCommands.reportPronunciationCommand)
                            }
                        }
                        .add(TtsRoadSessionCommands.sleepTimerCommand)
                        .build(),
                )
                .build()
        }

        @OptIn(UnstableApi::class)
        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == TtsRoadSessionCommands.installQueueCommand.customAction) {
                if (controller.uid != android.os.Process.myUid()) {
                    return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                }
                return service.serviceScope.future {
                    SessionBoundQueue.install(args.getString("ticket"), session.player, service.tokenStore) { owner ->
                        ++selectionGeneration
                        service.sessionStarts.onQueueChosen()
                        service.boundQueueSession = owner
                        service.audioAuth = owner.audioAuthSnapshot()
                    }
                }
            }
            if (customCommand.customAction == TtsRoadSessionCommands.backupProgressCommand.customAction) {
                if (controller.uid != android.os.Process.myUid()) {
                    return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                }
                return service.serviceScope.future { service.prepareBackup(args.getString("ticket")) }
            }
            if (customCommand.customAction == TtsRoadSessionCommands.verifyQueueCommand.customAction) {
                if (controller.uid != android.os.Process.myUid()) {
                    return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                }
                return service.serviceScope.future { TtsRoadSessionCommands.awaitQueue(session.player, args) }
            }
            if (customCommand.customAction == TtsRoadSessionCommands.fictionDeletedCommand.customAction) {
                if (controller.uid != android.os.Process.myUid()) {
                    return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                }
                return service.serviceScope.future { service.fictionDeleted(session.player, args) }
            }
            if (customCommand.customAction == TtsRoadSessionCommands.adoptFictionEditCommand.customAction) {
                if (controller.uid != android.os.Process.myUid()) {
                    return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                }
                return service.serviceScope.future { service.adoptFictionEdit(session.player, args) }
            }
            // Handled apart from the seeks below: these write to the server rather than the player,
            // so they answer asynchronously and never touch the playback position.
            if (customCommand.customAction == TtsRoadSessionCommands.Bookmark) {
                return service.bookmarkCurrentMoment(session, controller)
            }
            if (customCommand.customAction == TtsRoadSessionCommands.ReportPronunciation) {
                return service.reportPronunciationHere(session, controller)
            }
            if (customCommand.customAction == TtsRoadSessionCommands.SleepTimer) {
                // The timer is the same one the app's sheets drive, so the player screen shows a
                // timer armed from the lockscreen and vice versa.
                service.sleepTimer.cyclePreset(service.sleepTimerDefaultMinutes)
                val label = SleepTimerController.buttonLabel(service.sleepTimer.state.value)
                service.publishPlaybackFeedback(label)
                return Futures.immediateFuture(
                    SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply { putString(PlaybackFeedbackMessage, label) }),
                )
            }
            val delta = when (customCommand.customAction) {
                TtsRoadSessionCommands.SkipBack -> -service.skipIntervalMs
                TtsRoadSessionCommands.SkipForward -> service.skipIntervalMs
                else -> return Futures.immediateFuture(
                    SessionResult(SessionError.ERROR_NOT_SUPPORTED),
                )
            }
            val player = session.player
            player.seekTo(skipTargetMs(player.currentPosition, player.duration, delta))
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        /**
         * Headset and car keys: next/previous seek by the skip interval instead of changing
         * chapter, unless the user turned that off (#336). See [headsetButtonAction].
         */
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent,
        ): Boolean {
            val keyEvent = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            return when (
                val action = headsetButtonAction(
                    keyEvent = keyEvent,
                    fromOwnPendingIntent = intent.data != null,
                    nextPreviousSeek = service.headsetButtonsSeek,
                )
            ) {
                HeadsetButtonAction.PassThrough -> false
                HeadsetButtonAction.Consume -> true
                is HeadsetButtonAction.Seek -> {
                    val player = session.player
                    if (player.currentMediaItem != null) {
                        val delta = action.direction * service.skipIntervalMs
                        player.seekTo(skipTargetMs(player.currentPosition, player.duration, delta))
                    }
                    true
                }
            }
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            service.serviceScope.future {
                LibraryResult.ofItem(TtsRoadMediaItems.root(), params)
            }

        // Controllers (the app UI and Android Auto) send media items back across the binder without
        // their playback URI. Restore it from the request metadata we stashed when building them.
        private fun restoreItem(item: MediaItem): MediaItem {
            val uri = item.requestMetadata.mediaUri
            return if (uri != null) item.buildUpon().setUri(uri).build() else item
        }

        /** [mediaItems] as they may be played; null when another app names audio that is not ours. */
        private suspend fun admitted(
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            origin: AudioAuthSnapshot,
        ): List<MediaItem>? {
            if (controller.uid == android.os.Process.myUid()) return mediaItems
            val addresses = listOf(origin.serverUrl) + service.tokenStore.current().knownAddresses
            return mediaItems.map { itemFromAnotherApp(it, addresses) ?: return null }
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            service.serviceScope.future {
                // Awaited: on a cold start the item can arrive before the stored session is read.
                val origin = service.currentAudioAuth()
                val allowed = admitted(controller, mediaItems, origin)
                    ?: throw UnsupportedOperationException("Only audio from your server can be played")
                val restored = allowed.map(::restoreItem)
                if (restored.any { !audioItemFromSession(it, origin) || it.localConfiguration == null }) {
                    throw selectionFailure("Choose a chapter from your current library.")
                }
                restored.map { withAudioAccount(it, origin.account) }.toMutableList()
            }

        private val browsed = BrowsedChapters()
        private var selectionGeneration = 0L

        // A slow first selection must not replace a later one, or report its failure to a new listener.
        private fun playbackRequest(
            session: MediaSession,
            resolve: suspend (AudioAuthSnapshot, Long) -> MediaSession.MediaItemsWithStartPosition?,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = service.serviceScope.future {
            val request = ++selectionGeneration
            val origin = service.currentAudioAuth()
            val generation = service.librarySessionGeneration
            suspend fun current(): Boolean = service.sessionStillCurrent(generation) &&
                origin == service.currentAudioAuth() && request == selectionGeneration
            try {
                val result = resolve(origin, generation)
                    ?: throw selectionFailure("This book is unavailable. Reconnect or choose a downloaded chapter.")
                if (!current()) throw UnsupportedOperationException("The listener or selection changed")
                service.sessionStarts.onQueueChosen()
                result.forAudioAccount(origin.account)
            } catch (failure: PlaybackRequestFailure) {
                if (current()) runCatching { session.sendError(failure.sessionError) }
                throw failure
            }
        }

        // Framework controllers may send only a media id or query. Never hand a URI-less row
        // back to the player. A failed future leaves the existing queue intact.
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            playbackRequest(mediaSession) { origin, generation ->
                if (mediaItems.any { !audioItemFromSession(it, origin) }) {
                    throw selectionFailure("Account changed. Choose a book from the current library.")
                }
                val items = admitted(controller, mediaItems, origin)
                    ?: throw UnsupportedOperationException("Only audio from your server can be played")
                val single = items.singleOrNull()
                val target = single?.let(browsed::selection)
                if (target != null) {
                    val queue = service.selectedQueue(target, generation) ?: return@playbackRequest null
                    // A resume row always means the book's latest place. Only a chapter can
                    // also name an explicit seek, including an intentional seek to zero.
                    return@playbackRequest if (target.chapterId != null) {
                        queue.withRequestedStartPosition(startPositionMs)
                    } else queue
                }
                val restored = items.map(::restoreItem)
                if (restored.isEmpty() || restored.any { it.localConfiguration == null }) {
                    throw selectionFailure("Choose a chapter or a book from your library.")
                }
                MediaSession.MediaItemsWithStartPosition(
                    restored,
                    startIndex,
                    single?.fallbackStartPosition(startPositionMs) ?: startPositionMs,
                )
            }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            playbackRequest(mediaSession) { _, _ ->
                service.resumeQueue(controller.resumeDeadlineMs()) ?: throw selectionFailure("Nothing to resume")
            }

        // Media3 splits searching in two: onSearch does the work and reports how many results
        // exist, then the browser asks for the page it wants. The result is cached between the two
        // so the library is not fetched and matched twice per spoken search, and so the pages come
        // from the same result set whose count was announced.
        private val searchCache = BrowserSearchResultCache()

        /**
         * Withdraw every search result a connected car is showing. Called on sign-out and account
         * switch: the held result belongs to the previous account, and the car keeps rendering
         * what it was last told until it hears otherwise.
         */
        fun retractSearches(session: MediaLibrarySession) {
            // The session generation and live token already reject cross-account work.
            // A cold-start selection awaiting the first session must survive initial discovery.
            browsed.clear()
            val searches = searchCache.announcedSearches()
            searchCache.invalidate()
            for (search in searches) {
                session.notifySearchResultChanged(search.browser, search.query, 0, search.params)
            }
        }

        override fun onDisconnected(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ) {
            searchCache.invalidate(controller)
        }

        private suspend fun results(
            browser: MediaSession.ControllerInfo,
            query: String,
            fresh: Boolean,
        ): List<MediaItem>? {
            val session = service.librarySessionGeneration
            val found = searchCache.results(browser, query, service.searchCacheGeneration, fresh) {
                service.searchItems(query)
            } ?: return null
            return found.takeIf { service.sessionStillCurrent(session) }
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> =
            service.serviceScope.future {
                val found = results(browser, query, fresh = true)
                    ?: return@future LibraryResult.ofVoid()
                searchCache.announced(browser, query, params)
                session.notifySearchResultChanged(browser, query, found.size, params)
                LibraryResult.ofVoid()
            }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            service.serviceScope.future {
                val found = results(browser, query, fresh = false).orEmpty()
                val rows = page(found, page, pageSize)
                browsed.remember(rows)
                LibraryResult.ofItemList(rows, params)
            }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            service.serviceScope.future {
                // Every browse item carries the server and account it was built for, so one the
                // car keeps showing after an account switch is refused rather than adopted by the
                // next account (see onSetMediaItems). Taken before the fetch, so a switch midway
                // fails closed.
                val origin = service.currentAudioAuth()
                val items = when {
                    parentId == TtsRoadMediaIds.Root -> rootChildren()
                    parentId == TtsRoadMediaIds.Continue -> continueItems()
                    parentId == TtsRoadMediaIds.Fictions -> fictionFolders()
                    parentId == TtsRoadMediaIds.Recent -> recentItems()
                    parentId == TtsRoadMediaIds.Queue -> queueItems()
                    parentId.startsWith(TtsRoadMediaIds.FictionPrefix) -> fictionChildren(parentId)
                    else -> emptyList()
                }.map { withAudioOrigin(it, origin) }
                val rows = if (origin == service.currentAudioAuth()) page(items, page, pageSize) else emptyList()
                browsed.remember(rows)
                LibraryResult.ofItemList(rows, styleFor(parentId, params))
            }

        /**
         * How the car should draw this node's children. Fictions are cover-led and read far better
         * as a grid; everything else is an ordered list where the title carries the meaning.
         *
         * The hints ride on the returned [LibraryParams], which is where a media browser looks for
         * per-node styling.
         */
        private fun styleFor(parentId: String, params: LibraryParams?): LibraryParams {
            val grid = parentId == TtsRoadMediaIds.Fictions
            return LibraryParams.Builder()
                .setExtras(TtsRoadMediaItems.contentStyle(browsableGrid = grid, playableGrid = false))
                .setRecent(params?.isRecent == true)
                .setOffline(params?.isOffline == true)
                .setSuggested(params?.isSuggested == true)
                .build()
        }

        /**
         * Up Next is offered only when the server can actually back it — the reason the capability
         * has its own flag. A node that was always present would be an empty dead end in the car
         * on every server that has no cross-library queue.
         */
        private fun rootChildren(): List<MediaItem> {
            // A car can request the root before opening any phone screen. Discovery runs in
            // parallel and the capability collector refreshes the tree when Up Next appears.
            if (!service.repository.currentCapabilitiesResolved.value) {
                service.serviceScope.launch { service.repository.ensureCurrentCapabilities() }
            }
            return listOfNotNull(
                TtsRoadMediaItems.folder(
                    mediaId = TtsRoadMediaIds.Queue,
                    title = "Up Next",
                    subtitle = "Your queue, across books",
                ).takeIf { service.repository.currentCapabilities.value.queue },
                TtsRoadMediaItems.folder(
                    mediaId = TtsRoadMediaIds.Continue,
                    title = "Continue Listening",
                    subtitle = "Resume active chapters",
                ),
                TtsRoadMediaItems.folder(
                    mediaId = TtsRoadMediaIds.Fictions,
                    title = "Books",
                    subtitle = "Browse by story",
                ),
                TtsRoadMediaItems.folder(
                    mediaId = TtsRoadMediaIds.Recent,
                    title = "Recent",
                    subtitle = "Newest chapters, with their book",
                ),
            )
        }

        private suspend fun queueItems(): List<MediaItem> {
            val session = service.librarySessionGeneration
            val queue = runCatching { service.repository.queue() }.getOrNull() ?: return emptyList()
            val serverUrl = service.serverUrl()
            if (!service.sessionStillCurrent(session)) return emptyList()
            return queue.items.mapNotNull { TtsRoadMediaItems.queueItem(it, serverUrl) }
        }

        private suspend fun continueItems(): List<MediaItem> {
            val session = service.librarySessionGeneration
            val library = service.library() ?: return emptyList()
            val serverUrl = service.serverUrl()
            if (!service.sessionStillCurrent(session)) return emptyList()
            return TtsRoadMediaItems.crossFictionRows(library.continueListening, library.fictions, serverUrl)
        }

        private suspend fun fictionFolders(): List<MediaItem> {
            val session = service.librarySessionGeneration
            val shelf = service.carShelf() ?: return emptyList()
            val folders = service.folderItems(shelf, service.serverUrl())
            if (!service.sessionStillCurrent(session)) return emptyList()
            return folders
        }

        private suspend fun recentItems(): List<MediaItem> {
            val session = service.librarySessionGeneration
            val library = service.library() ?: return emptyList()
            val serverUrl = service.serverUrl()
            if (!service.sessionStillCurrent(session)) return emptyList()
            return TtsRoadMediaItems.crossFictionRows(library.recentChapters, library.fictions, serverUrl)
        }

        private suspend fun fictionChildren(parentId: String): List<MediaItem> {
            val fictionId = TtsRoadMediaIds.fictionId(parentId) ?: return emptyList()
            val session = service.librarySessionGeneration
            val book = try {
                withinResumeDeadline(
                    ResumeDeadlineMs,
                    online = { service.playbackBook(fictionId, offline = false) },
                    offline = { service.playbackBook(fictionId, offline = true) },
                )
            } catch (_: PlaybackRequestFailure) {
                null
            } ?: return emptyList()
            val downloads = if (book.offline) service.currentDownloads() else emptyMap()
            val serverUrl = service.serverUrl()
            if (!service.sessionStillCurrent(session)) return emptyList()
            return book.browseRows(serverUrl, downloads)
        }

        private fun page(items: List<MediaItem>, page: Int, pageSize: Int): List<MediaItem> {
            if (pageSize <= 0) return items
            val from = page.toLong() * pageSize.toLong()
            if (from >= items.size) return emptyList()
            val to = (from + pageSize).coerceAtMost(items.size.toLong())
            return items.subList(from.toInt(), to.toInt())
        }
    }

    private companion object {
        /** Short enough that the sleep timer's fade-out is smooth rather than stepped. */
        const val SLEEP_TIMER_TICK_MS = 500L
    }
}

@OptIn(UnstableApi::class)
internal fun MediaSession.MediaItemsWithStartPosition.forAudioAccount(
    account: String?,
): MediaSession.MediaItemsWithStartPosition =
    MediaSession.MediaItemsWithStartPosition(mediaItems.map { withAudioAccount(it, account) }, startIndex, startPositionMs)

/** A lone item may be all that survived a cold start. A deliberate seek always wins. */
internal fun MediaItem.fallbackStartPosition(requestedMs: Long): Long {
    if (requestedMs != C.TIME_UNSET) return requestedMs
    val seconds = mediaMetadata.extras?.getDouble("position_seconds") ?: return requestedMs
    if (!seconds.isFinite() || seconds <= 0.0) return requestedMs
    return (seconds * 1000).toLong()
}

@OptIn(UnstableApi::class)
internal fun MediaSession.MediaItemsWithStartPosition.withRequestedStartPosition(
    requestedPositionMs: Long,
): MediaSession.MediaItemsWithStartPosition =
    if (requestedPositionMs == C.TIME_UNSET) this
    else MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, requestedPositionMs)

/**
 * Which previously-playing item a media-item transition leaves behind.
 *
 * Null when nothing was playing or the "transition" is the same item re-set; otherwise the item
 * whose final position must be saved, since the player already points at the new one.
 */
internal fun transitionFinishedItem(previous: MediaItem?, newMediaId: String?): MediaItem? =
    if (previous != null && previous.mediaId != newMediaId) previous else null

internal fun idleHistoryFlushListener(history: PlaybackHistoryStore, scope: CoroutineScope): Player.Listener =
    object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_IDLE) scope.launch { history.flush() }
        }
    }

@OptIn(UnstableApi::class)
internal fun departingChapterProgressListener(
    player: Player,
    scope: CoroutineScope,
    save: suspend (MediaItem, Long, Long?, Boolean, Boolean) -> Unit,
): DepartingChapterProgressListener = DepartingChapterProgressListener(player) { item, position, duration, completed ->
    val flushHistory = completed || player.currentMediaItem == null || !player.playWhenReady
    scope.launch { save(item, position, duration, completed, flushHistory) }
}

@OptIn(UnstableApi::class)
internal class DepartingChapterProgressListener(
    private val player: Player,
    private val save: (MediaItem, Long, Long?, Boolean) -> Unit,
) : Player.Listener {
    var lastProgressItem: MediaItem? = player.currentMediaItem
        private set

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        lastProgressItem = mediaItem
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        val previous = oldPosition.mediaItem ?: lastProgressItem
        val current = newPosition.mediaItem
        lastProgressItem = current
        if (!player.playWhenReady && reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
            // Leaving a paused chapter is not listening. A same-entry seek is intentional, including
            // a rewind to zero. A new queue that happens to contain this chapter has a different uid.
            if (reason == Player.DISCONTINUITY_REASON_SEEK && current != null &&
                previous?.mediaId == current.mediaId && oldPosition.windowUid == newPosition.windowUid &&
                oldPosition.positionMs != newPosition.positionMs
            ) {
                save(current, newPosition.positionMs.coerceAtLeast(0L), player.duration.takeIf { it > 0 }, false)
            }
            return
        }
        val departed = transitionFinishedItem(previous, current?.mediaId) ?: return
        val timeline = player.currentTimeline
        val window = Timeline.Window()
        val duration = (0 until timeline.windowCount).firstNotNullOfOrNull { index ->
            timeline.getWindow(index, window)
            window.durationMs.takeIf { window.uid == oldPosition.windowUid && it > 0 }
        } ?: departed.mediaMetadata.durationMs?.takeIf { it > 0 }
        val completed = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
        val position = if (completed && duration != null) duration else oldPosition.positionMs
        save(departed, position.coerceAtLeast(0L), duration, completed)
    }
}

/** Items found by one search, tagged with the generation of the library they were built from. */
internal data class SearchResult(val items: List<MediaItem>, val generation: Long)

/**
 * The spoken-search result held between Media3's two-step search.
 *
 * `onSearch` does the work and `onGetSearchResult` pages it, so the library is not fetched twice
 * per query. Every new `onSearch` starts from a fresh fetch, so a repeated query sees titles the
 * server gained or lost since. A retained result must never outlive the library or session it was
 * built from: the service bumps the generation on sign-out, account switch and every library
 * refresh, and a result is cached under the generation of the library it was actually built from,
 * which the search itself reports. A search that answers null was overtaken by an account change
 * and is never cached.
 */
internal class SearchResultCache {
    private var cachedQuery: String? = null
    private var cachedGeneration = -1L
    private var cachedResults: List<MediaItem> = emptyList()

    suspend fun results(
        query: String,
        generation: Long,
        search: suspend () -> SearchResult?,
    ): List<MediaItem>? {
        if (query == cachedQuery && generation == cachedGeneration) return cachedResults
        val found = search() ?: return null
        cachedQuery = query
        cachedGeneration = found.generation
        cachedResults = found.items
        return found.items
    }

    /**
     * The held result for [query], whatever the library has done since. For the page requests that
     * follow an `onSearch`: they must page the same set whose count was announced. Session changes
     * still drop it, through [invalidate].
     */
    fun held(query: String): List<MediaItem>? = cachedResults.takeIf { query == cachedQuery }

    /** Forget the held result, so the next lookup searches afresh. */
    fun invalidate() {
        cachedQuery = null
        cachedGeneration = -1L
        cachedResults = emptyList()
    }
}

internal const val MaxRetainedSearchQueriesPerBrowser = 8

internal data class SearchAnnouncement(
    val browser: MediaSession.ControllerInfo,
    val query: String,
    val params: LibraryParams?,
)

internal class BrowserSearchResultCache(
    private val maxQueriesPerBrowser: Int = MaxRetainedSearchQueriesPerBrowser,
) {
    private class Entry {
        val cache = SearchResultCache()
        var announcement: SearchAnnouncement? = null
    }

    private val caches = mutableMapOf<MediaSession.ControllerInfo, LinkedHashMap<String, Entry>>()

    init {
        require(maxQueriesPerBrowser > 0)
    }

    suspend fun results(
        browser: MediaSession.ControllerInfo,
        query: String,
        generation: Long,
        fresh: Boolean,
        search: suspend () -> SearchResult?,
    ): List<MediaItem>? {
        val queries = caches.getOrPut(browser) { linkedMapOf() }
        val previous = queries.remove(query)
        val entry = if (fresh) Entry().also { it.announcement = previous?.announcement } else previous ?: Entry()
        queries[query] = entry
        if (queries.size > maxQueriesPerBrowser) queries.remove(queries.keys.first())
        val found = entry.cache.held(query) ?: entry.cache.results(query, generation, search).orEmpty()
        return found.takeIf { caches[browser]?.get(query) === entry }
    }

    fun announced(browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?) {
        caches[browser]?.get(query)?.announcement = SearchAnnouncement(browser, query, params)
    }

    fun announcedSearches(): List<SearchAnnouncement> =
        caches.values.flatMap { queries -> queries.values.mapNotNull { it.announcement } }

    fun invalidate(browser: MediaSession.ControllerInfo) {
        caches.remove(browser)
    }

    fun invalidate() {
        caches.clear()
    }
}

/**
 * Tell every connected browser that the whole browse tree changed, so a car that cached the
 * previous account's lists reloads them instead of showing them after a sign-out or account switch.
 */
internal fun notifyBrowseTreeChanged(
    session: MediaLibraryService.MediaLibrarySession,
    fictionIds: List<Int> = emptyList(),
) {
    for (id in browseNodesToRefresh(fictionIds)) {
        session.notifyChildrenChanged(id, Int.MAX_VALUE, null)
    }
}

/** The fixed browse roots plus the folder of every fiction the previous account could open. */
internal fun browseNodesToRefresh(fictionIds: List<Int>): List<String> =
    listOf(
        TtsRoadMediaIds.Root,
        TtsRoadMediaIds.Continue,
        TtsRoadMediaIds.Fictions,
        TtsRoadMediaIds.Recent,
        TtsRoadMediaIds.Queue,
    ) + fictionIds.distinct().map(TtsRoadMediaIds::fiction)

internal fun stopSignedOutPlayback(player: Player) {
    player.pause()
    player.stop()
    player.clearMediaItems()
}

@OptIn(UnstableApi::class)
internal suspend fun endAudioSession(
    repository: TtsRoadRepository,
    failure: HttpDataSource.InvalidResponseCodeException?,
): Boolean {
    if (failure == null || failure.responseCode !in listOf(401, 403)) return false
    val request = failure.dataSpec
    val snapshot = request.customData as? AudioAuthSnapshot ?: return false
    val authorizationHeader = snapshot.authorizationHeader ?: return false
    if (!ServerUrls.isSameOrigin(request.uri.toString(), snapshot.serverUrl) ||
        request.httpRequestHeaders["Authorization"] != authorizationHeader
    ) {
        return false
    }
    return repository.endSessionIfCurrent(
        snapshot.serverUrl,
        authorizationHeader,
        parseSessionEnd(failure.responseBody.toString(Charsets.UTF_8)),
    )
}

@OptIn(UnstableApi::class)
internal suspend fun handleAudioRejection(
    repository: TtsRoadRepository,
    failure: HttpDataSource.InvalidResponseCodeException?,
    currentSession: suspend () -> SessionState,
    scheduleRecovery: suspend (AudioAuthSnapshot, AudioAuthSnapshot) -> Unit,
) {
    if (endAudioSession(repository, failure)) return
    if (failure == null || failure.responseCode !in listOf(401, 403)) return
    val rejected = failure.dataSpec.customData as? AudioAuthSnapshot ?: return
    if (rejected.authorizationHeader == null ||
        !ServerUrls.isSameOrigin(failure.dataSpec.uri.toString(), rejected.serverUrl) ||
        failure.dataSpec.httpRequestHeaders["Authorization"] != rejected.authorizationHeader
    ) {
        return
    }
    val session = currentSession()
    if (!session.isLoggedIn) return
    val current = session.audioAuthSnapshot()
    if (current != rejected) scheduleRecovery(rejected, current)
}

@OptIn(UnstableApi::class)
internal suspend fun recoverAudioPlaybackIfCurrent(
    player: Player,
    error: PlaybackException,
    rejected: AudioAuthSnapshot,
    expected: AudioAuthSnapshot,
    currentSession: suspend () -> SessionState,
    publishAuth: (AudioAuthSnapshot) -> Unit,
) {
    val session = currentSession()
    if (player.playerError !== error || !session.isLoggedIn) return
    val latest = session.audioAuthSnapshot()
    // Another rotation of the same account during the backoff leaves the queue and this error
    // owned by that account, and the session collector does not re-prepare on a rotation. Recover
    // with the newest credential rather than leaving the player failed. A change of server or of
    // account, or a return to the credential that was just rejected, still abandons the attempt.
    if (latest != expected && (!sameAudioAccount(expected, latest) || latest == rejected)) return
    publishAuth(latest)
    recoverAudioPlayback(player, rejected, latest)
}

@OptIn(UnstableApi::class)
internal fun recoverAudioPlayback(player: Player, rejected: AudioAuthSnapshot, current: AudioAuthSnapshot) {
    if (current.authorizationHeader == null || player.mediaItemCount == 0) return
    if (!sameAudioAccount(rejected, current)) {
        discardCrossServerPlayback(player, rejected, current)
        return
    }
    if (audioItemBelongsToAuth(player.currentMediaItem, current)) player.prepare()
}

@OptIn(UnstableApi::class)
internal fun discardCrossServerPlayback(player: Player, previous: AudioAuthSnapshot, current: AudioAuthSnapshot) {
    // "Cross server" includes a different account on the same server: the queue's chapter ids and
    // positions are the previous account's either way.
    if (current.authorizationHeader != null && !sameAudioAccount(previous, current) &&
        audioItemBelongsToAuth(player.currentMediaItem, previous)
    ) {
        stopSignedOutPlayback(player)
    }
}

// No normalizeBaseUrl guess here: a stored address already carries its scheme, and a scheme-less
// one cannot prove which origin it meant (#457).
internal fun sameAudioServer(first: AudioAuthSnapshot, second: AudioAuthSnapshot): Boolean =
    sameServerAddress(first.serverUrl, second.serverUrl)

/** Same backend and the same account on it — a token rotation, not a different user. */
internal fun sameAudioAccount(first: AudioAuthSnapshot, second: AudioAuthSnapshot): Boolean =
    sameAudioServer(first, second) && first.account == second.account

/** Use the same ownership check for the phone, system controls and automatic progress writes. */
@OptIn(UnstableApi::class)
internal fun playbackItemBelongsToSession(item: MediaItem?, session: SessionState): Boolean =
    item?.progressBelongsTo(session) == true

@OptIn(UnstableApi::class)
internal fun audioItemBelongsToSession(item: MediaItem?, session: SessionState): Boolean =
    session.isLoggedIn && audioItemBelongsToAuth(item, session.audioAuthSnapshot())

/**
 * Whether [item] is audio of [auth]'s server and, when the item records which account queued it,
 * of that account. Items without the record (built before it existed) are judged by server alone;
 * an account switch clears the queue they sit in.
 */
@OptIn(UnstableApi::class)
private fun audioItemBelongsToAuth(item: MediaItem?, auth: AudioAuthSnapshot): Boolean {
    val account = item?.mediaMetadata?.extras?.getString(AudioAccountExtra)
    if (account != null && account != auth.account) return false
    return audioItemBelongsToServer(item, auth.serverUrl)
}

/**
 * Record on [item] the server and account it was built for, unless it already records them. Used
 * for browse results, which a car can hold on to and hand back long after they were built.
 */
@OptIn(UnstableApi::class)
internal fun withAudioOrigin(item: MediaItem, origin: AudioAuthSnapshot): MediaItem {
    val extras = item.mediaMetadata.extras
    val needsServer = origin.serverUrl.isNotBlank() && extras?.getString(AudioServerUrlExtra) == null
    if (!needsServer) return withAudioAccount(item, origin.account)
    val stamped = if (extras != null) Bundle(extras) else Bundle()
    stamped.putString(AudioServerUrlExtra, origin.serverUrl)
    val withServer = item.buildUpon()
        .setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(stamped).build())
        .build()
    return withAudioAccount(withServer, origin.account)
}

/**
 * What another app's controller may put in the player: audio from one of this session's own
 * addresses, rebuilt with none of the caller's playback configuration. Null refuses the item.
 *
 * The audio cache is keyed by path, not host, so a foreign URL carrying a chapter's path would be
 * stored — and later played — as that chapter. An item with no URL at all (a browse selection or
 * a spoken query) names nothing to fetch and passes.
 */
@OptIn(UnstableApi::class)
internal fun itemFromAnotherApp(item: MediaItem, addresses: List<String>): MediaItem? {
    val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri
    if (uri != null && addresses.none { isAudioUnderServer(uri.toString(), it) }) return null
    return MediaItem.Builder()
        .setMediaId(item.mediaId)
        .setMediaMetadata(item.mediaMetadata)
        .setRequestMetadata(item.requestMetadata)
        .apply { if (uri != null) setUri(uri) }
        .build()
}

/**
 * Whether [controller] may use the commands that write to the signed-in account. `isTrusted` is the
 * system's own: media-control permission or notification access. [car] is Media3's Android Auto or
 * Automotive check, which compares package names only, so the name must have been verified too —
 * except on a legacy controller, whose name Media3 never counts as verified before Android 13.
 */
@OptIn(UnstableApi::class)
internal fun mayWriteToAccount(
    controller: MediaSession.ControllerInfo,
    own: Boolean,
    car: Boolean,
): Boolean {
    val nameHolds = controller.isPackageNameVerified ||
        controller.controllerVersion == MediaSession.ControllerInfo.LEGACY_CONTROLLER_VERSION
    return own || controller.isTrusted || (car && nameHolds)
}

/**
 * False when [item] records a server or an account other than [current]'s. An item that records
 * neither (one built by the in-app UI for the signed-in session) passes.
 */
@OptIn(UnstableApi::class)
internal fun audioItemFromSession(item: MediaItem, current: AudioAuthSnapshot): Boolean {
    return listOfNotNull(item.mediaMetadata.extras, item.requestMetadata.extras).all { extras ->
        val account = extras.getString(AudioAccountExtra)
        val server = extras.getString(AudioServerUrlExtra)
        (account == null || account == current.account) &&
            (server == null || sameAudioServer(AudioAuthSnapshot(server), current))
    }
}

/**
 * Record on [item] the account it is queued for, unless it already records one. Kept rather than
 * overwritten so an item a controller hands back after an account switch stays the old account's.
 */
@OptIn(UnstableApi::class)
internal fun withAudioAccount(item: MediaItem, account: String?): MediaItem {
    if (account == null) return item
    val extras = item.mediaMetadata.extras
    if (extras?.getString(AudioAccountExtra) != null) return item
    val stamped = if (extras != null) Bundle(extras) else Bundle()
    stamped.putString(AudioAccountExtra, account)
    return item.buildUpon()
        .setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(stamped).build())
        .build()
}

@OptIn(UnstableApi::class)
private fun audioItemBelongsToServer(item: MediaItem?, serverUrl: String): Boolean {
    val uri = item?.localConfiguration?.uri ?: item?.requestMetadata?.mediaUri ?: return false
    val request = uri.toString().toHttpUrlOrNull() ?: return false
    val owner = item?.mediaMetadata?.extras?.getString(AudioServerUrlExtra)
    if (owner != null && !sameServerAddress(owner, serverUrl)) return false
    if (isAudioUnderServer(request.toString(), serverUrl)) return true
    return ServerUrls.isSameOrigin(request.toString(), serverUrl) &&
        (owner != null || request.encodedPath.startsWith("/audio/"))
}

