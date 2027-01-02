package dk.perspektiva.ttsroad

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dk.perspektiva.ttsroad.data.ChapterNotificationEntry
import dk.perspektiva.ttsroad.data.ChapterNotificationChapter
import dk.perspektiva.ttsroad.data.ChapterNotificationFiction
import dk.perspektiva.ttsroad.data.ChapterNotificationState
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.notificationBody
import dk.perspektiva.ttsroad.data.presentation
import dk.perspektiva.ttsroad.data.readyNotificationText
import dk.perspektiva.ttsroad.data.readySerialLines
import dk.perspektiva.ttsroad.player.historyAccountKey
import dk.perspektiva.ttsroad.player.historyAccountKeys
import java.security.MessageDigest

/**
 * Whether a Play action stamped with [key] was posted for [session]'s account. Keyed on the account,
 * not the token, so a password change does not dead-end a Play already in the shade (#455); the
 * token key is what actions posted before that carried.
 */
internal fun notificationActionOwnedBy(key: String?, session: SessionState): Boolean =
    key != null && session.isLoggedIn &&
        (key in historyAccountKeys(session) || key == notificationSessionKey(session))

internal fun notificationSessionKey(session: SessionState): String = MessageDigest.getInstance("SHA-256")
    .digest("${session.serverUrl}\u0000${session.token.orEmpty()}".toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it) }

/**
 * Posts "a chapter you were waiting for can be played now" into the shade (#175).
 *
 * **Its own channel**, deliberately. The media notification is the app's other one, and someone who
 * wants to silence "a chapter is ready" almost never wants to silence the transport controls too —
 * one channel for both would make that choice impossible.
 *
 * Posted **only** for the pulled → ready transition; the state before that lives in the in-app list
 * and the badge, which are surfaces somebody chooses to look at. Being told twice about one chapter
 * is how a channel gets turned off, and on a phone the second notification also buries whatever
 * else was in the shade.
 *
 * Nothing here talks to FCM. Everything it posts is a rendering of state the app already polled, so
 * it works on a deployment with no push credential at all — which is every deployment today. When
 * push arrives it should hand its payload to [notifyReady] rather than build a second path.
 */
class NewChapterNotifier(private val context: Context) {

    /**
     * Creates the channel if it does not exist.
     *
     * Idempotent, and safe to call before anything is ever posted: a channel that exists shows up
     * in the system settings, so somebody can turn this off *before* the first one arrives rather
     * than only in response to being interrupted.
     */
    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = ContextCompat.getSystemService(context, NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            ChannelId,
            context.getString(R.string.new_chapter_channel_name),
            // Default, not high: a chapter finishing converting is worth the shade and a sound, and
            // is never worth a heads-up card over whatever someone is doing.
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.new_chapter_channel_description)
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Posts one notification for [fresh], or nothing when it is empty.
     */
    fun notifyReady(title: String, body: String, single: ChapterNotificationEntry?,
        session: SessionState? = null,
        serialLines: List<String> = emptyList(),
        entries: List<ChapterNotificationEntry> = listOfNotNull(single),
        silent: Boolean = false,
    ) {
        // Checked rather than assumed: POST_NOTIFICATIONS is denied by default on Android 13+, and
        // the per-app toggle can be turned off at any time afterwards.
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureChannel()

        val notification = NotificationCompat.Builder(context, ChannelId)
            .setSmallIcon(R.drawable.ic_stat_new_chapter)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(
                if (serialLines.isEmpty()) {
                    NotificationCompat.BigTextStyle().bigText(body)
                } else {
                    NotificationCompat.InboxStyle().also { style -> serialLines.forEach(style::addLine) }
                },
            )
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setSilent(silent)
            .addExtras(Bundle().apply {
                putString(ExtraSessionKey, session?.let(::historyAccountKey))
                putIntArray(ExtraTargets, entries.map { it.alertTarget() }.packed())
                // A later partial poll may not include a book already in the shade. Keep
                // enough text to redraw it silently without another network request.
                putStringArrayList(BookLabels, ArrayList(entries.take(LabelLimit).map { it.fiction.title.take(100) }))
                putStringArrayList(ChapterLabels, ArrayList(entries.take(LabelLimit).map { it.notificationBody().take(100) }))
            })
            .setContentIntent(openIntent())
            .apply {
                if (single?.playable == true && single.fiction.id > 0 && single.chapter.id > 0) {
                    addAction(
                        0,
                        if (serialLines.isEmpty()) "Play" else "Play first",
                        openIntent(single, session, entries.filter {
                            it.id > 0 && it.playable && it.fiction.id > 0 && it.chapter.id > 0
                        }.map { it.alertTarget() }),
                    )
                }
            }
            .build()

        runCatching {
            // The tag keeps this to one live notification: a serial converting a backlog posts an
            // updated line rather than a stack of them.
            NotificationManagerCompat.from(context).notify(Tag, NotificationId, notification)
        }
    }

    /** Read Android's live alert, so a listener who swiped it away does not get it back. */
    private fun activeExtras(): Bundle? {
        val manager = ContextCompat.getSystemService(context, NotificationManager::class.java) ?: return null
        val alerts = runCatching { manager.activeNotifications }.getOrNull() ?: return null
        return alerts.firstOrNull { it.tag == Tag && it.id == NotificationId }?.notification?.extras
    }

