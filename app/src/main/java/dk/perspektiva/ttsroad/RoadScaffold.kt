package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.nav.AppRoot
import dk.perspektiva.ttsroad.ui.AarisColor

// A rail should never take away the space needed for the side-by-side player.
internal val NavigationRailWidth = 80.dp
internal val MinLandscapePlayerWidth = 480.dp

/** A short landscape window loses most of its height to two stacked bars. In that case
 * put the tabs on the side and share the title row with the mini player. */
@Composable
internal fun RoadScaffold(
    title: String,
    home: Boolean,
    canGoBack: Boolean,
    onBack: () -> Unit,
    selected: AppRoot,
    onSelect: (AppRoot) -> Unit,
    readyChapters: Int,
    onOpenNewChapters: (() -> Unit)?,
    miniPlayer: (@Composable (inline: Boolean) -> Unit)?,
    pendingShare: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(AarisColor.Bg)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        val rail = maxWidth >= NavigationRailWidth + MinLandscapePlayerWidth && maxHeight < 500.dp
        val playerWidth = (maxWidth * 0.46f).coerceIn(260.dp, 360.dp)
        val badges = mapOf(AppRoot.Listening to readyChapters)
        Row(Modifier.fillMaxSize()) {
            if (rail) PrimaryNavigationRail(selected, onSelect, badges)
            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = AarisColor.Bg,
                topBar = {
                    Column {
                        AppTopBar(
                            title = title,
                            home = home,
                            canGoBack = canGoBack,
                            onBack = onBack,
                            readyChapters = readyChapters,
                            onOpenNewChapters = onOpenNewChapters,
                            trailing = if (rail && miniPlayer != null) {
                                { Box(Modifier.width(playerWidth)) { miniPlayer(true) } }
                            } else {
                                null
                            },
                        )
                        pendingShare?.invoke()
                    }
                },
                bottomBar = {
                    if (!rail) {
                        AppBottomBar(
                            selected = selected,
                            onSelect = onSelect,
                            badges = badges,
                            miniPlayer = if (miniPlayer != null) { { miniPlayer(false) } } else null,
                        )
                    }
                },
            ) { bars ->
                // The keyboard covers the bottom bars. Reserve whichever is taller and
                // read their values during layout so focused fields follow the animation.
                val keyboard = WindowInsets.ime.asPaddingValues()
                val padding = remember(bars, keyboard) {
                    object : PaddingValues by bars {
                        override fun calculateBottomPadding() =
                            maxOf(bars.calculateBottomPadding(), keyboard.calculateBottomPadding() + 8.dp)
                    }
                }
                content(padding)
            }
        }
    }
}
