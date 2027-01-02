package dk.perspektiva.ttsroad

import android.content.Intent
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.nav.AppScreen
import dk.perspektiva.ttsroad.nav.saveKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onEach

/**
 * Text handed to the app through Android's Share menu (#347).
 *
 * Browsers share a page as its URL, often with the page title in front ("Mother of Learning
 * https://www.royalroad.com/fiction/21220/…"), so the link is found inside the text rather than
 * expected to be all of it. Which sites the server can actually read is the server's call, as it is
 * for a pasted URL — this only decides whether there is a link to offer at all.
 */
sealed interface SharedFictionLink {
    data class Link(val url: String) : SharedFictionLink

    /** Something was shared, but it holds no web address. */
    data object NotALink : SharedFictionLink
}

private val WebLink = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

/** The first web link in [text], or [SharedFictionLink.NotALink]; null when nothing was shared. */
internal fun parseSharedFictionLink(text: String?): SharedFictionLink? {
    if (text.isNullOrBlank()) return null
    val match = WebLink.find(text) ?: return SharedFictionLink.NotALink
    // Sentence punctuation that rode along with a link pasted into prose is not part of it.
    return SharedFictionLink.Link(match.value.trimEnd('.', ',', ';', ':', ')', ']', '!', '?'))
}

/**
 * Read a share intent once. The text is removed from the intent afterwards, so recreating the
 * activity (rotation, theme change) does not open the add sheet a second time.
 */
internal fun consumeSharedFictionLink(intent: Intent?): SharedFictionLink? {
    if (intent?.action != Intent.ACTION_SEND) return null
    val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
    intent.removeExtra(Intent.EXTRA_TEXT)
    intent.action = null
    return parseSharedFictionLink(text)
}

/** What to do with a shared link, given who is signed in to what. */
internal enum class SharedLinkAction {
    /** Not signed in: keep it until sign-in, and say so. */
    WaitForSignIn,

    /** Capabilities not known yet: keep it and decide once discovery answers. */
    WaitForServer,

    /** Initial discovery failed, or the listener has started another task. */
    DeferUntilResumed,

    /** Open the add-fiction sheet with the link filled in. */
    OpenAddSheet,

    /** This account or server cannot add fictions; explain and drop the link. */
    CannotAdd,

    /** The share held no link; explain and drop it. */
    NotALink,
}

/** A direct switch to Browse would bypass the editor's busy and discard checks. Resume uses
 * the same guarded exit as Back, even when a link arrived with the server already online. */
internal fun AppScreen.shareWouldInterrupt(receivedAt: String): Boolean =
    this is AppScreen.FictionEdit || saveKey != receivedAt

internal fun sharedLinkAction(
    link: SharedFictionLink,
    signedIn: Boolean,
    capabilitiesResolved: Boolean,
    isAdmin: Boolean,
    canAddByUrl: Boolean,
    discoveryFinished: Boolean = false,
    interruptsTask: Boolean = false,
): SharedLinkAction = when {
    link is SharedFictionLink.NotALink -> SharedLinkAction.NotALink
    !signedIn -> SharedLinkAction.WaitForSignIn
    interruptsTask || (!capabilitiesResolved && discoveryFinished) -> SharedLinkAction.DeferUntilResumed
    !capabilitiesResolved -> SharedLinkAction.WaitForServer
    isAdmin && canAddByUrl -> SharedLinkAction.OpenAddSheet
    else -> SharedLinkAction.CannotAdd
}

internal const val SharedNotALinkMessage =
    "That share didn't include a web link. Share the book's page from your browser instead."
internal const val SharedSignInFirstMessage = "Sign in first - the shared book will open after that."
internal const val SharedCannotAddMessage =
    "Only an admin account on a server that can add books can add one from a link."

/**
 * The shared link waiting to be put into the add-fiction sheet.
 *
 * Process-wide because it crosses an activity that may be recreated, a sign-in that swaps the
 * whole UI tree, and a navigation to Browse before the sheet that takes it exists.
 */
internal object SharedFictionInbox {
    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending.asStateFlow()
    private val _deferred = MutableStateFlow<String?>(null)
    val deferred: StateFlow<String?> = _deferred.asStateFlow()

    private var signedInOwner: String? = null

    /**
     * Bind before the UI observes each login, including a direct switch between two signed-in
     * sessions. An unclaimed share can pass through the sign-in form once. After that, ending or
     * replacing the login drops both a pending link and a deferred one. Recollecting the same
     * session on rotation keeps both, without retaining its token here.
     */
    fun trackSessions(sessions: Flow<SessionState>): Flow<SessionState> = sessions.onEach { session ->
        val next = session.takeIf { it.isLoggedIn }?.let(::notificationSessionKey)
        if (signedInOwner != null && signedInOwner != next) clear()
        signedInOwner = next
    }

    /** Recovery after an offline share must not unexpectedly navigate away from another task. */
    fun defer(url: String) {
        if (_pending.compareAndSet(url, null)) _deferred.value = url
    }

    fun resume(url: String) {
        if (_deferred.compareAndSet(url, null)) offer(url)
    }

    fun dismiss(url: String) {
        _deferred.compareAndSet(url, null)
    }

    fun offer(url: String) {
        _pending.value = url
    }

    /** Take the waiting link, if any, so it opens exactly one sheet. */
    fun take(): String? {
        val url = _pending.value ?: return null
        return url.takeIf { _pending.compareAndSet(it, null) }
    }

    fun clear() {
        _pending.value = null
        _deferred.value = null
    }
}
