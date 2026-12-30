package dk.perspektiva.ttsroad

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dk.perspektiva.ttsroad.widget.NowPlayingWidget
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import dk.perspektiva.ttsroad.core.ServerUrls
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.addFictionVoiceLabel
import dk.perspektiva.ttsroad.data.AudiobookExportRow
import dk.perspektiva.ttsroad.data.AudiobookExportsResponse
import dk.perspektiva.ttsroad.data.ChapterFilter
import dk.perspektiva.ttsroad.data.ChapterStatus
import dk.perspektiva.ttsroad.data.Bookmark
import dk.perspektiva.ttsroad.data.CapabilityCatalog
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.DefaultMaxEpubBytes
import dk.perspektiva.ttsroad.data.DeviceSession
import dk.perspektiva.ttsroad.data.EpubPickerMimeTypes
import dk.perspektiva.ttsroad.data.EbookExportResult
import dk.perspektiva.ttsroad.data.FictionAddResult
import dk.perspektiva.ttsroad.data.FictionEditResult
import dk.perspektiva.ttsroad.data.FictionMetadataDraft
import dk.perspektiva.ttsroad.data.FictionNotificationSettings
import dk.perspektiva.ttsroad.data.defersRenarration
import dk.perspektiva.ttsroad.data.chapterDeleteWarning
import dk.perspektiva.ttsroad.player.parseServerInstant
import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.EndingChoice
import dk.perspektiva.ttsroad.data.HuntFeedback
import dk.perspektiva.ttsroad.data.HuntMemory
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
import dk.perspektiva.ttsroad.data.shortVoiceName
import dk.perspektiva.ttsroad.data.parseSyncLimit
import dk.perspektiva.ttsroad.data.probeableBaseUrl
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
import dk.perspektiva.ttsroad.data.browseEmptyMessage
import dk.perspektiva.ttsroad.data.browseScopeCount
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
import dk.perspektiva.ttsroad.data.formatFictionTags
import dk.perspektiva.ttsroad.data.readPickedEpub
import dk.perspektiva.ttsroad.data.megabyteLabel
import dk.perspektiva.ttsroad.data.formatExpiresIn
import dk.perspektiva.ttsroad.data.formatServerTimestamp
import dk.perspektiva.ttsroad.data.FeedsResponse
import dk.perspektiva.ttsroad.data.LibraryFeed
import dk.perspektiva.ttsroad.data.LibraryProgress
import dk.perspektiva.ttsroad.data.LibraryScopeAll
import dk.perspektiva.ttsroad.data.LoginResult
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
import dk.perspektiva.ttsroad.data.ServerCapabilities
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
import dk.perspektiva.ttsroad.data.SleepAutoArmOptions
import dk.perspektiva.ttsroad.data.speedOptions
import dk.perspektiva.ttsroad.data.canStepSpeed
import dk.perspektiva.ttsroad.data.stepSpeed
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
import dk.perspektiva.ttsroad.download.ChapterDownload
import dk.perspektiva.ttsroad.download.ChapterDownloadState
import dk.perspektiva.ttsroad.download.OfflineListening
import dk.perspektiva.ttsroad.download.FictionDownloadSummary
import dk.perspektiva.ttsroad.download.fictionDownloadSummary
import dk.perspektiva.ttsroad.download.formatStorageSize
import dk.perspektiva.ttsroad.download.chapterIn
import dk.perspektiva.ttsroad.download.offlineListening
import dk.perspektiva.ttsroad.download.offlineStartIn
import dk.perspektiva.ttsroad.download.streamingCacheChoiceLabel
import dk.perspektiva.ttsroad.media.PronunciationReportOutcome
import dk.perspektiva.ttsroad.media.pronunciationReportOutcomeFor
import dk.perspektiva.ttsroad.media.pronunciationWordAt
import dk.perspektiva.ttsroad.media.resumeChapterIn
import dk.perspektiva.ttsroad.media.TtsRoadMediaIds
import dk.perspektiva.ttsroad.nav.SettingsCategory
import dk.perspektiva.ttsroad.nav.AppScreen
import dk.perspektiva.ttsroad.nav.AppRoot
import dk.perspektiva.ttsroad.nav.activeRoot
import dk.perspektiva.ttsroad.nav.navigateTo
import dk.perspektiva.ttsroad.nav.popScreen
import dk.perspektiva.ttsroad.nav.readerFollowTarget
import dk.perspektiva.ttsroad.nav.replaceTop
import dk.perspektiva.ttsroad.nav.rememberNavigationStack
import dk.perspektiva.ttsroad.nav.rootBackStack
import dk.perspektiva.ttsroad.nav.saveKey
import dk.perspektiva.ttsroad.nav.switchToRoot
import dk.perspektiva.ttsroad.nav.withFiction
import dk.perspektiva.ttsroad.player.FictionListeningSummary
import dk.perspektiva.ttsroad.player.fictionListeningSummary
import dk.perspektiva.ttsroad.player.jumpBackAndOffer
import dk.perspektiva.ttsroad.player.jumpBackOptions
import dk.perspektiva.ttsroad.player.excerptAt
import dk.perspektiva.ttsroad.player.formatListeningSpan
import dk.perspektiva.ttsroad.player.HistorySnapshot
import dk.perspektiva.ttsroad.player.jumpBackTo
import dk.perspektiva.ttsroad.player.breadcrumbSnapshot
import dk.perspektiva.ttsroad.player.mergeBreadcrumbs
import dk.perspektiva.ttsroad.player.SleepTimeMatch
import dk.perspektiva.ttsroad.player.matchSleepTime
import dk.perspektiva.ttsroad.player.listeningSpanAtSpeed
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
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.SectionHeader
import dk.perspektiva.ttsroad.ui.labelCase
import dk.perspektiva.ttsroad.ui.ReaderPalette
import dk.perspektiva.ttsroad.ui.readerPalette
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import dk.perspektiva.ttsroad.ui.ThinProgress
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import dk.perspektiva.ttsroad.core.LastError
import dk.perspektiva.ttsroad.core.diagnosticsReport
import dk.perspektiva.ttsroad.ui.copyToClipboard
import dk.perspektiva.ttsroad.update.installedSignerDigests
import dk.perspektiva.ttsroad.update.ReleaseInfo
import dk.perspektiva.ttsroad.update.UpdatePreferences
import dk.perspektiva.ttsroad.update.UpdateState
import dk.perspektiva.ttsroad.update.shouldAnnounceUpdate
import kotlinx.coroutines.CancellationException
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
        sessionFlow = tokenStore.session,
        onSignedIn = {
            // Ask what this server supports before the library renders, so optional affordances are
            // gated by the time there is anything to gate. Never throws; an older or unreachable
            // server resolves to the baseline and the ordinary flow continues.
            repository.refreshCurrentCapabilities()
            discoveryFinished = true
            // Strictly after discovery: the preferences client is gated on the capability, so
            // pulling first would always see it false and skip. Adopts only what the account holds
            // and this phone does not, and answers null rather than throwing on an older server.
            accountPreferenceSync.pull()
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
        play = { route, owner ->
            playNotificationChapter(
                route = route,
                session = owner,
                load = { repository.chapters(it, playableOnly = true) },
                stillAllowed = {
                    val current = tokenStore.current()
                    current.isSameSession(owner) &&
                        canUseChapterNotifications(repository.currentCapabilities.value, current, repository.currentCapabilitiesResolved.value)
                },
                playQueue = { response, chapterId ->
                    playbackController.playQueue(response.chapters, chapterId, response.fiction, expectedSession = owner)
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
    LaunchedEffect(
        sharedLink,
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

            SharedLinkAction.WaitForServer, SharedLinkAction.NotALink -> Unit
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
            session == null -> Unit
            !session.isLoggedIn -> LoginScreen(repository = repository, session = session)
            else -> MainScaffold(
                session = session,
                screen = backStack.last(),
                selectedRoot = backStack.activeRoot,
                canGoBack = backStack.size > 1,
                onScreenChange = { backStack = backStack.navigateTo(it) },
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

/**
 * Why the login form is in front of the user: a failed attempt, or the server's word on why the
 * session ended. A polite live region (#352): a blind user who pressed SIGN IN otherwise heard
 * nothing at all, and the form simply seemed to hang.
 */
@Composable
internal fun LoginNotice(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun LoginScreen(repository: TtsRoadRepository, session: SessionState) {
    val scope = rememberCoroutineScope()
    // Empty rather than pre-filled with "https://": a pasted address used to land after the
    // pre-filled scheme as https://https://… (#361). normalizeBaseUrl assumes https:// anyway.
    var serverUrl by remember { mutableStateOf(session.serverUrl) }
    // The last account used on this phone, or nothing: a pre-filled "admin" left people who were
    // only given a password unsure whether to change it (#362).
    var username by remember { mutableStateOf(session.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var deviceName by remember { mutableStateOf("${Build.MANUFACTURER} ${Build.MODEL}".trim()) }
    var showAdvanced by remember { mutableStateOf(false) }
    var totpCode by remember { mutableStateOf("") }
    var twoFactorRequired by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var errorDetails by remember { mutableStateOf<String?>(null) }
    var showPassword by remember { mutableStateOf(false) }
    val sessionEnd by repository.sessionEnd.collectAsStateWithLifecycle()
    // A failed attempt has more to say than "your old token went stale", so it wins. Otherwise the
    // server's own wording explains which of expiry, revocation or a reset put the user here.
    val notice = error ?: sessionEnd?.message
    var probed by remember { mutableStateOf<ServerCapabilities?>(null) }
    var unreachable by remember { mutableStateOf(false) }

    // Capability discovery is public, so the URL can be checked before any credentials are typed.
    // Only once the host could be a real one (#361), and debounced, because "https://n" is usually
    // on its way to "https://nas" and a finished-looking "home.ex" to "home.example.dk" (#513).
    // No answer at all is said quietly once typing pauses; it never blocks Sign in, since the
    // server may simply not be up yet. A 404 is an older server and stays silent.
    val probeUrl = remember(serverUrl) { probeableBaseUrl(serverUrl) }
    LaunchedEffect(probeUrl) {
        probed = null
        unreachable = false
        val url = probeUrl ?: return@LaunchedEffect
        delay(800)
        val found = repository.resolvedCapabilitiesFor(url)
        probed = found?.takeIf { it.serverVersion != null }
        unreachable = found == null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        MetaText(text = "// Sign in", color = AarisColor.Accent)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "TTSROAD",
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.displaySmall,
        )
        Spacer(modifier = Modifier.height(6.dp))
        MetaText(text = "Connect to your private server")
        Spacer(modifier = Modifier.height(28.dp))
        OutlinedTextField(
            value = serverUrl,
            onValueChange = { serverUrl = it },
            label = { Text(labelCase("Server address")) },
            placeholder = { Text("https://ttsroad.example.com") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
            supportingText = probed?.let { found ->
                { MetaText(text = "${found.serverName} ${found.serverVersion}", color = AarisColor.Accent) }
            } ?: if (unreachable) {
                { MetaText(text = "Can't reach this address yet") }
            } else {
                null
            },
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text(labelCase("Username")) },
            placeholder = { Text("The username you were given") },
            singleLine = true,
            isError = error != null,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(labelCase("Password")) },
            singleLine = true,
            isError = error != null,
            modifier = Modifier.fillMaxWidth().then(
                error?.let { message -> Modifier.semantics { error(message) } } ?: Modifier,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(
                    onClick = { showPassword = !showPassword },
                    modifier = Modifier.semantics {
                        contentDescription = if (showPassword) "Hide password" else "Show password"
                    },
                ) { Text(labelCase(if (showPassword) "Hide" else "Show")) }
            },
        )
        // The device name only labels this sign-in under Device sessions, and the default is fine;
        // shown up front it read like one more thing that had to be filled in (#362).
        TextButton(
            onClick = { showAdvanced = !showAdvanced },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            MetaText(
                text = if (showAdvanced) "Hide advanced" else "Advanced",
                color = AarisColor.Accent,
            )
        }
        if (showAdvanced) {
            OutlinedTextField(
                value = deviceName,
                onValueChange = { deviceName = it },
                label = { Text(labelCase("Phone name (optional)")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { MetaText(text = "How this phone is listed under Device sessions") },
            )
        }
        if (twoFactorRequired) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = totpCode,
                onValueChange = { totpCode = it },
                label = { Text(labelCase("Sign-in code")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = {
                    MetaText(text = "The code from your authenticator app, or a recovery code")
                },
            )
        }
        notice?.let {
            Spacer(modifier = Modifier.height(12.dp))
            LoginNotice(text = it)
            if (error != null) ErrorDetails(details = errorDetails)
        }
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = {
                scope.launch {
                    isBusy = true
                    error = null
                    errorDetails = null
                    val result = repository.login(
                        baseUrl = serverUrl,
                        username = username,
                        password = password,
                        deviceName = deviceName,
                        totpCode = if (twoFactorRequired) totpCode else null,
                    )
                    when (result) {
                        LoginResult.Success -> Unit // session change navigates away
                        LoginResult.TotpRequired -> {
                            error = if (twoFactorRequired && totpCode.isNotBlank()) {
                                "Invalid authentication code"
                            } else {
                                null
                            }
                            twoFactorRequired = true
                        }

                        is LoginResult.Failure -> {
                            error = result.message
                            errorDetails = result.details
                        }
                    }
                    isBusy = false
                }
            },
            enabled = !isBusy && serverUrl.isNotBlank() && username.isNotBlank() &&
                password.isNotBlank() && (!twoFactorRequired || totpCode.isNotBlank()),
            shape = RectangleShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                labelCase(
                    when {
                        isBusy && twoFactorRequired -> "Checking code"
                        isBusy -> "Signing in"
                        twoFactorRequired -> "Check code"
                        else -> "Sign in"
                    },
                ),
            )
        }
    }
}

/** Stable chrome: BACK when nested, then the title; primary destinations live below the content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppTopBar(title: String, canGoBack: Boolean, onBack: () -> Unit) {
    Column {
        TopAppBar(
            title = {
                Text(
                    text = labelCase(title),
                    modifier = Modifier.semantics { heading() },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            navigationIcon = {
                if (canGoBack) {
                    TextButton(onClick = onBack) { Text(labelCase("Back")) }
                }
            },
            actions = {},
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = AarisColor.Bg,
                titleContentColor = AarisColor.Ink,
                navigationIconContentColor = AarisColor.Accent,
                actionIconContentColor = AarisColor.Muted,
            ),
        )
        HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
    }
}

/**
 * AARIS-shaped bottom navigation: four equal, square-edged, 56 dp tab targets.
 *
 * [badges] puts a count beside a tab's label — today only Listening, for new chapters that can be
 * played (#346). Zero draws nothing.
 */
@Composable
internal fun PrimaryNavigationBar(
    selected: AppRoot,
    onSelect: (AppRoot) -> Unit,
    badges: Map<AppRoot, Int> = emptyMap(),
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AarisColor.BgRaise)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
        ) {
            AppRoot.entries.forEach { root ->
                val isSelected = root == selected
                // The label is centred with padding rather than between two weighted spacers,
                // and that is the whole bug fix. A Column with a weighted child expands to its
                // *maximum* height constraint, and Scaffold measures `bottomBar` with the entire
                // screen available — so this bar rendered 360 dp tall on a 360 dp screen, and the
                // body's bottom inset became the height of the window. Every destination was laid
                // out off-screen, which reads as "the tabs do nothing".
                //
                // Padding keeps the 56 dp target, keeps the accent rule pinned to the top edge,
                // and still grows at a large display size instead of clipping the label.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            onClick = { onSelect(root) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(if (isSelected) AarisColor.Accent else Color.Transparent),
                    )
                    val badge = badges[root] ?: 0
                    // A FlowRow, so the badge drops under the label when the two do not fit side
                    // by side. In a Row the shrink-to-fit label took the whole tab at 200 % font
                    // and squeezed the badge to nothing; sharing the width instead would have
                    // needed the label smaller than anyone can read.
                    FlowRow(
                        modifier = Modifier.padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        NavigationTabLabel(
                            text = labelCase(root.sentenceLabel),
                            color = if (isSelected) AarisColor.Accent else AarisColor.Muted,
                        )
                        if (badge > 0) NavigationCountBadge(badge)
                    }
                }
            }
        }
    }
}

/**
 * A tab label that shrinks to fit its quarter of the bar instead of being cut off (#354).
 *
 * At 200 % font "LISTENING" is far wider than a quarter of a 320 dp phone, and one word cannot
 * wrap without splitting it mid-letter. It is drawn at the theme's size, scaled with the user's
 * font setting, until that no longer fits, and then steps down until it does. At ordinary font
 * sizes it never shrinks.
 */
@Composable
private fun NavigationTabLabel(text: String, color: Color) {
    val style = MaterialTheme.typography.labelMedium
    BasicText(
        text = text,
        style = style.copy(color = color),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(
            minFontSize = NavigationTabLabelMinSize,
            maxFontSize = style.fontSize,
            stepSize = 0.5.sp,
        ),
    )
}

private val NavigationTabLabelMinSize = 6.sp

/**
 * A square accent count, the AARIS stand-in for a Material badge. Capped at 99+ so it never
 * pushes a tab label out of a narrow phone's quarter of the bar.
 *
 * The spoken form says what is counted; the digits alone would read as part of the tab's name.
 */
@Composable
private fun NavigationCountBadge(count: Int) {
    val spoken = if (count == 1) "1 new chapter ready" else "$count new chapters ready"
    Text(
        // "new" is spelled out so the bare number is not mistaken for part of the tab name.
        text = (if (count > 99) "99+" else count.toString()) + " new",
        modifier = Modifier
            .testTag("nav-badge")
            .semantics { contentDescription = spoken }
            .background(AarisColor.Accent)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelSmall,
        color = AarisColor.Bg,
        maxLines = 1,
    )
}

/** The mini player belongs above navigation, so the two never compete for the system-bar inset. */
@Composable
internal fun AppBottomBar(
    selected: AppRoot,
    onSelect: (AppRoot) -> Unit,
    miniPlayer: (@Composable () -> Unit)? = null,
    badges: Map<AppRoot, Int> = emptyMap(),
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        miniPlayer?.invoke()
        PrimaryNavigationBar(selected = selected, onSelect = onSelect, badges = badges)
    }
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
    discoveryFinished: Boolean = true,
) {
    val context = LocalContext.current
    // Chapters playback went on to finish after the moment just jumped back to, by fiction (#342).
    // Held here rather than by the player so it outlives a trip away from the player and back:
    // the jump-back sheet raises it and the player answers it whenever it is next on screen
    // (#484). Sign-out leaves the scaffold, so no other account inherits it.
    var playedAfterJump by remember { mutableStateOf<Map<Int, Set<Int>>>(emptyMap()) }
    // Saved UI state (scroll offsets, search text) is kept per stack entry, so returning to a
    // screen lands where it was left. Dropping an entry drops its state with it.
    // The launcher keys and editor drafts belong to this login. Keep the current scaffold
    // through a password rotation, but reject another login's saved registry after recreation.
    val owner = remember(session.username, session.serverInstanceId) { notificationSessionKey(session) }
    val stateHolder = androidx.compose.runtime.key(owner) { rememberSaveableStateHolder() }
    val popBackStack = {
        stateHolder.removeState(screen.saveKey)
        onBack()
    }
    // Same bookkeeping as popping: the entry being replaced is gone for good, so its saved state
    // goes with it. An overnight listen re-targets the reader once a chapter, and without this
    // every chapter it passed through would keep a scroll offset nothing can ever restore.
    val replaceScreen = { next: AppScreen ->
        stateHolder.removeState(screen.saveKey)
        onReplaceScreen(next)
    }
    var editorDirty by remember(screen.saveKey) { mutableStateOf(false) }
    var editorIsBusy by remember(screen.saveKey) { mutableStateOf(false) }
    var editorBackRequest by remember(screen.saveKey) { mutableStateOf(0) }
    val requestBack: () -> Unit = {
        if (screen is AppScreen.FictionEdit) {
            if (!editorIsBusy) {
                if (editorDirty) editorBackRequest++ else popBackStack()
            }
        } else {
            popBackStack()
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
        is AppScreen.Fiction -> screen.fiction.title
        is AppScreen.FictionEdit -> "Edit details"
        AppScreen.Library -> session.serverName
        AppScreen.Fictions -> "All books"
        AppScreen.Listening -> "Listening"
        AppScreen.Player -> "Now playing"
        is AppScreen.Reader -> screen.title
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

    // The short offline queue ends before the missing chapter. Open the full book
    // so the listener can fill the gap or explicitly pick a later saved chapter.
    val gapBookId = playerState.fictionId?.takeIf { playerState.offlineGapChapterId != null }
    val openGapBook: (() -> Unit)? = gapBookId?.let { id ->
        { onScreenChange(AppScreen.Fiction(FictionSummary(id, playerState.fictionTitle.orEmpty()), reload = true)) }
    }

    Scaffold(
        containerColor = AarisColor.Bg,
        topBar = {
            AppTopBar(title = title, canGoBack = canGoBack, onBack = requestBack)
        },
        bottomBar = {
            AppBottomBar(
                selected = selectedRoot,
                onSelect = onRootChange,
                // Ready only: a converting chapter is a promise, not something to go and hear. The
                // server's count, over every open notice — the rows are one capped page.
                badges = mapOf(AppRoot.Listening to newChapters.ready),
                miniPlayer = if (playerState.hasMedia && screen != AppScreen.Player) {
                    {
                        MiniPlayerBar(
                            state = playerState,
                            playbackController = playbackController,
                            skipIntervalMs = skipIntervalMs,
                            onExpand = { onScreenChange(AppScreen.Player) },
                            onOpenGapBook = openGapBook?.takeUnless { screen is AppScreen.Fiction && screen.fiction.id == gapBookId },
                        )
                    }
                } else {
                    null
                },
            )
        },
    ) { padding ->
        val restoreId = when (screen) {
            is AppScreen.Fiction -> screen.fiction.id.takeIf { screen.reload }
            is AppScreen.FictionEdit -> screen.fiction.id.takeIf { screen.reload }
            else -> null
        }
        if (restoreId != null) {
            RestoreBook(padding, restoreId, discoveryFinished, onFictionRestored)
            return@Scaffold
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
                )

                is AppScreen.Fiction -> FictionScreen(
                    padding = padding,
                    fiction = screen.fiction,
                    session = session,
                    onNotificationSettingsSaved = { newChapters.refreshRequest++ },
                    repository = repository,
                    playbackController = playbackController,
                    isAdmin = session.isAdmin,
                    onOpenPlayer = { onScreenChange(AppScreen.Player) },
                    onOpenReader = { onScreenChange(it) },
                    onEditDetails = { onScreenChange(AppScreen.FictionEdit(screen.fiction)) },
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
                    externalBackRequest = editorBackRequest,
                    onDirtyChange = { editorDirty = it },
                    onBusyChange = { editorIsBusy = it },
                )

                AppScreen.Player -> PlayerScreen(
                    padding = padding,
                    playerState = playerState,
                    playbackController = playbackController,
                    skipIntervalMs = skipIntervalMs,
                    onOpenReader = { onScreenChange(it) },
                    onOpenQueue = { onScreenChange(AppScreen.Queue) },
                    playedAfterJump = playedAfterJump,
                    onOpenGapBook = openGapBook,
                    onUnmarkOffer = { playedAfterJump = it },
                )

                is AppScreen.Reader -> ReaderScreen(
                    padding = padding,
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
                )

                AppScreen.Devices -> DevicesScreen(
                    padding = padding,
                    session = session,
                    repository = repository,
                )

                AppScreen.Bookmarks -> BookmarksScreen(
                    padding = padding,
                    repository = repository,
                    onOpenReader = { onScreenChange(it) },
                )

                AppScreen.PronunciationReports -> PronunciationReportsScreen(
                    padding = padding,
                    repository = repository,
                    onOpenReader = { onScreenChange(it) },
                )

                AppScreen.Queue -> QueueScreen(
                    padding = padding,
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
                    selectedKey = (screen as? AppScreen.NewChapterBook)?.groupKey,
                    onSelectBook = { onScreenChange(AppScreen.NewChapterBook(it)) },
                    onPlay = { entries ->
                        val played = playNotificationChapters(
                            fictionId = entries.first().fiction.id,
                            chapterIds = entries.mapTo(mutableSetOf()) { it.chapter.id },
                            session = session,
                            load = { repository.chapters(it, playableOnly = true) },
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
                        val resp = repository.chapters(entry.fiction.id, playableOnly = false)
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
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    // This list used to open with an "Audio stopped at 23:49 / RESUME THERE" card
                    // (#564). The same jump is in the player's jump-back sheet, which is where a
                    // listener who wants it goes looking; here it sat above the shelf every morning
                    // for people who never pressed it.
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                kicker = "01",
                                title = "Continue listening",
                                actionLabel = "Refresh",
                                onAction = cache::refreshLibrary,
                            )
                            if (library.continueListening.isEmpty()) {
                                EmptyCard("No active chapters", FindSomethingLabel, onBrowseFictions)
                            } else {
                                val hero = library.continueListening.first()
                                val heroFiction = fictionForChapter(hero)
                                ContinueHero(
                                    chapter = hero,
                                    fiction = heroFiction,
                                    onOpenFiction = { heroFiction?.let(onOpenFiction) },
                                    onResume = {
                                        scope.launch {
                                            playbackController.play(hero, heroFiction)
                                            onOpenPlayer()
                                        }
                                    },
                                )
                                HomeOfflineListening(hero, playbackController, LocalServerUrl.current)
                                if (library.continueListening.size > 1) {
                                    HorizontalChapterRail(
                                        chapters = library.continueListening.drop(1),
                                        fictionForChapter = fictionForChapter,
                                        keyPrefix = "continue",
                                        onOpenFiction = onOpenFiction,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            // The order, not "Browse all", is the action here. Browse is already a
                            // root in the navigation bar, so spending this slot on a second way to
                            // reach it buys nothing; ordering the shelf could not be done from this
                            // screen at all, which is the complaint (#243).
                            SectionHeader(
                                kicker = "02",
                                title = "Books",
                                actionLabel = settings.sort.label.takeIf { library.fictions.isNotEmpty() },
                                onAction = { sortSheetOpen = true }.takeIf { library.fictions.isNotEmpty() },
                            )
                            if (library.fictions.isEmpty()) {
                                EmptyCard("No books found", FindSomethingLabel, onBrowseFictions)
                            } else {
                                HorizontalFictionRail(
                                    fictions = sortedFictions,
                                    onOpenFiction = onOpenFiction,
                                    state = fictionRailState,
                                )
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(kicker = "03", title = "Recent")
                            if (library.recentChapters.isEmpty()) {
                                EmptyCard("No recent chapters")
                            } else {
                                HorizontalChapterRail(
                                    chapters = library.recentChapters,
                                    fictionForChapter = fictionForChapter,
                                    keyPrefix = "recent",
                                    onOpenFiction = onOpenFiction,
                                )
                            }
                        }
                    }
                    if (capabilities.libraryEndings) item(key = "endings") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(kicker = "04", title = "Stopped books")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BookEnding.entries.forEach { ending ->
                                    OutlinedButton(
                                        onClick = { stoppedShelf = ending },
                                        shape = RectangleShape,
                                        modifier = Modifier.heightIn(min = MinTouchTargetSize),
                                    ) { Text(labelCase(ending.title)) }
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
            if (isRefreshing) {
                ThinProgress(fraction = 1f, modifier = Modifier.fillMaxWidth(), height = 2.dp)
            }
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
    onNotificationSettingsSaved: () -> Unit,
    repository: TtsRoadRepository,
    playbackController: PlaybackController,
    isAdmin: Boolean = false,
    onOpenPlayer: () -> Unit,
    onOpenReader: (AppScreen.Reader) -> Unit,
    onEditDetails: () -> Unit = {},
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
            ?: libraryState.value?.followingIds?.contains(fiction.id)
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
    var huntMemory by remember(fiction.id) { mutableStateOf<HuntMemory?>(null) }
    var huntMemoryRefresh by remember(fiction.id) { mutableIntStateOf(0) }
    var showStopListening by remember(fiction.id) { mutableStateOf(false) }
    var isStopping by remember(fiction.id) { mutableStateOf(false) }
    var stopError by remember(fiction.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(fiction.id, canStopBooks, isFollowing, huntMemoryRefresh) {
        if (!canStopBooks || isFollowing) return@LaunchedEffect
        try {
            huntMemory = repository.huntMemory(fiction.id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Unknown is not "not stopped": leave the last answer on screen.
        }
    }
    val stopped = if (canStopBooks) stoppedEnding(huntMemory, isFollowing) else null
    var didAutoScroll by remember(fiction.id) { mutableStateOf(false) }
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
                    error = it.userMessage("That did not work")
                }
            isMaintaining = false
            // The server works in the background, so the reload shows the *accepted* state — a
            // chapter back in processing — rather than a finished conversion.
            cache.refreshChapters(fiction.id)
        }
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
                val response = repository.stopBook(fiction.id, choice)
                if (response == null) {
                    stopError = "This server cannot stop books."
                    return@launch
                }
                showStopListening = false
                when (stoppedPlayback(playerState.fictionId, fiction.id, response.removed)) {
                    StoppedPlayback.Pause -> playbackController.pause()
                    StoppedPlayback.Clear -> playbackController.stop()
                    StoppedPlayback.Untouched -> Unit
                }
                if (response.removed) {
                    // Gone for everyone: both lists held it, and neither can be patched in place to
                    // represent something that no longer exists.
                    cache.refreshLibrary()
                    cache.refreshBrowseAll()
                    onDeleted()
                    return@launch
                }
                // Shown at once, then replaced by the server's own record of it.
                huntMemory = HuntMemory(
                    feedback = HuntFeedback(
                        status = if (choice.ending == BookEnding.Dnf) BookEnding.Dnf.wire else huntMemory?.feedback?.status,
                        doNotRecommend = choice.ending == BookEnding.NeverAgain,
                        notes = HuntNotes(stopped = choice.request.note ?: huntMemory?.feedback?.notes?.stopped),
                    ),
                    updatedAt = java.time.Instant.now().toString(),
                )
                cache.applyFollowing(fiction.id, response.following)
                huntMemoryRefresh++
                // A stop for everyone changed the book itself: pull it so its pause shows.
                if (choice.request.stopForEveryone) cache.refreshChapters(fiction.id, quiet = true)
                maintenanceNote = endingDoneMessage(choice.ending, response)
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
                val response = repository.pickUpBook(fiction.id, resumeDownloads) ?: return@launch
                huntMemory = null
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

    /**
     * Mark [ids] played/unplayed in one request and patch the loaded rows in place — bulk marking a
     * few hundred chapters should not cost a reload of the whole list. The patch goes through the
     * shared cache, so the rows stay updated after navigating away and back.
     */
    fun mark(ids: List<Int>, played: Boolean) {
        if (ids.isEmpty()) return
        scope.launch {
            error = null
            runCatching { repository.markPlayed(ids, played) }
                .onSuccess {
                    cache.applyPlayed(fiction.id, ids, played)
                    // The playing item's extras still carry the old flag; this is what the service
                    // believes over them on its next progress tick (#325).
                    ServiceLocator.playedMarks.remember(ids, played)
                }
                .onFailure { error = it.userMessage("Could not update chapter") }
        }
    }

    val chapters = chapterState.value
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
            val startId = playerState.offlineStartIn(fiction.id)
            val offline = remember(chapters, downloadState, startId, staleChapters) {
                offlineListening(chapters, downloadState, startId, staleChapters)
            }
            fun playFromBook(chapter: ChapterSummary) {
                val id = chapter.resolvedChapterId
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

            // Land on the chapter that is playing when the fiction is opened, then leave the list
            // alone — re-scrolling on every chapter change would fight the user.
            LaunchedEffect(currentRow) {
                if (!didAutoScroll && currentRow >= 0) {
                    didAutoScroll = true
                    listState.scrollToItem(currentRow + 1)
                }
            }

            // Results start at the top. A chapter list is often scrolled hundreds of rows down, and
            // LazyColumn clamps rather than resets when the list shrinks under it — so without this
            // typing into the field lands at the *end* of the matches instead of the first one.
            LaunchedEffect(chapterQuery) {
                if (chapterQuery.isNotBlank()) listState.scrollToItem(0)
            }

            RefreshablePane(
                padding = padding,
                isRefreshing = chapterState.isRefreshing,
                error = chapterState.error,
                errorDetails = chapterState.errorDetails,
                onRefresh = {
                    cache.refreshChapters(fiction.id)
                    // HOME's and BROWSE's cards carry this book's progress too; leaving them for a
                    // separate pull there is what sent people out of the book to refresh (#562).
                    cache.refreshLibrary()
                    if (cache.browseAll.value.hasContent) cache.refreshBrowseAll()
                },
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    item {
                        FictionDetailHeader(
                            fiction = shownFiction,
                            chapters = chapters,
                            onPlay = ::playFromBook,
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
                                        runCatching { repository.setFollowing(fiction.id, wanted) }
                                            .onSuccess { result ->
                                                // Trust the server's answer, not the request: a
                                                // fiction deleted since the screen loaded comes
                                                // back as not followed rather than as an error.
                                                result?.let { cache.applyFollowing(fiction.id, it) }
                                            }
                                            .onFailure {
                                                error = it.userMessage("Could not update your library")
                                            }
                                        isFollowBusy = false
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
                                currentChapterId != null && currentChapterId == offline?.start?.resolvedChapterId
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
                        error?.let {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(text = it, color = MaterialTheme.colorScheme.error)
                            ErrorDetails(details = lastErrorDetailsFor(it))
                        }
                        // What the server accepted, in its own numbers. Every one of these actions
                        // runs in the background, so "accepted" is genuinely all there is to say —
                        // claiming it had finished would be a lie about a 400-chapter re-convert.
                        maintenanceNote?.let {
                            Spacer(modifier = Modifier.height(8.dp))
                            MetaText(text = it, color = AarisColor.Ok)
                        }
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
                                // Read-along is where a bookmark leads: the point of marking a line
                                // is going back to read it. Same gate the Settings list uses.
                                onOpen = if (capabilities.readAlong) {
                                    { bookmark ->
                                        onOpenReader(
                                            AppScreen.Reader(
                                                chapterId = bookmark.chapterId,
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
                        SectionHeader(kicker = "CH", title = "Chapters")
                        ChapterListControls(
                            filter = filter,
                            ascending = ascending,
                            showJumpToCurrent = currentOffScreen,
                            query = chapterQuery,
                            onQuery = { chapterQuery = it },
                            onFilter = { scope.launch { accountPreferenceSync.setChapterFilter(it) } },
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
                                    "// No chapters match this filter"
                                } else {
                                    "// No chapter matches \"$chapterQuery\""
                                },
                            )
                        }
                    }
                }
            }

            bulkTarget?.let { target ->
                ChapterBulkSheet(
                    chapter = target,
                    previousIds = remember(chapters, target) {
                        chapters.chapterIdsBefore(target.resolvedChapterId)
                    },
                    allIds = remember(chapters) { chapters.allChapterIds() },
                    onDismiss = { bulkTarget = null },
                    onMark = { ids ->
                        bulkTarget = null
                        mark(ids, played = true)
                    },
                    fromHereIds = remember(chapters, target) {
                        chapters.chapterIdsFrom(target.resolvedChapterId)
                    },
                    onMarkUnplayed = { ids ->
                        bulkTarget = null
                        mark(ids, played = false)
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
                                    repository.addToQueue(
                                        listOf(target.resolvedChapterId),
                                        playNext = playNext,
                                    )
                                }.onFailure {
                                    error = it.userMessage("Could not update the queue")
                                }
                            }
                        }
                    } else {
                        null
                    },
                    isBusy = isMaintaining,
                    // Open to any account, exactly as the server has it: repairing one chapter
                    // harms nobody, and the person staring at a failed row is usually the one who
                    // wants it fixed.
                    onRetry = if (capabilities.chapterMaintenance) {
                        {
                            bulkTarget = null
                            maintain(describe = { "Queued for conversion." }) {
                                repository.retryChapter(target.resolvedChapterId)
                            }
                        }
                    } else {
                        null
                    },
                    // Admin-gated, because a chapter is a shared object: excluding one changes
                    // what every account's podcast feed contains.
                    onSetExcluded = if (capabilities.chapterMaintenance && isAdmin) {
                        { excluded ->
                            bulkTarget = null
                            maintain(
                                describe = {
                                    if (excluded) "Excluded from every feed." else "Back on the feeds."
                                },
                            ) { repository.setChapterExcluded(target.resolvedChapterId, excluded) }
                        }
                    } else {
                        null
                    },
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

            rangeTarget?.let { target ->
                ChapterRangeDialog(
                    chapters = chapters,
                    initial = chapterNumberText(target.displayNumber).orEmpty(),
                    onDismiss = { rangeTarget = null },
                    onMark = { ids, played ->
                        rangeTarget = null
                        mark(ids, played)
                    },
                )
            }

            confirmDeleteChapter?.let { chapter ->
                ConfirmDialog(
                    title = labelCase("Delete this chapter?"),
                    // Specific rather than generic, for the same reason DELETE FICTION is: this is
                    // not scoped to one account, and there is no undo. What comes back afterwards
                    // depends on where the book's chapters come from (#573).
                    body = chapterDeleteWarning(chapter.resolvedTitle, shownFiction.sourceType),
                    confirmLabel = labelCase("Delete"),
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
                    fictionTitle = shownFiction.title,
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
                    fiction = fiction,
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
                            maintain(
                                describe = { response ->
                                    response.detail?.takeIf { it.isNotBlank() }
                                        ?: "Excluded ${response.excludedCount ?: 0} chapters."
                                },
                            ) { repository.applyChapterFilter(fiction.id) }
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
                    // The one action here that spends real time and outbound requests, so it is
                    // the one that asks first. Everything else in this sheet is cheap or reversible.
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
                            onEditDetails()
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
                        onNotificationSettingsSaved()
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
                    title = labelCase("Regenerate this feed link?"),
                    // Deliberately not the same warning as the account links: this token is shared
                    // by everyone subscribed to the fiction, so the blast radius is not just you.
                    body = "This book's feed URL is replaced. Every podcast app subscribed to it — " +
                        "on any account — stops receiving new chapters until it is given the new " +
                        "link. No audio or progress is lost.",
                    confirmLabel = labelCase("Regenerate"),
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
                    title = labelCase("Re-narrate every chapter?"),
                    // What this costs changed with server 1.6.0: finished chapters now keep
                    // playing until each is redone. The wording follows the server signed in to.
                    body = renarrateWarning(shownFiction.totalChapters, capabilities.defersRenarration),
                    confirmLabel = labelCase("Re-narrate"),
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
                ConfirmDialog(
                    title = "DELETE ${fiction.title.uppercase()}?",
                    // Deliberately specific rather than a generic "are you sure". Deleting a fiction
                    // is not scoped to this account: it destroys the audio and every listener's
                    // saved position, and there is no undo.
                    body = "This deletes the book, all ${fiction.totalChapters} chapters and " +
                        "their audio from the server, for everyone — including saved positions and " +
                        "bookmarks on other accounts. It cannot be undone.",
                    confirmLabel = labelCase("Delete"),
                    onDismiss = { confirmDelete = false },
                    onConfirm = {
                        confirmDelete = false
                        scope.launch {
                            isDeleting = true
                            error = null
                            runCatching { repository.deleteFiction(fiction.id) }
                                .onSuccess { deleted ->
                                    if (deleted == true) {
                                        // Both lists held it, and neither can be patched in place
                                        // to represent something that no longer exists.
                                        cache.refreshLibrary()
                                        cache.refreshBrowseAll()
                                        onDeleted()
                                    } else {
                                        error = "This server cannot delete books."
                                    }
                                }
                                .onFailure {
                                    error = it.userMessage("Could not delete this book")
                                }
                            isDeleting = false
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
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        label = { Text(labelCase("Find a chapter")) },
        placeholder = { Text("Title or number") },
        singleLine = true,
        shape = RectangleShape,
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Default.Close, contentDescription = "Clear the chapter filter")
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(modifier = Modifier.height(8.dp))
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
            shape = RectangleShape,
            modifier = Modifier.heightIn(min = MinTouchTargetSize),
        )
        FilterChip(
            selected = filter.unplayedOnly,
            onClick = { onFilter(filter.withUnplayedOnly(!filter.unplayedOnly)) },
            label = { Text(ChapterFilter.Unplayed.label) },
            shape = RectangleShape,
            modifier = Modifier.heightIn(min = MinTouchTargetSize),
        )
        FilterChip(
            selected = filter.readyOnly,
            onClick = { onFilter(filter.withReadyOnly(!filter.readyOnly)) },
            label = { Text(ChapterFilter.Ready.label) },
            shape = RectangleShape,
            modifier = Modifier.heightIn(min = MinTouchTargetSize),
        )
        TextButton(
            onClick = onToggleSort,
            modifier = Modifier.heightIn(min = MinTouchTargetSize),
        ) {
            Text(if (ascending) labelCase("Oldest") else labelCase("Newest"))
        }
    }
    if (showJumpToCurrent) {
        TextButton(onClick = onJumpToCurrent) { Text(labelCase("Jump to current")) }
    }
}

/** Long-press actions for catching up on chapters read elsewhere. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChapterBulkSheet(
    chapter: ChapterSummary,
    previousIds: List<Int>,
    allIds: List<Int>,
    onDismiss: () -> Unit,
    onMark: (List<Int>) -> Unit,
    /** This chapter and every one after it in reading order — the undo for sleeping through them. */
    fromHereIds: List<Int> = emptyList(),
    onMarkUnplayed: ((List<Int>) -> Unit)? = null,
    /** Opens the from/to dialog for marking an arbitrary stretch of chapters (#512). */
    onMarkRange: (() -> Unit)? = null,
    /** Null on a server with no cross-library queue. `true` means "play it next". */
    onQueue: ((playNext: Boolean) -> Unit)? = null,
    /**
     * Convert this chapter again (#107).
     *
     * Not admin-gated, because the server's route is not: it repairs one chapter, harms nobody, and
     * the account looking at a failed row is usually the one that wants it fixed.
     */
    onRetry: (() -> Unit)? = null,
    /**
     * Take this chapter off every feed and player, or put it back. Admin only.
     *
     * A chapter is a shared object — excluding one changes what every account's podcast feed
     * contains — which is why this is gated and [onRetry] is not.
     */
    onSetExcluded: ((Boolean) -> Unit)? = null,
    /** Delete this chapter and its audio, for everyone. Admin only. */
    onDelete: (() -> Unit)? = null,
    isBusy: Boolean = false,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AarisColor.BgRaise) {
        MetaText(
            text = "// ${chapter.resolvedTitle}",
            color = AarisColor.Accent,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
        )
        // The full reason, uncapped: the row shows two lines of it, and a stack trace tail or a
        // long URL is exactly the case where the rest is the part worth reading.
        chapter.errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
            MetaText(
                text = message,
                color = AarisColor.Danger,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            )
        }
        AarisActionRow(
            title = "Mark all previous as played",
            subtitle = if (previousIds.isEmpty()) {
                "Nothing before this chapter"
            } else {
                "${previousIds.size} chapters"
            },
            enabled = previousIds.isNotEmpty(),
            onClick = { onMark(previousIds) },
        )
        AarisActionRow(
            title = "Mark all as played",
            subtitle = "${allIds.size} chapters",
            enabled = allIds.isNotEmpty(),
            onClick = { onMark(allIds) },
        )
        // The reverse direction (#349): fell asleep with autoplay on and it ran through chapters
        // nobody heard, or starting a series over.
        onMarkUnplayed?.let { markUnplayed ->
            AarisActionRow(
                title = "Mark this and later as unplayed",
                subtitle = "${fromHereIds.size} chapters",
                enabled = fromHereIds.isNotEmpty(),
                onClick = { markUnplayed(fromHereIds) },
            )
            AarisActionRow(
                title = "Mark all as unplayed",
                subtitle = "${allIds.size} chapters",
                enabled = allIds.isNotEmpty(),
                onClick = { markUnplayed(allIds) },
            )
        }
        onMarkRange?.let { openRange ->
            AarisActionRow(
                title = "Mark a range of chapters…",
                subtitle = "From one chapter number to another, as played or unplayed",
                enabled = allIds.isNotEmpty(),
                onClick = openRange,
            )
        }
        onQueue?.let { queue ->
            // Only a chapter with audio can be queued — the server rejects the rest anyway, and
            // offering it would be offering something that silently does nothing.
            val playable = chapter.audio != null
            AarisActionRow(
                title = "Play next",
                subtitle = if (playable) {
                    "After the chapter playing now"
                } else {
                    "No audio for this chapter yet"
                },
                enabled = playable,
                onClick = { queue(true) },
            )
            AarisActionRow(
                title = "Add to queue",
                subtitle = if (playable) "At the end of Up Next" else "No audio for this chapter yet",
                enabled = playable,
                onClick = { queue(false) },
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
                    "Re-narrates it with the book's current voice and text rules"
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
                onClick = delete,
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

/**
 * From/to chapter numbers for marking a stretch played or unplayed in one request (#512), e.g.
 * 400 to 650. The count is shown before anything is sent, so a typo is visible, not applied.
 */
@Composable
private fun ChapterRangeDialog(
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
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AarisColor.BgRaise,
        title = { Text(labelCase("Mark a range"), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    text = if (ids.isEmpty()) "No chapters in that range" else "${ids.size} chapters",
                    color = AarisColor.Muted,
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(enabled = ids.isNotEmpty(), onClick = { onMark(ids, false) }) {
                    Text(labelCase("Unplayed"))
                }
                Button(
                    enabled = ids.isNotEmpty(),
                    onClick = { onMark(ids, true) },
                    shape = RectangleShape,
                ) { Text(labelCase("Played")) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(labelCase("Cancel")) } },
    )
}

/**
 * Below this much window height the player scrolls and the artwork shrinks, rather than pushing its
 * own controls out of the window (#101).
 *
 * 520 dp sits between the two cases deliberately: a landscape phone is around 360 dp tall and a
 * portrait one starts at 640, so the split falls in the gap rather than near either. Split screen
 * and freeform windows land wherever they land and are handled by the same rule.
 */
private val CompactPlayerHeight = 520.dp

/** Thumbnail height for the short-height player. Enough to recognise a cover, not enough to cost. */
private val CompactCoverHeight = 96.dp

/**
 * Chapter title and fiction title, shared by the two player layouts.
 *
 * One block rather than two copies because the short-height layout differs from the tall one in
 * exactly one thing — the text is beside the cover, so it is start-aligned rather than centred —
 * and two copies of it would drift the moment either grew a line.
 */
@Composable
private fun PlayerTitleBlock(
    title: String,
    fictionTitle: String?,
    textAlign: TextAlign,
    modifier: Modifier = Modifier,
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
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
        fictionTitle?.let {
            Spacer(modifier = Modifier.height(10.dp))
            MetaText(text = it)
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
private fun BookmarkMarkerLane(markers: List<BookmarkMarker>, onSeek: (Long) -> Unit) {
    if (markers.isEmpty()) return
    // The tap has to be resolved against the bar's own width, which is only known once measured.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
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
                // could not separate. The list in Settings is the accessible route to a given mark.
                .semantics {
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

/**
 * One of the player's tertiary actions — speed, sleep, read, bookmark, jump back, chapters.
 *
 * A `TextButton` stops at Material's 40 dp minimum height, which is a density decision rather than
 * an accessibility one, so these carry the 48 dp floor explicitly (#104). Six near-identical copies
 * of the same three arguments became one; `softWrap = false` is the reason they are identical, and
 * it matters: a squeezed label here once wrapped "CHAPTERS 53/246" into a column one character wide.
 */
@Composable
private fun PlayerActionButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    color: Color = Color.Unspecified,
    /** What a screen reader says instead of [label], whose digits and symbols read badly aloud. */
    description: String? = null,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = MinTouchTargetSize).then(
            if (description != null) Modifier.semantics { contentDescription = description } else Modifier,
        ),
    ) {
        Text(text = label, color = color, maxLines = 1, softWrap = false)
    }
}

/**
 * [PlayerActionButton]'s look for a two-state setting (#358). A `TextButton` can only say "button",
 * so TalkBack heard "Skip silence on" while it was on and "Skip silence" — no state at all — while
 * it was off. This is one toggleable node with the switch role: the spoken name is [name] (a
 * content description wins over the text) and the on/off is announced as state, while the visible
 * [label] keeps carrying it for sighted use.
 */
@Composable
private fun PlayerToggleButton(
    label: String,
    name: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Box(
        modifier = Modifier
            .heightIn(min = MinTouchTargetSize)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .semantics { contentDescription = name }
            .padding(ButtonDefaults.TextButtonContentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (checked) AarisColor.Accent else MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * A square, bordered icon control for the player's head and its scrubber row.
 *
 * Built on the same two-box arrangement as [TransportIconButton] and for the same reason (#104):
 * the outer box takes the tap and never measures under 48 dp, the inner one is the 32 dp square
 * that gets drawn. These sit close to the transport controls, where a near miss does something
 * rather than nothing.
 *
 * [badge] is for a value the glyph cannot carry — the chapter position, in practice. It is inside
 * the same clickable node rather than beside it, so the number is part of the target rather than a
 * label sitting next to one.
 *
 * @param accent draws the glyph in the accent colour, for the actions that mark the moment being
 *   heard. The content description carries the same meaning, so this is never the only signal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerIconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    badge: String? = null,
    accent: Boolean = false,
) {
    // A long press names the icon (#502); the description is what TalkBack already reads.
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(contentDescription) } },
        state = rememberTooltipState(),
    ) {
    Row(
        modifier = Modifier
            .sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
            .clickable(onClick = onClick, role = Role.Button)
            // On the node that takes the tap, not on the glyph inside it, and it replaces the
            // children's own text so TalkBack reads one button rather than a button and a number.
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
            }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .border(1.dp, if (accent) AarisColor.Accent else AarisColor.ControlOutline),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (accent) AarisColor.Accent else AarisColor.Muted,
                modifier = Modifier.size(18.dp),
            )
        }
        badge?.let {
            MetaText(text = it, color = AarisColor.Muted, maxLines = 1)
        }
    }
    }
}

/**
 * Everything the player *shows*, with none of what it is wired to.
 *
 * Split out of [PlayerScreen] so the layout can be rendered in a test at a stated viewport. The
 * screen itself pulls a repository, a history store, a sleep timer and a preference store out of
 * [ServiceLocator] and holds a live [PlaybackController]; none of that can be stood up on the JVM,
 * and all of it is beside the point when the question is whether pause is on screen at 360 dp.
 *
 * So the parameters are deliberately data and lambdas rather than the objects they came from —
 * [canRead] rather than the capability set, [onBookmark] rather than the repository.
 */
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
    modifier: Modifier = Modifier,
    /**
     * Open the cover on its own (#564). Null when there is no cover, and then the artwork is the
     * decoration it always was rather than a control that opens nothing.
     */
    onOpenCover: (() -> Unit)? = null,
) {
    // Track the drag locally and only seek on release, so scrubbing does not spam the player.
    var dragMs by remember { mutableStateOf<Float?>(null) }

    // #101: the cover used to be the only weighted child, so once it had given up all its height
    // there was no strategy left and the scrubber, the transport and every tertiary action were
    // laid out below the window with nothing that could scroll to them. On a player, "pause is
    // off-screen" is the bug; the artwork being small is not.
    //
    // The font scale belongs in the breakpoint rather than beside it. A short viewport is only one
    // of the two ways to run out of room; the other is an ordinary 640 dp portrait phone at a large
    // display size, where the window is normal and the text in it is half again as tall. Both
    // arrive at the same place, so both take the same exit.
    val isShortHeight = LocalConfiguration.current.screenHeightDp.dp <
        CompactPlayerHeight * LocalDensity.current.fontScale
    Column(
        modifier = modifier
            .fillMaxSize()
            // Weight needs a bounded height and scrolling gives an unbounded one, so these two are
            // genuinely exclusive: the tall layout hands leftover height to the cover, and the
            // short one has no leftover height to hand out.
            .then(
                if (isShortHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier,
            )
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The player's own head, holding everything that *leaves* the player (#159's second rank).
        //
        // Up here rather than in the button wall at the bottom, and the split is the one the web
        // console draws: its `player-window-actions` sit in the player's head while the transport
        // and its options sit at the foot. What survives the move is the reason for the rank —
        // READ, CHAPTERS and UP NEXT all open something you have to look at, so they belong at the
        // far end of the screen from the thumb, while marking the moment does not and does not.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MetaText(
                text = "// Now Playing",
                color = AarisColor.Accent,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            // Hidden outright on a server without read-along, rather than offered and then 404ing.
            if (canRead) {
                PlayerIconAction(
                    icon = ImageVector.vectorResource(R.drawable.ic_article),
                    contentDescription = "Read along",
                    onClick = onRead,
                )
            }
            if (playerState.queue.size > 1) {
                // The count rides along as a badge because it is the one thing on this screen that
                // says how far through the book you are, and an icon on its own cannot say it.
                PlayerIconAction(
                    icon = Icons.AutoMirrored.Filled.List,
                    contentDescription = "Chapters, " +
                        "${playerState.currentIndex + 1} of ${playerState.queue.size}",
                    badge = "${playerState.currentIndex + 1}/${playerState.queue.size}",
                    onClick = onOpenChapters,
                )
            }
            // Not the same list as CHAPTERS, and the two have to stay distinguishable: CHAPTERS is
            // this book, UP NEXT is what was lined up across books.
            if (canOpenQueue) {
                PlayerIconAction(
                    icon = ImageVector.vectorResource(R.drawable.ic_queue_music),
                    contentDescription = "Up next",
                    onClick = onOpenQueue,
                )
            }
        }
        playerState.error?.let { message ->
            Spacer(modifier = Modifier.height(12.dp))
            PlaybackErrorBanner(
                message = message,
                details = playerState.errorDetails,
                actionLabel = if (playerState.offlineGapChapterId != null) "Open book" else "Retry",
                onRetry = onRetry,
            )
        }
        actionFeedback?.let { feedback ->
            MetaText(
                text = "// ${feedback.message}",
                color = if (feedback.danger) AarisColor.Danger else AarisColor.Accent,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (isShortHeight) {
            // Landscape and split screen are short, not narrow, so the cover moves to where the
            // room actually is: beside the title rather than above it, at a fixed thumbnail height.
            // Artwork is the one thing on this screen that is not a control, so it is what gets
            // rationed first.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverFill(
                    imageUrl = playerState.coverImageUrl,
                    fallback = playerState.fictionTitle ?: playerState.title,
                    modifier = Modifier
                        .height(CompactCoverHeight)
                        .aspectRatio(0.7f)
                        .then(
                            onOpenCover?.let { open ->
                                Modifier
                                    .clickable(
                                        onClickLabel = "view it larger",
                                        role = Role.Button,
                                        onClick = open,
                                    )
                                    .semantics {
                                        contentDescription =
                                            "Cover of ${playerState.fictionTitle ?: playerState.title}"
                                    }
                            } ?: Modifier,
                        ),
                )
                Spacer(modifier = Modifier.width(16.dp))
                PlayerTitleBlock(
                    title = playerState.title,
                    fictionTitle = playerState.fictionTitle,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                // The full width and whatever height is left, with the cover cropped to it (#564).
                // This used to be the largest *whole* cover that fitted, which on a phone is a
                // function of the leftover height alone: 67 dp wide on a 360 dp screen.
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
                fictionTitle = playerState.fictionTitle,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        // Rank one: acts on the moment being heard, so it sits on the moment — against the
        // scrubber and within reach of the thumb that is already on the transport row, which is
        // where the web console puts the same two (`player-progress-actions`, above its seek bar).
        //
        // The split against the header group is "changes or marks what is playing right now"
        // versus "takes me somewhere else", not importance. It is the one that survives the way
        // the player is actually used — at the wheel, on headphones, phone locked — where this
        // group is pressed without looking and the other is never pressed without.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canJumpBack) {
                PlayerIconAction(
                    icon = ImageVector.vectorResource(R.drawable.ic_history),
                    contentDescription = "Jump back to where you were",
                    onClick = onOpenJumpBack,
                )
            }
            // Hidden outright on a server without bookmarks, rather than offered and then failing.
            // Stays in rank one deliberately: #125's whole point is that marking a moment is a
            // press made without looking, so demoting it would undo the feature.
            if (canBookmark) {
                PlayerIconAction(
                    icon = ImageVector.vectorResource(R.drawable.ic_bookmark_add),
                    contentDescription = "Bookmark this moment",
                    accent = true,
                    onClick = onBookmark,
                )
            }
            // Beside the bookmark because it is the same gesture — mark this moment, keep
            // listening — and hidden on the same terms, since the server gates the write route as
            // well as the read one (#125).
            if (canReportPronunciation) {
                PlayerIconAction(
                    icon = ImageVector.vectorResource(R.drawable.ic_record_voice_over),
                    contentDescription = "Report a mispronunciation",
                    accent = true,
                    onClick = onReportPronunciation,
                )
            }
        }
        Slider(
            value = dragMs ?: playerState.positionMs.coerceAtMost(playerState.durationMs).toFloat(),
            onValueChange = { dragMs = it },
            onValueChangeFinished = {
                dragMs?.let { onSeek(it.toLong()) }
                dragMs = null
            },
            valueRange = 0f..playerState.durationMs.coerceAtLeast(1L).toFloat(),
            enabled = playerState.durationMs > 0L,
            modifier = Modifier
                .fillMaxWidth()
                .seekSliderSemantics(
                    positionMs = dragMs?.toLong() ?: playerState.positionMs,
                    durationMs = playerState.durationMs,
                    skipIntervalMs = skipIntervalMs,
                    onSkipBack = onSkipBack,
                    onSkipForward = onSkipForward,
                ),
        )
        // Its own strip rather than an overlay on the slider. Drawing on the track would mean
        // competing with the slider's drag for the same pixels, and the thing that must keep
        // working there is scrubbing.
        BookmarkMarkerLane(markers = bookmarkMarkers, onSeek = onSeek)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MetaText(
                text = formatDuration(dragMs?.toLong() ?: playerState.positionMs),
                modifier = Modifier.semantics {
                    contentDescription = "${spokenDuration(dragMs?.toLong() ?: playerState.positionMs)} played"
                },
            )
            // Time left beats total duration here: the scrubber already shows how far in this is,
            // and "how much longer" is the thing being asked. At anything but 1x the wall-clock
            // answer differs from the audio one, so say both rather than the misleading one.
            if (playerState.durationMs > 0L) {
                val position = dragMs?.toLong() ?: playerState.positionMs
                MetaText(
                    text = buildString {
                        append("-")
                        append(formatDuration(remainingMs(position, playerState.durationMs)))
                        if (playerState.speed != 1f) {
                            append("  ·  ")
                            append(
                                formatDuration(
                                    remainingMsAtSpeed(
                                        position,
                                        playerState.durationMs,
                                        playerState.speed,
                                    ),
                                ),
                            )
                            append(" at ${formatSpeed(playerState.speed)}")
                        }
                    },
                    modifier = Modifier.semantics {
                        contentDescription = spokenTimeLeft(
                            remainingMs(position, playerState.durationMs),
                            playerState.speed,
                            remainingMsAtSpeed(position, playerState.durationMs, playerState.speed),
                        )
                    },
                )
            } else {
                MetaText(text = formatDuration(playerState.durationMs))
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { playerState.bufferedPercentage / 100f },
            trackColor = AarisColor.Line,
            color = AarisColor.Dim,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Buffered" },
        )
        Spacer(modifier = Modifier.height(24.dp))
        // Single transport row: chapter skips outside, fine seek inside, primary in the middle.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TransportIconButton(
                icon = ImageVector.vectorResource(R.drawable.ic_skip_previous),
                contentDescription = "Previous chapter",
                enabled = playerState.hasMedia,
                size = 46.dp,
            ) { onPreviousChapter() }
            TransportIconButton(
                icon = skipBackIcon(skipIntervalMs),
                contentDescription = "Back ${formatSkipInterval(skipIntervalMs)}",
                enabled = playerState.hasMedia,
                size = 46.dp,
            ) { onSkipBack() }
            TransportIconButton(
                icon = if (playerState.isPlaying) ImageVector.vectorResource(R.drawable.ic_pause) else Icons.Default.PlayArrow,
                contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                enabled = playerState.hasMedia,
                size = 68.dp,
                filled = true,
            ) { onTogglePlayPause() }
            TransportIconButton(
                icon = skipForwardIcon(skipIntervalMs),
                contentDescription = "Forward ${formatSkipInterval(skipIntervalMs)}",
                enabled = playerState.hasMedia,
                size = 46.dp,
            ) { onSkipForward() }
            TransportIconButton(
                icon = ImageVector.vectorResource(R.drawable.ic_skip_next),
                contentDescription = "Next chapter",
                enabled = playerState.hasNext,
                size = 46.dp,
            ) { onNextChapter() }
        }
        Spacer(modifier = Modifier.height(8.dp))
        // What is left at the foot of the player is three *settings* — how fast, for how long, and
        // whether the pauses are cut — which is the same job the web console's `player-toolbar`
        // does under its transport row. Everything that used to share this space either opens
        // something (now the head) or marks the moment (now the scrubber), and eight equally loud
        // labels down here made all three kinds cost the same glance.
        //
        // FlowRow, not Row: on a narrow phone at a large display size the three do not fit side by
        // side, and a Row squeezed "SPEED 1.5×" down to a column one character wide. Wrapping
        // happens between buttons; never inside a label.
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Tap to pick directly; getting from 2.0x back to 1.5x used to be five taps of a
            // cycle-only button.
            PlayerActionButton(
                label = "SPEED ${formatSpeed(playerState.speed)}",
                description = "Speed ${spokenSpeed(playerState.speed)}",
                onClick = onOpenSpeed,
            )
            PlayerActionButton(
                label = if (sleepTimerState.isArmed) {
                    "SLEEP ${formatDuration(sleepTimerState.remainingMs)}"
                } else {
                    "SLEEP"
                },
                description = if (sleepTimerState.isArmed) {
                    "Sleep timer, ${spokenDuration(sleepTimerState.remainingMs)} left"
                } else {
                    "Sleep timer"
                },
                onClick = onOpenSleepTimer,
                enabled = playerState.hasMedia || sleepTimerState.isArmed,
                color = if (sleepTimerState.isArmed) AarisColor.Accent else Color.Unspecified,
            )
            // Toggles in place rather than opening a sheet: it is a two-state setting, and the
            // label carries the state so nothing has to be opened to read it either.
            PlayerToggleButton(
                label = if (skipSilence) labelCase("Skip silence on") else labelCase("Skip silence"),
                name = "Skip silence",
                checked = skipSilence,
                onCheckedChange = { onToggleSkipSilence() },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerScreen(
    padding: PaddingValues,
    playerState: PlayerUiState,
    playbackController: PlaybackController,
    skipIntervalMs: Long,
    onOpenReader: (AppScreen.Reader) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenGapBook: (() -> Unit)?,
    playedAfterJump: Map<Int, Set<Int>>,
    onUnmarkOffer: (Map<Int, Set<Int>>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { ServiceLocator.repository(context) }
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    // Only the chapter id is known here — the player has no chapter row, so whether this one has
    // timings is settled by the document once the reader loads it.
    val playingChapterId = playerState.queue.getOrNull(playerState.currentIndex)
        ?.let { TtsRoadMediaIds.chapterId(it.mediaId) }
    val historyStore = remember { ServiceLocator.playbackHistory(context) }
    val history by historyStore.snapshots.collectAsStateWithLifecycle()
    // Breadcrumbs the account recorded elsewhere — the browser, or another phone. Fetched when the
    // sheet is opened rather than on every player composition: it is a request, and it is only ever
    // read by that sheet. A failure leaves the local trail on its own, which is what this always was.
    var remoteBreadcrumbs by remember { mutableStateOf<List<HistorySnapshot>>(emptyList()) }
    val jumpBackOptions = remember(history, remoteBreadcrumbs) {
        jumpBackOptions(mergeBreadcrumbs(history, remoteBreadcrumbs), System.currentTimeMillis())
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
    LaunchedEffect(showJumpBack) {
        if (!showJumpBack) return@LaunchedEffect
        remoteBreadcrumbs = runCatching {
            repository.breadcrumbs().orEmpty().mapNotNull { breadcrumbSnapshot(it) }
        }.getOrDefault(emptyList())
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
    PlayerScreenBody(
        playerState = playerState,
        skipIntervalMs = skipIntervalMs,
        sleepTimerState = sleepTimerState,
        actionFeedback = displayedFeedback,
        canRead = playingChapterId != null && (capabilities.readAlong || canReadPinned(repository, playingChapterId)),
        canBookmark = capabilities.bookmarks && playingChapterId != null,
        canReportPronunciation = capabilities.pronunciationReports && playingChapterId != null,
        canJumpBack = jumpBackOptions.isNotEmpty(),
        canOpenQueue = capabilities.queue,
        bookmarkMarkers = markers,
        onOpenCover = if (ServerUrls.resolveCoverOrNull(playerState.coverImageUrl, LocalServerUrl.current) != null) {
            { showCover = true }
        } else {
            null
        },
        onRetry = onOpenGapBook ?: playbackController::retry,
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
            val chapterId = playingChapterId ?: return@PlayerScreenBody
            scope.launch {
                // Deliberately does not touch playback: marking a line worth keeping is
                // something you do *while* listening.
                actionFeedback = runCatching {
                    repository.createBookmark(
                        chapterId = chapterId,
                        positionSeconds = playerState.positionMs / 1000.0,
                        label = playerState.title.takeIf { it.isNotBlank() },
                    )
                }.fold(
                    onSuccess = {
                        bookmarkWrites++
                        PlayerActionFeedback("Bookmarked at ${formatDuration(playerState.positionMs)}")
                    },
                    onFailure = { PlayerActionFeedback("Could not save the bookmark", danger = true) },
                )
            }
        },
        onReportPronunciation = {
            val chapterId = playingChapterId ?: return@PlayerScreenBody
            // Captured here, off the state the screen is already drawing, so the report lands where
            // the tap did rather than wherever the round trip finished. The word comes from the
            // read-along document only if one is already in memory — usually it is not, and the
            // contract is explicit that a report without one is still worth filing.
            val positionMs = playerState.positionMs
            val positionSeconds = positionMs / 1000.0
            scope.launch {
                val word = pronunciationWordAt(
                    document = repository.loadedReadAlong(chapterId),
                    positionSeconds = positionSeconds,
                )
                // Playback is untouched, exactly as for a bookmark: you flag a mispronunciation
                // because you are still listening to the sentence after it.
                val outcome = pronunciationReportOutcomeFor(
                    runCatching {
                        repository.createPronunciationReport(
                            chapterId = chapterId,
                            positionSeconds = positionSeconds,
                            fictionId = playerState.fictionId,
                            word = word,
                        )
                    },
                )
                actionFeedback = when (outcome) {
                    PronunciationReportOutcome.Filed -> PlayerActionFeedback(
                        if (word == null) {
                            "Reported at ${formatDuration(positionMs)}"
                        } else {
                            "Reported \"$word\" at ${formatDuration(positionMs)}"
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
        ModalBottomSheet(
            onDismissRequest = { showSpeed = false },
            containerColor = AarisColor.BgRaise,
        ) {
            MetaText(
                text = "// Playback speed",
                color = AarisColor.Accent,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
            // Null when nothing is playing, or when the item carries no fiction id — either way
            // there is no book to pin a speed to, so the switch is not offered at all.
            val speedFictionId = playerState.fictionId
            val isPinnedToBook = speedFictionId != null && fictionSpeeds.containsKey(speedFictionId)
            if (speedFictionId != null) {
                PerBookSpeedSwitch(
                    isPinned = isPinnedToBook,
                    speedLabel = formatSpeed(playerState.speed),
                    onPinnedChange = { pin ->
                        if (pin) {
                            // Pinned at whatever is playing now, so turning the switch on is
                            // never itself a change in pace.
                            playbackController.setSpeedForFiction(
                                speedFictionId,
                                playerState.speed,
                            )
                        } else {
                            playbackController.clearSpeedForFiction(speedFictionId)
                        }
                    },
                )
                MetaText(
                    text = PreferenceScope.DevicePlayer,
                    color = AarisColor.Dim,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            }
            // One store-routing rule for presets and fine steps alike: pinned, the tap edits this
            // book's override; otherwise the global speed.
            val applySpeed: (Float) -> Unit = { speed ->
                if (isPinnedToBook && speedFictionId != null) {
                    playbackController.setSpeedForFiction(speedFictionId, speed)
                } else {
                    playbackController.setSpeed(speed)
                }
            }
            FineSpeedStepper(
                speed = playerState.speed,
                speedLabel = formatSpeed(playerState.speed),
                onSpeedChange = applySpeed,
            )
            HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            Column(modifier = Modifier.selectableGroup()) {
                speedOptions(playerState.speed).forEach { preset ->
                    SpeedOptionRow(
                        label = formatSpeed(preset),
                        selected = kotlin.math.abs(preset - playerState.speed) < 0.01f,
                        onClick = {
                            applySpeed(preset)
                            showSpeed = false
                        },
                    )
                }
            }
            // Skip silence used to be a switch here as well as in Settings, because it changes how
            // fast a chapter gets through itself and this was the nearest place to speed. It is now
            // a button on the player's own toolbar, which is nearer still and shows its state
            // without being opened — so it is not repeated here. Two controls for one setting is
            // the kind of clutter this pass exists to remove.
            MetaText(
                text = "// Kept across restarts and reboots",
                color = AarisColor.Dim,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }

    if (showChapters) {
        ModalBottomSheet(
            onDismissRequest = { showChapters = false },
            containerColor = AarisColor.BgRaise,
        ) {
            MetaText(
                text = "// Chapters",
                color = AarisColor.Accent,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
            // Same job as the fiction screen's field: a several-hundred-entry queue is unpleasant to
            // scroll, and this is the surface where scrolling it happens mid-listen.
            OutlinedTextField(
                value = queueQuery,
                onValueChange = { queueQuery = it },
                label = { Text(labelCase("Find a chapter")) },
                placeholder = { Text("Title or number") },
                singleLine = true,
                shape = RectangleShape,
                trailingIcon = {
                    if (queueQuery.isNotEmpty()) {
                        IconButton(onClick = { queueQuery = "" }) {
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
                    MetaText(text = "// No chapter matches \"$queueQuery\"", color = AarisColor.Muted)
                }
            }
            LazyColumn(state = chapterListState, modifier = Modifier.heightIn(max = 440.dp)) {
                itemsIndexed(
                    queueRows,
                    key = { _, row -> "${row.item.mediaId}-${row.index}" },
                ) { _, row ->
                    // The queue position, not the row's position in the filtered list: it is both
                    // what the row is labelled with and what skipToQueueIndex is given.
                    val index = row.index
                    val item = row.item
                    val isCurrent = index == playerState.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                playbackController.skipToQueueIndex(index)
                                showChapters = false
                            }
                            .background(if (isCurrent) AarisColor.BgHover else AarisColor.BgRaise)
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MetaText(
                            text = "%02d".format(index + 1),
                            color = if (isCurrent) AarisColor.Accent else AarisColor.Dim,
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isCurrent) AarisColor.Accent else AarisColor.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isCurrent) {
                            Spacer(modifier = Modifier.width(8.dp))
                            MetaText(
                                text = if (playerState.isPlaying) "Playing" else "Paused",
                                color = AarisColor.Accent,
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                }
            }
        }
    }

    if (showSleepTimer) {
        ModalBottomSheet(
            onDismissRequest = { showSleepTimer = false },
            containerColor = AarisColor.BgRaise,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetaText(text = "// Sleep timer", color = AarisColor.Accent)
                if (sleepTimerState.isArmed) {
                    TextButton(onClick = {
                        sleepTimer.cancel()
                        showSleepTimer = false
                    }) {
                        Text(labelCase("Cancel"))
                    }
                }
            }
            if (sleepTimerState.isArmed) {
                MetaText(
                    text = when {
                        // The ceiling is what will fire, so saying "at the end of this chapter"
                        // would be telling the user the opposite of what is about to happen.
                        sleepTimerState.mode == SleepTimerMode.EndOfChapter &&
                            sleepTimerState.willStopAtCap ->
                            "// Stopping in ${formatDuration(sleepTimerState.remainingMs)}, " +
                                "before this chapter ends"

                        sleepTimerState.mode == SleepTimerMode.EndOfChapter ->
                            "// Stopping at the end of this chapter · " +
                                "${formatDuration(sleepTimerState.remainingMs)} left"

                        else -> "// Stopping in ${formatDuration(sleepTimerState.remainingMs)}"
                    },
                    color = AarisColor.Muted,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                )
            }
            // Only offered once the chapter's duration is known — without it there is no boundary
            // to stop at, and the timer would fire the moment it was armed.
            if (playerState.durationMs > 0L) {
                val chapterRemainingMs = remainingMsAtSpeed(
                    positionMs = playerState.positionMs,
                    durationMs = playerState.durationMs,
                    speed = playerState.speed,
                )
                SleepTimerOption(label = "End of current chapter") {
                    sleepTimer.armEndOfChapter(chapterRemainingMs)
                    showSleepTimer = false
                }
                // Only when the chapter is actually longer than the ceiling. Below it the two rows
                // would do exactly the same thing, and offering the same stop twice under different
                // names is worse than not offering it: the row appearing is itself the signal that
                // this chapter is long enough for the question to matter.
                if (chapterRemainingMs > SleepTimerController.ChapterEndCapMs) {
                    SleepTimerOption(
                        label = "End of chapter, or 30 minutes",
                        supporting = "This chapter has ${formatDuration(chapterRemainingMs)} left, " +
                            "so it will stop after 30m.",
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
                text = "// Fades out over the last 30s — shake to add 5 minutes",
                color = AarisColor.Dim,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }

    if (playedAfterJump.isNotEmpty()) {
        val count = playedAfterJump.values.sumOf { it.size }
        val dismiss = { onUnmarkOffer(emptyMap()) }
        AlertDialog(
            onDismissRequest = dismiss,
            containerColor = AarisColor.BgRaise,
            title = { Text(labelCase("Mark as unplayed?"), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "Playback carried on through $count " +
                        (if (count == 1) "chapter" else "chapters") +
                        " after this point, marking the ones it finished as played. Mark them " +
                        "unplayed so they show up as unheard?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AarisColor.Muted,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val marked = playedAfterJump
                        onUnmarkOffer(emptyMap())
                        scope.launch {
                            actionFeedback = unmarkPlayedAfterJump(marked, repository, context)
                        }
                    },
                    shape = RectangleShape,
                ) {
                    Text(labelCase("Mark unplayed"))
                }
            },
            dismissButton = {
                TextButton(onClick = dismiss) { Text(labelCase("Keep")) }
            },
        )
    }

    if (showJumpBack) {
        val now = System.currentTimeMillis()
        var sleepTimeInput by remember { mutableStateOf("") }
        var sleepTimeError by remember { mutableStateOf<String?>(null) }
        var confirmClearHistory by remember { mutableStateOf(false) }
        if (confirmClearHistory) {
            ConfirmDialog(
                title = labelCase("Clear jump-back history?"),
                body = "The listening trail this phone recorded — up to the last eight hours — is " +
                    "deleted, and cannot be brought back. Your progress on the server is not affected.",
                confirmLabel = labelCase("Clear"),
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
                    jumpToSnapshot(it, playbackController, repository)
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
            containerColor = AarisColor.BgRaise,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetaText(text = "// Jump back to where you were", color = AarisColor.Accent)
                // Asks first (#339): it sits right by the title, and one stray tap wiped the night.
                TextButton(
                    onClick = { confirmClearHistory = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = AarisColor.Danger),
                ) {
                    Text(labelCase("Clear"))
                }
            }
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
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
                        text = "Nothing recorded near $typed — closest is $closest " +
                            "(${relativeAgo(now - far.snapshot.timestamp)})",
                        color = AarisColor.Warning,
                        // Also the answer to pressing JUMP, so it is announced like the errors.
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    TextButton(onClick = { jump(far.snapshot) }, enabled = !jumping) {
                        Text("JUMP TO $closest")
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
                            Text(labelCase("Retry"))
                        }
                    }
                }
                MetaText(
                    text = "// Or pick a moment",
                    color = AarisColor.Muted,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                )
            }
            LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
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
 * The speed sheet's "Only for this book" switch (#353). The whole row is the one toggleable node,
 * as in Settings, so TalkBack reads the label with the state instead of a bare "Switch, off" whose
 * label was a separate stop.
 */
@Composable
internal fun PerBookSpeedSwitch(
    isPinned: Boolean,
    speedLabel: String,
    onPinnedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = isPinned, role = Role.Switch, onValueChange = onPinnedChange)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            MetaText(text = "Only for this book")
            Spacer(modifier = Modifier.height(2.dp))
            MetaText(
                text = if (isPinned) {
                    "This book plays at $speedLabel whatever the " +
                        "speed is elsewhere. Turning this off hands it back."
                } else {
                    "Different narrators want different paces. On, the speed you pick " +
                        "applies here and nowhere else."
                },
                color = AarisColor.Dim,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = isPinned, onCheckedChange = null)
    }
}

/**
 * The speed sheet's fine adjustment (#487): -/+ in [dk.perspektiva.ttsroad.data.FineSpeedStep]
 * steps, for the speeds between presets. Unlike a preset it leaves the sheet open, since reaching
 * 2.2x from 2.0x is four taps. Each button is a 48 dp target with a spoken name, and the readout is
 * a polite live region so TalkBack says the new speed after each tap.
 */
@Composable
internal fun FineSpeedStepper(
    speed: Float,
    speedLabel: String,
    onSpeedChange: (Float) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = { onSpeedChange(stepSpeed(speed, -1)) },
            enabled = canStepSpeed(speed, -1),
            shape = RectangleShape,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .testTag("speed_step_down")
                .semantics { contentDescription = "Slower" },
        ) {
            Text(text = "−", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            text = speedLabel,
            style = MaterialTheme.typography.titleMedium,
            color = AarisColor.Accent,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .weight(1f)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        OutlinedButton(
            onClick = { onSpeedChange(stepSpeed(speed, 1)) },
            enabled = canStepSpeed(speed, 1),
            shape = RectangleShape,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .testTag("speed_step_up")
                .semantics { contentDescription = "Faster" },
        ) {
            Text(text = "+", style = MaterialTheme.typography.titleMedium)
        }
    }
}

/**
 * One preset in the speed sheet. A one-of-N choice, so `selectable` with the radio-button role
 * (#358): TalkBack says which speed is the current one rather than leaving it to the colour.
 */
@Composable
internal fun SpeedOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) AarisColor.Accent else AarisColor.Ink,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                MetaText(text = "Current", color = AarisColor.Accent)
            }
        }
        HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
    }
}

/**
 * The jump-back sheet's "fell asleep at" field and its JUMP button (#353). The field used to carry
 * only a "2349" placeholder, which TalkBack stops reading the moment anything is typed, with the
 * caption as a separate text above it — so the field itself had no name. The label now lives on the
 * field; the caption keeps only the hint about where to find the time.
 */
@Composable
internal fun JumpBackSleepTimeField(
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    onJump: () -> Unit,
) {
    MetaText(text = "// Check your health app", color = AarisColor.Muted)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(labelCase("Fell asleep at")) },
            placeholder = { Text("2349") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        Button(onClick = onJump, shape = RectangleShape) {
            Text(labelCase("Jump"))
        }
    }
    error?.let { AnnouncedError(text = it, modifier = Modifier.padding(top = 4.dp)) }
}

/**
 * An error that answers something the user just did. Plain text appears silently, so a TalkBack
 * user pressed the button and heard nothing — the app seemed to hang (#352, WCAG 4.1.3). A polite
 * live region is read out when it appears, like the player's action feedback.
 */
@Composable
internal fun AnnouncedError(
    text: String,
    modifier: Modifier = Modifier,
) {
    MetaText(
        text = text,
        color = AarisColor.Danger,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** One row of the sleep-timer sheet, styled like the chapter rows above it. */
@Composable
internal fun SleepTimerOption(
    label: String,
    isDefault: Boolean = false,
    /** A second line under the label, for a row whose behaviour the label cannot fully carry. */
    supporting: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // An action, not a one-of-N choice: a tap arms the timer and closes the sheet, and no row
            // stays "selected" afterwards — so the button role, with what the tap does (#358).
            .clickable(onClickLabel = "Start sleep timer", role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = if (isDefault) AarisColor.Accent else AarisColor.Ink,
            )
            supporting?.let {
                Spacer(modifier = Modifier.height(2.dp))
                MetaText(text = it, color = AarisColor.Dim)
            }
        }
        if (isDefault) {
            MetaText(text = "Default", color = AarisColor.Accent)
        }
    }
    HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
}

/**
 * Fast path: seek within the loaded queue. Otherwise (queue was cleared — e.g. a
 * sleep-tracker stopped playback overnight) reload the fiction and start at the exact
 * historical position.
 */
private suspend fun jumpToSnapshot(
    snap: HistorySnapshot,
    playbackController: PlaybackController,
    repository: TtsRoadRepository,
): String? = jumpBackTo(
    snap,
    seekInQueue = playbackController::seekToMediaId,
    reload = { target ->
        val resp = repository.chapters(target.fictionId, playableOnly = false)
        playbackController.playQueue(
            chapters = resp.chapters,
            startChapterId = target.chapterId,
            fiction = resp.fiction,
            startPositionMsOverride = target.positionMs,
        )
    },
)

/**
 * Put back the played marks made while the listener was asleep (#342), in one request.
 *
 * The service is told too, through [ServiceLocator.playedMarks]: the item now playing was loaded
 * with its old flag, and without this the next progress tick would mark it played again.
 */
private suspend fun unmarkPlayedAfterJump(
    chaptersByFiction: Map<Int, Set<Int>>,
    repository: TtsRoadRepository,
    context: Context,
): PlayerActionFeedback {
    val ids = chaptersByFiction.values.flatten().distinct()
    return runCatching { repository.markPlayed(ids, played = false) }
        .fold(
            onSuccess = {
                ServiceLocator.playedMarks.remember(ids, played = false)
                val cache = ServiceLocator.libraryCache(context)
                chaptersByFiction.forEach { (fictionId, chapterIds) ->
                    cache.applyPlayed(fictionId, chapterIds, played = false)
                }
                PlayerActionFeedback(
                    "Marked ${ids.size} " + (if (ids.size == 1) "chapter" else "chapters") + " unplayed",
                )
            },
            onFailure = {
                PlayerActionFeedback(it.message ?: "Could not mark chapters unplayed", danger = true)
            },
        )
}

/**
 * The bands Settings is read in, in the order they appear, and the kicker each one wears (#162).
 *
 * Named here rather than spelled out at eleven call sites for one reason: the [SectionHeader] rule
 * about which kicker a section may carry is a property of the *screen*, not of any one header, and
 * this is the only place where the whole sequence is visible at once. An ordinal belongs to a band
 * that is always drawn; a band a capability or an admin flag can take away carries a mnemonic, so
 * that the numbers a reader learns -- 03 is playback -- mean the same thing on a server that
 * publishes podcast feeds and on one that does not. `SettingsSectionsTest` holds this to it.
 *
 * @property kicker the ordinal or mnemonic drawn after the section rule's `§`.
 * @property title the band's name.
 * @property alwaysPresent whether the band is drawn on every visit. It is a claim about the
 *   condition at the call site rather than something enforced from here, so a section that grows a
 *   gate has to give up its ordinal in this list at the same time.
 */
internal enum class SettingsSection(
    val kicker: String,
    val title: String,
    val alwaysPresent: Boolean,
) {
    Session("01", "Session", alwaysPresent = true),
    AccountSecurity("SEC", "Account security", alwaysPresent = false),
    Server("02", "Server", alwaysPresent = true),
    Notifications("NTF", "Notifications", alwaysPresent = false),
    Playback("03", "Playback", alwaysPresent = true),
    Offline("04", "Offline", alwaysPresent = true),
    ServerStorage("DISK", "Server storage", alwaysPresent = false),
    PodcastFeeds("RSS", "Podcast feeds", alwaysPresent = false),
    ListeningState("BAK", "Listening state", alwaysPresent = false),
    FictionHunt("HNT", "Fiction Hunt", alwaysPresent = false),
    Shelf("LIB", "Your shelf", alwaysPresent = false),
    AudiobookExports("M4B", "Audiobook exports", alwaysPresent = false),
    App("05", "App", alwaysPresent = true),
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
    SectionHeader(kicker = section.kicker, title = section.title)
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
    onOpenPlayer: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenPronunciationReports: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenNewChapters: () -> Unit,
    unreadNewChapters: Int,
    readyNewChapters: Int,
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
        canOpenQueue = capabilities.queue,
        canOpenBookmarks = capabilities.bookmarks,
        canOpenPronunciationReports = capabilities.pronunciationReports,
        canOpenLogs = canReadServerLogs(capabilities, session.isAdmin),
        canOpenNewChapters = canUseChapterNotifications(capabilities, session, capabilitiesResolved),
        unreadNewChapters = unreadNewChapters,
        readyNewChapters = readyNewChapters,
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
    onOpenPlayer: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onOpenPronunciationReports: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onOpenNewChapters: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionHeader(kicker = "NOW", title = "Listening")
        AarisCard {
            Column(modifier = Modifier.fillMaxWidth()) {
                val canOpenPlayer = hasMedia || hasHistory
                AarisActionRow(
                    title = when {
                        hasMedia -> "Now playing"
                        hasHistory -> "Player and jump back"
                        else -> "Player"
                    },
                    subtitle = when {
                        hasMedia -> "The chapter loaded on this device"
                        hasHistory -> "Return to a recent listening position"
                        else -> "Start a chapter from Home or Browse first"
                    },
                    enabled = canOpenPlayer,
                    onClick = onOpenPlayer,
                )
                if (canOpenQueue) {
                    AarisActionRow(
                        title = "Up next",
                        subtitle = "Chapters lined up across books, shared with the web and car",
                        enabled = true,
                        onClick = onOpenQueue,
                    )
                }
                if (canOpenBookmarks) {
                    AarisActionRow(
                        title = "Bookmarks",
                        subtitle = "Saved moments from every book",
                        enabled = true,
                        onClick = onOpenBookmarks,
                    )
                }
                AarisActionRow(
                    title = "Listening stats",
                    subtitle = "Today on this device and all time on the account",
                    enabled = true,
                    onClick = onOpenStats,
                )
                if (canOpenPronunciationReports) {
                    AarisActionRow(
                        title = "Pronunciation reports",
                        subtitle = "Words flagged as said wrong, and where they were heard",
                        enabled = true,
                        onClick = onOpenPronunciationReports,
                    )
                }
                if (canOpenNewChapters) {
                    AarisActionRow(
                        // The count is in the title rather than a badge: this is a list of rows,
                        // and one of them wearing a badge the others cannot is a shape the screen
                        // does not otherwise have.
                        title = newChaptersRowTitle(unread = unreadNewChapters, ready = readyNewChapters),
                        subtitle = "Chapters pulled on books you follow, until they can be played",
                        enabled = true,
                        onClick = onOpenNewChapters,
                    )
                }
            }
        }

        if (canOpenLogs) {
            SectionHeader(kicker = "LOG", title = "Server activity")
            AarisCard {
                AarisActionRow(
                    title = "Server log",
                    subtitle = "Pipeline failures, polls and imports, filtered by level or book",
                    enabled = true,
                    onClick = onOpenLogs,
                )
            }
        }
    }
}

@Composable
internal fun SettingsRootScreen(
    padding: PaddingValues = PaddingValues(),
    onOpenCategory: (SettingsCategory) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(padding)
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AarisCard {
            Column {
                SettingsCategory.entries.forEach { category ->
                    AarisActionRow(
                        title = "${category.title} ›",
                        subtitle = category.description,
                        enabled = true,
                        onClick = { onOpenCategory(category) },
                    )
                }
            }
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
            .padding(24.dp),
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
                OutlinedButton(onClick = onOpenDevices, shape = RectangleShape) {
                    Text(labelCase("Device sessions"))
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            MetaText(
                                text = row.label,
                                color = if (row.supported) AarisColor.Ink else AarisColor.Dim,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            MetaText(
                                text = when {
                                    row.note != null -> row.note
                                    row.supported -> "Yes"
                                    else -> "No"
                                },
                                color = when {
                                    row.note != null -> AarisColor.Muted
                                    row.supported -> AarisColor.Ok
                                    else -> AarisColor.Dim
                                },
                            )
                        }
                    }
                }
            }
        }

        }

        if (category == SettingsCategory.Notifications) {
            SettingsSectionHeader(SettingsSection.Notifications)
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
                        shape = RectangleShape,
                    ) {
                        Text(labelCase("Open notification settings"))
                    }
                }
            }
        }

        // One band, not two. Skip silence and volume boost were their own card under their own
        // caption, which read as a second subject; they are the same one -- how a chapter sounds
        // once it is playing -- and splitting them meant the reader had to know which of two
        // look-alike cards a preference had been filed under (#162).
        if (category == SettingsCategory.Playback) {
        SettingsSectionHeader(SettingsSection.Playback)
        AarisCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetaText(text = "Skip interval")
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
                    text = "Used by the player, the mini player, the lockscreen, the car and the widget. " +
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
                        MetaText(text = "Headset next/previous skips")
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(
                            text = "A headset's or car's next and previous buttons — a double " +
                                "or triple tap on most earbuds — skip by the interval above " +
                                "instead of changing chapter. " + PreferenceScope.DevicePlayer,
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
                SettingsItem(label = "Playback speed", value = formatSpeed(prefs.speed))
                MetaText(
                    text = "Change it from the player; it is kept across restarts and reboots. " +
                        PreferenceScope.DevicePlayer,
                    color = AarisColor.Dim,
                )
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                MetaText(text = "Sleep timer default")
                AarisChoiceRow(
                    options = SleepTimerDefaultOptions,
                    selected = prefs.sleepTimerDefaultMinutes,
                    label = ::formatSleepTimerDefault,
                    onSelect = {
                        scope.launch { accountPreferenceSync.setSleepTimerDefaultMinutes(it) }
                    },
                )
                MetaText(
                    text = "Marked in the player's sleep sheet. " +
                        PreferenceScope.account(capabilities.playerPreferences),
                    color = AarisColor.Dim,
                )
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
                MetaText(text = "Arm the sleep timer automatically after")
                AarisChoiceRow(
                    options = SleepAutoArmOptions,
                    selected = prefs.sleepAutoArmFromHour,
                    label = { if (it < 0) "Off" else "%02d:00".format(it) },
                    onSelect = { scope.launch { preferences.setSleepAutoArmFromHour(it) } },
                )
                MetaText(
                    text = "Starting playback from then until 05:00 arms the default timer, once " +
                        "a night. Cancel it and it stays off until the next night. " +
                        PreferenceScope.DevicePlayer,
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
                        MetaText(text = "Mark chapters played automatically")
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(
                            text = "Finishing a chapter marks it played without being asked. " +
                                "Turn it off to keep that deliberate; marking a chapter yourself " +
                                "still works either way. " +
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
                        MetaText(text = "Skip silence")
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(
                            text = "Shortens the long pauses synthesised speech leaves around " +
                                "headings and scene breaks. Off by default, because the web " +
                                "player has no equivalent and leaving it on makes the same " +
                                "chapter finish sooner here. " + PreferenceScope.DevicePlayer,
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
                        MetaText(text = "Night mode")
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(
                            text = "Pure black background and dimmer text, for the player and " +
                                "reader in a dark room. " + PreferenceScope.DevicePlayer,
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

                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)

                MetaText(text = "Volume boost")
                MetaText(
                    text = "Lifts chapters converted at a lower level, so a quiet one does not " +
                        "mean reaching for the volume. " + PreferenceScope.DevicePlayer,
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
                    label = { if (it == 0) "OFF" else it.toString() },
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
                    shape = RectangleShape,
                ) {
                    Text(labelCase("Clear streamed audio"))
                }
                OutlinedButton(
                    onClick = { confirmDeleteDownloads = true },
                    enabled = cacheBytes > 0,
                    shape = RectangleShape,
                ) {
                    Text(labelCase("Delete all downloads"))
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
                        shape = RectangleShape,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AarisColor.Warning),
                    ) {
                        Text(labelCase("Regenerate links"))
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
                        shape = RectangleShape,
                    ) {
                        Text(labelCase("Empty my shelf"))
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
                    shape = RectangleShape,
                ) { Text(labelCase("Copy diagnostics")) }
                AutoUpdateCheckSetting()
                updateStatusText(updateState)?.let { (text, isError) ->
                    MetaText(text = text, color = if (isError) AarisColor.Danger else AarisColor.Muted)
                }
                OutlinedButton(
                    onClick = { scope.launch { updateManager.check(BuildConfig.VERSION_NAME, manual = true) } },
                    enabled = updateState !is UpdateState.Checking && updateState !is UpdateState.Downloading,
                    shape = RectangleShape,
                ) {
                    Text(if (updateState is UpdateState.Checking) labelCase("Checking…") else labelCase("Check for updates"))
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
            shape = RectangleShape,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AarisColor.Danger),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isBusy) labelCase("Signing out") else labelCase("Sign out"))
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
            title = labelCase("Sign out?"),
            body = "This phone stops playing and syncing until you sign in again, which needs the " +
                "server address and your password. We will try to sync this phone's pending " +
                "listening progress first and warn you if any remains unsent. Progress already on " +
                "the server stays there.",
            confirmLabel = labelCase("Sign out"),
            onDismiss = { confirmSignOut = false },
            onConfirm = {
                confirmSignOut = false
                startSignOut(force = false)
            },
        )
    }

    unsyncedAtSignOut?.let { positions ->
        ConfirmDialog(
            title = labelCase("Progress not synced"),
            body = unsyncedSignOutMessage(positions),
            confirmLabel = labelCase("Sign out anyway"),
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
            title = labelCase("Empty your shelf?"),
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
            confirmLabel = labelCase("Empty shelf"),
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
            title = labelCase("Regenerate feed links?"),
            body = "Your combined feed and OPML links are replaced with new ones. Every podcast " +
                "app you have already given the old links to stops receiving new chapters until " +
                "you hand it the new URL. Nothing is deleted and no progress is lost.",
            confirmLabel = labelCase("Regenerate"),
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
            title = labelCase("Clear streamed audio?"),
            body = "${formatStorageSize(streamedBytes)} of audio cached while streaming will be " +
                "removed. Downloaded chapters and playback progress stay. Cleared chapters must " +
                "stream from the server again the next time you play them.",
            confirmLabel = labelCase("Clear"),
            onConfirm = {
                confirmClearStreamed = false
                downloads.clearStreamingCache()
            },
            onDismiss = { confirmClearStreamed = false },
        )
    }

    if (confirmDeleteDownloads) {
        AlertDialog(
            onDismissRequest = { confirmDeleteDownloads = false },
            containerColor = AarisColor.BgRaise,
            title = { Text(labelCase("Delete all downloads"), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetaText(text = formatStorageSize(cacheBytes), color = AarisColor.Accent)
                    Text(
                        text = "Every downloaded chapter on this phone is removed, from every " +
                            "server you have signed in to, along with the audio kept from " +
                            "streaming. Playback progress is stored on the server and is " +
                            "not affected.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AarisColor.Muted,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteDownloads = false
                        deleteDownloadsError = if (downloads.removeAll()) {
                            null
                        } else {
                            "Could not delete downloads: storage is not writable. Nothing was removed."
                        }
                    },
                    shape = RectangleShape,
                ) {
                    Text(labelCase("Delete"))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDownloads = false }) { Text(labelCase("Cancel")) }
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
    repository: TtsRoadRepository,
    onOpenReader: (AppScreen.Reader) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    var bookmarks by remember { mutableStateOf<List<Bookmark>?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Bookmark?>(null) }

    fun load() {
        scope.launch {
            isLoading = true
            error = null
            runCatching { repository.bookmarks() }
                // Null means the server cannot do bookmarks at all, which the capability gate
                // should already have caught; empty means none have been made yet.
                .onSuccess { bookmarks = it.orEmpty() }
                .onFailure { error = it.userMessage("Could not load bookmarks") }
            isLoading = false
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

        else -> Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (isLoading) {
                ThinProgress(fraction = 1f, modifier = Modifier.fillMaxWidth(), height = 2.dp)
            }
            error?.let { ErrorLine(it) }

            if (loaded.isEmpty()) {
                SectionHeader(kicker = "BM", title = "No bookmarks")
                EmptyCard(
                    "Tap BOOKMARK in the player to mark where you are. Marks made here show up " +
                        "in the browser too.",
                )
            } else {
                SectionHeader(
                    kicker = "BM",
                    title = if (loaded.size == 1) "1 bookmark" else "${loaded.size} bookmarks",
                )
                loaded.forEach { bookmark ->
                    BookmarkCard(
                        bookmark = bookmark,
                        // Read-along is where a bookmark actually leads: the point of marking a
                        // line is going back to read it.
                        onOpen = if (capabilities.readAlong && bookmark.chapterId > 0) {
                            {
                                onOpenReader(
                                    AppScreen.Reader(
                                        chapterId = bookmark.chapterId,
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
                shape = RectangleShape,
            ) {
                Text(labelCase("Refresh"))
            }
        }
    }

    confirmDelete?.let { bookmark ->
        ConfirmDialog(
            title = labelCase("Delete bookmark"),
            body = "\"${bookmark.resolvedLabel}\" will be removed here and in the browser.",
            confirmLabel = labelCase("Delete it"),
            onConfirm = {
                confirmDelete = null
                scope.launch {
                    isBusy = true
                    error = null
                    runCatching { repository.deleteBookmark(bookmark.id) }
                        .onFailure { error = it.userMessage("Could not delete the bookmark") }
                    isBusy = false
                    // Reload rather than removing locally: the server owns the list, and it is
                    // shared with the browser.
                    load()
                }
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

@Composable
private fun BookmarkCard(
    bookmark: Bookmark,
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
                bookmark.chapterNumber?.let { AarisTag(text = "CH ${chapterNumberLabel(it)}") }
            }
            bookmark.note?.let { MetaText(text = it, color = AarisColor.Dim) }
            if (onDelete != null) {
                TextButton(onClick = onDelete) {
                    Text(labelCase("Delete"), color = AarisColor.Danger)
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
    repository: TtsRoadRepository,
    onOpenReader: (AppScreen.Reader) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    var reports by remember { mutableStateOf<List<PronunciationReport>?>(null) }
    var includeResolved by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<PronunciationReport?>(null) }

    fun load() {
        scope.launch {
            isLoading = true
            error = null
            runCatching { repository.pronunciationReports(includeResolved = includeResolved) }
                // Null means the server cannot take reports at all, which the capability gate on
                // the Settings button should already have caught; empty means none are filed.
                .onSuccess { reports = it.orEmpty() }
                .onFailure { error = it.userMessage("Could not load your pronunciation reports") }
            isLoading = false
        }
    }

    // Re-runs when the filter changes: `include_resolved` is a server-side query, not something to
    // filter a stale list by, and the resolved rows were never fetched to begin with.
    LaunchedEffect(includeResolved) { load() }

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
            reports = loaded,
            isLoading = isLoading,
            error = error,
            includeResolved = includeResolved,
            isBusy = isBusy,
            onSetIncludeResolved = { includeResolved = it },
            // Read-along is where a report leads, exactly as a bookmark does: seeing the sentence
            // is how you work out the spelling you could not catch by ear.
            onOpenReader = if (capabilities.readAlong) {
                { report ->
                    onOpenReader(
                        AppScreen.Reader(
                            chapterId = report.chapterId,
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
            title = labelCase("Delete report"),
            body = "This report will be removed. It is the undo for a mistaken tap, so it only " +
                "ever removes your own.",
            confirmLabel = labelCase("Delete it"),
            onConfirm = {
                confirmDelete = null
                scope.launch {
                    isBusy = true
                    error = null
                    runCatching { repository.deletePronunciationReport(report.id) }
                        .onFailure { error = it.userMessage("Could not delete the report") }
                    isBusy = false
                    // Reload rather than removing locally: the server owns the list, and an admin
                    // working through it in the browser is changing the same rows.
                    load()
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
    onDelete: (PronunciationReport) -> Unit,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (isLoading) {
            ThinProgress(fraction = 1f, modifier = Modifier.fillMaxWidth(), height = 2.dp)
        }
        error?.let { ErrorLine(it) }

        AarisChoiceRow(
            options = listOf(false, true),
            selected = includeResolved,
            label = { showAll -> if (showAll) "ALL" else "OPEN" },
            onSelect = onSetIncludeResolved,
        )

        if (reports.isEmpty()) {
            SectionHeader(kicker = "PR", title = "Nothing reported")
            EmptyCard(
                if (includeResolved) {
                    "Nothing has been reported from this account yet. Tap SAID WRONG in the " +
                        "player, or the flag in the car, the moment you hear a name mangled."
                } else {
                    "No open reports. Anything you filed has been dealt with in the browser."
                },
            )
        } else {
            SectionHeader(
                kicker = "PR",
                title = if (reports.size == 1) "1 report" else "${reports.size} reports",
            )
            reports.forEach { report ->
                PronunciationReportCard(
                    report = report,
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
            shape = RectangleShape,
        ) {
            Text(labelCase("Refresh"))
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
private fun PronunciationReportCard(
    report: PronunciationReport,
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
                report.chapterNumber?.let { AarisTag(text = "CH ${chapterNumberLabel(it)}") }
                // Only ever an admin's doing, from the web. Worth saying, because "it stopped
                // being wrong" and "nobody has looked at this" are different answers.
                if (report.resolved) {
                    AarisTag(text = labelCase("Resolved"), color = AarisColor.Accent)
                }
            }
            report.note?.let { MetaText(text = it, color = AarisColor.Dim) }
            if (onDelete != null) {
                TextButton(onClick = onDelete) {
                    Text(labelCase("Delete"), color = AarisColor.Danger)
                }
            }
        }
    }
}

/**
 * The cross-library Up Next queue — the first place in the app it can actually be looked at.
 *
 * The queue has been writable since 0.11.0 and readable nowhere: **Play next** and **Add to queue**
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
    repository: TtsRoadRepository,
    playbackController: PlaybackController,
    onOpenPlayer: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    var queue by remember { mutableStateOf<QueueResponse?>(null) }
    var unsupported by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var isBusy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var dragIndex by remember { mutableStateOf(-1) }
    var dragOffset by remember { mutableStateOf(0f) }

    fun load() {
        scope.launch {
            isLoading = true
            error = null
            runCatching { repository.queue() }
                // Null is not an empty queue: this server has no cross-library queue at all, and
                // the answer to that is a sentence rather than an empty list.
                .onSuccess { loaded ->
                    unsupported = loaded == null
                    queue = loaded
                }
                .onFailure { error = it.userMessage("Could not load the queue") }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    /**
     * Run one mutation and adopt the queue it answers with.
     *
     * The mutation endpoints return the new state, so this is a write and a read in one round trip.
     * A failure leaves the list exactly as it was and says so — nothing here is applied optimistically,
     * because a queue that shows a move the server refused is worse than one that shows nothing yet.
     */
    fun mutate(action: suspend () -> QueueAdvanceResponse?) {
        scope.launch {
            isBusy = true
            error = null
            runCatching { action() }
                .onSuccess { response ->
                    if (response == null) {
                        unsupported = true
                    } else {
                        queue = queue?.copy(items = response.items, total = response.total)
                            ?: QueueResponse(items = response.items, total = response.total)
                    }
                }
                .onFailure { error = it.userMessage("Could not change the queue") }
            isBusy = false
        }
    }

    /**
     * Play [item] as part of its own fiction, not as a lone chapter.
     *
     * Tapping a queued chapter should behave like tapping it anywhere else in the app — with
     * next/previous, auto-advance and a jump-to-chapter list — so this loads the fiction the way
     * the fiction screen does. The row stays on the queue: taking it off is what `advance` is for,
     * and that is the car's job, not a decision to make on someone's behalf because they looked.
     */
    fun play(item: QueueItem) {
        scope.launch {
            isBusy = true
            error = null
            runCatching {
                val response = repository.chapters(item.fictionId, playableOnly = true)
                check(playbackController.playQueue(
                    chapters = response.chapters,
                    startChapterId = item.chapterId,
                    fiction = response.fiction,
                )) { "That chapter is no longer available." }
            }
                .onSuccess { onOpenPlayer() }
                .onFailure { error = it.userMessage("Could not play that chapter") }
            isBusy = false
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

        else -> Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (unsupported) {
                SectionHeader(kicker = "Q", title = "Not available")
                EmptyCard(
                    "This server has no cross-library queue. Ask whoever set up your server to update it to line chapters " +
                        "up across books.",
                )
                return@Column
            }

            if (isLoading || isBusy) {
                ThinProgress(fraction = 1f, modifier = Modifier.fillMaxWidth(), height = 2.dp)
            }
            error?.let { ErrorLine(it) }

            val items = loaded?.items.orEmpty()
            if (items.isEmpty()) {
                SectionHeader(kicker = "Q", title = "Nothing queued")
                EmptyCard(
                    "Long-press a chapter and choose PLAY NEXT or ADD TO QUEUE. The queue is " +
                        "shared with the browser and with Android Auto's Up Next.",
                )
            } else {
                SectionHeader(
                    kicker = "Q",
                    title = if (items.size == 1) "1 queued" else "${items.size} queued",
                )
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
                        dragHandle = Modifier.pointerInput(items.map { it.id }, isBusy) {
                            if (isBusy) return@pointerInput
                            detectDragGestures(
                                onDragStart = { dragIndex = index; dragOffset = 0f },
                                onDrag = { change, delta ->
                                    change.consume()
                                    dragOffset += delta.y
                                },
                                onDragEnd = {
                                    val offset = endDrag()
                                    if (offset != 0) mutate { repository.reorderQueue(items.moveItem(index, offset)) }
                                },
                                onDragCancel = { endDrag() },
                            )
                        },
                        item = item,
                        position = index + 1,
                        // The ends of the list have nowhere to go, and a disabled arrow says that
                        // more honestly than one that silently does nothing.
                        onMoveUp = { mutate { repository.reorderQueue(items.moveItem(index, -1)) } }
                            .takeIf { index > 0 && !isBusy },
                        onMoveDown = {
                            mutate { repository.reorderQueue(items.moveItem(index, 1)) }
                        }.takeIf { index < items.lastIndex && !isBusy },
                        onRemove = { mutate { repository.removeFromQueue(listOf(item.id)) } }
                            .takeIf { !isBusy },
                        onPlay = { play(item) }.takeIf { !isBusy },
                    )
                }
            }

            // What happens at the end of the list, next to the list it is about — the same place
            // the web drawer puts it. It is an account preference and the server acts on it inside
            // `advance`, so this writes and re-reads rather than keeping a local copy.
            QueueWhenEmptyCard(
                value = sanitizeQueueWhenEmpty(loaded?.whenEmpty),
                enabled = !isBusy && capabilities.queue,
                onSelect = { choice ->
                    // Optimistic here and nowhere else on this screen, deliberately: the value is
                    // this account's own setting rather than shared list state, and a chip that
                    // does not move until a round trip finishes reads as broken.
                    queue = loaded?.copy(whenEmpty = choice) ?: QueueResponse(whenEmpty = choice)
                    scope.launch {
                        if (!repository.setQueueWhenEmpty(choice)) {
                            error = "Could not save that setting"
                            load()
                        }
                    }
                },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = ::load,
                    enabled = !isLoading && !isBusy,
                    shape = RectangleShape,
                ) {
                    Text(labelCase("Refresh"))
                }
                if (items.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        enabled = !isBusy,
                        shape = RectangleShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = AarisColor.Danger,
                        ),
                    ) {
                        Text(labelCase("Clear queue"))
                    }
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = labelCase("Clear queue"),
            body = "Every queued chapter is removed, here and in the browser. Nothing is deleted " +
                "and no progress is lost — only the order you lined them up in.",
            confirmLabel = labelCase("Clear it"),
            onConfirm = {
                confirmClear = false
                mutate { repository.clearQueue() }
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
    if (index !in indices || target !in indices) return map { it.id }
    val ids = map { it.id }.toMutableList()
    ids.add(target, ids.removeAt(index))
    return ids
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
                .then(if (onPlay != null) Modifier.clickable(onClick = onPlay) else Modifier)
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                if (dragHandle != null) {
                    // The arrows below stay as the non-gesture way to reorder (TalkBack, switch access).
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
                            .semantics { contentDescription = "Drag to reorder" }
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
                        item.audioDuration?.let { formatDuration((it * 1000).toLong()) },
                        "Played".takeIf { item.isPlayed },
                    ).joinToString("  ·  ")
                    if (meta.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(text = meta, color = AarisColor.Dim, maxLines = 2)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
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
                text = "Stop is the safe answer: waking to an unrelated book is a surprise. " +
                    "Keep going picks the oldest chapter you have not played. " +
                    PreferenceScope.account(true),
                color = AarisColor.Dim,
            )
            AarisChoiceRow(
                options = listOf(QueueWhenEmptyStop, QueueWhenEmptyContinue),
                selected = value,
                label = { if (it == QueueWhenEmptyContinue) "KEEP GOING" else "STOP" },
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
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    // Servers older than the devices endpoints answer 404; that is a missing feature, not a fault.
    var unsupported by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var confirmRevoke by remember { mutableStateOf<DeviceSession?>(null) }
    var confirmRevokeOthers by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            isLoading = true
            error = null
            runCatching { repository.devices() }
                .onSuccess { loaded ->
                    unsupported = loaded == null
                    devices = loaded
                }
                .onFailure { error = it.userMessage("Could not load device sessions") }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    /** Run a revoke, then reload — the server decides what survived, so never guess locally. */
    fun revoke(action: suspend () -> Boolean) {
        scope.launch {
            isBusy = true
            error = null
            runCatching { action() }
                .onSuccess { supported -> if (!supported) unsupported = true }
                .onFailure { error = it.userMessage("Could not revoke the session") }
            isBusy = false
            load()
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (unsupported) {
                    SectionHeader(kicker = "DEV", title = "Not available")
                    EmptyCard(
                        "This server is older than the device-session API. Ask whoever set up your server to update it to " +
                            "manage sign-ins from here.",
                    )
                } else {
                    if (isLoading) {
                        ThinProgress(fraction = 1f, modifier = Modifier.fillMaxWidth(), height = 2.dp)
                    }
                    error?.let { ErrorLine(it) }

                    SectionHeader(kicker = "01", title = "This device")
                    val current = loaded.orEmpty().firstOrNull { it.isCurrent(session) }
                    if (current == null) {
                        EmptyCard("This session is not in the list yet")
                    } else {
                        DeviceCard(device = current, isCurrent = true, onRevoke = null)
                    }

                    SectionHeader(kicker = "02", title = "Other sessions")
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
                            shape = RectangleShape,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (isBusy) labelCase("Working") else labelCase("Sign out all other devices"))
                        }
                    }

                    OutlinedButton(
                        onClick = ::load,
                        enabled = !isLoading && !isBusy,
                        shape = RectangleShape,
                    ) {
                        Text(labelCase("Refresh"))
                    }
                }
            }
        }
    }

    confirmRevoke?.let { device ->
        ConfirmDialog(
            title = labelCase("Sign out device"),
            body = "${device.resolvedName} will need to sign in again. Anything playing on it stops.",
            confirmLabel = labelCase("Sign it out"),
            onConfirm = {
                confirmRevoke = null
                revoke { repository.revokeDevice(device.id) }
            },
            onDismiss = { confirmRevoke = null },
        )
    }

    if (confirmRevokeOthers) {
        ConfirmDialog(
            title = labelCase("Sign out others"),
            body = "Every other signed-in device will need to sign in again. This device stays " +
                "signed in.",
            confirmLabel = labelCase("Sign them out"),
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
                    shape = RectangleShape,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AarisColor.Danger),
                ) {
                    Text(labelCase("Sign out"))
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

/** Square, orange-accented confirmation for the two irreversible actions on the devices screen. */
@Composable
internal fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AarisColor.BgRaise,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { MetaText(text = body, color = AarisColor.Muted) },
        confirmButton = {
            Button(onClick = onConfirm, shape = RectangleShape) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(labelCase("Cancel")) }
        },
    )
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
 * The mini player's cover and titles, which open the full player. It carries a click label (#358)
 * because nothing on it looks like a control: without one TalkBack read the chapter title and a
 * bare "double tap to activate", with no hint that it leads anywhere.
 */
@Composable
internal fun MiniPlayerTitle(
    state: PlayerUiState,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.clickable(
            onClickLabel = "Open player",
            role = Role.Button,
            onClick = onExpand,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverThumb(
            imageUrl = state.coverImageUrl,
            fallback = state.fictionTitle ?: state.title,
            size = 46,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = state.title,
                style = MaterialTheme.typography.titleMedium,
                color = AarisColor.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            state.fictionTitle?.let {
                MetaText(text = it, color = AarisColor.Dim)
            }
        }
    }
}

/**
 * Persistent bottom bar (Audible-style): playback keeps its place in the UI while the user
 * browses. Tapping the track info expands to the full player.
 */
@Composable
private fun MiniPlayerBar(
    state: PlayerUiState,
    playbackController: PlaybackController,
    skipIntervalMs: Long,
    onExpand: () -> Unit,
    onOpenGapBook: (() -> Unit)?,
) {
    val fraction = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AarisColor.BgRaise),
    ) {
        HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
        ThinProgress(fraction = fraction, modifier = Modifier.fillMaxWidth(), height = 2.dp)
        // The mini bar is the only player surface visible on the library and fiction screens, so a
        // stream that died has to be visible from here too — otherwise playback just looks stopped.
        state.error?.takeUnless { state.offlineGapChapterId != null && onOpenGapBook == null }?.let { message ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AarisColor.BgHover)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetaText(
                    text = message,
                    color = AarisColor.Danger,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onOpenGapBook ?: playbackController::retry) {
                    Text(labelCase(if (onOpenGapBook != null) "Open book" else "Retry"))
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniPlayerTitle(state = state, onExpand = onExpand, modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.width(12.dp))
            TransportIconButton(
                icon = skipBackIcon(skipIntervalMs),
                contentDescription = "Back ${formatSkipInterval(skipIntervalMs)}",
                enabled = state.hasMedia,
                size = 42.dp,
            ) { playbackController.skipBy(-skipIntervalMs) }
            Spacer(modifier = Modifier.width(8.dp))
            TransportIconButton(
                icon = if (state.isPlaying) ImageVector.vectorResource(R.drawable.ic_pause) else Icons.Default.PlayArrow,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                enabled = state.hasMedia,
                size = 42.dp,
                filled = true,
            ) { playbackController.togglePlayPause() }
        }
    }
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
    AarisCard {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetaText(
                    text = message,
                    color = AarisColor.Danger,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry) { Text(labelCase(actionLabel)) }
            }
            ErrorDetails(details = details, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

/** Square AARIS transport control: outlined by default, accent-filled for the primary action. */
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
    // measures under 48 dp; the inner one is the square that gets drawn. Previously they were the
    // same box, so a 36 dp chapter-row action had a 36 dp target — and its neighbours are Play and
    // Mark played, where a near miss does something rather than nothing.
    Box(
        modifier = Modifier
            .sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button)
            // On the node that takes the tap, not on the glyph inside it: TalkBack should land on
            // the thing that is actually pressable and announce it as a button.
            .semantics { contentDescription?.let { this.contentDescription = it } },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .background(
                    when {
                        filled && enabled -> AarisColor.Accent
                        filled -> AarisColor.Line
                        else -> AarisColor.BgRaise
                    },
                )
                .let { if (filled) it else it.border(1.dp, transportOutline(enabled)) },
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

/** Fraction of the chapter already listened to, for progress-on-artwork. */
private fun listenedFraction(chapter: ChapterSummary): Float {
    val duration = chapter.audioDuration ?: return 0f
    if (duration <= 0.0) return 0f
    return (chapter.resolvedPositionSeconds / duration).toFloat().coerceIn(0f, 1f)
}

/**
 * Netflix-style billboard for the most recent in-progress chapter: large cover, gradient panel,
 * one prominent resume action.
 *
 * 196 dp is a floor, not a size (#354). At 200 % font the title, fiction line and RESUME button
 * need about 250 dp, and a fixed height cut the button off. The details column decides the height;
 * the cover is drawn behind it with [Modifier.matchParentSize], so it stretches to whatever that
 * turns out to be and crops rather than leaving a gap.
 */
@Composable
internal fun ContinueHero(
    chapter: ChapterSummary,
    fiction: FictionSummary?,
    onOpenFiction: () -> Unit,
    onResume: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, AarisColor.Line)
            .background(Brush.horizontalGradient(listOf(AarisColor.BgHover, AarisColor.Bg)))
            .clickable(enabled = fiction != null, onClick = onOpenFiction),
    ) {
        Box(modifier = Modifier.matchParentSize()) {
            CoverFill(
                imageUrl = fiction?.coverImageUrl ?: chapter.resolvedCoverUrl,
                fallback = fiction?.title ?: chapter.resolvedFictionTitle ?: chapter.resolvedTitle,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(ContinueHeroCoverWidth),
                bordered = false,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ContinueHeroMinHeight)
                .padding(start = ContinueHeroCoverWidth)
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = chapter.resolvedTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                (fiction?.title ?: chapter.resolvedFictionTitle)?.let {
                    Spacer(modifier = Modifier.height(4.dp))
                    MetaText(text = it)
                }
            }
            Column {
                Spacer(modifier = Modifier.height(12.dp))
                ThinProgress(fraction = listenedFraction(chapter), modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(12.dp))
                // Wraps rather than squeezes: at a large font the time left goes under the button
                // instead of pushing it narrower than its label.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onResume,
                        enabled = chapter.audio != null,
                        shape = RectangleShape,
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (chapter.startPositionSeconds > 0.0) labelCase("Resume") else labelCase("Play"))
                    }
                    // A replay starts at the beginning, even if the last save was at the very end.
                    val remaining = chapter.playback?.remainingLabel
                        ?.takeIf { chapter.startPositionSeconds > 0.0 || chapter.resolvedPositionSeconds == 0.0 }
                    (remaining?.let { "$it left" } ?: chapter.audioDurationLabel)
                        ?.let { MetaText(text = it, color = AarisColor.Dim) }
                }
            }
        }
    }
}

private val ContinueHeroMinHeight = 196.dp

/** The 2:3 cover the hero always had at its old fixed 196 dp height. */
private val ContinueHeroCoverWidth = ContinueHeroMinHeight * 2f / 3f

@Composable
private fun HorizontalChapterRail(
    chapters: List<ChapterSummary>,
    fictionForChapter: (ChapterSummary) -> FictionSummary?,
    keyPrefix: String,
    onOpenFiction: (FictionSummary) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(
            chapters,
            key = { index, chapter -> "$keyPrefix-${chapter.resolvedChapterId}-${chapter.resolvedFictionId}-$index" },
        ) { _, chapter ->
            val fiction = fictionForChapter(chapter)
            ChapterTile(
                chapter = chapter,
                fiction = fiction,
                onOpenFiction = { fiction?.let(onOpenFiction) },
            )
        }
    }
}

@Composable
private fun HorizontalFictionRail(
    fictions: List<FictionSummary>,
    onOpenFiction: (FictionSummary) -> Unit,
    state: LazyListState = rememberLazyListState(),
) {
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(fictions, key = { index, fiction -> "fiction-${fiction.id}-$index" }) { _, fiction ->
            FictionTile(fiction = fiction, onClick = { onOpenFiction(fiction) })
        }
    }
}

/**
 * Cover-forward rail tile (Netflix-style): the art carries the tile, listening progress is drawn
 * directly on it, and the whole tile is the tap target — no inline PLAY button.
 */
@Composable
internal fun ChapterTile(
    chapter: ChapterSummary,
    fiction: FictionSummary?,
    onOpenFiction: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(148.dp)
            .clickable(enabled = fiction != null, role = Role.Button, onClick = onOpenFiction),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .border(1.dp, AarisColor.Line),
        ) {
            CoverFill(
                imageUrl = fiction?.coverImageUrl ?: chapter.resolvedCoverUrl,
                fallback = fiction?.title ?: chapter.resolvedFictionTitle ?: chapter.resolvedTitle,
                modifier = Modifier.fillMaxSize(),
                bordered = false,
            )
            ThinProgress(
                fraction = listenedFraction(chapter),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = chapter.resolvedTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            // Two lines, so a large font still shows more than the first word or two (#354).
            // Always two, so the meta lines of neighbouring tiles in a rail stay level.
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        MetaText(
            text = listOfNotNull(
                fiction?.title ?: chapter.resolvedFictionTitle,
                chapter.playback?.remainingLabel?.let { "$it left" },
            ).joinToString("  ·  ").ifBlank { chapter.audioDurationLabel.orEmpty() },
            color = AarisColor.Dim,
        )
    }
}

@Composable
private fun FictionTile(fiction: FictionSummary, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(140.dp)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .border(1.dp, AarisColor.Line),
        ) {
            CoverFill(
                imageUrl = fiction.coverImageUrl,
                fallback = fiction.title,
                modifier = Modifier.fillMaxSize(),
                bordered = false,
            )
            ThinProgress(
                fraction = fiction.readyFraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = fiction.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            // Two lines, so a large font still shows more than the first word or two (#354).
            // Always two, so the meta lines of neighbouring tiles in a rail stay level.
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        MetaText(
            text = listOfNotNull(
                fiction.author?.takeIf { it.isNotBlank() },
                "${fiction.doneChapters}/${fiction.totalChapters}",
            ).joinToString("  ·  "),
            color = AarisColor.Dim,
            modifier = Modifier.semantics {
                contentDescription = spokenTileMeta(fiction.author, fiction.doneChapters, fiction.totalChapters)
            },
        )
    }
}

/** "Ada, 3 of 40 chapters ready" — the tile's meta line without "3/40", which is read literally. */
internal fun spokenTileMeta(author: String?, done: Int, total: Int): String =
    listOfNotNull(author?.takeIf { it.isNotBlank() }, "$done of $total chapters ready").joinToString(", ")

/**
 * Flat chapter list row (Audible-style): the row itself is the play target, the trailing check
 * toggles played state, and unplayable chapters surface their pipeline status as a tag. A long
 * press opens the bulk mark-played actions where [onLongPress] is supplied.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChapterRow(
    chapter: ChapterSummary,
    fiction: FictionSummary?,
    onPlay: () -> Unit,
    onMarkPlayed: ((Boolean) -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onOpenReader: (() -> Unit)? = null,
    isCurrent: Boolean = false,
    download: ChapterDownload? = null,
    onToggleDownload: (() -> Unit)? = null,
    /**
     * The audio on disk is not the audio the server has any more (#109) — the chapter was
     * re-converted, retagged or re-narrated after it was downloaded.
     */
    isStale: Boolean = false,
) {
    val playable = chapter.audio != null
    val isPlayed = chapter.resolvedIsPlayed
    Column {
        ChapterRowLayout(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (isCurrent) AarisColor.BgHover else Color.Transparent)
                .combinedClickable(
                    enabled = playable || onLongPress != null,
                    onClick = { if (playable) onPlay() },
                    // Named, so TalkBack says what holding the row opens instead of a generic
                    // "double tap and hold to long press" (#356).
                    onLongClickLabel = onLongPress?.let { ChapterActionsLabel },
                    onLongClick = onLongPress,
                )
                .padding(horizontal = 4.dp, vertical = 10.dp),
            details = {
                MetaText(
                    text = chapterNumberLabel(chapter),
                    color = if (isCurrent) AarisColor.Accent else AarisColor.Dim,
                    modifier = Modifier.width(44.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chapter.resolvedTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (playable) AarisColor.Ink else AarisColor.Dim,
                        // Two lines: at 200 % font one line held barely a word of the title (#354).
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        chapter.audioDurationLabel,
                        chapter.playback?.remainingLabel?.let { "$it left" }
                            ?: chapter.resumeTimeLabel?.let { "$it in" },
                        downloadMetaLabel(download, isStale),
                    ).joinToString("  ·  ")
                    if (meta.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(
                            text = meta,
                            // "Offline" earns the green; "Outdated copy" must not wear it. A stale
                            // download is still available offline, so the same branch would otherwise
                            // colour a warning as a success (#109).
                            color = when {
                                download?.state?.isAvailableOffline != true -> AarisColor.Dim
                                isStale -> AarisColor.Warning
                                else -> AarisColor.Ok
                            },
                        )
                    }
                    // Why it cannot be played, in a listener's words, with the pipeline's own words and
                    // the server's message one tap away (#488). A list of rows reading "FAILED" and
                    // nothing else is what #106 was filed about; the server's message is still how an
                    // admin tells a locked chapter from a broken one, it just no longer greets everyone.
                    chapter.statusSentence?.let { sentence ->
                        Spacer(modifier = Modifier.height(2.dp))
                        MetaText(
                            text = sentence,
                            color = if (chapter.hasError) AarisColor.Danger else AarisColor.Dim,
                            maxLines = 2,
                        )
                        ErrorDetails(details = chapter.statusDetail)
                    }
                }
            },
        ) {
            // Offered even for a chapter with no audio yet: the text is worth reading on its own.
            onOpenReader?.let { open ->
                TransportIconButton(
                    icon = ImageVector.vectorResource(R.drawable.ic_article),
                    contentDescription = "Read along",
                    enabled = true,
                    size = 36.dp,
                ) { open() }
            }
            if (!playable) {
                AarisTag(
                    text = chapter.statusLabel,
                    color = if (chapter.hasError) AarisColor.Danger else AarisColor.Muted,
                )
            } else {
                onToggleDownload?.let { toggle ->
                    val state = download?.state ?: ChapterDownloadState.None
                    TransportIconButton(
                        icon = downloadIcon(state),
                        contentDescription = downloadAction(state),
                        enabled = state != ChapterDownloadState.Removing,
                        size = 36.dp,
                        filled = state.isAvailableOffline,
                        onClick = toggle,
                    )
                }
                onMarkPlayed?.let { mark ->
                    TransportIconButton(
                        icon = Icons.Default.Check,
                        contentDescription = if (isPlayed) "Mark unplayed" else "Mark played",
                        enabled = true,
                        size = 36.dp,
                        filled = isPlayed,
                    ) { mark(!isPlayed) }
                }
                TransportIconButton(
                    icon = Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    enabled = true,
                    size = 36.dp,
                ) { onPlay() }
            }
            // The same sheet the long press opens, as something that can be seen and tapped (#356):
            // "Play next", "Add to queue", "Mark all previous" and "Convert again" were reachable
            // only by a gesture nothing on the row advertised. Unbordered, because it is secondary
            // to Play. The named long press also reaches the sheet on the smallest phones.
            val roomForOverflow = LocalConfiguration.current.screenWidthDp >= ChapterOverflowMinScreenWidthDp
            onLongPress?.takeIf { roomForOverflow }?.let { openActions ->
                Box(
                    modifier = Modifier
                        .sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
                        .clickable(role = Role.Button, onClick = openActions)
                        .semantics { contentDescription = ChapterActionsLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = null,
                        tint = AarisColor.Muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = AarisColor.LineSoft)
    }
}

/** What the chapter row's long press and its ⋮ button both open. */
/**
 * How often a fiction screen pulls its chapters while any of them is still being converted (#562).
 * A conversion takes a minute or more, so half a minute shows each one finishing without asking
 * the server for much: with delta sync a pull is only the rows that moved.
 */
private const val ConvertingChaptersRefreshMs = 30_000L

/** How often the book screen asks how far a read-before-narrating download has got. */
private const val ImportScanPollMs = 5_000L

private const val ChapterActionsLabel = "Chapter actions"

/** Use the named long press alone on compact screens. */
private const val ChapterOverflowMinScreenWidthDp = 360

private fun chapterNumberLabel(chapter: ChapterSummary): String =
    chapter.displayNumber?.let(::chapterNumberLabel) ?: "—"

/**
 * "12" rather than "12.0", but "12.5" kept — chapter numbers are not always whole.
 *
 * Delegates rather than reimplementing: the find-a-chapter field matches against the same text, and
 * typing what a row shows has to find that row.
 */
private fun chapterNumberLabel(number: Double): String = chapterNumberText(number).orEmpty()

/** The row's download button. Its icon is the *action*, not the state — except when there is none. */
@Composable
private fun downloadIcon(state: ChapterDownloadState): ImageVector = when (state) {
    ChapterDownloadState.None -> ImageVector.vectorResource(R.drawable.ic_download)
    ChapterDownloadState.Downloaded -> ImageVector.vectorResource(R.drawable.ic_download_done)
    ChapterDownloadState.Failed -> Icons.Default.Refresh
    // Queued, Downloading and Removing all resolve to "stop what is happening".
    else -> Icons.Default.Close
}

private fun downloadAction(state: ChapterDownloadState): String = when (state) {
    ChapterDownloadState.None -> "Download for offline"
    ChapterDownloadState.Downloaded -> "Delete download"
    ChapterDownloadState.Failed -> "Retry download"
    ChapterDownloadState.Removing -> "Deleting download"
    else -> "Cancel download"
}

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
private fun FictionBookmarksSection(
    bookmarks: List<Bookmark>,
    onOpen: ((Bookmark) -> Unit)?,
) {
    var expanded by rememberSaveable(bookmarks.size) { mutableStateOf(false) }
    val shown = if (expanded) bookmarks else bookmarks.take(FictionBookmarkPreviewCount)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            kicker = "BM",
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
                }
            }
        }
        if (bookmarks.size > FictionBookmarkPreviewCount) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) labelCase("Show fewer") else "SHOW ALL ${bookmarks.size}")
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
            MetaText(
                text = if (count == 1) {
                    "// 1 downloaded chapter is out of date"
                } else {
                    "// $count downloaded chapters are out of date"
                },
                color = AarisColor.Warning,
            )
            MetaText(
                text = "The audio was re-made on the server after you downloaded it — a new voice, " +
                    "new tags, or a text rule that changed how it reads. What is on the phone still " +
                    "plays; it is just no longer what the server would play.",
                color = AarisColor.Dim,
            )
            OutlinedButton(onClick = onUpdateAll, shape = RectangleShape) {
                Text(if (count == 1) labelCase("Download it again") else labelCase("Download them again"))
            }
        }
    }
}

/** Download status folded into the row's meta line, so it costs no extra vertical space. */
private fun downloadMetaLabel(
    download: ChapterDownload?,
    isStale: Boolean = false,
): String? = when (download?.state) {
    null, ChapterDownloadState.None -> null
    // "Offline" is a promise that this plays without the server. That stays true for a stale
    // download, and stops being the useful thing to say — what plays is the old narration (#109).
    ChapterDownloadState.Downloaded -> if (isStale) "Outdated copy" else "Offline"
    ChapterDownloadState.Queued -> "Queued"
    ChapterDownloadState.Downloading -> "Downloading ${download.percent}%"
    ChapterDownloadState.Failed -> "Download failed"
    ChapterDownloadState.Removing -> "Deleting"
}

@Composable
internal fun FictionsScreen(
    padding: PaddingValues,
    repository: TtsRoadRepository,
    isAdmin: Boolean = false,
    onOpenFiction: (FictionSummary) -> Unit,
    onOpenReader: (AppScreen.Reader) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cache = remember { ServiceLocator.libraryCache(context) }
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    val capabilitiesResolved by repository.currentCapabilitiesResolved.collectAsStateWithLifecycle()
    // Browse means *everything on the server* once the server has per-user libraries — that is what
    // makes this the screen a fiction gets followed from. Without them there is only one list, and
    // browsing the shelf is browsing the server.
    val browseAll = capabilities.follows
    val state by (if (browseAll) cache.browseAll else cache.library)
        .collectAsStateWithLifecycle()
    // Server search is a *second* path, never a replacement. The local filter below is instant and
    // works offline; this one can match narration text, which the local filter structurally cannot.
    var serverResults by remember { mutableStateOf<SearchResponse?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var searchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun clearSearch() {
        searchJob?.cancel()
        searchJob = null
        isSearching = false
        serverResults = null
        searchError = null
    }
    // Saveable so the browse position and filter survive a trip into a fiction and back. The text
    // stays session state, unlike the three settings below it: a search is a question being asked
    // now, and restoring last week's would open browse onto a near-empty grid with no visible cause.
    var query by rememberSaveable { mutableStateOf("") }
    // Order, tags and scope are *stored* rather than remembered, which is what the web console has
    // always done with the same three (localStorage, `ttsroadInitLibraryControls`). See
    // BrowsePreferences for why rememberSaveable was not enough.
    val browsePrefs = remember { ServiceLocator.browsePreferences(context) }
    // `loaded`, not `settings`: it already holds the stored order when this screen comes back from
    // a book, so the grid is never laid out in the default order first (#560).
    val loadedSettings by browsePrefs.loaded.collectAsStateWithLifecycle()
    val settings = loadedSettings ?: BrowseSettings()
    var sortSheetOpen by rememberSaveable { mutableStateOf(false) }
    var tagSheetOpen by rememberSaveable { mutableStateOf(false) }
    var sourceSheetOpen by rememberSaveable { mutableStateOf(false) }
    // Hoisted so the browse position survives the round trip into a fiction, alongside the
    // SaveableStateProvider keyed per back-stack entry. `appliedBrowseSort` makes a real shared
    // preference change reset it without treating that round trip as one.
    val gridState = rememberLazyGridState()
    var appliedBrowseSort by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(loadedSettings?.sort) {
        val next = loadedSettings?.sort?.name ?: return@LaunchedEffect
        if (appliedBrowseSort != null && appliedBrowseSort != next) gridState.scrollToItem(0)
        appliedBrowseSort = next
    }

    // A shared link is taken by the add section, which is the grid's first row — bring it into
    // composition, or a browse list scrolled far down would leave the link waiting unseen (#347).
    val sharedLinkWaiting by SharedFictionInbox.pending.collectAsStateWithLifecycle()
    LaunchedEffect(sharedLinkWaiting) {
        if (sharedLinkWaiting != null && gridState.firstVisibleItemIndex > 0) gridState.scrollToItem(0)
    }

    LaunchedEffect(browseAll) {
        if (browseAll) cache.ensureBrowseAll() else cache.ensureLibrary()
    }
    val refresh: () -> Unit = if (browseAll) cache::refreshBrowseAll else cache::refreshLibrary

    val fictions = state.value?.fictions
    when {
        fictions == null && state.isInitialLoad -> LoadingPane(padding)
        fictions == null -> ErrorPane(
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
            val tagChoices = remember(fictions) { fictions.availableTags() }
            val showProgress = remember(fictions) { fictions.any { it.progress != null } }
            // A stored tag that nothing on the shelf carries any more would narrow the grid to
            // nothing with no box on screen to un-tick; see `retainingKnownTags`.
            val activeTags = remember(settings.tags, tagChoices) {
                settings.tags.retainingKnownTags(tagChoices)
            }
            // Scope only means something where the server has per-user libraries. Without them the
            // list *is* the shelf, both tabs would hold it, and the tabs are not drawn — so pinning
            // the scope to ALL here keeps a value stored on a previous server from hiding rows.
            val browseScope = if (browseAll) settings.scope else BrowseScope.All
            val sourceChoices = remember(fictions) { fictions.availableSources() }
            val sourceKeys = remember(sourceChoices) { sourceChoices.map { it.key } }
            // Same guard as the tags, and needed more sharply: a stored source survives signing
            // into a different server, where "Patreon" may name nothing at all.
            val activeSources = remember(settings.sources, sourceKeys) {
                settings.sources.retainingKnownSources(sourceKeys)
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
            LaunchedEffect(settings.sources, sourceKeys, capabilitiesResolved) {
                if (capabilitiesResolved && activeSources != settings.sources) {
                    browsePrefs.setSources(activeSources)
                }
            }
            // Keys are what gets stored and compared; labels are only ever for reading. Resolved
            // from the shelf so a source the server has started naming differently shows its
            // current name rather than whatever it was called when the box was ticked.
            val activeSourceLabels = remember(activeSources, sourceChoices) {
                sourceChoices.filter { it.key in activeSources }.mapTo(mutableSetOf()) { it.label }
            }
            val filtered = remember(fictions, query, activeTags, activeSources, browseScope, settings.sort) {
                fictions.browseView(
                    scope = browseScope,
                    tags = activeTags,
                    sourceKeys = activeSources,
                    query = query,
                    sort = settings.sort,
                )
            }
            RefreshablePane(
                padding = padding,
                isRefreshing = state.isRefreshing,
                error = state.error,
                errorDetails = state.errorDetails,
                onRefresh = refresh,
            ) {
                // One scrolling owner for the whole screen (#100). Everything above the grid used
                // to be eager content in a Column that could not scroll, so a search answering in
                // three groups pushed its own later hits — and the entire catalogue — past the
                // bottom of the window with no way to reach them.
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 158.dp),
                    state = gridState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Adding lives on the browse screen rather than the shelf because this is the
                    // screen that already answers "what is on this server", and a fiction has to
                    // exist here before it can be followed onto a shelf.
                    // Two separate server capabilities, deliberately: a deployment may take JSON
                    // fiction CRUD without accepting file uploads, or the reverse. Either one is
                    // enough to draw the section — it just holds fewer controls (#114).
                    if (isAdmin && (capabilities.fictionManagement || capabilities.epubUpload)) {
                        fullWidthItem(key = "add-fiction") {
                            AddFictionSection(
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
                                    repository.addFiction(url, options)
                                },
                                checkKnown = { url -> repository.knownBook(url) },
                                onUploadEpub = { book, strip -> repository.uploadEpub(book, strip) },
                                onAdded = refresh,
                            )
                        }
                    }
                    // Following is a shelf, not a permission: on a server with per-user libraries
                    // every account can see every fiction, and this tab pair is the only place on
                    // the phone where "mine" and "everything" are visible as a choice rather than
                    // inferred from which screen you happened to open (the web has had it as
                    // `?scope=` on the library page all along).
                    if (browseAll) {
                        fullWidthItem(key = "scope") {
                            BrowseScopeTabs(
                                selected = browseScope,
                                counts = remember(fictions) {
                                    BrowseScope.entries.associateWith(fictions::browseScopeCount)
                                },
                                onSelect = { chosen ->
                                    if (chosen != browseScope) {
                                        scope.launch {
                                            browsePrefs.setScope(chosen)
                                            // The offset that was saved points into the other
                                            // list; keeping it would land the user halfway down a
                                            // grid they have just changed the contents of.
                                            gridState.scrollToItem(0)
                                        }
                                    }
                                },
                            )
                        }
                    }
                    fullWidthItem(key = "filter") {
                        OutlinedTextField(
                            value = query,
                            onValueChange = {
                                query = it
                                clearSearch()
                            },
                            label = { Text(labelCase("Search title, author or tag")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (capabilities.search) {
                        serverSearchSection(
                            query = query,
                            results = serverResults,
                            isSearching = isSearching,
                            error = searchError,
                            onSearch = {
                                val term = query
                                clearSearch()
                                isSearching = true
                                searchJob = scope.launch {
                                    try {
                                        val owner = repository.currentSession()
                                        val result = runCatching { repository.search(term) }
                                        if (term == query && owner.isSameSession(repository.currentSession()) && isActive) {
                                            result.onSuccess { serverResults = it }
                                                .onFailure {
                                                    if (it is CancellationException) throw it
                                                    searchError = it.userMessage("Search failed")
                                                }
                                        }
                                    } finally {
                                        if (isActive) isSearching = false
                                    }
                                }
                            },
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
                                            ),
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                        )
                    }
                    // The one landmark on a screen that is otherwise a wall of covers, and the
                    // only place the filter reports what it did: "12 OF 240" is the difference
                    // between a search that found little and a shelf that holds little.
                    fullWidthItem(key = "results") {
                        SectionHeader(
                            kicker = "ALL",
                            title = when {
                                filtered.size == fictions.size && fictions.size == 1 -> "1 book"
                                filtered.size == fictions.size -> "${fictions.size} books"
                                else -> "${filtered.size} of ${fictions.size}"
                            },
                            // The order lives in the header's own action rather than in another
                            // full-width button (#159): the header already states what the list
                            // holds, and how it is arranged is the same sentence. The label is the
                            // current order, so the grid never has to be read to find out.
                            actionLabel = settings.sort.label,
                            onAction = { sortSheetOpen = true },
                        )
                    }
                    // Tags are the one filter the phone did not have and the web always did, and
                    // they are a row of their own rather than a third control crammed into the
                    // header: the header states what the list holds and how it is ordered, and
                    // "which of these am I looking at" is a different sentence.
                    if (tagChoices.isNotEmpty()) {
                        fullWidthItem(key = "tags") {
                            TagFilterBar(
                                active = activeTags,
                                onOpen = { tagSheetOpen = true },
                                onClear = { scope.launch { browsePrefs.setTags(emptySet()) } },
                            )
                        }
                    }
                    // Only worth drawing when there is a choice to make. A shelf entirely from one
                    // site would get a control that cannot narrow anything, which is how the web
                    // console treats it too (`all_sources | length > 1`).
                    if (sourceChoices.size > 1) {
                        fullWidthItem(key = "sources") {
                            SourceFilterBar(
                                active = activeSourceLabels,
                                onOpen = { sourceSheetOpen = true },
                                onClear = { scope.launch { browsePrefs.setSources(emptySet()) } },
                            )
                        }
                    }
                    if (query.isNotEmpty() || activeTags.isNotEmpty() || activeSources.isNotEmpty()) {
                        fullWidthItem(key = "reset-filters") {
                            TextButton(
                                onClick = {
                                    query = ""
                                    clearSearch()
                                    scope.launch {
                                        browsePrefs.clearFilters()
                                        gridState.scrollToItem(0)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
                            ) { Text(labelCase("Reset filters")) }
                        }
                    }
                    if (filtered.isEmpty()) {
                        fullWidthItem(key = "empty") {
                            EmptyCard(browseEmptyMessage(query, activeTags, browseScope, activeSourceLabels))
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
                                        browsePrefs.setTags(setOf(tag))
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
            if (tagSheetOpen) {
                TagFilterSheet(
                    tags = tagChoices,
                    selected = activeTags,
                    onToggle = { tag ->
                        val next = if (tag in activeTags) activeTags - tag else activeTags + tag
                        scope.launch { browsePrefs.setTags(next) }
                    },
                    onClear = { scope.launch { browsePrefs.setTags(emptySet()) } },
                    onDismiss = { tagSheetOpen = false },
                )
            }
            if (sourceSheetOpen) {
                SourceFilterSheet(
                    sources = sourceChoices,
                    selected = activeSources,
                    onToggle = { option -> scope.launch { browsePrefs.toggleSource(option.key) } },
                    onClear = { scope.launch { browsePrefs.setSources(emptySet()) } },
                    onDismiss = { sourceSheetOpen = false },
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
        MetaText(
            text = "// Sort by",
            color = AarisColor.Accent,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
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
                        .clickable { onSelect(option) }
                        .semantics { this.selected = isSelected }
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
                        MetaText(text = "In use", color = AarisColor.Accent)
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

/**
 * FOLLOWING / ALL, the shelf-versus-server split the web console has had as `?scope=` all along.
 *
 * Tabs rather than a switch or a filter chip because the two lists are peers — neither is a
 * narrowed version of the other in the user's head, even though one is a subset — and because a
 * tab bar is the one control that can carry both counts without a legend. The counts are over the
 * unfiltered list, so they say what the tab *switches to* rather than what is currently drawn; see
 * [browseScopeCount].
 *
 * Drawn like [PrimaryNavigationBar]: accent rule above the active label, mono uppercase, 48 dp of
 * height. Selection is reported to TalkBack through `Role.Tab` and `selected`, because the accent
 * is colour alone.
 */
@Composable
internal fun BrowseScopeTabs(
    selected: BrowseScope,
    counts: Map<BrowseScope, Int>,
    onSelect: (BrowseScope) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
    ) {
        BrowseScope.entries.forEach { option ->
            val isSelected = option == selected
            // No weighted spacers here either, and for a worse reason than the navigation bar's:
            // these tabs are an item of a LazyVerticalGrid, where the height constraint is
            // unbounded. See PrimaryNavigationBar for what that pattern does.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = MinTouchTargetSize)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelect(option) },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(if (isSelected) AarisColor.Accent else AarisColor.Line),
                )
                MetaText(
                    text = counts[option]?.let { "${option.label}  $it" } ?: option.label,
                    color = if (isSelected) AarisColor.Accent else AarisColor.Muted,
                    maxLines = 1,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        }
    }
}

/**
 * The row that opens a filter (tags, sources) and says whether one is on.
 *
 * The count on the button is the whole reason this is not just an entry in the sort sheet. A
 * filter that is hiding rows has to be visible *while* it hides them — the web puts the same
 * number in a badge on its `<details>` summary — or the next person to open browse sees a short
 * grid and concludes the server lost their books.
 *
 * CLEAR appears only when something is selected, and is a separate control rather than a
 * "deselect all" buried in the sheet: undoing a filter should not cost the two taps of opening the
 * thing that caused it.
 *
 * Tags and sources each get their own bar rather than one merged "filters" control: the two answer
 * different questions — what a book is *about* against where it came *from* — and a reader narrowing
 * by one is rarely narrowing by the other. Sharing the shape means the second one needs no learning.
 */
@Composable
private fun FilterBar(label: String, active: Set<String>, onOpen: () -> Unit, onClear: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextButton(
            onClick = onOpen,
            modifier = Modifier
                .heightIn(min = MinTouchTargetSize)
                .testTag("${label.lowercase()}-filter-open"),
            shape = RectangleShape,
        ) {
            Text(
                text = if (active.isEmpty()) label else "$label ${active.size}",
                color = if (active.isEmpty()) AarisColor.Muted else AarisColor.Accent,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (active.isNotEmpty()) {
            // The selection itself, not just its size: with two on, which two is the question the
            // number cannot answer, and scrolling is cheaper than reopening the sheet to look.
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                active.sorted().forEach { value ->
                    AarisTag(text = value, color = AarisColor.Accent)
                }
            }
            TextButton(
                onClick = onClear,
                modifier = Modifier.heightIn(min = MinTouchTargetSize),
                shape = RectangleShape,
            ) {
                Text(text = labelCase("Clear"), color = AarisColor.Muted, maxLines = 1, softWrap = false)
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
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
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AarisColor.BgRaise) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetaText(
                text = title,
                color = AarisColor.Accent,
                modifier = Modifier.weight(1f),
            )
            if (selected.isNotEmpty()) {
                TextButton(
                    onClick = onClear,
                    modifier = Modifier.heightIn(min = MinTouchTargetSize),
                    shape = RectangleShape,
                ) {
                    Text(text = labelCase("Clear"), color = AarisColor.Muted)
                }
            }
        }
        MetaText(
            text = subtitle,
            color = AarisColor.Muted,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
        )
        var filter by rememberSaveable { mutableStateOf("") }
        if (searchable) {
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                label = { Text(labelCase("Find a tag")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        val matches = if (filter.isBlank()) options else options.filter { label(it).contains(filter.trim(), ignoreCase = true) }
        LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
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
                        text = labelCase(label(option)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isChecked) AarisColor.Accent else AarisColor.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
internal fun TagFilterBar(active: Set<String>, onOpen: () -> Unit, onClear: () -> Unit) =
    FilterBar(label = labelCase("Tags"), active = active, onOpen = onOpen, onClear = onClear)

/** Tags are ANDed: a book carries many, and ticking two means "both". */
@Composable
internal fun TagFilterSheet(
    tags: List<String>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) = FilterSheet(
    title = "// Filter by tag",
    subtitle = "// A book has to carry every tag you tick",
    options = tags,
    searchable = true,
    key = { it },
    label = { it },
    selected = selected,
    onToggle = onToggle,
    onClear = onClear,
    onDismiss = onDismiss,
)

/** Drawn only when the shelf has more than one source, so the all-Royal-Road library never sees it. */
@Composable
internal fun SourceFilterBar(active: Set<String>, onOpen: () -> Unit, onClear: () -> Unit) =
    FilterBar(label = labelCase("Source"), active = active, onOpen = onOpen, onClear = onClear)

/** Sources are ORed: a book has exactly one, so ANDing two would always answer with nothing. */
@Composable
internal fun SourceFilterSheet(
    sources: List<SourceOption>,
    selected: Set<String>,
    onToggle: (SourceOption) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) = FilterSheet(
    title = "// Filter by source",
    subtitle = "// A book comes from one place, so ticking two shows either",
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
    FictionSort.NewChapters -> "When a chapter last arrived; books with none yet last"
    FictionSort.RecentlyListened -> "Your listening, newest first; never heard last"
    FictionSort.RecentlyAdded -> "When the server started tracking it"
    FictionSort.Author -> "Books with no author last"
    FictionSort.MostLeft -> "Absolute listening time remaining; unavailable totals last"
    FictionSort.LeastFinished -> "Smallest share heard, regardless of the book's length"
    FictionSort.Rating -> "Unrated last"
    FictionSort.MostChapters -> "Every chapter counted, converted or not"
    FictionSort.PercentConverted -> "How far the server has got narrating it, not how far you have"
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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf("") }
    var isAdding by remember { mutableStateOf(false) }
    var isUploading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    // The book the URL in the field was found to be, and the URL that was asked about. A second
    // press of Add on that same URL is "add anyway"; any edit to the field asks again.
    var known by remember { mutableStateOf<KnownBook?>(null) }
    var knownFor by remember { mutableStateOf<String?>(null) }
    var isChecking by remember { mutableStateOf(false) }
    // Not saveable: it holds a nullable voice name and two enums, and re-deriving the default after
    // process death is better than restoring a half-filled form whose URL field is also empty.
    var options by remember { mutableStateOf(AddFictionOptions()) }
    var catalogue by remember { mutableStateOf<VoiceCatalogue?>(null) }
    val favourites = rememberVoiceFavourites(load = loadFavourites, save = saveFavourites)
    // One answer for both ways of adding a book, and never true where it cannot be kept.
    val stripNow = canStripRepeated && stripRepeated
    // Read at upload time, not when the picker was launched: the file picker is another app's
    // screen, and the launcher's callback is the one remembered from the first composition.
    val latestStripNow by rememberUpdatedState(stripNow)

    // A fiction page shared in from the browser opens this sheet with its link filled in (#347).
    val sharedLink by SharedFictionInbox.pending.collectAsStateWithLifecycle()
    LaunchedEffect(sharedLink, canAddByUrl) {
        if (!canAddByUrl || sharedLink == null) return@LaunchedEffect
        SharedFictionInbox.take()?.let { shared ->
            url = shared
            message = null
            known = null
            knownFor = null
            showAddSheet = true
        }
    }

    // Only once the sheet is open, and only on a server that has the catalogue: this is a few
    // hundred rows fetched to fill a control most adds never touch.
    LaunchedEffect(showAddSheet, canPickVoice) {
        if (!showAddSheet || !canPickVoice) return@LaunchedEffect
        if (catalogue == null) catalogue = runCatching { loadVoices() }.getOrNull()
        // Every time the sheet opens, not once: the list may have been changed in a browser since.
        favourites.refresh()
    }

    /** What to say about a result, and whether the list behind this needs to be refetched. */
    fun adopt(result: FictionAddResult, clearsUrl: Boolean) {
        when (result) {
            is FictionAddResult.Added -> {
                isError = false
                message = result.fiction?.title?.let { "Tracking \"$it\"." } ?: "Book added."
                // Cleared only on success, so a rejected URL stays in the field to be corrected
                // rather than having to be pasted again.
                if (clearsUrl) url = ""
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
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isUploading = true
            message = null
            // Off the main thread: the metadata query talks to a content provider that may be
            // backed by anything, including a network.
            val picked = withContext(Dispatchers.IO) {
                readPickedEpub(context.contentResolver, uri, maxEpubBytes)
            }
            when (picked) {
                is PickedEpub.Rejected -> {
                    isError = true
                    message = picked.message
                }

                is PickedEpub.Ready -> {
                    val result = runCatching { onUploadEpub(picked, latestStripNow) }.getOrElse { failure ->
                        FictionAddResult.Refused(failure.userMessage("Could not upload that book."))
                    }
                    adopt(result, clearsUrl = false)
                }
            }
            isUploading = false
        }
    }

    Column(
        // No horizontal gutter of its own: this is a full-width row of the browse grid now, and
        // the grid's contentPadding already holds it off the screen edge (#100).
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val isBusy = isAdding || isUploading
        // Two buttons rather than the form itself. The form now carries the sync window, the
        // narrator, the rate and the poll switch, which is more than belongs permanently expanded
        // above the search field of a screen whose job is browsing — and adding a fiction is a rare,
        // deliberate act, unlike the search box it used to sit on top of.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canAddByUrl) {
                Button(
                    onClick = { showAddSheet = true },
                    enabled = !isBusy,
                    shape = RectangleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (isAdding) labelCase("Adding") else labelCase("Add book"))
                }
            }
            if (canUploadEpub) {
                OutlinedButton(
                    onClick = { pickEpub.launch(EpubPickerMimeTypes) },
                    enabled = !isBusy,
                    shape = RectangleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (isUploading) labelCase("Uploading") else labelCase("Upload an epub"))
                }
            }
        }
        if (canUploadEpub) {
            MetaText(
                text = "A book already on this phone. Chapters are detected automatically, and " +
                    "narration starts on the server. Up to ${megabyteLabel(maxEpubBytes)}.",
                color = AarisColor.Dim,
            )
            // An upload has no sheet of its own — picking the file sends it — so the one option
            // it has is here, beside the button. The same remembered answer as the sheet's row.
            if (canStripRepeated) {
                AddFictionSwitchRow(
                    title = "Remove repeated sections first",
                    subtitle = "For the upload: the book is read for Patreon plugs and " +
                        "disclaimers every chapter repeats, and they are taken out before narration.",
                    checked = stripNow,
                    enabled = !isBusy,
                    onCheckedChange = onStripRepeated,
                    modifier = Modifier.testTag("epub-strip-repeated"),
                )
            }
        }
        message?.let {
            MetaText(text = it, color = if (isError) AarisColor.Danger else AarisColor.Muted)
            if (isError) ErrorDetails(details = lastErrorDetailsFor(it))
        }
    }

    if (showAddSheet) {
        AddFictionSheet(
            url = url,
            onUrl = {
                url = it
                message = null
                // What was found belongs to the URL it was found for: an edit asks again.
                if (it.trim() != knownFor) {
                    known = null
                    knownFor = null
                }
            },
            options = options.copy(stripRepeatedSections = stripNow),
            onOptions = { changed ->
                // The switch is not this form's to keep: it is written to the store, and comes
                // back down through `stripRepeated`.
                if (changed.stripRepeatedSections != stripNow) onStripRepeated(changed.stripRepeatedSections)
                options = changed
            },
            canStripRepeated = canStripRepeated,
            canPickVoice = canPickVoice,
            catalogue = catalogue,
            favourites = favourites,
            isAdding = isAdding,
            isChecking = isChecking,
            known = known,
            message = message.takeIf { isError },
            onSubmit = {
                scope.launch {
                    val wanted = url.trim()
                    if (knownFor != wanted) {
                        message = null
                        isChecking = true
                        val found = try {
                            checkKnown(wanted)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // The warning is a courtesy: a lookup that fails must not stop the add.
                            null
                        } finally {
                            isChecking = false
                        }
                        // The answer is about the address that was asked about. The field is locked
                        // while the lookup runs, but a link shared meanwhile still replaces it. Then
                        // the answer belongs to another book, and so would an add.
                        if (url.trim() != wanted) return@launch
                        if (found != null) {
                            known = found
                            knownFor = wanted
                            return@launch
                        }
                    }
                    isAdding = true
                    message = null
                    val result = runCatching {
                        // The address that was checked, not whatever the field holds by now.
                        onAdd(wanted, options.copy(stripRepeatedSections = stripNow))
                    }.getOrElse { failure ->
                        FictionAddResult.Refused(failure.userMessage("Could not add this book."))
                    }
                    adopt(result, clearsUrl = true)
                    isAdding = false
                    // Stays open on a refusal so the URL can be corrected against the server's own
                    // explanation, which is the whole reason that message is shown verbatim.
                    if (result is FictionAddResult.Added) {
                        showAddSheet = false
                        known = null
                        knownFor = null
                    }
                }
            },
            onDismiss = { showAddSheet = false },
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
    url: String,
    onUrl: (String) -> Unit,
    options: AddFictionOptions,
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
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    // The chapter count is text while it is being edited: a field that snaps back to the last valid
    // number on every keystroke cannot be cleared to type a new one.
    var limitText by rememberSaveable { mutableStateOf(options.sync.limit.toString()) }
    var showVoices by rememberSaveable { mutableStateOf(false) }
    val voices = catalogue?.voices
    val defaultVoice = catalogue?.defaultVoice

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AarisColor.BgRaise) {
        if (showVoices && voices != null) {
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
            MetaText(text = "// Add a book", color = AarisColor.Accent)
            OutlinedTextField(
                value = url,
                onValueChange = onUrl,
                label = { Text(labelCase("Book URL or ID")) },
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
                text = "A bare Royal Road id works too. The server decides which sites it can read.",
                color = AarisColor.Dim,
            )

            HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            MetaText(text = "// Where should listening start?", color = AarisColor.Accent)
            // Three answers, each a whole sentence, because "all" is not a quantity and "recent" is
            // not a number the listener should have to know. The same three, in the same order, as
            // the web form's radios.
            Column(modifier = Modifier.selectableGroup()) {
                SyncModeRow(
                    title = "From the beginning",
                    subtitle = "Every chapter, starting with the first",
                    selected = options.sync.mode == SyncMode.All,
                    enabled = !isAdding,
                    onSelect = { onOptions(options.copy(sync = options.sync.copy(mode = SyncMode.All))) },
                )
                SyncModeRow(
                    title = "Only recent chapters",
                    subtitle = "The latest ${InitialSync.RecentLimit}, then new ones as they come",
                    selected = options.sync.mode == SyncMode.Recent,
                    enabled = !isAdding,
                    onSelect = { onOptions(options.copy(sync = options.sync.copy(mode = SyncMode.Recent))) },
                )
                SyncModeRow(
                    title = "Only import",
                    subtitle = "A number of chapters you choose, from either end",
                    selected = options.sync.mode == SyncMode.Partial,
                    enabled = !isAdding,
                    onSelect = { onOptions(options.copy(sync = options.sync.copy(mode = SyncMode.Partial))) },
                )
            }
            if (options.sync.mode == SyncMode.Partial) {
                OutlinedTextField(
                    value = limitText,
                    onValueChange = { typed ->
                        // Digits only, so the field cannot hold something the server would reject.
                        val digits = typed.filter(Char::isDigit).take(4)
                        limitText = digits
                        onOptions(
                            options.copy(
                                sync = options.sync.copy(limit = parseSyncLimit(digits, options.sync.limit)),
                            ),
                        )
                    },
                    label = { Text(labelCase("How many chapters")) },
                    singleLine = true,
                    enabled = !isAdding,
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
                            enabled = !isAdding,
                            label = { Text(direction.label) },
                            shape = RectangleShape,
                        )
                    }
                }
            }
            MetaText(text = options.sync.summary, color = AarisColor.Muted)
            MetaText(
                text = "More can be fetched later: MORE on the book's screen, then Fetch chapters.",
                color = AarisColor.Dim,
            )

            HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            MetaText(text = "// Conversion", color = AarisColor.Accent)
            if (canPickVoice) {
                OutlinedButton(
                    onClick = { showVoices = true },
                    enabled = !isAdding && voices != null,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = addFictionVoiceLabel(
                            isLoaded = voices != null,
                            chosen = options.voice,
                            defaultVoice = defaultVoice,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            OutlinedTextField(
                value = options.rate.orEmpty(),
                onValueChange = { onOptions(options.copy(rate = it)) },
                label = { Text(labelCase("Speech rate")) },
                placeholder = { Text(catalogue?.defaultRate ?: "+0%") },
                singleLine = true,
                enabled = !isAdding,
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
                enabled = !isAdding,
                onCheckedChange = { onOptions(options.copy(enabled = it)) },
            )
            AddFictionSwitchRow(
                title = "Skip announcement posts",
                subtitle = "Hiatus notices and new-story plugs are listed but not narrated. " +
                    "Any it gets wrong can be restored from the chapter's row.",
                checked = options.skipAnnouncements,
                enabled = !isAdding,
                onCheckedChange = { onOptions(options.copy(skipAnnouncements = it)) },
            )
            if (canStripRepeated) {
                AddFictionSwitchRow(
                    title = "Remove repeated sections",
                    subtitle = "Patreon plugs and \"I don't own…\" disclaimers pasted into every " +
                        "chapter are taken out before anything is narrated. The whole book is " +
                        "downloaded first, so the first chapter takes longer to arrive.",
                    checked = options.stripRepeatedSections,
                    enabled = !isAdding,
                    onCheckedChange = { onOptions(options.copy(stripRepeatedSections = it)) },
                    modifier = Modifier.testTag("add-strip-repeated"),
                )
            }

            // The server's refusal, verbatim: "Fiction already tracked" and "that is not a URL I
            // can read" are different instructions to the person holding the phone.
            message?.let { MetaText(text = it, color = AarisColor.Danger) }
            // Right above the button, as on the web: what you wrote then, and the way past it.
            known?.let { KnownBookNotice(known = it) }
            Button(
                onClick = onSubmit,
                // A rate the server cannot read is caught here rather than at conversion time,
                // which is where it used to surface — hours later, as a chapter that never narrates.
                enabled = !isAdding && !isChecking && url.isNotBlank() && options.rateProblem == null,
                shape = RectangleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add-book-submit"),
            ) {
                Text(
                    labelCase(
                        when {
                            isAdding -> "Adding"
                            isChecking -> "Checking"
                            known != null -> "Add anyway"
                            else -> "Add book"
                        },
                    ),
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
        // The mark is a picture of the row's state, not a control: the row is the target. Square,
        // because nothing in this theme is round.
        Box(
            modifier = Modifier
                .size(18.dp)
                .border(1.dp, if (selected) AarisColor.Accent else AarisColor.ControlOutline),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(AarisColor.Accent),
                )
            }
        }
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
) {
    fullWidthItem(key = "server-search-action") {
        OutlinedButton(
            onClick = onSearch,
            enabled = query.isNotBlank() && !isSearching,
            shape = RectangleShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isSearching) labelCase("Searching") else labelCase("Search chapters and text on the server"))
        }
    }
    error?.let { message ->
        fullWidthItem(key = "server-search-error") {
            ErrorLine(message)
        }
    }

    val found = results ?: return
    if (found.total == 0) {
        fullWidthItem(key = "server-search-empty") {
            MetaText(
                text = "// Nothing on the server for \"${found.query}\"",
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
    if (!found.indexed) {
        // Worth saying rather than quietly returning less than the server could.
        fullWidthItem(key = "server-search-unindexed") {
            MetaText(
                text = "// The full-text index is unavailable, so text matches may be incomplete",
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
        MetaText(
            // `total` stops at the server's cap, so say "20+" rather than an exact-looking 20.
            text = "// $title (${group.total}${if (group.capped) "+" else ""})",
            color = AarisColor.Accent,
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
                        if (onOpen != null) Modifier.clickable { onOpen(hit) } else Modifier,
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = hit.resolvedTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = AarisColor.Ink,
                )
                hit.fictionTitle
                    ?.takeIf { it != hit.resolvedTitle }
                    ?.let { MetaText(text = it, color = AarisColor.Muted) }
                // The matching passage is the answer for a text hit, so it is the row's substance
                // rather than a decoration.
                hit.snippet?.takeIf { it.isNotBlank() }?.let {
                    MetaText(text = it, color = AarisColor.Dim)
                }
            }
        }
    }
    if (group.hasMore) {
        fullWidthItem(key = "search-more-$id") {
            MetaText(
                text = "// More matches on the server — narrow the search",
                color = AarisColor.Dim,
            )
        }
    }
}

/** Cover-forward grid card: art bleeds to the card edge, TTS-ready progress sits on the art. */
@Composable
internal fun FictionGridCard(
    fiction: FictionSummary,
    onClick: () -> Unit,
    // Choose the optional rows once per shelf so missing data never shortens a single card.
    showProgress: Boolean,
    onTagClick: ((String) -> Unit)?,
) {
    AarisCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f),
            ) {
                CoverFill(
                    imageUrl = fiction.coverImageUrl,
                    fallback = fiction.title,
                    modifier = Modifier.fillMaxSize(),
                    bordered = false,
                )
                ThinProgress(
                    fraction = fiction.readyFraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter),
                )
            }
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = fiction.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // Give ready counts their own line so even a long author cannot push them out.
                MetaText(text = fiction.author.orEmpty(), color = AarisColor.Dim, maxLines = 1)
                MetaText(
                    text = "${fiction.doneChapters}/${fiction.totalChapters} ready",
                    color = AarisColor.Dim,
                    maxLines = 1,
                )
                if (showProgress) {
                    MetaText(
                        text = fiction.progress?.let(::libraryProgressMeta).orEmpty(),
                        minLines = 2,
                        maxLines = 2,
                    )
                }
                if (onTagClick != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTargetSize)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        fiction.tags.forEach { tag ->
                            val normalised = tag.trim().lowercase()
                            Box(
                                modifier = Modifier
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "Show everything tagged $tag",
                                    ) { onTagClick(normalised) }
                                    .minimumInteractiveComponentSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                AarisTag(text = tag)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The server's shelf answer, compact enough for a 158 dp grid card. */
internal fun libraryProgressMeta(progress: LibraryProgress): String {
    val remaining = progress.remainingLabel
        ?.takeIf(String::isNotBlank)
        ?: formatListeningSpan(progress.remainingSeconds)
    return "$remaining remaining  ·  ${progress.chaptersUnplayed} left"
}

/**
 * Everything above the chapter list on a fiction screen.
 *
 * Internal rather than private for the same reason `PlayerScreenBody` is: the whole subject of
 * #160 is what this lays out and in what rank, and that is invisible from the outside when it is
 * wrong. Its parameters are deliberately data and lambdas rather than the objects they came from,
 * so it renders on the JVM without a repository or a live controller.
 */
@Composable
internal fun FictionDetailHeader(
    fiction: FictionSummary,
    chapters: List<ChapterSummary>,
    onPlay: (ChapterSummary) -> Unit,
    downloadSummary: FictionDownloadSummary = FictionDownloadSummary(),
    offline: OfflineListening? = null,
    livePositionMs: Long? = null,
    onDownloadNext: (() -> Unit)? = null,
    /** Null on a server without per-user libraries, where there is no shelf to be on. */
    onSetFollowing: ((Boolean) -> Unit)? = null,
    isFollowing: Boolean = true,
    isFollowBusy: Boolean = false,
    notificationSettings: FictionNotificationSettings? = null,
    notificationStatusStale: Boolean = false,
    notificationStatusLoading: Boolean = false,
    onNotificationSettings: (() -> Unit)? = null,
    listeningSummary: FictionListeningSummary = FictionListeningSummary(),
    playbackSpeed: Float = 1f,
    /**
     * Requeue this fiction's failed chapters (#107). Null when there is nothing to requeue.
     *
     * The one action that stayed on the face of the header rather than moving into the sheet with
     * the rest of #160, and it stays for a reason that is not importance: it is **conditional on a
     * fault**. It appears when `errorChapters > 0` and vanishes when the fault clears, so it is not
     * a permanent control competing with RESUME — it is the fix offered next to the count that
     * reports the problem, which was the whole complaint in #107.
     */
    onRetryFailed: (() -> Unit)? = null,
    /**
     * Open the sheet holding everything else this fiction can be told to do.
     *
     * Null only when the sheet would be empty. Deliberately **not** admin-gated: checking the
     * source for new chapters and sharing the podcast feed are things any reader does, and the
     * sheet gates its own rows individually. Gating the door on admin would have hidden two
     * non-admin actions behind an admin flag.
     */
    onMore: (() -> Unit)? = null,
    /** A request is in flight; the controls that would race it wait for it. */
    isMaintaining: Boolean = false,
    /**
     * Open the cover on its own, full size (#564). Null when there is nothing to open.
     *
     * The cover is the one picture of the book on this screen and it is drawn at 120 dp, which is
     * enough to recognise it by and not enough to see who is on it.
     */
    onOpenCover: (() -> Unit)? = null,
    /**
     * What to say while the server is reading the whole book before narrating any of it
     * (`import_scan` pending). Null the rest of the time, which is nearly always.
     */
    importScanNote: String? = null,
    /**
     * Shown under the title when this listener has stopped the book (#573) — where they would
     * otherwise reach for play, with the way back. Null the rest of the time.
     */
    stoppedBanner: (@Composable () -> Unit)? = null,
) {
    var descExpanded by remember(fiction.id) { mutableStateOf(false) }
    var descCanExpand by remember(fiction.id) { mutableStateOf(false) }
    // The rule behind the car's "Resume" row (#328), applied to this screen's own chapter list,
    // which is fresher than the library's continue-listening memo. This used to be the chapter with
    // the largest saved position: on a well-read fiction, the longest chapter ever heard — played,
    // and so replayed from the top (#558).
    val resume = remember(chapters) { resumeChapterIn(chapters.filter { it.audio != null }) }
    val target = offline?.start ?: resume ?: chapters.firstOrNull { it.audio != null }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            CoverThumb(
                imageUrl = fiction.coverImageUrl,
                fallback = fiction.title,
                size = 120,
                // Spoken as what it is only when it does something. Left alone it stays the
                // decoration it was (#355): the title beside it is the label.
                modifier = onOpenCover?.let { open ->
                    Modifier
                        .clickable(onClickLabel = "view it larger", role = Role.Button, onClick = open)
                        .semantics { contentDescription = "Cover of ${fiction.title}" }
                } ?: Modifier,
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = fiction.title,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                fiction.author?.takeIf { it.isNotBlank() }?.let { MetaText(text = it) }
                fiction.rating?.let { rating ->
                    MetaText(
                        text = buildString {
                            append("★ ")
                            append("%.2f".format(rating))
                            fiction.ratingCount?.takeIf { it > 0 }?.let { append("  ·  $it ratings") }
                        },
                        color = AarisColor.Warning,
                    )
                }
            }
        }

        stoppedBanner?.invoke()

        // Rank one, and the only one on this screen (#160). Everything below it used to be a
        // full-width band of the same weight, ten of them for an admin, so the control the screen
        // exists for was one rectangle among ten rather than the obvious thing to press.
        target?.takeIf { stoppedBanner == null }?.let { chapter ->
            Button(
                onClick = { onPlay(chapter) },
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // RESUME for a fiction already started, even when that means the top of the next
                // chapter; PLAY only for one never begun.
                Text(if (resume != null) labelCase("Resume") else labelCase("Play"))
            }
        }

        // Rank two, in a row rather than a stack. FlowRow and not Row: three short labels fit
        // side by side on a normal phone and wrap rather than truncate on a narrow one, which is
        // the failure #99 already paid for elsewhere. The sentences that used to trail each of
        // these as its own paragraph are still below — they explain the state, not the button.
        val followAction = onSetFollowing.takeIf { stoppedBanner == null }
        if (followAction != null || onDownloadNext != null || onMore != null ||
            (isFollowing && onNotificationSettings != null)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                followAction?.let { setFollowing ->
                    OutlinedButton(
                        onClick = { setFollowing(!isFollowing) },
                        enabled = !isFollowBusy,
                        shape = RectangleShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (isFollowing) AarisColor.Accent else AarisColor.Muted,
                        ),
                    ) {
                        Text(
                            when {
                                isFollowBusy -> "WORKING"
                                isFollowing -> "FOLLOWING"
                                else -> "FOLLOW"
                            },
                        )
                    }
                }
                if (isFollowing && onNotificationSettings != null) {
                    FictionNotificationStatusButton(
                        settings = notificationSettings,
                        stale = notificationStatusStale,
                        loading = notificationStatusLoading,
                        onClick = onNotificationSettings,
                    )
                }
                onDownloadNext?.let { download ->
                    OutlinedButton(
                        onClick = download,
                        enabled = offline?.batch?.isNotEmpty() ?: (downloadSummary.remaining > 0),
                        shape = RectangleShape,
                    ) {
                        Text(labelCase(offline?.downloadLabel ?: if (downloadSummary.remaining > 0) "Download" else "Downloaded"))
                    }
                }
                onMore?.let { more ->
                    OutlinedButton(
                        onClick = more,
                        enabled = !isMaintaining,
                        shape = RectangleShape,
                    ) {
                        Text(if (isMaintaining) labelCase("Working") else labelCase("More"))
                    }
                }
            }
        }

        followAction?.let {
            MetaText(
                text = if (isFollowing) {
                    "On your library. Unfollowing leaves it on the server."
                } else {
                    "Not on your library. Follow it to see it on the home screen."
                },
                color = AarisColor.Dim,
            )
        }

        if (listeningSummary.playable > 0) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (listeningSummary.hasRemaining) {
                    Text(
                        text = "${listeningSummary.remainingLabel
                            ?: formatListeningSpan(listeningSummary.remainingSeconds)} remaining",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                MetaText(
                    text = buildString {
                        append("${listeningSummary.played}/${listeningSummary.playable} played")
                        if (listeningSummary.unplayed > 0) {
                            append("  ·  ${listeningSummary.unplayed} left")
                        }
                        // Only worth saying when it changes the answer; at 1x it is the same number
                        // twice, which reads as a bug rather than as extra information.
                        if (listeningSummary.hasRemaining && playbackSpeed != 1f) {
                            val atSpeed = listeningSpanAtSpeed(
                                listeningSummary.remainingSeconds,
                                playbackSpeed,
                            )
                            append("  ·  ${formatListeningSpan(atSpeed)} at ${formatSpeed(playbackSpeed)}")
                        }
                    },
                    color = AarisColor.Dim,
                )
            }
        }

        onDownloadNext?.let {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (offline != null) {
                    MetaText(offline.description(playbackSpeed, livePositionMs), color = AarisColor.Muted)
                }
                MetaText(
                    text = buildString {
                        append("${downloadSummary.downloaded} offline")
                        if (downloadSummary.inFlight > 0) append("  ·  ${downloadSummary.inFlight} in progress")
                        append("  ·  ${downloadSummary.remaining} not downloaded")
                        if (downloadSummary.bytes > 0) append("  ·  ${formatStorageSize(downloadSummary.bytes)}")
                    },
                    color = AarisColor.Dim,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LinearProgressIndicator(
                progress = { fiction.readyFraction },
                color = AarisColor.Accent,
                trackColor = AarisColor.Line,
                modifier = Modifier.fillMaxWidth(),
            )
            MetaText(
                text = buildString {
                    append("${fiction.doneChapters} / ${fiction.totalChapters} chapters ready")
                    if (fiction.processingChapters > 0) append("  ·  ${fiction.processingChapters} processing")
                    if (fiction.errorChapters > 0) append("  ·  ${fiction.errorChapters} failed")
                },
            )
            // Nothing above moves while the server is still reading the book, and a row of queued
            // chapters with no explanation is what a stuck book looks like.
            importScanNote?.let { note ->
                MetaText(
                    text = note,
                    color = AarisColor.Accent,
                    modifier = Modifier
                        .testTag("import-scan-note")
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            // #107: the count used to be the entire treatment of a failed chapter on the phone.
            // A number you cannot act on and cannot explain is worse than no number — it says
            // something is wrong and then refuses to offer a fix.
            if (fiction.errorChapters > 0 && onRetryFailed != null) {
                OutlinedButton(
                    onClick = onRetryFailed,
                    enabled = !isMaintaining,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AarisColor.Warning),
                ) {
                    Text("RETRY ${fiction.errorChapters} FAILED")
                }
            }
        }

        // How this book is produced, as opposed to what it is about. All of it has been in the
        // library payload since before the app existed; the client simply never decoded it, so
        // "which voice is this" and "why has nothing new arrived" had no answer on a phone (#111).
        ProductionMeta(fiction)

        if (fiction.tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                fiction.tags.forEach { tag -> AarisTag(text = tag) }
            }
        }

        fiction.description?.takeIf { it.isNotBlank() }?.let { description ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MetaText(text = "Synopsis", color = AarisColor.Accent)
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = AarisColor.Muted,
                    maxLines = if (descExpanded) Int.MAX_VALUE else 5,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!descExpanded) descCanExpand = it.hasVisualOverflow },
                    modifier = Modifier.clickable(enabled = descCanExpand) { descExpanded = !descExpanded },
                )
                if (descCanExpand) {
                    Text(
                        text = if (descExpanded) labelCase("Show less") else labelCase("Show more"),
                        style = MaterialTheme.typography.labelLarge,
                        color = AarisColor.Accent,
                        modifier = Modifier.clickable { descExpanded = !descExpanded },
                    )
                }
            }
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
        OutlinedButton(onClick = { onShare(url) }, shape = RectangleShape) {
            Text(labelCase("Share"))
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
            OutlinedButton(onClick = { onShare(url) }, shape = RectangleShape) {
                Text(labelCase("Share link"))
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

/**
 * Everything a fiction can be told to do, apart from play (#112, widened by #160).
 *
 * It began as the overflow for four admin maintenance actions. #160 moved the rest of the header's
 * stack in here, because ten full-width buttons above a chapter list is not a menu — it is a wall,
 * and ordering it by rarity only moved the wall further down. What is left on the header is RESUME,
 * FOLLOW, DOWNLOAD, MORE, and a retry that exists only while something is broken.
 *
 * Two bands, and the split is who the action belongs to rather than how dangerous it is. **This
 * book** is what any reader does: ask the source for new chapters, hand the feed to a podcast app.
 * **Admin** is everything the server restricts, ending in the two that cost real time and the one
 * that cannot be undone.
 *
 * `//` captions rather than the section rule, deliberately — inside a sheet a full rule is too
 * much furniture, which is the split written down on [SectionHeader].
 *
 * Every row states what it will do and what it costs. None of these can be undone, and two are
 * indistinguishable from the outside until they finish.
 */
internal fun ebookExportFileName(fiction: FictionSummary): String {
    val base = fiction.slug?.takeIf { it.isNotBlank() } ?: fiction.title
    val safe = base.trim()
        .replace(Regex("[^A-Za-z0-9._ -]+"), "-")
        .replace(Regex("[ .-]+"), "-")
        .trim('-', '.')
        .ifBlank { "fiction-${fiction.id}" }
    return "${safe.removeSuffix(".epub")}.epub"
}

@OptIn(ExperimentalMaterial3Api::class)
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
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AarisColor.BgRaise) {
        val hasReaderActions = onPoll != null || onChoosePollScope != null || onExportEbook != null ||
            onNotificationSettings != null || (!feedUrl.isNullOrBlank() && onShareFeed != null) ||
            onStopListening != null
        if (hasReaderActions) {
            MetaText(
                text = "// This book",
                color = AarisColor.Accent,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
            onPoll?.let { poll ->
                AarisActionRow(
                    // "The author posted an hour ago, where is it" is the single most likely
                    // reason to want the phone to *do* something to a fiction rather than play it,
                    // so it is the first row here. Not admin-gated, and that is the server's
                    // decision rather than a looser one taken here: the route is rate-limited
                    // server-side and a fresh chapter benefits every reader.
                    title = "Check for new chapters",
                    subtitle = "Asks the source now, instead of waiting for the next poll",
                    enabled = !isBusy,
                    onClick = poll,
                )
            }
            onChoosePollScope?.let { chooseScope ->
                AarisActionRow(
                    title = "Fetch chapters",
                    subtitle = "Choose all chapters, or the first or last chapters",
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
                    subtitle = "DNF it, or never again. It leaves your library; your rating, " +
                        "review and listening history are kept.",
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
            MetaText(
                text = "// Admin",
                color = AarisColor.Accent,
                modifier = Modifier.padding(
                    start = 20.dp,
                    end = 20.dp,
                    top = if (hasReaderActions) 16.dp else 0.dp,
                    bottom = 8.dp,
                ),
            )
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
                subtitle = "Excludes chapters the filter matches. Never un-excludes: one taken out " +
                    "by hand had a reason.",
                enabled = !isBusy,
                onClick = applyFilter,
            )
        }
        onRetag?.let { retag ->
            AarisActionRow(
                title = "Refresh MP3 tags",
                subtitle = "Rewrites the tags on files that already exist. No audio is re-made.",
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
                subtitle = "This link is shared by everyone subscribed to this book, so " +
                    "regenerating it makes all of them re-subscribe.",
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
        Spacer(modifier = Modifier.height(16.dp))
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
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AarisColor.BgRaise) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetaText(text = "// Fetch chapters", color = AarisColor.Accent)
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
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("FETCH ${direction.uppercase()}")
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Voice, rate, source and poll state for one fiction.
 *
 * Renders nothing at all when the server said none of it — an older server, or a payload that
 * predates these keys. An empty panel captioned "Production" would be worse than no panel: it
 * reads as a feature that is broken rather than one the server cannot answer.
 */
@Composable
private fun ProductionMeta(fiction: FictionSummary) {
    val facts = listOfNotNull(
        fiction.voice?.takeIf { it.isNotBlank() },
        fiction.rate?.takeIf { it.isNotBlank() },
        fiction.sourceTypeLabel,
        fiction.lastPolledLabel(),
    )
    if (facts.isEmpty() && !fiction.isPaused) return

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (fiction.isPaused) {
            // The one line here that is a problem rather than a fact, so it gets the warning
            // colour and its own row: a paused book looks identical to an up-to-date one until
            // you notice nothing has arrived for a fortnight.
            MetaText(
                text = "Paused — the server is not polling this or converting anything new",
                color = AarisColor.Warning,
            )
        }
        if (facts.isNotEmpty()) {
            MetaText(text = facts.joinToString("  ·  "), color = AarisColor.Dim)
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
    externalBackRequest: Int = 0,
    onDirtyChange: (Boolean) -> Unit = {},
    onBusyChange: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val cache = remember { ServiceLocator.libraryCache(context) }
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    // Keyed on the fiction rather than on the whole row: an accepted cover upload hands a new
    // FictionSummary in while the form is still open, and that must not throw away typing.
    var title by rememberSaveable(fiction.id) { mutableStateOf(fiction.title) }
    var author by rememberSaveable(fiction.id) { mutableStateOf(fiction.author.orEmpty()) }
    var description by rememberSaveable(fiction.id) { mutableStateOf(fiction.description.orEmpty()) }
    var tagText by rememberSaveable(fiction.id) { mutableStateOf(formatFictionTags(fiction.tags)) }
    var voice by rememberSaveable(fiction.id) { mutableStateOf(fiction.voice.orEmpty()) }
    var rate by rememberSaveable(fiction.id) { mutableStateOf(fiction.rate.orEmpty()) }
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
    var confirmDiscard by remember { mutableStateOf(false) }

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
    val hasUnsavedChanges = patch != null
    LaunchedEffect(isBusy) { onBusyChange(isBusy) }
    LaunchedEffect(hasUnsavedChanges) { onDirtyChange(hasUnsavedChanges) }
    LaunchedEffect(externalBackRequest) {
        if (externalBackRequest > 0 && hasUnsavedChanges && !isBusy) confirmDiscard = true
    }
    BackHandler(enabled = hasUnsavedChanges && !isBusy) { confirmDiscard = true }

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

    fun save() {
        val changes = patch ?: return
        scope.launch {
            isSaving = true
            message = null
            val result = runCatching { repository.updateFiction(fiction.id, changes) }
                .getOrElse { FictionEditResult.Refused(it.userMessage("Could not save those details.")) }
            val saved = adopt(result, "Saved.", "This server cannot edit books.")
            isSaving = false
            // Only on success: a refusal has to stay on screen with the text that caused it, so it
            // can be corrected rather than retyped.
            if (saved) onDone()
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
            ThinProgress(fraction = 1f, modifier = Modifier.fillMaxWidth(), height = 2.dp)
        }

        MetaText(text = "// Cover", color = AarisColor.Accent)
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
                        shape = RectangleShape,
                    ) {
                        Text(if (isUploading) labelCase("Uploading") else labelCase("Choose image"))
                    }
                }
            }
        }

        MetaText(text = "// Details", color = AarisColor.Accent)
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
                    onValueChange = { title = it },
                    enabled = !isBusy,
                    isOverridden = fiction.isMetadataOverridden(MetadataFieldTitle),
                )
                if (!draft.hasUsableTitle) {
                    MetaText(text = "A book has to be called something.", color = AarisColor.Danger)
                }
                MetadataField(
                    label = "Author",
                    value = author,
                    onValueChange = { author = it },
                    enabled = !isBusy,
                    isOverridden = fiction.isMetadataOverridden(MetadataFieldAuthor),
                    supporting = "Leave it empty to clear it.",
                )
                MetadataField(
                    label = "Synopsis",
                    value = description,
                    onValueChange = { description = it },
                    enabled = !isBusy && editsEverything,
                    isOverridden = fiction.isMetadataOverridden(MetadataFieldDescription),
                    singleLine = false,
                    minLines = 4,
                    supporting = "Leave it empty to clear it.",
                )
                MetadataField(
                    label = "Tags",
                    value = tagText,
                    onValueChange = { tagText = it },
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
            MetaText(text = "// Narration", color = AarisColor.Accent)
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
                        shape = RectangleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            when {
                                isLoadingVoices -> "LOADING VOICES"
                                voice.isBlank() -> "CHOOSE A VOICE"
                                else -> voice
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    when {
                        voiceLoadError != null -> {
                            ErrorLine(voiceLoadError.orEmpty())
                            TextButton(
                                onClick = { voiceLoadRequest += 1 },
                                enabled = !isBusy && !isLoadingVoices,
                            ) {
                                Text(labelCase("Try again"))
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
                        onValueChange = { rate = it },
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
            onClick = ::save,
            // Nothing changed means nothing to send: a PATCH carrying an untouched field would
            // freeze it against the source for no reason at all.
            enabled = !isBusy && patch != null && draft.hasUsableTitle && changedRateProblem == null,
            shape = RectangleShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isSaving) labelCase("Saving") else labelCase("Save changes"))
        }

        message?.let {
            MetaText(text = it, color = if (isError) AarisColor.Danger else AarisColor.Muted)
            if (isError) ErrorDetails(details = lastErrorDetailsFor(it))
        }

        if (editsEverything) {
            MetaText(text = "// Hand-edited", color = AarisColor.Accent)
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
                            shape = RectangleShape,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(labelCase("Use source values"))
                        }
                    }
                }
            }
        }
    }

    if (confirmDiscard) {
        val changedLabels = changedFieldLabels(patch)
        ConfirmDialog(
            title = labelCase("Discard unsaved changes?"),
            body = formatDiscardBody(changedLabels),
            confirmLabel = labelCase("Discard"),
            onConfirm = {
                confirmDiscard = false
                onDirtyChange(false)
                onDone()
            },
            onDismiss = { confirmDiscard = false },
        )
    }

    if (confirmRevert) {
        ConfirmDialog(
            title = labelCase("Use source values?"),
            // Specific about what it does *not* do. "Revert" reads as an undo, and this is not one:
            // the text on screen stays until the fiction is polled and the source replaces it.
            body = "The source is allowed to overwrite " +
                overridden.joinToString(", ") { metadataFieldLabel(it).lowercase() } +
                " again from the next poll. It does not bring the old values back — what is here " +
                "now stays until the source replaces it.",
            confirmLabel = labelCase("Hand them back"),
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
                    voice = it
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

@Composable
internal fun CoverFill(imageUrl: String?, fallback: String, modifier: Modifier, bordered: Boolean = true) {
    Box(
        modifier = modifier
            .background(AarisColor.BgInput)
            .let { if (bordered) it.border(1.dp, AarisColor.Line) else it },
        contentAlignment = Alignment.Center,
    ) {
        val model = ServerUrls.resolveCoverOrNull(imageUrl, LocalServerUrl.current)
        Text(
            text = fallback.trim().take(1).uppercase().ifBlank { "T" },
            style = MaterialTheme.typography.displaySmall,
            color = AarisColor.Accent,
            // Decoration behind the artwork (#355): the title beside it is the real label, and a
            // stray capital read before every title is noise.
            modifier = Modifier.clearAndSetSemantics {},
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun CoverThumb(
    imageUrl: String?,
    fallback: String,
    /** Applied inside the square, so a click on it is bounded by the cover and not by its parent. */
    modifier: Modifier = Modifier,
    size: Int = 64,
) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .then(modifier)
            .background(AarisColor.BgInput)
            .border(1.dp, AarisColor.Line),
        contentAlignment = Alignment.Center,
    ) {
        val model = ServerUrls.resolveCoverOrNull(imageUrl, LocalServerUrl.current)
        Text(
            text = fallback.trim().take(1).uppercase().ifBlank { "T" },
            style = MaterialTheme.typography.headlineSmall,
            color = AarisColor.Accent,
            // Decoration behind the artwork (#355): the title beside it is the real label, and a
            // stray capital read before every title is noise.
            modifier = Modifier.clearAndSetSemantics {},
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

internal const val FindSomethingLabel = "Find something to listen to"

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
                    shape = RectangleShape,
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
private fun ReaderScreen(
    padding: PaddingValues,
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

    LaunchedEffect(screen.chapterId, reloadToken) {
        loading = true
        error = null
        runCatching { repository.readAlong(screen.chapterId) }
            .onSuccess { document = it }
            // A 404 is not an error and never lands here: the repository answers it with null.
            .onFailure { error = it.userMessage("Could not load the chapter text") }
        loading = false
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
    var previousPlayingChapterId by remember { mutableStateOf(playingChapterId) }
    LaunchedEffect(playingChapterId) {
        val target = readerFollowTarget(
            readerChapterId = screen.chapterId,
            previousPlayingChapterId = previousPlayingChapterId,
            playingChapterId = playingChapterId,
        )
        previousPlayingChapterId = playingChapterId
        if (target != null) {
            // The queue row is where the id came from, so its title describes the same chapter.
            // It is only what the top bar shows until the document lands and names it properly.
            onFollowChapter(
                AppScreen.Reader(chapterId = target, title = playingItem?.title ?: screen.title),
            )
        }
    }

    val highlight = rememberReaderHighlight(document, screen.chapterId, playbackController::readAlongSample)

    val listState = rememberLazyListState()
    var followPlayback by remember(screen.chapterId) { mutableStateOf(true) }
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
            if (interaction is DragInteraction.Start) followPlayback = false
        }
    }

    // The chapter header occupies list index 0, so paragraph N is list item N + 1.
    fun paragraphListIndex(paragraph: Int) = paragraph + 1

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
    LaunchedEffect(activeParagraph, activeLine, followPlayback) {
        if (!followPlayback || activeParagraph < 0) return@LaunchedEffect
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .background(palette.background),
    ) {
        val loaded = document
        when {
            loading && loaded == null -> LoadingPane(PaddingValues(0.dp))

            loaded == null && error != null -> ErrorPane(
                padding = PaddingValues(0.dp),
                message = error ?: "Could not load the chapter text",
                onRetry = { reloadToken++ },
            )

            // Null with no error is the 404: this chapter simply has no read-along.
            loaded == null -> Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MetaText(text = "// No text for this chapter", color = palette.muted)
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
                highlight = highlight,
                palette = palette,
                prefs = prefs,
                listState = listState,
                isPlayingThisChapter = isPlayingThisChapter,
                activeParagraph = activeParagraph,
                onActiveLayout = { paragraph, layout -> activeLayout = paragraph to layout },
                onSeekToOffset = ::seekToOffset,
                onOpenSettings = { showSettings = true },
            )
        }

        // Offered rather than forced: the user scrolled away deliberately, so catching up is a tap.
        if (!followPlayback && activeParagraph >= 0) {
            TextButton(
                onClick = {
                    followPlayback = true
                    scope.launch { scrollToActiveLine() }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp)
                    .background(palette.background)
                    .border(1.dp, palette.accent),
            ) {
                Text(labelCase("Back to current"), color = palette.accent)
            }
        }
    }

    if (showSettings) {
        ReaderSettingsSheet(
            prefs = prefs,
            palette = palette,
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
    highlight: ReadAlongHighlight,
    palette: ReaderPalette,
    prefs: ReaderPrefs,
    listState: LazyListState,
    isPlayingThisChapter: Boolean,
    /** Index of the paragraph being spoken, or -1. Only that one reports its text layout. */
    activeParagraph: Int,
    onActiveLayout: (paragraph: Int, layout: TextLayoutResult) -> Unit,
    onSeekToOffset: (Int) -> Unit,
    onOpenSettings: () -> Unit,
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MetaText(
                        text = if (document.hasTimings) "// Read along" else "// Text only",
                        color = palette.accent,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onOpenSettings) {
                        Text(labelCase("Text"), color = palette.muted)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = document.title.ifBlank { "Chapter" },
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.ink,
                )
                if (!document.hasTimings) {
                    Spacer(modifier = Modifier.height(6.dp))
                    MetaText(
                        text = "No timings for this chapter — the text does not follow the audio",
                        color = palette.muted,
                    )
                } else if (!isPlayingThisChapter) {
                    Spacer(modifier = Modifier.height(6.dp))
                    MetaText(text = "Play this chapter to follow along", color = palette.muted)
                }
                Spacer(modifier = Modifier.height(10.dp))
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
) {
    // Rebuilt only when something this paragraph actually draws changes, so the other few hundred
    // paragraphs are skipped on every cue change.
    val sentence = highlight.sentence?.takeIf { granularity.showsSentence && it.overlaps(span) }
    val word = highlight.word?.takeIf { granularity.showsWord && it.overlaps(span) }
    val annotated = remember(document.text, span, sentence, word, granularity, palette) {
        readerParagraphText(document, span, sentence, word, granularity, palette)
    }
    val currentOnSeekToOffset by rememberUpdatedState(onSeekToOffset)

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
            .pointerInput(span) {
                detectTapGestures { position ->
                    val local = layout?.getOffsetForPosition(position) ?: return@detectTapGestures
                    currentOnSeekToOffset(span.start + local)
                }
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
private fun ReaderSettingsSheet(
    prefs: ReaderPrefs,
    palette: ReaderPalette,
    onDismiss: () -> Unit,
    /** Whether this server can hold reader settings on the account — see [PreferenceScope]. */
    syncsWithAccount: Boolean,
    onFontScale: (Float) -> Unit,
    onLineHeight: (Float) -> Unit,
    onTheme: (ReaderTheme) -> Unit,
    onHighlight: (HighlightGranularity) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AarisColor.BgRaise) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            MetaText(text = "// Text size", color = AarisColor.Accent)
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
            MetaText(text = "// Line spacing", color = AarisColor.Accent)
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
            MetaText(text = "// Page", color = AarisColor.Accent)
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
            MetaText(text = "// Follow along", color = AarisColor.Accent)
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
                color = palette.muted,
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
            text = label.uppercase(),
            color = if (selected) AarisColor.Accent else AarisColor.Muted,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier
                .border(1.dp, if (selected) AarisColor.Accent else AarisColor.Line)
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
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        ErrorDetails(details = details ?: lastErrorDetailsFor(message), horizontalAlignment = Alignment.CenterHorizontally)
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onRetry, shape = RectangleShape) {
            Text(labelCase("Retry"))
        }
    }
}

@Composable
internal fun PlaybackSkipsSetting(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    // Spoken as it is shown, capitals or not under readable text (#359).
    val skipAdsLabel = labelCase("Skip adverts and disclaimers")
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
            MetaText(text = "Skip adverts and disclaimers")
            Spacer(modifier = Modifier.height(2.dp))
            MetaText(
                text = "Jumps over timed non-story sections while playing. If scrubbing while paused, " +
                    "the jump occurs when playback resumes. Follows your account.",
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
 * The name and a time-based state replace the percentage; the range info's step count makes one
 * swipe equal one skip interval, the same distance the transport buttons move; and the custom
 * actions offer those two buttons from the slider itself, so they are a menu away without leaving it.
 * Applied outside the slider's own semantics so these values are the ones that win.
 */
internal fun Modifier.seekSliderSemantics(
    positionMs: Long,
    durationMs: Long,
    skipIntervalMs: Long,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
): Modifier = semantics {
    contentDescription = "Position"
    if (durationMs <= 0L) return@semantics
    val position = positionMs.coerceIn(0L, durationMs)
    stateDescription = "${spokenDuration(position)} of ${spokenDuration(durationMs)}"
    val steps = if (skipIntervalMs > 0L) (durationMs / skipIntervalMs - 1L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt() else 0
    progressBarRangeInfo = ProgressBarRangeInfo(
        current = position.toFloat(),
        range = 0f..durationMs.toFloat(),
        steps = steps,
    )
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

private fun formatDuration(ms: Long): String {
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

/**
 * Material ships replay/forward glyphs for 5, 10 and 30 seconds only, so 15 / 45 / 60s have no exact
 * icon. Use the nearest one and let the content description carry the real value — a screen reader
 * gets the truth even where the glyph rounds.
 */
@Composable
private fun skipBackIcon(skipIntervalMs: Long): ImageVector = when {
    skipIntervalMs <= 7_500L -> ImageVector.vectorResource(R.drawable.ic_replay_5)
    skipIntervalMs <= 20_000L -> ImageVector.vectorResource(R.drawable.ic_replay_10)
    else -> ImageVector.vectorResource(R.drawable.ic_replay_30)
}

@Composable
private fun skipForwardIcon(skipIntervalMs: Long): ImageVector = when {
    skipIntervalMs <= 7_500L -> ImageVector.vectorResource(R.drawable.ic_forward_5)
    skipIntervalMs <= 20_000L -> ImageVector.vectorResource(R.drawable.ic_forward_10)
    else -> ImageVector.vectorResource(R.drawable.ic_forward_30)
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
