package dk.perspektiva.ttsroad.download

import android.net.Uri
import androidx.core.net.toUri

/**
 * A re-narration can replace the bytes at the same URL (#575). Carry the MP3 hash on both
 * playback URIs so it survives a controller round trip. A fragment stays off the wire and
 * [DownloadCacheKeys.forUrl] discards it, keeping pinned downloads on their original keys.
 */
internal object StreamingCacheKeys {
    private const val Prefix = "ttsroad-sha256="
    private val Digest = Regex("[0-9a-fA-F]{64}")

    fun playbackUri(url: String, audioHash: String?, chapterHash: String?): Uri {
        val uri = url.toUri()
        val hash = audioHash?.takeIf(Digest::matches) ?: chapterHash?.takeIf(Digest::matches)
            ?: return uri
        return uri.buildUpon().encodedFragment(Prefix + hash.lowercase()).build()
    }

    fun version(uri: Uri): String? {
        val fragment = uri.encodedFragment ?: return null
        return fragment.takeIf { it.startsWith(Prefix) && Digest.matches(it.substring(Prefix.length)) }
    }

    /** Keep the server scope and query from the download key. Only the stream gets a version. */
    fun forUri(baseKey: String, uri: Uri): String =
        version(uri)?.let { "$baseKey#$it" } ?: baseKey
}
