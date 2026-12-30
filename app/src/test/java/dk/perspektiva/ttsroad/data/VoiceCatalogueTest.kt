package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The defensive wire contract and the phone-sized presentation rules for the voice catalogue. */
class VoiceCatalogueTest {
    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(VoicesResponse::class.java)

    @Test
    fun `the mobile voice payload decodes the short name used by fiction updates`() {
        val response = adapter.fromJson(
            """
            {
              "api_version": 1,
              "voices": [
                {"name": "en-US-BrianNeural", "locale": "en-US", "gender": "Male"}
              ]
            }
            """.trimIndent(),
        )

        assertNotNull(response)
        assertEquals("en-US-BrianNeural", response?.voices?.single()?.name)
        assertEquals("en-US", response?.voices?.single()?.locale)
        assertEquals("Male", response?.voices?.single()?.gender)
    }

    @Test
    fun `an older or sparse response still decodes`() {
        val absent = adapter.fromJson("{}")
        val sparse = adapter.fromJson("""{"voices":[{"name":"en-US-AvaNeural"}]}""")

        assertEquals(emptyList<MobileVoice>(), absent?.voices)
        assertNull(sparse?.voices?.single()?.locale)
        assertNull(sparse?.voices?.single()?.gender)
    }

    @Test
    fun `the capability and admin role are both required for the picker`() {
        val advertised = ServerCapabilities.from(
            CapabilitiesResponse(capabilities = mapOf("voice_catalogue" to true)),
        )

        assertTrue(advertised.voiceCatalogue)
        assertTrue(canPickVoice(advertised, isAdmin = true))
        assertFalse(canPickVoice(advertised, isAdmin = false))
        assertFalse(canPickVoice(ServerCapabilities.Baseline, isAdmin = true))
    }

    @Test
    fun `voices are grouped by locale with the current narrator first`() {
        val groups = voiceGroups(
            voices = listOf(
                MobileVoice("da-DK-ChristelNeural", "da-DK", "Female"),
                MobileVoice("en-US-GuyNeural", "en-US", "Male"),
                MobileVoice("en-GB-SoniaNeural", "en-GB", "Female"),
                MobileVoice("en-GB-RyanNeural", "en-GB", "Male"),
            ),
            current = "en-GB-RyanNeural",
            locale = Locale.forLanguageTag("da-DK"),
        )

        assertEquals(listOf("en-GB", "da-DK", "en-US"), groups.map { it.locale })
        assertEquals(listOf("Ryan", "Sonia"), groups.first().voices.map { it.shortName })
        assertEquals("Male  ·  en-GB-RyanNeural", groups.first().voices.first().detail)
        assertEquals("en-GB", initiallyExpandedVoiceLocale(groups, "en-GB-RyanNeural"))
    }

    @Test
    fun `search matches names locale labels and gender without flattening the groups`() {
        val voices = listOf(
            MobileVoice("en-GB-SoniaNeural", "en-GB", "Female"),
            MobileVoice("de-DE-KatjaNeural", "de-DE", "Female"),
        )

        assertEquals("en-GB-SoniaNeural", voiceGroups(voices, query = "sonia").single().voices.single().name)
        assertEquals("en-GB", voiceGroups(voices, query = "united kingdom", locale = Locale.US).single().locale)
        assertEquals(2, voiceGroups(voices, query = "female").size)
        assertTrue(voiceGroups(voices, query = "brian").isEmpty())
    }

    @Test
    fun `a voice without a locale stays selectable and a voice without a name is dropped`() {
        val groups = voiceGroups(
            listOf(
                MobileVoice(name = "CustomNarrator", locale = null),
                MobileVoice(name = "", locale = "en-US"),
            ),
            locale = Locale.US,
        )

        assertEquals(UnknownVoiceLocale, groups.single().locale)
        assertEquals("Other", groups.single().label)
        assertEquals("CustomNarrator", groups.single().voices.single().name)
    }

    @Test
    fun `a name published twice is offered once`() {
        // The picker keys its list rows on the voice name, so a duplicated row would be a crash
        // rather than a cosmetic repeat.
        val groups = voiceGroups(
            listOf(
                MobileVoice(name = "en-US-BrianNeural", locale = "en-US", gender = "Male"),
                MobileVoice(name = "en-US-BrianNeural", locale = "en-US", gender = "Male"),
                MobileVoice(name = "en-US-AvaNeural", locale = "en-US", gender = "Female"),
            ),
            locale = Locale.US,
        )

        assertEquals(
            listOf("en-US-AvaNeural", "en-US-BrianNeural"),
            groups.single().voices.map { it.name },
        )
    }

