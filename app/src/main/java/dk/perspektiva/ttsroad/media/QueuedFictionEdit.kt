package dk.perspektiva.ttsroad.media

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dk.perspektiva.ttsroad.core.ServerUrls
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.StoppedPlayback
import dk.perspektiva.ttsroad.data.stoppedPlayback

/**
 * A book's cover, title and author as the server now has them, on their way into the queue.
 *
 * The queue is built once, when playback starts, and every item in it carries its fiction's cover
 * address, title and author as they were at that moment. Everything that draws "now playing" reads
 * them from the item: the mini player, the player screen, the notification, the lockscreen, the
 * car and the widget. So a cover changed while the book was playing reached the book's own screen
 * — a new `cover_image_url` is a new cache key — and none of those, until playback was started
 * again (#568).
 *
 * [coverImageUrl] is the server's value, untouched. The service resolves it against the session
 * that owns the queue, exactly as the items were resolved when they were built, so artwork still
 * never moves to a host it did not come from.
 */
internal data class QueuedFictionEdit(
    val fictionId: Int,
    val title: String,
    val author: String?,
    val coverImageUrl: String?,
) {
    /**
     * The cover as an address this app may load, for a queue built against [serverUrl].
     *
     * The same resolution [TtsRoadMediaItems] gave the items when it built them: a `/cover/...`
     * path lands on the server the listener signed in to, and a cover that lives on another host
     * — Royal Road's CDN — stays there.
     */
    fun artworkFor(serverUrl: String?): Uri? =
        ServerUrls.resolveCoverOrNull(coverImageUrl, serverUrl)?.toUri()

    fun toBundle(): Bundle = Bundle().apply {
        putInt(FictionIdKey, fictionId)
        putString(TitleKey, title)
        putString(AuthorKey, author)
        putString(CoverKey, coverImageUrl)
    }

    companion object {
        private const val FictionIdKey = "fiction_id"
        private const val TitleKey = "title"
        private const val AuthorKey = "author"
        private const val CoverKey = "cover_image_url"

        fun of(fiction: FictionSummary): QueuedFictionEdit =
            QueuedFictionEdit(fiction.id, fiction.title, fiction.author, fiction.coverImageUrl)

        /** Null for a bundle that names no fiction or no title: there is nothing safe to write. */
        fun from(args: Bundle): QueuedFictionEdit? {
            val fictionId = args.getInt(FictionIdKey, 0).takeIf { it > 0 } ?: return null
            val title = args.getString(TitleKey)?.takeIf { it.isNotBlank() } ?: return null
            return QueuedFictionEdit(
                fictionId = fictionId,
                title = title,
                author = args.getString(AuthorKey)?.takeIf { it.isNotBlank() },
                coverImageUrl = args.getString(CoverKey)?.takeIf { it.isNotBlank() },
            )
        }
    }
}

/** Check the live queue, including its owner, after confirmation has come back from the server. */
internal fun clearDeletedFiction(player: Player, fictionId: Int, owns: (MediaItem) -> Boolean) {
    fun removed(item: MediaItem): Boolean {
        val id = item.mediaMetadata.extras?.getInt("fiction_id")
        return stoppedPlayback(id, fictionId, removed = true) == StoppedPlayback.Clear && owns(item)
    }
    if (player.currentMediaItem?.let(::removed) == true) {
        player.pause()
        player.clearMediaItems()
        return
    }
    // A mixed Up Next queue may still contain this book. Drop contiguous runs backwards so
    // earlier indices stay valid and an unrelated current item keeps its window and position.
    var end = player.mediaItemCount
    while (end > 0) {
        var start = end
        while (start > 0 && removed(player.getMediaItemAt(start - 1))) start--
        if (start < end) player.removeMediaItems(start, end)
        end = start - 1
    }
}

/**
 * Write [edit] into every item of its fiction in [player]'s queue, and answer how many changed.
 *
 * Each of those is replaced by a copy that differs only in its metadata. The media id, the URI,
 * the request metadata and the extras — which carry the chapter, the resume position and the
 * account the item was queued for — go across untouched, and because the URI is the same Media3
 * keeps the media source it already has: the chapter that is playing carries on, with no seek, no
 * rebuffer and no item transition, and the queue keeps its order.
 *
 * [artwork] is the cover already resolved for the session that owns the queue; null means the
 * book has no cover now, and the items lose theirs rather than keep one that no longer exists.
 * [owns] is asked of each item, so a queue left by another account or another server — whose
 * fiction ids mean something else — is not painted with this one's cover.
 *
 * An item that already says all of this is left alone, so a repeat costs nothing and tells no
 * listener that anything happened.
 */
@OptIn(UnstableApi::class)
internal fun adoptFictionEdit(
    player: Player,
    edit: QueuedFictionEdit,
    artwork: Uri?,
    owns: (MediaItem) -> Boolean = { true },
): Int {
    var changed = 0
    for (index in 0 until player.mediaItemCount) {
        val item = player.getMediaItemAt(index)
        val metadata = item.mediaMetadata
        if (metadata.extras?.getInt("fiction_id", 0) != edit.fictionId || !owns(item)) continue
        val edited = metadata.editedTo(edit, artwork)
        if (edited == metadata) continue
        player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(edited).build())
        changed++
    }
    return changed
}

@OptIn(UnstableApi::class)
private fun MediaMetadata.editedTo(edit: QueuedFictionEdit, artwork: Uri?): MediaMetadata {
    val builder = buildUpon()
        .setAlbumTitle(edit.title)
        .setArtist(edit.author)
        .setArtworkUri(artwork)
    // An Up Next row is subtitled with its book, because that list crosses books; a row inside a
    // book's own queue is subtitled with its length. Only the first is the title, so only a
    // subtitle that *was* the title follows it.
    if (subtitle != null && subtitle.toString() == albumTitle?.toString()) builder.setSubtitle(edit.title)
    return builder.build()
}
