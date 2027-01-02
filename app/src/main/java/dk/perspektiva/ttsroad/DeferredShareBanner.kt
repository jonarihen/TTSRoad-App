package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import kotlinx.coroutines.launch

/** Explicit resumption lets a listener fix the server or keep using another screen. */
@Composable
internal fun DeferredShareBanner(
    resolved: Boolean,
    canAdd: Boolean,
    retry: suspend () -> Unit,
    onResume: (() -> Unit) -> Unit,
) {
    val deferred by SharedFictionInbox.deferred.collectAsStateWithLifecycle()
    val link = deferred ?: return
    val scope = rememberCoroutineScope()
    var checking by remember(link) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().background(AarisColor.BgRaise).padding(start = 16.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MetaText(
            text = when {
                !resolved -> "Shared link waiting for server"
                !canAdd -> "This account cannot add shared books."
                else -> "Shared book waiting"
            },
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (canAdd || !resolved) {
            TextButton(
                enabled = !checking,
                modifier = Modifier.heightIn(min = MinTouchTargetSize),
                onClick = {
                    if (resolved) {
                        onResume { SharedFictionInbox.resume(link) }
                    } else {
                        checking = true
                        scope.launch {
                            try {
                                retry()
                            } finally {
                                checking = false
                            }
                        }
                    }
                },
            ) {
                Text(if (resolved) "Resume" else if (checking) "Checking" else "Retry")
            }
        }
        IconButton(onClick = { SharedFictionInbox.dismiss(link) }) {
            Icon(Icons.Default.Close, contentDescription = "Cancel shared link")
        }
    }
}
