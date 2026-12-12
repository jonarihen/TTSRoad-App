package dk.perspektiva.ttsroad.data

/*
 * What "Re-narrate every chapter" costs, in words (#564).
 *
 * The cost changed with server 1.6.0 and the app went on describing the old one. Before it, the
 * action reset every chapter at once: the whole book left the player and came back a chapter at a
 * time as each was converted again, which for a long serial is days of having nothing to listen
 * to. Since it, a chapter that already has audio is only *marked*; it keeps playing until the
 * server's scheduler reaches it, and is out of the player only for the minutes it is actually being
 * converted. The work is the same. What the listener loses while it happens is not.
 *
 * Kept as plain functions of the numbers so the three places that say it — the row in MORE, the
 * confirmation, and the line reporting what was done — are tested as sentences rather than read off
 * a screen.
 */

private val LeadingVersion = Regex("""^\s*v?(\d+)\.(\d+)""")

/**
 * True when the server says it is version [major].[minor] or later.
 *
 * False for a server that does not say, or says something this cannot read: every caller is choosing
 * between describing the newer behaviour and the older one, and promising the newer one to a server
 * that may not have it is the more expensive mistake.
 */
fun ServerCapabilities.serverAtLeast(major: Int, minor: Int): Boolean {
    val match = LeadingVersion.find(serverVersion.orEmpty()) ?: return false
    val serverMajor = match.groupValues[1].toIntOrNull() ?: return false
    val serverMinor = match.groupValues[2].toIntOrNull() ?: return false
    return serverMajor > major || (serverMajor == major && serverMinor >= minor)
}

/** Whether this server keeps finished chapters playable while they wait to be narrated again. */
val ServerCapabilities.defersRenarration: Boolean get() = serverAtLeast(1, 6)

private fun chapters(count: Int): String = if (count == 1) "1 chapter" else "$count chapters"

/** The line under "Re-narrate every chapter" in the book's MORE sheet. */
fun renarrateSubtitle(totalChapters: Int, deferred: Boolean): String = if (deferred) {
    "${chapters(totalChapters)}, narrated again in the background. Each stays playable until its " +
        "turn. This is the expensive one."
} else {
    "${chapters(totalChapters)}, converted again from scratch. This is the expensive one."
}

/** The body of the confirmation, which is the last thing read before the work is spent. */
fun renarrateWarning(totalChapters: Int, deferred: Boolean): String {
    val cost = "That is $totalChapters conversions of server time and outbound requests"
    val downloads = "every chapter already downloaded on a phone becomes an out-of-date copy"
    val untouched = "Saved positions and bookmarks are not touched."
    return if (deferred) {
        "All ${chapters(totalChapters)} are narrated again with the book's current voice and text " +
            "rules. The server does it in the background, behind new chapters and new books, and " +
            "each chapter keeps playing until its turn — so a long book can take days to finish. " +
            "$cost, and $downloads as it is redone. $untouched"
    } else {
        "All ${chapters(totalChapters)} are converted again from scratch, and none of them can be " +
            "played until it has been. $cost, and $downloads. $untouched"
    }
}

/**
 * What `reconvert-all` answered with.
 *
 * `reset_count` is every chapter the request touched; `deferred_count` is how many of those kept
 * their audio. The difference is chapters that had nothing to keep — failed or still waiting — and
 * those are simply queued, as before. A server older than 1.6.0 sends no `deferred_count` at all,
 * and then the old sentence is the true one.
 */
fun renarrateConfirmation(response: MaintenanceResponse): String {
    val total = response.resetCount ?: 0
    val deferred = response.deferredCount?.coerceIn(0, total)
    return when {
        total == 0 -> "There was nothing to narrate again."
        deferred == null || deferred == 0 -> "Requeued ${chapters(total)}."
        deferred == total ->
            "${chapters(total)} will be narrated again in the background. " +
                (if (total == 1) "It stays" else "They stay") + " playable until then."
        else ->
            "${chapters(deferred)} will be narrated again in the background and " +
                (if (deferred == 1) "stays" else "stay") + " playable until then. " +
                "${chapters(total - deferred)} without audio " +
                (if (total - deferred == 1) "was" else "were") + " queued now."
    }
}
