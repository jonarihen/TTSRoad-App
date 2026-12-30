package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Keeping all five controls beside a chapter on a 384 dp phone left 51 dp for its title.
 * Measure the actual actions once. Move them below the title when they would crowd it,
 * including at large font sizes and when a saved chapter gains a Read along button.
 */
@Composable
internal fun ChapterRowLayout(
    modifier: Modifier,
    details: @Composable RowScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    Layout(
        modifier = modifier,
        content = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = details)
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        },
    ) { (heading, buttons), constraints ->
        val width = constraints.maxWidth
        val controls = buttons.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val inlineWidth = width - controls.width - 8.dp.roundToPx()
        val inline = inlineWidth >= 44.dp.roundToPx() + 144.sp.roundToPx()
        val text = heading.measure(constraints.copy(minWidth = 0, maxWidth = if (inline) inlineWidth else width))
        val gap = 4.dp.roundToPx()
        val height = if (inline) maxOf(text.height, controls.height) else text.height + gap + controls.height
        layout(width, height) {
            text.placeRelative(0, if (inline) (height - text.height) / 2 else 0)
            controls.placeRelative(width - controls.width, if (inline) (height - controls.height) / 2 else text.height + gap)
        }
    }
}
