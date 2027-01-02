package dk.perspektiva.ttsroad.widget

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Records what reached the disk, and in what order, without needing a filesystem. */
private class RecordingSnapshotPersistence(initial: String? = null) : SnapshotPersistence {
    private var content: String? = initial
    val operations = mutableListOf<String>()

    override fun read(): String? = content

    override fun write(json: String) {
        operations += "write"
        content = json
    }

    override fun delete() {
        operations += "delete"
        content = null
    }
}

/**
 * The ordering the widget's note depends on.
 *
 * The service captures on the main thread and persists off it, from five different paths. These
 * tests drive the interleavings explicitly — a persist is applied out of capture order on purpose —
 * rather than launching coroutines and hoping a race shows up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NowPlayingStoreOrderingTest {

    private val playing = NowPlayingSnapshot(
        mediaId = "chapter:10",
        fictionId = 1,
        chapterId = 10,
        chapterTitle = "Chapter 4",
        fictionTitle = "A Test Serial",
        positionMs = 90_000L,
        durationMs = 600_000L,
        isPlaying = true,
        speed = 1f,
        updatedAt = 1_000L,
    )

    @Test
    fun `a server correction retires only that account's old chapter note`() = runTest {
        val store = NowPlayingStore(RecordingSnapshotPersistence())
        val old = playing.copy(ownerKey = "owner")
        store.publish(store.nextGeneration(), old, stoppedAt = 1_000L)
        val delayed = store.nextGeneration()
        assertFalse(store.clearSuperseded(listOf("other"), 1, mapOf(10 to 1_000L)))
        assertFalse(store.clearSuperseded(listOf("owner"), 2, mapOf(10 to 1_000L)))
        assertFalse(store.clearSuperseded(listOf("owner"), 1, mapOf(11 to 1_000L)))
        assertFalse(store.clearSuperseded(listOf("owner"), 1, mapOf(10 to 999L)))
        assertEquals(old, store.read())
        assertTrue(store.clearSuperseded(listOf("owner"), 1, mapOf(10 to 1_000L)))
        store.publish(delayed, old, stoppedAt = 1_000L)
        assertNull(store.read())
        val new = old.copy(updatedAt = 2_000L)
        store.publish(store.nextGeneration(), new, stoppedAt = 2_000L)
        assertEquals(new, store.read())
    }

    @Test
    fun `a reset fences an old pause even when disk is empty or showing an unrelated note`() = runTest {
        val old = playing.copy(ownerKey = "former-key", updatedAt = 2_000L, isPlaying = false, positionRecordedAt = 1_000L)
        val unrelated = listOf(
            null,
            playing.copy(ownerKey = "former-key", fictionId = 2),
            playing.copy(ownerKey = "former-key", chapterId = 11),
            playing.copy(ownerKey = "another-account"),
        )
        for (existing in unrelated) {
            val store = NowPlayingStore(RecordingSnapshotPersistence())
            if (existing != null) store.publish(store.nextGeneration(), existing, 1_000L)
            val delayed = store.nextGeneration()
            assertFalse(store.clearSuperseded(listOf("owner", "former-key"), 1, mapOf(10 to 1_000L)))
            store.publish(delayed, old, 2_000L)
            assertEquals(existing, store.read())
        }
    }

    @Test
    fun `a delayed acknowledgement preserves later listening and unrelated captures already in flight`() = runTest {
        val old = playing.copy(ownerKey = "owner")
        val nudge = old.copy(updatedAt = 2_000L, isPlaying = false, positionRecordedAt = 1_001L, positionMs = 10_000L)
        for (fresh in listOf(
            nudge,
            old.copy(fictionId = 2),
            old.copy(chapterId = 12),
            old.copy(ownerKey = "other"),
        )) {
            val store = NowPlayingStore(RecordingSnapshotPersistence())
            store.publish(store.nextGeneration(), old, 1_000L)
            val waiting = store.nextGeneration()
            val delayed = store.nextGeneration()
            val cutoffs = mapOf(10 to 1_000L, 11 to 5_000L)
            assertTrue(store.clearSuperseded(listOf("owner"), 1, cutoffs))
            store.publish(delayed, old, 1_000L)
            assertNull(store.read())
            store.publish(waiting, fresh, 2_000L)
            assertEquals(fresh, store.read())
            assertFalse(store.clearSuperseded(listOf("owner"), 1, cutoffs))
            assertEquals(fresh, store.read())
        }
    }

    @Test
    fun `a publish that reaches the disk late cannot undo a newer one`() = runTest {
        val persistence = RecordingSnapshotPersistence()
        val store = NowPlayingStore(persistence)

        // Capture order: the tick first, then the pause. Persist order: reversed, which is what a
        // busy IO dispatcher produces.
        val tick = store.nextGeneration()
        val paused = store.nextGeneration()
        store.publish(paused, playing.copy(isPlaying = false, updatedAt = 2_000L), stoppedAt = 2_000L)
        store.publish(tick, playing, stoppedAt = 1_000L)

        val read = store.read()!!
        assertFalse("a pause must not be overwritten by a tick captured before it", read.isPlaying)
        assertEquals(2_000L, read.updatedAt)
        assertEquals(listOf("write"), persistence.operations)
    }

    @Test
    fun `a publish in flight at sign-out cannot put the book back on the home screen`() = runTest {
        val persistence = RecordingSnapshotPersistence()
        val store = NowPlayingStore(persistence)
        val tick = store.nextGeneration()
        val signOut = store.nextGeneration()

        store.clearAt(signOut)
        store.publish(tick, playing, stoppedAt = 1_000L)

        assertNull("the previous account's chapter must stay gone", store.read())
        assertEquals(listOf("delete"), persistence.operations)
    }

    @Test
    fun `deletion retires last heard even with an older tick in flight but spares other books and accounts`() = runTest {
        val store = NowPlayingStore(RecordingSnapshotPersistence())
        val owner = listOf("owner", "old-key")
        val note = playing.copy(ownerKey = "old-key", isPlaying = false)
        store.publish(store.nextGeneration(), note, 1_000L)
        store.removeFictionAt(store.nextGeneration(), playing.fictionId, listOf("other-owner"))
        store.removeFictionAt(store.nextGeneration(), 2, owner)
        assertEquals(note, store.read())
        val tick = store.nextGeneration()
        store.removeFictionAt(store.nextGeneration(), playing.fictionId, owner)
        store.publish(tick, note.copy(isPlaying = true), 1_000L)
        store.publish(store.nextGeneration(), null, 2_000L)
        assertNull(store.read())
        val delayed = store.nextGeneration()
        val otherBook = playing.copy(fictionId = 2)
        store.publish(store.nextGeneration(), otherBook, 3_000L)
        store.removeFictionAt(delayed, playing.fictionId, owner)
        assertEquals(otherBook, store.read())
    }

    @Test
    fun `a sign-out still clears a note written before it`() = runTest {
        val persistence = RecordingSnapshotPersistence()
        val store = NowPlayingStore(persistence)

        store.publish(store.nextGeneration(), playing, stoppedAt = 1_000L)
        store.clearAt(store.nextGeneration())

        assertNull(store.read())
        assertEquals(listOf("write", "delete"), persistence.operations)
    }

    @Test
    fun `an empty queue keeps the last chapter but marks it stopped`() = runTest {
        val persistence = RecordingSnapshotPersistence()
        val store = NowPlayingStore(persistence)
        store.publish(store.nextGeneration(), playing, stoppedAt = 1_000L)

        store.publish(store.nextGeneration(), null, stoppedAt = 5_000L)

        val read = store.read()!!
        assertEquals("chapter:10", read.mediaId)
        assertFalse(read.isPlaying)
        assertEquals(5_000L, read.updatedAt)
    }

    @Test
    fun `repeated stops preserve when the position was actually captured`() = runTest {
        val store = NowPlayingStore(RecordingSnapshotPersistence())
        store.publish(store.nextGeneration(), playing, stoppedAt = 1_000L)
        store.publish(store.nextGeneration(), null, stoppedAt = 5_000L)
        store.publish(store.nextGeneration(), null, stoppedAt = 8_000L)

        val stopped = requireNotNull(store.read())
        assertFalse(stopped.isPlaying)
        assertEquals(8_000L, stopped.updatedAt)
        assertEquals(playing.positionMs, stopped.positionMs)
        assertEquals(playing.updatedAt, stopped.positionRecordedAt)

        val resumed = playing.copy(positionMs = 24_500L, updatedAt = 9_000L)
        store.publish(store.nextGeneration(), resumed, stoppedAt = 9_000L)
        assertEquals(resumed, store.read())
    }

    @Test
    fun `a long retry keeps Pause fresh without making the position newer than a server reset`() = runTest {
        val store = NowPlayingStore(RecordingSnapshotPersistence())
        val paused = playing.copy(isPlaying = false)
        val pending = paused.copy(waitingForAudio = true, updatedAt = 120_000L)
        store.publish(store.nextGeneration(), paused, stoppedAt = paused.updatedAt)
        store.publish(store.nextGeneration(), pending, stoppedAt = pending.updatedAt)
        val waiting = requireNotNull(store.read())
        assertTrue((widgetView(waiting, true, pending.updatedAt) as WidgetView.Playback).canPause)
        assertEquals(paused.updatedAt, waiting.positionRecordedAt)
        val cancelled = paused.copy(updatedAt = 125_000L)
        store.publish(store.nextGeneration(), cancelled, stoppedAt = cancelled.updatedAt)
        assertFalse(requireNotNull(store.read()).waitingForAudio)
        assertEquals(paused.updatedAt, store.read()?.positionRecordedAt)
        // A different chapter has never played, so its cold wait cannot supply progress.
        store.publish(store.nextGeneration(), pending.copy(mediaId = "chapter:11", chapterId = 11), stoppedAt = 0L)
        assertEquals(0L, store.read()?.positionRecordedAt)
        store.publish(store.nextGeneration(), playing, stoppedAt = playing.updatedAt)
        assertEquals(playing, store.read())
    }

    @Test
    fun `an empty-queue publish that arrives after a sign-out does not resurrect the record`() = runTest {
        val persistence = RecordingSnapshotPersistence()
        val store = NowPlayingStore(persistence)
        store.publish(store.nextGeneration(), playing, stoppedAt = 1_000L)

        val transition = store.nextGeneration()
        store.clearAt(store.nextGeneration())
        // The read-modify-write of "keep the last chapter, mark it stopped" is exactly the path
        // that could re-create a file sign-out had just deleted.
        store.publish(transition, null, stoppedAt = 6_000L)

        assertNull(store.read())
    }

    @Test
    fun `concurrent publishes settle on the newest capture`() = runTest {
        val persistence = RecordingSnapshotPersistence()
        val store = NowPlayingStore(persistence)

        // Generations are claimed in order, as the service does on the main thread; the persists
        // then run concurrently and may arrive in any order at all.
        val captures = (1..30).map { index ->
            index to store.nextGeneration()
        }
        captures.shuffled().map { (index, generation) ->
            async(Dispatchers.Default) {
                store.publish(
                    generation,
                    playing.copy(positionMs = index * 1_000L, updatedAt = index * 1_000L),
                    stoppedAt = index * 1_000L,
                )
            }
        }.awaitAll()

        val read = store.read()!!
        assertEquals("the last capture must be what the widget draws", 30_000L, read.updatedAt)
        assertEquals(30_000L, read.positionMs)
        assertTrue(persistence.operations.isNotEmpty())
    }

    @Test
    fun `a half-written file is discarded rather than drawn`() = runTest {
        val store = NowPlayingStore(RecordingSnapshotPersistence("{ this is not json"))

        assertNull(store.read())
    }

    @Test
    fun `an open widget sees applied notes only and a fresh store starts from disk`() = runTest {
        val persistence = RecordingSnapshotPersistence()
        val store = NowPlayingStore(persistence)
        val seen = Channel<NowPlayingSnapshot?>(Channel.UNLIMITED)
        backgroundScope.launch { store.notes.collect { seen.send(it) } }
        assertNull(seen.receive())

        store.publish(store.nextGeneration(), playing, stoppedAt = 1_000L)
        assertEquals(playing, seen.receive())

        val late = store.nextGeneration()
        val paused = playing.copy(isPlaying = false, positionRecordedAt = 2_000L, updatedAt = 2_000L)
        store.publish(store.nextGeneration(), paused, stoppedAt = 2_000L)
        assertEquals(paused, seen.receive())
        assertEquals(paused, NowPlayingStore(persistence).notes.first())

        // A tick captured before the pause is refused, so the next thing seen is the sign-out.
        store.publish(late, playing, stoppedAt = 1_500L)
        store.clearAt(store.nextGeneration())
        assertNull(seen.receive())
    }
}
