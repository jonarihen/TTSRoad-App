package dk.perspektiva.ttsroad

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.mapSaver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.AddFictionOptions
import dk.perspektiva.ttsroad.data.FictionAddResult
import dk.perspektiva.ttsroad.data.InitialSync
import dk.perspektiva.ttsroad.data.KnownBook
import dk.perspektiva.ttsroad.data.SyncDirection
import dk.perspektiva.ttsroad.data.SyncMode
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The visible count, summary and submitted window all come from this same draft. */
internal data class BookImportDraft(
    val url: String = "",
    val options: AddFictionOptions = AddFictionOptions(),
    val count: String = InitialSync.DefaultPartialLimit.toString(),
    val stripOverride: Boolean? = null,
) {
    val countValid: Boolean
        get() = options.sync.mode != SyncMode.Partial || validCount(count) != null

    fun withCount(text: String): BookImportDraft = copy(
        count = text,
        options = options.copy(sync = options.sync.copy(limit = validCount(text) ?: InitialSync.DefaultPartialLimit)),
    )

    fun requestOptions(stripRepeated: Boolean): AddFictionOptions {
        check(countValid)
        return options.copy(stripRepeatedSections = stripRepeated)
    }

    companion object {
        private fun validCount(text: String): Int? =
            text.takeIf { it.length in 1..4 && it.all(Char::isDigit) }?.toIntOrNull()
                ?.takeIf { it in InitialSync.MinLimit..InitialSync.MaxLimit }

        val Saver = mapSaver(
            save = { draft: BookImportDraft ->
                mapOf(
                    "url" to draft.url,
                    "mode" to draft.options.sync.mode.name,
                    "direction" to draft.options.sync.direction.name,
                    "count" to draft.count,
                    "voice" to draft.options.voice,
                    "rate" to draft.options.rate,
                    "enabled" to draft.options.enabled,
                    "skip" to draft.options.skipAnnouncements,
                    "strip" to draft.stripOverride,
                )
            },
            restore = { saved ->
                BookImportDraft(
                    url = saved["url"] as String,
                    options = AddFictionOptions(
                        sync = InitialSync(
                            mode = SyncMode.valueOf(saved["mode"] as String),
                            direction = SyncDirection.valueOf(saved["direction"] as String),
                        ),
                        voice = saved["voice"] as String?,
                        rate = saved["rate"] as String?,
                        enabled = saved["enabled"] as Boolean,
                        skipAnnouncements = saved["skip"] as Boolean,
                    ),
                    stripOverride = saved["strip"] as Boolean?,
                ).withCount(saved["count"] as String)
            },
        )
    }
}

internal enum class ImportStep { Checking, Adding, Uploading }

internal data class ImportSubmission(
    val id: String,
    val step: ImportStep,
    val known: KnownBook? = null,
    val result: FictionAddResult? = null,
)

/**
 * The request belongs to the activity across recreation. A newly composed sheet consumes the
 * outcome only with its own saved identifier. Never replay a POST to reconstruct missing state.
 */
internal class BookImportOwner : ViewModel() {
    private val current = MutableStateFlow<ImportSubmission?>(null)
    val submission = current.asStateFlow()

    fun start(
        step: ImportStep,
        check: (suspend () -> KnownBook?)? = null,
        send: suspend () -> FictionAddResult,
    ): String {
        val work = ImportSubmission(UUID.randomUUID().toString(), step)
        current.value = work
        viewModelScope.launch {
            if (check != null) {
                val known = try {
                    check()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A Hunt lookup is a courtesy. Its absence does not prevent adding a book.
                    null
                }
                if (current.value?.id != work.id) return@launch
                if (known != null) {
                    current.value = work.copy(known = known)
                    return@launch
                }
                current.value = work.copy(step = ImportStep.Adding)
            }
            val result = try {
                send()
            } catch (e: CancellationException) {
                throw e
            } catch (failure: Exception) {
                val fallback = if (step == ImportStep.Uploading) "Could not upload that book." else "Could not add this book."
                FictionAddResult.Refused(failure.userMessage(fallback))
            }
            if (current.value?.id == work.id) current.value = work.copy(result = result)
        }
        return work.id
    }

    fun acknowledge(id: String) {
        if (current.value?.id == id) current.value = null
    }
}

@Composable
internal fun rememberBookImportOwner(): BookImportOwner {
    val activity = LocalActivity.current as ComponentActivity
    return remember(activity) { ViewModelProvider(activity)[BookImportOwner::class.java] }
}