    /**
     * Tapping a single alert consumes it. A grouped action names several candidate chapters, so
     * only its eventual playback result can say which one to remove. A late tap must never cancel
     * a newer alert that has taken the same notification slot.
     */
    internal fun playTapped(key: String?, route: NotificationRoute.Play, owned: Boolean) = synchronized(AlertLock) {
        val extras = activeExtras() ?: return@synchronized
        if (key == null || key != extras.getString(ExtraSessionKey)) return@synchronized
        if (!owned) return@synchronized clear()
        val single = unpackAlertTargets(extras.getIntArray(ExtraTargets)).singleOrNull() ?: return@synchronized
        if (single.fictionId == route.fictionId && single.chapterId == route.chapterId &&
            (route.targets.isEmpty() || route.targets.singleOrNull() == single)
        ) clear()
    }

    private fun active(session: SessionState): List<ChapterNotificationEntry> {
        val extras = activeExtras() ?: return emptyList()
        if (!notificationActionOwnedBy(extras.getString(ExtraSessionKey), session)) return emptyList()
        val books = extras.getStringArrayList(BookLabels)
        val titles = extras.getStringArrayList(ChapterLabels)
        return unpackAlertTargets(extras.getIntArray(ExtraTargets)).mapIndexed { index, target ->
            ChapterNotificationEntry(
                id = target.noticeId,
                state = "ready",
                playable = target.chapterId > 0,
                fiction = ChapterNotificationFiction(target.fictionId, books?.getOrNull(index) ?: "Book ${target.fictionId}"),
                chapter = ChapterNotificationChapter(target.chapterId, titles?.getOrNull(index) ?: "Chapter ready"),
            )
        }
    }

    private fun show(session: SessionState, entries: List<ChapterNotificationEntry>, silent: Boolean) {
        val (title, body) = readyNotificationText(entries) ?: return clear()
        val target = entries.firstOrNull { it.playable && it.chapter.id > 0 && it.fiction.id > 0 }
        val lines = if (entries.size > 1) readySerialLines(entries).take(10) else emptyList()
        notifyReady(title, body, target, session, lines, entries, silent)
    }

    internal fun reconcile(
        session: SessionState,
        observed: List<ChapterNotificationEntry>,
        fresh: List<ChapterNotificationEntry>,
        complete: Boolean,
    ) = synchronized(AlertLock) {
        val previous = active(session)
        val byId = observed.associateBy { it.id }
        val remaining = previous.mapNotNull { old ->
            val current = byId[old.id]
            if (current == null) old.takeUnless { complete }
            else current.takeIf { it.presentation == ChapterNotificationState.Ready }
        }
        val next = (fresh + remaining).distinctBy { it.id }
        if (fresh.isNotEmpty() || next.map { it.alertTarget() } != previous.map { it.alertTarget() }) {
            show(session, next, silent = fresh.isEmpty())
        } else if (complete && observed.none { it.presentation == ChapterNotificationState.Ready }) {
            // Also dismiss alerts posted by older versions without the ID list.
            clear()
        }
    }

    internal fun removeNotices(session: SessionState, ids: Set<Int>, fictionId: Int? = null) = synchronized(AlertLock) {
        if (ids.isEmpty() && fictionId == null) return@synchronized
        val previous = active(session)
        val remaining = previous.filterNot { it.id in ids || it.fiction.id == fictionId }
        if (remaining.size != previous.size) show(session, remaining, silent = true)
    }

    /** Clears the notice, for when the list it announced has been dealt with in the app. */
    fun clear() {
        runCatching { NotificationManagerCompat.from(context).cancel(Tag, NotificationId) }
    }

    private fun openIntent(
        single: ChapterNotificationEntry? = null,
        session: SessionState? = null,
        targets: List<ChapterAlertTarget> = emptyList(),
    ): PendingIntent {
        val destination = if (single == null) MainActivity::class.java else NotificationPlayActivity::class.java
        val owner = session?.let(::historyAccountKey)
        val intent = Intent(context, destination).apply {
            flags = if (single == null) Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP else 0
            putExtra(ExtraOpenNotifications, true)
            single?.let {
                action = ActionPlay
                putExtra(ExtraTargets, targets.packed())
                putExtra(ExtraFictionId, it.fiction.id)
                putExtra(ExtraChapterId, it.chapter.id)
                owner?.let { putExtra(ExtraSessionKey, it) }
            }
        }
        return PendingIntent.getActivity(
            context,
            // A tap on an older alert must never be redirected to a later batch.
            if (single == null) NotificationId else 31 * owner.hashCode() + listOf(single.alertTarget(), targets).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private val AlertLock = Any()
        private const val LabelLimit = 200
        private const val BookLabels = "ttsroad.notification.book_labels"
        private const val ChapterLabels = "ttsroad.notification.chapter_labels"
        internal const val ExtraTargets = "ttsroad.notification.targets"
        const val ChannelId: String = "ttsroad_new_chapters"
        const val Tag: String = "ttsroad-new-chapter"
        const val NotificationId: Int = 4175
        internal const val ActionPlay: String = "dk.perspektiva.ttsroad.PLAY_NEW_CHAPTER"
        internal const val ExtraSessionKey: String = "dk.perspektiva.ttsroad.NOTIFICATION_SESSION_KEY"

        /** Set on the launch intent so the activity knows to open the notices list. */
        const val ExtraOpenNotifications: String = "dk.perspektiva.ttsroad.OPEN_NOTIFICATIONS"
        const val ExtraFictionId: String = "dk.perspektiva.ttsroad.NOTIFICATION_FICTION_ID"
        const val ExtraChapterId: String = "dk.perspektiva.ttsroad.NOTIFICATION_CHAPTER_ID"
    }
}
