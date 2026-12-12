package dk.perspektiva.ttsroad.data

import com.squareup.moshi.JsonReader
import java.util.GregorianCalendar
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the app accepts as a Fiction Hunt report, and what it writes for one (#566).
 *
 * The check mirrors the web export's own. The layout is the web download's, with one difference
 * that is deliberate: the web re-serialises through JavaScript numbers and this does not, so a
 * number the server wrote is saved exactly as it was written.
 */
class HuntReportTest {

    /** Compact, as FastAPI's JSONResponse sends it. */
    private val minimal =
        """{"schema":"ttsroad-fiction-hunt","version":1,"generated_at":"2026-12-12T10:00:00Z",""" +
            """"profile":{"brief":null,"retention_days":90,"minimum_backlog_hours":12.0},""" +
            """"fictions":[],"exclusions":[{"title":"A Book","aliases":[],"source":{}}]}"""

    @Test
    fun `a report is laid out with the web download's two-space indentation`() {
        val expected = """
            |{
            |  "schema": "ttsroad-fiction-hunt",
            |  "version": 1,
            |  "generated_at": "2026-12-12T10:00:00Z",
            |  "profile": {
            |    "brief": null,
            |    "retention_days": 90,
            |    "minimum_backlog_hours": 12.0
            |  },
            |  "fictions": [],
            |  "exclusions": [
            |    {
            |      "title": "A Book",
            |      "aliases": [],
            |      "source": {}
            |    }
            |  ]
            |}
            |
        """.trimMargin()

        assertEquals(expected, huntReportFileContents(minimal))
    }

    @Test
    fun `numbers are saved as the literals the server sent`() {
        // A map round trip through Moshi would write 1.0 for the version and lose digits of an
        // integer past 2^53. A file that declares a schema has to keep its own types.
        val raw = """{"schema":"ttsroad-fiction-hunt","version":1,"fictions":[],"exclusions":[],""" +
            """"coverage":{"total":12345678901234567890,"ratio":0.125,"hours":3.0,"small":1.5e-7,"neg":-2}}"""

        val saved = huntReportFileContents(raw)!!

        assertTrue(saved, saved.contains("\"version\": 1,"))
        assertTrue(saved, saved.contains("\"total\": 12345678901234567890,"))
        assertTrue(saved, saved.contains("\"ratio\": 0.125,"))
        assertTrue(saved, saved.contains("\"hours\": 3.0,"))
        assertTrue(saved, saved.contains("\"small\": 1.5e-7,"))
        assertTrue(saved, saved.contains("\"neg\": -2"))
    }

    @Test
    fun `nulls are written, because a redacted note is a null`() {
        // Moshi's writer drops a null member unless told otherwise, which would turn "the server
        // blanked this" into "this field does not exist".
        val raw = """{"schema":"ttsroad-fiction-hunt","version":1,"fictions":[{"notes":{"worked":null,""" +
            """"did_not_work":null},"percent":null}],"exclusions":[]}"""

        val saved = huntReportFileContents(raw)!!

        assertEquals(3, Regex(": null").findAll(saved).count())
    }

    @Test
    fun `the saved file holds the same document, keys in the same order`() {
        val raw = """{"version":1,"zeta":[true,false,null,{"b":"two","a":"one"}],"schema":"ttsroad-fiction-hunt",""" +
            """"note":"Æblegrød, “quoted” and \"escaped\"\nover two lines","fictions":[[]],"exclusions":[{}]}"""

        val saved = huntReportFileContents(raw)!!

        assertEquals(readValue(raw), readValue(saved))
        assertEquals(
            listOf("version", "zeta", "schema", "note", "fictions", "exclusions"),
            Regex("""^ {2}"([a-z]+)":""", RegexOption.MULTILINE).findAll(saved).map { it.groupValues[1] }.toList(),
        )
        assertTrue("non-ASCII is kept as text, not escaped", saved.contains("Æblegrød, “quoted”"))
    }

    @Test
    fun `a newer report version is still a report`() {
        val raw = minimal.replace("\"version\":1", "\"version\":2")

        assertTrue(huntReportFileContents(raw)!!.contains("\"version\": 2,"))
    }

    @Test
    fun `fields a newer server adds pass straight through`() {
        val raw = minimal.replace("\"fictions\":[]", "\"fictions\":[],\"agent_policy\":{\"future\":[1,2]}")

        val saved = huntReportFileContents(raw)!!

        assertTrue(saved.contains("\"agent_policy\": {"))
        assertTrue(saved.contains("\"future\": ["))
    }

    @Test
    fun `anything the web would refuse is refused here too`() {
        val refused = mapOf(
            "wrong schema" to minimal.replace("ttsroad-fiction-hunt", "ttsroad-listening-state"),
            "no schema" to minimal.replace("\"schema\":\"ttsroad-fiction-hunt\",", ""),
            "schema not a string" to minimal.replace("\"ttsroad-fiction-hunt\"", "[\"ttsroad-fiction-hunt\"]"),
            "version zero" to minimal.replace("\"version\":1", "\"version\":0"),
            "negative version" to minimal.replace("\"version\":1", "\"version\":-1"),
            "fractional version" to minimal.replace("\"version\":1", "\"version\":1.5"),
            "quoted version" to minimal.replace("\"version\":1", "\"version\":\"1\""),
            "no version" to minimal.replace("\"version\":1,", ""),
            "fictions not a list" to minimal.replace("\"fictions\":[]", "\"fictions\":{}"),
            "no exclusions" to minimal.replace(Regex(""","exclusions":\[.*]}$"""), "}"),
            "exclusions null" to minimal.replace(Regex(""""exclusions":\[.*]}$"""), "\"exclusions\":null}"),
            "an array" to "[$minimal]",
            "an empty object" to "{}",
            "empty" to "",
            "an html page" to "<!doctype html><html><body>Sign in</body></html>",
            "truncated" to minimal.dropLast(3),
            "two documents" to "$minimal$minimal",
            "trailing text" to "$minimal ok",
            "a mobile envelope" to """{"api_version":1,"document":$minimal}""",
        )

        refused.forEach { (case, raw) -> assertNull(case, huntReportFileContents(raw)) }
        assertFalse(huntReportFileContents(minimal).isNullOrEmpty())
    }

    @Test
    fun `the defaults are the web export picker's`() {
        val defaults = HuntReportOptions()

        assertEquals(HuntReportWindow.Last30Days, defaults.window)
        assertFalse(defaults.excludeNotes)
        assertFalse(defaults.excludeTimestamps)
        assertFalse(defaults.detailed)
    }

    @Test
    fun `the windows are the three the server's route accepts`() {
        // The HTTP route answers 422 to anything but 30, 90 or no window at all.
        assertEquals(listOf(30, 90, null), HuntReportWindow.entries.map { it.days })
    }

    @Test
    fun `the default file name is dated so two exports do not collide`() {
        val date = GregorianCalendar(2026, 11, 12).time

        assertEquals("ttsroad-fiction-hunt-2026-12-12.json", huntReportFileName(date))
    }

    private fun readValue(json: String): Any? = JsonReader.of(Buffer().writeUtf8(json)).readJsonValue()
}
