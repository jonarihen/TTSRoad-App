package dk.perspektiva.ttsroad.data

/** Both complete shelves and merged deltas carry the listener's entire set of follows. */
internal fun LibraryResponse.followedBooks(): Set<Int> =
    if (followingIds.isNotEmpty() || scope == LibraryScopeAll) followingIds.toSet()
    else fictions.filter { it.following }.mapTo(mutableSetOf()) { it.id }

internal fun LibraryResponse.olderShelfThan(other: LibraryResponse): Boolean {
    val mine = parseServerInstant(serverTime) ?: return false
    val theirs = parseServerInstant(other.serverTime) ?: return false
    return mine < theirs
}

/** A fresh catalogue knows which books can still be on Home, including a web pickup or stop. */
internal fun LibraryResponse.withCatalogueMembership(catalogue: LibraryResponse): LibraryResponse {
    val ids = catalogue.followedBooks() - catalogue.browseEndings.orEmpty().keys
    val updates = catalogue.fictions.associateBy { it.id }
    val existing = fictions.filter { it.id in ids }.map { book ->
        val progress = updates[book.id]?.progress
        if (progress != null) book.copy(progress = progress) else book
    }
    val held = existing.mapTo(mutableSetOf()) { it.id }
    return copy(
        followingIds = ids.toList(),
        fictions = existing + catalogue.fictions.filter { it.id in ids && it.id !in held },
        continueListening = continueListening.filter { it.resolvedFictionId in ids },
        recentChapters = recentChapters.filter { it.resolvedFictionId in ids },
    )
}

/**
 * Home is authoritative about a pickup. A book leaving Home might have been unfollowed or
 * stopped, so hold those rows out of All until their fresh endings are known.
 */
internal fun LibraryResponse.withHomeMembership(home: LibraryResponse, pending: Set<Int>): LibraryResponse {
    val ids = home.followedBooks()
    val updates = home.fictions.associateBy { it.id }
    val held = fictions.mapTo(mutableSetOf()) { it.id }
    return copy(
        followingIds = ids.toList(),
        fictions = fictions.mapNotNull { book ->
            when {
                book.id in pending -> null
                book.id in ids -> book.copy(following = true, progress = updates[book.id]?.progress ?: book.progress)
                else -> book.copy(following = false)
            }
        } + home.fictions.filter { it.id in ids && it.id !in held },
        browseEndings = browseEndings?.minus(ids),
    )
}
