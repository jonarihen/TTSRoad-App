package dk.perspektiva.ttsroad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A draft has the same exit rules for Back, a tab change and opening the player. Keep only the
 * requested action, scoped to this editor. Recreating the activity keeps the draft, never the action. */
internal class EditorExit {
    var dirty = false
    var busy = false
    private var pending by mutableStateOf<(() -> Unit)?>(null)
    val confirming: Boolean get() = pending != null

    fun request(navigate: () -> Unit) {
        if (busy || confirming) return
        if (dirty) pending = navigate else navigate()
    }

    fun cancel() {
        pending = null
    }

    fun discard() {
        if (busy) return
        val navigate = pending ?: return
        pending = null
        navigate()
    }
}
