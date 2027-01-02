package dk.perspektiva.ttsroad

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.FictionUpdateRequest
import dk.perspektiva.ttsroad.data.formatFictionTags
import dk.perspektiva.ttsroad.data.normaliseVoiceRate
import dk.perspektiva.ttsroad.data.parseFictionTags

/** Only deliberate edits survive recreation. Unedited fields always follow the book shown. */
internal enum class BookField(val label: String, val read: (FictionSummary) -> String) {
    Title("Title", { it.title }),
    Author("Author", { it.author.orEmpty() }),
    Synopsis("Synopsis", { it.description.orEmpty() }),
    Tags("Tags", { formatFictionTags(it.tags) }),
    Voice("Voice", { it.voice.orEmpty() }),
    Rate("Narration rate", { it.rate.orEmpty() }),
    ;

    fun normalized(text: String): String = when (this) {
        Tags -> formatFictionTags(parseFictionTags(text))
        Rate -> normaliseVoiceRate(text) ?: text.trim()
        else -> text.trim()
    }
}

internal data class BookConflict(val field: BookField, val serverValue: String, val typed: String)

internal fun List<BookConflict>.warning(): String = joinToString("\n\n") { conflict ->
    val server = conflict.serverValue.ifEmpty { "(empty)" }
    val local = conflict.typed.ifEmpty { "(empty)" }
    "${conflict.field.label} on the server\n$server\n\nYour edit\n$local"
} + "\n\nSaving replaces these fields for everyone. Cancel to review your edits."

internal class BookEditorFields {
    private data class Edit(val original: String, val text: String)

    private val edits = mutableStateMapOf<BookField, Edit>()

    fun read(book: FictionSummary, field: BookField): String = edits[field]?.text ?: field.read(book)

    fun change(book: FictionSummary, field: BookField, text: String) {
        val current = field.read(book)
        val original = edits[field]?.original ?: current
        if (text == current || text == original) edits.remove(field)
        else edits[field] = Edit(original, text)
    }

    /** Compare only the fields in this PATCH. A poll can change unrelated fields at any time. */
    fun check(latest: FictionSummary, request: FictionUpdateRequest): CheckedBookEdit {
        val conflicts = mutableListOf<BookConflict>()
        fun wanted(field: BookField, value: String?): Boolean {
            val edit = edits[field] ?: return false
            if (value == null) return false
            val before = field.normalized(edit.original)
            val now = field.normalized(field.read(latest))
            if (value == before || value == now) return false
            if (now != before) conflicts += BookConflict(field, now, value)
            return true
        }
        val remaining = request.copy(
            title = request.title?.takeIf { wanted(BookField.Title, it) },
            author = request.author?.takeIf { wanted(BookField.Author, it) },
            description = request.description?.takeIf { wanted(BookField.Synopsis, it) },
            tags = request.tags?.takeIf { wanted(BookField.Tags, formatFictionTags(it)) },
            voice = request.voice?.takeIf { wanted(BookField.Voice, it) },
            rate = request.rate?.takeIf { wanted(BookField.Rate, it) },
        )
        return CheckedBookEdit(remaining.takeUnless { it == FictionUpdateRequest() }, conflicts)
    }

    companion object {
        // Only changed fields take up space in saved state. Their originals are needed for
        // conflict detection even when a fresh chapter response restores the editor.
        val Saver = listSaver<BookEditorFields, String>(
            save = { state ->
                state.edits.flatMap { (field, edit) -> listOf(field.name, edit.original, edit.text) }
            },
            restore = { saved ->
                BookEditorFields().apply {
                    saved.chunked(3).forEach { (field, original, text) ->
                        edits[BookField.valueOf(field)] = Edit(original, text)
                    }
                }
            },
        )
    }
}

internal data class CheckedBookEdit(val patch: FictionUpdateRequest?, val conflicts: List<BookConflict>)

@Composable
internal fun rememberBookEditorFields(fictionId: Int): BookEditorFields =
    rememberSaveable(fictionId, saver = BookEditorFields.Saver) { BookEditorFields() }