    @Test
    fun `short voice names respect locale prefixes longer than language and region`() {
        assertEquals("Brian", shortVoiceName("en-US-BrianNeural", "en-US"))
        assertEquals(
            "Xiaobei",
            shortVoiceName("zh-CN-liaoning-XiaobeiNeural", "zh-CN-liaoning"),
        )
    }

    @Test
    fun `rates are normalised before they can reach a future conversion`() {
        assertEquals("+0%", normaliseVoiceRate("0"))
        assertEquals("+25%", normaliseVoiceRate(" +25% "))
        assertEquals("-10%", normaliseVoiceRate("-10"))
        assertEquals("+0%", normaliseVoiceRate("-0%"))
        assertNull(normaliseVoiceRate("fast"))
        assertNull(normaliseVoiceRate("+1000%"))
        assertNotNull(voiceRateProblem("ten"))
        assertNull(voiceRateProblem(""))
    }

    @Test
    fun `only changed narration fields are merged into the metadata patch`() {
        val fiction = FictionSummary(
            id = 7,
            title = "Ashfall",
            voice = "en-GB-RyanNeural",
            rate = "+0%",
        )
        val narration = fictionNarrationPatch(fiction, "en-US-BrianNeural", "15")
        val combined = withNarration(FictionUpdateRequest(title = "Ashfall: Book One"), narration)

        assertEquals("Ashfall: Book One", combined?.title)
        assertEquals("en-US-BrianNeural", combined?.voice)
        assertEquals("+15%", combined?.rate)
        assertNull(fictionNarrationPatch(fiction, "en-GB-RyanNeural", "+0%"))
    }

    @Test
    fun `the consequence says existing audio is not re-narrated`() {
        val fiction = FictionSummary(
            id = 7,
            voice = "en-GB-RyanNeural",
            rate = "+0%",
            doneChapters = 42,
        )

        val note = voiceChangeConsequence(fiction, "en-US-BrianNeural", "+0%")

        assertTrue(note.orEmpty().contains("42 chapters already converted"))
        assertTrue(note.orEmpty().contains("nothing is re-narrated"))
        assertTrue(note.orEmpty().contains("Re-narrate every chapter"))
        assertNull(voiceChangeConsequence(fiction, fiction.voice, fiction.rate))
    }

    @Test
    fun `the default voice and rate decode, and their absence is not an error`() {
        val named = adapter.fromJson(
            """{"voices":[],"default_voice":"en-GB-SoniaNeural","default_rate":"+0%"}""",
        )

        assertEquals("en-GB-SoniaNeural", named?.defaultVoice)
        assertEquals("+0%", named?.defaultRate)
        assertNull(adapter.fromJson("""{"voices":[]}""")?.defaultVoice)
    }

    @Test
    fun `the add form's button names the voice the book will actually get`() {
        assertEquals("Loading voices…", addFictionVoiceLabel(isLoaded = false, chosen = null, defaultVoice = null))
        assertEquals(
            "Voice · Brian",
            addFictionVoiceLabel(isLoaded = true, chosen = "en-US-BrianNeural", defaultVoice = "en-GB-SoniaNeural"),
        )
        // Nothing chosen: the server's default, by name, and marked as the default (#564).
        assertEquals(
            "Voice · Sonia (default)",
            addFictionVoiceLabel(isLoaded = true, chosen = null, defaultVoice = "en-GB-SoniaNeural"),
        )
        assertEquals(
            "Voice · Sonia (default)",
            addFictionVoiceLabel(isLoaded = true, chosen = "  ", defaultVoice = "en-GB-SoniaNeural"),
        )
        // A name can include internal capitals. Preserve how the catalogue spells it.
        assertEquals(
            "Voice · XiaoXiao",
            addFictionVoiceLabel(isLoaded = true, chosen = "zh-CN-XiaoXiaoNeural", defaultVoice = null),
        )
        assertEquals(
            "Voice · Server default",
            addFictionVoiceLabel(isLoaded = true, chosen = null, defaultVoice = "  "),
        )
        // A server that does not say which voice is the default is not guessed at.
        assertEquals(
            "Voice · Server default",
            addFictionVoiceLabel(isLoaded = true, chosen = null, defaultVoice = null),
        )
    }

