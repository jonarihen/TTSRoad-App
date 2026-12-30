package dk.perspektiva.ttsroad

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.perspektiva.ttsroad.nav.AppRoot
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize

@Composable
internal fun RoadMark(modifier: Modifier) {
    Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppTopBar(
    title: String,
    canGoBack: Boolean,
    onBack: () -> Unit,
    home: Boolean = false,
    readyChapters: Int = 0,
    onOpenNewChapters: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(TopAppBarDefaults.windowInsets)
            .heightIn(min = 56.dp)
            .padding(start = if (canGoBack || home) 4.dp else 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canGoBack) {
            IconButton(onClick = onBack, modifier = Modifier.size(MinTouchTargetSize)) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = "Back", tint = AarisColor.Ink)
            }
        } else if (home) {
            RoadMark(Modifier.size(54.dp))
        }
        Text(
            text = title,
            modifier = Modifier.weight(1f).padding(end = 8.dp).semantics { heading() },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = AarisColor.Ink,
            style = when {
                canGoBack -> MaterialTheme.typography.titleMedium
                home -> MaterialTheme.typography.headlineSmall
                else -> MaterialTheme.typography.titleLarge
            },
        )
        if (onOpenNewChapters != null) {
            IconButton(onClick = onOpenNewChapters, modifier = Modifier.size(MinTouchTargetSize)) {
                Icon(
                    painterResource(R.drawable.ic_notifications_none_outlined),
                    contentDescription = if (readyChapters > 0) chapterCountDescription(readyChapters) else "New chapters",
                    tint = AarisColor.Ink,
                )
                if (readyChapters > 0) {
                    Box(Modifier.offset(x = 8.dp, y = (-9).dp).size(8.dp).background(AarisColor.Accent, CircleShape))
                }
            }
        }
        trailing?.invoke()
    }
}

private fun chapterCountDescription(count: Int) =
    if (count == 1) "1 new chapter ready" else "$count new chapters ready"

private val AppRoot.icon: Int
    get() = when (this) {
        AppRoot.Home -> R.drawable.ic_home
        AppRoot.Browse -> R.drawable.ic_books
        AppRoot.Listening -> R.drawable.ic_headphones
        AppRoot.Settings -> R.drawable.ic_tune
    }

@Composable
internal fun PrimaryNavigationBar(
    selected: AppRoot,
    onSelect: (AppRoot) -> Unit,
    badges: Map<AppRoot, Int> = emptyMap(),
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(AarisColor.BgRaise)
            .navigationBarsPadding()
            .selectableGroup(),
    ) {
        // Weight only along the row. Vertical weight would fill the Scaffold on short screens.
        PrimaryNavigationTabs(selected, onSelect, badges, Modifier.weight(1f))
    }
}

@Composable
internal fun PrimaryNavigationRail(
    selected: AppRoot,
    onSelect: (AppRoot) -> Unit,
    badges: Map<AppRoot, Int> = emptyMap(),
) {
    Column(
        modifier = Modifier
            .width(NavigationRailWidth)
            .fillMaxHeight()
            .background(AarisColor.BgRaise)
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical))
            .verticalScroll(rememberScrollState())
            .selectableGroup(),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        PrimaryNavigationTabs(selected, onSelect, badges, Modifier.fillMaxWidth(), compact = true)
    }
}

@Composable
private fun PrimaryNavigationTabs(
    selected: AppRoot,
    onSelect: (AppRoot) -> Unit,
    badges: Map<AppRoot, Int>,
    modifier: Modifier,
    compact: Boolean = false,
) {
    AppRoot.entries.forEach { root ->
        val active = root == selected
        val color by animateColorAsState(
            if (active) AarisColor.Accent else AarisColor.Dim, tween(150), label = "Tab label",
        )
        val highlight by animateColorAsState(
            AarisColor.Accent.copy(alpha = if (active) 0.13f else 0f), tween(150), label = "Tab indicator",
        )
        Column(
            modifier = modifier
                .heightIn(min = if (compact) 56.dp else 64.dp)
                .selectable(selected = active, role = Role.Tab, onClick = { onSelect(root) })
                .padding(vertical = if (compact) 2.dp else 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            val count = badges[root] ?: 0
            // The count lives in the same fixed slot with one or a thousand new chapters.
            // Keep the label's whole width available for a narrow screen or large text.
            Box(modifier = Modifier.size(76.dp, 30.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.offset(x = if (count > 0) (-4).dp else 0.dp).size(52.dp, 30.dp).background(highlight, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(root.icon), contentDescription = null, tint = color, modifier = Modifier.size(23.dp))
                }
                if (count > 0) {
                    BasicText(
                        text = if (count > 99) "99+" else count.toString(),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .widthIn(min = 19.dp, max = 31.dp)
                            .testTag("nav-badge")
                            .semantics { contentDescription = chapterCountDescription(count) }
                            .background(AarisColor.Accent, CircleShape)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = AarisColor.Bg,
                            fontSize = 11.sp,
                            lineHeight = TextUnit.Unspecified,
                            textAlign = TextAlign.Center,
                        ),
                        autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 11.sp, stepSize = 0.5.sp),
                        maxLines = 1,
                    )
                }
            }
            val style = MaterialTheme.typography.labelSmall
            val maxSize = with(LocalDensity.current) { 16.dp.toSp().value.coerceIn(6f, style.fontSize.value).sp }
            BasicText(
                text = root.label,
                modifier = Modifier.padding(horizontal = 5.dp),
                style = style.copy(color = color, lineHeight = TextUnit.Unspecified),
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = maxSize, stepSize = 0.5.sp),
            )
        }
    }
}

@Composable
internal fun AppBottomBar(
    selected: AppRoot,
    onSelect: (AppRoot) -> Unit,
    miniPlayer: (@Composable () -> Unit)? = null,
    badges: Map<AppRoot, Int> = emptyMap(),
) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        miniPlayer?.invoke()
        PrimaryNavigationBar(selected = selected, onSelect = onSelect, badges = badges)
    }
}
