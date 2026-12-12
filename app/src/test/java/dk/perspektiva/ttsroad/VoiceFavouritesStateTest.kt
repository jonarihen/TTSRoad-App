package dk.perspektiva.ttsroad

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The starred narrators as a picker holds them (#564).
 *
 * The list lives on the account, so everything interesting here is about the gap between a tap and
 * the server's answer: the star has to move at once, and what is on screen afterwards has to be what
 * the account actually holds — including when the write fails, and when two taps overlap.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceFavouritesStateTest {

    private val sonia = "en-GB-SoniaNeural"
    private val brian = "en-US-BrianNeural"
    private val ryan = "en-GB-RyanNeural"

    @Test
    fun `nothing is offered until the account's list has been read`() = runTest {
        val state = VoiceFavouritesState(this, load = { listOf(sonia) }, save = { it })

        assertFalse(state.available)
        assertNull(state.toggleOrNull())

        state.refresh()

        assertTrue(state.available)
        assertEquals(listOf(sonia), state.names)
        assertNotNull(state.toggleOrNull())
    }

    @Test
    fun `a list that cannot be read offers no stars and stores nothing`() = runTest {
        val saved = mutableListOf<List<String>>()
        val state = VoiceFavouritesState(this, load = { null }, save = { saved += it; it })

        state.refresh()
        state.toggle(sonia)
        advanceUntilIdle()

        assertFalse(state.available)
        assertEquals(emptyList<String>(), state.names)
        assertEquals(emptyList<List<String>>(), saved)
    }

    @Test
    fun `a read that throws is the same as one that cannot be read`() = runTest {
        val state = VoiceFavouritesState(this, load = { throw IOException("offline") }, save = { it })

        state.refresh()

        assertFalse(state.available)
    }

    @Test
    fun `a star shows at once and settles on what the server kept`() = runTest {
        val saved = mutableListOf<List<String>>()
        val state = VoiceFavouritesState(this, load = { listOf(sonia) }, save = { saved += it; it })
        state.refresh()

        state.toggle(brian)

        // Before the write has even started: the row has to answer the finger, not the network.
        assertEquals(listOf(brian, sonia), state.names)
        assertEquals(emptyList<List<String>>(), saved)

        advanceUntilIdle()

        assertEquals(listOf(listOf(brian, sonia)), saved)
        assertEquals(listOf(brian, sonia), state.names)
        assertNull(state.error)
    }

    @Test
    fun `the server's echo wins over what was sent`() = runTest {
        // It canonicalises and caps the list. What it kept is the list.
        val state = VoiceFavouritesState(this, load = { emptyList() }, save = { listOf(sonia) })
        state.refresh()

        state.toggle(" $sonia ")
        advanceUntilIdle()

        assertEquals(listOf(sonia), state.names)
    }

    @Test
    fun `tapping a starred voice un-stars it`() = runTest {
        val saved = mutableListOf<List<String>>()
        val state = VoiceFavouritesState(this, load = { listOf(brian, sonia) }, save = { saved += it; it })
        state.refresh()

        state.toggle(brian)
        advanceUntilIdle()

        assertEquals(listOf(sonia), state.names)
        assertEquals(listOf(listOf(sonia)), saved)
    }

    @Test
    fun `a star that could not be saved goes back to what the account holds, and says so`() = runTest {
        val state = VoiceFavouritesState(this, load = { listOf(sonia) }, save = { null })
        state.refresh()

        state.toggle(brian)
        advanceUntilIdle()

        assertEquals(listOf(sonia), state.names)
        assertNotNull(state.error)
    }

    @Test
    fun `a write that throws is a star that could not be saved`() = runTest {
        val state = VoiceFavouritesState(this, load = { listOf(sonia) }, save = { throw IOException("offline") })
        state.refresh()

        state.toggle(brian)
        advanceUntilIdle()

        assertEquals(listOf(sonia), state.names)
        assertNotNull(state.error)
    }

    @Test
    fun `the next tap clears the last failure`() = runTest {
        var fail = true
        val state = VoiceFavouritesState(this, load = { listOf(sonia) }, save = { if (fail) null else it })
        state.refresh()
        state.toggle(brian)
        advanceUntilIdle()
        assertNotNull(state.error)

        fail = false
        state.toggle(brian)

        assertNull(state.error)
        advanceUntilIdle()
        assertEquals(listOf(brian, sonia), state.names)
        assertNull(state.error)
    }

    @Test
    fun `two quick taps are written in order and the last one is what stays`() = runTest {
        val saved = mutableListOf<List<String>>()
        val state = VoiceFavouritesState(this, load = { listOf(sonia) }, save = { saved += it; it })
        state.refresh()

        state.toggle(brian)
        state.toggle(ryan)

        assertEquals(listOf(ryan, brian, sonia), state.names)

        advanceUntilIdle()

        // Each write carries the whole list as it stood at that tap, oldest first — two PATCHes
        // arriving the other way round would leave the server holding the older list.
        assertEquals(listOf(listOf(brian, sonia), listOf(ryan, brian, sonia)), saved)
        assertEquals(listOf(ryan, brian, sonia), state.names)
    }

    @Test
    fun `an earlier tap's echo does not overwrite a later tap`() = runTest {
        // The first write answers with a list that knows nothing of the second tap.
        val state = VoiceFavouritesState(
            this,
            load = { listOf(sonia) },
            save = { sent -> if (ryan in sent) sent else listOf(brian, sonia) },
        )
        state.refresh()

        state.toggle(brian)
        state.toggle(ryan)
        advanceUntilIdle()

        assertEquals(listOf(ryan, brian, sonia), state.names)
    }

    @Test
    fun `a refresh while a star is being saved does not put the old list back`() = runTest {
        var stored = listOf(sonia)
        val state = VoiceFavouritesState(this, load = { stored }, save = { stored = it; it })
        state.refresh()

        state.toggle(brian)
        // The picker is reopened before the write has run: the read still returns the old list.
        state.refresh()

        assertEquals(listOf(brian, sonia), state.names)

        advanceUntilIdle()

        assertEquals(listOf(brian, sonia), state.names)
    }

    @Test
    fun `a read answered after a star was saved does not put the old list back`() = runTest {
        // Review of #565. "Nothing unsaved" when the answer arrives says nothing about when the
        // question was asked: this read left before the star and comes back after its save.
        val slowRead = CompletableDeferred<List<String>>()
        var reads = 0
        val saved = mutableListOf<List<String>>()
        val state = VoiceFavouritesState(
            this,
            load = { if (reads++ == 0) listOf(sonia) else slowRead.await() },
            save = { saved += it; it },
        )
        state.refresh()

        val reopened = launch { state.refresh() }
        runCurrent()
        state.toggle(brian)
        advanceUntilIdle()
        assertEquals(listOf(brian, sonia), state.names)

        slowRead.complete(listOf(sonia))
        reopened.join()

        assertEquals(listOf(brian, sonia), state.names)

        // And the tap after it builds on the star, not on the stale read — which is where the
        // favourite would actually have been lost.
        state.toggle(ryan)
        advanceUntilIdle()

        assertEquals(listOf(ryan, brian, sonia), saved.last())
    }

    @Test
    fun `a read that was out while an earlier star finished saving is not adopted either`() = runTest {
        val slowRead = CompletableDeferred<List<String>>()
        val slowSave = CompletableDeferred<Unit>()
        var reads = 0
        val state = VoiceFavouritesState(
            this,
            load = { if (reads++ == 0) listOf(sonia) else slowRead.await() },
            save = { slowSave.await(); it },
        )
        state.refresh()

        // The tap comes first this time; the read and the write are then both out at once, and
        // nothing says which of them the server answered first.
        state.toggle(brian)
        val reopened = launch { state.refresh() }
        runCurrent()
        slowSave.complete(Unit)
        runCurrent()
        slowRead.complete(listOf(sonia))
        reopened.join()

        assertEquals(listOf(brian, sonia), state.names)
    }

    @Test
    fun `the read after a failed save does not overwrite a tap made while it was out`() = runTest {
        val recovery = CompletableDeferred<List<String>>()
        var reads = 0
        var failing = true
        val state = VoiceFavouritesState(
            this,
            load = { if (reads++ == 0) listOf(sonia) else recovery.await() },
            save = { sent -> if (failing) null else sent },
        )
        state.refresh()

        state.toggle(brian)
        advanceUntilIdle()
        // The first save has failed and its recovery read is out. The connection comes back and a
        // second star is tapped and saved before that read answers.
        failing = false
        state.toggle(ryan)
        advanceUntilIdle()
        assertEquals(listOf(ryan, brian, sonia), state.names)

        recovery.complete(listOf(sonia))
        advanceUntilIdle()

        assertEquals(listOf(ryan, brian, sonia), state.names)
        assertNull(state.error)
    }

    @Test
    fun `a refresh that fails leaves what is on screen alone`() = runTest {
        var reachable = true
        val state = VoiceFavouritesState(this, load = { if (reachable) listOf(sonia) else null }, save = { it })
        state.refresh()

        reachable = false
        state.refresh()

        assertTrue(state.available)
        assertEquals(listOf(sonia), state.names)
    }
}
