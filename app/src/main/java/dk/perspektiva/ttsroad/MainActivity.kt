package dk.perspektiva.ttsroad

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dk.perspektiva.ttsroad.widget.NowPlayingWidget
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import dk.perspektiva.ttsroad.core.ServerUrls
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.addFictionVoiceLabel
import dk.perspektiva.ttsroad.data.AudiobookExportRow
import dk.perspektiva.ttsroad.data.AudiobookExportsResponse
import dk.perspektiva.ttsroad.data.ChapterActionRefused
import dk.perspektiva.ttsroad.data.ChapterFilter
import dk.perspektiva.ttsroad.data.ChapterRepair
import dk.perspektiva.ttsroad.data.repairFor
import dk.perspektiva.ttsroad.data.ChapterStatus
import dk.perspektiva.ttsroad.data.Bookmark
import dk.perspektiva.ttsroad.data.CapabilityCatalog
import dk.perspektiva.ttsroad.data.ChapterNotificationFiction
import dk.perspektiva.ttsroad.data.ChapterNotificationsResponse
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.DefaultMaxEpubBytes
import dk.perspektiva.ttsroad.data.DeviceSession
import dk.perspektiva.ttsroad.data.EpubPickerMimeTypes
import dk.perspektiva.ttsroad.data.EbookExportResult
import dk.perspektiva.ttsroad.data.FictionAddResult
import dk.perspektiva.ttsroad.data.FictionEditResult
import dk.perspektiva.ttsroad.data.FictionMetadataDraft
import dk.perspektiva.ttsroad.data.defersRenarration
import dk.perspektiva.ttsroad.data.chapterDeleteWarning
import dk.perspektiva.ttsroad.player.parseServerInstant
import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.EndingChoice
import dk.perspektiva.ttsroad.data.HuntFeedback
import dk.perspektiva.ttsroad.data.HuntMemory
import dk.perspektiva.ttsroad.data.FictionEndingResponse
import dk.perspektiva.ttsroad.data.displayedEnding
import dk.perspektiva.ttsroad.data.followedBooks
import dk.perspektiva.ttsroad.data.huntReviewUrl
import dk.perspektiva.ttsroad.data.HuntNotes
import dk.perspektiva.ttsroad.data.KnownBook
import dk.perspektiva.ttsroad.data.StoppedPlayback
import dk.perspektiva.ttsroad.data.canStopBooks
import dk.perspektiva.ttsroad.data.endingDay
import dk.perspektiva.ttsroad.data.endingDoneMessage
import dk.perspektiva.ttsroad.data.pickUpDoneMessage
import dk.perspektiva.ttsroad.data.stoppedEnding
import dk.perspektiva.ttsroad.data.stoppedPlayback
import dk.perspektiva.ttsroad.data.notificationModeSummary
import dk.perspektiva.ttsroad.data.FictionSort
import dk.perspektiva.ttsroad.data.changedFieldLabels
import dk.perspektiva.ttsroad.data.formatDiscardBody
import dk.perspektiva.ttsroad.data.renarrateConfirmation
import dk.perspektiva.ttsroad.data.renarrateSubtitle
import dk.perspektiva.ttsroad.data.renarrateWarning
import dk.perspektiva.ttsroad.data.SyncDirection
import dk.perspektiva.ttsroad.data.SyncMode
import dk.perspektiva.ttsroad.data.VoiceCatalogue
import dk.perspektiva.ttsroad.data.ImportScanResponse
import dk.perspektiva.ttsroad.data.InitialSync
import dk.perspektiva.ttsroad.data.importScanNote
import dk.perspektiva.ttsroad.data.AddFictionOptions
import dk.perspektiva.ttsroad.data.retainingKnownSources
import dk.perspektiva.ttsroad.data.retainingKnownTags
import dk.perspektiva.ttsroad.data.browseView
import dk.perspektiva.ttsroad.data.BrowseCatalogue
import dk.perspektiva.ttsroad.data.browseCandidates
import dk.perspektiva.ttsroad.data.hasBrowseEndings
import dk.perspektiva.ttsroad.data.SourceOption
import dk.perspektiva.ttsroad.data.availableSources
import dk.perspektiva.ttsroad.data.availableTags
import dk.perspektiva.ttsroad.data.BrowseSettings
import dk.perspektiva.ttsroad.data.BrowseScope
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.FictionUpdateRequest
import dk.perspektiva.ttsroad.data.HighlightGranularity
import dk.perspektiva.ttsroad.data.MetadataFieldAuthor
import dk.perspektiva.ttsroad.data.MetadataFieldCoverImageUrl
import dk.perspektiva.ttsroad.data.MetadataFieldDescription
import dk.perspektiva.ttsroad.data.MetadataFieldTags
import dk.perspektiva.ttsroad.data.MetadataFieldTitle
import dk.perspektiva.ttsroad.data.PickedEpub
import dk.perspektiva.ttsroad.data.QueueAdvanceResponse
import dk.perspektiva.ttsroad.data.QueueItem
import dk.perspektiva.ttsroad.data.QueueResponse
import dk.perspektiva.ttsroad.data.QueueWhenEmptyContinue
import dk.perspektiva.ttsroad.data.QueueWhenEmptyStop
import dk.perspektiva.ttsroad.data.sanitizeQueueWhenEmpty
import dk.perspektiva.ttsroad.data.fictionMetadataPatch
import dk.perspektiva.ttsroad.data.readPickedEpub
import dk.perspektiva.ttsroad.data.megabyteLabel
import dk.perspektiva.ttsroad.data.formatExpiresIn
import dk.perspektiva.ttsroad.data.formatServerTimestamp
import dk.perspektiva.ttsroad.data.FeedsResponse
import dk.perspektiva.ttsroad.data.LibraryFeed
import dk.perspektiva.ttsroad.data.MaintenanceResponse
import dk.perspektiva.ttsroad.data.PollScope
import dk.perspektiva.ttsroad.data.pollConfirmation
import dk.perspektiva.ttsroad.data.MobileVoice
import dk.perspektiva.ttsroad.data.PronunciationReport
import dk.perspektiva.ttsroad.data.ReadAlongDocument
import dk.perspektiva.ttsroad.data.ReadAlongHighlight
import dk.perspektiva.ttsroad.data.ReaderFontScales
import dk.perspektiva.ttsroad.data.ReaderLineHeights
import dk.perspektiva.ttsroad.data.ReaderPrefs
import dk.perspektiva.ttsroad.data.ReaderTheme
import dk.perspektiva.ttsroad.data.SearchGroup
import dk.perspektiva.ttsroad.data.SearchHit
import dk.perspektiva.ttsroad.data.SearchResponse
import dk.perspektiva.ttsroad.data.DefaultSkipIntervalMs
import dk.perspektiva.ttsroad.data.DefaultSkipSilence
import dk.perspektiva.ttsroad.data.DownloadPrefs
import dk.perspektiva.ttsroad.data.StreamingCacheChoices
import dk.perspektiva.ttsroad.data.StreamingCacheUnlimited
import dk.perspektiva.ttsroad.data.KeepAheadChoices
import dk.perspektiva.ttsroad.data.PlaybackPreferences
import dk.perspektiva.ttsroad.data.PlaybackPrefs
import dk.perspektiva.ttsroad.data.readableTextDefault
import dk.perspektiva.ttsroad.ui.LocalReadableText
import dk.perspektiva.ttsroad.data.PreferenceScope
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.SignOutStep
import dk.perspektiva.ttsroad.data.signOut
import dk.perspektiva.ttsroad.data.unsyncedSignOutMessage
import dk.perspektiva.ttsroad.data.SkipIntervalOptionsMs
import dk.perspektiva.ttsroad.data.SleepTimerDefaultOptions
import dk.perspektiva.ttsroad.data.SleepAutoArmEndHour
import dk.perspektiva.ttsroad.data.SleepAutoArmOptions
import dk.perspektiva.ttsroad.data.TextSpan
import dk.perspektiva.ttsroad.data.VolumeBoost
import dk.perspektiva.ttsroad.data.formatReaderFontScale
import dk.perspektiva.ttsroad.data.formatReaderLineHeight
import dk.perspektiva.ttsroad.data.formatSkipInterval
import dk.perspektiva.ttsroad.data.readAlongAvailability
import dk.perspektiva.ttsroad.data.readerAutoScrollOffsetPx
import dk.perspektiva.ttsroad.data.readerFollowScrollDelta
import dk.perspektiva.ttsroad.data.ReaderScreenOnGraceMs
import dk.perspektiva.ttsroad.data.shouldKeepReaderScreenOn
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.allChapterIds
import dk.perspektiva.ttsroad.data.idsNeedingMark
import dk.perspektiva.ttsroad.data.audiobookExportEncoderNote
import dk.perspektiva.ttsroad.data.audiobookExportRows
import dk.perspektiva.ttsroad.data.canReadServerLogs
import dk.perspektiva.ttsroad.data.canPickVoice
import dk.perspektiva.ttsroad.data.chapterIdsBefore
import dk.perspektiva.ttsroad.data.chapterIdsFrom
import dk.perspektiva.ttsroad.data.chapterIdsInRange
import dk.perspektiva.ttsroad.data.chapterNumberText
import dk.perspektiva.ttsroad.data.parseChapterNumber
import dk.perspektiva.ttsroad.data.chapterRowKeys
import dk.perspektiva.ttsroad.data.chapterView
import dk.perspektiva.ttsroad.data.fictionNarrationPatch
import dk.perspektiva.ttsroad.data.sortedForBrowsing
import dk.perspektiva.ttsroad.data.voiceChangeConsequence
import dk.perspektiva.ttsroad.data.voiceRateProblem
import dk.perspektiva.ttsroad.data.withNarration
import dk.perspektiva.ttsroad.download.ChapterDownloadState
import dk.perspektiva.ttsroad.download.fictionDownloadSummary
import dk.perspektiva.ttsroad.download.formatStorageSize
import dk.perspektiva.ttsroad.download.chapterIn
import dk.perspektiva.ttsroad.download.offlineListening
import dk.perspektiva.ttsroad.download.offlineStartIn
import dk.perspektiva.ttsroad.download.streamingCacheChoiceLabel
import dk.perspektiva.ttsroad.media.PronunciationReportOutcome
import dk.perspektiva.ttsroad.media.pronunciationReportOutcomeFor
import dk.perspektiva.ttsroad.media.pronunciationWordAt
import dk.perspektiva.ttsroad.media.TtsRoadMediaIds
import dk.perspektiva.ttsroad.nav.SettingsCategory
import dk.perspektiva.ttsroad.nav.AppScreen
import dk.perspektiva.ttsroad.nav.AppRoot
import dk.perspektiva.ttsroad.nav.activeRoot
import dk.perspektiva.ttsroad.nav.navigateTo
import dk.perspektiva.ttsroad.nav.openPlayingBook
import dk.perspektiva.ttsroad.nav.popScreen
import dk.perspektiva.ttsroad.nav.readerFollowTarget
import dk.perspektiva.ttsroad.nav.replaceTop
import dk.perspektiva.ttsroad.nav.navigationAccount
import dk.perspektiva.ttsroad.nav.rememberNavigationStack
import dk.perspektiva.ttsroad.nav.rootBackStack
import dk.perspektiva.ttsroad.nav.saveKey
import dk.perspektiva.ttsroad.nav.switchToRoot
import dk.perspektiva.ttsroad.nav.withFiction
import dk.perspektiva.ttsroad.player.fictionListeningSummary
import dk.perspektiva.ttsroad.player.jumpBackAndOffer
import dk.perspektiva.ttsroad.player.SleepCompletion
import dk.perspektiva.ttsroad.player.jumpBackOptions
import dk.perspektiva.ttsroad.player.excerptAt
import dk.perspektiva.ttsroad.player.HistorySnapshot
import dk.perspektiva.ttsroad.player.jumpBackTo
import dk.perspektiva.ttsroad.player.reloadMoment
import dk.perspektiva.ttsroad.player.breadcrumbSnapshot
import dk.perspektiva.ttsroad.player.mergeBreadcrumbs
import dk.perspektiva.ttsroad.player.SleepTimeMatch
import dk.perspektiva.ttsroad.player.matchSleepTime
import dk.perspektiva.ttsroad.player.remainingMs
import dk.perspektiva.ttsroad.player.remainingMsAtSpeed
import dk.perspektiva.ttsroad.player.BookmarkMarker
import dk.perspektiva.ttsroad.player.bookmarkMarkers
import dk.perspektiva.ttsroad.player.markerAt
import dk.perspektiva.ttsroad.player.PlaybackController
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.player.queueRows
import dk.perspektiva.ttsroad.player.SleepTimerController
import dk.perspektiva.ttsroad.player.SleepTimerMode
import dk.perspektiva.ttsroad.player.SleepTimerState
import dk.perspektiva.ttsroad.ui.AarisActionRow
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisChoiceRow
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.AarisPalette
import dk.perspektiva.ttsroad.ui.AarisTag
import dk.perspektiva.ttsroad.ui.ErrorDetails
import dk.perspektiva.ttsroad.ui.ErrorLine
import dk.perspektiva.ttsroad.ui.lastErrorDetailsFor
import dk.perspektiva.ttsroad.ui.MetaHeading
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.SectionHeader
import dk.perspektiva.ttsroad.ui.ReaderPalette
import dk.perspektiva.ttsroad.ui.readerPalette
import kotlin.math.roundToInt
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import dk.perspektiva.ttsroad.core.LastError
import dk.perspektiva.ttsroad.core.diagnosticsReport
import dk.perspektiva.ttsroad.ui.copyToClipboard
import dk.perspektiva.ttsroad.update.installedSignerDigests
import dk.perspektiva.ttsroad.update.UpdatePreferences
import dk.perspektiva.ttsroad.update.UpdateState
import dk.perspektiva.ttsroad.update.shouldAnnounceUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Server the user signed in to, so cover URLs built from the backend's BASE_URL can be pointed at
 * the address the phone can actually reach. See [ServerUrls.rewriteHost].
 */
// Internal rather than private: the cover viewer lives in its own file and resolves cover
// addresses against the same server every other cover on screen does.
internal val LocalServerUrl = staticCompositionLocalOf { "" }

class MainActivity : ComponentActivity() {
    // Notification taps that arrive while the activity is already running come through
    // onNewIntent, so they are relayed to the composition rather than read from the start intent.
    private val openPlayerRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val notificationRoutes by lazy { ViewModelProvider(this)[NotificationRouteOwner::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Let the current palette extend behind both system bars, including on phones
        // that still default to opaque bars. Both palettes need light system icons.
        val systemBars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = systemBars, navigationBarStyle = systemBars)
        // Pick up any download that was still running when the app was last killed. Done from the
        // activity because the process is in the foreground here, so starting the service is allowed.
        ServiceLocator.offlineDownloads(this).resumeUnfinished()
        val startOnPlayer = consumeOpenPlayer(intent)
        notificationRoutes.accept(intent)
        // A restore after process death hands back the original SEND intent: consuming it in-process
        // does not survive that, and accepting it again would reopen the add sheet for an old share.
        if (savedInstanceState == null) acceptShare(intent)
        val tokenStore = ServiceLocator.tokenStore(this)
        val recoveryCodesOwner = recoveryCodesOwner(
            repository = ServiceLocator.repository(this),
            sessions = tokenStore.session,
            currentSession = tokenStore::current,
        )
        val playbackPreferences = ServiceLocator.playbackPreferences(this)
        setContent {
            val nightMode by remember { playbackPreferences.prefs.map { it.nightMode }.distinctUntilChanged() }
                .collectAsStateWithLifecycle(initialValue = AarisColor.palette == AarisPalette.Night)
            // Set from an effect, not during composition: the palette is snapshot state every token
            // read observes, and flipping it is what recomposes the whole UI into the night colours.
            LaunchedEffect(nightMode) {
                AarisColor.palette = if (nightMode) AarisPalette.Night else AarisPalette.Standard
            }
            val readableText by remember {
                playbackPreferences.prefs.map { it.readableText }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = PlaybackPreferences.lastKnownReadableText)
            TtsRoadTheme(
                readableText = readableTextDefault(readableText, LocalDensity.current.fontScale),
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = AarisColor.Bg,
                ) {
                    CompositionLocalProvider(LocalRecoveryCodesOwner provides recoveryCodesOwner) {
                        TtsRoadApp(
                            startOnPlayer = startOnPlayer,
                            openPlayerRequests = openPlayerRequests,
                            notificationRoutes = notificationRoutes,
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ServiceLocator.playbackHistory(this).trimExpired()
        val downloads = ServiceLocator.offlineDownloads(this)
        downloads.retryPendingKeepAheadRelease()
        downloads.retryPendingIdentityMigration()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (consumeOpenPlayer(intent)) openPlayerRequests.tryEmit(Unit)
        notificationRoutes.accept(intent)
        acceptShare(intent)
    }

    /** A link shared in waits in [SharedFictionInbox]; TtsRoadApp routes it once it can (#347). */
    private fun acceptShare(intent: Intent?) {
        when (val shared = consumeSharedFictionLink(intent)) {
            is SharedFictionLink.Link -> SharedFictionInbox.offer(shared.url)
            SharedFictionLink.NotALink ->
                Toast.makeText(this, SharedNotALinkMessage, Toast.LENGTH_LONG).show()
            null -> Unit
        }
    }

    companion object {
        private const val EXTRA_OPEN_PLAYER = "dk.perspektiva.ttsroad.extra.OPEN_PLAYER"

        /** Start intent used by the media session so a notification tap lands on the player. */
        fun playerIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_OPEN_PLAYER, true)

        // Read once and clear, so an activity recreation (rotation, theme change) does not bounce
        // the user back to the player after they have navigated away.
        @VisibleForTesting
        internal fun consumeOpenPlayer(intent: Intent?): Boolean {
            if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) != true) return false
            intent.removeExtra(EXTRA_OPEN_PLAYER)
            return true
        }
    }
}

@Composable
private fun TtsRoadApp(
    startOnPlayer: Boolean = false,
    openPlayerRequests: Flow<Unit> = emptyFlow(),
    notificationRoutes: NotificationRouteOwner,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokenStore = remember { ServiceLocator.tokenStore(context) }
    val repository = remember { ServiceLocator.repository(context) }
    val accountPreferenceSync = remember { ServiceLocator.accountPreferenceSync(context) }
    val playbackController = remember { ServiceLocator.playbackController(context) }
    val updateManager = remember { ServiceLocator.updateManager() }
    val updateState by updateManager.state.collectAsStateWithLifecycle()
    val recoveryCodesOwner = LocalRecoveryCodesOwner.current
    val recoveryCodesState by recoveryCodesOwner.state.collectAsStateWithLifecycle()
    var discoveryFinished by remember { mutableStateOf(false) }
    var openPlayerPending by rememberSaveable { mutableStateOf(startOnPlayer) }

    // Denial is not an error path: playback still works, and Settings explains what is missing.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    // The app explains first and the system asks second (#364); see NotificationRationale.kt.
    var notificationRationaleOpen by remember { mutableStateOf(false) }

    val session = resolvedSession(
        sessionFlow = remember(tokenStore) { SharedFictionInbox.trackSessions(tokenStore.session) },
        onSignedIn = {
            // Ask what this server supports before the library renders, so optional affordances are
            // gated by the time there is anything to gate. Never throws; an older or unreachable
            // server resolves to the baseline and the ordinary flow continues.
            repository.refreshCurrentCapabilities()
            discoveryFinished = true
            // Strictly after discovery: the preferences client is gated on the capability, so
            // pulling first would always see it false and skip. Adopts only what the account holds
            // and this phone does not, and answers null rather than throwing on an older server.
            val waitForDiscovery = !repository.currentCapabilitiesResolved.value
            if (!waitForDiscovery) accountPreferenceSync.pull()
            if (!repository.currentSession().isLoggedIn) return@resolvedSession
            playbackController.connect()
            // Offer once playback becomes possible, with the app's own explanation in front of the
            // system prompt rather than the bare prompt on its own.
            if (shouldOfferNotificationRationale(
                    needsPermission = needsNotificationPermission(context),
                    answeredBefore = NotificationRationalePrefs.answered(context),
                )
            ) {
                notificationRationaleOpen = true
            }
            // An offline launch can still play downloads. Reconcile this listener's edits as
            // soon as discovery recovers. Signing out cancels the enclosing session effect.
            if (waitForDiscovery) {
                repository.currentCapabilitiesResolved.first { it }
                accountPreferenceSync.pull()
            }
        },
        onSignedOut = {
            discoveryFinished = false
            playbackController.stop()
            playbackController.release()
            // The cache outlives the composition, so signing out has to empty it explicitly —
            // otherwise the next account is shown the previous one's library.
            ServiceLocator.libraryCache(context).clear()
            // The offline progress backlog is deliberately not cleared here: this also runs when a
            // 401 ends the session, and that backlog is owner-stamped and flushes on re-login to
            // the same account. Explicit logout and a different-account login drop it (#311).
        },
    )

    var backStack by rememberNavigationStack(session)

    LaunchedEffect(openPlayerRequests) {
        openPlayerRequests.collect { openPlayerPending = true }
    }

    // The stored session loads asynchronously, so a notification tap can land before isLoggedIn is
    // known. Holding the request until then keeps the reset above from swallowing it.
    LaunchedEffect(openPlayerPending, session?.isLoggedIn) {
        if (openPlayerPending && session?.isLoggedIn == true) {
            backStack = backStack.navigateTo(AppScreen.Player)
            openPlayerPending = false
        }
    }

    val notificationCapabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    val notificationCapabilitiesResolved by repository.currentCapabilitiesResolved.collectAsStateWithLifecycle()
    NotificationRouting(
        owner = notificationRoutes,
        session = session,
        capabilities = notificationCapabilities,
        capabilitiesResolved = notificationCapabilitiesResolved,
        currentSession = tokenStore::current,
        play = play@{ route, owner ->
            suspend fun allowed(): Boolean {
                val current = tokenStore.current()
                return current.isSameSession(owner) && canUseChapterNotifications(
                    repository.currentCapabilities.value, current, repository.currentCapabilitiesResolved.value,
                )
            }
            val live = currentAlertTargets(
                route, { repository.chapterNotifications(it, owner = owner) }, ::allowed,
            ) ?: return@play false
            val notifier = NewChapterNotifier(context.applicationContext)
            notifier.removeNotices(owner, (route.targets - live.toSet()).mapTo(mutableSetOf()) { it.noticeId })
            if (live.isEmpty()) return@play false
            playNotificationChapter(
                route = route.copy(targets = live),
                session = owner,
                load = { repository.chapters(it, playableOnly = true, asSession = owner) },
                stillAllowed = ::allowed,
                playQueue = { response, chapterId ->
                    val played = playbackController.playQueue(
                        response.chapters, chapterId, response.fiction, expectedSession = owner,
                    )
                    if (played && allowed()) {
                        notifier.removeNotices(
                            owner, live.filter { it.chapterId == chapterId }.mapTo(mutableSetOf()) { it.noticeId },
                        )
                    }
                    played
                },
            )
        },
        navigate = { backStack = backStack.navigateTo(it) },
        retryDiscovery = {
            repository.refreshCurrentCapabilities(forceRefresh = true)
            repository.currentCapabilitiesResolved.value
        },
    )
    // A fiction shared in from the browser (#347): straight to Browse and the add sheet when this
    // account can add one, held through sign-in when nobody is signed in yet.
    val sharedLink by SharedFictionInbox.pending.collectAsStateWithLifecycle()
    // A cold online share waits for the initial probe and opens as usual. A failed probe, or
    // choosing a different destination meanwhile, leaves a visible action for explicit resumption.
    val receivedAt = remember(sharedLink, session?.isLoggedIn) { backStack.last().saveKey }
    LaunchedEffect(
        sharedLink,
        discoveryFinished && !notificationCapabilitiesResolved,
        session?.isLoggedIn,
        session?.isAdmin,
        notificationCapabilitiesResolved,
        notificationCapabilities.fictionManagement,
    ) {
        val url = sharedLink ?: return@LaunchedEffect
        val action = sharedLinkAction(
            link = SharedFictionLink.Link(url),
            signedIn = session?.isLoggedIn == true,
            capabilitiesResolved = notificationCapabilitiesResolved,
            isAdmin = session?.isAdmin == true,
            canAddByUrl = notificationCapabilities.fictionManagement,
            discoveryFinished = discoveryFinished,
            interruptsTask = backStack.last().shareWouldInterrupt(receivedAt),
        )
        when (action) {
            SharedLinkAction.WaitForSignIn -> if (session != null) {
                Toast.makeText(context, SharedSignInFirstMessage, Toast.LENGTH_LONG).show()
            }

            SharedLinkAction.OpenAddSheet -> backStack = backStack.switchToRoot(AppRoot.Browse)

            SharedLinkAction.CannotAdd -> {
                SharedFictionInbox.clear()
                Toast.makeText(context, SharedCannotAddMessage, Toast.LENGTH_LONG).show()
            }

            SharedLinkAction.DeferUntilResumed -> SharedFictionInbox.defer(url)
            SharedLinkAction.WaitForServer -> Unit
            SharedLinkAction.NotALink -> Unit
        }
    }
    val newChapters = rememberNewChapters(
        repository, session, notificationCapabilities, tokenStore::current,
        notificationCapabilitiesResolved, notificationRoutes.lifetime,
    )
    LaunchedEffect(notificationCapabilities, notificationCapabilitiesResolved, session?.isLoggedIn) {
        if (session != null && notificationCapabilitiesResolved && !canUseChapterNotifications(notificationCapabilities, session, notificationCapabilitiesResolved)) {
            backStack = backStack.filterNot { it == AppScreen.NewChapters || it is AppScreen.NewChapterBook }.ifEmpty { rootBackStack }
        }
    }

    // Quietly check GitHub Releases for a newer build once per launch — unless turned off in
    // Settings (#369). A skipped or snoozed version is still found, but only Settings mentions it.
    LaunchedEffect(Unit) {
        val choices = UpdatePreferences.read(context)
        if (choices.autoCheck) {
            updateManager.check(BuildConfig.VERSION_NAME) { version ->
                shouldAnnounceUpdate(version, choices, System.currentTimeMillis())
            }
        }
    }

    CompositionLocalProvider(LocalServerUrl provides session?.serverUrl.orEmpty()) {
        when {
            session == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                RoadMark(Modifier.size(108.dp))
            }
            !session.isLoggedIn -> LoginScreen(repository = repository, session = session)
            else -> MainScaffold(
                session = session,
                screen = backStack.last(),
                selectedRoot = backStack.activeRoot,
                canGoBack = backStack.size > 1,
                onScreenChange = { backStack = backStack.navigateTo(it) },
                onShowPlayingBook = { backStack = backStack.openPlayingBook(it) },
                onRootChange = {
                    backStack = if (it == AppRoot.Settings) {
                        backStack.navigateTo(AppScreen.Settings)
                    } else {
                        backStack.switchToRoot(it)
                    }
                },
                onReplaceScreen = { backStack = backStack.replaceTop(it) },
                // A fiction rides *in* the stack, so an edit has to be written back into every entry
                // holding it — otherwise the screen under the editor, and the top bar that reads its
                // title, keep showing what the source used to say. The queue holds a third copy, in
                // the items it was built from, and the player is drawn from that one (#568).
                onFictionUpdated = {
                    backStack = backStack.withFiction(it)
                    playbackController.adoptFictionEdit(it)
                },
                onFictionRestored = { backStack = backStack.withFiction(it) },
                discoveryFinished = discoveryFinished,
                onBack = { backStack = backStack.popScreen() },
                repository = repository,
                playbackController = playbackController,
                newChapters = newChapters,
            )
        }
        if (session != null && recoveryCodesState.codes.isNotEmpty() && recoveryCodesOwner.owns(session)) {
            RecoveryCodesDialog(recoveryCodesOwner)
        }
        if (notificationRationaleOpen && session?.isLoggedIn == true) {
            NotificationRationaleDialog(
                onAllow = {
                    notificationRationaleOpen = false
                    NotificationRationalePrefs.markAnswered(context)
                    notificationPermissionLauncher.launch(PostNotificationsPermission)
                },
                onNotNow = {
                    notificationRationaleOpen = false
                    NotificationRationalePrefs.markAnswered(context)
                },
            )
        }
    }

    UpdateOverlay(
        state = updateState,
        onDownload = { release -> updateManager.downloadAndInstall(context, release) },
        onDismiss = { updateManager.dismiss() },
        onLater = {
            UpdatePreferences.snooze(context)
            updateManager.dismiss()
        },
        onSkip = { release ->
            UpdatePreferences.skip(context, release.versionName)
            updateManager.dismiss()
        },
        canInstallPackages = { context.packageManager.canRequestPackageInstalls() },
    )
}

@Composable
internal fun resolvedSession(
    sessionFlow: Flow<SessionState>,
    onSignedIn: suspend () -> Unit,
    onSignedOut: () -> Unit,
): SessionState? {
    val nullableSessionFlow = remember(sessionFlow) { sessionFlow.map<SessionState, SessionState?> { it } }
    val session by nullableSessionFlow.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(session?.isLoggedIn) {
        when (session?.isLoggedIn) {
            true -> onSignedIn()
            false -> onSignedOut()
            null -> Unit
        }
    }
    return session
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainScaffold(
    session: SessionState,
    screen: AppScreen,
    selectedRoot: AppRoot,
    canGoBack: Boolean,
    onScreenChange: (AppScreen) -> Unit,
    onRootChange: (AppRoot) -> Unit,
    onReplaceScreen: (AppScreen) -> Unit,
    /** Rewrite the stack around an edited fiction, without navigating anywhere. */
    onFictionUpdated: (FictionSummary) -> Unit,
    onBack: () -> Unit,
    repository: TtsRoadRepository,
    playbackController: PlaybackController,
    newChapters: NewChaptersState,
    onFictionRestored: (FictionSummary) -> Unit = onFictionUpdated,
    onShowPlayingBook: (AppScreen.Fiction) -> Unit = { onScreenChange(it) },
    discoveryFinished: Boolean = true,
) {
    val context = LocalContext.current
    suspend fun playSavedMoment(target: HistorySnapshot): String? {
        val error = jumpToSnapshot(context, target, playbackController, repository, session)
        if (error == null && session.isSameSession(repository.currentSession())) onScreenChange(AppScreen.Player)
        return error
    }
    // Chapters playback went on to finish after the moment just jumped back to, by fiction (#342).
    // Held here rather than by the player so it outlives a trip away from the player and back:
    // the jump-back sheet raises it and the player answers it whenever it is next on screen
    // (#484). Sign-out leaves the scaffold, so no other account inherits it.
    var playedAfterJump by remember(session.navigationAccount) {
        mutableStateOf<List<SleepCompletion>>(emptyList())
    }
    // Saved UI state (scroll offsets, search text) is kept per stack entry, so returning to a
    // screen lands where it was left. Dropping an entry drops its state with it.
    // The launcher keys and editor drafts belong to this login. Keep the current scaffold
    // through a password rotation, but reject another login's saved registry after recreation.
    val owner = remember(session.navigationAccount) { notificationSessionKey(session) }
    val stateHolder = androidx.compose.runtime.key(owner) { rememberSaveableStateHolder() }
    // Back from a book returns to its list. Leaving Browse ends the opt-in for this visit.
    var stoppedBrowse by rememberSaveable(owner, stateSaver = StoppedBrowseState.saver(owner)) {
        mutableStateOf(StoppedBrowseState())
    }
    val popBackStack = {
        if (screen == AppScreen.Fictions) stoppedBrowse = StoppedBrowseState()
        // During restoration, the editor has not mounted yet and its saved draft may be the
        // only copy. Keep it for this account if the listener leaves while the book is loading.
        if (screen !is AppScreen.FictionEdit || !screen.reload) stateHolder.removeState(screen.saveKey)
        onBack()
    }
    // Same bookkeeping as popping: the entry being replaced is gone for good, so its saved state
    // goes with it. An overnight listen re-targets the reader once a chapter, and without this
    // every chapter it passed through would keep a scroll offset nothing can ever restore.
    val replaceScreen = { next: AppScreen ->
        stateHolder.removeState(screen.saveKey)
        onReplaceScreen(next)
    }
    val editorExit = remember(screen.saveKey) { EditorExit() }
    val requestBack: () -> Unit = { editorExit.request(popBackStack) }
    fun openDestination(navigate: () -> Unit) {
        if (screen is AppScreen.FictionEdit) {
            editorExit.request {
                // Remove the draft before an alternate destination is pushed. Otherwise backing
                // out of the player can resurrect the text the listener just chose to discard.
                popBackStack()
                navigate()
            }
        } else {
            navigate()
        }
    }
    BackHandler(enabled = canGoBack, onBack = requestBack)
    val scaffoldCapabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    val scaffoldCapabilitiesResolved by repository.currentCapabilitiesResolved.collectAsStateWithLifecycle()
    val playerState by playbackController.state.collectAsStateWithLifecycle()
    val preferences = remember { ServiceLocator.playbackPreferences(context) }
    val skipIntervalMs by remember(preferences) {
        preferences.prefs.map { it.skipIntervalMs }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = DefaultSkipIntervalMs)
    val title = when (screen) {
        is AppScreen.Fiction -> "Book details"
        is AppScreen.FictionEdit -> "Edit details"
        AppScreen.Library -> session.serverName
        AppScreen.Fictions -> "Browse books"
        AppScreen.Listening -> "Listening"
        AppScreen.Player -> "Now playing"
        is AppScreen.Reader -> "Reader"
        AppScreen.Settings -> "Settings"
        is AppScreen.SettingsDetail -> screen.category.title
        AppScreen.Devices -> "Device sessions"
        AppScreen.Bookmarks -> "Bookmarks"
        AppScreen.PronunciationReports -> "Pronunciation"
        AppScreen.Queue -> "Up next"
        AppScreen.Stats -> "Listening stats"
        AppScreen.Wrapped -> "Wrapped"
        AppScreen.Logs -> "Server log"
        AppScreen.NewChapters -> "New chapters"
        is AppScreen.NewChapterBook -> "Book updates"
    }

    val openPlayingBook: (() -> Unit)? = playerState.fictionId?.takeIf { it > 0 }?.let { id ->
        { onShowPlayingBook(AppScreen.Fiction(FictionSummary(id, playerState.fictionTitle.orEmpty()), reload = true)) }
    }
    val openGapBook = openPlayingBook?.takeIf { playerState.offlineGapChapterId != null }

    RoadScaffold(
        title = title,
        home = screen == AppScreen.Library,
        canGoBack = canGoBack,
        onBack = requestBack,
        selected = selectedRoot,
        onSelect = { root ->
            openDestination {
                if (root != AppRoot.Browse) {
                    // The regular grid keeps its anchor across tabs. Keep its matching query too.
                    stoppedBrowse = StoppedBrowseState(regular = stoppedBrowse.regular)
                }
                if (root == AppRoot.Browse && screen == AppScreen.Fictions) {
                    stoppedBrowse.returnToTop.tryEmit(Unit)
                } else {
                    onRootChange(root)
                }
            }
        },
        pendingShare = {
            DeferredShareBanner(
                resolved = scaffoldCapabilitiesResolved,
                canAdd = session.isAdmin && scaffoldCapabilities.fictionManagement,
                retry = { repository.refreshCurrentCapabilities(forceRefresh = true) },
                onResume = { resume -> openDestination(resume) },
            )
        },
        // Only playable chapters, across all pages.
        readyChapters = newChapters.ready,
        onOpenNewChapters = if (screen == AppScreen.Library &&
            canUseChapterNotifications(scaffoldCapabilities, session, scaffoldCapabilitiesResolved)
        ) {
            { onScreenChange(AppScreen.NewChapters) }
        } else {
            null
        },
        miniPlayer = if (playerState.hasMedia && screen != AppScreen.Player) {
            { inline ->
                MiniPlayerContent(
                    state = playerState,
                    skipIntervalMs = skipIntervalMs,
                    inline = inline,
                    onExpand = { openDestination { onScreenChange(AppScreen.Player) } },
                    onSkipBack = { playbackController.skipBy(-skipIntervalMs) },
                    onTogglePlayPause = playbackController::togglePlayPause,
                    onRetry = playbackController::retry,
                    onOpenGapBook = openGapBook
                        ?.takeUnless { screen is AppScreen.Fiction && screen.fiction.id == playerState.fictionId }
                        ?.let { open -> { openDestination(open) } },
                )
            }
        } else {
            null
        },
    ) { padding ->
        val restoreId = when (screen) {
            is AppScreen.Fiction -> screen.fiction.id.takeIf { screen.reload }
            is AppScreen.FictionEdit -> screen.fiction.id.takeIf { screen.reload }
            else -> null
        }
        if (restoreId != null) {
            RestoreBook(padding, restoreId, discoveryFinished, onFictionRestored)
            return@RoadScaffold
        }
        stateHolder.SaveableStateProvider(screen.saveKey) {
            when (screen) {
                AppScreen.Library -> LibraryScreen(
                    padding = padding,
                    playbackController = playbackController,
                    onOpenFiction = { onScreenChange(AppScreen.Fiction(it)) },
                    onOpenPlayer = { onScreenChange(AppScreen.Player) },
                    onBrowseFictions = { onRootChange(AppRoot.Browse) },
                )

                AppScreen.Fictions -> FictionsScreen(
                    padding = padding,
                    repository = repository,
                    importSession = session,
                    stoppedBrowse = stoppedBrowse,
                    // Presentation only. The server enforces admin on every one of these routes;
                    // hiding the control just stops offering a button that would 403.
                    isAdmin = session.isAdmin,
                    onOpenFiction = { onScreenChange(AppScreen.Fiction(it)) },
                    onOpenReader = { onScreenChange(it) },
                )

                AppScreen.Listening -> ListeningScreen(
                    padding = padding,
                    session = session,
                    repository = repository,
                    playerState = playerState,
                    onOpenFiction = { onScreenChange(AppScreen.Fiction(it)) },
                    onOpenPlayer = { onScreenChange(AppScreen.Player) },
                    onOpenBookmarks = { onScreenChange(AppScreen.Bookmarks) },
                    onOpenPronunciationReports = {
                        onScreenChange(AppScreen.PronunciationReports)
                    },
                    onOpenQueue = { onScreenChange(AppScreen.Queue) },
                    onOpenStats = { onScreenChange(AppScreen.Stats) },
                    onOpenLogs = { onScreenChange(AppScreen.Logs) },
                    onOpenNewChapters = { onScreenChange(AppScreen.NewChapters) },
                    unreadNewChapters = newChapters.unread,
                    readyNewChapters = newChapters.ready,
                    updateBooks = remember(newChapters.rows) {
                        newChapters.rows.asSequence().map { it.fiction }.distinctBy { it.id }.take(3).toList()
                    },
                )

                is AppScreen.Fiction -> FictionScreen(
                    padding = padding,
                    fiction = screen.fiction,
                    session = session,
                    onBookNoticesChanged = {
                        val ids = newChapters.rows.filter { it.fiction.id == screen.fiction.id }.mapTo(mutableSetOf()) { it.id }
                        newChapters.removeNotices(ids)
                        NewChapterNotifier(context).removeNotices(session, ids, fictionId = screen.fiction.id)
                        newChapters.refreshRequest++
                    },
                    onPlayMoment = ::playSavedMoment,
                    repository = repository,
                    playbackController = playbackController,
                    isAdmin = session.isAdmin,
                    onOpenPlayer = { onScreenChange(AppScreen.Player) },
                    onOpenReader = { onScreenChange(it) },
                    onEditDetails = { onScreenChange(AppScreen.FictionEdit(it)) },
                    // A cover replaced from the book's own screen: the entry in the back stack
                    // carries the fiction, and the editor opens from that entry.
                    onFictionChanged = onFictionUpdated,
                    // The screen is about a fiction that no longer exists, so it cannot stay open.
                    onDeleted = popBackStack,
                )

                is AppScreen.FictionEdit -> FictionEditScreen(
                    padding = padding,
                    fiction = screen.fiction,
                    repository = repository,
                    isAdmin = session.isAdmin,
                    // Every accepted write lands here, cover uploads included, so the fiction
                    // screen behind the editor is already correct when the editor closes.
                    onFictionChanged = onFictionUpdated,
                    onDone = popBackStack,
                    exit = editorExit,
                    editorSession = session,
                )

                AppScreen.Player -> PlayerScreen(
                    padding = padding,
                    session = session,
                    repository = repository,
                    playerState = playerState,
                    playbackController = playbackController,
                    skipIntervalMs = skipIntervalMs,
                    onOpenReader = { onScreenChange(it) },
                    onOpenQueue = { onScreenChange(AppScreen.Queue) },
                    onOpenFiction = { onScreenChange(AppScreen.Fiction(it)) },
                    onOpenHome = { onRootChange(AppRoot.Home) },
                    playedAfterJump = playedAfterJump,
                    onOpenBook = openPlayingBook,
                    onUnmarkOffer = { playedAfterJump = it },
                )

                is AppScreen.Reader -> ReaderScreen(
                    padding = padding,
                    session = session,
                    screen = screen,
                    playerState = playerState,
                    playbackController = playbackController,
                    repository = repository,
                    // Replaces rather than pushes: the reader moving on with the audio is the same
                    // destination showing a later chapter, not somewhere the user navigated to.
                    onFollowChapter = replaceScreen,
                )

                AppScreen.Settings -> SettingsRootScreen(
                    padding = padding,
                    onOpenCategory = { onScreenChange(AppScreen.SettingsDetail(it)) },
                )

                is AppScreen.SettingsDetail -> SettingsScreen(
                    padding = padding,
                    session = session,
                    repository = repository,
                    category = screen.category,
                    onOpenDevices = { onScreenChange(AppScreen.Devices) },
                    onShelfCleared = {
                        newChapters.acceptPage(ChapterNotificationsResponse())
                        newChapters.refreshRequest++
                        NewChapterNotifier(context).clear()
                    },
                )

                AppScreen.Devices -> DevicesScreen(
                    padding = padding,
                    session = session,
                    repository = repository,
                )

                AppScreen.Bookmarks -> BookmarksScreen(
                    padding = padding,
                    onPlay = ::playSavedMoment,
                    repository = repository,
                    session = session,
                    onOpenReader = { onScreenChange(it) },
                )

                AppScreen.PronunciationReports -> PronunciationReportsScreen(
                    padding = padding,
                    onPlay = ::playSavedMoment,
                    repository = repository,
                    session = session,
                    onOpenReader = { onScreenChange(it) },
                )

                AppScreen.Queue -> QueueScreen(
                    padding = padding,
                    session = session,
                    repository = repository,
                    playbackController = playbackController,
                    onOpenPlayer = { onScreenChange(AppScreen.Player) },
                )

                AppScreen.Stats -> ListeningStatsScreen(
                    padding = padding,
                    repository = repository,
                    onOpenWrapped = { onScreenChange(AppScreen.Wrapped) },
                )

                AppScreen.Wrapped -> WrappedScreen(
                    padding = padding,
                    repository = repository,
                    username = session.username,
                    onOpenFiction = { fictionId ->
                        // Fetched, as a new-chapter notice is: the recap names a book, it does
                        // not carry the FictionSummary every screen downstream expects.
                        val resp = repository.chapters(fictionId, playableOnly = false)
                        onScreenChange(AppScreen.Fiction(resp.fiction))
                    },
                )

                AppScreen.Logs -> ServerLogsScreen(
                    padding = padding,
                    session = session,
                    repository = repository,
                )

                AppScreen.NewChapters, is AppScreen.NewChapterBook -> if (canUseChapterNotifications(scaffoldCapabilities, session, scaffoldCapabilitiesResolved)) NewChaptersScreen(
                    padding = padding,
                    state = newChapters,
                    repository = repository,
                    owner = session,
                    selectedKey = (screen as? AppScreen.NewChapterBook)?.groupKey,
                    onSelectBook = { onScreenChange(AppScreen.NewChapterBook(it)) },
                    onOpenQueue = { onScreenChange(AppScreen.Queue) },
                    onPlay = { entries ->
                        val played = playNotificationChapters(
                            fictionId = entries.first().fiction.id,
                            chapterIds = entries.mapTo(mutableSetOf()) { it.chapter.id },
                            session = session,
                            load = { repository.chapters(it, playableOnly = true, asSession = session) },
                            stillAllowed = {
                                val current = ServiceLocator.tokenStore(context).current()
                                current.isSameSession(session) &&
                                    canUseChapterNotifications(repository.currentCapabilities.value, current, repository.currentCapabilitiesResolved.value)
                            },
                            playQueue = { response, chapterId ->
                                playbackController.playQueue(response.chapters, chapterId, response.fiction, expectedSession = session)
                            },
                        )
                        if (played) {
                            onScreenChange(AppScreen.Player)
                        } else {
                            error("That chapter can no longer be played")
                        }
                    },
                    onOpenFiction = { entry ->
                        // Fetched rather than synthesised from the notice: the payload carries
                        // enough to draw a row, deliberately not enough to be the FictionSummary
                        // every screen downstream expects.
                        val resp = repository.chapters(entry.fiction.id, playableOnly = false, asSession = session)
                        check(resp.fiction.id == entry.fiction.id) { "This book is no longer available." }
                        onScreenChange(AppScreen.Fiction(resp.fiction))
                    },
                ) else {
                    RestoreChapterNotices(padding, discoveryFinished && !scaffoldCapabilitiesResolved) {
                        repository.recoverDiscovery()
                    }
                }
            }
        }
    }
}

/** An offline start can restore this page before we know whether the server supports it. */
@Composable
internal fun RestoreChapterNotices(padding: PaddingValues, offline: Boolean, retry: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    if (!offline || checking) {
        LoadingPane(padding)
    } else {
        ErrorPane(
            padding = padding,
            message = "Reconnect to check for new chapters.",
            onRetry = {
                checking = true
                scope.launch {
                    try {
                        retry()
                    } finally {
                        checking = false
                    }
                }
            },
        )
    }
}

@Composable
internal fun LibraryScreen(
    padding: PaddingValues,
    playbackController: PlaybackController,
    onOpenFiction: (FictionSummary) -> Unit,
    onOpenPlayer: () -> Unit,
    onBrowseFictions: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val cache = remember { ServiceLocator.libraryCache(context) }
    val state by cache.library.collectAsStateWithLifecycle()
    val repository = remember { ServiceLocator.repository(context) }
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    var stoppedShelf by rememberSaveable { mutableStateOf<BookEnding?>(null) }

    // The shelf's order, shared with browse rather than stored separately. Someone who has chosen
    // "New chapters first" has chosen it for their books, not for one screen, and two independent
    // orders would mean picking it twice and being surprised on whichever was set first (#243).
    val browsePrefs = remember { ServiceLocator.browsePreferences(context) }
    // Null is the DataStore-loading placeholder. It must stay distinguishable from the genuine
    // default (`Title`): after process restoration, briefly treating it as a real change would
    // reset a saved rail position before the persisted order arrives.
    // `loaded` holds the stored order already when HOME comes back from a book (#560).
    val loadedSettings by browsePrefs.loaded.collectAsStateWithLifecycle()
    val settings = loadedSettings ?: BrowseSettings()
    var sortSheetOpen by rememberSaveable { mutableStateOf(false) }
    // Hoisted out of the rail so the reorder effect below can reach it. The applied sort is saved
    // beside the position: opening a fiction removes this screen from composition, and returning
    // must not mistake that re-entry for a new order and throw away the restored rail position.
    val fictionRailState = rememberLazyListState()
    var appliedHomeSort by rememberSaveable { mutableStateOf<String?>(null) }

    // Loads once; returning to this screen shows what was already there instead of a spinner.
    LaunchedEffect(Unit) { cache.ensureLibrary() }

    val library = state.value
    when {
        library == null && state.isInitialLoad -> LoadingPane(padding)
        library == null -> ErrorPane(
            padding = padding,
            message = state.error ?: "Could not load library",
            details = state.errorDetails,
            onRetry = cache::refreshLibrary,
        )

        // As on BROWSE: the book rail is never laid out in the default order while the stored one
        // is still being read, or its restored position lands on the wrong book (#560).
        loadedSettings == null -> LoadingPane(padding)

        else -> {
            val fictionForChapter: (ChapterSummary) -> FictionSummary? = { chapter ->
                chapter.fiction ?: library.fictions.firstOrNull { it.id == chapter.resolvedFictionId }
            }
            // Ordered only. Browse's tag, source and scope filters deliberately do not come with
            // it: this rail is the shelf, and a home screen that can hide most of itself behind a
            // filter set last week — with the control two taps away in a sheet — is how a library
            // comes to look like it lost books. Narrowing stays where it can be seen.
            val sortedFictions = remember(library.fictions, settings.sort) {
                library.fictions.sortedForBrowsing(settings.sort)
            }
            // A genuinely new order has to be read from its beginning. Re-entering this screen is
            // not one: SaveableStateProvider restores both this marker and the rail position after
            // a fiction detail, so returning to HOME does not jump a reader back to the first tile.
            LaunchedEffect(loadedSettings?.sort) {
                val next = loadedSettings?.sort?.name ?: return@LaunchedEffect
                if (appliedHomeSort != null && appliedHomeSort != next) fictionRailState.scrollToItem(0)
                appliedHomeSort = next
            }

            RefreshablePane(
                padding = padding,
                isRefreshing = state.isRefreshing,
                error = state.error,
                errorDetails = state.errorDetails,
                onRefresh = cache::refreshLibrary,
            ) {
                val shelfInset = Modifier.padding(horizontal = 16.dp)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    if (library.continueListening.isEmpty() && library.fictions.isEmpty() && library.recentChapters.isEmpty()) {
                        item(key = "welcome") {
                            Box(shelfInset) { EmptyLibrary(onBrowse = onBrowseFictions) }
                        }
                    }
                    library.continueListening.firstOrNull()?.let { hero ->
                        item(key = "continue") {
                            val heroFiction = fictionForChapter(hero)
                            Column(shelfInset, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ShelfHeading("Continue listening", cache::refreshLibrary)
                                ContinueHero(
                                    chapter = hero,
                                    fiction = heroFiction,
                                    playback = playbackController.state,
                                    onOpenPlayer = onOpenPlayer,
                                    onOpenFiction = { heroFiction?.let(onOpenFiction) },
                                    onResume = {
                                        scope.launch {
                                            playbackController.play(hero, heroFiction)
                                            onOpenPlayer()
                                        }
                                    },
                                )
                                HomeOfflineListening(hero, playbackController, LocalServerUrl.current)
                            }
                        }
                    }
                    if (library.continueListening.size > 1) item(key = "more-in-progress") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(title = "In progress", modifier = shelfInset)
                            HorizontalChapterRail(
                                chapters = library.continueListening.drop(1),
                                fictionForChapter = fictionForChapter,
                                keyPrefix = "continue",
                                onOpenFiction = onOpenFiction,
                            )
                        }
                    }
                    if (library.fictions.isNotEmpty()) item(key = "shelf") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(
                                title = "Your books",
                                modifier = shelfInset,
                                actionLabel = settings.sort.label,
                                onAction = { sortSheetOpen = true },
                            )
                            HorizontalFictionRail(
                                fictions = sortedFictions,
                                onOpenFiction = onOpenFiction,
                                state = fictionRailState,
                            )
                        }
                    }
                    if (library.recentChapters.isNotEmpty()) item(key = "recent") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(title = "Recent chapters", modifier = shelfInset)
                            HorizontalChapterRail(
                                chapters = library.recentChapters,
                                fictionForChapter = fictionForChapter,
                                keyPrefix = "recent",
                                onOpenFiction = onOpenFiction,
                            )
                        }
                    }
                    if (capabilities.libraryEndings) item(key = "endings") {
                        Column(shelfInset, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetaHeading("Stopped books")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BookEnding.entries.forEach { ending ->
                                    OutlinedButton(
                                        onClick = { stoppedShelf = ending },
                                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                                    ) { Text(if (ending == BookEnding.Dnf) "Did not finish" else ending.title) }
                                }
                            }
                        }
                    }
                }
            }
            if (capabilities.libraryEndings) stoppedShelf?.let { ending ->
                StoppedBooksSheet(
                    ending = ending,
                    repository = repository,
                    onOpen = { stoppedShelf = null; onOpenFiction(it) },
                    onPickedUp = { cache.applyFollowing(it, true) },
                    onDismiss = { stoppedShelf = null },
                )
            }
            if (sortSheetOpen) {
                FictionSortSheet(
                    selected = settings.sort,
                    onSelect = { option ->
                        scope.launch { browsePrefs.setSort(option) }
                        sortSheetOpen = false
                    },
                    onDismiss = { sortSheetOpen = false },
                )
            }
        }
    }
}

/**
 * Wraps a screen's content with pull-to-refresh and an in-place refresh indicator.
 *
 * The point is that [content] stays on screen throughout. A refresh over data the user can already
 * read must not blank the screen — that was the whole complaint — so a background reload shows a
 * hairline progress strip, and a *failed* one shows a one-line notice above content that is still
 * perfectly usable.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RefreshablePane(
    padding: PaddingValues,
    isRefreshing: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    errorDetails: String? = null,
    content: @Composable () -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // PullToRefreshBox already indicates ongoing work without moving the content.
            // A refresh that failed while content is already loaded is a notice, not a takeover.
            error?.let {
                MetaText(
                    text = it,
                    color = AarisColor.Danger,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                ErrorDetails(details = errorDetails ?: lastErrorDetailsFor(it), modifier = Modifier.padding(horizontal = 4.dp))
            }
            content()
        }
    }
}

@Composable
private fun FictionScreen(
    padding: PaddingValues,
    fiction: FictionSummary,
    session: SessionState,
    onBookNoticesChanged: () -> Unit,
    onPlayMoment: PlaySavedMoment,
    repository: TtsRoadRepository,
    playbackController: PlaybackController,
    isAdmin: Boolean = false,
    onOpenPlayer: () -> Unit,
    onOpenReader: (AppScreen.Reader) -> Unit,
    onEditDetails: (FictionSummary) -> Unit = {},
    /** Called with the server's copy after a cover is replaced from this screen. */
    onFictionChanged: (FictionSummary) -> Unit = {},
    onDeleted: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val cache = remember { ServiceLocator.libraryCache(context) }
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    val chapterState by remember(fiction.id) { cache.chapters(fiction.id) }
        .collectAsStateWithLifecycle()
    val downloads = remember { ServiceLocator.offlineDownloads(context) }
    val downloadState by downloads.downloads.collectAsStateWithLifecycle()
    // #109: chapter audio is not immutable, and the download index keys on a URL that does not
    // change when it is rewritten. Which chapters on disk are no longer what the server has.
    val staleDownloads = remember { ServiceLocator.staleDownloads(context) }
    val staleChapters by staleDownloads.staleChapters.collectAsStateWithLifecycle()
    val serverUrl = LocalServerUrl.current
    var error by remember { mutableStateOf<String?>(null) }
    // Not keyed on fiction.id, unlike everything around it: the filter is a library-wide setting
    // that outlives this screen. It used to reset to All on every open, so anyone working through
    // a series in order re-picked "Unplayed" on each book, every time.
    val chapterListPrefs = remember { ServiceLocator.chapterListPreferences(context) }
    // Written through the account sync rather than straight to the store: this is the web's
    // "Hide played" under another name, and the two used to disagree with each other.
    val accountPreferenceSync = remember { ServiceLocator.accountPreferenceSync(context) }
    val filter by chapterListPrefs.filter
        .collectAsStateWithLifecycle(initialValue = ChapterFilter.All)
    // Remembered library-wide like the filter (#349); it used to reset to OLDEST on every visit.
    val ascending by chapterListPrefs.sortAscending
        .collectAsStateWithLifecycle(initialValue = true)
    // Keyed on the fiction, unlike the filter above: "which chapter was called X" is a question
    // about the book in front of you, and carrying the text to the next one would only hide it.
    var chapterQuery by remember(fiction.id) { mutableStateOf("") }
    var bulkTarget by remember(fiction.id) { mutableStateOf<ChapterSummary?>(null) }
    var markingIds by remember(fiction.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var resetChapters by remember(fiction.id) { mutableStateOf<List<Int>>(emptyList()) }
    var rangeTarget by remember(fiction.id) { mutableStateOf<ChapterSummary?>(null) }
    var confirmDelete by remember(fiction.id) { mutableStateOf(false) }
    var isDeleting by remember(fiction.id) { mutableStateOf(false) }
    var isFollowBusy by remember(fiction.id) { mutableStateOf(false) }
    // The shelf is the server's answer, so the toggle reads from the loaded library rather than
    // from the FictionSummary handed over by navigation, which may be a browse-screen row that has
    // been followed since.
    val libraryState by cache.library.collectAsStateWithLifecycle()
    val browseState by cache.browseAll.collectAsStateWithLifecycle()
    val isFollowing = remember(libraryState, browseState, fiction.id) {
        browseState.value?.fictions?.firstOrNull { it.id == fiction.id }?.following
            ?: libraryState.value?.followedBooks()?.contains(fiction.id)
            ?: fiction.following
    }
    // The fiction as of the last chapter pull (#562). `fiction` is the row this screen was opened
    // from, and its counts — "12 / 40 ready", RETRY 3 FAILED — stood still while chapters converted
    // underneath it. Shelf membership and the library's own aggregate are not in a chapter
    // response, so those stay as navigation handed them over.
    val pulledFiction by remember(fiction.id) { cache.chapterFiction(fiction.id) }
        .collectAsStateWithLifecycle()
    val shownFiction = remember(fiction, pulledFiction) {
        pulledFiction?.copy(following = fiction.following, progress = fiction.progress) ?: fiction
    }
    // The gates the editor's own CHOOSE IMAGE sits behind: the routes exist, this account is the
    // admin they are restricted to, and the server keeps a hand-picked cover from being overwritten.
    val canChangeCover = capabilities.fictionManagement && isAdmin && shownFiction.supportsMetadataEditing
    // Stopping a book (#573). The memory is only asked for while the book is off the shelf, which
    // is the only time it can be a stopped book: following it is listening to it, whatever Hunt
    // says. A failed lookup keeps whatever was known — the banner is news, not a gate.
    val canStopBooks = capabilities.canStopBooks
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val reviewUrl = remember(session.serverUrl, fiction.id, capabilities.fictionHunt) {
        if (capabilities.fictionHunt) huntReviewUrl(session.serverUrl, fiction.id) else null
    }
    var huntMemoryAnswered by remember(fiction.id, isFollowing) { mutableStateOf(false) }
    var stopReceipt by remember(fiction.id) { mutableStateOf<FictionEndingResponse?>(null) }
    var huntMemory by remember(fiction.id) { mutableStateOf<HuntMemory?>(null) }
    var huntMemoryRefresh by remember(fiction.id) { mutableIntStateOf(0) }
    var showStopListening by remember(fiction.id) { mutableStateOf(false) }
    var isStopping by remember(fiction.id) { mutableStateOf(false) }
    var stopError by remember(fiction.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(fiction.id, canStopBooks, isFollowing, huntMemoryRefresh) {
        if (!canStopBooks || isFollowing) return@LaunchedEffect
        try {
            val current = repository.huntMemory(fiction.id)
            huntMemory = current
            huntMemoryAnswered = true
            cache.applyEnding(fiction.id, stoppedEnding(current, isFollowing = false))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Unknown is not "not stopped": leave the last answer on screen.
        }
    }
    // Browse knows the last answer while the note loads. A fresh pickup always wins.
    val stopped = displayedEnding(
        following = isFollowing,
        cached = browseState.value?.browseEndings?.get(fiction.id),
        memory = huntMemory,
        answered = huntMemoryAnswered,
    )
    // Held here so an in-place row update cannot scroll a 500-row list back to the top.
    val listState = rememberLazyListState()
    val playerState by playbackController.state.collectAsStateWithLifecycle()

    // Pulled once per process, the list never heard of anything after that: a new chapter, a
    // conversion finishing, a position reached on another device (#562). So it is pulled again —
    // quietly, keeping what is on screen — whenever this screen is shown or the app comes back to
    // the front, and every half minute while any chapter is still being converted. With delta sync
    // each of those asks only for what moved. Positions this phone records need none of it: the
    // player hands them to the cache as it saves them (`LibraryCache.applyProgress`).
    var inForeground by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        inForeground = true
        onPauseOrDispose { inForeground = false }
    }
    val converting = chapterState.value.orEmpty().any {
        it.status == ChapterStatus.Pending || it.status == ChapterStatus.Processing
    }
    // A book added with "remove repeated sections" converts nothing until the server has downloaded
    // and read all of it, so for that long every chapter is "queued" with nothing moving. The note
    // is shown from the fiction's own `import_scan`; this loop only fetches the numbers for it, and
    // pulls the chapter list once more when the scan ends so the note leaves with the news.
    var importScanProgress by remember(fiction.id) { mutableStateOf<ImportScanResponse?>(null) }
    val readingFirst = capabilities.importScan && shownFiction.isReadingBeforeNarrating
    LaunchedEffect(fiction.id, inForeground, readingFirst) {
        if (!inForeground || !readingFirst) return@LaunchedEffect
        while (true) {
            val progress = runCatching { repository.importScanProgress(fiction.id) }.getOrNull()
            if (progress != null) {
                importScanProgress = progress
                if (!progress.isPending) {
                    cache.refreshChapters(fiction.id, quiet = true)
                    break
                }
            }
            delay(ImportScanPollMs)
        }
    }
    LaunchedEffect(fiction.id, inForeground, converting) {
        if (!inForeground) return@LaunchedEffect
        if (cache.chapters(fiction.id).value.hasContent) {
            cache.refreshChapters(fiction.id, quiet = true)
        } else {
            cache.ensureChapters(fiction.id)
        }
        while (converting) {
            delay(ConvertingChaptersRefreshMs)
            cache.refreshChapters(fiction.id, quiet = true)
        }
    }

    // The marks in *this* book (#121). `bookmarks()` has taken a fiction id since bookmarks
    // shipped and had never been passed one, so the only view of a mark was a flat account-wide
    // list in Settings — while "the marks in this book" is the question you actually have once you
    // have marks across several. Scoped server-side rather than filtered here.
    var fictionBookmarks by remember(fiction.id) { mutableStateOf<List<Bookmark>>(emptyList()) }
    // Maintenance (#107, #112). One busy flag for the lot: they all act on the same fiction and
    // running two at once is never what anyone meant.
    var isMaintaining by remember(fiction.id) { mutableStateOf(false) }
    var showMaintenance by remember(fiction.id) { mutableStateOf(false) }
    // Saveable, unlike the sheets around it: the photo picker is another app's screen, and coming
    // back from it after a rotation should land on the cover that was being replaced.
    var showCover by rememberSaveable(fiction.id) { mutableStateOf(false) }
    val coverChange = rememberCoverChange(fiction.id, repository) { saved ->
        // The same three places an edit reaches from the editor: both library lists and this
        // screen's header through the cache, and the entry in the back stack.
        cache.applyFiction(saved)
        // The upload answers with the fiction's own row, which knows nothing of this account's
        // shelf or progress. The cache keeps those when it adopts a row; the back stack is given
        // the same courtesy, or the screen under the viewer would forget it was being followed.
        onFictionChanged(
            saved.copy(following = fiction.following, progress = saved.progress ?: fiction.progress),
        )
    }
    var showPollScope by remember(fiction.id) { mutableStateOf(false) }
    val notificationsAvailable = capabilities.backlogNotifications && isFollowing
    val notificationState = rememberFictionNotificationSettings(
        repository = repository,
        fictionId = fiction.id,
        session = session,
        available = notificationsAvailable,
        refreshKey = chapterState.value,
    )
    var showNotificationSettings by remember(notificationState) { mutableStateOf(false) }
    var maintenanceNote by remember(fiction.id) { mutableStateOf<String?>(null) }
    val ebookExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/epub+zip"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isMaintaining = true
            error = null
            maintenanceNote = null
            try {
                when (val result = repository.exportEbook(fiction.id)) {
                    is EbookExportResult.Ready -> result.body.use { body ->
                        withContext(Dispatchers.IO) {
                            writeReplacing(context.contentResolver, uri) { output ->
                                body.byteStream().use { input -> input.copyTo(output) }
                            }
                        }
                        maintenanceNote = result.filename?.let { "Saved $it." } ?: "EPUB saved."
                    }
                    is EbookExportResult.Refused -> error = result.message
                    EbookExportResult.Unsupported -> error = "This server cannot export EPUBs."
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                error = exception.userMessage("Could not export EPUB")
            } finally {
                isMaintaining = false
            }
        }
    }
    var confirmReconvert by remember(fiction.id) { mutableStateOf(false) }
    var confirmDeleteChapter by remember(fiction.id) { mutableStateOf<ChapterSummary?>(null) }
    var chapterChange by remember(fiction.id) { mutableStateOf<ChapterChange?>(null) }
    var chapterRefusal by rememberSaveable(fiction.id) { mutableStateOf<String?>(null) }
    var showExcluded by rememberSaveable(fiction.id) { mutableStateOf(false) }
    val canManageChapters = capabilities.chapterMaintenance && isAdmin
    // This book's podcast URL (#115). One small request, only on a server that can answer it, and
    // only worth making because the alternative is mailing the link to yourself from a laptop.
    var feedUrl by remember(fiction.id) { mutableStateOf<String?>(null) }
    var confirmRotateFeed by remember(fiction.id) { mutableStateOf(false) }
    LaunchedEffect(fiction.id, capabilities.feedUrls) {
        feedUrl = if (!capabilities.feedUrls) {
            null
        } else {
            // Asked for the whole server rather than the shelf: a fiction screen can be opened
            // from browse-all for a book this account does not follow, and the followed-only
            // default would answer nothing for exactly that case.
            runCatching { repository.feedUrlFor(fiction.id) }.getOrNull()
        }
    }
    LaunchedEffect(fiction.id, capabilities.bookmarks) {
        fictionBookmarks = if (!capabilities.bookmarks) {
            emptyList()
        } else {
            // Last visit's list first, so the section does not pop in; the fetch below replaces it.
            val seeded = repository.peekBookmarks(fictionId = fiction.id).orEmpty()
            fictionBookmarks = seeded
            // A failure leaves the section absent, which is what it always was. Nothing to report:
            // this is not the list the user opened the screen for.
            runCatching { repository.bookmarks(fictionId = fiction.id).orEmpty() }
                .getOrDefault(seeded)
        }
    }

    // Only the completed downloads: a chapter still transferring has no bytes to be wrong about,
    // and a failed one has none at all.
    val downloadedChapterIds = remember(downloadState) {
        downloadState
            .filterValues { it.state.isAvailableOffline }
            .keys
            .mapNotNullTo(mutableSetOf(), TtsRoadMediaIds::chapterId)
    }
    // Re-runs when a download finishes or is deleted, which is when the answer can have changed.
    // The scan is one small request and is skipped entirely without the capability or a download,
    // so opening a fiction you have nothing saved from costs nothing.
    val retainedChapterIds = remember(downloadState) {
        downloadState.keys.mapNotNullTo(mutableSetOf(), TtsRoadMediaIds::chapterId)
    }
    LaunchedEffect(fiction.id, downloadedChapterIds, retainedChapterIds, capabilities.audioContentHash) {
        staleDownloads.scan(fiction.id, downloadedChapterIds, retainedChapterIds)
    }

    /**
     * Run one maintenance action and report what it did (#107, #112).
     *
     * The counts are the whole point of reporting anything: "re-narrate every chapter" and "rewrite
     * the tags" both answer `status: ok`, and only a number distinguishes a no-op from four hundred
     * conversions. The chapter list is reloaded afterwards because every one of these changes it —
     * a requeued chapter goes back to processing, an excluded one leaves the list.
     */
    fun maintain(describe: (MaintenanceResponse) -> String, action: suspend () -> MaintenanceResponse?) {
        scope.launch {
            isMaintaining = true
            error = null
            maintenanceNote = null
            runCatching { action() }
                .onSuccess { response ->
                    maintenanceNote = response?.let(describe)
                        ?: "This server cannot do that yet."
                }
                .onFailure {
                    // Surfaced rather than swallowed: unlike the background freshness check, the
                    // user pressed a button for this and silence would read as success.
                    when (it) {
                        is CancellationException -> throw it
                        is ChapterActionRefused -> chapterRefusal = it.message
                        else -> error = it.userMessage("That did not work")
                    }
                }
            isMaintaining = false
            // The server works in the background, so the reload shows the *accepted* state — a
            // chapter back in processing — rather than a finished conversion.
            cache.refreshChapters(fiction.id)
        }
    }

    /** Both deletion routes must retire the book before returning to the shelves. */
    fun bookDeleted(ending: BookEnding? = null) {
        onBookNoticesChanged()
        cache.removeFiction(fiction.id, session, ending)
        playbackController.fictionDeleted(fiction.id, session)
        onDeleted()
    }

    /**
     * DNF or Never again (#573). A stopped book leaves the shelf, so the screen shows the banner in
     * place of the controls that assume you are listening — and stops it playing, as the web does:
     * paused where it is rather than going on into its next chapter, or gone from the player
     * altogether when it was deleted for everyone.
     */
    fun stopListening(choice: EndingChoice) {
        scope.launch {
            isStopping = true
            stopError = null
            try {
                val response = repository.stopBook(fiction.id, choice, session)
                if (!session.isSameSession(repository.currentSession())) return@launch
                if (response == null) {
                    stopError = "This server cannot stop books."
                    return@launch
                }
                showStopListening = false
                if (response.removed) {
                    bookDeleted(choice.ending)
                    return@launch
                }
                if (stoppedPlayback(playerState.fictionId, fiction.id, removed = false) == StoppedPlayback.Pause) {
                    playbackController.pause()
                }
                onBookNoticesChanged()
                cache.applyFollowing(fiction.id, response.following, choice.ending)
                // Shown at once, then replaced by the server's own record of it.
                huntMemory = HuntMemory(
                    feedback = HuntFeedback(
                        status = if (choice.ending == BookEnding.Dnf) BookEnding.Dnf.wire else huntMemory?.feedback?.status,
                        doNotRecommend = choice.ending == BookEnding.NeverAgain || huntMemory?.feedback?.doNotRecommend == true,
                        notes = HuntNotes(stopped = choice.request.note ?: huntMemory?.feedback?.notes?.stopped),
                    ),
                    updatedAt = java.time.Instant.now().toString(),
                )
                huntMemoryAnswered = false
                huntMemoryRefresh++
                // A stop for everyone changed the book itself: pull it so its pause shows.
                if (choice.request.stopForEveryone) cache.refreshChapters(fiction.id, quiet = true)
                // DNF can retain an earlier Do not recommend flag. Let the server name the list.
                stopReceipt = response
                maintenanceNote = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                stopError = e.userMessage("Could not stop this book")
            } finally {
                isStopping = false
            }
        }
    }

    /** Pick back up: on the shelf again, and — for an admin who asked — new chapters again too. */
    fun pickUp(resumeDownloads: Boolean) {
        scope.launch {
            isStopping = true
            error = null
            maintenanceNote = null
            try {
                val response = repository.pickUpBook(fiction.id, resumeDownloads, owner = session)
                if (!session.isSameSession(repository.currentSession())) return@launch
                if (response == null) {
                    error = "This server cannot pick books back up."
                    return@launch
                }
                huntMemory = null
                stopReceipt = null
                cache.applyFollowing(fiction.id, response.following)
                if (resumeDownloads) cache.refreshChapters(fiction.id, quiet = true)
                maintenanceNote = pickUpDoneMessage(response)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.userMessage("Could not pick this book back up")
            } finally {
                isStopping = false
            }
        }
    }

    fun mark(requested: List<Int>, played: Boolean, bulk: Boolean = false) {
        if (requested.isEmpty() || requested.any { it in markingIds }) return
        val writing = requested.toSet()
        markingIds += writing
        scope.launch {
            error = null
            try {
                val ids = if (bulk) {
                    repository.markPlayedChanges(mapOf(fiction.id to requested), played, asSession = session)
                } else {
                    repository.markPlayed(requested, played, asSession = session).chapterIds
                }
                if (ids.isNotEmpty()) {
                    cache.applyPlayed(fiction.id, ids, played)
                    // The playing item's extras still carry the old flag. The service must
                    // honor the new one on the next progress tick (#325).
                    ServiceLocator.playedMarks.remember(ids, played)
                }
                if (ids.size != requested.size) {
                    cache.refreshChapters(fiction.id, quiet = true)
                    maintenanceNote = "Kept chapters that had already changed."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.userMessage("Could not update chapters")
            } finally {
                markingIds -= writing
            }
        }
    }

    // A server returning a stray excluded row cannot place it in a queue or a bulk mark.
    val chapters = remember(chapterState.value) { chapterState.value?.filterNot { it.excluded } }
    when {
        chapters == null && chapterState.isInitialLoad -> LoadingPane(padding)
        chapters == null -> ErrorPane(
            padding = padding,
            message = chapterState.error ?: "Could not load chapters",
            details = chapterState.errorDetails,
            onRetry = { cache.refreshChapters(fiction.id) },
        )

        else -> {
            // Filtering and sorting are client-side: the full list is already loaded, and a 500+
            // chapter fiction is still cheap to re-derive whenever the view options change.
            val visible = remember(chapters, filter, ascending, chapterQuery) {
                chapters.chapterView(filter, ascending, chapterQuery)
            }
            val rowKeys = remember(visible) { visible.chapterRowKeys() }
            val currentChapterId = playerState.chapterIn(fiction.id)
            val speed = bookSpeed(fiction.id)
            val current = remember(chapters, currentChapterId) {
                chapters.firstOrNull { it.resolvedChapterId == currentChapterId }
            }
            val live = current?.liveProgress(playerState)
            val startId = playerState.offlineStartIn(fiction.id).takeIf {
                live != null || playerState.offlineGapChapterId != null
            }
            val offline = remember(chapters, downloadState, startId, staleChapters) {
                offlineListening(chapters, downloadState, startId, staleChapters)
            }
            fun playFromBook(chapter: ChapterSummary, startOver: Boolean = false) {
                val id = chapter.resolvedChapterId
                if (!startOver && id == currentChapterId && playerState.canPause) {
                    onOpenPlayer()
                    return
                }
                val connected = context.getSystemService(android.net.ConnectivityManager::class.java)?.activeNetwork != null
                val local = if (!connected || chapterState.error != null) {
                    offlineListening(chapters, downloadState, id)
                } else null
                if (local != null && local.available.isEmpty()) {
                    error = "This chapter is not downloaded. Reconnect and refresh, or choose another downloaded chapter."
                    return
                }
                scope.launch {
                    error = null
                    // Always take reading order, independent of filters or a reversed chapter list.
                    val installed = playbackController.playQueue(
                        chapters = local?.available ?: chapters,
                        startChapterId = id,
                        startPositionMsOverride = if (startOver) 0L else null,
                        fiction = fiction,
                        expectedSession = session,
                        offlineGap = local?.gap,
                    )
                    if (installed) onOpenPlayer() else error = "Could not start this chapter."
                }
            }

            // Row index inside [visible]; the header occupies list index 0, so rows are offset by 1.
            val currentRow = remember(visible, currentChapterId) {
                if (currentChapterId == null) -1 else visible.indexOfFirst { it.resolvedChapterId == currentChapterId }
            }
            val currentOffScreen by remember(currentRow) {
                derivedStateOf {
                    currentRow >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == currentRow + 1 }
                }
            }

            ChapterListOpeningEffect(
                fiction.id, listState, currentRow, stopped,
                statusKnown = isFollowing || !canStopBooks || huntMemoryAnswered,
            )

            // Results start at the top. A chapter list is often scrolled hundreds of rows down, and
            // LazyColumn clamps rather than resets when the list shrinks under it — so without this
            // typing into the field lands at the *end* of the matches instead of the first one.
            LaunchedEffect(chapterQuery) {
                if (chapterQuery.isNotBlank()) listState.scrollToItem(0)
            }

            val stoppingNote = stopReceipt?.takeUnless { isFollowing }?.let { receipt ->
                if (huntMemoryAnswered && stopped != null) endingDoneMessage(stopped, receipt)
                else "Removed from your shelf."
            }
            RefreshablePane(
                padding = padding,
                isRefreshing = chapterState.isRefreshing,
                error = chapterState.error,
                errorDetails = chapterState.errorDetails,
                onRefresh = {
                    cache.refreshChapters(fiction.id)
                    huntMemoryRefresh++
                    // HOME's and BROWSE's cards carry this book's progress too; leaving them for a
                    // separate pull there is what sent people out of the book to refresh (#562).
                    cache.refreshLibrary()
                    if (cache.browseAll.value.hasContent) cache.refreshBrowseAll()
                },
            ) {
                val feedback = error ?: maintenanceNote ?: stoppingNote
                if (feedback != null) {
                    ActionNotice(feedback, error = error != null) {
                        error = null
                        maintenanceNote = null
                        stopReceipt = null
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    item {
                        FictionDetailHeader(
                            fiction = shownFiction,
                            chapters = chapters,
                            onPlay = { playFromBook(it) },
                            onStartOver = { playFromBook(it, startOver = true) },
                            openPlayer = live?.openPlayer == true && currentChapterId == offline?.start?.resolvedChapterId,
                            // Nothing to open for a reader when there is no cover; an admin still
                            // gets the door, because that is where one is chosen.
                            onOpenCover = if (
                                canChangeCover ||
                                ServerUrls.resolveCoverOrNull(shownFiction.coverImageUrl, serverUrl) != null
                            ) {
                                { showCover = true }
                            } else {
                                null
                            },
                            importScanNote = if (readingFirst) importScanNote(importScanProgress) else null,
                            stoppedBanner = stopped?.let { ending ->
                                {
                                    StoppedBookBanner(
                                        ending = ending,
                                        stoppedOn = huntMemory?.updatedAt?.let { stamp ->
                                            parseServerInstant(stamp)
                                                ?.let { android.text.format.DateFormat.getDateFormat(context).format(java.util.Date(it)) }
                                                ?: endingDay(stamp)
                                        },
                                        why = huntMemory?.feedback?.notes?.stopped,
                                        // The web's rule: an admin, on a book whose new chapters
                                        // are paused for everyone — usually by their own DNF.
                                        offerResumeDownloads = isAdmin && shownFiction.enabled == false,
                                        busy = isStopping,
                                        onPickUp = { resume -> pickUp(resume) },
                                    )
                                }
                            },
                            onReview = reviewUrl?.let { url ->
                                {
                                    runCatching { uriHandler.openUri(url) }
                                        .onFailure { error = "Could not open the review in a browser." }
                                }
                            },
                            isFollowing = isFollowing,
                            isFollowBusy = isFollowBusy,
                            notificationSettings = notificationState.settings,
                            notificationStatusStale = notificationState.stale,
                            notificationStatusLoading = notificationState.loading,
                            onNotificationSettings = if (notificationsAvailable) {
                                { showNotificationSettings = true }
                            } else {
                                null
                            },
                            // Hidden entirely on a server whose library is still the whole shared
                            // list: there is no shelf for a follow to mean anything against.
                            onSetFollowing = if (capabilities.follows) {
                                { wanted ->
                                    scope.launch {
                                        isFollowBusy = true
                                        error = null
                                        try {
                                            val result = repository.setFollowing(fiction.id, wanted, owner = session)
                                            if (!session.isSameSession(repository.currentSession())) return@launch
                                            if (result == null) {
                                                error = "This server cannot update your shelf."
                                            } else {
                                                // A book may have disappeared while its page was open.
                                                cache.applyFollowing(fiction.id, result)
                                                if (!result) onBookNoticesChanged()
                                                if (wanted != result) error = if (wanted) {
                                                    "The book is unavailable and was not added to your shelf."
                                                } else {
                                                    "This book is still on your shelf."
                                                }
                                            }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            error = e.userMessage("Could not update your library")
                                        } finally {
                                            isFollowBusy = false
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            downloadSummary = remember(chapters, downloadState) {
                                fictionDownloadSummary(chapters, downloadState)
                            },
                            // From the chapters on this screen rather than the library's
                            // aggregate (#562). The aggregate exists so the shelf need not fetch
                            // every book's chapters (#163); here they are loaded already, and the
                            // player keeps their positions current, so the time remaining moves
                            // as you listen instead of when HOME or BROWSE is next refreshed.
                            listeningSummary = remember(chapters) { fictionListeningSummary(chapters) },
                            playbackSpeed = speed,
                            offline = offline,
                            livePositionMs = playerState.positionMs.takeIf {
                                live != null && currentChapterId == offline?.start?.resolvedChapterId
                            },
                            isMaintaining = isMaintaining,
                            // Admin-only, because the server's route is. The count above it is not
                            // gated — a non-admin still sees that something failed, they just
                            // cannot be the one to requeue it.
                            onRetryFailed = if (
                                capabilities.fictionMaintenance && isAdmin && shownFiction.errorChapters > 0
                            ) {
                                {
                                    maintain(
                                        describe = { "Requeued ${it.resetCount ?: 0} chapters." },
                                    ) { repository.retryFailedChapters(fiction.id) }
                                }
                            } else {
                                null
                            },
                            // One door for everything that is not RESUME, FOLLOW or DOWNLOAD
                            // (#160). Open whenever the sheet would hold at least one row —
                            // deliberately not gated on admin, since checking for new chapters and
                            // sharing the feed are open to any account and the sheet gates its own
                            // rows one by one.
                            onMore = if (
                                capabilities.fictionMaintenance ||
                                capabilities.ebookExport ||
                                (canStopBooks && stopped == null) ||
                                (capabilities.backlogNotifications && isFollowing) ||
                                !feedUrl.isNullOrBlank() ||
                                (capabilities.fictionManagement && isAdmin)
                            ) {
                                { showMaintenance = true }
                            } else {
                                null
                            },
                            onDownloadNext = offline?.let { plan ->
                                { downloads.download(plan.batch, serverUrl) }
                            },
                        )
                        val staleHere = remember(chapters, staleChapters) {
                            chapters.count { it.resolvedChapterId in staleChapters }
                        }
                        if (staleHere > 0) {
                            Spacer(modifier = Modifier.height(16.dp))
                            StaleDownloadsNotice(
                                count = staleHere,
                                onUpdateAll = {
                                    val outdated = chapters.filter {
                                        it.resolvedChapterId in staleChapters
                                    }
                                    downloads.download(outdated, serverUrl, replaceExisting = true)
                                },
                            )
                        }
                        if (fictionBookmarks.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            FictionBookmarksSection(
                                bookmarks = fictionBookmarks,
                                fictionId = fiction.id,
                                onPlay = onPlayMoment,
                                onOpen = if (capabilities.readAlong) {
                                    { bookmark ->
                                        onOpenReader(
                                            AppScreen.Reader(
                                                chapterId = bookmark.chapterId,
                                                savedPositionMs = savedMillis(bookmark.positionSeconds),
                                                title = bookmark.chapterTitle
                                                    ?: bookmark.resolvedLabel,
                                            ),
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        SectionHeader(title = "Chapters")
                        Spacer(modifier = Modifier.height(8.dp))
                        ChapterListControls(
                            filter = filter,
                            ascending = ascending,
                            showJumpToCurrent = currentOffScreen,
                            query = chapterQuery,
                            onQuery = { chapterQuery = it },
                            onFilter = { scope.launch { accountPreferenceSync.setChapterFilter(it) } },
                            onShowExcluded = if (canManageChapters && !isMaintaining) {
                                { showExcluded = true }
                            } else null,
                            onToggleSort = {
                                scope.launch { chapterListPrefs.setSortAscending(!ascending) }
                            },
                            onJumpToCurrent = {
                                scope.launch { listState.animateScrollToItem(currentRow + 1) }
                            },
                        )
                    }
                    itemsIndexed(visible, key = { index, _ -> rowKeys[index] }) { _, chapter ->
                        ChapterRow(
                            chapter = chapter,
                            fiction = fiction,
                            isCurrent = chapter.resolvedChapterId == currentChapterId,
                            onPlay = { playFromBook(chapter) },
                            onMarkPlayed = { played -> mark(listOf(chapter.resolvedChapterId), played) },
                            onLongPress = { bulkTarget = chapter },
                            download = downloadState[TtsRoadMediaIds.chapter(chapter.resolvedChapterId)],
                            isStale = chapter.resolvedChapterId in staleChapters,
                            onToggleDownload = {
                                val current = downloadState[
                                    TtsRoadMediaIds.chapter(chapter.resolvedChapterId),
                                ]?.state ?: ChapterDownloadState.None
                                val isStale = chapter.resolvedChapterId in staleChapters
                                when {
                                    // A stale copy is replaced rather than deleted: what is wanted
                                    // here is the current narration, not the space back.
                                    isStale && !current.isBusy -> {
                                        downloads.download(chapter, serverUrl, replaceExisting = true)
                                    }
                                    // Anything already on disk or in flight is removed; anything
                                    // else (including a previous failure) is started.
                                    current.isAvailableOffline || current.isBusy ->
                                        if (!downloads.remove(chapter.resolvedChapterId)) {
                                            error = "Could not delete the download: storage is " +
                                                "not writable. Nothing was removed."
                                        }

                                    else -> downloads.download(chapter, serverUrl)
                                }
                            },
                            onOpenReader = if (
                                readAlongAvailability(capabilities, chapter).offersReader ||
                                canReadPinned(
                                    repository,
                                    chapter.resolvedChapterId,
                                    downloadState[TtsRoadMediaIds.chapter(chapter.resolvedChapterId)]?.state,
                                )
                            ) {
                                { onOpenReader(AppScreen.Reader(chapter.resolvedChapterId, chapter.resolvedTitle)) }
                            } else null,
                        )
                    }
                    // A list that filtered down to nothing needs to say so. Silence here reads as a
                    // fiction whose chapters failed to load, which is a different problem entirely.
                    if (visible.isEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(12.dp))
                            EmptyCard(
                                message = if (chapterQuery.isBlank()) {
                                    "No chapters match this filter"
                                } else {
                                    "No chapter matches \"$chapterQuery\""
                                },
                            )
                        }
                    }
                }
            }

            bulkTarget?.let { selected ->
                val target = chapters.firstOrNull { it.resolvedChapterId == selected.resolvedChapterId }
                    ?: return@let
                val repair = target.repairFor(isAdmin).takeIf { capabilities.chapterMaintenance }
                ChapterBulkSheet(
                    chapter = target,
                    previousIds = remember(chapters, target) {
                        chapters.idsNeedingMark(chapters.chapterIdsBefore(target.resolvedChapterId), played = true)
                    },
                    allIds = remember(chapters) { chapters.idsNeedingMark(chapters.allChapterIds(), played = true) },
                    playedIds = remember(chapters) { chapters.idsNeedingMark(chapters.allChapterIds(), played = false) },
                    onDismiss = { bulkTarget = null },
                    onMark = { ids ->
                        bulkTarget = null
                        mark(ids, played = true, bulk = true)
                    },
                    fromHereIds = remember(chapters, target) {
                        chapters.idsNeedingMark(chapters.chapterIdsFrom(target.resolvedChapterId), played = false)
                    },
                    onMarkUnplayed = { ids ->
                        bulkTarget = null
                        resetChapters = ids
                    },
                    onMarkRange = {
                        rangeTarget = target
                        bulkTarget = null
                    },
                    onQueue = if (capabilities.queue) {
                        { playNext ->
                            bulkTarget = null
                            scope.launch {
                                error = null
                                runCatching {
                                    maintenanceNote = null
                                    val result = checkNotNull(repository.addToQueue(
                                        listOf(target.resolvedChapterId),
                                        playNext = playNext,
                                        owner = session,
                                    )) { "Up Next is unavailable." }
                                    val index = result.items.indexOfFirst { it.chapterId == target.resolvedChapterId }
                                    check(index >= 0) { "Up Next did not include this chapter. Refresh the queue to check it." }
                                    maintenanceNote = when (index) {
                                        0 -> "First in Up Next when this book finishes."
                                        else -> "Position ${index + 1} in Up Next."
                                    }
                                }.onFailure {
                                    error = it.userMessage("Could not update the queue")
                                }
                            }
                        }
                    } else {
                        null
                    },
                    isBusy = isMaintaining || markingIds.isNotEmpty(),
                    onRetry = repair?.let { action ->
                        {
                            bulkTarget = null
                            when (action) {
                                ChapterRepair.ReplaceAudio -> chapterChange = ChapterChange.Replace(target)
                                ChapterRepair.RetryFailure -> maintain(describe = { "Queued for conversion." }) {
                                    repository.retryFailedChapter(fiction.id, target.resolvedChapterId, session)
                                }
                            }
                        }
                    },
                    onSetExcluded = if (canManageChapters && target.status != ChapterStatus.Processing) {
                        { _ ->
                            bulkTarget = null
                            chapterChange = ChapterChange.Exclude(target)
                        }
                    } else null,
                    onDelete = if (capabilities.chapterMaintenance && isAdmin) {
                        {
                            bulkTarget = null
                            confirmDeleteChapter = target
                        }
                    } else {
                        null
                    },
                )
            }

            if (showExcluded && canManageChapters) {
                ExcludedChaptersSheet(
                    load = { repository.excludedChapters(fiction.id) },
                    include = { id ->
                        val result = repository.setChapterExcluded(id, excluded = false, owner = session)
                        check(result?.excluded == false && (result.chapterId == null || result.chapterId == id)) {
                            "The server did not confirm that the chapter was included."
                        }
                        cache.refreshChapters(fiction.id)
                    },
                    onDismiss = { showExcluded = false },
                )
            }

            chapterRefusal?.let { message -> ChapterRefusalDialog(message) { chapterRefusal = null } }
            chapterChange?.takeIf { isAdmin }?.let { change ->
                ChapterChangeDialog(
                    change = change,
                    onDismiss = { chapterChange = null },
                    onConfirm = {
                        chapterChange = null
                        when (change) {
                            is ChapterChange.Replace -> maintain(describe = { "Queued for conversion." }) {
                                repository.retryChapter(change.chapter.resolvedChapterId, session)
                            }
                            is ChapterChange.Exclude -> maintain(
                                describe = { "Excluded for everyone. Restore it under Excluded chapters." },
                            ) { repository.setChapterExcluded(change.chapter.resolvedChapterId, true, session) }
                            is ChapterChange.Filter -> maintain(
                                describe = { response ->
                                    response.detail?.takeIf { it.isNotBlank() }
                                        ?: "Excluded ${response.excludedCount ?: 0} chapters."
                                },
                            ) { repository.applyChapterFilter(fiction.id, session) }
                        }
                    },
                )
            }

            rangeTarget?.let { target ->
                ChapterRangeDialog(
                    chapters = chapters,
                    initial = chapterNumberText(target.displayNumber).orEmpty(),
                    onDismiss = { rangeTarget = null },
                    onMark = { ids, played ->
                        rangeTarget = null
                        if (played) mark(ids, played = true, bulk = true) else resetChapters = ids
                    },
                )
            }

            if (resetChapters.isNotEmpty()) {
                ConfirmDialog(
                    title = "Mark as unplayed?",
                    body = "This clears saved positions and listening dates for " +
                        listeningPlural(resetChapters.size, "finished chapter") +
                        " on your account. Unfinished chapters keep their positions.",
                    confirmLabel = "Mark unplayed",
                    onDismiss = { resetChapters = emptyList() },
                    onConfirm = {
                        mark(resetChapters, played = false, bulk = true)
                        resetChapters = emptyList()
                    },
                )
            }

            confirmDeleteChapter?.let { chapter ->
                ConfirmDialog(
                    title = "Delete this chapter?",
                    // Specific rather than generic, for the same reason DELETE FICTION is: this is
                    // not scoped to one account, and there is no undo. What comes back afterwards
                    // depends on where the book's chapters come from (#573).
                    body = chapterDeleteWarning(chapter.resolvedTitle, shownFiction.sourceType),
                    confirmLabel = "Delete",
                    onDismiss = { confirmDeleteChapter = null },
                    onConfirm = {
                        confirmDeleteChapter = null
                        maintain(describe = { "Chapter deleted." }) {
                            repository.deleteChapter(chapter.resolvedChapterId)
                        }
                    },
                )
            }

            if (showStopListening) {
                StopListeningSheet(
                    fiction = shownFiction,
                    loadPreview = repository::deletionPreview,
                    // The server refuses a stop for a book it never fetches (an EPUB, a Publisher
                    // book), so the switch is not offered there.
                    canStopForEveryone = isAdmin && shownFiction.fetchesNewChapters,
                    canRemoveFromServer = isAdmin,
                    busy = isStopping,
                    error = stopError,
                    onDismiss = { if (!isStopping) showStopListening = false },
                    onSubmit = { choice -> stopListening(choice) },
                )
            }

            if (showMaintenance) {
                FictionMaintenanceSheet(
                    fiction = shownFiction,
                    isBusy = isMaintaining,
                    onDismiss = { showMaintenance = false },
                    // Only for a book the server fetches. An EPUB or a Publisher book has no source
                    // to ask: the server accepts the request and finds nothing, every time (#573).
                    // Admin only, as the server has it: syncing a whole book or a range of it
                    // changes what everyone following it gets.
                    onChoosePollScope = if (
                        capabilities.fictionMaintenance && isAdmin && shownFiction.fetchesNewChapters
                    ) {
                        {
                            showMaintenance = false
                            showPollScope = true
                        }
                    } else {
                        null
                    },
                    onApplyFilter = if (capabilities.fictionMaintenance && isAdmin) {
                        {
                            showMaintenance = false
                            chapterChange = ChapterChange.Filter(shownFiction.title)
                        }
                    } else {
                        null
                    },
                    onRetag = if (capabilities.fictionMaintenance && isAdmin) {
                        {
                            showMaintenance = false
                            maintain(describe = { "Rewriting tags on ${it.fileCount ?: 0} files." }) {
                                repository.retagFiction(fiction.id)
                            }
                        }
                    } else {
                        null
                    },
                    onReconvertAll = if (capabilities.fictionMaintenance && isAdmin) {
                        {
                            showMaintenance = false
                            confirmReconvert = true
                        }
                    } else {
                        null
                    },
                    renarrationIsDeferred = capabilities.defersRenarration,
                    onRetryFailed = if (
                        capabilities.fictionMaintenance && isAdmin && shownFiction.errorChapters > 0
                    ) {
                        {
                            showMaintenance = false
                            maintain(describe = { "Requeued ${it.resetCount ?: 0} chapters." }) {
                                repository.retryFailedChapters(fiction.id)
                            }
                        }
                    } else {
                        null
                    },
                    // Moved off the header by #160. The gates are unchanged — each is exactly the
                    // pair of conditions the button carried when it was a full-width band.
                    //
                    // Poll is not admin-gated, and that is the server's decision rather than a
                    // looser one taken here: the route is rate-limited server-side and a fresh
                    // chapter benefits every reader.
                    onPoll = if (capabilities.fictionMaintenance && shownFiction.fetchesNewChapters) {
                        {
                            showMaintenance = false
                            maintain(
                                describe = { response -> pollConfirmation(PollScope.Recent, response) },
                            ) { repository.pollFiction(fiction.id) }
                        }
                    } else {
                        null
                    },
                    onExportEbook = if (capabilities.ebookExport) {
                        {
                            showMaintenance = false
                            ebookExportLauncher.launch(ebookExportFileName(fiction))
                        }
                    } else {
                        null
                    },
                    notificationSummary = notificationModeSummary(notificationState.settings) +
                        if (notificationState.stale) " · Last known state" else "",
                    onNotificationSettings = if (capabilities.backlogNotifications && isFollowing) {
                        {
                            showMaintenance = false
                            showNotificationSettings = true
                        }
                    } else {
                        null
                    },
                    feedUrl = feedUrl,
                    onShareFeed = { url ->
                        showMaintenance = false
                        shareText(context, url, "${fiction.title} podcast feed")
                    },
                    // Any account: the ending is its own. Not offered once the book is stopped —
                    // the banner's Pick back up is the way on from there.
                    onStopListening = if (canStopBooks && stopped == null) {
                        {
                            showMaintenance = false
                            stopError = null
                            showStopListening = true
                        }
                    } else {
                        null
                    },
                    onRotateFeed = if (capabilities.fictionMaintenance && isAdmin) {
                        {
                            showMaintenance = false
                            confirmRotateFeed = true
                        }
                    } else {
                        null
                    },
                    // Two gates, both needed: the server has to have the routes, and this account
                    // has to be the admin they are restricted to. The server enforces either way —
                    // hiding it just avoids offering a 403.
                    onEdit = if (capabilities.fictionManagement && isAdmin) {
                        {
                            showMaintenance = false
                            onEditDetails(shownFiction)
                        }
                    } else {
                        null
                    },
                    onDelete = if (capabilities.fictionManagement && isAdmin) {
                        {
                            showMaintenance = false
                            confirmDelete = true
                        }
                    } else {
                        null
                    },
                    isDeleting = isDeleting,
                )
            }

            if (showPollScope) {
                FictionPollScopeSheet(
                    onDismiss = { showPollScope = false },
                    onPoll = { pollScope ->
                        showPollScope = false
                        maintain(
                            describe = { response -> pollConfirmation(pollScope, response) },
                        ) { repository.pollFiction(fiction.id, pollScope) }
                    },
                )
            }

            if (showNotificationSettings && notificationsAvailable) {
                FictionNotificationSettingsSheet(
                    state = notificationState,
                    onDismiss = { showNotificationSettings = false },
                    onSaved = {
                        showNotificationSettings = false
                        maintenanceNote = "Chapter notification settings saved."
                        onBookNoticesChanged()
                    },
                )
            }

            if (showCover) {
                CoverViewerDialog(
                    imageUrl = shownFiction.coverImageUrl,
                    title = shownFiction.title,
                    onDismiss = {
                        showCover = false
                        // "Cover updated." has been read once the viewer is closed. A refusal that
                        // arrives after closing is kept, so it is there on the next look.
                        coverChange.acknowledge()
                    },
                    onChangeCover = if (canChangeCover) coverChange.pick else null,
                    isUploading = coverChange.isUploading,
                    message = coverChange.message,
                    isError = coverChange.isError,
                )
            }

            if (confirmRotateFeed) {
                ConfirmDialog(
                    title = "Regenerate this feed link?",
                    // Deliberately not the same warning as the account links: this token is shared
                    // by everyone subscribed to the fiction, so the blast radius is not just you.
                    body = "This book's feed URL is replaced. Every podcast app subscribed to it — " +
                        "on any account — stops receiving new chapters until it is given the new " +
                        "link. No audio or progress is lost.",
                    confirmLabel = "Regenerate",
                    onDismiss = { confirmRotateFeed = false },
                    onConfirm = {
                        confirmRotateFeed = false
                        maintain(
                            describe = { response ->
                                // Adopt the new URL from the answer rather than re-fetching the
                                // whole feed list to read back one string.
                                response.feedUrl?.takeIf { it.isNotBlank() }?.let { feedUrl = it }
                                "Feed link regenerated."
                            },
                        ) { repository.rotateFictionFeedToken(fiction.id) }
                    },
                )
            }

            if (confirmReconvert) {
                ConfirmDialog(
                    title = "Re-narrate every chapter?",
                    // What this costs changed with server 1.6.0: finished chapters now keep
                    // playing until each is redone. The wording follows the server signed in to.
                    body = renarrateWarning(shownFiction.totalChapters, capabilities.defersRenarration),
                    confirmLabel = "Re-narrate",
                    onDismiss = { confirmReconvert = false },
                    onConfirm = {
                        confirmReconvert = false
                        maintain(describe = ::renarrateConfirmation) {
                            repository.reconvertAllChapters(fiction.id)
                        }
                    },
                )
            }

            if (confirmDelete) {
                DeleteBookDialog(
                    fiction = shownFiction,
                    neverAgain = false,
                    hasHunt = capabilities.fictionHunt,
                    loadPreview = repository::deletionPreview,
                    onDismiss = { confirmDelete = false },
                    onConfirm = {
                        confirmDelete = false
                        scope.launch {
                            isDeleting = true
                            error = null
                            try {
                                val deleted = repository.deleteFiction(fiction.id, session)
                                if (!session.isSameSession(repository.currentSession())) return@launch
                                when (deleted) {
                                    true -> bookDeleted()
                                    false -> error = "The server did not confirm that this book was deleted."
                                    null -> error = "This server cannot delete books."
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = e.userMessage("Could not delete this book")
                            } finally {
                                isDeleting = false
                            }
                        }
                    },
                )
            }
        }
    }
}

/**
 * Find-a-chapter field, filter chips, sort direction and the "jump to current" affordance above the
 * chapter list.
 *
 * The field filters rows already on screen, which is a different job from the server search on the
 * library screen: this one works offline, has no lag, and answers "which one was chapter 173"
 * rather than "which chapter mentioned the lighthouse".
 */
@Composable
internal fun ChapterListControls(
    filter: ChapterFilter,
    ascending: Boolean,
    showJumpToCurrent: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onFilter: (ChapterFilter) -> Unit,
    onToggleSort: () -> Unit,
    onJumpToCurrent: () -> Unit,
    onShowExcluded: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        label = { Text("Find a chapter") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        placeholder = { Text("Title or number") },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }, modifier = Modifier.size(MinTouchTargetSize)) {
                    Icon(Icons.Default.Close, contentDescription = "Clear the chapter filter")
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(modifier = Modifier.height(8.dp))
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = AarisColor.BgRaise,
        labelColor = AarisColor.Muted,
        selectedContainerColor = AarisColor.Accent.copy(alpha = .16f),
        selectedLabelColor = AarisColor.Accent,
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // All clears both switches; Unplayed and Ready toggle independently, so the two can be on
        // together (#349) — "what is left that I can play now".
        FilterChip(
            selected = filter == ChapterFilter.All,
            onClick = { onFilter(ChapterFilter.All) },
            label = { Text(ChapterFilter.All.label) },
            shape = RoundedCornerShape(50),
            colors = chipColors,
            border = null,
            modifier = Modifier.sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize),
        )
        FilterChip(
            selected = filter.unplayedOnly,
            onClick = { onFilter(filter.withUnplayedOnly(!filter.unplayedOnly)) },
            label = { Text(ChapterFilter.Unplayed.label) },
            shape = RoundedCornerShape(50),
            colors = chipColors,
            border = null,
            modifier = Modifier.sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize),
        )
        FilterChip(
            selected = filter.readyOnly,
            onClick = { onFilter(filter.withReadyOnly(!filter.readyOnly)) },
            label = { Text(ChapterFilter.Ready.label) },
            shape = RoundedCornerShape(50),
            colors = chipColors,
            border = null,
            modifier = Modifier.sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize),
        )
        TextButton(
            onClick = onToggleSort,
            modifier = Modifier.sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize),
        ) {
            Icon(
                if (ascending) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(if (ascending) "Oldest" else "Newest")
        }
        onShowExcluded?.let { open ->
            TextButton(onClick = open, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
                Text("Excluded chapters")
            }
        }
    }
    if (showJumpToCurrent) {
        TextButton(onClick = onJumpToCurrent, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
            Text("Jump to current")
        }
    }
}

/** In a long book or with large text the last actions must still be reachable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookActionsSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AarisColor.BgRaise,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding(),
        ) {
            content()
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BookActionHeading(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.titleLarge,
        color = AarisColor.Ink,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp).semantics { heading() },
    )
}

/** Available from both More and a long press, including on compact screens. */
@Composable
internal fun ChapterBulkSheet(
    chapter: ChapterSummary,
    previousIds: List<Int>,
    allIds: List<Int>,
    onDismiss: () -> Unit,
    onMark: (List<Int>) -> Unit,
    playedIds: List<Int>,
    /** This chapter and every one after it in reading order — the undo for sleeping through them. */
    fromHereIds: List<Int> = emptyList(),
    onMarkUnplayed: ((List<Int>) -> Unit)? = null,
    /** Opens the from/to dialog for marking an arbitrary stretch of chapters (#512). */
    onMarkRange: (() -> Unit)? = null,
    /** Null on a server with no cross-library queue. `true` means "play it next". */
    onQueue: ((playNext: Boolean) -> Unit)? = null,
    /** Everyone can retry a failure. Only admins may ask to replace finished audio. */
    onRetry: (() -> Unit)? = null,
    /** Exclusion affects every listener. The admin confirms before changing it. */
    onSetExcluded: ((Boolean) -> Unit)? = null,
    /** Delete this chapter and its audio, for everyone. Admin only. */
    onDelete: (() -> Unit)? = null,
    isBusy: Boolean = false,
) {
    BookActionsSheet(onDismiss) {
        BookActionHeading(chapter.resolvedTitle)
        // The full reason, uncapped: the row shows two lines of it, and a stack trace tail or a
        // long URL is exactly the case where the rest is the part worth reading.
        chapter.errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
            MetaText(
                text = message,
                color = AarisColor.Danger,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            )
        }
        onQueue?.let { queue ->
            // Only a chapter with audio can be queued — the server rejects the rest anyway, and
            // offering it would be offering something that silently does nothing.
            val playable = chapter.audio != null
            AarisActionRow(
                title = "Queue first",
                subtitle = if (playable) {
                    "When this book finishes"
                } else {
                    "No audio for this chapter yet"
                },
                enabled = playable && !isBusy,
                onClick = { queue(true) },
            )
            AarisActionRow(
                title = "Add to queue",
                subtitle = if (playable) "At the end of Up Next" else "No audio for this chapter yet",
                enabled = playable && !isBusy,
                onClick = { queue(false) },
            )
        }
        AarisActionRow(
            title = "Mark all previous as played",
            subtitle = listeningPlural(previousIds.size, "unplayed chapter"),
            enabled = !isBusy && previousIds.isNotEmpty(),
            onClick = { onMark(previousIds) },
        )
        AarisActionRow(
            title = "Mark all as played",
            subtitle = listeningPlural(allIds.size, "unplayed chapter"),
            enabled = !isBusy && allIds.isNotEmpty(),
            onClick = { onMark(allIds) },
        )
        // The reverse direction (#349): fell asleep with autoplay on and it ran through chapters
        // nobody heard, or starting a series over.
        onMarkUnplayed?.let { markUnplayed ->
            AarisActionRow(
                title = "Mark this and later as unplayed",
                subtitle = listeningPlural(fromHereIds.size, "finished chapter"),
                enabled = !isBusy && fromHereIds.isNotEmpty(),
                onClick = { markUnplayed(fromHereIds) },
            )
            AarisActionRow(
                title = "Mark all as unplayed",
                subtitle = listeningPlural(playedIds.size, "finished chapter"),
                enabled = !isBusy && playedIds.isNotEmpty(),
                onClick = { markUnplayed(playedIds) },
            )
        }
        onMarkRange?.let { openRange ->
            AarisActionRow(
                title = "Mark a range of chapters…",
                subtitle = "From one chapter number to another, as played or unplayed",
                enabled = !isBusy && (allIds.isNotEmpty() || playedIds.isNotEmpty()),
                onClick = openRange,
            )
        }
        // Repair, below the everyday actions. #107 was filed because "N failed" was stated on the
        // fiction screen and nothing in the app could act on it — this is the per-chapter half.
        onRetry?.let { retry ->
            AarisActionRow(
                title = if (chapter.hasError) "Convert again" else "Convert this chapter again",
                subtitle = if (chapter.hasError) {
                    "Queue it for another attempt"
                } else {
                    "Temporarily removes this chapter from playback for everyone"
                },
                enabled = !isBusy,
                onClick = retry,
            )
        }
        onSetExcluded?.let { setExcluded ->
            val excluded = chapter.excluded
            AarisActionRow(
                title = if (excluded) "Include this chapter" else "Exclude this chapter",
                subtitle = if (excluded) {
                    "Put it back on every feed and player"
                } else {
                    "Takes it off every feed and player, for every account"
                },
                enabled = !isBusy,
                onClick = { setExcluded(!excluded) },
            )
        }
        onDelete?.let { delete ->
            AarisActionRow(
                title = "Delete this chapter",
                subtitle = "Deletes it and its audio from the server, for everyone",
                enabled = !isBusy,
                color = AarisColor.Danger,
                onClick = delete,
            )
        }
    }
}

/**
 * From/to chapter numbers for marking a stretch played or unplayed in one request (#512), e.g.
 * 400 to 650. The count is shown before anything is sent, so a typo is visible, not applied.
 */
@Composable
internal fun ChapterRangeDialog(
    chapters: List<ChapterSummary>,
    initial: String,
    onDismiss: () -> Unit,
    onMark: (ids: List<Int>, played: Boolean) -> Unit,
) {
    var from by remember { mutableStateOf(initial) }
    var to by remember { mutableStateOf(initial) }
    val fromNumber = parseChapterNumber(from)
    val toNumber = parseChapterNumber(to)
    val ids = remember(chapters, fromNumber, toNumber) {
        if (fromNumber == null || toNumber == null) {
            emptyList()
        } else {
            chapters.chapterIdsInRange(fromNumber, toNumber)
        }
    }
    val markPlayed = remember(chapters, ids) { chapters.idsNeedingMark(ids, played = true) }
    val markUnplayed = remember(chapters, ids) { chapters.idsNeedingMark(ids, played = false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AarisColor.BgRaise,
        title = { Text("Mark a range", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = from,
                        onValueChange = { from = it },
                        label = { Text("From chapter") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = to,
                        onValueChange = { to = it },
                        label = { Text("To chapter") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                MetaText(
                    text = if (ids.isEmpty()) "No chapters in that range" else
                        "${markPlayed.size} to mark played · ${markUnplayed.size} to mark unplayed",
                    color = AarisColor.Muted,
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(enabled = markUnplayed.isNotEmpty(), onClick = { onMark(markUnplayed, false) }) {
                    Text("Unplayed")
                }
                Button(
                    enabled = markPlayed.isNotEmpty(),
                    onClick = { onMark(markPlayed, true) },
                ) { Text("Played") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Available height between the app bars for the full player (#101). Narrow screens need room
 * for a second row of settings and longer titles even after the cover gives up its space.
 */
private val CompactPlayerHeight = 560.dp
private val NarrowPlayerHeight = 600.dp

/** Thumbnail height for the short-height player. Enough to recognise a cover, not enough to cost. */
private val CompactCoverHeight = 96.dp

/** Full text stays in semantics even when the chapter and book share a row with playback. */
@Composable
private fun PlayerTitleBlock(
    title: String,
    fictionTitle: String?,
    textAlign: TextAlign,
    modifier: Modifier = Modifier,
    besideControls: Boolean = false,
    onOpenBook: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = if (textAlign == TextAlign.Center) {
            Alignment.CenterHorizontally
        } else {
            Alignment.Start
        },
    ) {
        Text(
            text = title,
            style = if (besideControls) MaterialTheme.typography.titleMedium
                else MaterialTheme.typography.headlineSmall.copy(lineBreak = LineBreak.Heading),
            maxLines = when {
                !besideControls -> 3
                LocalDensity.current.fontScale > 1.25f -> 1
                else -> 2
            },
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
        val label = fictionTitle?.takeIf { it.isNotBlank() && it != title }
        if (label != null || onOpenBook != null) {
            val text = label ?: "Open book"
            val link = if (onOpenBook == null) Modifier.padding(top = 5.dp) else Modifier
                .sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
                .clickable(onClickLabel = "Open book", role = Role.Button, onClick = onOpenBook)
            Row(
                modifier = link,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = text,
                    style = if (besideControls) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    color = if (onOpenBook != null) AarisColor.Accent else AarisColor.Muted,
                    maxLines = if (besideControls) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = textAlign,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (onOpenBook != null) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_chevron),
                        contentDescription = null,
                        tint = AarisColor.Accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Where in this chapter you have marked something, drawn under the scrub bar (#121).
 *
 * The 0.12.0 car action opened a loop this closes: you press BOOKMARK at the wheel precisely so you
 * can come back to that spot, and coming back meant Settings → Bookmarks → tap → the reader. Now the
 * spot is on the bar in front of you, and tapping it seeks there.
 *
 * Three deliberate choices:
 *
 * - **A lane of its own, not an overlay on the track.** Drawing on the slider means competing with
 *   its drag gesture for the same pixels, and the thing that must keep working there is scrubbing.
 * - **A tap that misses every mark does nothing.** The lane is not a second scrubber; a mistimed
 *   tap must not jump the playhead. [markerAt] returns null outside the tolerance and this honours
 *   that rather than falling back to "nearest".
 * - **No marks means no lane.** The strip costs no height when it is empty, so a player with
 *   nothing marked looks exactly as it did.
 */
@Composable
internal fun BookmarkMarkerLane(markers: List<BookmarkMarker>, onSeek: (Long) -> Unit) {
    if (markers.isEmpty()) return
    // The tap has to be resolved against the bar's own width, which is only known once measured.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp) // The track starts and ends at the centre of the 16 dp thumb.
            // Below Android's 48 dp floor on purpose: this is not a control in its own right but an
            // annotation on the slider above it, which is the thing with the touch target. Every
            // mark it draws is reachable by the ordinary means — the list in Settings, and the
            // reader — so a missed tap here costs nothing.
            .height(20.dp),
    ) {
        val width = maxWidth
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(markers, width) {
                    detectTapGestures { offset ->
                        val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        markerAt(markers, fraction)?.let { onSeek(it.positionMs) }
                    }
                }
                // One description for the lane rather than one per mark: the marks overlap at a
                // finger's width, so per-mark nodes would be a set of targets a screen reader user
                // could not separate. Each named action still seeks to the exact saved position.
                .semantics {
                    customActions = markers.mapIndexed { index, marker ->
                        CustomAccessibilityAction(
                            label = "Seek to bookmark ${index + 1} at ${formatDuration(marker.positionMs)}, ${marker.label}",
                        ) {
                            onSeek(marker.positionMs)
                            true
                        }
                    }
                    contentDescription = if (markers.size == 1) {
                        "1 bookmark in this chapter"
                    } else {
                        "${markers.size} bookmarks in this chapter"
                    }
                },
        ) {
            markers.forEach { marker ->
                Box(
                    modifier = Modifier
                        // Half the tick's width back, so the line sits *on* the position rather
                        // than starting at it — otherwise every mark reads a little late.
                        .offset(x = width * marker.fraction - MarkerWidth / 2)
                        .width(MarkerWidth)
                        .fillMaxHeight()
                        .background(AarisColor.Accent),
                )
            }
        }
    }
}

/** Wide enough to see against the track, narrow enough that two close marks stay two marks. */
private val MarkerWidth = 2.dp

internal data class PlayerActionFeedback(val message: String, val danger: Boolean = false)

@Composable
internal fun PlayerScreenBody(
    playerState: PlayerUiState,
    skipIntervalMs: Long,
    sleepTimerState: SleepTimerState,
    /**
     * Transient confirmation of a write just made — a bookmark, a pronunciation report. Null most
     * of the time.
     *
     * One slot rather than one per action: these are four-second acknowledgements of things done
     * *while listening*, they are never both true, and a second identical line would only make the
     * player taller for no reader.
     */
    actionFeedback: PlayerActionFeedback?,
    canRead: Boolean,
    canBookmark: Boolean,
    /** The server can store a captured mispronunciation, and there is a chapter to hang it on. */
    canReportPronunciation: Boolean,
    canJumpBack: Boolean,
    modifier: Modifier = Modifier,
    /**
     * Whether synthesised pauses are being shortened.
     *
     * On the player rather than only in a sheet because it changes how fast a chapter gets through
     * itself, which is a thing noticed *while listening* — and because a setting you cannot see the
     * state of is one people toggle twice to find out.
     */
    skipSilence: Boolean = false,
    /**
     * Marks in the chapter that is playing, for the strip under the scrub bar (#121).
     *
     * Empty is the ordinary case and draws nothing at all — the lane costs no height when there is
     * nothing in it, so a player with no marks looks exactly as it did.
     */
    bookmarkMarkers: List<BookmarkMarker> = emptyList(),
    /** The server has a cross-library queue, so there is an Up Next worth opening (#108). */
    canOpenQueue: Boolean,
    onRetry: () -> Unit,
    onSeek: (Long) -> Unit,
    onPreviousChapter: () -> Unit,
    onSkipBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipForward: () -> Unit,
    onNextChapter: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onRead: () -> Unit,
    onBookmark: () -> Unit,
    onReportPronunciation: () -> Unit,
    onOpenJumpBack: () -> Unit,
    onOpenChapters: () -> Unit,
    onOpenQueue: () -> Unit,
    onToggleSkipSilence: () -> Unit = {},
    /**
     * Open the cover on its own (#564). Null when there is no cover, and then the artwork is the
     * decoration it always was rather than a control that opens nothing.
     */
    onOpenCover: (() -> Unit)? = null,
    onOpenBook: (() -> Unit)? = null,
) {
    // A drag previews locally. Only release seeks, and switching chapters drops a stale preview.
    val itemId = playerState.queue.getOrNull(playerState.currentIndex)?.mediaId
    var dragMs by remember(itemId) { mutableStateOf<Float?>(null) }
    val positionMs = dragMs?.toLong() ?: playerState.positionMs
    val durationMs = playerState.durationMs
    val queueSize = playerState.queue.size
    val hasMarks = canJumpBack || canBookmark || canReportPronunciation

    // Measure the actual room between the app bars. A large font or expanded error can consume
    // the same space as landscape, so these get the scrollable thumbnail layout too.
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val scale = LocalDensity.current.fontScale
        val fullPlayerHeight = if (maxWidth < 360.dp * scale) NarrowPlayerHeight else CompactPlayerHeight
        // Navigation and system bars can leave just 152 dp of height. Put playback beside the
        // thumbnail, then the shared timeline, before any of the scrollable utilities.
        val landscape = maxWidth >= MinLandscapePlayerWidth && maxHeight <= 440.dp
        val compact = landscape || maxHeight < fullPlayerHeight * scale ||
            playerState.errorDetails != null || (playerState.error != null && maxHeight < 640.dp)
        val transportWidth = (maxWidth * 0.5f).coerceIn(272.dp, 344.dp)
        val coverHeight = if (landscape) 72.dp else CompactCoverHeight
        val rowGap = if (landscape) 10.dp else 16.dp
        val sidePadding = if (landscape) 12.dp else 24.dp
        // At large font sizes a narrow strip between the cover and controls can fit less
        // than the word "Chapter". Keep seeking in reach and give both titles their own row.
        val titleWidth = maxWidth - transportWidth - coverHeight * DefaultCoverAspect - (sidePadding + rowGap) * 2
        val titleBelow = landscape && titleWidth < 112.dp * scale
        Column(
            modifier = Modifier
                .width(minOf(maxWidth, if (landscape) 768.dp else MaxPlayerArtworkWidth + 48.dp))
                .fillMaxHeight()
                .then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = sidePadding, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val transport: @Composable (Modifier) -> Unit = { rowModifier ->
                Row(
                    modifier = rowModifier,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChapterControl(
                        icon = ImageVector.vectorResource(R.drawable.ic_skip_previous),
                        description = "Previous chapter",
                        enabled = playerState.hasMedia,
                        onClick = onPreviousChapter,
                    )
                    SkipControl(skipIntervalMs, forward = false, enabled = playerState.hasMedia, onClick = onSkipBack)
                    PlayPauseControl(playerState, onTogglePlayPause)
                    SkipControl(skipIntervalMs, forward = true, enabled = playerState.hasMedia, onClick = onSkipForward)
                    ChapterControl(
                        icon = ImageVector.vectorResource(R.drawable.ic_skip_next),
                        description = "Next chapter",
                        enabled = playerState.hasNext,
                        onClick = onNextChapter,
                    )
                }
            }
            val thumbnail: @Composable () -> Unit = {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = if (landscape) 0.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(rowGap),
                ) {
                    val book = playerState.fictionTitle ?: playerState.title
                    CoverFill(
                        imageUrl = playerState.coverImageUrl,
                        fallback = book,
                        modifier = Modifier
                            .height(coverHeight)
                            .aspectRatio(DefaultCoverAspect)
                            .then(
                                onOpenCover?.let { open ->
                                    Modifier
                                        .clickable(onClickLabel = "view it larger", role = Role.Button, onClick = open)
                                        .semantics { contentDescription = "Cover of $book" }
                                } ?: Modifier,
                            ),
                    )
                    if (!titleBelow) {
                        PlayerTitleBlock(
                            title = playerState.title,
                            onOpenBook = onOpenBook,
                            fictionTitle = playerState.fictionTitle,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.weight(1f),
                            besideControls = landscape,
                        )
                    }
                    if (landscape) transport(if (titleBelow) Modifier.weight(1f) else Modifier.width(transportWidth))
                }
            }
            val navigation: @Composable () -> Unit = {
                if (queueSize > 1 || canRead || canOpenQueue) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (queueSize > 1) {
                            PlayerIconAction(
                                icon = Icons.AutoMirrored.Filled.List,
                                contentDescription = "Chapters, ${playerState.currentIndex + 1} of $queueSize",
                                badge = "${playerState.currentIndex + 1}/$queueSize",
                                onClick = onOpenChapters,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (canRead) {
                            PlayerIconAction(
                                icon = ImageVector.vectorResource(R.drawable.ic_article),
                                contentDescription = "Read along",
                                onClick = onRead,
                            )
                        }
                        if (canOpenQueue) {
                            PlayerIconAction(
                                icon = ImageVector.vectorResource(R.drawable.ic_queue_music),
                                contentDescription = "Up next",
                                onClick = onOpenQueue,
                            )
                        }
                    }
                }
            }
            // The compact player scrolls. Put the transport ahead of any wrapped titles or
            // error details so Play and both skips are fully visible on first entry.
            when {
                landscape -> thumbnail()
                compact -> transport(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                else -> navigation()
            }
            playerState.error?.let { message ->
                PlaybackErrorBanner(
                    message = message,
                    details = playerState.errorDetails,
                    actionLabel = if (playerState.offlineGapChapterId != null) "Open book" else "Retry",
                    onRetry = onRetry,
                )
            }
            actionFeedback?.let { feedback ->
                Text(
                    text = feedback.message,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = if (feedback.danger) AarisColor.Danger else AarisColor.Accent,
                    modifier = Modifier.padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (compact) {
                if (!landscape) {
                    thumbnail()
                    navigation()
                }
            } else {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp, bottom = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    PlayerArtwork(
                        imageUrl = playerState.coverImageUrl,
                        fallback = playerState.fictionTitle ?: playerState.title,
                        maxWidth = maxWidth,
                        maxHeight = maxHeight,
                        onOpen = onOpenCover,
                    )
                }
                PlayerTitleBlock(
                    title = playerState.title,
                    onOpenBook = onOpenBook,
                    fictionTitle = playerState.fictionTitle,
                    textAlign = TextAlign.Center,
                )
            }

            val momentActions: @Composable () -> Unit = {
                // Keep the moment-specific actions close to playback, away from book navigation.
                if (hasMarks) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (canJumpBack) {
                            PlayerIconAction(
                                icon = ImageVector.vectorResource(R.drawable.ic_history),
                                contentDescription = "Jump back to where you were",
                                badge = if (!canBookmark && !canReportPronunciation) "Jump back" else null,
                                onClick = onOpenJumpBack,
                            )
                        }
                        if (canBookmark) {
                            PlayerIconAction(
                                icon = ImageVector.vectorResource(R.drawable.ic_bookmark_add),
                                contentDescription = "Bookmark this moment",
                                accent = true,
                                onClick = onBookmark,
                            )
                        }
                        if (canReportPronunciation) {
                            PlayerIconAction(
                                icon = ImageVector.vectorResource(R.drawable.ic_record_voice_over),
                                contentDescription = "Report a mispronunciation",
                                onClick = onReportPronunciation,
                            )
                        }
                    }
                }
            }
            if (!landscape) momentActions()
            SeekSlider(
                positionMs = dragMs ?: playerState.positionMs.toFloat(),
                durationMs = durationMs,
                bufferedPercentage = playerState.bufferedPercentage,
                onDrag = { dragMs = it },
                onRelease = {
                    dragMs?.let { onSeek(it.toLong()) }
                    dragMs = null
                },
                modifier = Modifier.fillMaxWidth().seekSliderSemantics(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    skipIntervalMs = skipIntervalMs,
                    onSkipBack = onSkipBack,
                    onSkipForward = onSkipForward,
                    onSeek = onSeek,
                    bufferedPercentage = playerState.bufferedPercentage,
                ),
            )
            BookmarkMarkerLane(markers = bookmarkMarkers, onSeek = onSeek)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatDuration(positionMs),
                    style = MaterialTheme.typography.labelLarge,
                    color = AarisColor.Muted,
                    modifier = Modifier.semantics { contentDescription = "${spokenDuration(positionMs)} played" },
                )
                if (playerState.waitingForAudio) {
                    Text(playerState.waitingDescription, style = MaterialTheme.typography.labelLarge, color = AarisColor.Accent)
                } else if (durationMs > 0) {
                    val remaining = remainingMs(positionMs, durationMs)
                    val atSpeed = remainingMsAtSpeed(positionMs, durationMs, playerState.speed)
                    Text(
                        text = "${formatDuration(atSpeed)} left",
                        style = MaterialTheme.typography.labelLarge,
                        color = AarisColor.Muted,
                        modifier = Modifier.semantics {
                            contentDescription = spokenTimeLeft(remaining, playerState.speed, atSpeed)
                        },
                    )
                }
            }
            if (landscape) {
                if (titleBelow) {
                    PlayerTitleBlock(
                        title = playerState.title,
                        onOpenBook = onOpenBook,
                        fictionTitle = playerState.fictionTitle,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                }
                navigation()
                momentActions()
            } else if (!compact) {
                transport(Modifier.fillMaxWidth().padding(vertical = 16.dp))
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PlayerSetting(
                    label = "Speed ${formatSpeed(playerState.speed)}",
                    description = "Speed ${spokenSpeed(playerState.speed)}",
                    onClick = onOpenSpeed,
                )
                PlayerSetting(
                    label = if (sleepTimerState.isArmed) "Sleep ${formatDuration(sleepTimerState.remainingMs)}" else "Sleep",
                    description = if (sleepTimerState.isArmed) {
                        "Sleep timer, ${spokenDuration(sleepTimerState.remainingMs)} left"
                    } else "Sleep timer",
                    onClick = onOpenSleepTimer,
                    enabled = playerState.hasMedia || sleepTimerState.isArmed,
                    active = sleepTimerState.isArmed,
                )
                PlayerSetting(
                    label = if (skipSilence) "Skip silence on" else "Skip silence",
                    description = "Skip silence",
                    onClick = onToggleSkipSilence,
                    active = skipSilence,
                    isSwitch = true,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerScreen(
    padding: PaddingValues,
    session: SessionState,
    repository: TtsRoadRepository,
    playerState: PlayerUiState,
    playbackController: PlaybackController,
    skipIntervalMs: Long,
    onOpenReader: (AppScreen.Reader) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenBook: (() -> Unit)?,
    onOpenFiction: (FictionSummary) -> Unit,
    onOpenHome: () -> Unit,
    playedAfterJump: List<SleepCompletion>,
    onUnmarkOffer: (List<SleepCompletion>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    // Only the chapter id is known here — the player has no chapter row, so whether this one has
    // timings is settled by the document once the reader loads it.
    val playingChapterId = playerState.queue.getOrNull(playerState.currentIndex)
        ?.let { TtsRoadMediaIds.chapterId(it.mediaId) }
    val historyStore = remember { ServiceLocator.playbackHistory(context) }
    val history by historyStore.snapshots.collectAsStateWithLifecycle()
    // A fresh device may have account history before it has recorded a local moment.
    var remoteBreadcrumbs by remember { mutableStateOf<List<HistorySnapshot>>(emptyList()) }
    var historyLoading by remember { mutableStateOf(false) }
    var historyError by remember { mutableStateOf<String?>(null) }
    var historyRequest by remember { mutableIntStateOf(0) }
    val jumpBackOptions = remember(history, remoteBreadcrumbs) {
        val trail = mergeBreadcrumbs(history, remoteBreadcrumbs)
        jumpBackOptions(trail, System.currentTimeMillis()).ifEmpty { listOfNotNull(trail.lastOrNull()) }
    }
    val sleepTimer = remember { ServiceLocator.sleepTimer() }
    val sleepTimerState by sleepTimer.state.collectAsStateWithLifecycle()
    val preferences = remember { ServiceLocator.playbackPreferences(context) }
    val skipSilence by remember(preferences) {
        preferences.prefs.map { it.skipSilence }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = DefaultSkipSilence)
    val playbackPrefs by preferences.prefs.collectAsStateWithLifecycle(
        initialValue = PlaybackPrefs(),
    )
    var showChapters by remember { mutableStateOf(false) }
    // Cleared when the sheet closes rather than remembered: reopening it to find where you are
    // should show where you are, not the last thing you went looking for.
    var queueQuery by remember(showChapters) { mutableStateOf("") }
    var showJumpBack by remember { mutableStateOf(false) }
    // The player crops its artwork to the room it has (#564); this is the whole of it.
    var showCover by remember { mutableStateOf(false) }
    LaunchedEffect(showJumpBack, capabilities.bookmarks, historyRequest) {
        if (!showJumpBack || !capabilities.bookmarks) return@LaunchedEffect
        historyLoading = true
        historyError = null
        try {
            remoteBreadcrumbs = repository.breadcrumbs(owner = session).orEmpty().mapNotNull { breadcrumbSnapshot(it) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            historyError = "Could not load account history. Saved moments on this phone still work."
        } finally {
            historyLoading = false
        }
    }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    // Which books have a pace of their own. Read here rather than in the sheet so the switch shows
    // the stored answer the moment the sheet opens, with no flash of the wrong state.
    val fictionSpeeds by remember { ServiceLocator.fictionSpeedPreferences(context).overrides }
        .collectAsStateWithLifecycle(initialValue = emptyMap())
    // Confirmation for the writes made from this screen — a bookmark, a pronunciation report.
    // Either one made while listening gives no other sign that anything happened, and the
    // alternative — opening the list — is the thing they exist to avoid.
    var actionFeedback by remember { mutableStateOf<PlayerActionFeedback?>(null) }
    val transientFeedback by playbackController.transientFeedback.collectAsStateWithLifecycle()
    val displayedFeedback = actionFeedback ?: transientFeedback?.let(::PlayerActionFeedback)

    // The marks in *this* chapter, for the strip under the scrub bar (#121). Scoped server-side:
    // `bookmarks()` takes a chapter id and had never been passed one, so the app was fetching the
    // whole account to render one chapter's worth.
    var chapterBookmarks by remember { mutableStateOf<List<Bookmark>>(emptyList()) }
    // Counts bookmark writes, and is the refetch key below. The message used to be that key, which
    // made every mark cost two fetches — one when it appeared, one when it cleared — and would now
    // also refetch marks after a pronunciation report, which cannot change them.
    var bookmarkWrites by remember { mutableStateOf(0) }
    // Re-fetched when the chapter changes and when a mark is made, which is exactly when the answer
    // can differ. Not on a timer: a bookmark list nobody has touched does not change under you.
    LaunchedEffect(playingChapterId, capabilities.bookmarks, bookmarkWrites) {
        val chapterId = playingChapterId?.takeIf { capabilities.bookmarks }
        chapterBookmarks = if (chapterId == null) {
            emptyList()
        } else {
            runCatching { repository.bookmarks(chapterId = chapterId).orEmpty() }
                // A failure here leaves the bar unmarked, which is what it always was. There is
                // nothing to tell the user: they did not ask for this list.
                .getOrDefault(emptyList())
        }
    }
    val markers = remember(chapterBookmarks, playingChapterId, playerState.durationMs) {
        bookmarkMarkers(
            bookmarks = chapterBookmarks,
            chapterId = playingChapterId,
            durationMs = playerState.durationMs,
        )
    }
    LaunchedEffect(actionFeedback, transientFeedback) {
        if (actionFeedback != null) {
            delay(4_000)
            actionFeedback = null
        } else if (transientFeedback != null) {
            delay(4_000)
            playbackController.clearTransientFeedback()
        }
    }
    if (showCover) {
        // View only. Replacing a cover is done from the book's screen, where it is clear which
        // book is meant; from here it would be whichever one happened to be playing.
        CoverViewerDialog(
            imageUrl = playerState.coverImageUrl,
            title = playerState.fictionTitle ?: playerState.title,
            onDismiss = { showCover = false },
        )
    }
    if (!playerState.hasMedia) {
        ColdPlayer(
            padding = padding,
            repository = repository,
            canJumpBack = jumpBackOptions.isNotEmpty() || capabilities.bookmarks,
            onOpenBook = onOpenFiction,
            onHome = onOpenHome,
            onHistory = { showJumpBack = true },
        )
    } else PlayerScreenBody(
        playerState = playerState,
        skipIntervalMs = skipIntervalMs,
        sleepTimerState = sleepTimerState,
        actionFeedback = displayedFeedback,
        canRead = playingChapterId != null && (capabilities.readAlong || canReadPinned(repository, playingChapterId)),
        canBookmark = capabilities.bookmarks && playingChapterId != null,
        canReportPronunciation = capabilities.pronunciationReports && playingChapterId != null,
        canJumpBack = jumpBackOptions.isNotEmpty() || capabilities.bookmarks,
        canOpenQueue = capabilities.queue,
        bookmarkMarkers = markers,
        onOpenCover = if (ServerUrls.resolveCoverOrNull(playerState.coverImageUrl, LocalServerUrl.current) != null) {
            { showCover = true }
        } else {
            null
        },
        onOpenBook = onOpenBook,
        onRetry = onOpenBook?.takeIf { playerState.offlineGapChapterId != null } ?: playbackController::retry,
        onSeek = playbackController::seekTo,
        onPreviousChapter = playbackController::skipToPreviousChapter,
        onSkipBack = { playbackController.skipBy(-skipIntervalMs) },
        onTogglePlayPause = playbackController::togglePlayPause,
        onSkipForward = { playbackController.skipBy(skipIntervalMs) },
        onNextChapter = playbackController::skipToNextChapter,
        onOpenSpeed = { showSpeed = true },
        onOpenSleepTimer = { showSleepTimer = true },
        onRead = {
            playingChapterId?.let {
                onOpenReader(AppScreen.Reader(chapterId = it, title = playerState.title))
            }
        },
        onBookmark = {
            val moment = playbackController.captureMoment(session)
            if (moment == null) {
                actionFeedback = PlayerActionFeedback("No chapter to bookmark", danger = true)
                return@PlayerScreenBody
            }
            scope.launch {
                actionFeedback = try {
                    checkNotNull(repository.createBookmark(
                        chapterId = moment.chapterId,
                        positionSeconds = moment.positionSeconds,
                        label = moment.title,
                        owner = session,
                    ))
                    bookmarkWrites++
                    PlayerActionFeedback("Bookmarked at ${formatDuration(moment.positionMs)}")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    PlayerActionFeedback(error.userMessage("Could not save the bookmark"), danger = true)
                }
            }
        },
        onReportPronunciation = {
            val moment = playbackController.captureMoment(session)
            if (moment == null) {
                actionFeedback = PlayerActionFeedback("No chapter to report", danger = true)
                return@PlayerScreenBody
            }
            val word = pronunciationWordAt(
                repository.memoryReadAlong(moment.chapterId, session), moment.positionSeconds,
            )
            scope.launch {
                val outcome = pronunciationReportOutcomeFor(
                    runCatching {
                        repository.createPronunciationReport(
                            chapterId = moment.chapterId,
                            positionSeconds = moment.positionSeconds,
                            fictionId = moment.fictionId,
                            word = word,
                            owner = session,
                        )
                    }.onFailure { if (it is CancellationException) throw it },
                )
                actionFeedback = when (outcome) {
                    PronunciationReportOutcome.Filed -> PlayerActionFeedback(
                        if (word == null) {
                            "Reported at ${formatDuration(moment.positionMs)}"
                        } else {
                            "Reported \"$word\" at ${formatDuration(moment.positionMs)}"
                        },
                    )
                    else -> PlayerActionFeedback(outcome.message, danger = true)
                }
            }
        },
        onOpenJumpBack = { showJumpBack = true },
        onOpenChapters = { showChapters = true },
        onOpenQueue = onOpenQueue,
        skipSilence = skipSilence,
        onToggleSkipSilence = { scope.launch { preferences.setSkipSilence(!skipSilence) } },
        modifier = Modifier.padding(padding),
    )

    if (showSpeed) {
        PlayerOptionsSheet(onDismissRequest = { showSpeed = false }) {
            PlayerSheetHeading("Playback speed")
            val speedFictionId = playerState.fictionId
            val pinnedId = speedFictionId?.takeIf { fictionSpeeds.containsKey(it) }
            val applySpeed: (Float) -> Unit = { speed ->
                if (pinnedId != null) {
                    playbackController.setSpeedForFiction(pinnedId, speed)
                } else {
                    playbackController.setSpeed(speed)
                }
            }
            FineSpeedStepper(
                speed = playerState.speed,
                speedLabel = formatSpeed(playerState.speed),
                onSpeedChange = applySpeed,
            )
            PlayerSpeedOptions(playerState.speed) { preset ->
                applySpeed(preset)
                showSpeed = false
            }
            if (speedFictionId != null) {
                PerBookSpeedSwitch(
                    isPinned = pinnedId != null,
                    speedLabel = formatSpeed(playerState.speed),
                    onPinnedChange = { pin ->
                        // Pin at the current speed so enabling the override never changes the pace.
                        if (pin) playbackController.setSpeedForFiction(speedFictionId, playerState.speed)
                        else playbackController.clearSpeedForFiction(speedFictionId)
                    },
                )
            }
            MetaText(PreferenceScope.DevicePlayer, color = AarisColor.Dim)
        }
    }

    if (showChapters) {
        ModalBottomSheet(
            onDismissRequest = { showChapters = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = AarisColor.BgRaise,
        ) {
            PlayerSheetHeading(
                title = "Chapters",
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
            // Same job as the fiction screen's field: a several-hundred-entry queue is unpleasant to
            // scroll, and this is the surface where scrolling it happens mid-listen.
            OutlinedTextField(
                value = queueQuery,
                onValueChange = { queueQuery = it },
                label = { Text("Find a chapter") },
                placeholder = { Text("Title or number") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                trailingIcon = {
                    if (queueQuery.isNotEmpty()) {
                        IconButton(onClick = { queueQuery = "" }, modifier = Modifier.size(MinTouchTargetSize)) {
                            Icon(Icons.Default.Close, contentDescription = "Clear the chapter filter")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            val queueRows = remember(playerState.queue, queueQuery) {
                playerState.queue.queueRows(queueQuery)
            }
            val chapterListState = rememberLazyListState()
            LaunchedEffect(playerState.currentIndex, queueRows, queueQuery) {
                if (queueQuery.isBlank()) {
                    // The sheet is composed fresh each time it opens, so this lands on the playing
                    // chapter instead of the top of a several-hundred-entry queue. Its row is looked
                    // up rather than assumed: clearing the field restores the full list, and the
                    // queue index is only the row index while nothing is filtered.
                    val row = queueRows.indexOfFirst { it.index == playerState.currentIndex }
                    if (row >= 0) chapterListState.scrollToItem(row)
                } else {
                    // Results start at the top. The list was sitting wherever the playing chapter
                    // is, and LazyColumn clamps rather than resets when the list shrinks under it —
                    // so without this the first match can be scrolled off the top of the sheet.
                    chapterListState.scrollToItem(0)
                }
            }
            if (queueRows.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                    MetaText(text = "No chapter matches “$queueQuery”", color = AarisColor.Muted)
                }
            }
            LazyColumn(
                state = chapterListState,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(
                    queueRows,
                    key = { _, row -> "${row.item.mediaId}-${row.index}" },
                ) { _, row ->
                    // The queue position, not the row's position in the filtered list: it is both
                    // what the row is labelled with and what skipToQueueIndex is given.
                    PlayerChapterChoice(
                        index = row.index,
                        title = row.item.title,
                        status = when {
                            row.index != playerState.currentIndex -> null
                            playerState.waitingForAudio -> playerState.waitingDescription
                            playerState.isPlaying -> "Playing"
                            playerState.error != null -> "Stopped"
                            else -> "Paused"
                        },
                    ) {
                        playbackController.skipToQueueIndex(row.index)
                        showChapters = false
                    }
                }
            }
        }
    }

    if (showSleepTimer) {
        PlayerOptionsSheet(onDismissRequest = { showSleepTimer = false }) {
            PlayerSheetHeading("Sleep timer") {
                if (sleepTimerState.isArmed) {
                    TextButton(onClick = {
                        sleepTimer.cancel()
                        showSleepTimer = false
                    }) { Text("Cancel timer") }
                }
            }
            if (sleepTimerState.isArmed) {
                val remaining = formatDuration(sleepTimerState.remainingMs)
                val stopping = when {
                    sleepTimerState.mode != SleepTimerMode.EndOfChapter -> "Stopping in $remaining"
                    sleepTimerState.willStopAtCap -> "Stopping in $remaining, before this chapter ends"
                    else -> "Stopping at the end of this chapter · $remaining left"
                }
                Text(stopping, style = MaterialTheme.typography.bodyMedium, color = AarisColor.Accent)
            }
            if (playerState.durationMs > 0L) {
                val chapterRemainingMs = remainingMsAtSpeed(
                    positionMs = playerState.positionMs,
                    durationMs = playerState.durationMs,
                    speed = playerState.speed,
                )
                SleepTimerOption(
                    label = "End of current chapter",
                    supporting = "${formatDuration(chapterRemainingMs)} left",
                ) {
                    sleepTimer.armEndOfChapter(chapterRemainingMs)
                    showSleepTimer = false
                }
                // The capped option has a different result only for chapters longer than the cap.
                if (chapterRemainingMs > SleepTimerController.ChapterEndCapMs) {
                    SleepTimerOption(
                        label = "End of chapter, or 30 minutes",
                        supporting = "Stop sooner if the chapter ends.",
                    ) {
                        sleepTimer.armEndOfChapter(
                            chapterRemainingMs,
                            capMs = SleepTimerController.ChapterEndCapMs,
                        )
                        showSleepTimer = false
                    }
                }
            }
            SleepTimerController.DurationOptionsMinutes.forEach { minutes ->
                SleepTimerOption(
                    label = "$minutes minutes",
                    isDefault = minutes == playbackPrefs.sleepTimerDefaultMinutes,
                ) {
                    sleepTimer.armDuration(minutes * 60_000L)
                    showSleepTimer = false
                }
            }
            MetaText(
                "Shake your phone during the final ${SleepTimerController.FadeMs / 1_000}-second fade " +
                    "to add ${SleepTimerController.ExtendMs / 60_000} minutes.",
            )
        }
    }

    if (playedAfterJump.isNotEmpty()) {
        SleepCompletionDialog(
            completions = playedAfterJump,
            onDismiss = { onUnmarkOffer(emptyList()) },
            onConfirm = { marked ->
                onUnmarkOffer(emptyList())
                scope.launch {
                    actionFeedback = unmarkPlayedAfterJump(marked, repository, context, session)
                }
            },
        )
    }

    if (showJumpBack) {
        val now = System.currentTimeMillis()
        var sleepTimeInput by remember { mutableStateOf("") }
        var sleepTimeError by remember { mutableStateOf<String?>(null) }
        var confirmClearHistory by remember { mutableStateOf(false) }
        if (confirmClearHistory) {
            ClearHistoryDialog(
                count = history.size,
                onDismiss = { confirmClearHistory = false },
                onConfirm = {
                    confirmClearHistory = false
                    historyStore.clear()
                    showJumpBack = false
                },
            )
        }
        // The sheet stays open until the jump has landed, so a failed reload is reported here with a
        // retry rather than leaving the listener in front of an empty player (#341).
        var jumpError by remember { mutableStateOf<String?>(null) }
        var failedJump by remember { mutableStateOf<HistorySnapshot?>(null) }
        var jumping by remember { mutableStateOf(false) }
        // A typed time whose closest recorded moment is far off: shown with a confirm, not jumped to.
        var farSleepMatch by remember { mutableStateOf<SleepTimeMatch.Far?>(null) }
        // The same merged trail the list below is built from (#319), limited to rows it could jump to.
        val sleepMatchTrail = remember(history, remoteBreadcrumbs, playerState.queue) {
            mergeBreadcrumbs(history, remoteBreadcrumbs).filter { snap ->
                playerState.queue.any { it.mediaId == snap.mediaId } || (snap.fictionId > 0 && snap.chapterId > 0)
            }
        }
        fun jump(snap: HistorySnapshot) {
            if (jumping) return
            jumping = true
            jumpError = null
            scope.launch {
                val failure = jumpBackAndOffer(snap, history, onUnmarkOffer) {
                    jumpToSnapshot(context, it, playbackController, repository, session)
                }
                jumping = false
                if (failure == null) {
                    showJumpBack = false
                } else {
                    jumpError = failure
                    failedJump = snap
                }
            }
        }
        ModalBottomSheet(
            onDismissRequest = { showJumpBack = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = AarisColor.BgRaise,
        ) {
            // Keep the field and the history in one scroll area for the keyboard and short screens.
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                item(key = "jump-controls") {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        PlayerSheetHeading("Jump back") {
                            TextButton(
                                onClick = { confirmClearHistory = true },
                                enabled = history.isNotEmpty(),
                                colors = ButtonDefaults.textButtonColors(contentColor = AarisColor.Danger),
                            ) { Text("Clear history") }
                        }
                        MetaText("Enter the time you fell asleep or choose a recent moment.")
                        JumpBackSleepTimeField(
                            value = sleepTimeInput,
                            onValueChange = {
                                sleepTimeInput = it
                                sleepTimeError = null
                                farSleepMatch = null
                            },
                            error = sleepTimeError,
                            onJump = {
                                val parsed = parseClockTime(sleepTimeInput)
                                val target = parsed?.let { (h, m) -> resolveSleepTimestamp(h, m, now) }
                                farSleepMatch = null
                                when (val match = target?.let { matchSleepTime(sleepMatchTrail, it) }) {
                                    null -> sleepTimeError = "Use 24h time, e.g. 2349 or 23:49"
                                    SleepTimeMatch.NoHistory -> sleepTimeError = "No playback history to match"
                                    is SleepTimeMatch.Far -> farSleepMatch = match
                                    is SleepTimeMatch.Near -> jump(match.snapshot)
                                }
                            },
                        )
                        farSleepMatch?.let { far ->
                            val typed = parseClockTime(sleepTimeInput)
                                ?.let { (h, m) -> "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}" } ?: sleepTimeInput.trim()
                            val closest = formatClockTime(context, far.snapshot.timestamp)
                            MetaText(
                                text = "Nothing recorded near $typed. The closest time is $closest " +
                                    "(${relativeAgo(now - far.snapshot.timestamp)})",
                                color = AarisColor.Warning,
                                // Also the answer to pressing JUMP, so it is announced like the errors.
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                            )
                            TextButton(onClick = { jump(far.snapshot) }, enabled = !jumping) {
                                Text("Jump to $closest")
                            }
                        }
                        if (jumping) {
                            LinearProgressIndicator(
                                color = AarisColor.Accent,
                                trackColor = AarisColor.Line,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                        jumpError?.let { message ->
                            AnnouncedError(text = message, modifier = Modifier.padding(top = 8.dp))
                            failedJump?.let { snap ->
                                TextButton(onClick = { jump(snap) }, enabled = !jumping) {
                                    Text("Retry")
                                }
                            }
                        }
                        MetaHeading(
                            text = "Recent moments",
                            color = AarisColor.Muted,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                        )
                        when {
                            historyLoading -> MetaText("Checking account history…")
                            historyError != null -> {
                                MetaText(historyError.orEmpty())
                                TextButton(onClick = { historyRequest++ }) { Text("Retry") }
                            }
                            jumpBackOptions.isEmpty() -> MetaText("No listening history yet.")
                        }
                    }
                }
                itemsIndexed(
                    jumpBackOptions,
                    key = { _, snap -> "${snap.timestamp}-${snap.mediaId}" },
                ) { _, snap ->
                    val inQueue = playerState.queue.any { it.mediaId == snap.mediaId }
                    val canJump = inQueue || (snap.fictionId > 0 && snap.chapterId > 0)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                enabled = canJump && !jumping,
                                onClickLabel = "Jump back to this moment",
                                role = Role.Button,
                            ) { jump(snap) }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = formatClockTime(context, snap.timestamp),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (canJump) AarisColor.Ink else AarisColor.Dim,
                            )
                            MetaText(
                                text = "${relativeAgo(now - snap.timestamp)}  ·  " +
                                    listOfNotNull(snap.fictionTitle, snap.title).joinToString("  ·  "),
                            )
                            // A line of the story itself, when the server has timed text (#502).
                            // Per visible row; the repository caches the document per chapter.
                            val excerpt by produceState<String?>(null, snap.chapterId, capabilities.readAlong) {
                                if (!capabilities.readAlong || snap.chapterId <= 0) return@produceState
                                value = runCatching { repository.readAlong(snap.chapterId) }.getOrNull()
                                    ?.let { excerptAt(it, snap.positionMs) }
                            }
                            excerpt?.let { MetaText(text = "“$it”", color = AarisColor.Dim, maxLines = 2) }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        MetaText(text = formatDuration(snap.positionMs))
                    }
                    HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                }
            }
        }
    }
}

/**
 * A streaming queue cannot prove a chapter is available on a disconnected phone.
 * Check network state once for both the fast seek and any replacement queue.
 */
private suspend fun jumpToSnapshot(
    context: android.content.Context,
    snap: HistorySnapshot,
    playbackController: PlaybackController,
    repository: TtsRoadRepository,
    session: SessionState,
): String? {
    if (!session.isSameSession(repository.currentSession())) return "Sign-in changed. Open the list again."
    val connected = context.getSystemService(android.net.ConnectivityManager::class.java)?.activeNetwork != null
    return jumpBackTo(
        snap,
        seekInQueue = { mediaId, positionMs -> playbackController.seekToMediaId(mediaId, positionMs, session) },
        connected = connected,
        reload = { target ->
            val local = ServiceLocator.libraryCache(context)
            val plan = reloadMoment(
                target = target,
                connected = connected,
                load = { repository.chapters(it, playableOnly = false, asSession = session) },
                saved = { local.savedBooks(session, listOf(it)).singleOrNull() },
                downloads = {
                    val index = ServiceLocator.offlineDownloads(context).downloads
                    // Media3 loads its index asynchronously after a cold start.
                    index.value.ifEmpty { withTimeoutOrNull(2_000L) { index.first { it.isNotEmpty() } }.orEmpty() }
                },
            )
            playbackController.playQueue(
                chapters = plan.chapters,
                startChapterId = plan.chapterId,
                fiction = plan.fiction,
                startPositionMsOverride = plan.positionMs,
                expectedSession = session,
                offlineGap = plan.gap,
            )
        },
    )
}

/**
 * Put back the played marks made while the listener was asleep (#342), in one request.
 *
 * The service is told too, through [ServiceLocator.playedMarks]: the item now playing was loaded
 * with its old flag, and without this the next progress tick would mark it played again.
 */
private suspend fun unmarkPlayedAfterJump(
    selected: List<SleepCompletion>,
    repository: TtsRoadRepository,
    context: Context,
    session: SessionState,
): PlayerActionFeedback {
    val byId = selected.associateBy { it.chapterId }
    val chaptersByFiction = selected.groupBy({ it.fictionId }, { it.chapterId })
    val history = ServiceLocator.playbackHistory(context).snapshots
    return try {
        val ids = repository.markPlayedChanges(chaptersByFiction, played = false, asSession = session) { chapter ->
            byId[chapter.resolvedChapterId]?.observedSince(history.value)?.stillAppliesTo(chapter) == true
        }
        ServiceLocator.playedMarks.remember(ids, played = false)
        val cache = ServiceLocator.libraryCache(context)
        val affected = ids.toSet()
        chaptersByFiction.forEach { (fictionId, chapterIds) ->
            val changed = chapterIds.filter { it in affected }
            if (changed.isNotEmpty()) cache.applyPlayed(fictionId, changed, played = false)
        }
        val kept = selected.size - ids.size
        PlayerActionFeedback(
            "Marked ${listeningPlural(ids.size, "chapter")} unplayed." +
                if (kept == 0) "" else " Kept ${listeningPlural(kept, "chapter")} with other progress.",
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PlayerActionFeedback(e.userMessage("Could not mark chapters unplayed"), danger = true)
    }
}

/** Headings for groups of preferences within each category. */
internal enum class SettingsSection(val title: String) {
    Session("Session"),
    AccountSecurity("Account security"),
    Server("Server"),
    Notifications("Notifications"),
    Playback("Playback"),
    Offline("Offline"),
    ServerStorage("Server storage"),
    PodcastFeeds("Podcast feeds"),
    ListeningState("Listening state"),
    FictionHunt("Fiction Hunt"),
    Shelf("Your shelf"),
    AudiobookExports("Audiobook exports"),
    App("App"),
}

/**
 * One of Settings' bands, headed by the app's section rule.
 *
 * Internal rather than private because two of the bands are drawn from their own files --
 * account security and server storage moved out of here long ago, and a header that only
 * [SettingsScreen] could draw is most of why those two ended up with a caption instead.
 */
@Composable
internal fun SettingsSectionHeader(section: SettingsSection) {
    Text(
        text = section.title,
        style = MaterialTheme.typography.titleLarge,
        color = AarisColor.Ink,
        modifier = Modifier.semantics { heading() },
    )
}

/**
 * The content destinations that used to masquerade as settings (#161).
 *
 * Capability checks stay at the hub, matching the screens and writes they lead to. Listening stats
 * is always present because its device-local half works without server support; the player entry is
 * visible but disabled when there is neither loaded media nor history, so the map stays stable.
 */
@Composable
private fun ListeningScreen(
    padding: PaddingValues,
    session: SessionState,
    repository: TtsRoadRepository,
    playerState: PlayerUiState,
    onOpenFiction: (FictionSummary) -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenPronunciationReports: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenNewChapters: () -> Unit,
    unreadNewChapters: Int,
    readyNewChapters: Int,
    updateBooks: List<ChapterNotificationFiction>,
) {
    val context = LocalContext.current
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    val capabilitiesResolved by repository.currentCapabilitiesResolved.collectAsStateWithLifecycle()
    val historyStore = remember { ServiceLocator.playbackHistory(context) }
    val hasHistory by remember(historyStore) {
        historyStore.snapshots.map { it.isNotEmpty() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)

    ListeningScreenBody(
        padding = padding,
        hasMedia = playerState.hasMedia,
        hasHistory = hasHistory,
        onThisPhone = { OnThisPhone(session, playerState, onOpenFiction, onOpenPlayer) },
        canOpenQueue = capabilities.queue,
        canOpenBookmarks = capabilities.bookmarks,
        canOpenPronunciationReports = capabilities.pronunciationReports,
        canOpenLogs = canReadServerLogs(capabilities, session.isAdmin),
        canOpenNewChapters = canUseChapterNotifications(capabilities, session, capabilitiesResolved),
        unreadNewChapters = unreadNewChapters,
        readyNewChapters = readyNewChapters,
        updateBooks = updateBooks,
        onOpenPlayer = onOpenPlayer,
        onOpenBookmarks = onOpenBookmarks,
        onOpenPronunciationReports = onOpenPronunciationReports,
        onOpenQueue = onOpenQueue,
        onOpenStats = onOpenStats,
        onOpenLogs = onOpenLogs,
        onOpenNewChapters = onOpenNewChapters,
    )
}

/** Data-and-lambdas body so the new root and its capability gates are JVM-renderable. */
@Composable
internal fun ListeningScreenBody(
    padding: PaddingValues = PaddingValues(),
    hasMedia: Boolean,
    hasHistory: Boolean,
    canOpenQueue: Boolean,
    canOpenBookmarks: Boolean,
    canOpenPronunciationReports: Boolean,
    canOpenLogs: Boolean,
    canOpenNewChapters: Boolean = false,
    /** Everything unresolved, converting chapters included. Zero draws no count at all. */
    unreadNewChapters: Int = 0,
    /** Of those, how many can be played now — the part of the count worth going to the list for. */
    readyNewChapters: Int = 0,
    updateBooks: List<ChapterNotificationFiction> = emptyList(),
    onOpenPlayer: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onOpenPronunciationReports: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onOpenNewChapters: () -> Unit = {},
    onThisPhone: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (canOpenNewChapters) {
            ChapterUpdatesCard(
                books = updateBooks,
                summary = chapterCountSummary(unreadNewChapters, readyNewChapters),
                onOpen = onOpenNewChapters,
            )
        }
        AarisCard(Modifier.fillMaxWidth()) {
            DestinationRow(
                title = when {
                    hasMedia -> "Now playing"
                    hasHistory -> "Player and jump back"
                    canOpenBookmarks -> "Listening history"
                    else -> "Player"
                },
                description = when {
                    hasMedia -> "Return to the current chapter"
                    hasHistory -> "Pick up from a recent listening position"
                    canOpenBookmarks -> "Jump back to a position from another device"
                    else -> "Start a chapter from Home or Browse"
                },
                icon = R.drawable.ic_headphones,
                enabled = hasMedia || hasHistory || canOpenBookmarks,
                onClick = onOpenPlayer,
            )
            if (canOpenQueue) {
                DestinationDivider()
                DestinationRow("Up next", "Your queue across devices", R.drawable.ic_queue_music, onClick = onOpenQueue)
            }
            if (canOpenBookmarks) {
                DestinationDivider()
                DestinationRow("Bookmarks", "Saved moments from all your books", R.drawable.ic_saved, onClick = onOpenBookmarks)
            }
        }
        onThisPhone()
        AarisCard(Modifier.fillMaxWidth()) {
            DestinationRow(
                "Listening stats", "Time listened and books finished", R.drawable.ic_stats,
                tint = AarisColor.Warning, onClick = onOpenStats,
            )
            if (canOpenPronunciationReports) {
                DestinationDivider()
                DestinationRow(
                    "Pronunciation reports", "Words you flagged while listening", R.drawable.ic_audio,
                    tint = AarisColor.Warning, onClick = onOpenPronunciationReports,
                )
            }
        }
        if (canOpenLogs) {
            AarisCard(Modifier.fillMaxWidth()) {
                DestinationRow("Server log", "Imports, conversions and errors", R.drawable.ic_article, onClick = onOpenLogs)
            }
        }
    }
}

@Composable
private fun DestinationDivider() {
    HorizontalDivider(modifier = Modifier.padding(start = 64.dp, end = 16.dp), color = AarisColor.Line)
}

/** Account, listening preferences and app controls have separate surfaces. */
private val settingsGroups = listOf(
    listOf(SettingsCategory.Profile),
    listOf(SettingsCategory.Playback, SettingsCategory.Appearance, SettingsCategory.Storage, SettingsCategory.Library),
    listOf(SettingsCategory.Notifications, SettingsCategory.About),
)

@Composable
internal fun SettingsRootScreen(
    padding: PaddingValues = PaddingValues(),
    onOpenCategory: (SettingsCategory) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        settingsGroups.forEach { group ->
            AarisCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    group.forEachIndexed { index, category ->
                        if (index > 0) {
                            DestinationDivider()
                        }
                        SettingsDestination(category) { onOpenCategory(category) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsDestination(category: SettingsCategory, onClick: () -> Unit) {
    val icon = when (category) {
        SettingsCategory.Profile -> R.drawable.ic_profile
        SettingsCategory.Playback -> R.drawable.ic_headphones
        SettingsCategory.Appearance -> R.drawable.ic_tune
        SettingsCategory.Storage -> R.drawable.ic_download
        SettingsCategory.Library -> R.drawable.ic_books
        SettingsCategory.Notifications -> R.drawable.ic_notifications_none_outlined
        SettingsCategory.About -> R.drawable.ic_app_info
    }
    val tint = when (category) {
        SettingsCategory.Profile -> AarisColor.Accent
        SettingsCategory.Playback, SettingsCategory.Appearance, SettingsCategory.Storage, SettingsCategory.Library -> MaterialTheme.colorScheme.secondary
        SettingsCategory.Notifications, SettingsCategory.About -> AarisColor.Muted
    }
    DestinationRow(category.title, category.description, icon, tint, onClick = onClick)
}

@Composable
internal fun DestinationRow(
    title: String,
    description: String,
    icon: Int,
    tint: Color = MaterialTheme.colorScheme.secondary,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val largeText = LocalDensity.current.fontScale > 1.4f
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = MinTouchTargetSize)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(if (largeText) 32.dp else 38.dp)
                .background(tint.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(icon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                color = if (enabled) AarisColor.Ink else AarisColor.Dim,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = description,
                color = AarisColor.Muted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // At large sizes give the summary and long category names the full remaining width.
        if (enabled && !largeText) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_chevron),
                contentDescription = null,
                tint = AarisColor.Muted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun SettingsScreen(
    padding: PaddingValues,
    session: SessionState,
    repository: TtsRoadRepository,
    category: SettingsCategory,
    onOpenDevices: () -> Unit,
    onShelfCleared: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updateManager = remember { ServiceLocator.updateManager() }
    val updateState by updateManager.state.collectAsStateWithLifecycle()
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    val preferences = remember { ServiceLocator.playbackPreferences(context) }
    val accountPreferenceSync = remember { ServiceLocator.accountPreferenceSync(context) }
    val prefs by preferences.prefs.collectAsStateWithLifecycle(initialValue = PlaybackPrefs())
    val downloads = remember { ServiceLocator.offlineDownloads(context) }
    val downloadPreferences = remember { ServiceLocator.downloadPreferences(context) }
    val downloadPrefs by downloadPreferences.prefs
        .collectAsStateWithLifecycle(initialValue = DownloadPrefs())
    val cacheBytes by downloads.cacheBytes.collectAsStateWithLifecycle()
    val downloadCacheBytes by downloads.downloadCacheBytes.collectAsStateWithLifecycle()
    val streamedBytes by downloads.streamingCacheBytes.collectAsStateWithLifecycle()
    var confirmDeleteDownloads by remember { mutableStateOf(false) }
    var deleteDownloadsError by remember { mutableStateOf<String?>(null) }
    var confirmClearStreamed by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }

    // Podcast URLs (#115) and the listening-state backup (#116). Both are Settings-side and both
    // load on demand rather than on entry: neither is looked at often, and a Settings screen that
    // spends two requests every time it is opened to read the version number is a worse trade.
    var feeds by remember { mutableStateOf<FeedsResponse?>(null) }
    var feedsError by remember { mutableStateOf<String?>(null) }
    var confirmRotateFeed by remember { mutableStateOf(false) }
    // Emptying the shelf (#179). The count is loaded when the button is pressed rather than on
    // entry, for the same reason the feed list is: this screen is opened to read a version number
    // far more often than to do any of this, and the confirmation is the only thing that needs it.
    var confirmEmptyShelf by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var unsyncedAtSignOut by remember { mutableStateOf<Int?>(null) }
    var shelfCount by remember { mutableStateOf<Int?>(null) }
    var shelfNote by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(capabilities.feedUrls, category) {
        feeds = if (!capabilities.feedUrls || category != SettingsCategory.Library) {
            null
        } else {
            runCatching { repository.feeds() }
                .onFailure { feedsError = it.userMessage("Could not load your feed links") }
                .getOrNull()
        }
    }

    // Finished M4B exports (#113). Two gates, like every other admin surface: the capability says
    // the server has the route, `is_admin` says this account may reach it. Asking without the
    // second is a 403 the user cannot act on.
    var exports by remember { mutableStateOf<AudiobookExportsResponse?>(null) }
    var exportsError by remember { mutableStateOf<String?>(null) }
    val canListExports = capabilities.audiobookExport && session.isAdmin

    LaunchedEffect(canListExports, category) {
        exportsError = null
        exports = if (!canListExports || category != SettingsCategory.Library) {
            null
        } else {
            runCatching { repository.audiobookExports() }
                .onFailure { exportsError = it.userMessage("Could not load the export list") }
                .getOrNull()
        }
    }

    // The cache is only measured on demand: it means walking the cache index off the main thread.
    LaunchedEffect(category) {
        if (category == SettingsCategory.Storage) downloads.refreshCacheBytes()
    }

    // Re-read on resume so returning from system settings reflects the new state.
    var notificationsOn by remember { mutableStateOf(notificationsEnabled(context)) }
    LifecycleResumeEffect(Unit) {
        notificationsOn = notificationsEnabled(context)
        onPauseOrDispose { }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (category == SettingsCategory.Profile) {
        SettingsSectionHeader(SettingsSection.Session)
        AarisCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SettingsItem(label = "Server", value = session.serverUrl)
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                SettingsItem(label = "User", value = session.username.orEmpty())
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                SettingsItem(label = "Role", value = if (session.isAdmin) "Admin" else "User")
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                MetaText(
                    text = "Every phone, tablet or car head unit signed in to this account.",
                    color = AarisColor.Dim,
                )
                OutlinedButton(onClick = onOpenDevices) {
                    Text("Device sessions")
                }
            }
        }

        ServerAddressSettings(session = session, repository = repository)

        if (capabilities.accountSecurity) {
            AccountSecuritySettings(repository = repository)
        }

        }

        if (category == SettingsCategory.About) {
        SettingsSectionHeader(SettingsSection.Server)
        AarisCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsItem(
                    label = "Version",
                    value = capabilities.serverVersion ?: "Not reported",
                )
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                MetaText(
                    text = "What this server can do. The app hides anything it cannot back, so a " +
                        "control you expected and cannot find is usually explained here.",
                    color = AarisColor.Dim,
                )
                val rows = remember(capabilities.advertised) {
                    CapabilityCatalog.rows(capabilities.advertised)
                }
                if (rows.isEmpty()) {
                    // A server too old to answer /capabilities at all, or one not reached yet.
                    // Listing every feature as unsupported would be a guess presented as fact.
                    MetaText(
                        text = "This server did not say. Anything added since it was built is " +
                            "assumed unavailable.",
                        color = AarisColor.Muted,
                    )
                } else {
                    rows.forEach { row ->
                        if (row.note != null) {
                            // A long note would leave a weighted feature label with no width.
                            Column(
                                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                MetaText(text = row.label, color = AarisColor.Ink)
                                MetaText(text = row.note, color = AarisColor.Muted)
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                MetaText(
                                    text = row.label,
                                    color = if (row.supported) AarisColor.Ink else AarisColor.Dim,
                                    modifier = Modifier.weight(1f),
                                )
                                MetaText(
                                    text = if (row.supported) "Yes" else "No",
                                    color = if (row.supported) AarisColor.Ok else AarisColor.Dim,
                                )
                            }
                        }
                    }
                }
            }
        }

        }

        if (category == SettingsCategory.Notifications) {
            AarisCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetaText(
                        text = if (notificationsOn) {
                            "Notifications are on. Manage playback and new-chapter channels in system settings."
                        } else {
                            "Notifications are off — lockscreen and shade controls " +
                                "will not appear during playback."
                        },
                        color = if (notificationsOn) AarisColor.Muted else AarisColor.Danger,
                    )
                    OutlinedButton(
                        onClick = {
                            context.startActivity(appNotificationSettingsIntent(context.packageName))
                        },
                    ) {
                        Text("Open notification settings")
                    }
                }
            }
        }

        if (category == SettingsCategory.Appearance) {
            AarisCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val titleStyle = MaterialTheme.typography.titleMedium
                    MetaText(
                        text = "These settings apply across the app on this phone. Use Appearance in Read along to change the reading page.",
                        color = AarisColor.Dim,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTargetSize)
                            .toggleable(
                                value = prefs.nightMode,
                                role = Role.Switch,
                                onValueChange = { scope.launch { preferences.setNightMode(it) } },
                            )
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Night mode", style = titleStyle)
                            Spacer(modifier = Modifier.height(2.dp))
                            MetaText(
                                text = "Use dimmer text on a black background.",
                                color = AarisColor.Dim,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = prefs.nightMode,
                            onCheckedChange = null,
                        )
                    }

                    HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)

                    ReadableTextSetting(
                        enabled = LocalReadableText.current,
                        onEnabledChange = { scope.launch { preferences.setReadableText(it) } },
                    )
                }
            }
        }

        // One band, not two. Skip silence and volume boost were their own card under their own
        // caption, which read as a second subject; they are the same one -- how a chapter sounds
        // once it is playing -- and splitting them meant the reader had to know which of two
        // look-alike cards a preference had been filed under (#162).
        if (category == SettingsCategory.Playback) {
        AarisCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val titleStyle = MaterialTheme.typography.titleMedium
                val choiceHeading = Modifier.semantics { heading() }
                Text("Skip interval", modifier = choiceHeading, style = titleStyle)
                AarisChoiceRow(
                    options = SkipIntervalOptionsMs,
                    selected = prefs.skipIntervalMs,
                    label = ::formatSkipInterval,
                    onSelect = {
                        scope.launch {
                            preferences.setSkipIntervalMs(it)
                            // The widget's skip labels come from this preference, and nothing
                            // else redraws a widget while playback is paused (#335).
                            runCatching { NowPlayingWidget().updateAll(context) }
                        }
                    },
                )
                MetaText(
                    text = "Applies to the player, mini player, car, widget and lock screen. " +
                        PreferenceScope.DevicePlayer,
                    color = AarisColor.Dim,
                )
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MinTouchTargetSize)
                        .toggleable(
                            value = prefs.headsetButtonsSeek,
                            role = Role.Switch,
                            onValueChange = { scope.launch { preferences.setHeadsetButtonsSeek(it) } },
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Skip with headset and car buttons", style = titleStyle)
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(
                            text = "Next and previous use your skip interval. Most earbuds use two or three taps. " +
                                "Turn off to change chapters. " + PreferenceScope.DevicePlayer,
                            color = AarisColor.Dim,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = prefs.headsetButtonsSeek,
                        onCheckedChange = null,
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Playback speed", modifier = Modifier.weight(1f), style = titleStyle)
                    Text(formatSpeed(prefs.speed), style = titleStyle, color = AarisColor.Muted)
                }
                MetaText(
                    text = "Change speed in the player. " + PreferenceScope.DevicePlayer,
                    color = AarisColor.Dim,
                )
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                Text("Sleep timer default", modifier = choiceHeading, style = titleStyle)
                AarisChoiceRow(
                    options = SleepTimerDefaultOptions,
                    selected = prefs.sleepTimerDefaultMinutes,
                    label = ::formatSleepTimerDefault,
                    onSelect = {
                        scope.launch { accountPreferenceSync.setSleepTimerDefaultMinutes(it) }
                    },
                )
                val timerNote = if (prefs.sleepTimerDefaultMinutes > 0) {
                    "The player highlights this duration. Automatic timers and media controls use it. "
                } else {
                    "Choose a duration in the player. Automatic timers and media controls start at " +
                        "${SleepTimerController.ButtonFallbackMinutes} minutes. "
                }
                MetaText(
                    text = timerNote + PreferenceScope.account(capabilities.playerPreferences),
                    color = AarisColor.Dim,
                )
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                Text("Automatic sleep timer", modifier = choiceHeading, style = titleStyle)
                AarisChoiceRow(
                    options = SleepAutoArmOptions,
                    selected = prefs.sleepAutoArmFromHour,
                    label = { if (it < 0) "Off" else "%02d:00".format(it) },
                    onSelect = { scope.launch { preferences.setSleepAutoArmFromHour(it) } },
                )
                val cutoff = "%02d:00".format(SleepAutoArmEndHour)
                MetaText(
                    text = "Your first listen between the selected hour and $cutoff starts the default timer. " +
                        "Cancel it to keep it off for the night. " + PreferenceScope.DevicePlayer,
                    color = AarisColor.Dim,
                )
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MinTouchTargetSize)
                        .toggleable(
                            value = prefs.autoMarkPlayed,
                            role = Role.Switch,
                            onValueChange = {
                                scope.launch { accountPreferenceSync.setAutoMarkPlayed(it) }
                            },
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Mark chapters played automatically", style = titleStyle)
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(
                            text = "Chapters count as played near the end. You can always mark them yourself. " +
                                PreferenceScope.account(capabilities.playerPreferences),
                            color = AarisColor.Dim,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = prefs.autoMarkPlayed,
                        onCheckedChange = null,
                    )
                }

                if (capabilities.playbackSkips && capabilities.playerPreferences) {
                    HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                    PlaybackSkipsSetting(
                        enabled = prefs.skipAdSegments,
                        onEnabledChange = {
                            scope.launch { accountPreferenceSync.setSkipAdSegments(it) }
                        },
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MinTouchTargetSize)
                        .toggleable(
                            value = prefs.skipSilence,
                            role = Role.Switch,
                            onValueChange = { scope.launch { preferences.setSkipSilence(it) } },
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Skip silence", style = titleStyle)
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(
                            text = "Shorten long pauses around headings and scene breaks. Off by default. " +
                                PreferenceScope.DevicePlayer,
                            color = AarisColor.Dim,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = prefs.skipSilence,
                        onCheckedChange = null,
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)

                Text("Volume boost", modifier = choiceHeading, style = titleStyle)
                MetaText(
                    text = "Make quiet chapters easier to hear. " + PreferenceScope.DevicePlayer,
                    color = AarisColor.Dim,
                )
                AarisChoiceRow(
                    options = VolumeBoost.entries,
                    selected = prefs.volumeBoost,
                    label = { it.label },
                    onSelect = { scope.launch { preferences.setVolumeBoost(it) } },
                )
            }
        }

        }

        if (category == SettingsCategory.Storage) {
        SettingsSectionHeader(SettingsSection.Offline)
        AarisCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MinTouchTargetSize)
                        .toggleable(
                            value = downloadPrefs.wifiOnly,
                            role = Role.Switch,
                            onValueChange = { scope.launch { downloadPreferences.setWifiOnly(it) } },
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        MetaText(text = "Download on Wi-Fi only")
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(
                            text = "A chapter is tens of megabytes. Off lets downloads run on " +
                                "mobile data. Queued chapters wait for a connection either way, " +
                                "so nothing is lost by leaving this on.",
                            color = AarisColor.Dim,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = downloadPrefs.wifiOnly,
                        onCheckedChange = null,
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)

                MetaText(text = "Keep chapters ahead")
                AarisChoiceRow(
                    options = KeepAheadChoices,
                    selected = downloadPrefs.keepAheadChapters,
                    label = { if (it == 0) "Off" else it.toString() },
                    onSelect = { scope.launch { downloadPreferences.setKeepAheadChapters(it) } },
                )
                MetaText(
                    text = if (downloadPrefs.keepAheadChapters <= 0) {
                        "Off. Chapters are downloaded only when you ask for them, so losing " +
                            "signal mid-book stops playback."
                    } else {
                        "${downloadPrefs.keepAheadChapters} chapters are kept on the phone as you " +
                            "listen, starting with the one playing, so a tunnel or a dead zone " +
                            "does not stop playback. They are deleted again once you are past " +
                            "them; chapters you downloaded yourself are never touched."
                    },
                    color = AarisColor.Dim,
                )

                // Rides on the new-chapter poll, which only runs where the server has follows and notices.
                if (capabilities.notifications && capabilities.follows) {
                    HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTargetSize)
                            .toggleable(
                                value = downloadPrefs.autoDownloadNewChapters,
                                role = Role.Switch,
                                onValueChange = { scope.launch { downloadPreferences.setAutoDownloadNewChapters(it) } },
                            )
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            MetaText(text = "Download new chapters")
                            Spacer(modifier = Modifier.height(2.dp))
                            MetaText(
                                text = "When a book you follow has a new chapter ready, it is " +
                                    "downloaded (on Wi-Fi only if that is on). With the app closed it " +
                                    "may wait until you next open it. These are kept until you " +
                                    "delete them.",
                                color = AarisColor.Dim,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = downloadPrefs.autoDownloadNewChapters,
                            onCheckedChange = null,
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)

                MetaText(text = "Keep streamed audio")
                AarisChoiceRow(
                    options = StreamingCacheChoices,
                    selected = downloadPrefs.streamingCacheBytes,
                    label = ::streamingCacheChoiceLabel,
                    onSelect = { scope.launch { downloadPreferences.setStreamingCacheBytes(it) } },
                )
                MetaText(
                    text = if (downloadPrefs.streamingCacheBytes == StreamingCacheUnlimited) {
                        "Everything you play is kept, so replaying it never touches the server. " +
                            "Nothing is ever dropped, so this grows for as long as you use the app."
                    } else {
                        "Chapters you play are kept so replaying them is free. Past " +
                            "${formatStorageSize(downloadPrefs.streamingCacheBytes)} the ones you " +
                            "have not touched in longest are dropped, and play again from the " +
                            "server if you want them. Downloads are in a separate store and are " +
                            "never touched by this."
                    },
                    color = AarisColor.Dim,
                )

                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)

                SettingsItem(label = "Storage used", value = formatStorageSize(cacheBytes))
                SettingsItem(label = "— Downloaded", value = formatStorageSize(downloadCacheBytes))
                SettingsItem(label = "— Streamed", value = formatStorageSize(streamedBytes))
                MetaText(
                    text = "Downloaded chapters are never deleted automatically. Streamed audio is, " +
                        "once it is over the size above.",
                    color = AarisColor.Dim,
                )
                MetaText(
                    text = "Clears ${formatStorageSize(streamedBytes)} of audio cached while streaming. " +
                        "Downloaded chapters stay on this phone. Cleared chapters stream from the " +
                        "server again the next time you play them.",
                    color = AarisColor.Dim,
                )
                OutlinedButton(
                    onClick = {
                        if (streamedBytes >= 100L * 1024L * 1024L) {
                            confirmClearStreamed = true
                        } else {
                            downloads.clearStreamingCache()
                        }
                    },
                    enabled = streamedBytes > 0,
                ) {
                    Text("Clear streamed audio")
                }
                OutlinedButton(
                    onClick = { confirmDeleteDownloads = true },
                    enabled = cacheBytes > 0,
                ) {
                    Text("Delete all downloads")
                }
                DownloadsOverview(
                    downloads = downloads,
                    cache = remember { ServiceLocator.libraryCache(context) },
                    onError = { deleteDownloadsError = it },
                )
                deleteDownloadsError?.let { ErrorLine(it) }
            }
        }

        // The other storage figure, and until now the one nobody could see from here: how much disk
        // the *server* is using, per fiction (#124). It sits next to the phone's own cache card
        // because "storage" used to mean only the download cache, while the volume actually at risk
        // of filling up is the one the MP3s are written to. Read-only — every reclamation stays on
        // the web console, deliberately.
        ServerStorageSettings(
            capabilities = capabilities,
            isAdmin = session.isAdmin,
            repository = repository,
        )
        }

        // Serving a private podcast feed is what TTSRoad is for, and the phone is where a podcast
        // app lives — so getting a tokenised URL onto the phone used to mean mailing it to yourself
        // from a laptop (#115). Share rather than copy, because handing the URL straight to a
        // podcast app is the actual goal.
        if (category == SettingsCategory.Library && capabilities.feedUrls) {
            SettingsSectionHeader(SettingsSection.PodcastFeeds)
            AarisCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetaText(
                        text = "These carry a private token for your account. Treat them like a " +
                            "password — anyone holding one can read your library.",
                        color = AarisColor.Dim,
                    )
                    feedsError?.let { ErrorLine(it) }
                    val library = feeds?.library
                    ShareUrlRow(
                        label = "Every book, newest first",
                        url = library?.feedUrl,
                        onShare = { shareText(context, it, "Podcast feed") },
                    )
                    ShareUrlRow(
                        label = "OPML — subscribe to every per-book feed at once",
                        url = library?.opmlUrl,
                        onShare = { shareText(context, it, "OPML") },
                    )
                    HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                    MetaText(
                        text = "Regenerating revokes both links. Every podcast app you gave the " +
                            "old ones to stops working until you hand it the new one.",
                        color = AarisColor.Dim,
                    )
                    OutlinedButton(
                        onClick = { confirmRotateFeed = true },
                        enabled = library?.feedUrl != null && !isBusy,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AarisColor.Warning),
                    ) {
                        Text("Regenerate links")
                    }
                }
            }
        }

        // "Audio can always be made again. Where you are in a four-hundred-chapter serial cannot."
        // The phone writes most of that state and could not save a copy of it (#116).
        if (category == SettingsCategory.Library && capabilities.listeningStateBackup) {
            SettingsSectionHeader(SettingsSection.ListeningState)
            ListeningStateSettings(repository, session)
        }

        // The Fiction Hunt report (#566), beside the backup because it is the other file this
        // account can take away with it. Its own file, so it owns its state and picker.
        if (category == SettingsCategory.Library && capabilities.fictionHunt) {
            FictionHuntSettings(repository = repository)
        }

        // Emptying the shelf, under the backup and away from the library screen on purpose: the
        // web console moved it off its dashboard for the same reason (TTSRoad#219). This is done
        // once, if ever — usually right after the upgrade that handed you a shelf you did not pick
        // — and it does not belong beside a control pressed every day.
        //
        // Gated on `bulkUnfollow`, not on `follows`: a server can have follow and unfollow without
        // this one route, and that is exactly the server the flag exists to describe.
        if (category == SettingsCategory.Library && capabilities.bulkUnfollow) {
            SettingsSectionHeader(SettingsSection.Shelf)
            AarisCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetaText(
                        text = "Per-user libraries arrived by following every book that already " +
                            "existed, so a shelf nobody picked is the usual starting state — and " +
                            "every one of those follows can raise a new-chapter notice.",
                        color = AarisColor.Dim,
                    )
                    shelfNote?.let {
                        MetaText(text = it, color = AarisColor.Ok)
                        ErrorDetails(details = lastErrorDetailsFor(it))
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isBusy = true
                                shelfNote = null
                                // Ask what the shelf holds before promising a number in the
                                // confirmation. A count that failed to load is not shown as zero:
                                // the dialog drops the number rather than inventing a reassuring
                                // one for a destructive action.
                                shelfCount = runCatching {
                                    repository.library().followingIds.size
                                }.getOrNull()
                                isBusy = false
                                confirmEmptyShelf = true
                            }
                        },
                        enabled = !isBusy,
                    ) {
                        Text("Empty my shelf")
                    }
                }
            }
        }

        // Whole-book M4B files the server has already made (#113). Read-only and admin-only,
        // exactly as the server has it: starting an export and deleting one stay on the web
        // console. The app deliberately does not *play* these — it streams a fiction chapter by
        // chapter with a position per chapter, and one multi-gigabyte file carrying a single
        // position is a downgrade, not a feature. What they are for is another audiobook player.
        if (category == SettingsCategory.Library && canListExports) {
            SettingsSectionHeader(SettingsSection.AudiobookExports)
            AarisCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetaText(
                        text = "Finished M4B files on this server, for handing to another " +
                            "audiobook player. Making one and deleting one are still jobs for " +
                            "the web console.",
                        color = AarisColor.Dim,
                    )
                    exportsError?.let { ErrorLine(it) }
                    // ffmpeg is reported per request, not as a capability: the route existing and
                    // the machine behind it being able to encode are two different questions, and
                    // an empty list would answer the wrong one.
                    audiobookExportEncoderNote(exports)?.let {
                        MetaText(text = it, color = AarisColor.Warning)
                    }
                    val rows = remember(exports, session.serverUrl) {
                        audiobookExportRows(exports) {
                            ServerUrls.rewriteHost(it, session.serverUrl)
                        }
                    }
                    if (rows.isEmpty()) {
                        // The error above already says why an empty list is empty, when it is.
                        if (exportsError == null) {
                            MetaText(
                                text = if (exports == null) {
                                    "Loading…"
                                } else {
                                    "Nothing has been exported on this server yet."
                                },
                                color = AarisColor.Muted,
                            )
                        }
                    } else {
                        MetaText(
                            text = "A download carries your account's bearer token, so these links " +
                                "do nothing in a plain browser. Share one to something that can " +
                                "send the header.",
                            color = AarisColor.Dim,
                        )
                        rows.forEachIndexed { index, row ->
                            if (index > 0) {
                                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                            }
                            AudiobookExportListItem(
                                row = row,
                                onShare = { shareText(context, it, row.title) },
                            )
                        }
                    }
                }
            }
        }

        if (category == SettingsCategory.Library && !capabilities.feedUrls &&
            !capabilities.listeningStateBackup && !capabilities.fictionHunt &&
            !capabilities.bulkUnfollow && !canListExports
        ) {
            MetaText(text = "This server does not offer library sharing or backup tools.", color = AarisColor.Muted)
        }

        if (category == SettingsCategory.About) {
        SettingsSectionHeader(SettingsSection.App)
        AarisCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsItem(label = "Version", value = BuildConfig.VERSION_NAME)
                val signerDigests = remember { installedSignerDigests(context) }
                signerDigests.forEach { SettingsItem(label = "Signed with (SHA-256)", value = it) }
                CrashReportingSetting()
                OutlinedButton(
                    onClick = {
                        val report = diagnosticsReport(
                            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            androidVersion = "${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
                            device = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
                            capabilities = capabilities,
                            lastError = LastError.latest,
                            serverAddresses = session.knownAddresses,
                        )
                        copyToClipboard(context, "TTSRoad diagnostics", report)
                    },
                ) { Text("Copy diagnostics") }
                AutoUpdateCheckSetting()
                updateStatusText(updateState)?.let { (text, isError) ->
                    MetaText(text = text, color = if (isError) AarisColor.Danger else AarisColor.Muted)
                }
                OutlinedButton(
                    onClick = { scope.launch { updateManager.check(BuildConfig.VERSION_NAME, manual = true) } },
                    enabled = updateState !is UpdateState.Checking && updateState !is UpdateState.Downloading,
                ) {
                    Text(if (updateState is UpdateState.Checking) "Checking…" else "Check for updates")
                }
            }
        }

        }

        if (category == SettingsCategory.Profile) {
        // A danger action behind a confirmation, not the page's primary button (#339): one stray
        // tap used to sign out, and getting back in means retyping the server address and password.
        OutlinedButton(
            onClick = { confirmSignOut = true },
            enabled = !isBusy,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AarisColor.Danger),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isBusy) "Signing out" else "Sign out")
        }
        }
    }

    val progressSync = remember { ServiceLocator.progressSync(context) }
    fun startSignOut(force: Boolean) {
        if (isBusy) return
        isBusy = true
        scope.launch {
            try {
                val step = signOut(
                    force = force,
                    flush = { progressSync.flushBeforeSignOut() },
                    logout = { repository.logout() },
                )
                if (step is SignOutStep.Unsynced) unsyncedAtSignOut = step.positions
            } finally {
                isBusy = false
            }
        }
    }

    if (confirmSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            body = "This phone stops playing and syncing until you sign in again, which needs the " +
                "server address and your password. We will try to sync this phone's pending " +
                "listening progress first and warn you if any remains unsent. Progress already on " +
                "the server stays there.",
            confirmLabel = "Sign out",
            onDismiss = { confirmSignOut = false },
            onConfirm = {
                confirmSignOut = false
                startSignOut(force = false)
            },
        )
    }

    unsyncedAtSignOut?.let { positions ->
        ConfirmDialog(
            title = "Progress not synced",
            body = unsyncedSignOutMessage(positions),
            confirmLabel = "Sign out anyway",
            onDismiss = { unsyncedAtSignOut = null },
            onConfirm = {
                unsyncedAtSignOut = null
                startSignOut(force = true)
            },
        )
    }

    if (confirmEmptyShelf) {
        val count = shelfCount
        ConfirmDialog(
            title = "Empty your shelf?",
            // The count is the promise, so it leads. When it could not be loaded the sentence is
            // written without it rather than around a zero: "Remove 0 books" reads as "this will do
            // nothing", which is the one thing it must not say before a destructive confirmation.
            body = buildString {
                append(
                    when (count) {
                        null -> "Every book you follow is removed from your shelf. "
                        1 -> "The one book you follow is removed from your shelf. "
                        else -> "All $count books you follow are removed from your shelf. "
                    },
                )
                append(
                    "Nothing is deleted on the server: every book stays, stays findable in " +
                        "Browse, and keeps your positions, bookmarks and played marks if you " +
                        "follow it again. Any new-chapter notices you are holding go with the " +
                        "follows.",
                )
            },
            confirmLabel = "Empty shelf",
            onDismiss = { confirmEmptyShelf = false },
            onConfirm = {
                confirmEmptyShelf = false
                scope.launch {
                    isBusy = true
                    // Not swallowed: the user confirmed a destructive action against a stated
                    // number and is owed the outcome. Reporting "removed 0" for a call that never
                    // landed would read as "there was nothing there".
                    shelfNote = runCatching { repository.unfollowAllFictions() }
                        .fold(
                            onSuccess = { removed ->
                                if (removed != null) {
                                    ServiceLocator.libraryCache(context).invalidateFollowing()
                                    onShelfCleared()
                                }
                                when (removed) {
                                    null -> "This server cannot empty a shelf in one call."
                                    0 -> "Your shelf was already empty."
                                    1 -> "One book removed from your shelf."
                                    else -> "$removed books removed from your shelf."
                                }
                            },
                            onFailure = { "Could not empty your shelf: ${it.userMessage("unknown error")}" },
                        )
                    shelfCount = null
                    isBusy = false
                }
            },
        )
    }

    if (confirmRotateFeed) {
        ConfirmDialog(
            title = "Regenerate feed links?",
            body = "Your combined feed and OPML links are replaced with new ones. Every podcast " +
                "app you have already given the old links to stops receiving new chapters until " +
                "you hand it the new URL. Nothing is deleted and no progress is lost.",
            confirmLabel = "Regenerate",
            onDismiss = { confirmRotateFeed = false },
            onConfirm = {
                confirmRotateFeed = false
                scope.launch {
                    isBusy = true
                    feedsError = null
                    runCatching { repository.rotateLibraryFeed() }
                        .onSuccess { rotated ->
                            // The rotate answer carries the new pair, so nothing has to re-fetch
                            // the whole feed list to show a URL that just changed.
                            rotated?.let {
                                feeds = feeds?.copy(
                                    library = LibraryFeed(
                                        feedTokenVersion = it.feedTokenVersion,
                                        feedUrl = it.feedUrl,
                                        opmlUrl = it.opmlUrl,
                                    ),
                                )
                            } ?: run { feedsError = "This server cannot regenerate those links." }
                        }
                        .onFailure { feedsError = it.userMessage("Could not regenerate your links") }
                    isBusy = false
                }
            },
        )
    }

    if (confirmClearStreamed) {
        ConfirmDialog(
            title = "Clear streamed audio?",
            body = "${formatStorageSize(streamedBytes)} of audio cached while streaming will be " +
                "removed. Downloaded chapters and playback progress stay. Cleared chapters must " +
                "stream from the server again the next time you play them.",
            confirmLabel = "Clear",
            onConfirm = {
                confirmClearStreamed = false
                downloads.clearStreamingCache()
            },
            onDismiss = { confirmClearStreamed = false },
        )
    }

    if (confirmDeleteDownloads) {
        ConfirmDialog(
            title = "Delete all downloads",
            body = "${formatStorageSize(cacheBytes)}\n\nEvery downloaded chapter on this phone is removed, from every " +
                "server you have signed in to, along with the audio kept from streaming. " +
                "Playback progress is stored on the server and is not affected.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { confirmDeleteDownloads = false },
            onConfirm = {
                confirmDeleteDownloads = false
                deleteDownloadsError = if (downloads.removeAll()) {
                    null
                } else {
                    "Could not delete downloads: storage is not writable. Nothing was removed."
                }
            },
        )
    }
}

/**
 * Every bookmark on the account, newest first.
 *
 * Loaded on entry rather than cached, for the same reason the devices list is: it is only ever
 * opened deliberately, and it is shared with the browser, so a stale copy would be showing marks
 * that may have been edited or deleted somewhere else.
 *
 * Only `manual` marks are listed. The `auto` rows in the same table are the jump-back breadcrumbs
 * the web player writes, and a list of chosen marks drowned in them would be useless.
 */
@Composable
private fun BookmarksScreen(
    padding: PaddingValues,
    onPlay: PlaySavedMoment,
    repository: TtsRoadRepository,
    session: SessionState,
    onOpenReader: (AppScreen.Reader) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    var bookmarks by remember { mutableStateOf<List<Bookmark>?>(null) }
    val requests = remember(scope) { ListRequests(scope) }
    val isLoading = requests.loading
    val error = requests.error
    val isBusy = requests.busy
    var confirmDelete by remember { mutableStateOf<Bookmark?>(null) }

    fun load() {
        requests.load("Could not load bookmarks", { repository.bookmarks() }) {
            bookmarks = it.orEmpty()
        }
    }

    LaunchedEffect(Unit) {
        // Painted from the last visit while the refresh runs.
        bookmarks = repository.peekBookmarks()
        load()
    }

    val loaded = bookmarks
    when {
        isLoading && loaded == null && error == null -> LoadingPane(padding)
        loaded == null -> ErrorPane(
            padding = padding,
            message = error ?: "Could not load bookmarks",
            onRetry = ::load,
        )

        else -> FeedbackColumn(padding, error, requests::dismiss) {
            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }

            if (loaded.isEmpty()) {
                SectionHeader(title = "No bookmarks")
                EmptyCard(
                    "Tap the bookmark icon in the player to save your place. Your bookmarks also appear in the browser.",
                )
            } else {
                SectionHeader(
                    title = if (loaded.size == 1) "1 bookmark" else "${loaded.size} bookmarks",
                )
                loaded.forEach { bookmark ->
                    BookmarkCard(
                        bookmark = bookmark,
                        onPlay = onPlay,
                        onOpen = if (capabilities.readAlong && bookmark.chapterId > 0) {
                            {
                                onOpenReader(
                                    AppScreen.Reader(
                                        chapterId = bookmark.chapterId,
                                        savedPositionMs = savedMillis(bookmark.positionSeconds),
                                        title = bookmark.chapterTitle ?: bookmark.resolvedLabel,
                                    ),
                                )
                            }
                        } else {
                            null
                        },
                        onDelete = { confirmDelete = bookmark }.takeIf { !isBusy },
                    )
                }
            }

            OutlinedButton(
                onClick = ::load,
                enabled = !isLoading && !isBusy,
            ) {
                Text("Refresh")
            }
        }
    }

    confirmDelete?.let { bookmark ->
        ConfirmDialog(
            title = "Delete bookmark",
            body = "\"${bookmark.resolvedLabel}\" will be removed here and in the browser.",
            confirmLabel = "Delete it",
            onConfirm = {
                confirmDelete = null
                requests.write("Could not delete the bookmark", after = ::load) {
                    check(repository.deleteBookmark(bookmark.id, owner = session)) { "Bookmarks are unavailable." }
                }
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

@Composable
internal fun BookmarkCard(
    bookmark: Bookmark,
    onPlay: PlaySavedMoment,
    onOpen: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    AarisCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = bookmark.resolvedLabel,
                style = MaterialTheme.typography.titleMedium,
                color = AarisColor.Ink,
            )
            // The payload carries the fiction and chapter titles precisely so a list like this
            // needs no extra request per row.
            bookmark.fictionTitle?.let { MetaText(text = it, color = AarisColor.Muted) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                bookmark.positionLabel?.let { AarisTag(text = it) }
                bookmark.chapterNumber?.let { AarisTag(text = "Ch. ${chapterNumberLabel(it)}") }
            }
            bookmark.note?.let { MetaText(text = it, color = AarisColor.Dim) }
            SavedMomentActions(bookmark.savedMoment(), onPlay, onOpen)
            if (onDelete != null) {
                TextButton(onClick = onDelete) {
                    Text("Delete", color = AarisColor.Danger)
                }
            }
        }
    }
}

/**
 * The mispronunciations captured from the player and the car, newest first (#125).
 *
 * The point of the capture action is that it can be used without looking — at the wheel, on a walk,
 * with the phone locked — and the price of that is a press with no visible result. This screen is
 * the other half: what did I actually file, and undo the one I fumbled. Nothing else. Resolving a
 * report, reading a whole fiction's, and turning any of them into a pronunciation rule are
 * admin-side and stay on the web's Text Tools page, where the dry run and the impact list live.
 *
 * Open reports only by default, because that is the list that describes outstanding work. The
 * server's `include_resolved` is what the ALL filter asks for, and a resolved row is worth seeing
 * mostly to explain why something you reported has stopped happening.
 */
@Composable
private fun PronunciationReportsScreen(
    padding: PaddingValues,
    onPlay: PlaySavedMoment,
    repository: TtsRoadRepository,
    session: SessionState,
    onOpenReader: (AppScreen.Reader) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    var reports by remember { mutableStateOf<List<PronunciationReport>?>(null) }
    var includeResolved by remember { mutableStateOf(false) }
    val requests = remember(scope) { ListRequests(scope) }
    val isLoading = requests.loading
    val error = requests.error
    val isBusy = requests.busy
    var confirmDelete by remember { mutableStateOf<PronunciationReport?>(null) }

    fun load() {
        val filter = includeResolved
        requests.load(
            "Could not load your pronunciation reports",
            { repository.pronunciationReports(includeResolved = filter) },
        ) { reports = it.orEmpty() }
    }

    LaunchedEffect(Unit) { load() }

    val loaded = reports
    when {
        isLoading && loaded == null && error == null -> LoadingPane(padding)
        loaded == null -> ErrorPane(
            padding = padding,
            message = error ?: "Could not load your pronunciation reports",
            onRetry = ::load,
        )

        else -> PronunciationReportsBody(
            padding = padding,
            reports = if (includeResolved) loaded else loaded.filterNot { it.resolved },
            onDismissError = requests::dismiss,
            onPlay = onPlay,
            isLoading = isLoading,
            error = error,
            includeResolved = includeResolved,
            isBusy = isBusy,
            onSetIncludeResolved = {
                if (includeResolved != it) {
                    includeResolved = it
                    load()
                }
            },
            // Read-along is where a report leads, exactly as a bookmark does: seeing the sentence
            // is how you work out the spelling you could not catch by ear.
            onOpenReader = if (capabilities.readAlong) {
                { report ->
                    onOpenReader(
                        AppScreen.Reader(
                            chapterId = report.chapterId,
                            savedPositionMs = savedMillis(report.positionSeconds),
                            title = report.chapterTitle ?: "Chapter",
                        ),
                    )
                }
            } else {
                null
            },
            onDelete = { confirmDelete = it },
            onRefresh = ::load,
        )
    }

    confirmDelete?.let { report ->
        ConfirmDialog(
            title = "Delete report",
            body = "This report will be removed. It is the undo for a mistaken tap, so it only " +
                "ever removes your own.",
            confirmLabel = "Delete it",
            onConfirm = {
                confirmDelete = null
                requests.write("Could not delete the report", after = ::load) {
                    check(repository.deletePronunciationReport(report.id, owner = session)) { "Reports are unavailable." }
                }
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

/**
 * Everything the reports screen *shows*, with none of what it is wired to.
 *
 * Split out for the same reason [PlayerScreenBody] is: the interesting question — does a report
 * with no word still render as something useful, does the ALL filter say which list you are looking
 * at — is answerable at a stated viewport on the JVM, and none of the repository behind it is.
 */
@Composable
internal fun PronunciationReportsBody(
    padding: PaddingValues,
    reports: List<PronunciationReport>,
    isLoading: Boolean,
    error: String?,
    includeResolved: Boolean,
    isBusy: Boolean,
    onSetIncludeResolved: (Boolean) -> Unit,
    onOpenReader: ((PronunciationReport) -> Unit)?,
    onPlay: PlaySavedMoment? = null,
    onDelete: (PronunciationReport) -> Unit,
    onRefresh: () -> Unit,
    onDismissError: () -> Unit = {},
) {
    FeedbackColumn(padding, error, onDismissError) {
        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
        }

        AarisChoiceRow(
            options = listOf(false, true),
            selected = includeResolved,
            label = { showAll -> if (showAll) "All" else "Open" },
            onSelect = onSetIncludeResolved,
            enabled = !isBusy,
        )

        if (reports.isEmpty()) {
            SectionHeader(title = "Nothing reported")
            EmptyCard(
                if (includeResolved) {
                    "When you hear a mispronunciation, tap the speech icon in the player or the flag in the car."
                } else {
                    "No open reports. Anything you filed has been dealt with in the browser."
                },
            )
        } else {
            SectionHeader(
                title = if (reports.size == 1) "1 report" else "${reports.size} reports",
            )
            reports.forEach { report ->
                PronunciationReportCard(
                    report = report,
                    onPlay = onPlay,
                    onOpen = onOpenReader?.takeIf { report.chapterId > 0 }?.let { open ->
                        { open(report) }
                    },
                    onDelete = { onDelete(report) }.takeIf { !isBusy },
                )
            }
        }

        OutlinedButton(
            onClick = onRefresh,
            enabled = !isLoading && !isBusy,
        ) {
            Text("Refresh")
        }
    }
}

/**
 * One captured moment.
 *
 * The word is the headline when there is one and the position is the headline when there is not,
 * which is the honest ordering: a report filed from a locked phone knows the second it happened
 * and nothing else, and that second is still the whole value of it.
 */
@Composable
internal fun PronunciationReportCard(
    report: PronunciationReport,
    onPlay: PlaySavedMoment?,
    onOpen: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    AarisCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = report.word ?: "Word not captured",
                style = MaterialTheme.typography.titleMedium,
                color = if (report.word == null) AarisColor.Muted else AarisColor.Ink,
            )
            // The payload carries the fiction and chapter titles precisely so a list like this
            // needs no extra request per row.
            report.fictionTitle?.let { MetaText(text = it, color = AarisColor.Muted) }
            report.chapterTitle?.let { MetaText(text = it, color = AarisColor.Dim) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AarisTag(text = formatDuration((report.positionSeconds * 1000).toLong()))
                report.chapterNumber?.let { AarisTag(text = "Ch. ${chapterNumberLabel(it)}") }
                // Only ever an admin's doing, from the web. Worth saying, because "it stopped
                // being wrong" and "nobody has looked at this" are different answers.
                if (report.resolved) {
                    AarisTag(text = "Resolved", color = AarisColor.Accent)
                }
            }
            report.note?.let { MetaText(text = it, color = AarisColor.Dim) }
            SavedMomentActions(report.savedMoment(), onPlay, onOpen)
            if (onDelete != null) {
                TextButton(onClick = onDelete) {
                    Text("Delete", color = AarisColor.Danger)
                }
            }
        }
    }
}

/**
 * The cross-library Up Next queue — the first place in the app it can actually be looked at.
 *
 * The queue has been writable since 0.11.0 and readable nowhere: **Queue first** and **Add to queue**
 * on the chapter sheet put a chapter on a list that could not be seen, corrected or emptied without
 * plugging the phone into a car or opening a browser (#108).
 *
 * Every mutation goes to the server and the answer is what redraws the list. That is not caution
 * for its own sake — the queue is shared with the browser and with Android Auto, so a locally
 * patched copy is a second opinion about state this client does not own. The server's reply to a
 * mutation already carries the whole queue, which is what makes "reload after every write" one
 * request rather than two.
 */
@Composable
private fun QueueScreen(
    padding: PaddingValues,
    session: SessionState,
    repository: TtsRoadRepository,
    playbackController: PlaybackController,
    onOpenPlayer: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    var queue by remember { mutableStateOf<QueueResponse?>(null) }
    var unsupported by remember { mutableStateOf(false) }
    val requests = remember(scope) { ListRequests(scope) }
    val isLoading = requests.loading
    val isBusy = requests.busy
    val error = requests.error
    var confirmClear by remember { mutableStateOf(false) }

    val policy = remember(requests) { QueueEndChoice(requests) }
    fun load() {
        requests.load("Could not load the queue", { repository.queue(session) }) { result ->
            unsupported = result == null
            queue = result
        }
    }

    LaunchedEffect(Unit) { load() }

    // Use the server's full answer. A refresh that began before this request is now obsolete.
    fun mutate(action: suspend () -> QueueAdvanceResponse?) {
        requests.write("Could not change the queue") {
            val response = action()
            if (response == null) {
                unsupported = true
            } else {
                queue = (queue ?: QueueResponse()).copy(items = response.items, total = response.total)
            }
        }
    }

    fun play(item: QueueItem) {
        requests.write("Could not play that chapter") {
            val response = repository.chapters(item.fictionId, playableOnly = true, asSession = session)
            check(response.fiction.id == item.fictionId) { "Refresh Up Next to try this chapter again." }
            check(playbackController.playQueue(
                chapters = response.chapters,
                startChapterId = item.chapterId,
                fiction = response.fiction,
                expectedSession = session,
            )) { "That chapter is no longer available." }
            if (session.isSameSession(repository.currentSession())) onOpenPlayer()
        }
    }

    val loaded = queue
    when {
        isLoading && loaded == null && error == null && !unsupported -> LoadingPane(padding)
        loaded == null && !unsupported -> ErrorPane(
            padding = padding,
            message = error ?: "Could not load the queue",
            onRetry = ::load,
        )

        else -> FeedbackColumn(padding, error, requests::dismiss) {
            if (unsupported) {
                SectionHeader(title = "Not available")
                EmptyCard(
                    "This server has no cross-library queue. Ask whoever set up your server to update it to line chapters " +
                        "up across books.",
                )
                return@FeedbackColumn
            }

            if (isLoading || isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }

            val items = loaded?.items.orEmpty()
            if (items.isEmpty()) {
                SectionHeader(title = "Nothing queued")
                EmptyCard(
                    "Open the three-dot menu beside a chapter and choose Queue first or Add to queue. " +
                        "Your queue also appears in the browser and Android Auto.",
                )
            } else {
                SectionHeader(
                    title = if (items.size == 1) "1 queued" else "${items.size} queued",
                )
                QueueRows(
                    items, isBusy,
                    onReorder = { ids -> mutate { repository.reorderQueue(ids, session) } },
                    onRemove = { item -> mutate { repository.removeFromQueue(listOf(item.rowId), session) } },
                    onPlay = ::play,
                )
            }

            // What happens at the end of the list, next to the list it is about — the same place
            // the web drawer puts it. It is an account preference and the server acts on it inside
            // `advance`. Keep the old value until the server confirms the new one.
            QueueWhenEmptyCard(
                value = policy.pending ?: sanitizeQueueWhenEmpty(loaded?.whenEmpty),
                enabled = (!isBusy || policy.pending != null) && capabilities.queue,
                onSelect = { choice ->
                    policy.select(
                        value = choice,
                        save = { repository.setQueueWhenEmpty(it, session) },
                        saved = { queue = queue?.copy(whenEmpty = it) },
                        refresh = ::load,
                    )
                },
            )
            if (policy.pending != null) {
                MetaText(text = "Saving setting…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = ::load,
                    enabled = !isLoading && !isBusy,
                ) {
                    Text("Refresh")
                }
                if (items.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        enabled = !isBusy,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = AarisColor.Danger,
                        ),
                    ) {
                        Text("Clear queue")
                    }
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Clear queue",
            body = "Every queued chapter is removed, here and in the browser. Nothing is deleted " +
                "and no progress is lost — only the order you lined them up in.",
            confirmLabel = "Clear it",
            onConfirm = {
                confirmClear = false
                mutate { repository.clearQueue(session) }
            },
            onDismiss = { confirmClear = false },
        )
    }
}

/**
 * Where a row dragged [dragPx] pixels from [from] lands, given each row's measured [heights] and the
 * [gapPx] between rows: it passes a neighbour once it is past that neighbour's midpoint.
 */
internal fun queueDropIndex(from: Int, dragPx: Float, heights: List<Int>, gapPx: Float): Int {
    if (from !in heights.indices) return from
    var to = from
    var remaining = dragPx
    while (remaining > 0 && to < heights.lastIndex && remaining > (heights[to + 1] + gapPx) / 2) {
        remaining -= heights[to + 1] + gapPx
        to++
    }
    while (remaining < 0 && to > 0 && -remaining > (heights[to - 1] + gapPx) / 2) {
        remaining += heights[to - 1] + gapPx
        to--
    }
    return to
}

/**
 * The whole order with the item at [index] shifted by [offset], as the row ids the server takes.
 *
 * A complete order rather than a move instruction because that is the endpoint's shape, and it is
 * the right one: the queue is shared, and a "move item 4 up" applied to an order the browser has
 * since changed lands somewhere nobody asked for. An offset that would fall off either end returns
 * the list unchanged, so a caller that gets its guard wrong is a no-op rather than a corruption.
 */
internal fun List<QueueItem>.moveItem(index: Int, offset: Int): List<Int> {
    val target = index + offset
    val ids = map { it.rowId }.toMutableList()
    if (index !in indices || target !in indices) return ids
    ids.add(target, ids.removeAt(index))
    return ids
}

@Composable
internal fun QueueRows(
    items: List<QueueItem>,
    isBusy: Boolean,
    onReorder: (List<Int>) -> Unit,
    onRemove: (QueueItem) -> Unit,
    onPlay: (QueueItem) -> Unit,
) {
    // Only live server rows have IDs. Keep Play usable if an incomplete list arrives.
    val order = items.map { it.id }
    val valid = order.all { it != null && it > 0 } && order.distinct().size == items.size
    val canEdit = valid && !isBusy
    if (!valid) ErrorLine("Refresh Up Next before editing this queue.")
    var dragIndex by remember(order, isBusy) { mutableStateOf(-1) }
    var dragOffset by remember(order, isBusy) { mutableStateOf(0f) }
    val rowHeights = remember { mutableStateMapOf<Int, Int>() }
    val gapPx = with(LocalDensity.current) { 16.dp.toPx() }
    fun endDrag(): Int {
        val to = queueDropIndex(
            from = dragIndex,
            dragPx = dragOffset,
            heights = items.indices.map { rowHeights[it] ?: 0 },
            gapPx = gapPx,
        )
        val from = dragIndex
        dragIndex = -1
        dragOffset = 0f
        return if (from >= 0 && to != from) to - from else 0
    }
    items.forEachIndexed { index, item ->
        QueueRow(
            modifier = Modifier
                .onSizeChanged { rowHeights[index] = it.height }
                .zIndex(if (dragIndex == index) 1f else 0f)
                .graphicsLayer { translationY = if (dragIndex == index) dragOffset else 0f },
            // One request for wherever the row was dropped, not one per step.
            dragHandle = if (!valid) null else Modifier.pointerInput(order, isBusy) {
                if (isBusy) return@pointerInput
                detectDragGestures(
                    onDragStart = { dragIndex = index; dragOffset = 0f },
                    onDrag = { change, delta ->
                        change.consume()
                        dragOffset += delta.y
                    },
                    onDragEnd = {
                        val offset = endDrag()
                        if (offset != 0) onReorder(items.moveItem(index, offset))
                    },
                    onDragCancel = { endDrag() },
                )
            },
            item = item,
            position = index + 1,
            // The ends of the list have nowhere to go, and a disabled arrow says that
            // more honestly than one that silently does nothing.
            onMoveUp = { onReorder(items.moveItem(index, -1)) }
                .takeIf { index > 0 && canEdit },
            onMoveDown = {
                onReorder(items.moveItem(index, 1))
            }.takeIf { index < items.lastIndex && canEdit },
            onRemove = { onRemove(item) }.takeIf { canEdit },
            onPlay = { onPlay(item) }.takeIf { !isBusy },
        )
    }
}

@Composable
internal fun QueueRow(
    modifier: Modifier = Modifier,
    dragHandle: Modifier? = null,
    item: QueueItem,
    position: Int,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    onRemove: (() -> Unit)?,
    onPlay: (() -> Unit)?,
) {
    AarisCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                if (dragHandle != null) {
                    // The arrows below stay as the non-gesture way to reorder (TalkBack, switch access).
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
                            .semantics {
                                contentDescription = "Drag to reorder"
                                customActions = listOfNotNull(
                                    onMoveUp?.let { move -> CustomAccessibilityAction("Move up") { move(); true } },
                                    onMoveDown?.let { move -> CustomAccessibilityAction("Move down") { move(); true } },
                                )
                            }
                            .then(dragHandle),
                        contentAlignment = Alignment.Center,
                    ) {
                        MetaText(text = "≡", color = AarisColor.Muted)
                    }
                }
                MetaText(
                    text = position.toString().padStart(2, '0'),
                    color = AarisColor.Dim,
                    modifier = Modifier.width(32.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.resolvedTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = AarisColor.Ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        item.fictionTitle?.takeIf { it.isNotBlank() },
                        item.audioDuration?.takeIf { item.startPositionSeconds <= 0 }
                            ?.let { formatDuration((it * 1000).toLong()) },
                        "Played".takeIf { item.isPlayed },
                    ).joinToString("  ·  ")
                    if (meta.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(text = meta, color = AarisColor.Dim, maxLines = 2)
                    }
                    if (item.startPositionSeconds > 0) {
                        val at = formatDuration((item.startPositionSeconds * 1000).toLong())
                        val duration = item.audioDuration?.takeIf { it > 0 }?.let { formatDuration((it * 1000).toLong()) }
                        MetaText(
                            text = if (duration != null) "Resume at $at of $duration" else "Resume at $at",
                            color = AarisColor.Ink,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TransportIconButton(
                    icon = Icons.Default.PlayArrow,
                    contentDescription = "Play ${item.resolvedTitle}",
                    enabled = onPlay != null,
                    size = 48.dp,
                    filled = true,
                ) { onPlay?.invoke() }
                Spacer(Modifier.weight(1f))
                TransportIconButton(
                    icon = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Move up",
                    enabled = onMoveUp != null,
                    size = 48.dp,
                ) { onMoveUp?.invoke() }
                TransportIconButton(
                    icon = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Move down",
                    enabled = onMoveDown != null,
                    size = 48.dp,
                ) { onMoveDown?.invoke() }
                TransportIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "Remove from queue",
                    enabled = onRemove != null,
                    size = 48.dp,
                ) { onRemove?.invoke() }
            }
        }
    }
}

/**
 * The account's `queue_when_empty`, which the app has read and acted on since 0.11.0 and never
 * offered a way to change.
 *
 * So the behaviour at the end of a book — stop, or keep going with the oldest unplayed thing in the
 * library — was set in a browser and only ever observed on the phone. The media service reads the
 * server's decision through `advance`, which is exactly why this is a single account-wide control
 * rather than a device setting.
 */
@Composable
internal fun QueueWhenEmptyCard(
    value: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    AarisCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetaText(text = "When the queue runs out")
            MetaText(
                text = "Keep going starts the oldest unplayed chapter from your library. " +
                    PreferenceScope.account(true),
                color = AarisColor.Dim,
            )
            AarisChoiceRow(
                options = listOf(QueueWhenEmptyStop, QueueWhenEmptyContinue),
                selected = value,
                label = { if (it == QueueWhenEmptyContinue) "Keep going" else "Stop" },
                onSelect = onSelect,
                enabled = enabled,
            )
        }
    }
}

/**
 * Every mobile sign-in on this account, and the two ways to end one.
 *
 * Loaded on entry rather than through [dk.perspektiva.ttsroad.data.LibraryCache]: this list is only
 * ever looked at deliberately, and a stale one is worse than a short spinner — the whole point is
 * seeing what is signed in *now*.
 */
@Composable
private fun DevicesScreen(
    padding: PaddingValues,
    session: SessionState,
    repository: TtsRoadRepository,
) {
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<DeviceSession>?>(null) }
    val requests = remember(scope) { ListRequests(scope) }
    val isLoading = requests.loading
    val error = requests.error
    // Servers older than the devices endpoints answer 404; that is a missing feature, not a fault.
    var unsupported by remember { mutableStateOf(false) }
    val isBusy = requests.busy
    var confirmRevoke by remember { mutableStateOf<DeviceSession?>(null) }
    var confirmRevokeOthers by remember { mutableStateOf(false) }

    fun load() {
        requests.load("Could not load device sessions", { repository.devices() }) { result ->
            unsupported = result == null
            devices = result
        }
    }

    LaunchedEffect(Unit) { load() }

    fun revoke(action: suspend () -> Boolean) {
        requests.write("Could not revoke the session", after = ::load) {
            if (!action()) unsupported = true
        }
    }

    val loaded = devices
    when {
        isLoading && loaded == null && error == null -> LoadingPane(padding)
        loaded == null && !unsupported -> ErrorPane(
            padding = padding,
            message = error ?: "Could not load device sessions",
            onRetry = ::load,
        )

        else -> {
            // The current session is the one the user is holding, so it leads and is never offered
            // for revocation from here — signing this device out is what Settings > Sign out is for.
            val others = loaded.orEmpty().filterNot { it.isCurrent(session) }
            FeedbackColumn(padding, error, requests::dismiss) {
                if (unsupported) {
                    SectionHeader(title = "Not available")
                    EmptyCard(
                        "This server is older than the device-session API. Ask whoever set up your server to update it to " +
                            "manage sign-ins from here.",
                    )
                } else {
                    if (isLoading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                    }

                    SectionHeader(title = "This device")
                    val current = loaded.orEmpty().firstOrNull { it.isCurrent(session) }
                    if (current == null) {
                        EmptyCard("This session is not in the list yet")
                    } else {
                        DeviceCard(device = current, isCurrent = true, onRevoke = null)
                    }

                    SectionHeader(title = "Other sessions")
                    if (others.isEmpty()) {
                        EmptyCard("Nothing else is signed in")
                    } else {
                        others.forEach { device ->
                            DeviceCard(
                                device = device,
                                isCurrent = false,
                                onRevoke = { confirmRevoke = device }.takeIf { !isBusy },
                            )
                        }
                        Button(
                            onClick = { confirmRevokeOthers = true },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (isBusy) "Working" else "Sign out all other devices")
                        }
                    }

                    OutlinedButton(
                        onClick = ::load,
                        enabled = !isLoading && !isBusy,
                    ) {
                        Text("Refresh")
                    }
                }
            }
        }
    }

    confirmRevoke?.let { device ->
        ConfirmDialog(
            title = "Sign out device",
            body = "${device.resolvedName} will need to sign in again. Anything playing on it stops.",
            confirmLabel = "Sign it out",
            onConfirm = {
                confirmRevoke = null
                revoke { repository.revokeDevice(device.id) }
            },
            onDismiss = { confirmRevoke = null },
        )
    }

    if (confirmRevokeOthers) {
        ConfirmDialog(
            title = "Sign out others",
            body = "Every other signed-in device will need to sign in again. This device stays " +
                "signed in.",
            confirmLabel = "Sign them out",
            onConfirm = {
                confirmRevokeOthers = false
                revoke { repository.revokeOtherDevices() }
            },
            onDismiss = { confirmRevokeOthers = false },
        )
    }
}

/**
 * Whether this row is the phone in the user's hand.
 *
 * The server marks it, but only from the token making the request — so a client that fetched the
 * list before its own session existed, or a backend that omits the flag, would show no current
 * device at all. The stored device id from login is the local second opinion.
 */
private fun DeviceSession.isCurrent(session: SessionState): Boolean =
    isCurrent || (session.deviceId != null && session.deviceId == id)

@Composable
private fun DeviceCard(
    device: DeviceSession,
    isCurrent: Boolean,
    onRevoke: (() -> Unit)?,
) {
    AarisCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = device.resolvedName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isCurrent) AarisTag(text = "This device")
                    device.status?.takeIf { it.isNotBlank() }?.let { AarisTag(text = it) }
                }
            }

            DeviceDetail(label = "Last used", value = formatServerTimestamp(device.lastUsedAt) ?: "Never")
            DeviceDetail(label = "Signed in", value = formatServerTimestamp(device.createdAt) ?: "-")
            DeviceDetail(
                label = "Expires",
                value = listOfNotNull(
                    formatServerTimestamp(device.expiresAt),
                    formatExpiresIn(device.expiresAt, System.currentTimeMillis()),
                ).joinToString(" · ").ifBlank { "-" },
            )
            // Null until the session is actually used, so a fresh sign-in shows a dash, not "null".
            DeviceDetail(label = "Last IP", value = device.lastIp ?: "-")

            onRevoke?.let {
                OutlinedButton(
                    onClick = it,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AarisColor.Danger),
                ) {
                    Text("Sign out")
                }
            }
        }
    }
}

@Composable
private fun DeviceDetail(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        MetaText(text = label)
        Spacer(modifier = Modifier.width(12.dp))
        MetaText(text = value, color = AarisColor.Ink)
    }
}

private fun updateStatusText(state: UpdateState): Pair<String, Boolean>? = when (state) {
    UpdateState.UpToDate -> "You're on the latest version" to false
    is UpdateState.Available -> "Version ${state.release.versionName} available" to false
    is UpdateState.Downloading -> "Downloading ${state.percent}%" to false
    is UpdateState.Failed -> state.message to true
    is UpdateState.Rejected -> state.message to true
    else -> null
}

/**
 * Shown when the player stopped on an error. The service retries transient failures on its own, so
 * by the time this stays on screen the automatic attempts have already been spent — RETRY is the
 * manual escalation, not the first line of defence.
 */
@Composable
internal fun PlaybackErrorBanner(
    message: String,
    details: String? = null,
    actionLabel: String = "Retry",
    onRetry: () -> Unit,
) {
    AarisCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            AnnouncedError(text = message)
            // The action stays above diagnostics, even when a long server response is expanded.
            TextButton(
                onClick = onRetry,
                modifier = Modifier.heightIn(min = MinTouchTargetSize),
                contentPadding = PaddingValues(horizontal = 14.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = AarisColor.Accent,
                    containerColor = AarisColor.BgHover,
                ),
            ) { Text(actionLabel) }
            ErrorDetails(details = details)
        }
    }
}

/** Transport control, outlined by default, accent-filled for the primary action. */
@Composable
internal fun TransportIconButton(
    icon: ImageVector,
    contentDescription: String?,
    enabled: Boolean,
    /** The size of the *drawn* button. The area that responds to a finger is at least 48 dp. */
    size: androidx.compose.ui.unit.Dp,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    // Two boxes, and the split is the whole point (#104). The outer one takes the tap and never
    // measures under 48 dp; the inner one draws the icon. Previously they were the
    // same box, so a 36 dp chapter-row action had a 36 dp target — and its neighbours are Play and
    // Mark played, where a near miss does something rather than nothing.
    Box(
        modifier = Modifier
            .sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button)
            // On the node that takes the tap, not on the glyph inside it: TalkBack should land on
            // the thing that is actually pressable and announce it as a button.
            .semantics { contentDescription?.let { this.contentDescription = it } },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    when {
                        filled && enabled -> AarisColor.Accent
                        filled -> AarisColor.Line
                        else -> AarisColor.BgRaise
                    },
                )
                .let { if (filled) it else it.border(1.dp, transportOutline(enabled), CircleShape) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = transportTint(enabled = enabled, filled = filled),
                modifier = Modifier.size(size / 2),
            )
        }
    }
}

/**
 * The outline of an unfilled transport control (#357). [AarisColor.Line] is a separator at about
 * 1.2:1, too faint to show where a control is (WCAG 1.4.11 wants 3:1), so an enabled control is
 * drawn with [AarisColor.ControlOutline]; a disabled one keeps the faint line, which is itself part
 * of looking unavailable.
 */
internal fun transportOutline(enabled: Boolean): Color =
    if (enabled) AarisColor.ControlOutline else AarisColor.Line

/**
 * The glyph colour of a transport control. Disabled was [AarisColor.Dim] against an enabled
 * [AarisColor.Muted] — two greys a few steps apart, so a dead button looked live (#357).
 * [AarisColor.Disabled] is the token for exactly this.
 */
internal fun transportTint(enabled: Boolean, filled: Boolean): Color = when {
    filled -> AarisColor.Bg
    enabled -> AarisColor.Muted
    else -> AarisColor.Disabled
}

/** "Ada, 3 of 40 chapters ready" — the tile's meta line without "3/40", which is read literally. */
internal fun spokenTileMeta(author: String?, done: Int, total: Int): String =
    listOfNotNull(author?.takeIf { it.isNotBlank() }, "$done of $total chapters ready").joinToString(", ")

/**
 * How often a fiction screen pulls its chapters while any of them is still being converted (#562).
 * A conversion takes a minute or more, so half a minute shows each one finishing without asking
 * the server for much: with delta sync a pull is only the rows that moved.
 */
private const val ConvertingChaptersRefreshMs = 30_000L

/** How often the book screen asks how far a read-before-narrating download has got. */
private const val ImportScanPollMs = 5_000L

/**
 * "12" rather than "12.0", but "12.5" kept — chapter numbers are not always whole.
 *
 * Delegates rather than reimplementing: the find-a-chapter field matches against the same text, and
 * typing what a row shows has to find that row.
 */
private fun chapterNumberLabel(number: Double): String = chapterNumberText(number).orEmpty()

/**
 * The marks made in this book, on the screen for this book (#121).
 *
 * Listening → Bookmarks answers "every mark on the account, newest first". Once you have marks
 * across several books that is the wrong question — "the marks in *this* one" is the one you have,
 * and the API has always been able to answer it.
 *
 * Collapsed to a count with the newest few showing, rather than the whole list: this sits above the
 * chapter list on a screen whose job is the chapter list, and a heavily marked book would otherwise
 * push the chapters off the screen entirely.
 */
@Composable
internal fun FictionBookmarksSection(
    bookmarks: List<Bookmark>,
    fictionId: Int,
    onPlay: PlaySavedMoment,
    onOpen: ((Bookmark) -> Unit)?,
) {
    var expanded by rememberSaveable(bookmarks.size) { mutableStateOf(false) }
    val shown = if (expanded) bookmarks else bookmarks.take(FictionBookmarkPreviewCount)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            title = if (bookmarks.size == 1) "1 bookmark" else "${bookmarks.size} bookmarks",
        )
        shown.forEach { bookmark ->
            AarisCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (onOpen != null) {
                                Modifier.clickable { onOpen(bookmark) }
                            } else {
                                Modifier
                            },
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = bookmark.resolvedLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = AarisColor.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        bookmark.chapterTitle?.takeIf {
                            // Already the headline when there is no label of its own; saying it
                            // twice in two type sizes is noise.
                            it.isNotBlank() && it != bookmark.resolvedLabel
                        },
                        bookmark.positionLabel?.takeIf { it.isNotBlank() }
                            ?: formatDuration((bookmark.positionSeconds * 1000).toLong()),
                    ).joinToString("  ·  ")
                    MetaText(text = meta, color = AarisColor.Dim, maxLines = 1)
                    SavedMomentActions(bookmark.savedMoment(fictionId), onPlay, onOpen?.let { open -> { open(bookmark) } })
                }
            }
        }
        if (bookmarks.size > FictionBookmarkPreviewCount) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Show fewer" else "Show all ${bookmarks.size}")
            }
        }
    }
}

/** How many marks show before the section asks to be expanded. */
private const val FictionBookmarkPreviewCount = 3

/**
 * "The copies you have are not the ones the server has any more" (#109).
 *
 * Worth a fiction-level notice and not only a per-row mark: a re-convert is a whole-fiction action,
 * so this is routinely twenty rows at once, and scrolling a serial to find them is not a task
 * anyone should be given. It offers and does not act — re-fetching a book's worth of audio is the
 * user's decision and possibly their mobile data.
 */
@Composable
private fun StaleDownloadsNotice(count: Int, onUpdateAll: () -> Unit) {
    AarisCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetaHeading(
                text = if (count == 1) {
                    "1 downloaded chapter is out of date"
                } else {
                    "$count downloaded chapters are out of date"
                },
                color = AarisColor.Warning,
            )
            MetaText(
                text = "Your downloads still play. Download them again to get the latest audio and tags.",
                color = AarisColor.Dim,
            )
            OutlinedButton(onClick = onUpdateAll) {
                Text(if (count == 1) "Download it again" else "Download them again")
            }
        }
    }
}

@Composable
internal fun FictionsScreen(
    padding: PaddingValues,
    repository: TtsRoadRepository,
    isAdmin: Boolean = false,
    onOpenFiction: (FictionSummary) -> Unit,
    onOpenReader: (AppScreen.Reader) -> Unit,
    stoppedBrowse: StoppedBrowseState = remember { StoppedBrowseState() },
    importSession: SessionState? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cache = remember { ServiceLocator.libraryCache(context) }
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    val capabilitiesResolved by repository.currentCapabilitiesResolved.collectAsStateWithLifecycle()
    // The full catalogue includes books the listener can follow as well as their stopped books.
    val browseAll = capabilities.follows
    val state by (if (browseAll) cache.browseAll else cache.library)
        .collectAsStateWithLifecycle()
    // The local query and server search have different owners in regular and stopped views.
    val hasEndings = capabilities.hasBrowseEndings
    val stopped = stoppedBrowse.ending.takeIf { hasEndings }
    val search = if (stopped == null) stoppedBrowse.regular else stoppedBrowse.stopped
    val query = search.query
    val isSearching = search.pending != null
    var openImport by rememberSaveable { mutableStateOf(false) }
    // Order, tags and scope are *stored* rather than remembered, which is what the web console has
    // always done with the same three (localStorage, `ttsroadInitLibraryControls`). See
    // BrowsePreferences for why rememberSaveable was not enough.
    val browsePrefs = remember { ServiceLocator.browsePreferences(context) }
    // `loaded`, not `settings`: it already holds the stored order when this screen comes back from
    // a book, so the grid is never laid out in the default order first (#560).
    val loadedSettings by browsePrefs.loaded.collectAsStateWithLifecycle()
    val settings = loadedSettings ?: BrowseSettings()
    val tags = if (stopped == null) settings.tags else stoppedBrowse.tags
    val sources = if (stopped == null) settings.sources else stoppedBrowse.sources
    suspend fun setTags(next: Set<String>) {
        if (stopped == null) browsePrefs.setTags(next) else stoppedBrowse.tags = next
    }
    suspend fun setSources(next: Set<String>) {
        if (stopped == null) browsePrefs.setSources(next) else stoppedBrowse.sources = next
    }
    var sortSheetOpen by rememberSaveable { mutableStateOf(false) }
    val filterOwner = stopped?.name ?: "regular"
    var tagSheetOwner by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceSheetOwner by rememberSaveable { mutableStateOf<String?>(null) }
    // Hoisted so the browse position survives the round trip into a fiction, alongside the
    // SaveableStateProvider keyed per back-stack entry. `appliedBrowseSort` makes a real shared
    // preference change reset it without treating that round trip as one.
    val allGrid = rememberLazyGridState()
    val followingGrid = rememberLazyGridState()
    val gridState = when {
        stopped != null -> stoppedBrowse.gridFor(stopped)
        browseAll && settings.scope == BrowseScope.Following -> followingGrid
        else -> allGrid
    }
    val awayFromTop by remember(gridState) { derivedStateOf { gridState.firstVisibleItemIndex > 0 } }
    LaunchedEffect(gridState, stoppedBrowse) {
        stoppedBrowse.returnToTop.collect { gridState.scrollToItem(0) }
    }
    var appliedBrowseSort by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(loadedSettings?.sort) {
        val next = loadedSettings?.sort?.name ?: return@LaunchedEffect
        if (appliedBrowseSort != null && appliedBrowseSort != next) {
            // An off-screen grid has no layout yet. Reset its anchor on the next measure.
            allGrid.requestScrollToItem(0)
            followingGrid.requestScrollToItem(0)
            BookEnding.entries.forEach { stoppedBrowse.gridFor(it).requestScrollToItem(0) }
        }
        appliedBrowseSort = next
    }

    // A shared link is taken by the add section, which is the grid's first row — bring it into
    // composition, or a browse list scrolled far down would leave the link waiting unseen (#347).
    val sharedLinkWaiting by SharedFictionInbox.pending.collectAsStateWithLifecycle()
    LaunchedEffect(sharedLinkWaiting) {
        if (sharedLinkWaiting != null && gridState.firstVisibleItemIndex > 0) gridState.scrollToItem(0)
    }

    LaunchedEffect(browseAll, hasEndings) {
        if (browseAll) cache.ensureBrowseAll() else cache.ensureLibrary()
    }
    val refresh: () -> Unit = if (browseAll) cache::refreshBrowseAll else cache::refreshLibrary
    val library = state.value
    val catalogue = remember(library?.fictions, library?.browseEndings, hasEndings) {
        // Discovery can finish after the shared library loads. Wait for the listener's own list.
        library?.takeIf { !hasEndings || it.browseEndings != null }
            ?.let { BrowseCatalogue(it.fictions, it.browseEndings) }
    }
    fun showShelf(ending: BookEnding?) {
        stoppedBrowse.ending = ending
    }
    fun chooseScope(chosen: BrowseScope) {
        if (chosen == settings.scope && stopped == null) return
        showShelf(null)
        if (chosen != settings.scope) scope.launch { browsePrefs.setScope(chosen) }
    }
    BackHandler(enabled = stopped != null) { showShelf(null) }
    when {
        catalogue == null && state.error == null -> LoadingPane(padding)
        catalogue == null -> ErrorPane(
            padding = padding,
            message = state.error ?: "Could not load books",
            details = state.errorDetails,
            onRetry = refresh,
        )

        // Only on a cold start, for the moment the store takes to read. Drawing the grid in the
        // default order meanwhile is exactly what threw a restored scroll position to a random
        // book: the saved index lands in the wrong list, then the real order moves that book (#560).
        loadedSettings == null -> LoadingPane(padding)

        else -> {
            val fictions = catalogue.books(stopped)
            val tagChoices = remember(fictions) { fictions.availableTags() }
            val showProgress = remember(fictions) { fictions.any { it.progress != null } }
            // A stored tag that nothing on the shelf carries any more would narrow the grid to
            // nothing with no box on screen to un-tick; see `retainingKnownTags`.
            val activeTags = remember(tags, tagChoices) {
                tags.retainingKnownTags(tagChoices.keys)
            }
            val activeTagLabels = remember(activeTags, tagChoices) {
                activeTags.mapTo(mutableSetOf(), tagChoices::getValue)
            }
            // Scope only means something where the server has per-user libraries. Without them the
            // list *is* the shelf, both tabs would hold it, and the tabs are not drawn — so pinning
            // the scope to ALL here keeps a value stored on a previous server from hiding rows.
            val browseScope = if (browseAll && stopped == null) settings.scope else BrowseScope.All
            val sourceChoices = remember(fictions) { fictions.availableSources() }
            val sourceKeys = remember(sourceChoices) { sourceChoices.map { it.key } }
            // Same guard as the tags, and needed more sharply: a stored source survives signing
            // into a different server, where "Patreon" may name nothing at all.
            val activeSources = remember(sources, sourceKeys) {
                sources.retainingKnownSources(sourceKeys)
            }
            // Masking the stale value is not enough — it has to be forgotten. Left in the store it
            // is dormant rather than gone, and the day this shelf gains its first EPUB a filter
            // nobody remembers setting switches itself back on and hides every other book.
            //
            // Forget a source only after capability discovery has a real answer. Before then,
            // Baseline is a placeholder and this list may be the followed shelf of a server whose
            // all-catalogue support simply has not arrived yet. Once resolved, either browse-all is
            // selected or Baseline definitively means an old shared-library server; both lists are
            // complete enough to prune, including a successfully loaded empty one.
            LaunchedEffect(settings.sources, sourceKeys, capabilitiesResolved, stopped) {
                if (stopped == null && capabilitiesResolved && activeSources != settings.sources) {
                    browsePrefs.setSources(activeSources)
                }
            }
            // Keys are what gets stored and compared; labels are only ever for reading. Resolved
            // from the shelf so a source the server has started naming differently shows its
            // current name rather than whatever it was called when the box was ticked.
            val activeSourceLabels = remember(activeSources, sourceChoices) {
                sourceChoices.filter { it.key in activeSources }.mapTo(mutableSetOf()) { it.label }
            }
            val candidates = remember(fictions, activeTags, activeSources, browseScope) {
                fictions.browseCandidates(browseScope, activeTags, activeSources)
            }
            val filtered = remember(candidates, query, settings.sort) {
                candidates.browseView(query = query, sort = settings.sort)
            }
            fun resetFilters() {
                search.edit("")
                scope.launch {
                    if (stopped == null) {
                        browsePrefs.clearFilters()
                    } else {
                        stoppedBrowse.tags = emptySet()
                        stoppedBrowse.sources = emptySet()
                    }
                    gridState.scrollToItem(0)
                }
            }
            val canImport = isAdmin && (capabilities.fictionManagement || capabilities.epubUpload)
            val visibleResults by remember(search, candidates) { derivedStateOf { search.visible(candidates) } }
            LaunchedEffect(search, search.pending, capabilities.search) {
                if (capabilities.search && search.pending != null) search.load(repository, candidates)
            }
            RefreshablePane(
                padding = padding,
                isRefreshing = state.isRefreshing,
                error = state.error,
                errorDetails = state.errorDetails,
                onRefresh = refresh,
            ) {
                if (awayFromTop) {
                    BrowseShelfShortcut(
                        scope = browseScope,
                        stopped = stopped,
                        showScopes = browseAll,
                        showStopped = hasEndings,
                        chooseScope = ::chooseScope,
                        chooseEnding = ::showShelf,
                        onTop = { scope.launch { gridState.scrollToItem(0) } },
                    )
                }
                // One scrolling owner for the whole screen (#100). Everything above the grid used
                // to be eager content in a Column that could not scroll, so a search answering in
                // three groups pushed its own later hits — and the entire catalogue — past the
                // bottom of the window with no way to reach them.
                LazyVerticalGrid(
                    columns = browseBookColumns(),
                    state = gridState,
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // The launcher stays in the first item, where a shared link can always reach it.
                    // URL imports and EPUB uploads have separate server permissions.
                    fullWidthItem(key = "find-books") {
                        val searchField: @Composable () -> Unit = { BrowseSearchField(query, search::edit) }
                        if (canImport) {
                            AddFictionSection(
                                openRequested = openImport,
                                onOpened = { openImport = false },
                                canAddByUrl = capabilities.fictionManagement,
                                canUploadEpub = capabilities.epubUpload,
                                maxEpubBytes = capabilities.effectiveMaxEpubBytes,
                                canPickVoice = canPickVoice(capabilities, isAdmin),
                                loadVoices = { repository.voiceCatalogue() },
                                loadFavourites = { repository.voiceFavourites() },
                                saveFavourites = { repository.setVoiceFavourites(it) },
                                canStripRepeated = capabilities.importScan,
                                stripRepeated = settings.stripRepeatedOnAdd,
                                onStripRepeated = { enabled ->
                                    scope.launch { browsePrefs.setStripRepeatedOnAdd(enabled) }
                                },
                                onAdd = { url, options ->
                                    repository.addFiction(url, options, importSession)
                                },
                                checkKnown = { url -> repository.knownBook(url, importSession) },
                                onUploadEpub = { book, strip -> repository.uploadEpub(book, strip, importSession) },
                                onAdded = cache::refreshAfterImport,
                                searchField = searchField,
                            )
                        } else {
                            searchField()
                        }
                    }
                    if (browseAll) {
                        fullWidthItem(key = "scope") {
                            BrowseScopeTabs(
                                selected = settings.scope,
                                counts = catalogue.counts,
                                stoppedCounts = catalogue.stoppedCounts,
                                stopped = stopped,
                                onStopped = { if (it != stopped) showShelf(it) },
                                onSelect = ::chooseScope,
                            )
                        }
                    }
                    if (capabilities.search && query.isNotBlank()) {
                        serverSearchSection(
                            query = query,
                            results = visibleResults,
                            isSearching = isSearching,
                            error = search.error,
                            onSearch = { search.request() },
                            onMore = if (search.more) ({ search.request(next = true) }) else null,
                            onOpenFiction = { fictionId ->
                                fictions.firstOrNull { it.id == fictionId }?.let(onOpenFiction)
                            },
                            // A text hit's whole point is the passage, so it opens the reader —
                            // where read-along already lands.
                            onOpenChapter = if (capabilities.readAlong) {
                                { hit ->
                                    hit.chapterId?.let { chapterId ->
                                        onOpenReader(
                                            AppScreen.Reader(
                                                chapterId = chapterId,
                                                title = hit.resolvedTitle,
                                                searchOffset = hit.charOffset?.takeIf { it >= 0 },
                                            ),
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                        )
                    }
                    fullWidthItem(key = "results") {
                        // One tap clears a single group. Offer the combined reset only when
                        // multiple controls are narrowing the shelf at the same time.
                        val activeFilters = listOf(query.isNotEmpty(), activeTags.isNotEmpty(), activeSources.isNotEmpty())
                        BrowseShelfTools(
                            shown = filtered.size,
                            total = fictions.size,
                            sort = settings.sort,
                            onSort = { sortSheetOpen = true },
                            tags = activeTagLabels.takeIf { tagChoices.isNotEmpty() },
                            onTags = { tagSheetOwner = filterOwner },
                            onClearTags = { scope.launch { setTags(emptySet()) } },
                            sources = activeSourceLabels.takeIf { sourceChoices.size > 1 || activeSources.isNotEmpty() },
                            onSources = { sourceSheetOwner = filterOwner },
                            onClearSources = { scope.launch { setSources(emptySet()) } },
                            onReset = if (activeFilters.count { it } > 1) ::resetFilters else null,
                        )
                    }
                    if (filtered.isEmpty()) {
                        // A matching chapter or passage can have no matching title in the local grid.
                        if (visibleResults == null && !isSearching) fullWidthItem(key = "empty") {
                            BrowseEmptyCard(
                                query = query,
                                tags = activeTagLabels,
                                sources = activeSourceLabels,
                                scope = browseScope,
                                stopped = stopped,
                                regularEmpty = catalogue.books(null).isEmpty(),
                                firstStopped = BookEnding.entries.firstOrNull { catalogue.books(it).isNotEmpty() },
                                onClear = ::resetFilters,
                                onRefresh = refresh,
                                onAll = { chooseScope(BrowseScope.All) },
                                onStopped = ::showShelf,
                                onImport = if (canImport) ({
                                    openImport = true
                                    scope.launch { gridState.scrollToItem(0) }
                                }) else null,
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { fiction ->
                            FictionGridCard(
                                fiction = fiction,
                                onClick = { onOpenFiction(fiction) },
                                showProgress = showProgress,
                                // Tapping a chip replaces the selection rather than adding to it:
                                // the gesture reads as "show me this kind", and ANDing it onto
                                // whatever was already ticked would usually answer with nothing.
                                onTagClick = if (tagChoices.isEmpty()) null else { tag ->
                                    scope.launch {
                                        setTags(setOf(tag))
                                        gridState.scrollToItem(0)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            if (sortSheetOpen) {
                FictionSortSheet(
                    selected = settings.sort,
                    onSelect = { chosen ->
                        scope.launch { browsePrefs.setSort(chosen) }
                        sortSheetOpen = false
                    },
                    onDismiss = { sortSheetOpen = false },
                )
            }
            if (tagSheetOwner == filterOwner) {
                TagFilterSheet(
                    tags = tagChoices,
                    selected = activeTags,
                    onToggle = { tag ->
                        val next = if (tag in activeTags) activeTags - tag else activeTags + tag
                        scope.launch { setTags(next) }
                    },
                    onClear = { scope.launch { setTags(emptySet()) } },
                    onDismiss = { tagSheetOwner = null },
                )
            }
            if (sourceSheetOwner == filterOwner) {
                SourceFilterSheet(
                    sources = sourceChoices,
                    selected = activeSources,
                    onToggle = { option ->
                        scope.launch {
                            if (stopped == null) browsePrefs.toggleSource(option.key)
                            else setSources(if (option.key in sources) sources - option.key else sources + option.key)
                        }
                    },
                    onClear = { scope.launch { setSources(emptySet()) } },
                    onDismiss = { sourceSheetOwner = null },
                )
            }
        }
    }
}

/**
 * Pick the browse order (#164).
 *
 * A sheet rather than a row of chips, because the labels are sentences — "New chapters first" does
 * not shorten to something a chip can hold without becoming a riddle — and because the choice is
 * made rarely and then lived with. The current order is already on the header that opens this, so
 * arriving here is a deliberate act rather than a thing to be scanned past.
 *
 * The consequence line under each option is the part worth keeping. "New chapters first" is the
 * order most people want, and the thing it has to say is what it does with a book that has no
 * chapters yet — those sort last, because the payload cannot tell them apart from a book on a
 * server too old to report the date. Saying that once, here, is cheaper than a support question.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FictionSortSheet(
    selected: FictionSort,
    onSelect: (FictionSort) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AarisColor.BgRaise,
    ) {
        Text(
            text = "Sort books",
            style = MaterialTheme.typography.headlineSmall,
            color = AarisColor.Ink,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp).semantics { heading() },
        )
        // Ten sentence-sized choices no longer fit a 320×640 viewport. A bounded list keeps the
        // sheet itself on screen and makes the bottom orders reachable rather than clipping them
        // below the window (#245).
        LazyColumn(
            modifier = Modifier
                .heightIn(max = 360.dp)
                .testTag("fiction-sort-options"),
        ) {
            items(FictionSort.entries, key = { it.name }) { option ->
                val isSelected = option == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MinTouchTargetSize)
                        .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option) })
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.titleMedium,
                            // Colour alone would carry this, which is why the row also reports
                            // `selected` to TalkBack above.
                            color = if (isSelected) AarisColor.Accent else AarisColor.Ink,
                        )
                        fictionSortNote(option)?.let {
                            Spacer(modifier = Modifier.height(2.dp))
                            MetaText(text = it, color = AarisColor.Dim)
                        }
                    }
                    if (isSelected) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = AarisColor.Accent)
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

/**
 * Pick the options the grid is narrowed to (multi-select).
 *
 * A sheet for the same reason the sort is one: the list can be as long as the server's vocabulary —
 * a Royal Road shelf runs to dozens of genres — and a row of chips that wraps to six lines above
 * the grid is worse than a control that opens.
 *
 * Every row is a checkbox rather than a toggle chip. [subtitle] says whether ticking two means
 * "both" (tags) or "either" (sources), rather than leaving the user to discover it by emptying
 * their grid.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> FilterSheet(
    title: String,
    subtitle: String,
    options: List<T>,
    searchable: Boolean = false,
    key: (T) -> String,
    label: (T) -> String,
    selected: Set<String>,
    onToggle: (T) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AarisColor.BgRaise,
    ) {
        var filter by rememberSaveable { mutableStateOf("") }
        val matches = if (filter.isBlank()) options else options.filter { label(it).contains(filter.trim(), ignoreCase = true) }
        // Keep the search field and the options in one scroll area for the keyboard and large fonts.
        LazyColumn(modifier = Modifier.heightIn(max = 540.dp)) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = AarisColor.Ink,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    // Reserve the action even with an empty selection. Otherwise the title
                    // can wrap on the first tap and shift every option under the listener's finger.
                    TextButton(
                        onClick = onClear,
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    ) {
                        Text(text = "Clear")
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AarisColor.Muted,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                )
                if (searchable) {
                    OutlinedTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        label = { Text("Find a tag") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }
            if (matches.isEmpty()) item {
                MetaText("No matching tags", color = AarisColor.Muted, modifier = Modifier.padding(20.dp))
            }
            items(matches, key = key) { option ->
                val isChecked = key(option) in selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MinTouchTargetSize)
                        // One toggleable node for the whole row, so TalkBack announces the option and
                        // its state together and the target is the row rather than the 20 dp box.
                        .toggleable(
                            value = isChecked,
                            role = Role.Checkbox,
                            onValueChange = { onToggle(option) },
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = isChecked, onCheckedChange = null)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = label(option),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isChecked) AarisColor.Accent else AarisColor.Ink,
                        modifier = Modifier.weight(1f),
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

/** Tags are ANDed: a book carries many, and ticking two means "both". */
@Composable
internal fun TagFilterSheet(
    tags: Map<String, String>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) = FilterSheet(
    title = "Filter by tag",
    subtitle = "Books must match all selected tags.",
    options = tags.keys.toList(),
    searchable = true,
    key = { it },
    label = tags::getValue,
    selected = selected,
    onToggle = onToggle,
    onClear = onClear,
    onDismiss = onDismiss,
)

/** Sources are ORed: a book has exactly one, so ANDing two would always answer with nothing. */
@Composable
internal fun SourceFilterSheet(
    sources: List<SourceOption>,
    selected: Set<String>,
    onToggle: (SourceOption) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) = FilterSheet(
    title = "Filter by source",
    subtitle = "Show books from any selected source.",
    options = sources,
    key = { it.key },
    label = { it.label },
    selected = selected,
    onToggle = onToggle,
    onClear = onClear,
    onDismiss = onDismiss,
)

/** The half of an order that its two-word label cannot carry. Null where the label is the whole. */
private fun fictionSortNote(sort: FictionSort): String? = when (sort) {
    FictionSort.NewChapters -> "Books with the newest chapters appear first."
    FictionSort.RecentlyListened -> "Books you’ve listened to appear first."
    FictionSort.RecentlyAdded -> "When the server started tracking it"
    FictionSort.Author -> "Books with no author last"
    FictionSort.MostLeft -> "Longest listening time remaining. Unknown totals appear last."
    FictionSort.LeastFinished -> "Smallest share heard, regardless of the book's length"
    FictionSort.Rating -> "Unrated last"
    FictionSort.MostChapters -> "Every chapter counted, converted or not"
    FictionSort.PercentConverted -> "Share of chapters with audio ready"
    FictionSort.Title -> null
}

/**
 * The two ways a fiction gets into the library from a phone: paste a URL, or hand over a book that
 * is already on the device. Admin-only, and each half is hidden unless the server advertises it.
 *
 * A single field is the whole interaction for the URL path on purpose. The URL is usually already in
 * the clipboard from browsing on the phone, and everything else the create endpoint accepts — voice,
 * rate, the sync window — has a server-side default and is a poor thing to be choosing on a phone.
 * The upload takes the same view: no voice picker, just the file.
 *
 * The server's refusal is shown verbatim rather than replaced with a generic failure: it is the half
 * that knows which sites have adapters, and "Fiction already tracked" is a different instruction to
 * the user than "that is not a URL I can read". The same goes for an EPUB the server recognises by
 * content hash — "already uploaded" is an answer, not an error to retry.
 *
 * Internal rather than private so the capability gating can be tested: which controls a server can
 * back is the whole behaviour here, and it is invisible from the outside when it is wrong.
 */
@Composable
internal fun AddFictionSection(
    canAddByUrl: Boolean = true,
    canUploadEpub: Boolean = false,
    /** This server's advertised ceiling, so an oversized book is refused before it is uploaded. */
    maxEpubBytes: Long = DefaultMaxEpubBytes,
    /**
     * Whether this server publishes the voice catalogue *and* this account may apply a choice.
     * Both halves, per `canPickVoice` — a picker whose save is a 403 is worse than no picker.
     */
    canPickVoice: Boolean = false,
    /** Fetched once, when the sheet is first opened: several hundred rows nobody has asked for yet. */
    loadVoices: suspend () -> VoiceCatalogue? = { null },
    /** This account's starred narrators, or null when it cannot hold any — see [VoiceFavouritesState]. */
    loadFavourites: suspend () -> List<String>? = { null },
    saveFavourites: suspend (List<String>) -> List<String>? = { null },
    /**
     * Whether this server can read a book whole and strip what every chapter repeats before it
     * narrates any of it (`import_scan`). False hides the switch: an older server would ignore the
     * field and the option would look taken while doing nothing.
     */
    canStripRepeated: Boolean = false,
    /** The remembered choice. Hoisted because it outlives this screen — see `BrowseSettings`. */
    stripRepeated: Boolean = false,
    onStripRepeated: (Boolean) -> Unit = {},
    onAdd: suspend (String, AddFictionOptions) -> FictionAddResult =
        { _, _ -> FictionAddResult.Unsupported },
    /**
     * This account's memory of the book at a URL (`GET /api/me/hunt/known`), or null — a book never
     * heard, or a server that cannot say. Asked on the first press of Add, as the web's add form
     * asks: a book once DNF'd or sworn off is shown with what was written about it then, and a
     * second press on the same URL adds it anyway. A courtesy, never a gate: a lookup that fails
     * adds the book as if it had answered null.
     */
    checkKnown: suspend (String) -> KnownBook? = { null },
    /** The book, and whether to read it for repeated sections before narrating it. */
    onUploadEpub: suspend (PickedEpub.Ready, Boolean) -> FictionAddResult =
        { _, _ -> FictionAddResult.Unsupported },
    onAdded: () -> Unit = {},
    searchField: (@Composable () -> Unit)? = null,
    openRequested: Boolean = false,
    onOpened: () -> Unit = {},
) {
    val context = LocalContext.current
    val importOwner = rememberBookImportOwner()
    var draft by rememberSaveable(stateSaver = BookImportDraft.Saver) { mutableStateOf(BookImportDraft()) }
    var submissionId by rememberSaveable { mutableStateOf<String?>(null) }
    val submission by importOwner.submission.collectAsStateWithLifecycle()
    val step = submission?.takeIf { it.id == submissionId }?.step
    val busy = submissionId != null
    val isUploading = step == ImportStep.Uploading
    val isChecking = step == ImportStep.Checking
    val isAdding = busy && !isUploading && !isChecking
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var isError by rememberSaveable { mutableStateOf(false) }
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var preferFile by rememberSaveable { mutableStateOf(false) }
    val addingFile = canUploadEpub && (preferFile || !canAddByUrl)
    // An interrupted courtesy warning can be requested again without resubmitting the import.
    var known by remember { mutableStateOf<KnownBook?>(null) }
    var knownFor by remember { mutableStateOf<String?>(null) }
    var catalogue by remember { mutableStateOf<VoiceCatalogue?>(null) }
    val favourites = rememberVoiceFavourites(load = loadFavourites, save = saveFavourites)
    // One answer for both ways of adding a book, and never true where it cannot be kept.
    val stripNow = canStripRepeated && (draft.stripOverride ?: stripRepeated)
    // Read at upload time, not when the picker was launched: the file picker is another app's
    // screen, and the launcher's callback is the one remembered from the first composition.
    val latestStripNow by rememberUpdatedState(stripNow)

    // A fiction page shared in from the browser opens this sheet with its link filled in (#347).
    val sharedLink by SharedFictionInbox.pending.collectAsStateWithLifecycle()
    // Do not let a second share replace a draft, an in-flight check or a refusal. A success
    // closes the sheet, while a refusal needs an explicit dismissal or a successful retry.
    LaunchedEffect(sharedLink, canAddByUrl, busy, showAddSheet) {
        if (!canAddByUrl || sharedLink == null || busy || showAddSheet) return@LaunchedEffect
        SharedFictionInbox.take()?.let { shared ->
            draft = draft.copy(url = shared)
            if (isError) message = null
            known = null
            knownFor = null
            preferFile = false
            showAddSheet = true
        }
    }

    LaunchedEffect(openRequested) {
        if (openRequested) {
            showAddSheet = true
            onOpened()
        }
    }

    // Only once the sheet is open, and only on a server that has the catalogue: this is a few
    // hundred rows fetched to fill a control most adds never touch.
    LaunchedEffect(showAddSheet, canPickVoice, addingFile) {
        if (!showAddSheet || !canPickVoice || addingFile) return@LaunchedEffect
        if (catalogue == null) catalogue = runCatching { loadVoices() }.getOrNull()
        // Every time the sheet opens, not once: the list may have been changed in a browser since.
        favourites.refresh()
    }

    /** What to say about a result, and whether the list behind this needs to be refetched. */
    fun adopt(result: FictionAddResult, clearsUrl: Boolean) {
        when (result) {
            is FictionAddResult.Added -> {
                isError = false
                showAddSheet = false
                message = result.fiction?.title?.let { "Tracking \"$it\"." } ?: "Book added."
                // Cleared only on success, so a rejected URL stays in the field to be corrected
                // rather than having to be pasted again.
                if (clearsUrl) draft = draft.copy(url = "")
                // The new fiction is not in the loaded list, and conversion has only just been
                // queued, so the list has to come from the server again.
                onAdded()
            }

            is FictionAddResult.Refused -> {
                isError = true
                message = result.message
            }

            FictionAddResult.Unsupported -> {
                isError = true
                message = "This server cannot add books."
            }
        }
    }

    LaunchedEffect(submissionId, submission) {
        val id = submissionId ?: return@LaunchedEffect
        val work = importOwner.submission.value?.takeIf { it.id == id }
        when {
            work == null -> {
                // Activity recreation keeps the request. Process death can leave only the draft.
                isError = true
                message = "The import was interrupted. Check your library before trying again."
            }
            work.known != null -> {
                known = work.known
                knownFor = draft.url.trim()
            }
            work.result != null -> {
                adopt(work.result, clearsUrl = work.step != ImportStep.Uploading)
                if (work.result is FictionAddResult.Added) {
                    known = null
                    knownFor = null
                }
            }
            else -> return@LaunchedEffect
        }
        submissionId = null
        importOwner.acknowledge(id)
    }

    /**
     * Pick a book off the device and send it.
     *
     * `OpenDocument` rather than the visual-media picker the cover upload uses: an EPUB is a
     * document, and it is as likely to be in Downloads or a cloud drive as anywhere the gallery
     * knows about. The URI it hands back is readable for as long as this screen lives, which is
     * longer than the upload takes.
     */
    val pickEpub = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // A cancelled picker is not an event: no message, no state change.
        if (uri == null || !canUploadEpub || submissionId != null) return@rememberLauncherForActivityResult
        message = null
        val resolver = context.applicationContext.contentResolver
        val strip = latestStripNow
        submissionId = importOwner.start(ImportStep.Uploading) {
            val picked = withContext(Dispatchers.IO) { readPickedEpub(resolver, uri, maxEpubBytes) }
            when (picked) {
                is PickedEpub.Rejected -> FictionAddResult.Refused(picked.message)
                is PickedEpub.Ready -> onUploadEpub(picked, strip)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (searchField != null) Box(modifier = Modifier.weight(1f)) { searchField() }
            if (canAddByUrl || canUploadEpub) {
                BrowseAddButton(canAddByUrl, busy) {
                    message = null
                    showAddSheet = true
                }
            }
        }
        if (!showAddSheet) message?.let {
            MetaText(
                text = it,
                color = if (isError) AarisColor.Danger else AarisColor.Accent,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (isError) ErrorDetails(details = lastErrorDetailsFor(it))
        }
    }

    if (showAddSheet && (canAddByUrl || canUploadEpub)) {
        AddFictionSheet(
            offerBoth = canUploadEpub && canAddByUrl,
            addingFile = addingFile,
            onChooseMethod = { file ->
                if (!busy && file != addingFile) {
                    preferFile = file
                    message = null
                }
            },
            maxEpubBytes = maxEpubBytes,
            onPickEpub = { pickEpub.launch(EpubPickerMimeTypes) },
            isUploading = isUploading,
            url = draft.url,
            onUrl = {
                draft = draft.copy(url = it)
                message = null
                // What was found belongs to the URL it was found for: an edit asks again.
                if (it.trim() != knownFor) {
                    known = null
                    knownFor = null
                }
            },
            options = draft.options.copy(stripRepeatedSections = stripNow),
            count = draft.count,
            countValid = draft.countValid,
            onCount = { draft = draft.withCount(it) },
            onOptions = { changed ->
                val newStrip = changed.stripRepeatedSections.takeIf { it != stripNow }
                if (newStrip != null) onStripRepeated(newStrip)
                draft = draft.copy(options = changed, stripOverride = newStrip ?: draft.stripOverride)
            },
            canStripRepeated = canStripRepeated,
            canPickVoice = canPickVoice,
            catalogue = catalogue,
            favourites = favourites,
            isAdding = isAdding,
            isChecking = isChecking,
            known = known,
            message = message.takeIf { isError },
            previousSuccess = message.takeUnless { isError },
            pendingShare = sharedLink != null,
            onSubmit = submit@{
                // Read the live saved id here too. A second tap can precede recomposition.
                if (submissionId != null || !draft.countValid || draft.options.rateProblem != null) return@submit
                val wanted = draft.url.trim().takeIf { it.isNotEmpty() } ?: return@submit
                val options = draft.requestOptions(stripNow)
                val lookup: (suspend () -> KnownBook?)? =
                    if (knownFor == wanted) null else suspend { checkKnown(wanted) }
                message = null
                submissionId = importOwner.start(
                    step = if (lookup == null) ImportStep.Adding else ImportStep.Checking,
                    check = lookup,
                ) { onAdd(wanted, options) }
            },
            onDismiss = { if (!busy) showAddSheet = false },
        )
    }
}

/**
 * The add-a-fiction form: URL, where listening should start, and the conversion settings.
 *
 * It asks what the web form asks, in the web form's order and with the web form's default (#564):
 * "Where should listening start?" — the beginning, only what is recent, or a stated number from
 * either end — and it opens on the beginning. The two clients used to disagree, this one opening on
 * "the newest 25", so the same book started in a different place depending on which screen it was
 * added from. `POST /api/mobile/fictions` reads a missing `sync_limit` as *every chapter*, which is
 * exactly what "the beginning" sends.
 *
 * Voice and rate are here because the web form has always had them and because they cannot be
 * changed retroactively — what converts next uses them, and everything already narrated keeps the
 * voice it was made with, so "set it later" is not the same offer. Both are omitted from the
 * request when left alone, letting `settings.DEFAULT_VOICE` and `DEFAULT_RATE` apply rather than
 * having this app send back a default it read a minute ago. What they *are* is shown, though, on a
 * server that says: a button reading "server default" names nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddFictionSheet(
    offerBoth: Boolean,
    addingFile: Boolean,
    onChooseMethod: (Boolean) -> Unit,
    maxEpubBytes: Long,
    onPickEpub: () -> Unit,
    isUploading: Boolean,
    url: String,
    onUrl: (String) -> Unit,
    options: AddFictionOptions,
    count: String,
    countValid: Boolean,
    onCount: (String) -> Unit,
    onOptions: (AddFictionOptions) -> Unit,
    /** The server can read the book whole before narrating it (`import_scan`). */
    canStripRepeated: Boolean = false,
    canPickVoice: Boolean,
    /** Null until the catalogue has loaded, and on a server that publishes none. */
    catalogue: VoiceCatalogue?,
    favourites: VoiceFavouritesState,
    isAdding: Boolean,
    /** The known-book lookup is in flight: the first press of Add asks before it adds. */
    isChecking: Boolean = false,
    /** What this account once made of the book at [url]; non-null turns the button into Add anyway. */
    known: KnownBook? = null,
    /** The server's own refusal, kept in front of the URL that caused it. Null when nothing failed. */
    message: String?,
    previousSuccess: String?,
    pendingShare: Boolean,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showVoices by rememberSaveable { mutableStateOf(false) }
    val voices = catalogue?.voices
    val defaultVoice = catalogue?.defaultVoice

    // A swipe hides the sheet before onDismissRequest runs. Veto that transition while
    // busy so a refusal or a known-book warning still has a visible form to return to.
    val busy by rememberUpdatedState(isAdding || isChecking || isUploading)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !busy },
        ),
        containerColor = AarisColor.BgRaise,
    ) {
        if (!addingFile && showVoices && voices != null) {
            VoicePickerContent(
                voices = voices,
                current = options.voice,
                onSelect = { chosen ->
                    onOptions(options.copy(voice = chosen))
                    showVoices = false
                },
                defaultVoice = defaultVoice,
                favourites = favourites.names,
                onToggleFavourite = favourites.toggleOrNull(),
                favouritesError = favourites.error,
            )
            return@ModalBottomSheet
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (addingFile && !offerBoth) "Import an EPUB" else "Add a book",
                style = MaterialTheme.typography.headlineSmall,
                color = AarisColor.Ink,
                modifier = Modifier.semantics { heading() },
            )
            previousSuccess?.let { MetaText(it, color = AarisColor.Accent) }
            if (pendingShare) {
                MetaText("Another shared link is waiting. Finish or close this form to review it.", color = AarisColor.Muted)
            }
            if (offerBoth) {
                BookChoiceTabs(
                    options = listOf(false, true),
                    selected = addingFile,
                    label = { file -> if (file) "EPUB file" else "From a link" },
                    onSelect = onChooseMethod,
                    enabled = !isAdding && !isChecking && !isUploading,
                )
            }
            if (addingFile) {
                Text(
                    text = "Choose an EPUB up to ${megabyteLabel(maxEpubBytes)}. Your server will find the chapters and start narration.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = AarisColor.Muted,
                )
                if (canStripRepeated) {
                    AddFictionSwitchRow(
                        title = "Remove repeated sections first",
                        subtitle = "Check the whole book for repeated notices before narration.",
                        checked = options.stripRepeatedSections,
                        enabled = !isUploading,
                        onCheckedChange = { onOptions(options.copy(stripRepeatedSections = it)) },
                        modifier = Modifier.testTag("epub-strip-repeated"),
                    )
                }
                message?.let { ErrorLine(it) }
                Button(
                    onClick = onPickEpub,
                    enabled = !isUploading,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
                ) {
                    Text(if (isUploading) "Uploading…" else "Choose EPUB")
                }
                return@Column
            }
            OutlinedTextField(
                value = url,
                onValueChange = onUrl,
                label = { Text("Book URL or ID") },
                placeholder = { Text("https://www.royalroad.com/fiction/12345/…") },
                singleLine = true,
                // Locked while the known-book lookup runs too: its answer is about this address,
                // and the add that follows must be the book it was about.
                enabled = !isAdding && !isChecking,
                isError = message != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            MetaText(
                text = "Paste a book link or enter a Royal Road ID.",
                color = AarisColor.Dim,
            )

            HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            Text(
                text = "Where should listening start?",
                style = MaterialTheme.typography.titleLarge,
                color = AarisColor.Ink,
            )
            // Three answers, each a whole sentence, because "all" is not a quantity and "recent" is
            // not a number the listener should have to know. The same three, in the same order, as
            // the web form's radios.
            Column(modifier = Modifier.selectableGroup()) {
                SyncModeRow(
                    title = "From the beginning",
                    subtitle = "Every chapter, starting with the first",
                    selected = options.sync.mode == SyncMode.All,
                    enabled = !busy,
                    onSelect = { onOptions(options.copy(sync = options.sync.copy(mode = SyncMode.All))) },
                )
                SyncModeRow(
                    title = "Only recent chapters",
                    subtitle = "The latest ${InitialSync.RecentLimit}, then new ones as they come",
                    selected = options.sync.mode == SyncMode.Recent,
                    enabled = !busy,
                    onSelect = { onOptions(options.copy(sync = options.sync.copy(mode = SyncMode.Recent))) },
                )
                SyncModeRow(
                    title = "Only import",
                    subtitle = "A number of chapters you choose, from either end",
                    selected = options.sync.mode == SyncMode.Partial,
                    enabled = !busy,
                    onSelect = { onOptions(options.copy(sync = options.sync.copy(mode = SyncMode.Partial))) },
                )
            }
            if (options.sync.mode == SyncMode.Partial) {
                OutlinedTextField(
                    value = count,
                    onValueChange = { onCount(it.take(12)) },
                    isError = !countValid,
                    supportingText = if (countValid) null else { { Text("Enter a number from 1 to 9999.") } },
                    label = { Text("How many chapters") },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // FIRST before LAST, as the web form has them.
                    listOf(SyncDirection.First, SyncDirection.Last).forEach { direction ->
                        FilterChip(
                            selected = options.sync.direction == direction,
                            onClick = {
                                onOptions(options.copy(sync = options.sync.copy(direction = direction)))
                            },
                            enabled = !busy,
                            label = { Text(direction.label.lowercase().replaceFirstChar { it.uppercase() }) },
                            modifier = Modifier.heightIn(min = MinTouchTargetSize),
                        )
                    }
                }
            }
            MetaText(
                text = "You can fetch more chapters later from the book’s menu.",
                color = AarisColor.Dim,
            )

            HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            Text(text = "Narration", style = MaterialTheme.typography.titleLarge, color = AarisColor.Ink)
            if (canPickVoice) {
                OutlinedButton(
                    onClick = { showVoices = true },
                    enabled = !busy && voices != null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
                ) {
                    Text(
                        text = addFictionVoiceLabel(
                            isLoaded = voices != null,
                            chosen = options.voice,
                            defaultVoice = defaultVoice,
                        ),
                    )
                }
            }
            OutlinedTextField(
                value = options.rate.orEmpty(),
                onValueChange = { onOptions(options.copy(rate = it)) },
                label = { Text("Speech rate") },
                placeholder = { Text(catalogue?.defaultRate ?: "+0%") },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            options.rateProblem.let { problem ->
                MetaText(
                    text = problem ?: buildString {
                        append("Left blank, the server's own default")
                        catalogue?.defaultRate?.let { append(" ($it)") }
                        append(" applies. +10% is faster, -5% slower.")
                    },
                    color = if (problem == null) AarisColor.Dim else AarisColor.Danger,
                )
            }
            AddFictionSwitchRow(
                title = "Check for new chapters",
                subtitle = "Off tracks the book without polling the source for more.",
                checked = options.enabled,
                enabled = !busy,
                onCheckedChange = { onOptions(options.copy(enabled = it)) },
            )
            AddFictionSwitchRow(
                title = "Skip announcement posts",
                subtitle = "Hiatus notices and new-story plugs are skipped. " +
                    "Restore them in the book’s Excluded chapters list.",
                checked = options.skipAnnouncements,
                enabled = !busy,
                onCheckedChange = { onOptions(options.copy(skipAnnouncements = it)) },
            )
            if (canStripRepeated) {
                AddFictionSwitchRow(
                    title = "Remove repeated sections",
                    subtitle = "Patreon plugs and \"I don't own…\" disclaimers pasted into every " +
                        "chapter are taken out before anything is narrated. The whole book is " +
                        "downloaded first, so the first chapter takes longer to arrive.",
                    checked = options.stripRepeatedSections,
                    enabled = !busy,
                    onCheckedChange = { onOptions(options.copy(stripRepeatedSections = it)) },
                    modifier = Modifier.testTag("add-strip-repeated"),
                )
            }

            // The server's refusal, verbatim: "Fiction already tracked" and "that is not a URL I
            // can read" are different instructions to the person holding the phone.
            message?.let { MetaText(text = it, color = AarisColor.Danger) }
            // Right above the button, as on the web: what you wrote then, and the way past it.
            known?.let { KnownBookNotice(known = it) }
            // Keep the final scope beside the action, even after scrolling a landscape sheet.
            MetaText(
                text = if (countValid) options.sync.summary else "Enter a chapter count from 1 to 9999.",
                color = if (countValid) AarisColor.Muted else AarisColor.Danger,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Button(
                onClick = onSubmit,
                // A rate the server cannot read is caught here rather than at conversion time,
                // which is where it used to surface — hours later, as a chapter that never narrates.
                enabled = !busy && countValid && url.isNotBlank() && options.rateProblem == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTargetSize)
                    .testTag("add-book-submit"),
            ) {
                Text(
                    when {
                            isAdding -> "Adding"
                            isChecking -> "Checking"
                            known != null -> "Add anyway"
                            else -> "Add book"
                        },
                )
            }
        }
    }
}

/** One answer to "Where should listening start?" — a radio with the sentence that explains it. */
@Composable
private fun SyncModeRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTargetSize)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A single radio target for the entire row, including its description.
        androidx.compose.material3.RadioButton(selected = selected, enabled = enabled, onClick = null)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) AarisColor.Accent else AarisColor.Ink,
            )
            MetaText(text = subtitle, color = AarisColor.Dim)
        }
    }
}

@Composable
internal fun AddFictionSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTargetSize)
            .toggleable(
                value = checked,
                role = Role.Switch,
                enabled = enabled,
                onValueChange = onCheckedChange,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            MetaText(text = subtitle, color = AarisColor.Dim)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * A row that spans every column of a [LazyVerticalGrid], for content that is not a grid cell.
 *
 * The point of putting headers, search results and empty states through here rather than above the
 * grid is that a lazy list is the only container on this screen that scrolls (#100). Anything
 * placed outside it is placed *outside the viewport* once it is taller than the window, with no
 * gesture that can reach it.
 */
internal fun LazyGridScope.fullWidthItem(
    key: Any,
    content: @Composable () -> Unit,
) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/**
 * Server-side search, offered alongside the local filter rather than instead of it.
 *
 * The local filter above is instant, works offline, and matches what is already loaded. This one
 * costs a round trip but can match chapter titles and the narration text itself — "which chapter
 * was the bit about the lighthouse in" is a question with an answer on the server and none in the
 * app. Making it an explicit action keeps the offline case from silently becoming useless.
 *
 * Emits into the screen's grid rather than composing a `Column` of its own. A response can carry
 * three groups of up to twenty hits each, every one of them a card with a snippet, which is far
 * more than a phone screen holds — so these have to be items of the one scrolling container, and
 * each hit has to be its own item so the list can recycle them.
 */
internal fun LazyGridScope.serverSearchSection(
    query: String,
    results: SearchResponse?,
    isSearching: Boolean,
    error: String?,
    onSearch: () -> Unit,
    onOpenFiction: (Int) -> Unit,
    /** Null when the server has no read-along, which is where a text hit would otherwise land. */
    onOpenChapter: ((SearchHit) -> Unit)?,
    onMore: (() -> Unit)? = null,
) {
    fullWidthItem(key = "server-search-action") {
        TextButton(
            onClick = onSearch,
            enabled = query.isNotBlank() && !isSearching,
            modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
        ) {
            Text(if (isSearching) "Searching…" else "Search chapter titles and text")
        }
    }
    error?.let { message ->
        fullWidthItem(key = "server-search-error") {
            ErrorLine(message)
        }
    }

    val found = results ?: return
    if (found.total == 0 && onMore == null && !isSearching && error == null) {
        fullWidthItem(key = "server-search-empty") {
            MetaText(
                text = "No server matches for \"${found.query}\" in this view",
                color = AarisColor.Muted,
            )
        }
        return
    }

    // Group order is rank order: fictions, then chapter titles, then narration text.
    searchHitGroup(
        id = "fictions",
        title = "Books",
        group = found.fictions,
        onOpen = { hit -> hit.fictionId?.let(onOpenFiction) },
    )
    searchHitGroup(
        id = "chapters",
        title = "Chapter titles",
        group = found.chapters,
        onOpen = onOpenChapter,
    )
    searchHitGroup(
        id = "text",
        title = "In the text",
        group = found.text,
        onOpen = onOpenChapter,
    )
    if (onMore != null) {
        fullWidthItem(key = "server-search-more") {
            Column {
                MetaText("More pages may contain matches in this view.")
                TextButton(onClick = onMore, enabled = !isSearching,
                    modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
                    Text(if (isSearching) "Searching…" else "Search more")
                }
            }
        }
    }
    if (!found.indexed) {
        // Worth saying rather than quietly returning less than the server could.
        fullWidthItem(key = "server-search-unindexed") {
            MetaText(
                text = "The search index is unavailable. Some text matches may be missing.",
                color = AarisColor.Dim,
            )
        }
    }
}

/**
 * [id] rather than [title] as the key prefix: the same chapter can be a hit in two groups, and a
 * lazy list needs keys unique across the whole list, not within a section.
 */
internal fun LazyGridScope.searchHitGroup(
    id: String,
    title: String,
    group: SearchGroup,
    onOpen: ((SearchHit) -> Unit)?,
) {
    if (group.items.isEmpty()) return
    fullWidthItem(key = "search-heading-$id") {
        Text(
            // `total` stops at the server's cap, so say "20+" rather than an exact-looking 20.
            text = "$title (${group.total}${if (group.capped) "+" else ""})",
            style = MaterialTheme.typography.titleLarge,
            color = AarisColor.Ink,
            modifier = Modifier.semantics { heading() },
        )
    }
    itemsIndexed(
        items = group.items,
        span = { _, _ -> GridItemSpan(maxLineSpan) },
        key = { index, _ -> "search-hit-$id-$index" },
    ) { _, hit ->
        AarisCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (onOpen != null) Modifier.clickable(role = Role.Button) { onOpen(hit) } else Modifier,
                    )
                    .heightIn(min = MinTouchTargetSize)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = hit.resolvedTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = AarisColor.Ink,
                )
                hit.fictionTitle
                    ?.takeIf { it != hit.resolvedTitle }
                    ?.let { MetaText(text = it, color = AarisColor.Muted) }
                // The matching passage is the answer for a text hit, so it is the row's substance
                // rather than a decoration.
                hit.snippet?.takeIf { it.isNotBlank() }?.let {
                    Text(text = it, style = MaterialTheme.typography.bodyMedium, color = AarisColor.Muted)
                }
            }
        }
    }
    if (group.hasMore) {
        fullWidthItem(key = "search-more-$id") {
            MetaText(
                text = "Narrow your search to see more matches.",
                color = AarisColor.Dim,
            )
        }
    }
}

/**
 * Correct what the source got wrong: title, author, synopsis, tags and cover art.
 *
 * Admin-only. The entry point is hidden for anyone else and the server refuses them anyway; this
 * screen simply is not offered rather than being offered and 403ing.
 *
 * Three things shape it. Saving sends **only the fields that changed**, because the server records
 * every field a PATCH sets as hand-edited and stops refreshing it from the source — so a form that
 * was opened, read and saved would quietly freeze a whole fiction against its own updates. The
 * cover is uploaded the moment it is picked, since it is its own route and its own request, and
 * there is nothing left to save afterwards. And what the server answers with is what is adopted:
 * the trimmed title, the de-duplicated tags and the rehosted cover URL are all its decisions, not
 * this screen's.
 */
/**
 * One private URL and the share sheet that hands it somewhere useful (#115).
 *
 * Share rather than copy-to-clipboard, and that is the point of putting these on a phone at all:
 * the goal is getting a tokenised feed URL *into a podcast app*, and on a phone share-sheet-to-app
 * is a far better path than a clipboard. On a desktop the clipboard is shared with the browser
 * that already has the URL, which is why the web page can settle for Copy.
 *
 * The URL itself is shown, truncated, rather than hidden behind the button: a link you cannot see
 * is one you cannot tell apart from the one you regenerated it away from.
 */
@Composable
private fun ShareUrlRow(label: String, url: String?, onShare: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MetaText(text = label)
        if (url.isNullOrBlank()) {
            MetaText(text = "Not available", color = AarisColor.Dim)
            return@Column
        }
        MetaText(text = url, color = AarisColor.Dim, maxLines = 2)
        OutlinedButton(onClick = { onShare(url) }) {
            Text("Share")
        }
    }
}

/**
 * One finished M4B export: what it is, how big it is, when it finished, and where it lives (#113).
 *
 * There is no play button, and that is the design rather than an omission — the app streams a
 * fiction chapter by chapter with a position per chapter, which beats one multi-gigabyte file with
 * a single position everywhere except inside another app. Nor is there a download button: the URL
 * needs the account's `Authorization` header, so the phone cannot hand it to the system browser or
 * to DownloadManager and expect anything but a 401. Sharing is the honest action for a link that
 * only means something to something holding a token.
 */
@Composable
private fun AudiobookExportListItem(row: AudiobookExportRow, onShare: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = row.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = AarisColor.Ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        row.detail.takeIf { it.isNotBlank() }?.let { MetaText(text = it, color = AarisColor.Muted) }
        row.finished?.let { MetaText(text = "Finished $it", color = AarisColor.Dim) }
        val url = row.downloadUrl
        if (url == null) {
            // The URL is built from the server's own BASE_URL and can come back empty. Saying so
            // beats a SHARE button that shares nothing.
            MetaText(text = "This server did not give a download link.", color = AarisColor.Dim)
        } else {
            MetaText(text = url, color = AarisColor.Dim, maxLines = 2)
            OutlinedButton(onClick = { onShare(url) }) {
                Text("Share link")
            }
        }
    }
}

/** Hand [text] to the system share sheet. [title] is what the chooser calls it. */
internal fun shareText(context: Context, text: String, title: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_SUBJECT, title)
    }
    // Always a chooser, never a remembered default: these are private URLs, and silently reopening
    // whatever app handled the last share is not a decision to make on someone's behalf.
    context.startActivity(Intent.createChooser(intent, title))
}

internal fun ebookExportFileName(fiction: FictionSummary): String {
    val base = fiction.slug?.takeIf { it.isNotBlank() } ?: fiction.title
    val safe = base.trim()
        .replace(Regex("[^A-Za-z0-9._ -]+"), "-")
        .replace(Regex("[ .-]+"), "-")
        .trim('-', '.')
        .ifBlank { "fiction-${fiction.id}" }
    return "${safe.removeSuffix(".epub")}.epub"
}

/** Reader and administrator actions are offered independently, as allowed by the server. */
@Composable
internal fun FictionMaintenanceSheet(
    fiction: FictionSummary,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onChoosePollScope: (() -> Unit)? = null,
    onApplyFilter: (() -> Unit)? = null,
    onRetag: (() -> Unit)? = null,
    onReconvertAll: (() -> Unit)? = null,
    /**
     * This server re-narrates in the background and keeps finished chapters playable meanwhile
     * (1.6.0 on). Only changes what the re-narrate row says about itself.
     */
    renarrationIsDeferred: Boolean = false,
    onRetryFailed: (() -> Unit)? = null,
    /** Ask the source for new chapters now (#112). Null on a server without the routes. */
    onPoll: (() -> Unit)? = null,
    onExportEbook: (() -> Unit)? = null,
    notificationSummary: String = "Choose when new chapters notify you",
    onNotificationSettings: (() -> Unit)? = null,
    /** This fiction's podcast feed URL, or null on a server that cannot report one (#115). */
    feedUrl: String? = null,
    onShareFeed: ((String) -> Unit)? = null,
    /** DNF it, or never again (#573). Any account's own; null where the server cannot. */
    onStopListening: (() -> Unit)? = null,
    /** Admin only: this token is shared, so rotating it re-subscribes everyone. */
    onRotateFeed: (() -> Unit)? = null,
    /** Null unless this account is an admin on a server that can edit fictions. */
    onEdit: (() -> Unit)? = null,
    /** Null unless this account is an admin on a server that can delete fictions. */
    onDelete: (() -> Unit)? = null,
    isDeleting: Boolean = false,
) {
    BookActionsSheet(onDismiss) {
        val hasReaderActions = onPoll != null || onChoosePollScope != null || onExportEbook != null ||
            onNotificationSettings != null || (!feedUrl.isNullOrBlank() && onShareFeed != null) ||
            onStopListening != null
        if (hasReaderActions) {
            BookActionHeading("This book")
            onPoll?.let { poll ->
                AarisActionRow(
                    // "The author posted an hour ago, where is it" is the single most likely
                    // reason to want the phone to *do* something to a fiction rather than play it,
                    // so it is the first row here. Not admin-gated, and that is the server's
                    // decision rather than a looser one taken here: the route is rate-limited
                    // server-side and a fresh chapter benefits every reader.
                    title = "Check for new chapters",
                    subtitle = "Checks the source now, before the next scheduled check",
                    enabled = !isBusy,
                    onClick = poll,
                )
            }
            onChoosePollScope?.let { chooseScope ->
                AarisActionRow(
                    title = "Fetch chapters",
                    subtitle = "Choose all chapters or a number from the start or end",
                    enabled = !isBusy,
                    onClick = chooseScope,
                )
            }
            onExportEbook?.let { export ->
                AarisActionRow(
                    title = "Download EPUB",
                    subtitle = "Saves this book as an EPUB file",
                    enabled = !isBusy,
                    onClick = export,
                )
            }
            onNotificationSettings?.let { open ->
                AarisActionRow(
                    title = "Chapter notifications",
                    subtitle = notificationSummary,
                    enabled = !isBusy,
                    onClick = open,
                )
            }
            feedUrl?.takeIf { it.isNotBlank() }?.let { url ->
                onShareFeed?.let { share ->
                    AarisActionRow(
                        title = "Share podcast feed",
                        subtitle = "Subscribe a podcast app to this book. The link carries a " +
                            "token — anyone holding it can listen without signing in.",
                        enabled = true,
                        onClick = { share(url) },
                    )
                }
            }
            onStopListening?.let { stop ->
                AarisActionRow(
                    title = "Stop listening",
                    subtitle = "Remove this book from your library and keep your rating, review and listening history.",
                    enabled = !isBusy,
                    onClick = stop,
                )
            }
        }

        val hasAdminActions = listOf(
            onApplyFilter,
            onRetag,
            onReconvertAll,
            onRetryFailed,
            onRotateFeed,
            onEdit,
            onDelete,
        ).any { it != null }
        if (hasAdminActions) {
            if (hasReaderActions) Spacer(modifier = Modifier.height(16.dp))
            BookActionHeading("Admin")
            onEdit?.let { edit ->
                AarisActionRow(
                    title = "Edit details",
                    subtitle = "Title, author, synopsis, tags and cover art",
                    enabled = !isBusy,
                    onClick = edit,
                )
            }
            onRetryFailed?.let { retry ->
                AarisActionRow(
                    title = "Retry failed chapters",
                    subtitle = "${fiction.errorChapters} failed",
                    enabled = !isBusy,
                    onClick = retry,
                )
            }
        }
        onApplyFilter?.let { applyFilter ->
            AarisActionRow(
                title = "Re-apply chapter filter",
                subtitle = "Exclude matching chapters. Chapters you already excluded stay excluded.",
                enabled = !isBusy,
                onClick = applyFilter,
            )
        }
        onRetag?.let { retag ->
            AarisActionRow(
                title = "Refresh MP3 tags",
                subtitle = "Update tags on existing files and keep the original audio.",
                enabled = !isBusy,
                onClick = retag,
            )
        }
        onReconvertAll?.let { reconvertAll ->
            AarisActionRow(
                title = "Re-narrate every chapter",
                subtitle = renarrateSubtitle(fiction.totalChapters, renarrationIsDeferred),
                enabled = !isBusy,
                onClick = reconvertAll,
            )
        }
        onRotateFeed?.let { rotate ->
            AarisActionRow(
                title = "Regenerate feed link",
                subtitle = "Everyone subscribed to this book will need to subscribe again.",
                enabled = !isBusy,
                onClick = rotate,
                color = AarisColor.Warning,
            )
        }
        // Last, and the only row here that destroys something. It was the last control in the
        // header for the same reason; the difference is that it is no longer one rectangle among
        // ten identical ones, and it now says what it takes with it.
        onDelete?.let { delete ->
            AarisActionRow(
                title = if (isDeleting) "Deleting…" else "Delete book",
                subtitle = "Removes the book, its chapters and their audio from the server, " +
                    "for everyone",
                enabled = !isBusy && !isDeleting,
                onClick = delete,
                color = AarisColor.Danger,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FictionPollScopeSheet(
    onDismiss: () -> Unit,
    onPoll: (PollScope) -> Unit,
) {
    var direction by rememberSaveable { mutableStateOf("Last") }
    var countText by rememberSaveable { mutableStateOf("25") }
    val count = countText.toIntOrNull()?.takeIf { it > 0 }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AarisColor.BgRaise,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Fetch chapters",
                style = MaterialTheme.typography.titleLarge,
                color = AarisColor.Ink,
                modifier = Modifier.semantics { heading() },
            )
            AarisActionRow(
                title = "All chapters",
                subtitle = "Re-read the whole chapter list",
                enabled = true,
                onClick = { onPoll(PollScope.All) },
            )
            MetaText(text = "Choose part of the chapter list", color = AarisColor.Dim)
            AarisChoiceRow(
                options = listOf("First", "Last"),
                selected = direction,
                label = { it },
                onSelect = { direction = it },
            )
            AarisChoiceRow(
                options = listOf(10, 25, 50, 100),
                selected = count ?: 0,
                label = { it.toString() },
                onSelect = { countText = it.toString() },
            )
            OutlinedTextField(
                value = countText,
                onValueChange = { countText = it },
                label = { Text("Custom chapter count") },
                supportingText = {
                    if (count == null) Text("Enter a positive whole number")
                },
                isError = count == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    val validCount = count ?: return@Button
                    onPoll(
                        if (direction == "First") PollScope.First(validCount)
                        else PollScope.Last(validCount),
                    )
                },
                enabled = count != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
            ) {
                Text("Fetch ${direction.lowercase()}")
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
internal fun FictionEditScreen(
    padding: PaddingValues,
    fiction: FictionSummary,
    repository: TtsRoadRepository,
    isAdmin: Boolean,
    /** Called with the server's copy after every accepted write — an edit or a cover alike. */
    onFictionChanged: (FictionSummary) -> Unit,
    onDone: () -> Unit,
    exit: EditorExit,
    editorSession: SessionState? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val cache = remember { ServiceLocator.libraryCache(context) }
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    val fields = rememberBookEditorFields(fiction.id)
    val title = fields.read(fiction, BookField.Title)
    val author = fields.read(fiction, BookField.Author)
    val description = fields.read(fiction, BookField.Synopsis)
    val tagText = fields.read(fiction, BookField.Tags)
    val voice = fields.read(fiction, BookField.Voice)
    val rate = fields.read(fiction, BookField.Rate)
    var conflicts by remember(fiction.id) { mutableStateOf(emptyList<BookConflict>()) }
    var voices by remember(fiction.id) { mutableStateOf<List<MobileVoice>?>(null) }
    // The server's own default, for the tag on its row. Null before server 1.6.1.
    var defaultVoice by remember(fiction.id) { mutableStateOf<String?>(null) }
    val favourites = rememberVoiceFavourites(
        load = { repository.voiceFavourites() },
        save = { repository.setVoiceFavourites(it) },
    )
    var isLoadingVoices by remember(fiction.id) { mutableStateOf(false) }
    var voiceLoadError by remember(fiction.id) { mutableStateOf<String?>(null) }
    var voiceLoadRequest by remember(fiction.id) { mutableStateOf(0) }
    var showVoicePicker by rememberSaveable(fiction.id) { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var isUploading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var confirmRevert by remember { mutableStateOf(false) }

    val draft = FictionMetadataDraft(
        title = title,
        author = author,
        description = description,
        tags = tagText,
    )
    val metadataPatch = remember(fiction, draft) { fictionMetadataPatch(fiction, draft) }
    val canEditNarration = canPickVoice(capabilities, isAdmin)
    val narrationPatch = remember(fiction, voice, rate, canEditNarration) {
        if (canEditNarration) fictionNarrationPatch(fiction, voice, rate) else null
    }
    val patch = remember(metadataPatch, narrationPatch) {
        withNarration(metadataPatch, narrationPatch)
    }
    val changedRateProblem = remember(fiction.rate, rate, canEditNarration) {
        val changed = canEditNarration && rate.trim() != fiction.rate.orEmpty().trim()
        when {
            !changed -> null
            rate.isBlank() -> "A rate cannot be empty. Use +0% for the normal pace."
            else -> voiceRateProblem(rate)
        }
    }
    val narrationConsequence = remember(fiction, voice, rate, canEditNarration) {
        if (canEditNarration) voiceChangeConsequence(fiction, voice, rate) else null
    }
    val overridden = fiction.overriddenFields
    val isBusy = isSaving || isUploading
    val editsEverything = fiction.supportsMetadataEditing
    // Clearing the title or typing part of a rate changes the draft before it can be saved.
    val changedLabels = changedFieldLabels(
        patch,
        clearedTitle = !draft.hasUsableTitle && fiction.title.isNotBlank(),
        invalidRate = changedRateProblem != null,
    )
    androidx.compose.runtime.SideEffect {
        exit.dirty = changedLabels.isNotEmpty()
        exit.busy = isBusy
    }

    // The catalogue is only asked for when both halves of the UI gate are true. Listing is open to
    // any signed-in user, but saving a voice is admin-only; fetching it for a control that cannot
    // be used would turn an intentional omission into an unexplained network request.
    LaunchedEffect(fiction.id, canEditNarration, voiceLoadRequest) {
        if (!canEditNarration) {
            voices = null
            isLoadingVoices = false
            voiceLoadError = null
            showVoicePicker = false
            return@LaunchedEffect
        }
        isLoadingVoices = true
        voiceLoadError = null
        runCatching { repository.voiceCatalogue() }
            .onSuccess {
                voices = it?.voices.orEmpty()
                defaultVoice = it?.defaultVoice
            }
            .onFailure { voiceLoadError = it.userMessage("Could not load the server's voices.") }
        isLoadingVoices = false
    }

    /**
     * Adopt whatever the server answered with, and say so.
     *
     * The echoed fiction is the only trustworthy account of what a write did, and it has to reach
     * three places: the library lists, the back stack, and the form's own baseline for "what has
     * changed". Answers true when the write landed.
     */
    fun adopt(result: FictionEditResult, done: String, unsupported: String): Boolean = when (result) {
        is FictionEditResult.Saved -> {
            result.fiction?.let { saved ->
                cache.applyFiction(saved)
                onFictionChanged(saved)
            }
            isError = false
            message = done
            true
        }

        is FictionEditResult.Refused -> {
            isError = true
            message = result.message
            false
        }

        FictionEditResult.Unsupported -> {
            isError = true
            message = unsupported
            false
        }
    }

    fun save(reviewed: List<BookConflict> = emptyList()) {
        val changes = patch ?: return
        if (isSaving || isUploading) return
        isSaving = true
        message = null
        scope.launch {
            try {
                val owner = editorSession ?: repository.currentSession()
                val latest = repository.fictionForEdit(fiction.id, owner)
                if (!owner.isSameSession(repository.currentSession())) return@launch
                val check = fields.check(latest, changes)
                if (check.conflicts.isNotEmpty() && check.conflicts != reviewed) {
                    conflicts = check.conflicts
                    return@launch
                }
                val result = check.patch?.let { repository.updateFiction(fiction.id, it, owner) }
                    ?: FictionEditResult.Saved(latest)
                if (!owner.isSameSession(repository.currentSession())) return@launch
                if (adopt(result, "Saved.", "This server cannot edit books.")) onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                isError = true
                message = e.userMessage("Could not save those details.")
            } finally {
                isSaving = false
            }
        }
    }

    /**
     * Hand the edited fields back to the source.
     *
     * This drops the protection, not the text. Nothing on screen changes until the fiction is next
     * polled, which is exactly what the confirmation says.
     */
    fun revert() {
        scope.launch {
            isSaving = true
            message = null
            val result = runCatching {
                repository.updateFiction(fiction.id, FictionUpdateRequest(clearOverrides = overridden))
            }.getOrElse { FictionEditResult.Refused(it.userMessage("Could not hand those fields back.")) }
            adopt(
                result,
                "Handed back. The next poll may replace them.",
                "This server cannot edit books.",
            )
            isSaving = false
        }
    }

    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        // A cancelled picker is not an event: no message, no state change.
        if (uri != null) {
            scope.launch {
                isUploading = true
                message = null
                // The same read-and-send the cover viewer uses, so the two cannot come to disagree
                // about what is too big or what a 404 means.
                adopt(
                    uploadPickedCover(context.contentResolver, repository, fiction.id, uri),
                    "Cover updated.",
                    CoverUploadUnsupportedMessage,
                )
                isUploading = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
        }

        MetaHeading(text = "Cover", color = AarisColor.Accent)
        AarisCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                CoverThumb(imageUrl = fiction.coverImageUrl, fallback = fiction.title, size = 96)
                Spacer(modifier = Modifier.width(16.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (fiction.isMetadataOverridden(MetadataFieldCoverImageUrl)) {
                        AarisTag(text = "Hand-picked")
                    }
                    MetaText(
                        text = "JPEG, PNG, WEBP or GIF, up to 10 MB. It replaces the cover " +
                            "everywhere, for everyone.",
                        color = AarisColor.Dim,
                    )
                    OutlinedButton(
                        onClick = {
                            pickCover.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = !isBusy && editsEverything,
                    ) {
                        Text(if (isUploading) "Uploading" else "Choose image")
                    }
                }
            }
        }

        MetaHeading(text = "Details", color = AarisColor.Accent)
        AarisCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (!editsEverything) {
                    MetaText(
                        text = "This server can only edit the title and author. Ask whoever set up your server to update it " +
                            "for the synopsis, tags and cover art.",
                        color = AarisColor.Warning,
                    )
                }
                MetadataField(
                    label = "Title",
                    value = title,
                    onValueChange = { fields.change(fiction, BookField.Title, it) },
                    enabled = !isBusy,
                    isOverridden = fiction.isMetadataOverridden(MetadataFieldTitle),
                )
                if (!draft.hasUsableTitle) {
                    MetaText(text = "A book has to be called something.", color = AarisColor.Danger)
                }
                MetadataField(
                    label = "Author",
                    value = author,
                    onValueChange = { fields.change(fiction, BookField.Author, it) },
                    enabled = !isBusy,
                    isOverridden = fiction.isMetadataOverridden(MetadataFieldAuthor),
                    supporting = "Leave it empty to clear it.",
                )
                MetadataField(
                    label = "Synopsis",
                    value = description,
                    onValueChange = { fields.change(fiction, BookField.Synopsis, it) },
                    enabled = !isBusy && editsEverything,
                    isOverridden = fiction.isMetadataOverridden(MetadataFieldDescription),
                    singleLine = false,
                    minLines = 4,
                    supporting = "Leave it empty to clear it.",
                )
                MetadataField(
                    label = "Tags",
                    value = tagText,
                    onValueChange = { fields.change(fiction, BookField.Tags, it) },
                    enabled = !isBusy && editsEverything,
                    isOverridden = fiction.isMetadataOverridden(MetadataFieldTags),
                    supporting = "Separated by commas. Up to 50, and duplicates are dropped.",
                )
                // The chips are what will actually be stored — same trimming, same de-duplication
                // the server does — so the field is a preview rather than a promise.
                if (draft.parsedTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        draft.parsedTags.forEach { tag -> AarisTag(text = tag) }
                    }
                }
            }
        }

        if (canEditNarration) {
            MetaHeading(text = "Narration", color = AarisColor.Accent)
            AarisCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetaText(text = "Voice", color = AarisColor.Accent)
                    OutlinedButton(
                        onClick = { showVoicePicker = true },
                        enabled = !isBusy && !isLoadingVoices && !voices.isNullOrEmpty(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
                    ) {
                        Text(
                            when {
                                isLoadingVoices -> "Loading voices…"
                                voice.isBlank() -> "Choose a voice"
                                else -> voice
                            },
                        )
                    }
                    when {
                        voiceLoadError != null -> {
                            ErrorLine(voiceLoadError.orEmpty())
                            TextButton(
                                onClick = { voiceLoadRequest += 1 },
                                enabled = !isBusy && !isLoadingVoices,
                            ) {
                                Text("Try again")
                            }
                        }

                        !isLoadingVoices && voices?.isEmpty() == true -> MetaText(
                            text = "This server published an empty voice list.",
                            color = AarisColor.Warning,
                        )
                    }
                    MetadataField(
                        label = "Rate",
                        value = rate,
                        onValueChange = { fields.change(fiction, BookField.Rate, it) },
                        enabled = !isBusy,
                        supporting = "The synthesis rate for chapters converted from now on, for " +
                            "example +0%, +25% or -10%.",
                    )
                    changedRateProblem?.let {
                        MetaText(text = it, color = AarisColor.Danger)
                    }
                    narrationConsequence?.let {
                        MetaText(text = it, color = AarisColor.Warning)
                    }
                }
            }
        }

        Button(
            onClick = { save() },
            // Nothing changed means nothing to send: a PATCH carrying an untouched field would
            // freeze it against the source for no reason at all.
            enabled = !isBusy && patch != null && draft.hasUsableTitle && changedRateProblem == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isSaving) "Saving" else "Save changes")
        }

        message?.let {
            MetaText(text = it, color = if (isError) AarisColor.Danger else AarisColor.Muted)
            if (isError) ErrorDetails(details = lastErrorDetailsFor(it))
        }

        if (editsEverything) {
            MetaHeading(text = "Hand-edited", color = AarisColor.Accent)
            AarisCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (overridden.isEmpty()) {
                        MetaText(
                            text = "Nothing has been edited here. Every field still follows the " +
                                "source, and changes there arrive with the next poll.",
                            color = AarisColor.Dim,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            overridden.forEach { field -> AarisTag(text = metadataFieldLabel(field)) }
                        }
                        MetaText(
                            text = "The source no longer overwrites these. Everything else is still " +
                                "refreshed when the book is polled.",
                            color = AarisColor.Dim,
                        )
                        OutlinedButton(
                            onClick = { confirmRevert = true },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Use source values")
                        }
                    }
                }
            }
        }
    }

    if (exit.confirming) {
        ConfirmDialog(
            title = "Discard unsaved changes?",
            body = formatDiscardBody(changedLabels),
            confirmLabel = "Discard",
            onConfirm = exit::discard,
            onDismiss = exit::cancel,
        )
    }

    if (conflicts.isNotEmpty()) {
        ConfirmDialog(
            title = "Book details changed",
            body = conflicts.warning(),
            confirmLabel = "Use my edits",
            onDismiss = { conflicts = emptyList() },
            onConfirm = {
                val reviewed = conflicts
                conflicts = emptyList()
                save(reviewed)
            },
        )
    }

    if (confirmRevert) {
        ConfirmDialog(
            title = "Use source values?",
            // Specific about what it does *not* do. "Revert" reads as an undo, and this is not one:
            // the text on screen stays until the fiction is polled and the source replaces it.
            body = "The source is allowed to overwrite " +
                overridden.joinToString(", ") { metadataFieldLabel(it).lowercase() } +
                " again from the next poll. It does not bring the old values back — what is here " +
                "now stays until the source replaces it.",
            confirmLabel = "Hand them back",
            onConfirm = {
                confirmRevert = false
                revert()
            },
            onDismiss = { confirmRevert = false },
        )
    }

    // Read when the picker opens rather than with the form: it is one more request, and only the
    // picker draws it. Every time, because the list may have been changed in a browser since.
    LaunchedEffect(showVoicePicker) {
        if (showVoicePicker) favourites.refresh()
    }
    if (showVoicePicker) {
        voices?.takeIf { it.isNotEmpty() }?.let { loaded ->
            VoicePickerSheet(
                voices = loaded,
                current = voice,
                onSelect = {
                    fields.change(fiction, BookField.Voice, it)
                    showVoicePicker = false
                },
                onDismiss = { showVoicePicker = false },
                defaultVoice = defaultVoice,
                favourites = favourites,
            )
        }
    }
}

/** What a `metadata_overrides` name is called on screen. */
private fun metadataFieldLabel(field: String): String = when (field) {
    MetadataFieldTitle -> "Title"
    MetadataFieldAuthor -> "Author"
    MetadataFieldDescription -> "Synopsis"
    MetadataFieldCoverImageUrl -> "Cover"
    MetadataFieldTags -> "Tags"
    // A field name from a server newer than this build. Showing it plainly is more use than
    // dropping it: whatever it is, the user is being told it is no longer following the source.
    else -> field.replace('_', ' ')
}

/**
 * One labelled field in the metadata editor, marked when the source no longer owns it.
 *
 * The marker is not decoration. "Why is this fiction's description still the old one" and "why did
 * my correction survive the poll" are the same question from opposite sides, and this tag is the
 * answer to both.
 */
@Composable
private fun MetadataField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    isOverridden: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    supporting: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetaText(text = label, color = AarisColor.Accent)
            if (isOverridden) AarisTag(text = "Hand-edited")
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            minLines = minLines,
            modifier = Modifier.fillMaxWidth(),
        )
        supporting?.let { MetaText(text = it, color = AarisColor.Dim) }
    }
}

internal const val FindSomethingLabel = "Browse books"

@Composable
internal fun EmptyCard(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    AarisCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetaText(text = message)
            // A new account lands here with nothing to resume: say where to find something (#508).
            if (actionLabel != null && onAction != null) {
                Button(
                    onClick = onAction,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

/**
 * The read-along reader: a chapter's text, following the audio.
 *
 * Reading works with nothing playing at all — that is both a feature in its own right and the only
 * thing a chapter with no timings can offer — so playback state only ever *adds* a highlight.
 *
 * When the reader *is* showing what is playing it also follows the audio across a chapter boundary,
 * via [onFollowChapter] — see [readerFollowTarget] for which changes count. Every piece of
 * per-chapter state below hangs off `screen.chapterId`, so re-targeting the entry reloads the text,
 * re-arms the highlight and resets the scroll without any of them needing to know it happened.
 */
@Composable
internal fun ReaderScreen(
    padding: PaddingValues,
    session: SessionState,
    screen: AppScreen.Reader,
    playerState: PlayerUiState,
    playbackController: PlaybackController,
    repository: TtsRoadRepository,
    onFollowChapter: (AppScreen.Reader) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val readerPreferences = remember { ServiceLocator.readerPreferences(context) }
    // Reader appearance follows the account, so the page looks the same in the browser. The store
    // is still what the reader renders from — the sync writes through it, not around it.
    val accountPreferenceSync = remember { ServiceLocator.accountPreferenceSync(context) }
    val prefs by readerPreferences.prefs.collectAsStateWithLifecycle(initialValue = ReaderPrefs())
    // Only for the settings sheet's footer, which has to say whether these follow the account.
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    val sleepTimer = remember { ServiceLocator.sleepTimer() }
    val sleepTimerState by sleepTimer.state.collectAsStateWithLifecycle()
    val palette = remember(prefs.theme) { readerPalette(prefs.theme) }

    var document by remember(screen.chapterId) { mutableStateOf<ReadAlongDocument?>(null) }
    var error by remember(screen.chapterId) { mutableStateOf<String?>(null) }
    var loading by remember(screen.chapterId) { mutableStateOf(true) }
    var reloadToken by remember(screen.chapterId) { mutableStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    // A background response can refine timing while someone is writing a note. Keep the
    // selection whenever the underlying text is unchanged.
    var passage by remember(screen.chapterId, document?.text) { mutableStateOf<ReaderPassage?>(null) }

    val recordings by repository.readerRecordings.collectAsStateWithLifecycle()
    LaunchedEffect(screen.chapterId, reloadToken, session, recordings[screen.chapterId], capabilities.readAlong) {
        loading = true
        error = null
        try {
            document = repository.localReadAlong(screen.chapterId, session)
            // While fresh data is loading, keep the same LazyListState and saved passage.
            if (capabilities.readAlong) document = repository.readAlong(screen.chapterId, asSession = session)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.userMessage("Could not load the chapter text")
        } finally {
            loading = false
        }
    }

    // Only highlight when this is the chapter actually playing. Opening the reader for a different
    // chapter is an ordinary thing to do, and highlighting it against someone else's audio would
    // be worse than not highlighting at all.
    val playingItem = playerState.queue.getOrNull(playerState.currentIndex)
    val playingChapterId = playingItem?.let { TtsRoadMediaIds.chapterId(it.mediaId) }
    val isPlayingThisChapter = playingChapterId == screen.chapterId

    // Seeded with whatever was playing when this entry was composed, which is what makes a reader
    // opened on an unrelated chapter stay there: it never matches, so it never follows. A re-target
    // recomposes this whole subtree under a new save key, and the seed matches again on the way in.
    var followPlayback by rememberSaveable(screen.chapterId, screen.searchOffset, screen.savedPositionMs) {
        mutableStateOf(screen.searchOffset == null && screen.savedPositionMs == null)
    }
    var previousPlayingChapterId by remember { mutableStateOf(playingChapterId) }
    val modalOpen = showSettings || passage != null
    LaunchedEffect(playingChapterId, modalOpen) {
        if (modalOpen) return@LaunchedEffect
        val target = readerFollowTarget(
            readerChapterId = screen.chapterId,
            previousPlayingChapterId = previousPlayingChapterId,
            playingChapterId = playingChapterId,
            following = followPlayback,
        )
        previousPlayingChapterId = playingChapterId
        // A drag only pauses scrolling within this chapter. An opened search passage stays put
        // until the listener chooses to follow.
        if ((screen.searchOffset == null || followPlayback) && target != null) {
            // The queue row is where the id came from, so its title describes the same chapter.
            // Keep it as a fallback for documents without a title.
            onFollowChapter(
                AppScreen.Reader(chapterId = target, title = playingItem?.title ?: screen.title),
            )
        }
    }

    val highlight = rememberReaderHighlight(document, screen.chapterId, playbackController::readAlongSample)

    val listState = rememberLazyListState()
    // The chapter header occupies list index 0, so paragraph N is list item N + 1.
    fun paragraphListIndex(paragraph: Int) = paragraph + 1

    var searchPositioned by rememberSaveable(screen.chapterId, screen.searchOffset) { mutableStateOf(false) }
    LaunchedEffect(screen.searchOffset, document) {
        val offset = screen.searchOffset ?: return@LaunchedEffect
        val loaded = document ?: return@LaunchedEffect
        if (searchPositioned || followPlayback) return@LaunchedEffect
        val paragraph = loaded.paragraphForSearch(offset)
        if (paragraph >= 0) listState.scrollToItem(paragraphListIndex(paragraph))
        searchPositioned = true
    }
    var positioned by rememberSaveable(screen.chapterId, screen.savedPositionMs) { mutableStateOf(false) }
    LaunchedEffect(document, screen.savedPositionMs) {
        val loaded = document ?: return@LaunchedEffect
        val time = screen.savedPositionMs ?: return@LaunchedEffect
        if (positioned || followPlayback) return@LaunchedEffect
        val word = loaded.highlightAtMillis(time).word ?: return@LaunchedEffect
        val paragraph = loaded.paragraphIndexAt(word.start)
        // The title lives at index zero. Opening saved text never seeks the audio.
        if (paragraph >= 0) listState.scrollToItem(paragraph + 1)
        positioned = true
    }
    val activeParagraph = remember(highlight, document) {
        val loaded = document
        val word = highlight.word
        if (loaded == null || word == null) -1 else loaded.paragraphIndexAt(word.start)
    }

    // The laid-out text of the paragraph being spoken, published upwards by [ReaderParagraph].
    //
    // Auto-scroll needs the *line* the highlight is on, and only Compose's text layout knows where
    // that is: a paragraph is a single lazy-list item however many lines it wraps to, so the list
    // alone can place the paragraph and nothing finer. Exactly one paragraph is active at a time,
    // so this is one result rather than a map that would have to be pruned as the reader moves.
    var activeLayout by remember(screen.chapterId) {
        mutableStateOf<Pair<Int, TextLayoutResult>?>(null)
    }

    // Which line inside that paragraph is being spoken, or -1 when it cannot be known yet — nothing
    // highlighted, or the paragraph has not reported a layout since it became the active one.
    val activeLine = remember(highlight, activeLayout, activeParagraph, document) {
        val loaded = document ?: return@remember -1
        val word = highlight.word ?: return@remember -1
        val (laidOut, layout) = activeLayout ?: return@remember -1
        if (laidOut != activeParagraph) return@remember -1
        val paragraph = loaded.paragraphs.getOrNull(activeParagraph) ?: return@remember -1
        // The layout indexes the paragraph's own string, so the cue's chapter-wide offset has to be
        // rebased onto it — and clamped, because a cue can start in the whitespace the span drops.
        val local = (word.start - paragraph.start).coerceIn(0, paragraph.length)
        runCatching { layout.getLineForOffset(local) }.getOrDefault(-1)
    }

    // A drag hands control to the user and keeps it. Re-scrolling under a finger is the single most
    // irritating thing an auto-scrolling reader can do, so it offers to catch up instead.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                followPlayback = false
                positioned = true
            }
        }
    }

    /**
     * Put the line being spoken back near the top of the page, if it has drifted out of the band.
     *
     * Two cases, because only one of them can be measured. When the active paragraph is on screen
     * its text layout says which line is being spoken and the lazy list says how far down the
     * viewport that paragraph starts, so the correction is a scroll by the difference — and that is
     * what keeps the highlight in view *inside* a paragraph taller than the screen. When it is off
     * screen there is no layout to ask, because the lazy list has disposed it; the paragraph is
     * brought to the anchor instead, and it publishes its layout on the way in so the next pass can
     * refine to the line.
     */
    suspend fun scrollToActiveLine() {
        val layoutInfo = listState.layoutInfo
        val viewport = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        val listIndex = paragraphListIndex(activeParagraph)
        val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == listIndex }
        val layout = activeLayout?.takeIf { it.first == activeParagraph }?.second
        if (item == null || layout == null || activeLine < 0) {
            listState.animateScrollToItem(listIndex, readerAutoScrollOffsetPx(viewport))
            return
        }
        val paragraphTop = item.offset - layoutInfo.viewportStartOffset
        val delta = readerFollowScrollDelta(
            lineTopPx = paragraphTop + layout.getLineTop(activeLine).roundToInt(),
            lineBottomPx = paragraphTop + layout.getLineBottom(activeLine).roundToInt(),
            viewportHeightPx = viewport,
        ) ?: return
        listState.animateScrollBy(delta.toFloat())
    }

    // Keyed on the spoken *line*, not the spoken word: inside a line there is nothing to correct,
    // and re-deciding once per cue would start an animation over itself three times a second.
    LaunchedEffect(activeParagraph, activeLine, followPlayback, modalOpen) {
        if (!followPlayback || activeParagraph < 0 || modalOpen) return@LaunchedEffect
        scrollToActiveLine()
    }

    val view = LocalView.current
    // True while playing and for a short grace after it stops; see shouldKeepReaderScreenOn.
    // Seeded true so opening the reader on a paused chapter gets the same grace as a pause would.
    var audioRecentlyActive by remember { mutableStateOf(true) }
    LaunchedEffect(playerState.isPlaying) {
        if (playerState.isPlaying) {
            audioRecentlyActive = true
        } else {
            delay(ReaderScreenOnGraceMs)
            audioRecentlyActive = false
        }
    }
    DisposableEffect(sleepTimerState.isFading, audioRecentlyActive) {
        view.keepScreenOn = shouldKeepReaderScreenOn(
            sleepTimerFading = sleepTimerState.isFading,
            audioRecentlyActive = audioRecentlyActive,
        )
        onDispose { view.keepScreenOn = false }
    }

    fun seekToOffset(charOffset: Int) {
        val loaded = document?.takeIf { it.chapterId == screen.chapterId } ?: return
        val positionMs = loaded.seekMillisForOffset(charOffset) ?: return
        if (playbackController.readAlongSample()?.mediaId != "chapter:${screen.chapterId}") return
        playbackController.seekTo(positionMs)
        followPlayback = true
    }

    val loaded = document
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .background(palette.background),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            when {
                loading && loaded == null -> LoadingPane(PaddingValues(0.dp))

                loaded == null && error != null -> ErrorPane(
                    padding = PaddingValues(0.dp),
                    message = error ?: "Could not load the chapter text",
                    onRetry = { reloadToken++ },
                )

                // A 404 is an ordinary answer for a chapter without read-along text.
                loaded == null -> Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MetaHeading(text = "No text for this chapter", color = palette.muted)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "This chapter was converted before read-along text was recorded.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted,
                        textAlign = TextAlign.Center,
                    )
                }

                else -> ReaderPage(
                    document = loaded,
                    chapterTitle = loaded.title.ifBlank { screen.title },
                    highlight = highlight,
                    palette = palette,
                    prefs = prefs,
                    listState = listState,
                    isPlayingThisChapter = isPlayingThisChapter,
                    activeParagraph = activeParagraph,
                    onActiveLayout = { paragraph, layout -> activeLayout = paragraph to layout },
                    onSeekToOffset = ::seekToOffset,
                    onChoose = { passage = it },
                )
            }
        }

        if (loaded != null) {
            ReaderTools(
                palette = palette,
                following = followPlayback,
                canFollow = isPlayingThisChapter && loaded.hasTimings,
                hasPlayback = playingChapterId != null && (!isPlayingThisChapter || loaded.hasTimings),
                onAppearance = { showSettings = true },
                onPauseFollowing = { followPlayback = false },
                onCatchUp = {
                    followPlayback = true
                    if (playingChapterId != null && !isPlayingThisChapter) {
                        onFollowChapter(AppScreen.Reader(playingChapterId, playingItem.title))
                    }
                },
            )
        }
    }

    val selection = passage
    if (loaded != null && selection != null) {
        ReaderPassageDialog(
            document = loaded,
            passage = selection,
            onSave = if (!capabilities.bookmarks) null else { chosen, note ->
                checkNotNull(
                    repository.createBookmark(
                        chapterId = loaded.chapterId,
                        positionSeconds = (chosen.positionMs ?: 0L) / 1000.0,
                        label = chosen.text,
                        note = note,
                        owner = session,
                    ),
                )
            },
            onReport = if (!capabilities.pronunciationReports) null else { chosen ->
                checkNotNull(
                    repository.createPronunciationReport(
                        chapterId = loaded.chapterId,
                        fictionId = loaded.fictionId.takeIf { it > 0 },
                        positionSeconds = requireNotNull(chosen.positionMs) / 1000.0,
                        word = requireNotNull(chosen.word),
                        owner = session,
                    ),
                )
            },
            onDismiss = { passage = null },
        )
    }

    if (showSettings) {
        ReaderSettingsSheet(
            prefs = prefs,
            syncsWithAccount = capabilities.playerPreferences,
            onDismiss = { showSettings = false },
            onFontScale = { scope.launch { accountPreferenceSync.setReaderFontScale(it) } },
            onLineHeight = { scope.launch { accountPreferenceSync.setReaderLineHeight(it) } },
            onTheme = { scope.launch { accountPreferenceSync.setReaderTheme(it) } },
            onHighlight = { scope.launch { accountPreferenceSync.setReaderHighlight(it) } },
        )
    }
}

/** The page itself: paragraphs, the band, and the tap target that seeks. */
@Composable
private fun ReaderPage(
    document: ReadAlongDocument,
    chapterTitle: String,
    highlight: ReadAlongHighlight,
    palette: ReaderPalette,
    prefs: ReaderPrefs,
    listState: LazyListState,
    isPlayingThisChapter: Boolean,
    /** Index of the paragraph being spoken, or -1. Only that one reports its text layout. */
    activeParagraph: Int,
    onActiveLayout: (paragraph: Int, layout: TextLayoutResult) -> Unit,
    onSeekToOffset: (Int) -> Unit,
    onChoose: (ReaderPassage) -> Unit,
) {
    // Multiplies the system font scale rather than replacing it: `sp` already carries the user's
    // accessibility setting, and this is the reader-specific adjustment on top of it.
    val bodyFontSize = 17.sp * prefs.fontScale
    val bodyStyle = MaterialTheme.typography.bodyLarge.copy(
        color = palette.ink,
        fontSize = bodyFontSize,
        // Spacing is a multiple of the font size, which is how the server and the web reader both
        // express it. This used to be a fixed 28sp against a 17sp body — a ratio of 1.65 — so the
        // default reading is very slightly airier than before, at the 1.75 the server declares.
        lineHeight = bodyFontSize * prefs.lineHeight,
    )

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "reader-header") {
            Column {
                Text(
                    text = chapterTitle.ifBlank { "Chapter" },
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall.copy(lineBreak = LineBreak.Heading),
                    color = palette.ink,
                )
                val hint = when {
                    !document.hasTimings -> "This text won’t follow the audio."
                    !isPlayingThisChapter -> "Play this chapter to follow along."
                    else -> "Tap a word to seek."
                }
                MetaText(text = "$hint Hold a word to select text.", color = palette.muted)
                HorizontalDivider(thickness = 1.dp, color = palette.line)
            }
        }

        itemsIndexed(
            document.paragraphs,
            key = { index, span -> "p-$index-${span.start}" },
        ) { index, span ->
            ReaderParagraph(
                document = document,
                span = span,
                highlight = highlight,
                palette = palette,
                granularity = prefs.highlight,
                style = bodyStyle,
                isActiveParagraph = index == activeParagraph,
                onActiveLayout = { onActiveLayout(index, it) },
                onSeekToOffset = onSeekToOffset,
                canSeek = isPlayingThisChapter && document.hasTimings,
                onChoose = onChoose,
            )
        }
    }
}

@Composable
internal fun ReaderParagraph(
    document: ReadAlongDocument,
    span: TextSpan,
    highlight: ReadAlongHighlight,
    palette: ReaderPalette,
    granularity: HighlightGranularity,
    style: TextStyle,
    isActiveParagraph: Boolean,
    onActiveLayout: (TextLayoutResult) -> Unit,
    onSeekToOffset: (Int) -> Unit,
    canSeek: Boolean = document.hasTimings,
    onChoose: (ReaderPassage) -> Unit = {},
) {
    // Rebuilt only when something this paragraph actually draws changes, so the other few hundred
    // paragraphs are skipped on every cue change.
    val sentence = highlight.sentence?.takeIf { granularity.showsSentence && it.overlaps(span) }
    val word = highlight.word?.takeIf { granularity.showsWord && it.overlaps(span) }
    val annotated = remember(document.text, span, sentence, word, granularity, palette) {
        readerParagraphText(document, span, sentence, word, granularity, palette)
    }
    val currentOnSeekToOffset by rememberUpdatedState(onSeekToOffset)
    val currentOnChoose by rememberUpdatedState(onChoose)

    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    // Auto-scroll follows the spoken line, and the line only exists once this paragraph has been
    // measured. Reported from an effect rather than straight out of `onTextLayout`, because
    // becoming the active paragraph does not always re-measure it: with the highlight turned off
    // the drawn text is identical, so the layout that matters is the one already in hand.
    LaunchedEffect(isActiveParagraph, layout) {
        val measured = layout
        if (isActiveParagraph && measured != null) onActiveLayout(measured)
    }
    Text(
        text = annotated,
        style = style,
        onTextLayout = { layout = it },
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                onClick(label = "Select passage") {
                    currentOnChoose(ReaderPassage(span, TextRange(0, span.length)))
                    true
                }
                if (canSeek) {
                    customActions = listOf(
                        CustomAccessibilityAction("Seek to paragraph") {
                            currentOnSeekToOffset(span.start)
                            true
                        },
                    )
                }
            }
            .pointerInput(span, canSeek) {
                detectTapGestures(
                    onLongPress = { position ->
                        val measured = layout ?: return@detectTapGestures
                        if (span.length <= 0) return@detectTapGestures
                        val offset = measured.getOffsetForPosition(position).coerceIn(0, span.length - 1)
                        currentOnChoose(ReaderPassage(span, measured.getWordBoundary(offset)))
                    },
                    onTap = { position ->
                        val local = layout?.getOffsetForPosition(position) ?: return@detectTapGestures
                        if (canSeek) currentOnSeekToOffset(span.start + local)
                    },
                )
            },
    )
}

internal fun readerParagraphText(
    document: ReadAlongDocument,
    span: TextSpan,
    sentence: TextSpan?,
    word: TextSpan?,
    granularity: HighlightGranularity,
    palette: ReaderPalette,
): AnnotatedString = buildAnnotatedString {
    append(document.textIn(span))
    if (granularity.showsSentence) {
        sentence?.let { addStyle(SpanStyle(background = palette.band), span, it) }
    }
    if (granularity.showsWord) {
        word?.let { addStyle(readerWordStyle(granularity, palette), span, it) }
    }
}

/** Apply [style] to the part of [highlight] that falls inside [paragraph], in paragraph coordinates. */
private fun AnnotatedString.Builder.addStyle(
    style: SpanStyle,
    paragraph: TextSpan,
    highlight: TextSpan,
) {
    val start = (highlight.start - paragraph.start).coerceIn(0, paragraph.length)
    val end = (highlight.end - paragraph.start).coerceIn(0, paragraph.length)
    if (end > start) addStyle(style, start, end)
}

private fun TextSpan.overlaps(other: TextSpan): Boolean = start < other.end && other.start < end

internal fun readerWordStyle(
    granularity: HighlightGranularity,
    palette: ReaderPalette,
): SpanStyle = SpanStyle(
    background = if (granularity == HighlightGranularity.WordOnly) palette.band else Color.Unspecified,
    color = palette.accent,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderSettingsSheet(
    prefs: ReaderPrefs,
    onDismiss: () -> Unit,
    /** Whether this server can hold reader settings on the account — see [PreferenceScope]. */
    syncsWithAccount: Boolean,
    onFontScale: (Float) -> Unit,
    onLineHeight: (Float) -> Unit,
    onTheme: (ReaderTheme) -> Unit,
    onHighlight: (HighlightGranularity) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AarisColor.BgRaise,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            MetaHeading(text = "Text size", color = AarisColor.Accent)
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ReaderFontScales.forEach { scale ->
                    val selected = kotlin.math.abs(scale - prefs.fontScale) < 0.001f
                    ReaderOptionChip(
                        label = formatReaderFontScale(scale),
                        selected = selected,
                        onClick = { onFontScale(scale) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            MetaHeading(text = "Line spacing", color = AarisColor.Accent)
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ReaderLineHeights.forEach { height ->
                    ReaderOptionChip(
                        label = formatReaderLineHeight(height),
                        selected = kotlin.math.abs(height - prefs.lineHeight) < 0.001f,
                        onClick = { onLineHeight(height) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            MetaHeading(text = "Page", color = AarisColor.Accent)
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ReaderTheme.entries.forEach { theme ->
                    ReaderOptionChip(
                        label = theme.label,
                        selected = theme == prefs.theme,
                        onClick = { onTheme(theme) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            MetaHeading(text = "Highlight", color = AarisColor.Accent)
            MetaText(
                text = "This changes which words are marked. Pause following on the page to keep your place.",
                color = AarisColor.Muted,
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                HighlightGranularity.entries.forEach { granularity ->
                    ReaderOptionChip(
                        label = granularity.label,
                        selected = granularity == prefs.highlight,
                        onClick = { onHighlight(granularity) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            // These have followed the account since #62; the footer went on claiming otherwise for
            // two releases (#103). It is capability-aware because both answers are real: an older
            // server genuinely cannot hold them, and saying so is not the same as denying the sync.
            MetaText(
                text = PreferenceScope.reader(syncsWithAccount),
                color = AarisColor.Muted,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
internal fun ReaderOptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    // The chip stays the size it looks; the box around it is what the finger has to find (#104).
    // Width matters as much as height here and is the half that is easy to miss: these chips are as
    // wide as their label, and the shortest are "OFF" and "80%".
    //
    // `selectable` rather than `clickable` because these are a one-of-N group: the selected chip is
    // marked by colour alone, so without the role and the selected flag a screen reader reads four
    // labels and never says which page theme is in force.
    Box(
        modifier = Modifier
            .sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) AarisColor.Accent else AarisColor.Muted,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier
                .background(if (selected) AarisColor.Accent.copy(alpha = 0.1f) else AarisColor.BgRaise, MaterialTheme.shapes.medium)
                .border(1.dp, if (selected) AarisColor.Accent else AarisColor.ControlOutline, MaterialTheme.shapes.medium)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun LoadingPane(padding: PaddingValues) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = AarisColor.Accent)
    }
}

@Composable
private fun ErrorPane(
    padding: PaddingValues,
    message: String,
    onRetry: () -> Unit,
    details: String? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
            Text("Retry")
        }
        ErrorDetails(details = details ?: lastErrorDetailsFor(message), horizontalAlignment = Alignment.CenterHorizontally)
    }
}

@Composable
internal fun PlaybackSkipsSetting(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    val skipAdsLabel = "Skip adverts and disclaimers"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = enabled,
                role = Role.Switch,
                onValueChange = onEnabledChange,
            )
            .semantics { contentDescription = skipAdsLabel }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(skipAdsLabel, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(2.dp))
            MetaText(
                text = "Skip marked sections. If you move into one while paused, " +
                    "it skips when you press play. " + PreferenceScope.account(true),
                color = AarisColor.Dim,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = enabled,
            onCheckedChange = null,
        )
    }
}

@Composable
internal fun SettingsItem(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MetaText(text = label)
        Text(
            text = value.ifBlank { "-" },
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

/**
 * What TalkBack says for the scrubber (#351). Without it the slider was read as a bare "37
 * percent", and a swipe moved it by Compose's default 5% — two minutes of a forty-minute chapter.
 *
 * The named actions and directional changes both call the transport controls. Android derives
 * the increment from the range, so convert that increment to an actual skip when necessary.
 * Applied outside the slider's own semantics so these values are the ones that win.
 */
internal fun Modifier.seekSliderSemantics(
    positionMs: Long,
    durationMs: Long,
    skipIntervalMs: Long,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
    onSeek: (Long) -> Unit,
    bufferedPercentage: Int = 0,
): Modifier = semantics {
    contentDescription = "Position"
    if (durationMs <= 0L) return@semantics
    val position = positionMs.coerceIn(0L, durationMs)
    stateDescription = "${spokenDuration(position)} of ${spokenDuration(durationMs)}" +
        if (bufferedPercentage > 0) ", ${bufferedPercentage.coerceAtMost(100)} percent buffered" else ""
    val steps = if (skipIntervalMs > 0L) (durationMs / skipIntervalMs - 1L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt() else 0
    progressBarRangeInfo = ProgressBarRangeInfo(
        current = position.toFloat(),
        range = 0f..durationMs.toFloat(),
        steps = steps,
    )
    // Android adjusts by an equal fraction of the full range. That fraction cannot express
    // an exact skip on a 59- or 89-second recording. Route those gestures through the same
    // clamped controls as the buttons. The slider's pointer drag stays continuous.
    if (skipIntervalMs > 0) setProgress { requested ->
        val current = position.toFloat()
        val limit = durationMs.toFloat()
        val target = requested.coerceIn(0f, limit)
        val increment = if (steps == 0) limit / 20f else limit / (steps + 1f)
        // Accept an endpoint Android has already clamped. A distinct absolute seek, e.g.
        // an accessibility service explicitly setting 75%, should still reach that point.
        when {
            !requested.isFinite() || target == current -> false
            kotlin.math.abs(target - (current + increment).coerceAtMost(limit)) < 1f -> {
                onSkipForward()
                true
            }
            kotlin.math.abs(target - (current - increment).coerceAtLeast(0f)) < 1f -> {
                onSkipBack()
                true
            }
            else -> {
                onSeek(target.toLong().coerceIn(0, durationMs))
                true
            }
        }
    }
    val interval = formatSkipInterval(skipIntervalMs)
    customActions = listOf(
        CustomAccessibilityAction("Back $interval") { onSkipBack(); true },
        CustomAccessibilityAction("Forward $interval") { onSkipForward(); true },
    )
}

/** "12 minutes 3 seconds" — a duration as a screen reader should say it, not as "12:03". */
internal fun spokenDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    fun part(value: Long, unit: String) = "$value $unit" + if (value == 1L) "" else "s"
    return listOfNotNull(
        part(hours, "hour").takeIf { hours > 0 },
        part(minutes, "minute").takeIf { minutes > 0 },
        part(seconds, "second").takeIf { seconds > 0 || totalSeconds == 0L },
    ).joinToString(" ")
}

internal fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

/** "30m", or "Ask" for the server's 0, which means "no default — pick one each time". */
private fun formatSleepTimerDefault(minutes: Int): String =
    if (minutes <= 0) "Ask" else "${minutes}m"

/** "1.5 times" — a speed as a screen reader should say it, not as "1.5 multiplication sign". */
internal fun spokenSpeed(speed: Float): String = "${formatSpeed(speed).removeSuffix("×")} times"

/** "28 minutes left", plus the wall-clock answer when [speed] is not 1x. */
internal fun spokenTimeLeft(remainingMs: Long, speed: Float, atSpeedMs: Long): String =
    "${spokenDuration(remainingMs)} left" +
        if (speed != 1f) ", ${spokenDuration(atSpeedMs)} at ${spokenSpeed(speed)} speed" else ""

internal fun formatSpeed(speed: Float): String {
    val text = String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
    return "${text}×"
}

private fun relativeAgo(deltaMs: Long): String {
    val minutes = (deltaMs / 60_000L).toInt().coerceAtLeast(0)
    return when {
        minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m ago"
        minutes >= 1 -> "${minutes}m ago"
        else -> "just now"
    }
}

private fun formatClockTime(context: android.content.Context, epochMillis: Long): String =
    android.text.format.DateFormat.getTimeFormat(context).format(Date(epochMillis))

/**
 * Parses a 24-hour clock time typed from a health app's sleep log.
 *
 * The field deliberately keeps the numeric keyboard: every Android number pad can enter `2349`,
 * while many provide no colon at all. The colon form remains valid for pasted values and hardware
 * keyboards so this change does not reject input the sheet accepted before.
 */
internal fun parseClockTime(input: String): Pair<Int, Int>? {
    val value = input.trim()
    val compact = Regex("""^(\d{2})(\d{2})$""").matchEntire(value)
    val separated = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(value)
    val hour = (compact?.groupValues?.get(1) ?: separated?.groupValues?.get(1))
        ?.toIntOrNull() ?: return null
    val minute = (compact?.groupValues?.get(2) ?: separated?.groupValues?.get(2))
        ?.toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour to minute
}

/**
 * Resolves a typed clock time to the most recent wall-clock instant it could refer to: today at
 * that time, or yesterday if today-at-that-time hasn't happened yet (the usual case — you check
 * your health app's sleep time after waking, so e.g. "23:49" means last night).
 */
private fun resolveSleepTimestamp(hour: Int, minute: Int, now: Long): Long {
    val zone = ZoneId.systemDefault()
    val nowInstant = Instant.ofEpochMilli(now)
    val candidate = nowInstant.atZone(zone).toLocalDate().atTime(hour, minute).atZone(zone)
    val resolved = if (!candidate.toInstant().isBefore(nowInstant)) candidate.minusDays(1) else candidate
    return resolved.toInstant().toEpochMilli()
}
