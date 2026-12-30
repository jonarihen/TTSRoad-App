package dk.perspektiva.ttsroad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSectionsTest {
    @Test
    fun `every group has a distinct human readable heading`() {
        val titles = SettingsSection.entries.map { it.title }
        assertEquals(titles.size, titles.toSet().size)
        assertTrue(titles.none { it.isBlank() || it.startsWith("/") || it.startsWith("§") })
    }
}
