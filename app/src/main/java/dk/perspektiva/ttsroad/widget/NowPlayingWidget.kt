package dk.perspektiva.ttsroad.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dk.perspektiva.ttsroad.MainActivity
import dk.perspektiva.ttsroad.core.ServiceLocator
import dk.perspektiva.ttsroad.data.DefaultSkipIntervalMs
import dk.perspektiva.ttsroad.ui.AarisColor
import kotlinx.coroutines.flow.first

// The expanded layout needs room for the title, a 48 dp transport row, the gap and padding.
// Glance can choose a responsive size before the launcher supplies its actual constraints.
private val ExpandedWidget = DpSize(320.dp, 154.dp)

@Composable
private fun compactWidget(): Boolean {
    val size = LocalSize.current
    val scale = LocalContext.current.resources.configuration.fontScale.coerceAtLeast(1f)
    return size.width < ExpandedWidget.width || size.height < ExpandedWidget.height * scale
}

/** Smallest touch target Android accessibility guidance allows; the widget is used one-handed in the dark (#501). */
internal val WidgetMinTouchTarget = 48.dp

/**
 * "What am I listening to, and pause it" — one tap from the home screen (#150).
 *
 * Opening the app to press pause is three steps for something the launcher can do in one, and the
 * phone spends a lot of its TTSRoad time in a car mount where those steps are worse than merely
 * slow.
 *
 * Everything drawn comes from [NowPlayingStore] rather than from a live player, because the
 * launcher renders this whenever it likes — usually with this app's process long dead. The
 * decisions about what that stored note actually means live in [widgetView], not here, which is
 * also what makes them testable without a launcher.
 */
class NowPlayingWidget : GlanceAppWidget() {
    /**
     * Let the launcher choose a narrow strip, a wider one with artwork, or the expanded
     * transport. A taller size keeps the expanded controls reachable with enlarged text.
     */
    override val sizeMode = SizeMode.Responsive(
        setOf(DpSize(180.dp, 60.dp), DpSize(250.dp, 60.dp), ExpandedWidget, DpSize(360.dp, 250.dp)),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Glance keeps this session open after drawing, and an update to an open session only
        // recomposes. So the content below collects the note and the sign-in, and these reads are
        // the first frame, in whatever process the launcher woke.
        val views = widgetViews(
            notes = ServiceLocator.nowPlayingStore(context).notes,
            sessions = ServiceLocator.tokenStore(context).session,
        )
        val initial = views.first()
        // The skips move by the configured interval, so the buttons say so (#335). Read here for the
        // same reason as the session: the process that draws this may have no service running.
        val skips = skipButtonLabels(
            runCatching { ServiceLocator.playbackPreferences(context).current().skipIntervalMs }
                .getOrDefault(DefaultSkipIntervalMs),
        )
        // Fetched before the composition rather than inside it: a launcher is handed pixels, not a
        // URL, and the first frame should already have them.
        val artworkUrl = (initial as? WidgetView.Playback)?.coverUrl
        val artwork = loadCoverBitmap(context, artworkUrl)
        // A cover request can outlast an account change. Look again before handing the
        // launcher the previous listener's title and transport actions.
        val latest = views.first()

        provideContent {
            val view by views.collectAsState(latest)
            val coverUrl = (view as? WidgetView.Playback)?.coverUrl
            // Keyed by address, so another book never appears under the previous one's cover.
            var cover by remember(coverUrl) { mutableStateOf(artwork.takeIf { coverUrl == artworkUrl }) }
            LaunchedEffect(coverUrl) {
                if (coverUrl != artworkUrl) cover = loadCoverBitmap(context, coverUrl)
            }
            // A tap on something that names a chapter should land on that chapter's player, exactly
            // as a notification tap does — but there is nothing to open the player on when nothing
            // has played, so those states open the app plainly.
            val open = if (view is WidgetView.Playback) {
                MainActivity.playerIntent(context)
            } else {
                Intent(context, MainActivity::class.java)
            }
            GlanceTheme {
                WidgetBody(view, cover, open, skips)
            }
        }
    }
}

@Composable
internal fun WidgetBody(view: WidgetView, cover: Bitmap?, open: Intent, skips: SkipButtonLabels) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(AarisColor.Bg)
            // The whole surface opens the app; the transport buttons below claim their own taps.
            .clickable(actionStartActivity(open))
            // 60 dp - 2 x 6 dp leaves exactly the 48 dp the compact layout's one button needs; 12 dp
            // padding would have clipped it by 12 dp.
            .padding(if (compactWidget()) 6.dp else 10.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        when (view) {
            WidgetView.SignedOut -> Message("Sign in to TTSRoad")
            WidgetView.NothingPlayed -> Message("Nothing played yet")
            is WidgetView.Playback -> PlaybackBody(view, cover, skips)
        }
    }
}

