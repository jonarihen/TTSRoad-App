package dk.perspektiva.ttsroad.data

import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.buffer
import okio.sink
import okio.source

internal class InvalidListeningBackup(message: String = "That file is not a listening-state backup.") :
    IllegalArgumentException(message)

/**
 * The export can be hundreds of MB. Keep it in an open, unlinked file, so a failed read, a
 * cancelled picker or process death leaves no copy on disk. A small first pass checks the
 * envelope. The normal save and upload paths copy the original JSON tokens verbatim, including
 * nulls, unknown fields, integer versions and numbers too large to represent as a Double.
 */
class ListeningStateBackup private constructor(
    private val file: FileInputStream,
    private val header: BackupHeader,
) : Closeable {
    companion object {
        internal fun read(
            input: InputStream,
            cacheDir: File,
            maxBytes: Long = 256L * 1024 * 1024,
        ): ListeningStateBackup {
            val path = File.createTempFile("listening-", ".tmp", cacheDir)
            var stream: FileInputStream? = null
            try {
                path.outputStream().use { output ->
                    stream = path.inputStream()
                    check(path.delete()) { "Could not prepare private backup storage." }
                    val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
                    var size = 0L
                    while (true) {
                        val count = input.read(chunk)
                        if (count < 0) break
                        size += count
                        if (size > maxBytes) throw InvalidListeningBackup("This backup is too large to restore.")
                        output.write(chunk, 0, count)
                    }
                }
                val data = checkNotNull(stream)
                val header = try {
                    val reader = data.readerFromStart()
                    val result = reader.backupHeader()
                    if (reader.peek() != JsonReader.Token.END_DOCUMENT) throw InvalidListeningBackup()
                    result
                } catch (_: java.io.IOException) {
                    throw InvalidListeningBackup()
                } catch (_: com.squareup.moshi.JsonDataException) {
                    throw InvalidListeningBackup()
                }
                return ListeningStateBackup(data, header)
            } catch (e: Throwable) {
                stream?.close()
                throw e
            } finally {
                if (path.exists()) path.delete()
            }
        }
    }

    override fun close() = file.close()

    fun writeTo(output: OutputStream) {
        val sink = output.sink().buffer()
        copyDocument(sink)
        sink.flush()
    }

    internal fun requestBody() = object : RequestBody() {
        override fun contentType() = "application/json".toMediaType()

        override fun writeTo(sink: BufferedSink) {
            sink.writeUtf8("{\"document\":")
            copyDocument(sink)
            sink.writeUtf8("}")
        }
    }

    private fun copyDocument(sink: BufferedSink) {
        val reader = file.readerFromStart()
        if (header.wrapped) {
            reader.beginObject()
            while (reader.nextName() != "document") reader.skipValue()
        }
        if (header.legacy) {
            val writer = JsonWriter.of(sink).apply { serializeNulls = true }
            copyLegacyBackup(reader, writer, LegacyField.Document)
            writer.flush()
        } else {
            reader.nextSource().use { sink.writeAll(it) }
        }
    }
}

private fun FileInputStream.readerFromStart(): JsonReader {
    channel.position(0)
    return JsonReader.of(source().buffer())
}

private data class BackupHeader(val wrapped: Boolean, val legacy: Boolean)

private fun JsonReader.backupHeader(wrapped: Boolean = false): BackupHeader {
    if (peek() != JsonReader.Token.BEGIN_OBJECT) throw InvalidListeningBackup()
    var nested: BackupHeader? = null
    var format: String? = null
    var version: String? = null
    var fictions = false
    beginObject()
    while (hasNext()) {
        when (nextName()) {
            "document" -> {
                if (wrapped || nested != null) throw InvalidListeningBackup()
                nested = backupHeader(wrapped = true)
            }
            "format" -> {
                if (format != null || peek() != JsonReader.Token.STRING) throw InvalidListeningBackup()
                format = nextString()
            }
            "format_version" -> {
                if (version != null || peek() != JsonReader.Token.NUMBER) throw InvalidListeningBackup()
                version = nextString()
            }
            "fictions" -> {
                if (fictions || peek() != JsonReader.Token.BEGIN_ARRAY) throw InvalidListeningBackup()
                fictions = true
                skipValue()
            }
            else -> skipValue()
        }
    }
    endObject()
    if (nested != null && format == null && version == null && !fictions) return nested
    if (nested != null || format != "ttsroad-listening-state" || !fictions || version == null) {
        throw InvalidListeningBackup()
    }
    if (version != "1" && version != "1.0") {
        throw InvalidListeningBackup("Unsupported listening-state backup version. Check for an app update.")
    }
    return BackupHeader(wrapped, legacy = version == "1.0")
}

