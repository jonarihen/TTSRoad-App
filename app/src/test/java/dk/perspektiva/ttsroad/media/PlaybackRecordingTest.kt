package dk.perspektiva.ttsroad.media

import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import dk.perspektiva.ttsroad.data.LoginResponse
import dk.perspektiva.ttsroad.data.MobileUser
import dk.perspektiva.ttsroad.data.PlaybackPreferences
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TokenCipher
import dk.perspektiva.ttsroad.data.TokenStore
import dk.perspektiva.ttsroad.player.FakePlayer
import dk.perspektiva.ttsroad.player.PendingProgressStore
import dk.perspektiva.ttsroad.player.PlaybackHistoryStore
import dk.perspektiva.ttsroad.player.PlayedMarks
import dk.perspektiva.ttsroad.player.historyAccountKey
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlaybackRecordingTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val tokens = TokenStore(context, object : TokenCipher {
        override fun seal(plaintext: String) = "test-$plaintext"
        override fun open(stored: String?) = stored?.removePrefix("test-")
    })
    private val preferences = PlaybackPreferences(context)
    private lateinit var owner: SessionState
    private val marks = PlayedMarks()
    private val pending = PendingProgressStore(context)
    private val recorder = PlaybackRecording(pending, marks)
    private val history = PlaybackHistoryStore(context)
    private val results = mutableListOf<RecordedProgress>()

    @Before
    fun setUp() = runBlocking {
        login("one")
        owner = tokens.current()
        history.bindAccount(historyAccountKey(owner))
        preferences.setAutoMarkPlayed(true)
        pending.resolve(pending.pending())
        history.clear()
        history.flush()
    }

    private suspend fun login(name: String) {
        tokens.saveLogin("https://reading.test", LoginResponse(token = name, user = MobileUser(1, name)))
    }

    @After
    fun clear() = runBlocking { tokens.clearAll() }

    private fun observation(chapter: Int, position: Long, at: Long = System.currentTimeMillis()) = ProgressObservation(
        item = MediaItem.Builder()
            .setMediaId("chapter:$chapter")
            .setUri("https://reading.test/audio/$chapter.mp3")
            .setMediaMetadata(MediaMetadata.Builder().setExtras(Bundle().apply {
                putInt("fiction_id", 9)
                putInt("chapter_id", chapter)
                putString(AudioAccountExtra, owner.username)
            }).build())
            .build(),
        position = position,
        duration = 120_000L,
        completed = position == 120_000L,
        deferMark = false,
        observedAt = at,
    )

    @Test
    fun `a completion carries its mark revision until settlement but never across processes`() {
        val completed = requireNotNull(recorder.record(observation(1, 120_000L), owner, autoMark = true))
        assertTrue(completed.newlyPlayed)
        assertTrue(completed.pending.playedRevision > 0L)
        assertEquals(marks.revision, completed.pending.playedRevision)
        assertEquals(0L, PendingProgressStore(context).pendingFor(owner).single().playedRevision)

        val rejected = pending.resolve(listOf(completed.pending)).single()
        marks.remember(listOf(2), played = true)
        assertTrue(marks.applyCorrection(rejected, played = false))
        assertFalse(marks.resolve(1, loadedAsPlayed = true, thresholdReached = false))
        assertTrue(marks.resolve(2, loadedAsPlayed = false, thresholdReached = false))
    }

    private suspend fun finish(vararg outstanding: ProgressObservation, player: FakePlayer = FakePlayer()) {
        recorder.finish(player, outstanding.toList(), tokens, preferences, historyAccountKey(owner), history, { false }) { sample, entry ->
            results += entry
            history.record(
                entry.pending.recordedAtMillis, sample.item.mediaId, entry.pending.fictionId,
                entry.pending.chapterId, "Chapter", "Book", sample.position,
            )
        }
    }

    @Test
    fun `a pending seek survives destruction even when queue installation still owns the token mutex`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val released = CountDownLatch(1)
        val installing = launch(Dispatchers.IO) {
            tokens.withCurrentSession(owner) {
                entered.complete(Unit)
                released.await(10, TimeUnit.SECONDS)
            }
        }
        val seek = observation(2, 0L)
        try {
            withTimeout(3_000L) {
                entered.await()
                finish(seek)
            }
            assertTrue(installing.isActive)
        } finally {
            released.countDown()
            installing.join()
        }
        val entry = PendingProgressStore(context).pendingFor(owner).single()
        assertEquals(0.0, entry.positionSeconds, 0.0)
        assertEquals(seek.observedAt, entry.recordedAtMillis)
        assertEquals(seek.observedAt, PlaybackHistoryStore(context).snapshots.value.single().timestamp)
        assertNull(recorder.record(observation(2, 60_000L), owner, autoMark = true))
        assertEquals(entry, pending.pendingFor(owner).single())
    }

    @Test
    fun `a cancelled return from disk keeps the exact completion and cannot recreate an acknowledged entry`() = runBlocking {
        val completed = observation(1, 120_000L)
        val written = requireNotNull(recorder.record(completed, owner, autoMark = true))
        assertTrue(written.newlyPlayed)
        pending.resolve(listOf(written.pending))
        val pause = observation(2, 15_000L, completed.observedAt)
        finish(completed, pause)
        assertEquals(written, results.first())
        assertEquals(listOf(1, 2), results.map { it.pending.chapterId })
        assertEquals(listOf(true, false), results.map { it.newlyPlayed })
        assertEquals(2, pending.pendingFor(owner).single().chapterId)
        val restored = PlaybackHistoryStore(context).snapshots.value
        assertEquals(results.map { it.pending.recordedAtMillis }, restored.map { it.timestamp })
    }

    @Test
    fun `final live audio preserves a prior pause and records its own completion without leaking marks`() = runBlocking {
        val earlier = observation(1, 52_000L, System.currentTimeMillis() - 15_000L)
        val media = SimpleBasePlayer.MediaItemData.Builder("live")
            .setMediaItem(earlier.item).setDurationUs(120_000_000L).build()
        finish(earlier, player = FakePlayer(listOf(media), playing = true, positionMs = 115_000L))
        assertEquals(listOf(false, true), results.map { it.newlyPlayed })
        assertEquals(115.0, pending.pendingFor(owner).single().positionSeconds, 0.0)
        assertTrue(pending.pendingFor(owner).single().isPlayed)
        assertEquals(listOf(52_000L, 115_000L), PlaybackHistoryStore(context).snapshots.value.map { it.positionMs })
        assertFalse(marks.resolve(1, loadedAsPlayed = false, thresholdReached = false))
    }

    @Test
    fun `detached marks retain manual overrides and honor the auto mark preference`() = runBlocking {
        marks.remember(listOf(1), true)
        preferences.setAutoMarkPlayed(false)
        finish(observation(1, 20_000L), observation(2, 120_000L))
        assertEquals(listOf(true, false), results.map { it.pending.isPlayed })
        assertFalse(results.any { it.newlyPlayed })
    }

    @Test
    fun `a switch of account never adopts the previous queue or its history`() = runBlocking {
        val seek = observation(1, 22_000L)
        login("two")
        history.bindAccount(historyAccountKey(tokens.current()))
        finish(seek)
        assertTrue(results.isEmpty())
        assertTrue(pending.isEmpty())
        assertTrue(PlaybackHistoryStore(context).snapshots.value.isEmpty())
    }

    @Test
    fun `a new history binding rejects the old callback without losing its owned position`() = runBlocking {
        history.bindAccount("next-account")
        finish(observation(1, 22_000L))
        assertTrue(results.isEmpty())
        assertEquals(22.0, pending.pendingFor(owner).single().positionSeconds, 0.0)
        assertTrue(PlaybackHistoryStore(context).snapshots.value.isEmpty())
    }
}
