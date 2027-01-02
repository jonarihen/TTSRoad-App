package dk.perspektiva.ttsroad.data

import android.content.Context
import androidx.core.util.AtomicFile
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dk.perspektiva.ttsroad.core.readUtf8OrNull
import dk.perspektiva.ttsroad.core.writeUtf8
import java.io.File

/**
 * One fiction's chapter list as it stood when it was saved (#486). In `data` for R8 (Moshi-reflected).
 */
data class StoredChapters(
    val accountKey: String = "",
    val savedAt: Long = 0L,
    // No default: a file without it must fail to parse rather than read back as an empty list.
    val response: ChaptersResponse,
)

/** Last server-confirmed exceptions to the normal On this phone shelf for this account. */
internal data class SavedBookEndings(val accountKey: String, val endings: Map<Int, BookEnding>)

/**
 * Chapter lists on disk, one file per fiction, beside [LibrarySnapshotStore]'s library (#486).
 *
 * Chapter lists were memory-only, so after the process died a fiction could not be opened without
 * a network even with chapters downloaded, and its Android Auto folder came back empty. The app
 * stores the full list and the media service the playable-only one it asks for; they are separate
 * files because the second is a subset and must not hide chapters from the first. Read only for the
 * account that wrote them; [clear] on sign-out.
 */
class ChapterListStore internal constructor(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, DirName))

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(StoredChapters::class.java)
    private val endingsAdapter = moshi.adapter(SavedBookEndings::class.java)
    private val endingsFile = AtomicFile(File(dir, "stopped.json"))

    private fun file(fictionId: Int, playableOnly: Boolean) =
        AtomicFile(File(dir, if (playableOnly) "$fictionId-playable.json" else "$fictionId.json"))

    fun read(
        accountKey: String?,
        fictionId: Int,
        playableOnly: Boolean,
        formerKeys: Collection<String> = emptyList(),
    ): StoredChapters? {
        if (accountKey.isNullOrEmpty()) return null
        val json = synchronized(lock) { file(fictionId, playableOnly).readUtf8OrNull() } ?: return null
        val stored = runCatching { adapter.fromJson(json) }.getOrNull() ?: return null
        return stored.takeIf { it.accountKey == accountKey || it.accountKey in formerKeys }
    }

    /** A background download or car browse can extend an older full list. Retain the non-audio
     * chapters too, so a phone never mistakes the playable subset for the whole book. */
    internal fun readForPhone(
        accountKey: String?,
        fictionId: Int,
        formerKeys: Collection<String> = emptyList(),
    ): StoredChapters? {
        val full = read(accountKey, fictionId, false, formerKeys)
        val playable = read(accountKey, fictionId, true, formerKeys) ?: return full
        if (full == null) return playable
        if (full.savedAt >= playable.savedAt) return full
        val latest = playable.response
        val rows = mergeChapterDelta(full.response.chapters, latest.copy(delta = true))
        return full.copy(response = full.response.copy(fiction = latest.fiction, chapters = rows, total = rows.size))
    }

    internal fun readEndings(accountKey: String?, formerKeys: Collection<String>): Map<Int, BookEnding> {
        if (accountKey.isNullOrEmpty()) return emptyMap()
        val json = synchronized(lock) { endingsFile.readUtf8OrNull() } ?: return emptyMap()
        val saved = runCatching { endingsAdapter.fromJson(json) }.getOrNull()
        return saved?.takeIf { it.accountKey == accountKey || it.accountKey in formerKeys }?.endings.orEmpty()
    }

    internal fun updateEndings(
        accountKey: String,
        formerKeys: Collection<String>,
        change: (Map<Int, BookEnding>) -> Map<Int, BookEnding>,
    ) = synchronized(lock) {
        runCatching {
            val endings = change(readEndings(accountKey, formerKeys))
            dir.mkdirs()
            endingsFile.writeUtf8(endingsAdapter.toJson(SavedBookEndings(accountKey, endings)))
        }
        Unit
    }

    fun write(
        accountKey: String?,
        fictionId: Int,
        playableOnly: Boolean,
        response: ChaptersResponse,
        savedAt: Long = System.currentTimeMillis(),
    ) {
        if (accountKey.isNullOrEmpty()) return
        val json = runCatching { adapter.toJson(StoredChapters(accountKey, savedAt, response)) }.getOrNull() ?: return
        synchronized(lock) {
            runCatching {
                dir.mkdirs()
                file(fictionId, playableOnly).writeUtf8(json)
            }
        }
    }

    /**
     * Patch phone and car copies without changing the age of the last successful pull.
     * Return the rows before the update so the shelf can apply the change exactly once.
     */
    internal fun updatePlayback(
        accountKey: String,
        formerKeys: Collection<String>,
        fictionId: Int,
        update: (List<ChapterSummary>) -> List<ChapterSummary>,
    ): List<ChapterSummary> = synchronized(lock) {
        var before: List<ChapterSummary>? = null
        for (playableOnly in listOf(false, true)) {
            val stored = read(accountKey, fictionId, playableOnly, formerKeys) ?: continue
            val updated = update(stored.response.chapters)
            if (updated != stored.response.chapters) {
                write(accountKey, fictionId, playableOnly, stored.response.copy(chapters = updated), stored.savedAt)
            }
            if (before == null) before = stored.response.chapters
        }
        before.orEmpty()
    }

    fun clear() {
        synchronized(lock) { runCatching { dir.deleteRecursively() } }
    }

    companion object {
        const val DirName = "chapter_lists"
        private val lock = Any()
    }
}
