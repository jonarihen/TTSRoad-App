package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.ReaderPalette

/** Always outside the scrolling chapter so opening Appearance does not lose the current passage. */
@Composable
internal fun ReaderTools(
    palette: ReaderPalette,
    following: Boolean,
    canFollow: Boolean,
    hasPlayback: Boolean,
    onAppearance: () -> Unit,
    onPauseFollowing: () -> Unit,
    onCatchUp: () -> Unit,
) {
    HorizontalDivider(color = palette.line)
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TextButton(onClick = onAppearance, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
            Text("Appearance", color = palette.accent)
        }
        if (!following && hasPlayback) {
            TextButton(onClick = onCatchUp, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
                Text("Back to current", color = palette.accent)
            }
        } else if (following && canFollow) {
            TextButton(onClick = onPauseFollowing, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
                Text("Pause following", color = palette.accent)
            }
        }
    }
}
