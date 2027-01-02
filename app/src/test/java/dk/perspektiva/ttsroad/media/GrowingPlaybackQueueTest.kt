package dk.perspektiva.ttsroad.media

import android.os.Bundle
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.download.offlineStartIn
import dk.perspektiva.ttsroad.player.SleepTimerAction
import dk.perspektiva.ttsroad.player.SleepTimerController
import dk.perspektiva.ttsroad.player.buildQueue
import dk.perspektiva.ttsroad.player.playerUiStateOf
import dk.perspektiva.ttsroad.player.waitingForAudio
import dk.perspektiva.ttsroad.widget.toggleWidgetPlayback
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GrowingPlaybackQueueTest {
    private fun item(id: Int, fiction: Int = 1) = MediaItem.Builder()
        .setMediaId("chapter:$id")
        .setMediaMetadata(MediaMetadata.Builder().setExtras(Bundle().apply {
            putInt("fiction_id", fiction)
            putInt("chapter_id", id)
        }).build()).build()

    private class QueuePlayer(
        items: List<MediaItem>,
        private val durationMs: Long = 600_000,
    ) : SimpleBasePlayer(Looper.getMainLooper()) {
        var entries = items.map { data(it, durationMs) }
        var index = 0
        var position = 321L
        var ready = true
        var state = Player.STATE_READY
        var seeks = 0
        fun publish() = invalidateState()
        fun replace(items: List<MediaItem>) {
            entries = items.map { data(it, durationMs) }
            index = 0
            publish()
        }
        /** What Media3 does with a replaced item whose URI is the same: the entry stays, its item changes. */
        fun edit(at: Int, item: MediaItem) {
            entries = entries.toMutableList().apply { set(at, get(at).buildUpon().setMediaItem(item).build()) }
            publish()
        }
        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(entries).setCurrentMediaItemIndex(index)
            .setContentPositionMs(position)
            .setPlayWhenReady(ready, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(state).build()
        override fun handleAddMediaItems(index: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
            entries = entries.toMutableList().apply { addAll(index, mediaItems.map { data(it, durationMs) }) }
            if (index <= this.index) this.index += mediaItems.size
            return Futures.immediateVoidFuture()
        }
        override fun handleReplaceMediaItems(
            fromIndex: Int, toIndex: Int, mediaItems: List<MediaItem>,
        ): ListenableFuture<*> {
            entries = entries.take(fromIndex) + mediaItems.map { data(it, durationMs) } + entries.drop(toIndex)
            return Futures.immediateVoidFuture()
        }
        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            index = mediaItemIndex
            position = positionMs
            state = Player.STATE_READY
            seeks++
            return Futures.immediateVoidFuture()
        }
        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            ready = playWhenReady
            return Futures.immediateVoidFuture()
        }
        override fun handleSetMediaItems(
            mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<*> {
            entries = mediaItems.map { data(it, durationMs) }
            index = startIndex.coerceAtLeast(0)
            position = startPositionMs
            state = Player.STATE_READY
            return Futures.immediateVoidFuture()
        }
        override fun handleStop(): ListenableFuture<*> {
            state = Player.STATE_IDLE
            return Futures.immediateVoidFuture()
        }
        override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()
        companion object {
            fun data(item: MediaItem, durationMs: Long) = MediaItemData.Builder(Any())
                .setMediaItem(item)
                .setDurationUs(if (durationMs > 0) durationMs * 1000 else C.TIME_UNSET)
                .build()
        }
    }

    @Test fun `a queue refresh adopts revised audio without restarting the current chapter`() = runTest {
        fun recording(id: Int, hash: String?) = TtsRoadMediaItems.chapter(
            ChapterSummary(id = id, fictionId = 1, audio = AudioInfo(url = "/audio/$id.mp3", sha256 = hash)),
            serverUrl = "https://server.example",
        )!!
        val old = (1..3).map { recording(it, "a".repeat(64)) }
        val player = QueuePlayer(old)
        val fresh = listOf(recording(1, "b".repeat(64)), recording(2, "c".repeat(64)), recording(3, null))
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 }, { fresh }, { null }, { true })

        queue.refresh()

        assertEquals(old[0], player.currentMediaItem)
        assertEquals(321L, player.currentPosition)
        assertEquals(fresh[1].localConfiguration?.uri, player.getMediaItemAt(1).localConfiguration?.uri)
        assertEquals(fresh[1].requestMetadata.mediaUri, player.getMediaItemAt(1).requestMetadata.mediaUri)
        assertEquals(old[2], player.getMediaItemAt(2))
    }

    @Test fun `paused early queue does not load over an hour of polling`() = runTest {
        val player = QueuePlayer((1..100).map { item(it) })
        player.ready = false
        var loads = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { loads++; listOf(item(101)) }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(0, loads)
        assertEquals(100, player.mediaItemCount)
        assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
        assertEquals(321L, player.currentPosition)
        assertFalse(player.playWhenReady)
    }

    @Test fun `playing far from chapter boundary does not load over an hour of polling`() = runTest {
        for (index in listOf(0, 50, 99)) {
            val player = QueuePlayer((1..100).map { item(it) })
            player.index = index
            player.position = 321L
            var loads = 0
            val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
                { loads++; emptyList() }, { fail("Must not advance"); null }, { true })
            queue.start()
            testScheduler.runCurrent()
            assertTrue(player.isPlaying)
            testScheduler.advanceTimeBy(3_600_000)
            testScheduler.runCurrent()
            assertEquals(0, loads)
            assertEquals(100, player.mediaItemCount)
            assertEquals(index, player.currentMediaItemIndex)
            assertEquals(0, player.seeks)
        }
    }

    @Test fun `early controller Next reconciles new gap chapter before either next command`() = runTest {
        for (chapterOnly in listOf(false, true)) {
            val player = QueuePlayer(listOf(item(1), item(3)))
            var loaded = listOf(item(1), item(3))
            var loads = 0
            val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
                { loads++; loaded }, { fail("Must not advance"); null }, { true })
            queue.start()
            val session = MediaSession.Builder(ApplicationProvider.getApplicationContext(), queue.sessionPlayer).build()
            val controller = MediaController.Builder(ApplicationProvider.getApplicationContext(), session.token)
                .buildAsync().get()
            try {
                testScheduler.runCurrent()
                testScheduler.advanceTimeBy(3_600_000)
                testScheduler.runCurrent()
                assertEquals(0, loads)
                loaded = listOf(item(1), item(2), item(3))
                if (chapterOnly) controller.seekToNextMediaItem() else controller.seekToNext()
                org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                testScheduler.runCurrent()
                assertEquals(1, loads)
                assertEquals(listOf("chapter:1", "chapter:2", "chapter:3"), player.entries.map { it.mediaItem.mediaId })
                assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
                assertEquals(1, player.currentMediaItemIndex)
                assertEquals(0L, player.currentPosition)
                assertTrue(player.playWhenReady)
                assertEquals(1, player.seeks)
                testScheduler.advanceTimeBy(3_600_000)
                testScheduler.runCurrent()
                assertEquals(1, loads)
            } finally {
                controller.release()
                session.release()
            }
        }
    }

    @Test fun `early tail Next is available to controller and discovers ready successor`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        var loads = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { loads++; listOf(item(1), item(2)) }, { fail("Must not advance"); null }, { true })
        queue.start()
        val session = MediaSession.Builder(ApplicationProvider.getApplicationContext(), queue.sessionPlayer).build()
        val controller = MediaController.Builder(ApplicationProvider.getApplicationContext(), session.token)
            .buildAsync().get()
        try {
            testScheduler.runCurrent()
            testScheduler.advanceTimeBy(3_600_000)
            testScheduler.runCurrent()
            assertEquals(0, loads)
            assertFalse(player.hasNextMediaItem())
            assertTrue(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
            assertTrue(dk.perspektiva.ttsroad.player.canRequestNextChapter(controller))
            assertTrue(dk.perspektiva.ttsroad.player.playerUiStateOf(controller, emptyList()).hasNext)
            controller.seekToNextMediaItem()
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            testScheduler.runCurrent()
            assertEquals(1, loads)
            assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
            assertEquals(1, player.seeks)
        } finally {
            controller.release()
            session.release()
        }
    }

    @Test fun `Next waiting for boundary poll follows newly inserted successor once`() = runTest {
        val player = QueuePlayer(listOf(item(1), item(3)))
        player.position = 590_000
        val response = CompletableDeferred<List<MediaItem>>()
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { response.await() }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        queue.sessionPlayer.seekToNextMediaItem()
        assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
        response.complete(listOf(item(1), item(2), item(3)))
        testScheduler.runCurrent()
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals(1, player.seeks)
        assertTrue(player.playWhenReady)
    }

    @Test fun `early Next remains paused after suspended gap reconciliation`() = runTest {
        val player = QueuePlayer(listOf(item(1), item(3)))
        val response = CompletableDeferred<List<MediaItem>>()
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { response.await() }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        queue.sessionPlayer.seekToNextMediaItem()
        assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
        assertEquals(321L, player.currentPosition)
        player.pause()
        response.complete(listOf(item(0), item(1), item(2), item(3)))
        testScheduler.runCurrent()
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals(2, player.currentMediaItemIndex)
        assertEquals(0L, player.currentPosition)
        assertFalse(player.playWhenReady)
        assertEquals(1, player.seeks)
    }

    @Test fun `explicit Next while paused loads once and keeps successor paused`() = runTest {
        val player = QueuePlayer(listOf(item(1), item(3)))
        player.ready = false
        var loads = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { loads++; listOf(item(1), item(2), item(3)) }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        queue.sessionPlayer.seekToNext()
        testScheduler.runCurrent()
        assertEquals(1, loads)
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertFalse(player.playWhenReady)
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(1, loads)
    }

    @Test fun `Next offline error or timeout falls back to local successor`() = runTest {
        for (timeout in listOf(false, true)) {
            val player = QueuePlayer(listOf(item(1), item(3)))
            val response = CompletableDeferred<List<MediaItem>>()
            val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 }, {
                if (timeout) response.await() else throw java.io.IOException()
            }, { fail("Must not advance"); null }, { true })
            queue.start()
            testScheduler.runCurrent()
            queue.sessionPlayer.seekToNextMediaItem()
            if (timeout) {
                testScheduler.advanceTimeBy(2_999)
                testScheduler.runCurrent()
                assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
                testScheduler.advanceTimeBy(1)
            }
            testScheduler.runCurrent()
            assertEquals("chapter:3", player.currentMediaItem!!.mediaId)
            assertTrue(player.playWhenReady)
            assertEquals(1, player.seeks)
            response.complete(listOf(item(1), item(2), item(3)))
            testScheduler.runCurrent()
            assertEquals(2, player.mediaItemCount)
        }
    }

    @Test fun `Next discards suspended response and transition after replacement or session change`() = runTest {
        for (replace in listOf(false, true)) {
            val player = QueuePlayer(listOf(item(1), item(3)))
            var session = 1
            val response = CompletableDeferred<List<MediaItem>>()
            val queue = GrowingPlaybackQueue(player, backgroundScope, { session },
                { response.await() }, { fail("Must not advance"); null }, { true })
            queue.start()
            testScheduler.runCurrent()
            queue.sessionPlayer.seekToNext()
            if (replace) player.replace(listOf(item(1), item(3))) else session++
            response.complete(listOf(item(1), item(2), item(3)))
            testScheduler.runCurrent()
            assertEquals(2, player.mediaItemCount)
            assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
            assertEquals(321L, player.currentPosition)
            assertEquals(0, player.seeks)
        }
    }

    @Test fun `manual seek during Next request supersedes pending navigation`() = runTest {
        val player = QueuePlayer(listOf(item(1), item(3)))
        val response = CompletableDeferred<List<MediaItem>>()
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { response.await() }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        queue.sessionPlayer.seekToNextMediaItem()
        queue.sessionPlayer.seekTo(0, 100L)
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        response.complete(listOf(item(1), item(2), item(3)))
        testScheduler.runCurrent()
        assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
        assertEquals(100L, player.currentPosition)
        assertEquals(1, player.seeks)
    }

    @Test fun `rapid Next requests preserve number of forward transitions`() = runTest {
        val player = QueuePlayer(listOf(item(1), item(3), item(4)))
        val response = CompletableDeferred<List<MediaItem>>()
        var loads = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { loads++; response.await() }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        queue.sessionPlayer.seekToNextMediaItem()
        queue.sessionPlayer.seekToNextMediaItem()
        assertEquals(1, loads)
        response.complete(listOf(item(1), item(2), item(3), item(4)))
        testScheduler.runCurrent()
        assertEquals("chapter:3", player.currentMediaItem!!.mediaId)
        assertEquals(2, player.seeks)
        assertTrue(player.playWhenReady)
    }

    @Test fun `ended during explicit Next does not cause a double transition`() = runTest {
        val player = QueuePlayer(listOf(item(1), item(3)))
        val response = CompletableDeferred<List<MediaItem>>()
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { response.await() }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        queue.sessionPlayer.seekToNextMediaItem()
        player.state = Player.STATE_ENDED
        player.publish()
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        response.complete(listOf(item(1), item(2), item(3)))
        testScheduler.runCurrent()
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals(1, player.seeks)
    }

    @Test fun `near-end poll fills gap before imminent queued transition`() = runTest {
        val player = QueuePlayer(listOf(item(1), item(3)))
        var loaded = listOf(item(1), item(3))
        var loads = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { loads++; loaded }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(0, loads)
        player.position = 540_000
        player.publish()
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(1, loads)
        assertEquals(2, player.mediaItemCount)
        player.pause()
        loaded = listOf(item(1), item(2), item(3))
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(1, loads)
        assertEquals(2, player.mediaItemCount)
        player.play()
        player.position = 590_000
        player.publish()
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(2, loads)
        assertEquals(listOf("chapter:1", "chapter:2", "chapter:3"), player.entries.map { it.mediaItem.mediaId })
        assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
        assertEquals(590_000L, player.currentPosition)
        assertEquals(0, player.seeks)
        assertTrue(player.isPlaying)
        assertEquals("chapter:2", player.getMediaItemAt(player.nextMediaItemIndex).mediaId)
        player.seekToNextMediaItem()
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals(0L, player.currentPosition)
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(2, loads)
    }

    @Test fun `last chapter polls in final minute and stops after transition to early successor`() = runTest {
        val chapters = listOf(item(1), item(2))
        val player = QueuePlayer(chapters)
        player.index = 1
        player.position = 539_000
        var loaded = chapters
        var loads = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { loads++; loaded }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(0, loads)
        player.position = 540_000
        player.publish()
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(1, loads)
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(2, loads)
        loaded = chapters + item(3)
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(3, loads)
        assertEquals(listOf("chapter:1", "chapter:2", "chapter:3"), player.entries.map { it.mediaItem.mediaId })
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals(540_000L, player.currentPosition)
        assertEquals(0, player.seeks)
        player.seekToNextMediaItem()
        assertEquals("chapter:3", player.currentMediaItem!!.mediaId)
        assertEquals(0L, player.currentPosition)
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(3, loads)
    }

    @Test fun `pausing near boundary stops polling and resuming restarts it`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        player.position = 590_000
        var loads = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { loads++; listOf(item(1)) }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(1, loads)
        player.pause()
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(1, loads)
        player.play()
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(2, loads)
        assertEquals(590_000L, player.currentPosition)
        assertEquals(0, player.seeks)
    }

    @Test fun `unknown duration waits for ended event rather than polling while playing`() = runTest {
        val player = QueuePlayer(listOf(item(1)), durationMs = C.TIME_UNSET)
        var loads = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { loads++; listOf(item(1), item(2)) }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(0, loads)
        player.state = Player.STATE_ENDED
        player.publish()
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        testScheduler.runCurrent()
        assertEquals(1, loads)
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
    }

    @Test fun `service loop polls while ended and listener checks local queue first`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        var loaded = listOf(item(1))
        var loads = 0
        var advances = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 }, { loads++; loaded },
            { advances++; null }, { true })
        queue.start()
        assertEquals(Player.STATE_READY, player.playbackState)
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(0, loads)
        player.state = Player.STATE_ENDED
        player.publish()
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        testScheduler.runCurrent()
        assertEquals(1, loads)
        assertEquals(1, advances)
        loaded = listOf(item(1), item(2))
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(2, loads)
        assertEquals(2, player.mediaItemCount)
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals(1, advances)
        assertEquals(1, player.seeks)
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(2, loads)
    }

    @Test fun `terminal queues and explicit offline gaps never advertise waiting`() {
        val missing = ChapterSummary(id = 2, fictionId = 1, displayNumber = 2.0)
        for (items in listOf(
            listOf(item(1, fiction = 0)),
            listOf(item(1), item(2, fiction = 2)),
            listOf(item(1).withOfflineGap(missing)),
        )) {
            val player = QueuePlayer(items)
            player.index = items.lastIndex
            player.state = Player.STATE_ENDED
            player.publish()
            assertTrue(player.playWhenReady)
            assertFalse(playerUiStateOf(player, buildQueue(player)).canPause)
        }
    }

    @Test fun `widget Pause, Stop and sleep expiry silence a late chapter even with a poll in flight`() = runTest {
        for (action in listOf("widget", "stop", "timer")) {
            val player = QueuePlayer(listOf(item(1)))
            val late = CompletableDeferred<List<MediaItem>>()
            var loads = 0
            val queue = GrowingPlaybackQueue(
                player, backgroundScope, { 1 },
                { if (++loads == 1) listOf(item(1)) else late.await() },
                { null }, { true },
            )
            queue.start()
            testScheduler.runCurrent()
            assertTrue(player.isPlaying)
            player.state = Player.STATE_ENDED
            player.publish()
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            testScheduler.runCurrent()
            assertEquals("End event", 1, loads)
            testScheduler.advanceTimeBy(15_000)
            testScheduler.runCurrent()
            assertEquals("First poll", 2, loads)
            assertTrue(player.waitingForAudio)
            assertFalse(player.isPlaying)
            when (action) {
                "widget" -> player.toggleWidgetPlayback()
                "stop" -> player.stop()
                "timer" -> {
                    val timer = SleepTimerController()
                    timer.armDuration(10 * 60_000L)
                    timer.tick(0L, player.isPlaying, null, player.waitingForAudio)
                    val expiry = timer.tick(
                        SleepTimerController.PausedExpiryMs, player.isPlaying, null, player.waitingForAudio,
                    )
                    assertEquals(SleepTimerAction.Expire, expiry)
                    player.pause()
                }
            }
            assertFalse(player.waitingForAudio)
            late.complete(listOf(item(1), item(2)))
            testScheduler.advanceTimeBy(60_000)
            testScheduler.runCurrent()
            assertEquals(2, loads)
            assertEquals(2, player.mediaItemCount)
            assertEquals(0, player.seeks)
            assertFalse(playerUiStateOf(player, buildQueue(player)).canPause)
        }
    }

    @Test fun `ended listener refreshes paused queue once and resumes appended successor on play`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        player.ready = false
        var loads = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 },
            { loads++; listOf(item(1), item(2)) }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        assertEquals(Player.STATE_READY, player.playbackState)
        player.state = Player.STATE_ENDED
        player.publish()
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        testScheduler.runCurrent()
        assertEquals(1, loads)
        assertEquals(2, player.mediaItemCount)
        assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
        testScheduler.advanceTimeBy(3_600_000)
        testScheduler.runCurrent()
        assertEquals(1, loads)
        assertEquals(0, player.seeks)
        assertFalse(player.playWhenReady)
        player.play()
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(2, loads)
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals(1, player.seeks)
    }

    @Test fun `an offline gap reports the missing chapter and does not restart on reconnect`() = runTest {
        val missing = ChapterSummary(id = 44, fictionId = 1, displayNumber = 44.0)
        val player = QueuePlayer(listOf(item(43).withOfflineGap(missing)))
        var online = false
        var saves = 0
        val queue = GrowingPlaybackQueue(
            player, backgroundScope, { 1 },
            load = {
                if (!online) throw java.io.IOException()
                listOf(item(43), item(44), item(45))
            },
            advance = { fail("A missing chapter is not the end of the book"); null },
            allowContinuation = { true },
            saveEndedProgress = { _, _, _ -> saves++ },
        )
        queue.start()
        testScheduler.runCurrent()
        assertTrue(player.playWhenReady)
        player.state = Player.STATE_ENDED
        player.publish()
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        testScheduler.runCurrent()
        assertEquals(1, saves)
        assertFalse(player.playWhenReady)
        val ui = playerUiStateOf(player, buildQueue(player))
        assertFalse(ui.canPause)
        assertEquals(44, ui.offlineStartIn(1))
        assertNull(ui.offlineStartIn(2))
        assertTrue(requireNotNull(ui.error).contains("44"))
        online = true
        queue.refresh()
        assertTrue(player.hasNextMediaItem())
        val recovered = playerUiStateOf(player, buildQueue(player))
        assertEquals(listOf("chapter:43", "chapter:44", "chapter:45"), recovered.queue.map { it.mediaId })
        assertNull(recovered.error)
        assertEquals(44, recovered.offlineStartIn(1))
        assertNull(recovered.offlineStartIn(2))
        testScheduler.advanceTimeBy(60_000)
        testScheduler.runCurrent()
        assertEquals(0, player.seeks)
        assertEquals("chapter:43", player.currentMediaItem!!.mediaId)
        assertFalse(player.playWhenReady)

        // An explicit replay of the completed chapter takes precedence over that resume point.
        player.seekTo(0, 0)
        val replay = playerUiStateOf(player, buildQueue(player))
        assertNull(replay.offlineGapChapterId)
        assertEquals(43, replay.offlineStartIn(1))
    }

    @Test fun `ended poll retries offline failure and discovers late chapter without advancing`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        var offline = true
        var loads = 0
        val queue = GrowingPlaybackQueue(player, backgroundScope, { 1 }, {
            loads++
            if (offline) throw java.io.IOException()
            listOf(item(1), item(2))
        }, { fail("Must not advance"); null }, { true })
        queue.start()
        testScheduler.runCurrent()
        assertEquals(Player.STATE_READY, player.playbackState)
        player.state = Player.STATE_ENDED
        player.publish()
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        testScheduler.runCurrent()
        assertEquals(1, loads)
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(2, loads)
        assertEquals(1, player.mediaItemCount)
        assertEquals(321L, player.currentPosition)
        assertTrue(player.playWhenReady)
        assertEquals(0, player.seeks)
        offline = false
        testScheduler.advanceTimeBy(15_000)
        testScheduler.runCurrent()
        assertEquals(3, loads)
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals(1, player.seeks)
    }

    @Test fun `boundary poll discards response after replacement or session change`() = runTest {
        for (replace in listOf(false, true)) {
            val player = QueuePlayer(listOf(item(1)))
            player.position = 590_000
            var session = 1
            val response = CompletableDeferred<List<MediaItem>>()
            var loads = 0
            val queue = GrowingPlaybackQueue(player, backgroundScope, { session },
                { loads++; response.await() }, { fail("Must not advance"); null }, { true })
            queue.start()
            testScheduler.runCurrent()
            testScheduler.advanceTimeBy(15_000)
            testScheduler.runCurrent()
            assertEquals(1, loads)
            if (replace) player.replace(listOf(item(1))) else session++
            response.complete(listOf(item(1), item(2)))
            testScheduler.runCurrent()
            assertEquals(1, player.mediaItemCount)
            assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
            assertEquals(590_000L, player.currentPosition)
            assertEquals(0, player.seeks)
        }
    }

    @Test fun `inserts gaps in server order without changing current position or pause`() = runTest {
        val player = QueuePlayer(listOf(item(2), item(4)))
        player.ready = false
        val queue = GrowingPlaybackQueue(player, this, { 1 },
            { listOf(item(1), item(2), item(3), item(3), item(4), item(5)) }, { null }, { true })
        queue.refresh()
        queue.refresh()
        assertEquals(listOf(1, 2, 3, 4, 5).map { "chapter:$it" }, player.entries.map { it.mediaItem.mediaId })
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals(321L, player.currentPosition)
        assertFalse(player.playWhenReady)
        assertEquals(0, player.seeks)
    }

    @Test fun `ended refresh seeks local successor before server advancement`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        player.state = Player.STATE_ENDED
        var advances = 0
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { listOf(item(1), item(2)) },
            { advances++; null }, { true })
        queue.refresh(true)
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals(0L, player.currentPosition)
        assertEquals(1, player.seeks)
        assertTrue(player.playWhenReady)
        assertEquals(0, advances)
    }

    @Test fun `late availability resumes ended queue but polls never advance server`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        player.state = Player.STATE_ENDED
        var loaded = listOf(item(1))
        var advances = 0
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { loaded }, { advances++; null }, { true })
        queue.refresh(true)
        queue.refresh(true)
        queue.refresh()
        assertEquals(1, advances)
        loaded = listOf(item(1), item(2))
        queue.refresh()
        assertEquals(1, player.seeks)
        assertEquals(1, advances)
    }

    @Test fun `same fiction replacement rejects suspended response`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        val response = CompletableDeferred<List<MediaItem>>()
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { response.await() }, { null }, { true })
        val refresh = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh() }
        player.replace(listOf(item(1)))
        response.complete(listOf(item(1), item(2)))
        refresh.join()
        assertEquals(1, player.mediaItemCount)
    }

    @Test fun `session change rejects suspended response`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        var session = 1
        val response = CompletableDeferred<List<MediaItem>>()
        val queue = GrowingPlaybackQueue(player, this, { session }, { response.await() }, { null }, { true })
        val refresh = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh() }
        session++
        response.complete(listOf(item(1), item(2)))
        refresh.join()
        assertEquals(1, player.mediaItemCount)
    }

    @Test fun `pause during request and end of chapter sleep prevent continuation`() = runTest {
        for (sleep in listOf(false, true)) {
            val player = QueuePlayer(listOf(item(1)))
            player.state = Player.STATE_ENDED
            val response = CompletableDeferred<List<MediaItem>>()
            var advances = 0
            val queue = GrowingPlaybackQueue(player, this, { 1 }, { response.await() },
                { advances++; null }, { !sleep })
            val refresh = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
            if (!sleep) { player.ready = false; player.publish() }
            response.complete(listOf(item(1), item(2)))
            refresh.join()
            assertEquals(2, player.mediaItemCount)
            assertEquals(0, player.seeks)
            assertEquals(0, advances)
        }
    }

    @Test fun `poll and ended requests serialize and only advance once`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        val response = CompletableDeferred<List<MediaItem>>()
        var loads = 0
        var advances = 0
        val queue = GrowingPlaybackQueue(player, this, { 1 },
            { loads++; response.await() }, { advances++; null }, { true })
        val poll = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh() }
        player.state = Player.STATE_ENDED
        player.publish()
        val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
        assertEquals(1, loads)
        response.complete(listOf(item(1)))
        poll.join()
        ended.join()
        queue.refresh()
        assertEquals(1, advances)
    }

    @Test fun `an advanced chapter without a queue row resumes once at its saved position`() = runTest {
        val player = QueuePlayer(listOf(item(1))).apply { state = Player.STATE_ENDED }
        val chapter = dk.perspektiva.ttsroad.data.QueueItem(
            id = null, chapterId = 3, fictionId = 2,
            positionSeconds = 120.0, audioDuration = 600.0,
            audio = AudioInfo(url = "/audio/book-b/0001.mp3"),
        )
        var pops = 0
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { id -> listOf(item(if (id == 1) 1 else 3, id)) },
            { pops++; TtsRoadMediaItems.queueItem(chapter, "https://s") }, { true })

        queue.refresh(true)
        queue.refresh()
        assertEquals(1, pops)
        assertEquals("chapter:3", player.currentMediaItem!!.mediaId)
        assertEquals(120_000L, player.position)
        assertTrue(player.ready)
    }

    @Test fun `an ambiguous advance failure is reported once and never retried for the same end`() = runTest {
        val player = QueuePlayer(listOf(item(1))).apply { state = Player.STATE_ENDED }
        var pops = 0
        var warnings = 0
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { listOf(item(1)) },
            { pops++; error("unreadable reply") }, { true }, onAdvanceFailed = { warnings++ })

        queue.refresh(true)
        queue.refresh()
        queue.refresh(true)
        assertEquals(1, pops)
        assertEquals(1, warnings)
        assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
    }

    @Test fun `replacement or logout during server advance rejects returned item`() = runTest {
        for (replace in listOf(false, true)) {
            val player = QueuePlayer(listOf(item(1)))
            player.state = Player.STATE_ENDED
            val response = CompletableDeferred<MediaItem?>()
            var session: Int? = 1
            val queue = GrowingPlaybackQueue(player, this, { session }, { listOf(item(1)) },
                { response.await() }, { true })
            val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
            if (replace) player.replace(listOf(item(1)))
            else session = null
            response.complete(item(9, 2))
            ended.join()
            assertEquals("chapter:1", player.currentMediaItem!!.mediaId)
            assertEquals(0, player.seeks)
        }
    }

    @Test fun `final captured progress flush completes before destructive advance`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        player.state = Player.STATE_ENDED
        val flushed = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { listOf(item(1)) },
            { events += "advance"; null }, { true }, { captured, position, _ ->
                assertEquals("chapter:1", captured.mediaId)
                assertEquals(321L, position)
                events += "save"
                flushed.await()
                events += "flushed"
            })
        val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
        val poll = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh() }
        assertEquals(listOf("save"), events)
        flushed.complete(Unit)
        ended.join()
        poll.join()
        assertEquals(listOf("save", "flushed", "advance"), events)
    }

    @Test fun `a cold discovery rechecks the ended entry and listener intent before consuming Up Next`() = runTest {
        for (change in listOf("book", "same chapter", "account", "seek", "pause", "timer", "metadata")) {
            val player = QueuePlayer(listOf(item(1)))
            player.state = Player.STATE_ENDED
            val discovered = CompletableDeferred<Unit>()
            var session = 1
            var allowed = true
            var posts = 0
            val queue = GrowingPlaybackQueue(
                player, this, { session }, { listOf(item(1)) },
                advance = { canAdvance ->
                    discovered.await()
                    if (canAdvance()) posts++
                    null
                },
                allowContinuation = { allowed },
            )
            val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
            when (change) {
                "book" -> player.replace(listOf(item(4, fiction = 2)))
                "same chapter" -> player.replace(listOf(item(1)))
                "account" -> session++
                "seek" -> player.seekTo(0L)
                "pause" -> player.pause()
                "timer" -> allowed = false
                "metadata" -> player.edit(0, renamed(item(1)))
            }
            discovered.complete(Unit)
            ended.join()
            assertEquals(change, if (change == "metadata") 1 else 0, posts)
            if (change == "seek") {
                player.state = Player.STATE_ENDED
                player.position = 321L
                player.publish()
                queue.refresh(true)
                queue.refresh(true)
                assertEquals("a later real ending can still claim the first row, once", 1, posts)
            }
        }
    }

    @Test fun `replacement during final progress flush prevents advance`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        player.state = Player.STATE_ENDED
        val flushed = CompletableDeferred<Unit>()
        var advances = 0
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { listOf(item(1)) },
            { advances++; null }, { true }, { _, _, _ -> flushed.await() })
        val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
        player.replace(listOf(item(1)))
        flushed.complete(Unit)
        ended.join()
        assertEquals(0, advances)
    }

    // #568. A cover, title or author edited mid-playback is written into the queue's items where
    // they stand. That makes the ended item a different MediaItem and the same entry, and the end
    // of a book must not mistake the one for the other: the first would leave the book finished and
    // nothing playing, the second would take the next book off Up Next and never play it.
    private fun renamed(item: MediaItem) = item.buildUpon()
        .setMediaMetadata(item.mediaMetadata.buildUpon().setAlbumTitle("Renamed").build())
        .build()

    @Test fun `a book edited during the final progress flush still advances`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        player.state = Player.STATE_ENDED
        val flushed = CompletableDeferred<Unit>()
        var advances = 0
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { listOf(item(1)) },
            { advances++; null }, { true }, { _, _, _ -> flushed.await() })
        val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
        player.edit(0, renamed(item(1)))
        flushed.complete(Unit)
        ended.join()
        assertEquals(1, advances)
    }

    @Test fun `a book edited during the server advance still takes the handoff`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        player.state = Player.STATE_ENDED
        val response = CompletableDeferred<MediaItem?>()
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { listOf(item(1)) },
            { response.await() }, { true })
        val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
        player.edit(0, renamed(item(1)))
        response.complete(item(9, 2))
        ended.join()
        assertEquals("chapter:9", player.currentMediaItem!!.mediaId)
        assertTrue(player.playWhenReady)
    }

    @Test fun `a book edited while its last chapter is loading still resumes a late successor`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        player.state = Player.STATE_ENDED
        val loaded = CompletableDeferred<List<MediaItem>>()
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { loaded.await() },
            { fail("Must not advance"); null }, { true })
        val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
        player.edit(0, renamed(item(1)))
        loaded.complete(listOf(item(1), item(2)))
        ended.join()
        assertEquals("chapter:2", player.currentMediaItem!!.mediaId)
        assertEquals("Renamed", player.getMediaItemAt(0).mediaMetadata.albumTitle.toString())
    }

    @Test fun `pause or sleep during advance installs first handoff paused without another pop`() = runTest {
        for (sleep in listOf(false, true)) {
            val player = QueuePlayer(listOf(item(1)))
            player.state = Player.STATE_ENDED
            val response = CompletableDeferred<MediaItem?>()
            var allowed = true
            var advances = 0
            val queue = GrowingPlaybackQueue(player, this, { 1 },
                { fiction -> listOf(if (fiction == 1) item(1) else item(9, 2)) },
                { advances++; response.await() }, { allowed })
            val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
            assertEquals(1, advances)
            if (sleep) allowed = false else player.pause()
            response.complete(item(9, 2))
            ended.join()
            assertEquals("chapter:9", player.currentMediaItem!!.mediaId)
            assertFalse(player.playWhenReady)
            queue.refresh()
            queue.refresh(true)
            assertEquals(1, advances)
            player.play()
            assertEquals("chapter:9", player.currentMediaItem!!.mediaId)
            assertTrue(player.playWhenReady)
            assertEquals(1, advances)
        }
    }

    @Test fun `backward seek during advance retains handoff until natural completion`() = runTest {
        verifySeekDuringAdvance(1)
    }

    @Test fun `earlier chapter seek during advance retains handoff until natural completion`() = runTest {
        verifySeekDuringAdvance(0)
    }

    private suspend fun kotlinx.coroutines.test.TestScope.verifySeekDuringAdvance(targetIndex: Int) {
        val chapters = listOf(item(1), item(2))
        val player = QueuePlayer(chapters)
        player.index = 1
        player.state = Player.STATE_ENDED
        val response = CompletableDeferred<MediaItem?>()
        var advances = 0
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { chapters },
            { advances++; response.await() }, { true })
        val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
        assertEquals(1, advances)
        player.seekTo(targetIndex, 100L)
        response.complete(item(9, 2))
        ended.join()
        assertEquals(chapters[targetIndex].mediaId, player.currentMediaItem!!.mediaId)
        assertEquals(100L, player.currentPosition)
        assertTrue(player.playWhenReady)
        queue.refresh()
        assertEquals(chapters[targetIndex].mediaId, player.currentMediaItem!!.mediaId)
        assertEquals(100L, player.currentPosition)
        assertEquals(1, advances)
        player.seekTo(1, 321L)
        player.state = Player.STATE_ENDED
        player.publish()
        queue.refresh(true)
        assertEquals("chapter:9", player.currentMediaItem!!.mediaId)
        assertEquals(1, advances)
    }

    @Test fun `pending handoff is discarded after playlist replacement or session change`() = runTest {
        for (replace in listOf(false, true)) {
            val player = QueuePlayer(listOf(item(1)))
            player.state = Player.STATE_ENDED
            var session = 1
            val response = CompletableDeferred<MediaItem?>()
            var advances = 0
            val queue = GrowingPlaybackQueue(player, this, { session }, { listOf(item(1)) },
                { advances++; if (advances == 1) response.await() else item(10, 2) }, { true })
            val ended = launch(start = CoroutineStart.UNDISPATCHED) { queue.refresh(true) }
            player.seekTo(0, 100L)
            response.complete(item(9, 2))
            ended.join()
            if (replace) player.replace(listOf(item(1))) else session++
            player.state = Player.STATE_ENDED
            player.publish()
            queue.refresh(true)
            assertEquals("chapter:10", player.currentMediaItem!!.mediaId)
            assertEquals(2, advances)
        }
    }

    @Test fun `expired sleep timer pauses instead of resuming`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        player.state = Player.STATE_ENDED
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { listOf(item(1), item(2)) },
            { fail("Must not advance"); null }, {
                player.ready = false
                player.publish()
                false
            })
        queue.refresh(true)
        assertFalse(player.playWhenReady)
        assertEquals(0, player.seeks)
    }

    @Test fun `mixed fiction queue is not reconciled`() = runTest {
        val player = QueuePlayer(listOf(item(1), item(2, 2)))
        val queue = GrowingPlaybackQueue(player, this, { 1 },
            { fail("Must not load"); emptyList() }, { null }, { true })
        queue.refresh()
        assertEquals(2, player.mediaItemCount)
    }

    @Test fun `network failure leaves queue and playback untouched`() = runTest {
        val player = QueuePlayer(listOf(item(1)))
        var advances = 0
        val queue = GrowingPlaybackQueue(player, this, { 1 }, { throw java.io.IOException() },
            { advances++; null }, { true })
        queue.refresh(true)
        assertEquals(1, player.mediaItemCount)
        assertEquals(321L, player.currentPosition)
        assertTrue(player.playWhenReady)
        assertEquals(0, advances)
    }
}
