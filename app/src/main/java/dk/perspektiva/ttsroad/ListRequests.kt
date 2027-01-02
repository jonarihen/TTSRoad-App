package dk.perspektiva.ttsroad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.ErrorLine
import dk.perspektiva.ttsroad.ui.MetaText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Each screen owns one instance on the main thread. A write invalidates older reads, even
 * when the HTTP response is already on its way back. A follow-up read cannot erase its error. */
internal class ListRequests(private val scope: CoroutineScope) {
    private var generation = 0L
    var loading by mutableStateOf(true)
        private set
    var busy by mutableStateOf(false)
        private set
    private var readError by mutableStateOf<String?>(null)
    private var actionError by mutableStateOf<String?>(null)
    val error: String? get() = actionError ?: readError

    fun dismiss() {
        actionError = null
        readError = null
    }

    fun <T> load(failure: String, read: suspend () -> T, apply: (T) -> Unit) {
        if (busy) return
        val request = ++generation
        loading = true
        readError = null
        scope.launch {
            try {
                val result = read()
                if (request == generation) apply(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request == generation) readError = e.userMessage(failure)
            } finally {
                if (request == generation) loading = false
            }
        }
    }

    fun write(failure: String, after: () -> Unit = {}, action: suspend () -> Unit) {
        if (busy) return
        ++generation
        loading = false
        busy = true
        dismiss()
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                actionError = e.userMessage(failure)
            } finally {
                busy = false
            }
            after()
        }
    }
}

/** Keep the most recent choice while a PATCH is running. Saved state changes only after
 * acknowledgement, and a failure of the last choice triggers a fresh read of the server. */
internal class QueueEndChoice(private val requests: ListRequests) {
    var pending by mutableStateOf<String?>(null)
        private set

    fun select(value: String, save: suspend (String) -> Boolean, saved: (String) -> Unit, refresh: () -> Unit) {
        if (pending != null) {
            pending = value
            return
        }
        if (requests.busy) return
        pending = value
        requests.write("Could not save that setting", after = { if (requests.error != null) refresh() }) {
            try {
                while (true) {
                    val choice = pending ?: break
                    val ok = save(choice)
                    if (ok) saved(choice)
                    if (choice == pending) {
                        check(ok) { "Could not save that setting" }
                        break
                    }
                }
            } finally {
                pending = null
            }
        }
    }
}

/** A notice stays in view even after scrolling to the last chapter or device. */
@Composable
internal fun ActionNotice(message: String, error: Boolean, dismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val body = Modifier.weight(1f).heightIn(max = 144.dp).verticalScroll(rememberScrollState())
        if (error) {
            ErrorLine(message, body)
        } else {
            MetaText(text = message, color = AarisColor.Ok, modifier = body)
        }
        TextButton(onClick = dismiss) { Text("Dismiss") }
    }
}

@Composable
internal fun FeedbackColumn(
    padding: PaddingValues,
    error: String?,
    dismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(padding)) {
        error?.let { ActionNotice(it, error = true, dismiss) }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}
