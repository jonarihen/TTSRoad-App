package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.ThinProgress

/** Keep the title, cover and expand cue in one target, separate from the transport controls. */
@Composable
internal fun MiniPlayerTitle(
    state: PlayerUiState,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Keep the chapter number visible before the ellipsis at large accessibility sizes.
    val showArtwork = LocalDensity.current.fontScale < 1.5f
    Row(
        modifier = modifier
            .heightIn(min = MinTouchTargetSize)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Open player", role = Role.Button, onClick = onExpand),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showArtwork) {
            CoverThumb(
                imageUrl = state.coverImageUrl,
                fallback = state.fictionTitle ?: state.title,
                size = 42,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)),
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = if (showArtwork) 10.dp else 0.dp, end = 2.dp)) {
            Text(
                text = state.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = AarisColor.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            state.fictionTitle?.takeIf { it.isNotBlank() && it != state.title }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = AarisColor.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showArtwork) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = null,
                tint = AarisColor.Muted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun MiniPlayerContent(
    state: PlayerUiState,
    skipIntervalMs: Long,
    onExpand: () -> Unit,
    onSkipBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onRetry: () -> Unit,
    onOpenGapBook: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(AarisColor.BgHover)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Suppress the gap notice on the book it would open.
        state.error?.takeUnless { state.offlineGapChapterId != null && onOpenGapBook == null }?.let { message ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = message,
                    color = AarisColor.Danger,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onOpenGapBook ?: onRetry) {
                    Text(if (onOpenGapBook != null) "Open book" else "Retry")
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MiniPlayerTitle(state, onExpand, Modifier.weight(1f))
            SkipControl(skipIntervalMs, forward = false, enabled = state.hasMedia, onClick = onSkipBack)
            PlayPauseControl(state, onTogglePlayPause, compact = true)
        }
        if (state.durationMs > 0) {
            ThinProgress(
                fraction = (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f),
                modifier = Modifier.fillMaxWidth(),
                height = 3.dp,
            )
        }
    }
}