/**
 * Older Android exports ran every number through Double and omitted null object fields.
 * Only repair known integer slots and required nullable activity fields in that specific
 * format. In particular a 'version' or 'score' inside arbitrary progress data stays opaque.
 */
private enum class LegacyField {
    Document, Hunt, Profile, Preferences, Fiction, Change, Snapshot, Feedback, Ratings, Rating,
    Activity, Day, Entry, Identity, Exploration, Signal, Progress, Words, Completion, Position, Chapter, Integer;

    fun child(key: String): LegacyField? = when (this) {
        Document -> when (key) {
            "format_version" -> Integer
            "hunt" -> Hunt
            else -> null
        }
        Hunt -> when (key) {
            "version" -> Integer
            "profile" -> Profile
            "fictions" -> Fiction
            "activity" -> Activity
            else -> null
        }
        Profile -> if (key == "data") Preferences else null
        Preferences -> if (key == "retention_days" || key == "minimum_backlog_words") Integer else null
        Fiction, Snapshot -> when (key) {
            "feedback" -> Feedback
            "history" -> Change
            "progress", "retained_progress" -> Progress
            else -> null
        }
        Change -> if (key == "snapshot") Snapshot else null
        Feedback -> if (key == "ratings") Ratings else null
        Ratings -> Rating
        Rating -> if (key == "score") Integer else null
        Activity -> when (key) {
            "version" -> Integer
            "days" -> Day
            else -> null
        }
        Day -> when (key) {
            "version", "dropped" -> Integer
            "entries" -> Entry
            else -> null
        }
        Entry -> when (key) {
            "identity" -> Identity
            "exploration" -> Exploration
            else -> null
        }
        Exploration -> Signal
        Signal -> if (key == "tag_opens" || key == "fiction_visits") Integer else null
        Progress -> when (key) {
            "words" -> Words
            "completion" -> Completion
            "current_position" -> Position
            else -> null
        }
        Position -> if (key == "chapter") Chapter else null
        Identity, Integer, Words, Completion, Chapter -> null
    }
}

private fun copyLegacyBackup(reader: JsonReader, writer: JsonWriter, field: LegacyField?) {
    when {
        field == null -> copyJsonValue(reader, writer)
        field == LegacyField.Integer && reader.peek() == JsonReader.Token.NUMBER -> {
            val number = reader.nextString()
            // Bound the exponent/precision work even for a hand-edited file. Never round.
            val exact = number.takeIf { it.length <= 32 }?.toBigDecimalOrNull()
                ?.takeIf { it.scale() in -18..18 }?.let { runCatching { it.longValueExact() }.getOrNull() }
            if (exact != null) writer.value(exact) else writer.valueSink().use { it.writeUtf8(number) }
        }
        reader.peek() == JsonReader.Token.BEGIN_OBJECT -> {
            val missing = when (field) {
                // The server compares immutable history snapshots including explicit nulls.
                // Its v1 legacy_position_snapshot template always carries these slots. Restore
                // missing nulls only for these records, never for a user-defined progress map.
                LegacyField.Progress -> mutableSetOf(
                    "snapshot_at", "chapters_imported", "chapters_excluded", "chapters_playable",
                    "chapters_unavailable", "chapters_started", "chapters_marked_played",
                    "playable_chapters_accounted_for", "playable_chapter_equivalents",
                    "playable_fraction_unknown_chapters", "progress_percent", "available_audio_seconds",
                    "known_available_audio_seconds", "missing_playable_durations", "progress_equivalent_seconds",
                    "known_progress_equivalent_seconds", "remaining_audio_seconds", "missing_progress_durations",
                    "measured_playback_seconds", "measured_playback_window_days", "historical_sessions",
                    "replays", "resumptions", "first_listened_at", "earliest_remaining_last_listened_at",
                    "last_recorded_listened_at", "first_recorded_snapshot_at", "last_recorded_snapshot_at",
                    "coverage_since", "coverage_since_precision", "current_position",
                )
                LegacyField.Words -> mutableSetOf(
                    "cached_total", "cached_chapters", "missing_chapters", "estimated_consumed",
                    "estimated_consumed_known_subtotal", "missing_consumed_chapters", "estimated_fraction",
                )
                LegacyField.Completion -> mutableSetOf(
                    "available_playable_accounted_for", "caught_up", "story_completed", "source_story_completed",
                )
                LegacyField.Position -> mutableSetOf("last_recorded_listened_at")
                LegacyField.Chapter -> mutableSetOf("source_id", "chapter_number")
                LegacyField.Day -> mutableSetOf("measured_seconds", "content_seconds")
                LegacyField.Entry -> mutableSetOf("identity")
                LegacyField.Identity -> mutableSetOf("author")
                else -> null
            }
            var known = field != LegacyField.Progress
            reader.beginObject()
            writer.beginObject()
            while (reader.hasNext()) {
                val name = reader.nextName()
                missing?.remove(name)
                writer.name(name)
                if (field == LegacyField.Progress && name == "measurement_basis" && reader.peek() == JsonReader.Token.STRING) {
                    val basis = reader.nextString()
                    known = basis == "legacy_position_snapshot"
                    writer.value(basis)
                } else {
                    copyLegacyBackup(reader, writer, field.child(name))
                }
            }
            if (known) missing?.forEach { writer.name(it).nullValue() }
            reader.endObject()
            writer.endObject()
        }
        reader.peek() == JsonReader.Token.BEGIN_ARRAY -> {
            reader.beginArray()
            writer.beginArray()
            while (reader.hasNext()) copyLegacyBackup(reader, writer, field)
            reader.endArray()
            writer.endArray()
        }
        else -> copyJsonValue(reader, writer)
    }
}

