package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.ChapterNotificationFiction
import dk.perspektiva.ttsroad.ui.AarisColor

/** The covers preview the loaded books. Counts come from the server, including unread pages. */
@Composable
internal fun ChapterUpdatesCard(
    books: List<ChapterNotificationFiction>,
    summary: String,
    onOpen: () -> Unit,
) {
    val largeText = LocalDensity.current.fontScale > 1.4f
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(
                Brush.linearGradient(
                    listOf(lerp(AarisColor.BgRaise, AarisColor.Accent, 0.18f), AarisColor.BgRaise),
                ),
            )
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 88.dp)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (books.isEmpty() || largeText) {
            Icon(painterResource(R.drawable.ic_notifications_active_outlined), contentDescription = null, tint = AarisColor.Accent)
        } else {
            Box(Modifier.size((46 + 14 * (books.size - 1)).dp, 66.dp)) {
                for (i in books.indices.reversed()) {
                    val book = books[i]
                    CoverFill(
                        imageUrl = book.coverImageUrl,
                        fallback = book.title,
                        modifier = Modifier.offset(x = (14 * i).dp, y = (2 * i).dp)
                            .size(46.dp, (66 - 4 * i).dp)
                            .shadow(4.dp, MaterialTheme.shapes.extraSmall),
                    )
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("New chapters", style = MaterialTheme.typography.titleLarge, color = AarisColor.Ink)
            Text(
                text = summary.ifEmpty { "Updates from books you follow" },
                style = MaterialTheme.typography.bodyMedium,
                color = if (summary.isEmpty()) AarisColor.Muted else AarisColor.Accent,
            )
        }
        if (!largeText) Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = AarisColor.Muted)
    }
}
