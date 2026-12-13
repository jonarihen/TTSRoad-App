package dk.perspektiva.ttsroad.data

/**
 * How much of a fiction's backlog to convert when it is first tracked.
 *
 * This exists because leaving it out was a real cost rather than a missing nicety. `POST
 * /api/mobile/fictions` takes `sync_limit` and `sync_direction`; the app once sent neither, and the
 * backend reads their absence as *every chapter* — `add_fiction` branches on `if body.sync_limit:`
 * and otherwise polls the whole thing — so a whole backlog was queued without anyone having chosen
 * it.
 *
 * The choice is now the web form's, word for word (#564). That form asks "Where should listening
 * start?" and offers three answers — the beginning, only what is recent, or a stated number from
 * either end — and it opens on the beginning. This app used to open on "the newest 25", which was
 * the web's default until the server's #396 and then was nobody's: the same book added from the
 * phone and from the browser started in different places.
 *
 * Kept out of the composable so the arithmetic — what a blank field means, what happens at the
 * server's ceiling — can be tested without a screen.
 */

/** Which end of the chapter list [InitialSync.limit] counts from. */
enum class SyncDirection(
    /** What the API expects. Never derived from [label], which is display text and will move. */
    val wire: String,
    val label: String,
) {
    /** The newest chapters — catching up on a serial you already read to the front of. */
    Last("last", "LAST"),

    /** The oldest chapters — starting a book from the beginning, a stretch at a time. */
    First("first", "FIRST"),
    ;

    companion object {
        val Default: SyncDirection = Last
    }
}

/** The three answers the web form gives to "Where should listening start?", in its order. */
enum class SyncMode {
    /** Chapter one onwards: the full ingest. */
    All,

    /** The latest [InitialSync.RecentLimit], then whatever is published next. */
    Recent,

    /** A stated number of chapters from one end. */
    Partial,
}

/**
 * The chosen window.
 *
 * [limit] and [direction] are only read in [SyncMode.Partial]. They are kept while another mode is
 * selected so that tapping away from "only import" and back again finds the number that was typed.
 */
data class InitialSync(
    val mode: SyncMode = SyncMode.All,
    val limit: Int = DefaultPartialLimit,
    val direction: SyncDirection = SyncDirection.Default,
) {

    /** True when this converts the whole book. */
    val isEverything: Boolean get() = mode == SyncMode.All

    /**
     * `sync_limit` as the server reads it, where null is the whole backlog.
     *
     * Null rather than a sentinel like 0 because that is exactly what the wire means: the server
     * treats a missing `sync_limit` as "all", so "all" is the absence of a number here too.
     */
    val wireLimit: Int?
        get() = when (mode) {
            SyncMode.All -> null
            SyncMode.Recent -> RecentLimit
            SyncMode.Partial -> limit
        }

    /**
     * `sync_direction`, or null when there is no limit for it to count from.
     *
     * Meaningless without a limit, and sending it anyway would suggest to a reader of the request
     * log that a direction was in play when the whole backlog was being fetched.
     */
    val wireDirection: String?
        get() = when (mode) {
            SyncMode.All -> null
            SyncMode.Recent -> SyncDirection.Last.wire
            SyncMode.Partial -> direction.wire
        }

    /** The line under the control, saying what will actually happen. */
    val summary: String
        get() = when (mode) {
            SyncMode.All -> "Every chapter, from the first"
            SyncMode.Recent -> "The latest $RecentLimit chapters, then new ones as they come"
            SyncMode.Partial -> when (limit) {
                1 -> "The ${direction.label.lowercase()} chapter only"
                else -> "The ${direction.label.lowercase()} $limit chapters"
            }
        }

    companion object {
        /**
         * The whole book, from chapter one.
         *
         * The web form's default, deliberately: "where do I start?" is the listener's question and
         * the usual answer is the beginning. With the server's conversion scheduler a long backlog
         * shares the speech service evenly with every other book rather than standing in front of
         * them, which is what made "everything" a reasonable thing to open on.
         */
        val Default: InitialSync = InitialSync()

        /**
         * What "only recent chapters" means. Ten because the first RSS poll would add about that
         * many anyway, so a smaller number would not stay smaller — the web form's reasoning, and
         * its number.
         */
        const val RecentLimit: Int = 10

        /** What the "only import" field holds before anything is typed, as on the web. */
        const val DefaultPartialLimit: Int = 25

        /** What the web form's number input accepts, and therefore what this one does. */
        const val MinLimit: Int = 1
        const val MaxLimit: Int = 9999
    }
}

/**
 * Read what was typed into the chapter-count field.
 *
 * A blank or unparseable field keeps the previous count rather than silently becoming "all": those
 * two are one backspace apart, and one of them starts hours of narration. Out-of-range values are
 * clamped to the same bounds the web input declares.
 */
fun parseSyncLimit(typed: String, fallback: Int): Int {
    val digits = typed.trim().toIntOrNull() ?: return fallback
    return digits.coerceIn(InitialSync.MinLimit, InitialSync.MaxLimit)
}

/**
 * Everything `POST /api/mobile/fictions` accepts besides the URL.
 *
 * All of it optional, and null means "let the server decide" for every field — which keeps this
 * additive against a server too old to read one of them, and keeps the app from inventing a
 * default that disagrees with `settings.DEFAULT_VOICE`.
 */
data class AddFictionOptions(
    val sync: InitialSync = InitialSync.Default,
    val voice: String? = null,
    val rate: String? = null,
    val enabled: Boolean = true,
    /**
     * Import "Hiatus" and "New story is out" posts excluded rather than narrated.
     *
     * On, like the web form's checkbox. A chapter it gets wrong is still listed and one tap on its
     * row restores it; a notice it lets through is ten minutes of narrated housekeeping in the
     * middle of a book.
     */
    val skipAnnouncements: Boolean = true,
    /**
     * Have the server read the whole book, and take out what every chapter repeats, before it
     * narrates any of it — a Patreon plug under each chapter, a fan fiction's "I don't own…" line
     * on top of each one.
     *
     * Off, like the web form's tick box: it delays the first chapter by however long the book takes
     * to download, which is a trade somebody should have chosen. The screen that owns the sheet
     * remembers the last choice, and clears this on a server that cannot keep the promise.
     */
    val stripRepeatedSections: Boolean = false,
) {
    /** True when the rate as typed is not one edge-tts will take. Blank is fine — it means "leave it". */
    val rateProblem: String? get() = voiceRateProblem(rate)

    /** The wire body for [sync], voice and rate. Blank text fields are sent as absent, not as "". */
    fun toRequest(url: String): AddFictionRequest = AddFictionRequest(
        fictionUrl = url,
        voice = voice?.takeIf { it.isNotBlank() },
        // Normalised rather than sent as typed: the server stores whatever string it is handed
        // without checking it, so "10" reaching the database unsigned does not fail on save — it
        // fails hours later as a chapter that will not narrate.
        rate = normaliseVoiceRate(rate),
        enabled = enabled,
        syncLimit = sync.wireLimit,
        syncDirection = sync.wireDirection,
        skipAnnouncements = skipAnnouncements,
        // True or absent, never false: see AddFictionRequest.stripRepeatedSections.
        stripRepeatedSections = true.takeIf { stripRepeatedSections },
    )
}
