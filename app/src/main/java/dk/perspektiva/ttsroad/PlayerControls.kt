package dk.perspektiva.ttsroad

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.formatSkipInterval
import dk.perspektiva.ttsroad.player.PlayerUiState
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize

/** A paused buffer must stay paused. Both surfaces use the same icon and action while waiting. */
@Composable
internal fun PlayPauseControl(state: PlayerUiState, onClick: () -> Unit, compact: Boolean = false) {
    val size = if (compact) MinTouchTargetSize else 72.dp
    val tint = if (state.hasMedia) AarisColor.Bg else AarisColor.Disabled
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (state.hasMedia) AarisColor.Accent else AarisColor.Line)
            .clickable(enabled = state.hasMedia, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = if (state.canPause) "Pause" else "Play"
                if (state.waitingForAudio) stateDescription = state.waitingDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (state.canPause) ImageVector.vectorResource(R.drawable.ic_pause) else Icons.Default.PlayArrow,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.53f),
        )
        if (state.waitingForAudio) {
            CircularProgressIndicator(
                modifier = Modifier.size(size - 8.dp).clearAndSetSemantics {},
                strokeWidth = 2.dp,
                color = tint,
            )
        }
    }
}

@Composable
internal fun ChapterControl(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(MinTouchTargetSize)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) AarisColor.Muted else AarisColor.Disabled,
            modifier = Modifier.size(26.dp),
        )
    }
}

/** Draw the actual interval inside the arrow, including 15, 45 and 60 seconds. */
@Composable
internal fun SkipControl(intervalMs: Long, forward: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val tint = if (enabled) AarisColor.Ink else AarisColor.Disabled
    val description = (if (forward) "Forward " else "Back ") + formatSkipInterval(intervalMs)
    Box(
        modifier = Modifier
            .size(MinTouchTargetSize)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(32.dp)) {
            val side = size.minDimension
            val stroke = 2.dp.toPx()
            scale(scaleX = if (forward) -1f else 1f, scaleY = 1f) {
                drawArc(
                    color = tint,
                    startAngle = -90f,
                    sweepAngle = 300f,
                    useCenter = false,
                    topLeft = Offset(side * 0.10f, side * 0.16f),
                    size = Size(side * 0.80f, side * 0.80f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                val tip = Offset(side * 0.46f, side * 0.16f)
                drawLine(tint, tip, Offset(side * 0.59f, side * 0.04f), stroke, StrokeCap.Round)
                drawLine(tint, tip, Offset(side * 0.59f, side * 0.28f), stroke, StrokeCap.Round)
            }
        }
        // The digits are part of the glyph. The scalable spoken label is on the outer button.
        val numberSize = with(LocalDensity.current) { 11.dp.toSp() }
        Text(
            text = (intervalMs / 1000).toString(),
            color = tint,
            fontWeight = FontWeight.Bold,
            fontSize = numberSize,
            lineHeight = numberSize,
            modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics {},
        )
    }
}

/** Keep Material's drag, keyboard and accessibility behavior with one continuous buffered track. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeekSlider(
    positionMs: Float,
    durationMs: Long,
    bufferedPercentage: Int,
    onDrag: (Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val duration = durationMs.coerceAtLeast(1L).toFloat()
    val buffered = bufferedPercentage.coerceIn(0, 100) / 100f
    val active = if (durationMs > 0) AarisColor.Accent else AarisColor.Disabled
    Slider(
        value = positionMs.coerceIn(0f, duration),
        onValueChange = onDrag,
        onValueChangeFinished = onRelease,
        valueRange = 0f..duration,
        enabled = durationMs > 0,
        modifier = modifier.heightIn(min = MinTouchTargetSize),
        thumb = {
            // Material measures the interactive track from the thumb. Keep the handle
            // slim without shrinking the slider's drag and accessibility bounds.
            Box(Modifier.height(MinTouchTargetSize), contentAlignment = Alignment.Center) {
                Box(Modifier.size(16.dp).background(active, CircleShape))
            }
        },
        track = { slider ->
            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(AarisColor.Line)) {
                if (durationMs > 0 && buffered > 0) {
                    Box(Modifier.fillMaxWidth(buffered).height(5.dp).background(AarisColor.ControlOutline, CircleShape))
                }
                Box(
                    Modifier.fillMaxWidth((slider.value / duration).coerceIn(0f, 1f))
                        .height(5.dp)
                        .background(active, CircleShape),
                )
            }
        },
    )
}

/** Keep the hit area outside the small visible surface and expose a name on long press. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerIconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    badge: String? = null,
    accent: Boolean = false,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(contentDescription) } },
        state = rememberTooltipState(),
    ) {
        Box(
            modifier = Modifier
                .sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
                .clip(CircleShape)
                .clickable(onClick = onClick, role = Role.Button)
                .semantics(mergeDescendants = true) { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .background(if (accent) AarisColor.Accent.copy(alpha = 0.13f) else AarisColor.BgRaise, CircleShape)
                    .padding(horizontal = if (badge == null) 9.dp else 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (accent) AarisColor.Accent else AarisColor.Ink,
                    modifier = Modifier.size(20.dp),
                )
                badge?.let {
                    Text(
                        text = it,
                        modifier = Modifier.widthIn(max = 108.dp),
                        color = AarisColor.Ink,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Speed and timer open sheets. Skip silence is a switch, with a persistent visible state. */
@Composable
internal fun PlayerSetting(
    label: String,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    active: Boolean = false,
    isSwitch: Boolean = false,
) {
    val action = if (isSwitch) {
        Modifier.toggleable(value = active, enabled = enabled, role = Role.Switch) { onClick() }
    } else {
        Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    }
    Box(
        modifier = Modifier
            .sizeIn(minWidth = MinTouchTargetSize, minHeight = MinTouchTargetSize)
            .clip(CircleShape)
            .then(action)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                !enabled -> AarisColor.Disabled
                active -> AarisColor.Accent
                else -> AarisColor.Ink
            },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .background(if (active) AarisColor.Accent.copy(alpha = 0.13f) else AarisColor.BgRaise, CircleShape)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        )
    }
}
