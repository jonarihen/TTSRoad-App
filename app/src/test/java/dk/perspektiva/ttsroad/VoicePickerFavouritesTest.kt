package dk.perspektiva.ttsroad

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dk.perspektiva.ttsroad.data.MobileVoice
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The voice picker's two additions (#564): the server's default has a name, and the couple of
 * narrators a person actually uses sit above the several hundred they do not.
 *
 * Three voices in two locales. en-GB is the default's locale and so the group that opens; en-US
 * stays shut, which is what makes "Brian is on screen" a statement about the favourites section.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class VoicePickerFavouritesTest {
    @get:Rule val compose = createComposeRule()

    private val sonia = "en-GB-SoniaNeural"
    private val ryan = "en-GB-RyanNeural"
    private val brian = "en-US-BrianNeural"

    private val voices = listOf(
        MobileVoice(name = sonia, locale = "en-GB", gender = "Female"),
        MobileVoice(name = ryan, locale = "en-GB", gender = "Male"),
        MobileVoice(name = brian, locale = "en-US", gender = "Male"),
    )

    private fun render(
        current: String? = null,
        defaultVoice: String? = sonia,
        favourites: List<String> = emptyList(),
        onSelect: (String) -> Unit = {},
        onToggleFavourite: ((String) -> Unit)? = {},
        favouritesError: String? = null,
    ) {
        compose.setContent {
            TtsRoadTheme {
                VoicePickerContent(
                    voices = voices,
                    current = current,
                    onSelect = onSelect,
                    defaultVoice = defaultVoice,
                    favourites = favourites,
                    onToggleFavourite = onToggleFavourite,
                    favouritesError = favouritesError,
                )
            }
        }
    }

    @Test
    fun `with nothing chosen the default is named, tagged and marked as in force`() {
        // The add-book form opens the picker with no voice chosen. It used to show a list with
        // nothing selected, for a book that was about to be narrated by one of the rows in it.
        render(current = null, defaultVoice = sonia)

        compose.onNode(hasText("Sonia") and hasText("DEFAULT")).assertIsSelected()
        compose.onNode(hasText("Ryan") and hasText("DEFAULT")).assertDoesNotExist()
    }

    @Test
    fun `a chosen voice is the one in force and the default keeps its tag`() {
        render(current = ryan, defaultVoice = sonia)

        compose.onNodeWithText("Ryan").assertIsSelected()
        compose.onNode(hasText("Sonia") and hasText("DEFAULT")).assertExists()
    }

    @Test
    fun `a server that does not say which voice is the default tags nothing`() {
        render(current = ryan, defaultVoice = null)

        compose.onNodeWithText("DEFAULT", substring = true).assertDoesNotExist()
    }

    @Test
    fun `starred voices are repeated at the top`() {
        render(favourites = listOf(brian))

        compose.onNodeWithText("FAVOURITES").assertExists()
        compose.onNodeWithText("ALL VOICES").assertExists()
        // en-US is collapsed, so the only Brian on screen is the one in the favourites section.
        compose.onNodeWithText("Brian").assertExists()
        compose.onNodeWithContentDescription("Favourite Brian").assertIsOn()
        compose.onNodeWithContentDescription("Favourite Sonia").assertIsOff()
    }

    @Test
    fun `an empty favourites section says how to fill it`() {
        render(favourites = emptyList())

        compose.onNodeWithText("FAVOURITES").assertExists()
        compose.onNodeWithText("TAP THE STAR ON A VOICE TO KEEP IT HERE.").assertExists()
    }

    @Test
    fun `tapping a star keeps the voice without choosing it`() {
        // Choosing closes the picker and starring must not, so the two cannot share a tap.
        val starred = mutableListOf<String>()
        val chosen = mutableListOf<String>()
        render(onSelect = { chosen += it }, onToggleFavourite = { starred += it })

        compose.onNodeWithContentDescription("Favourite Ryan").performClick()

        assertEquals(listOf(ryan), starred)
        assertEquals(emptyList<String>(), chosen)
    }

    @Test
    fun `tapping the row still chooses the voice`() {
        val starred = mutableListOf<String>()
        val chosen = mutableListOf<String>()
        render(onSelect = { chosen += it }, onToggleFavourite = { starred += it })

        compose.onNodeWithText("Ryan").performClick()

        assertEquals(listOf(ryan), chosen)
        assertEquals(emptyList<String>(), starred)
    }

    @Test
    fun `an account whose list cannot be stored is offered no stars`() {
        // A star that cannot be kept is a promise the picker cannot keep. The picker itself works
        // exactly as it did.
        render(favourites = listOf(brian), onToggleFavourite = null)

        compose.onNodeWithText("FAVOURITES").assertDoesNotExist()
        compose.onNodeWithText("ALL VOICES").assertDoesNotExist()
        compose.onNodeWithContentDescription("Favourite Sonia").assertDoesNotExist()
        compose.onNodeWithText("Sonia").assertExists()
    }

    @Test
    fun `a star that did not stick says so in the section it belongs to`() {
        render(favouritesError = "Could not save that favourite. Check the connection and try again.")

        compose.onNodeWithText("COULD NOT SAVE THAT FAVOURITE. CHECK THE CONNECTION AND TRY AGAIN.")
            .assertExists()
    }
}
