package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
    inline: Boolean = false,
) {
    // Suppress the gap notice on the book it would open.
    val error = state.error?.takeUnless { state.offlineGapChapterId != null && onOpenGapBook == null }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (inline) Modifier else Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(AarisColor.BgHover)
            .then(
                if (inline) Modifier.padding(start = 10.dp, top = 6.dp, end = 6.dp, bottom = 6.dp)
                else Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            ),
        verticalArrangement = Arrangement.spacedBy(if (inline) 2.dp else 6.dp),
    ) {
        if (!inline) error?.let { message ->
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
            if (inline) {
                InlinePlayerTitle(state, error, onExpand, Modifier.weight(1f))
                if (error != null) {
                    IconButton(
                        onClick = onOpenGapBook ?: onRetry,
                        modifier = Modifier.size(MinTouchTargetSize).semantics { stateDescription = error },
                    ) {
                        Icon(
                            imageVector = if (onOpenGapBook != null) ImageVector.vectorResource(R.drawable.ic_books)
                            else Icons.Default.Refresh,
                            contentDescription = if (onOpenGapBook != null) "Open book" else "Retry",
                            tint = AarisColor.Warning,
                        )
                    }
                }
            } else {
                MiniPlayerTitle(state, onExpand, Modifier.weight(1f))
            }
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

private val ChapterPrefix = Regex("^Chapter\\s+(?=\\d)", RegexOption.IGNORE_CASE)

/** The top bar has room for one line at large text sizes. Keep the full titles for TalkBack. */
@Composable
private fun InlinePlayerTitle(state: PlayerUiState, error: String?, onExpand: () -> Unit, modifier: Modifier) {
    val singleLine = LocalDensity.current.fontScale > 1.15f
    val book = state.fictionTitle?.takeIf { it.isNotBlank() && it != state.title }
    Row(
        modifier = modifier
            .height(MinTouchTargetSize)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Open player", role = Role.Button, onClick = onExpand)
            .semantics { contentDescription = listOfNotNull(state.title, book).joinToString(", ") },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = if (singleLine) state.title.replaceFirst(ChapterPrefix, "#") else state.title,
                style = MaterialTheme.typography.titleSmall,
                color = AarisColor.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!singleLine) (error ?: book)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error == null) AarisColor.Muted else AarisColor.Warning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!singleLine && error == null) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = null,
                tint = AarisColor.Muted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
