package dk.perspektiva.ttsroad.data

import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import okio.Buffer

/*
 * The Fiction Hunt report, saved from the phone (#566).
 *
 * `GET /api/me/hunt/report` returns the canonical document the web's Hunt page copies and downloads:
 * the caller's private ratings, notes, references and the register of works they already know, for
 * handing to a recommender they choose. The server builds it and does the redaction. This file only
 * says which options to ask for, decides whether what came back is a report, and lays it out for a
 * file.
 *
 * Like the listening-state backup, nothing here projects the document onto a typed model, because
 * a report from a newer server has to be saved whole. Unlike the backup, it is never parsed into a
 * map either. Moshi reads every JSON number in a map as a Double, so `"version": 1` would be saved
 * as `1.0`. That is the same value to JavaScript and a different one to anything strict about the
 * schema the file declares.
 */

/** The value of the report's top-level `schema`. Anything else is not this document. */
const val HuntReportSchema = "ttsroad-fiction-hunt"

/** What a 200 that fails the check is reported as. Nothing is written for it. */
const val NotAHuntReportMessage =
    "The server did not send a complete Fiction Hunt report, so nothing was saved."

/**
 * How far back the report's recent changes and explored tags reach.
 *
 * The server's HTTP route accepts 30, 90 or no window at all. The window limits recent activity
 * only. The known-work and exclusion register, saved history and lifetime positions are always
 * complete, which is why the card says so beside the choice.
 */
enum class HuntReportWindow(val days: Int?, val label: String) {
    Last30Days(30, "30 days"),
    Last90Days(90, "90 days"),
    AllTime(null, "All time"),
}

/**
 * What to ask the server for. Every default is the web export picker's.
 *
 * The two `exclude` flags are phrased the way the web phrases them, as things to leave out, and
 * inverted on the way out to the server's `include_*` parameters.
 */
data class HuntReportOptions(
    val window: HuntReportWindow = HuntReportWindow.Last30Days,
    val excludeNotes: Boolean = false,
    val excludeTimestamps: Boolean = false,
    val detailed: Boolean = false,
)

/** Outcome of asking for the report, shaped like [EbookExportResult]. */
sealed interface HuntReportResult {
    /** [json] is the server's document, checked and indented, ready to write to a file. */
    data class Ready(val json: String) : HuntReportResult

    /** The server answered, and not with a report. [message] is its own `detail` when it sent one. */
    data class Refused(val message: String) : HuntReportResult

    /** This server has no Fiction Hunt. Nothing was asked. */
    data object Unsupported : HuntReportResult
}

/**
 * The text to save for [raw], or null when [raw] is not a complete versioned report.
 *
 * The check is the one the web export makes before it offers a download: a JSON object whose
 * `schema` is [HuntReportSchema], whose `version` is a whole number of at least 1, and whose
 * `fictions` and `exclusions` are arrays. Nothing else is required, so fields a newer server adds
 * pass through untouched.
 *
 * The output has the web download's two-space indentation. Every key, string, boolean and null is
 * written as it was read, and every number is copied as the literal the server sent.
 */
fun huntReportFileContents(raw: String): String? {
    if (!isCompleteHuntReport(raw)) return null
    return runCatching {
        val output = Buffer()
        JsonWriter.of(output).use { writer ->
            writer.indent = "  "
            // Off by default in Moshi, which drops a null member rather than writing it. In this
            // document a null is the answer. It is what a redacted note reads as, and what an
            // unknown percentage reads as.
            writer.serializeNulls = true
            copyJsonValue(JsonReader.of(Buffer().writeUtf8(raw)), writer)
        }
        output.writeUtf8("\n")
        output.readUtf8()
    }.getOrNull()
}

/** A dated default name, as with the backup, so two exports do not land on top of each other. */
fun huntReportFileName(now: Date = Date()): String =
    "ttsroad-fiction-hunt-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)}.json"

/**
 * The web's check, read off the top level with a streaming reader.
 *
 * Streaming rather than parsing to a map, so a large report is not held twice just to read four
 * fields. A strict reader rejects anything that is not JSON, including the HTML page a proxy in
 * front of the server might answer with.
 */
private fun isCompleteHuntReport(raw: String): Boolean {
    var schema: String? = null
    var version: Long? = null
    var hasFictions = false
    var hasExclusions = false
    val wellFormed = runCatching {
        val reader = JsonReader.of(Buffer().writeUtf8(raw))
        reader.beginObject()
        while (reader.hasNext()) {
            val name = reader.nextName()
            val token = reader.peek()
            when {
                name == "schema" && token == JsonReader.Token.STRING -> schema = reader.nextString()
                // Peeked first because Moshi's nextLong also accepts a quoted number, which the
                // web's Number.isInteger would not. A fractional version throws, failing the check.
                name == "version" && token == JsonReader.Token.NUMBER -> version = reader.nextLong()
                else -> {
                    if (name == "fictions") hasFictions = token == JsonReader.Token.BEGIN_ARRAY
                    if (name == "exclusions") hasExclusions = token == JsonReader.Token.BEGIN_ARRAY
                    reader.skipValue()
                }
            }
        }
        reader.endObject()
        // One document, and only one: trailing content after it is not a report.
        reader.peek() == JsonReader.Token.END_DOCUMENT
    }.getOrDefault(false)
    return wellFormed && schema == HuntReportSchema && (version ?: 0) >= 1 && hasFictions && hasExclusions
}

/**
 * Copy one value from [reader] to [writer], token by token.
 *
 * Numbers go through [JsonWriter.valueSink] as the literal [JsonReader.nextString] returns for
 * them, rather than through a Double or a Long, so `12.0` stays `12.0` and a large integer keeps
 * every digit. The reader's nesting limit bounds the recursion.
 */
private fun copyJsonValue(reader: JsonReader, writer: JsonWriter) {
    when (reader.peek()) {
        JsonReader.Token.BEGIN_OBJECT -> {
            reader.beginObject()
            writer.beginObject()
            while (reader.hasNext()) {
                writer.name(reader.nextName())
                copyJsonValue(reader, writer)
            }
            reader.endObject()
            writer.endObject()
        }
        JsonReader.Token.BEGIN_ARRAY -> {
            reader.beginArray()
            writer.beginArray()
            while (reader.hasNext()) copyJsonValue(reader, writer)
            reader.endArray()
            writer.endArray()
        }
        JsonReader.Token.STRING -> writer.value(reader.nextString())
        JsonReader.Token.NUMBER -> {
            val literal = reader.nextString()
            writer.valueSink().use { it.writeUtf8(literal) }
        }
        JsonReader.Token.BOOLEAN -> writer.value(reader.nextBoolean())
        JsonReader.Token.NULL -> {
            reader.nextNull<Unit>()
            writer.nullValue()
        }
        else -> error("Unexpected ${reader.peek()} at ${reader.path}")
    }
}
