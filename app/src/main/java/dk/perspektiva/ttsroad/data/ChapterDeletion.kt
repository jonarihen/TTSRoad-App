package dk.perspektiva.ttsroad.data

/*
 * What deleting one chapter does, in words (#573).
 *
 * The confirmation used to end with "the next poll may fetch it again from the source", which was
 * only ever true of a book the server fetches. An EPUB is never fetched again, and since server
 * 1.11.0 deleting a Publisher book's chapter also deletes the writer's text for that number — so
 * nothing brings it back, and the writer is free to publish the number again, which arrives as a
 * new chapter. The confirmation is the last thing read before an action with no undo, so it should
 * describe the book in front of it.
 */

/** The body of the "Delete this chapter?" confirmation for a chapter of a book from [sourceType]. */
fun chapterDeleteWarning(chapterTitle: String, sourceType: String?): String {
    val deleted = "\"$chapterTitle\" and its audio are deleted from the server, for everyone. " +
        "It cannot be undone."
    return when (sourceType) {
        SourceType.Publisher ->
            "$deleted The writer's text for this chapter number is deleted with it, so the writer " +
                "can publish the number again. That would arrive as a new chapter."
        SourceType.Epub ->
            "$deleted Nothing fetches it again: an EPUB's chapters only arrive when a file is uploaded."
        else ->
            "$deleted The next poll may fetch it again from the source unless the chapter filter " +
                "excludes it."
    }
}
