package dk.perspektiva.ttsroad.data

import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reading and writing the backup file (#116).
 *
 * The file comes out of a system picker, so *any* file on the device can be handed to it. The rules
 * that matter are therefore about refusing gracefully — a picked photo is an ordinary outcome, not
 * a fault — and about never trimming a document from a server newer than this build, because the
 * trimming would only be discovered on the day the backup was needed.
 */
class ListeningStateBackupTest {

    @get:org.junit.Rule val cache = org.junit.rules.TemporaryFolder()

    private val document = """{"format":"ttsroad-listening-state","format_version":1,"fictions":[],"future":[null,9007199254740993,12.0,12.3456,1e-10]}"""

    private fun roundTrip(json: String, limit: Long = 256L * 1024 * 1024): String {
        val output = java.io.ByteArrayOutputStream()
        ListeningStateBackup.read(json.byteInputStream(), cache.root, limit).use {
            assertTrue(cache.root.listFiles()!!.isEmpty())
            it.writeTo(output)
            val upload = okio.Buffer()
            it.requestBody().writeTo(upload)
            assertEquals("""{"document":${output.toString("UTF-8")}}""", upload.readUtf8())
        }
        return output.toString("UTF-8")
    }

    @Test
    fun `web file and mobile envelope preserve exact JSON types including unknown fields`() {
        assertEquals(document, roundTrip(document))
        assertEquals(document, roundTrip("""{"api_version":1,"document":$document,"extra":false}"""))
    }

    @Test
    fun `only exact legacy integer fields and omitted nullable activity fields are repaired`() {
        val file = """{"format":"ttsroad-listening-state","format_version":1.0,"fictions":[{"position":12.5,"version":1.0}],
            "hunt":{"version":1.0,"profile":{"data":{"retention_days":90.0,"minimum_backlog_words":1.0E7}},
            "fictions":[{"feedback":{"ratings":{"plot":{"score":4.0}}},"history":[{"snapshot":{"feedback":{"ratings":{"plot":{"score":3.0}}}}}],"progress":{"score":2.0}}],
            "activity":{"version":1.0,"days":[{"version":2.0,"dropped":0.0,"entries":[{"exploration":{"x":{"tag_opens":1.0,"fiction_visits":1.5}}},{"identity":{"title":"Hi"}}]}]}}}"""
        val saved = roundTrip(file)
        for (part in listOf(
            """"format_version":1,""", """"position":12.5,"version":1.0""", """"hunt":{"version":1,""",
            """"retention_days":90,"minimum_backlog_words":10000000""",
            """"score":4}""", """"score":3}""", """"progress":{"score":2.0}""",
            """"activity":{"version":1,"days":[{"version":2,"dropped":0,""",
            """"identity":null""", """"author":null""", """"measured_seconds":null""",
            """"content_seconds":null""", """"tag_opens":1,"fiction_visits":1.5""",
        )) assertTrue("Missing $part from $saved", part in saved)
    }

    @Test
    fun `old phone exports recover required nulls in immutable Hunt history`() {
        val file = """{"format":"ttsroad-listening-state","format_version":1.0,"fictions":[],"hunt":{
            "version":1.0,"fictions":[{"history":[{"snapshot":{"progress":{"measurement_basis":"legacy_position_snapshot",
            "progress_percent":12.5,"words":{"cached_total":99.0},"completion":{"caught_up":true}}}}]}]}}"""
        val saved = roundTrip(file)
        for (part in listOf(
            """"progress_percent":12.5""", """"caught_up":true""", """"first_listened_at":null""",
            """"estimated_fraction":null""", """"story_completed":null""", """"current_position":null""",
        )) assertTrue("Missing $part", part in saved)
    }

    @Test
    fun `wrong future oversized and trailing documents are refused without leaving a file`() {
        for (bad in listOf(
            "not JSON", "", "[]", "{}", """{"document":{}}""", document + "{}",
            document.replace("state", "unknown"), document.replace(":1,", ":2,"),
            document.replace(":1,", ":1.5,"), document.replace(":1,", """:"1","""),
            document.replace("[]", "{}"), document.dropLast(1),
        )) {
            assertTrue(bad, runCatching { roundTrip(bad) }.exceptionOrNull() is InvalidListeningBackup)
        }
        assertTrue(runCatching { roundTrip(document, 10) }.exceptionOrNull() is InvalidListeningBackup)
        assertTrue(cache.root.listFiles()!!.isEmpty())
    }

    @Test
    fun `a multi buffer export can be replayed without losing the last entry`() {
        val big = document.replace("[]", List(12_000) { """{"title":"Book $it","seconds":1.125}""" }.joinToString(",", "[", "]"))
        assertEquals(big, roundTrip("""{"document":$big}"""))
    }

    /**
     * "ok" alone cannot separate a backup that restored four hundred positions from one that was
     * already fully applied — and the second is exactly what restoring the wrong file looks like.
     */
    @Test
    fun `the summary reports the server's own counts`() {
        val summary = listeningStateImportSummary(
            mapOf("positions" to 401.0, "bookmarks" to 12.0),
        )

        assertTrue(summary, "401 positions" in summary)
        assertTrue(summary, "12 bookmarks" in summary)
    }

    @Test
    fun `a repeat import explains which changes it kept without listing unavailable titles`() {
        val summary = listeningStateImportSummary(
            mapOf(
                "fictions_matched" to 1.0,
                "fictions_missing" to listOf("private"),
                "playback_skipped_older" to 2,
                "bookmarks_already_present" to 1,
            ),
        )
        assertEquals(
            "Restore complete. 1 book matched, 1 book unavailable, 2 positions kept from the server, 1 bookmark already saved.",
            summary,
        )
    }

    @Test
    fun `a key this build has never heard of is still reported`() {
        val summary = listeningStateImportSummary(mapOf("reading_sessions_merged" to 3.0))

        assertTrue(summary, "3 reading sessions merged" in summary)
    }

    @Test
    fun `a Hunt-only merge lists both additions and profile changes without the profile`() {
        val summary = listeningStateImportSummary(
            mapOf("hunt" to mapOf(
                "fictions_added" to 3.0, "changes_added" to 4, "profile_restored" to true,
                "notes" to "private", "other" to 123,
            )),
        )
        assertEquals("Restore complete. 3 Hunt books added, 4 Hunt changes added, Hunt profile updated.", summary)
        assertEquals(
            "Restore complete. Hunt profile updated.",
            listeningStateImportSummary(mapOf("hunt" to mapOf("profile_restored" to true))),
        )
    }

    @Test
    fun `a repeat Hunt profile and missed chapters explain what was kept`() {
        val summary = listeningStateImportSummary(
            mapOf(
                "chapters_missing" to 1, "playback_restored" to 2, "bookmarks_skipped_full" to 1,
                "hunt" to mapOf("fictions_added" to 0, "changes_added" to 1, "profile_restored" to false),
            ),
        )
        assertEquals(
            "Restore complete. 1 chapter unavailable, 2 positions restored, 1 bookmark skipped because the account is full, " +
                "1 Hunt change added, Hunt profile unchanged.",
            summary,
        )
    }

    @Test
    fun `a restore that changed nothing says so plainly`() {
        assertTrue(
            listeningStateImportSummary(mapOf("positions" to 0.0)).contains("Nothing in that file"),
        )
        assertTrue(listeningStateImportSummary(null).contains("Nothing in that file"))
        assertTrue(listeningStateImportSummary(emptyMap()).contains("Nothing in that file"))
    }

    /** Two backups in the same folder on the same day would otherwise land on top of each other. */
    @Test
    fun `the default file name carries the date`() {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse("2026-08-25")!!

        assertEquals("ttsroad-listening-state-2026-08-25.json", listeningStateFileName(date))
    }
}
