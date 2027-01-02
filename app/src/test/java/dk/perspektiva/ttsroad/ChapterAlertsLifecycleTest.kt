package dk.perspektiva.ttsroad

import android.app.Application
import android.app.NotificationManager
import dk.perspektiva.ttsroad.data.AudioInfo
import dk.perspektiva.ttsroad.data.ChapterNotificationChapter
import dk.perspektiva.ttsroad.data.ChapterNotificationEntry
import dk.perspektiva.ttsroad.data.ChapterNotificationFiction
import dk.perspektiva.ttsroad.data.ChapterNotificationsResponse
import dk.perspektiva.ttsroad.data.ChapterSummary
import dk.perspektiva.ttsroad.data.ChaptersResponse
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.player.historyAccountKey
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ChapterAlertsLifecycleTest {
    private val context = RuntimeEnvironment.getApplication()
    private val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val notifier = NewChapterNotifier(context)
    private val owner = SessionState("https://example.invalid/", token = "test", username = "reader")
    private val account = requireNotNull(historyAccountKey(owner))
    private val store = NewChapterSeenStore(context)

    @Before
    fun clear() {
        store.clear()
        notifier.clear()
    }

    private fun entry(id: Int, book: Int = 7, ready: Boolean = true, stamp: Long = 1L) = ChapterNotificationEntry(
        id = id, state = if (ready) "ready" else "pulled", playable = ready, dismissible = ready,
        fiction = ChapterNotificationFiction(id = book, title = "Book $book"),
        chapter = ChapterNotificationChapter(id = 100 + id, title = "Chapter $id"),
        readyAt = if (ready) Instant.ofEpochMilli(stamp).toString() else null,
    )

    private suspend fun poll(
        rows: List<ChapterNotificationEntry>,
        complete: Boolean = true,
        enabled: Boolean = true,
    ) = announceNewlyReady(
        rows, owner, NewChapterSeenStore(context), notifier, complete = complete, downloadsEnabled = enabled, now = 100L,
    ) { true }

    private fun action(): NotificationRoute.Play {
        val notification = manager.getNotification(NewChapterNotifier.Tag, NewChapterNotifier.NotificationId)
        val intent = shadowOf(notification.actions.single().actionIntent).savedIntent
        return consumeNotificationRoute(android.content.Intent(intent), allowPlay = true) as NotificationRoute.Play
    }

    @Test
    fun `promotions do not alert or download old pages and real conversions on later pages do`() = runBlocking {
        for (total in listOf(201, 401)) {
            clear()
            val all = (total downTo 1).map { entry(it) }
            assertTrue(poll(all.take(200), complete = false).isEmpty())
            // The first page may be all a closed app has ever observed.
            assertTrue(poll(all.drop(1).take(200), complete = total == 201).isEmpty())
            assertTrue(poll(all).isEmpty())
            assertTrue(store.record(account)!!.pending.isEmpty())
            assertEquals(0, manager.allNotifications.size)
            assertTrue(poll(all.drop(1)).isEmpty())

            val waiting = entry(total + 1, ready = false)
            assertTrue(poll(listOf(waiting) + all, complete = false).isEmpty())
            val converted = entry(total + 1).copy(readyAt = null)
            assertEquals(listOf(converted), poll(all + converted))
            assertTrue(poll(all + converted).isEmpty())
            assertEquals(setOf(converted.alertTarget()), store.record(account)!!.pending)
        }
    }

    @Test
    fun `server readiness timestamps distinguish a hidden conversion from an old ready row`() = runBlocking {
        val first = (401 downTo 202).map { entry(it) }
        poll(first, complete = false)
        val recent = entry(4, stamp = 101)
        val added = listOf(recent, entry(3, stamp = 99), entry(2).copy(readyAt = null), entry(1))
        assertEquals(listOf(recent), poll(first + added))
        assertTrue(poll(first + added).isEmpty())
        assertEquals(setOf(recent.alertTarget()), store.record(account)!!.pending)
    }

    @Test
    fun `dismissal stop and partial polls preserve unrelated actions and an empty poll clears the alert`() = runBlocking {
        poll(emptyList())
        val rows = listOf(entry(42), entry(9, book = 8), entry(41))
        poll(rows)
        assertEquals(listOf(42, 9, 41), action().targets.map { it.noticeId })
        poll(rows.take(1), complete = false)
        assertEquals(listOf(42, 9, 41), action().targets.map { it.noticeId })
        notifier.removeNotices(owner, setOf(42))
        assertEquals(listOf(9, 41), action().targets.map { it.noticeId })
        notifier.removeNotices(owner, emptySet(), fictionId = 8)
        assertEquals(listOf(41), action().targets.map { it.noticeId })
        poll(emptyList())
        assertEquals(0, manager.allNotifications.size)
    }

    @Test
    fun `a delayed tap preserves newer and grouped updates while a single exact alert is consumed`() = runBlocking {
        val original = entry(1)
        val newer = entry(2)
        poll(emptyList())
        poll(listOf(original))
        val first = action()
        poll(listOf(original, newer))
        notifier.playTapped(account, first, owned = true)
        val group = action()
        assertEquals(2, group.targets.size)
        notifier.playTapped(account, group, owned = true)
        assertEquals(group, action())
        notifier.removeNotices(owner, setOf(original.id))
        notifier.playTapped(account, first, owned = true)
        val remaining = action()
        assertEquals(listOf(newer.alertTarget()), remaining.targets)
        notifier.playTapped("an older session", remaining, owned = false)
        assertEquals(remaining, action())
        notifier.playTapped(account, remaining, owned = true)
        assertTrue(manager.allNotifications.isEmpty())
    }

    @Test
    fun `Play first preserves the first advertised book then uses its playable reading order`() = runBlocking {
        val rows = listOf(entry(42), entry(9, book = 8), entry(41), entry(40))
        poll(emptyList())
        poll(rows)
        val route = action()
        val live = currentAlertTargets(route, loadPage = { before ->
            if (before == null) ChapterNotificationsResponse(notifications = rows.take(2), unread = 4, nextBeforeId = 9)
            else ChapterNotificationsResponse(notifications = rows.drop(2), unread = 4)
        }, stillAllowed = { true })
        assertEquals(rows.map { it.alertTarget() }, live)
        var playing = 0
        val played = playNotificationChapter(
            route, owner, load = { fictionId ->
                assertEquals(7, fictionId)
                ChaptersResponse(
                    fiction = FictionSummary(id = fictionId),
                    chapters = (140..142).map { id ->
                        ChapterSummary(id = id, audio = if (id > 140) AudioInfo(url = "/audio/$id.mp3") else null)
                    },
                )
            },
            stillAllowed = { true },
            playQueue = { _, id -> playing = id; true },
        )
        assertTrue(played)
        assertEquals(141, playing)
    }

    @Test
    fun `a stale notice never authorizes retained audio and missing pages are inconclusive`() = runBlocking {
        val old = entry(10)
        val route = NotificationRoute.Play(7, 110, listOf(old.alertTarget()))
        suspend fun check(vararg rows: ChapterNotificationEntry) = currentAlertTargets(
            route,
            { ChapterNotificationsResponse(notifications = rows.toList(), unread = rows.size) },
            { true },
        )
        assertTrue(check().orEmpty().isEmpty())
        assertTrue(check(old.copy(id = 11)).orEmpty().isEmpty())
        assertTrue(check(old.copy(playable = false)).orEmpty().isEmpty())
        assertEquals(listOf(old.alertTarget()), check(old))
        assertNull(currentAlertTargets(route, {
            ChapterNotificationsResponse(notifications = listOf(entry(3)), unread = 2)
        }) { true })
        assertNull(currentAlertTargets(route, { error("must not fetch") }) { false })
    }

    @Test
    fun `lookup failure retains only the failed book and retries without another alert`() = runBlocking {
        val rows = listOf(entry(8, 8), entry(7), entry(6, 6))
        poll(emptyList())
        poll(rows)
        val requested = mutableListOf<Int>()
        val downloaded = mutableListOf<Int>()
        suspend fun run() = processPendingDownloads(
            rows, owner, NewChapterSeenStore(context), stillOwns = { true },
            load = { id ->
                requested += id
                if (requested.size == 1) throw java.io.IOException("offline")
                listOf(ChapterSummary(id = 100 + id, audio = AudioInfo(url = "/$id.mp3")))
            },
            enqueue = { _, ids -> downloaded.addAll(ids) },
        )
        run()
        assertEquals(listOf(8, 7, 6), requested)
        assertEquals(listOf(107, 106), downloaded)
        assertEquals(setOf(rows.first().alertTarget()), store.record(account)!!.pending)
        notifier.clear()
        assertTrue(poll(rows).isEmpty())
        run()
        run()
        assertEquals(listOf(8, 7, 6, 8), requested)
        assertEquals(listOf(107, 106, 108), downloaded)
        assertTrue(store.record(account)!!.pending.isEmpty())
        assertEquals(0, manager.allNotifications.size)
    }

    @Test
    fun `a newer poll can cancel some targets during the same book lookup`() = runBlocking {
        val rows = listOf(entry(5), entry(4))
        poll(emptyList())
        poll(rows)
        val downloaded = mutableListOf<Int>()
        processPendingDownloads(
            rows, owner, store, stillOwns = { true },
            load = {
                poll(rows.takeLast(1))
                listOf(104, 105).map { ChapterSummary(id = it, audio = AudioInfo(url = "/$it.mp3")) }
            },
            enqueue = { _, ids -> downloaded.addAll(ids) },
        )
        assertEquals(listOf(104), downloaded)
        assertTrue(store.record(account)!!.pending.isEmpty())
    }

    @Test
    fun `cancellation account switches and disabling downloads never transfer pending work`() = runBlocking {
        val rows = listOf(entry(4))
        poll(emptyList())
        poll(rows)
        val caught = runCatching {
            processPendingDownloads(rows, owner, store, stillOwns = { true },
                load = { throw CancellationException() }, enqueue = { _, _ -> error("must not enqueue") })
        }.exceptionOrNull()
        assertTrue(caught is CancellationException)
        var valid = true
        processPendingDownloads(rows, owner, store, stillOwns = { valid },
            load = {
                valid = false
                listOf(ChapterSummary(id = 104, audio = AudioInfo(url = "/104.mp3")))
            },
            enqueue = { _, _ -> error("must not enqueue") },
        )
        assertFalse(store.record(account)!!.pending.isEmpty())
        val other = owner.copy(username = "second", token = "other")
        processPendingDownloads(rows, other, store, stillOwns = { true },
            load = { error("wrong account") }, enqueue = { _, _ -> error("must not enqueue") })
        poll(rows, enabled = false)
        assertTrue(store.record(account)!!.pending.isEmpty())
        assertTrue(poll(rows, enabled = true).isEmpty())
        assertTrue(store.record(account)!!.pending.isEmpty())
    }
}