    @Test
    fun `favourites are read defensively out of the preferences blob`() {
        assertEquals(
            listOf("en-GB-SoniaNeural", "en-US-BrianNeural"),
            voiceFavouritesFrom(
                mapOf("voice_favourites" to listOf(" en-GB-SoniaNeural ", "en-US-BrianNeural", "en-GB-SoniaNeural")),
            ),
        )
        assertEquals(emptyList<String>(), voiceFavouritesFrom(null))
        assertEquals(emptyList<String>(), voiceFavouritesFrom(emptyMap()))
        // Not a list, or a list of something else: nothing starred, rather than a crash in a picker.
        assertEquals(emptyList<String>(), voiceFavouritesFrom(mapOf("voice_favourites" to "en-GB-SoniaNeural")))
        assertEquals(
            listOf("en-GB-SoniaNeural"),
            voiceFavouritesFrom(mapOf("voice_favourites" to listOf(1.0, null, "", "en-GB-SoniaNeural"))),
        )
    }

    @Test
    fun `starring puts the new favourite first, as the web picker does`() {
        val starred = toggledVoiceFavourite(listOf("en-GB-SoniaNeural"), "en-US-BrianNeural")

        assertEquals(listOf("en-US-BrianNeural", "en-GB-SoniaNeural"), starred)
    }

    @Test
    fun `starring a starred voice removes it and keeps the rest in order`() {
        val favourites = listOf("a-A-OneNeural", "b-B-TwoNeural", "c-C-ThreeNeural")

        assertEquals(
            listOf("a-A-OneNeural", "c-C-ThreeNeural"),
            toggledVoiceFavourite(favourites, "b-B-TwoNeural"),
        )
        assertEquals(favourites, toggledVoiceFavourite(favourites, "   "))
    }

    @Test
    fun `a thirteenth favourite pushes the oldest off the end`() {
        // The server's limit and the web's `.slice(0, 12)`: both clients must agree about which
        // narrator falls off, or the list flickers between them.
        val full = (1..MaxVoiceFavourites).map { "en-US-Voice${it}Neural" }

        val starred = toggledVoiceFavourite(full, "en-GB-SoniaNeural")

        assertEquals(MaxVoiceFavourites, starred.size)
        assertEquals("en-GB-SoniaNeural", starred.first())
        assertFalse(starred.contains("en-US-Voice${MaxVoiceFavourites}Neural"))
        assertEquals(12, MaxVoiceFavourites)
    }

    @Test
    fun `starred rows come in starred order and only for voices that still exist`() {
        val voices = listOf(
            MobileVoice(name = "en-GB-SoniaNeural", locale = "en-GB", gender = "Female"),
            MobileVoice(name = "en-US-BrianNeural", locale = "en-US", gender = "Male"),
        )

        val rows = favouriteVoiceChoices(
            voices = voices,
            // Starred order, not catalogue order — and one Microsoft has since withdrawn.
            favourites = listOf("en-US-BrianNeural", "en-US-GoneNeural", "en-GB-SoniaNeural"),
            locale = Locale.US,
        )

        assertEquals(listOf("en-US-BrianNeural", "en-GB-SoniaNeural"), rows.map { it.name })
        assertEquals(listOf("Brian", "Sonia"), rows.map { it.shortName })
        assertEquals("Male  ·  en-US-BrianNeural", rows.first().detail)
    }

    @Test
    fun `searching narrows the starred rows like the rest of the list`() {
        val voices = listOf(
            MobileVoice(name = "en-GB-SoniaNeural", locale = "en-GB", gender = "Female"),
            MobileVoice(name = "en-US-BrianNeural", locale = "en-US", gender = "Male"),
        )
        val favourites = listOf("en-US-BrianNeural", "en-GB-SoniaNeural")

        assertEquals(
            listOf("en-GB-SoniaNeural"),
            favouriteVoiceChoices(voices, favourites, query = "sonia", locale = Locale.US).map { it.name },
        )
        assertEquals(
            emptyList<String>(),
            favouriteVoiceChoices(voices, favourites, query = "zzz", locale = Locale.US).map { it.name },
        )
        assertEquals(emptyList<VoiceChoice>(), favouriteVoiceChoices(voices, emptyList()))
        assertEquals(emptyList<VoiceChoice>(), favouriteVoiceChoices(null, favourites))
    }
}
