package dk.perspektiva.ttsroad.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.notificationSessionKey

/**
 * The active listener owns the saved screens and their drafts. Keep this key in memory only.
 * A password change rotates the token. Older servers without an instance ID are distinguished
 * by address, even when the same username and numeric ID exist on two of them.
 */
internal val SessionState.navigationAccount
    get() = Triple(username, userId, serverInstanceId ?: serverUrl)

/**
 * Wait for the stored login before consuming saved state. A credential change while away
 * must never deliver a pending file or photo to another account. Only a digest is saved.
 */
@Composable
internal fun rememberNavigationStack(session: SessionState?): MutableState<List<AppScreen>> {
    if (session?.isLoggedIn != true) return remember { mutableStateOf(rootBackStack) }
    val owner = remember(session.serverUrl, session.token) { notificationSessionKey(session) }
    return rememberSaveable(session.navigationAccount, stateSaver = backStackSaver(owner)) { mutableStateOf(rootBackStack) }
}

internal fun backStackSaver(owner: String) = Saver<List<AppScreen>, ArrayList<String>>(
    save = { stack ->
        arrayListOf(owner).apply {
            for (screen in stack) {
                add(if (screen is AppScreen.Reader) "${screen.saveKey}:${screen.title.take(256)}" else screen.saveKey)
            }
        }
    },
    restore = { saved ->
        if (saved.firstOrNull() != owner) rootBackStack
        else saved.drop(1).mapNotNull(::restoreScreen).ifEmpty { rootBackStack }
    },
)

/** A restored fiction is an ID only. The scaffold waits for its row before opening the editor. */
private fun restoreScreen(key: String): AppScreen? {
    val argument = key.substringAfter(':', "")
    val id = argument.substringBefore(':').toIntOrNull()?.takeIf { it > 0 }
    return when (key.substringBefore(':')) {
        "Library" -> AppScreen.Library
        "Fictions" -> AppScreen.Fictions
        "Listening" -> AppScreen.Listening
        "Fiction" -> id?.let { AppScreen.Fiction(FictionSummary(id = it, title = "Loading…"), reload = true) }
        "FictionEdit" -> id?.let { AppScreen.FictionEdit(FictionSummary(id = it, title = "Loading…"), reload = true) }
        "Reader" -> id?.let { AppScreen.Reader(it, argument.substringAfter(':', "Reader")) }
        "SearchReader" -> id?.let {
            val passage = argument.substringAfter(':', "")
            val offset = passage.substringBefore(':').toIntOrNull()?.takeIf { value -> value >= 0 }
            AppScreen.Reader(it, passage.substringAfter(':', "Reader"), searchOffset = offset)
        }
        "SavedReader" -> id?.let { chapterId ->
            val saved = argument.substringAfter(':', "")
            saved.substringBefore(':').toLongOrNull()?.takeIf { it >= 0L }?.let {
                AppScreen.Reader(chapterId, saved.substringAfter(':', "Reader"), savedPositionMs = it)
            }
        }
        "Player" -> AppScreen.Player
        "Settings" -> if (argument.isEmpty()) AppScreen.Settings else {
            SettingsCategory.entries.find { it.name == argument }?.let { AppScreen.SettingsDetail(it) }
        }
        "Devices" -> AppScreen.Devices
        "Bookmarks" -> AppScreen.Bookmarks
        "PronunciationReports" -> AppScreen.PronunciationReports
        "Queue" -> AppScreen.Queue
        "Stats" -> AppScreen.Stats
        "Wrapped" -> AppScreen.Wrapped
        "Logs" -> AppScreen.Logs
        "NewChapters" -> AppScreen.NewChapters
        "NewChapterBook" -> argument.takeIf { it.isNotBlank() }?.let { AppScreen.NewChapterBook(it) }
        else -> null
    }
}