/**
 * What a restore actually did, in the server's own numbers.
 *
 * The import is a merge, so "ok" alone cannot distinguish a backup that restored four hundred
 * positions from one that was already fully applied — and the second is exactly what someone
 * restoring the wrong file would see. Any integer the report carries is worth showing, including
 * keys this build has never heard of.
 */
fun listeningStateImportSummary(report: Map<String, Any?>?): String {
    val counts = report.orEmpty().mapNotNull { (key, value) ->
        if (key == "hunt" && value is Map<*, *>) {
            // Only read these counters. A report extension may contain the listener's private text.
            val books = (value["fictions_added"] as? Number)?.toInt() ?: 0
            val changes = (value["changes_added"] as? Number)?.toInt() ?: 0
            return@mapNotNull buildList {
                if (books > 0) add(if (books == 1) "1 Hunt book added" else "$books Hunt books added")
                if (changes > 0) add(if (changes == 1) "1 Hunt change added" else "$changes Hunt changes added")
                if (value["profile_restored"] == true) add("Hunt profile updated")
                if (value["profile_restored"] == false) add("Hunt profile unchanged")
            }.takeIf { it.isNotEmpty() }?.joinToString(", ")
        }
        val count = when {
            key == "fictions_missing" && value is List<*> -> value.size
            value is Number -> value.toInt()
            else -> return@mapNotNull null
        }
        if (count <= 0) return@mapNotNull null
        fun counted(noun: String) = if (count == 1) "1 $noun" else "$count ${noun}s"
        when (key) {
            "fictions_matched" -> "${counted("book")} matched"
            "fictions_missing" -> "${counted("book")} unavailable"
            "chapters_missing" -> "${counted("chapter")} unavailable"
            "playback_restored" -> "${counted("position")} restored"
            "playback_skipped_older" -> "${counted("position")} kept from the server"
            "bookmarks_restored" -> "${counted("bookmark")} added"
            "bookmarks_already_present" -> "${counted("bookmark")} already saved"
            "bookmarks_skipped_full" -> "${counted("bookmark")} skipped because the account is full"
            else -> "$count ${key.replace('_', ' ')}"
        }
    }
    return if (counts.isEmpty()) {
        "Restored. Nothing in that file was newer than what the account already had."
    } else {
        "Restore complete. ${counts.joinToString(", ")}."
    }
}

/** A dated default name, so two backups do not land on top of each other in the same folder. */
fun listeningStateFileName(now: Date = Date()): String =
    "ttsroad-listening-state-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)}.json"
