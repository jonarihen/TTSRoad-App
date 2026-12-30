package dk.perspektiva.ttsroad

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import dk.perspektiva.ttsroad.data.FictionAddResult
import dk.perspektiva.ttsroad.ui.TtsRoadTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class SharedFictionLinkTest {
    @get:Rule val compose = createComposeRule()

    @After
    fun emptyInbox() = SharedFictionInbox.clear()

    @Test
    fun `finds the link inside a browser share with a title in front`() {
        assertEquals(
            SharedFictionLink.Link("https://www.royalroad.com/fiction/21220/mother-of-learning"),
            parseSharedFictionLink("Mother of Learning https://www.royalroad.com/fiction/21220/mother-of-learning"),
        )
        assertEquals(
            SharedFictionLink.Link("https://www.royalroad.com/fiction/1"),
            parseSharedFictionLink("Look at this (https://www.royalroad.com/fiction/1)."),
        )
    }

    @Test
    fun `text with no link is reported, and nothing shared is ignored`() {
        assertEquals(SharedFictionLink.NotALink, parseSharedFictionLink("a great story"))
        assertNull(parseSharedFictionLink(""))
        assertNull(parseSharedFictionLink(null))
    }

    @Test
    fun `a share intent is read once`() {
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "https://www.royalroad.com/fiction/2")

        assertEquals(SharedFictionLink.Link("https://www.royalroad.com/fiction/2"), consumeSharedFictionLink(intent))
        assertNull(consumeSharedFictionLink(intent))
        assertNull(consumeSharedFictionLink(Intent(Intent.ACTION_MAIN)))
    }

    @Test
    fun `routing depends on sign-in, discovery and permission`() {
        val link = SharedFictionLink.Link("https://www.royalroad.com/fiction/2")
        fun action(signedIn: Boolean = true, resolved: Boolean = true, admin: Boolean = true, canAdd: Boolean = true) =
            sharedLinkAction(link, signedIn, resolved, admin, canAdd)

        assertEquals(SharedLinkAction.WaitForSignIn, action(signedIn = false))
        assertEquals(SharedLinkAction.WaitForServer, action(resolved = false))
        assertEquals(SharedLinkAction.OpenAddSheet, action())
        assertEquals(SharedLinkAction.CannotAdd, action(admin = false))
        assertEquals(SharedLinkAction.CannotAdd, action(canAdd = false))
        assertEquals(
            SharedLinkAction.NotALink,
            sharedLinkAction(SharedFictionLink.NotALink, true, true, true, true),
        )
    }

    @Test
    fun `the inbox hands a link out exactly once`() {
        SharedFictionInbox.offer("https://www.royalroad.com/fiction/3")

        assertEquals("https://www.royalroad.com/fiction/3", SharedFictionInbox.take())
        assertNull(SharedFictionInbox.take())
    }

    @Test
    fun `a waiting link opens the add sheet with the url filled in`() {
        SharedFictionInbox.offer("https://www.royalroad.com/fiction/4")
        compose.setContent { TtsRoadTheme { AddFictionSection(canAddByUrl = true, canUploadEpub = true) } }

        compose.onNodeWithText("Book URL or ID").assertIsDisplayed()
        compose.onNodeWithText("https://www.royalroad.com/fiction/4").assertIsDisplayed()
        assertNull(SharedFictionInbox.pending.value)
    }

    @Test
    fun `a link shared during an add waits for completion and opens without submitting`() {
        val first = "https://www.royalroad.com/fiction/5"
        val next = "https://www.royalroad.com/fiction/6"
        val finish = CompletableDeferred<Unit>()
        val submitted = mutableListOf<String>()
        SharedFictionInbox.offer(first)
        compose.setContent {
            TtsRoadTheme {
                AddFictionSection(
                    canAddByUrl = true,
                    canUploadEpub = true,
                    onAdd = { url, _ ->
                        submitted += url
                        finish.await()
                        FictionAddResult.Added(null)
                    },
                )
            }
        }

        compose.onNodeWithTag("add-book-submit").performSemanticsAction(SemanticsActions.OnClick)
        try {
            compose.runOnIdle {
                assertEquals(listOf(first), submitted)
                SharedFictionInbox.offer(next)
            }
            compose.onNodeWithText(first).assertExists()
            assertEquals(next, SharedFictionInbox.pending.value)
        } finally {
            finish.complete(Unit)
        }
        compose.onNodeWithText(next).assertIsDisplayed()
        compose.onNodeWithTag("add-book-submit").assertIsEnabled()
        assertNull(SharedFictionInbox.pending.value)
        assertEquals(listOf(first), submitted)
    }
}