@Composable
private fun Message(text: String) {
    Text(
        text = text,
        style = TextStyle(color = ColorProvider(AarisColor.Dim), fontSize = 13.sp),
    )
}

@Composable
private fun PlaybackBody(view: WidgetView.Playback, cover: Bitmap?, skips: SkipButtonLabels) {
    val compact = compactWidget()
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        if (cover != null && (!compact || LocalSize.current.width >= 220.dp)) {
            Image(
                provider = ImageProvider(cover),
                // The chapter title sits beside it and says the same thing; announcing the cover
                // again would make a screen reader read the book twice before reaching the buttons.
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.size(if (compact) 40.dp else 52.dp),
            )
            Spacer(GlanceModifier.width(10.dp))
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            val largeText = LocalContext.current.resources.configuration.fontScale > 1.2f
            view.fictionTitle?.takeUnless { compact && largeText }?.let { fiction ->
                Text(
                    text = fiction,
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(AarisColor.Dim),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                Spacer(GlanceModifier.height(2.dp))
            }
            Text(
                text = view.chapterTitle,
                maxLines = if (compact) 1 else 2,
                style = TextStyle(
                    color = ColorProvider(AarisColor.Ink),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            if (!compact) {
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    // "Last heard" rather than a countdown when the note went stale: claiming time
                    // remaining on audio that stopped at an unknown moment would be a guess dressed
                    // as a fact.
                    text = when {
                        view.wentQuiet -> "Last heard"
                        view.waitingForAudio -> "Waiting for audio"
                        else -> view.remainingLabel.orEmpty()
                    },
                    maxLines = 1,
                    style = TextStyle(color = ColorProvider(AarisColor.Dim), fontSize = 12.sp),
                )
            }
        }
        if (compact) {
            Spacer(GlanceModifier.width(8.dp))
            val width = if (LocalContext.current.resources.configuration.fontScale > 1.2f) 112.dp else 90.dp
            PlayPauseButton(view, GlanceModifier.width(width))
        } else {
            // Beside the title rather than in the transport row, where a fourth button would be
            // under 48 dp wide; fixed width keeps the target at 48 dp or more.
            Spacer(GlanceModifier.width(8.dp))
            val width = if (LocalContext.current.resources.configuration.fontScale > 1.2f) 112.dp else 88.dp
            TransportButton("Sleep", actionRunCallback<SleepTimerToggleAction>(), modifier = GlanceModifier.width(width))
        }
    }
    if (!compact) {
        Spacer(GlanceModifier.height(8.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            // Equal shares of a full-width row, so each is well over 48 dp wide.
            TransportButton(
                skips.back,
                actionRunCallback<SkipBackAction>(),
                modifier = GlanceModifier.defaultWeight(),
                description = skips.backDescription,
            )
            Spacer(GlanceModifier.width(6.dp))
            PlayPauseButton(view, GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(6.dp))
            TransportButton(
                skips.forward,
                actionRunCallback<SkipForwardAction>(),
                modifier = GlanceModifier.defaultWeight(),
                description = skips.forwardDescription,
            )
        }
    }
}

@Composable
private fun PlayPauseButton(view: WidgetView.Playback, modifier: GlanceModifier = GlanceModifier) {
    TransportButton(
        // Labelled for what the tap will do, not for what is happening. A stale note that still
        // claims to be playing has already been resolved to false by widgetView, so this cannot
        // offer Pause for audio that stopped hours ago.
        text = if (view.canPause) "Pause" else "Play",
        action = actionRunCallback<TogglePlayPauseAction>(),
        accent = true,
        modifier = modifier,
    )
}

@Composable
private fun TransportButton(
    text: String,
    action: Action,
    accent: Boolean = false,
    modifier: GlanceModifier = GlanceModifier,
    description: String = text,
) {
    Button(
        text = text,
        onClick = action,
        style = TextStyle(
            color = ColorProvider(if (accent) AarisColor.Bg else AarisColor.Ink),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        ),
        modifier = modifier
            .height(WidgetMinTouchTarget)
            .background(if (accent) AarisColor.Accent else AarisColor.Line)
            .semantics { contentDescription = description },
    )
}

/** The receiver the launcher actually instantiates. */
class NowPlayingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowPlayingWidget()
}
