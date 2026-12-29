package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Json

/**
 * Raw `GET /api/mobile/capabilities` body.
 *
 * `capabilities` and `limits` are deliberately loose maps rather than typed fields: the endpoint is
 * additive by contract, so a server newer than this app will send keys it has never heard of, and a
 * strict model would fail to parse the whole payload over one unknown entry.
 */
data class CapabilitiesResponse(
    @param:Json(name = "api_version") val apiVersion: Int = 1,
    val server: CapabilityServerInfo? = null,
    val capabilities: Map<String, Any?> = emptyMap(),
    val limits: Map<String, Any?> = emptyMap(),
)

data class CapabilityServerInfo(
    val name: String = "TTSRoad",
    val version: String? = null,
    @param:Json(name = "base_url") val baseUrl: String? = null,
    /** See [ServerInfo.instanceId]. */
    @param:Json(name = "instance_id") val instanceId: String? = null,
)

/**
 * The optional server features this client knows how to use.
 *
 * Every flag defaults to false, which is what makes [Baseline] a correct answer for a server that
 * predates discovery entirely. `api_version` is never consulted here: it tracks breaking changes to
 * the baseline API, so using it to infer an additive feature would light up UI the server cannot serve.
 */
data class ServerCapabilities(
    val serverName: String = "TTSRoad",
    val serverVersion: String? = null,
    /**
     * The server's *own* configured `BASE_URL`, which is the only stable identity it has: the
     * address the phone reached it on changes with the network, but this does not. The download
     * cache keys on it so two servers cannot share a cache entry — see `DownloadCacheKeys`.
     */
    val serverBaseUrl: String? = null,
    /**
     * The server's random, persisted `instance_id` (#437), normalized by [normalizeInstanceId]. A
     * stronger identity than [serverBaseUrl], which is configuration every unconfigured install
     * shares. Null before server 1.5.7.
     */
    val serverInstanceId: String? = null,
    val apiVersion: Int = 1,
    val readAlong: Boolean = false,
    val search: Boolean = false,
    val bookmarks: Boolean = false,
    /**
     * Capture "that word was pronounced wrong" at the chapter position where it was heard.
     *
     * The server gates this on both the list and write routes. That distinction matters here: the
     * primary control is a one-tap media-session action, often used with the phone locked, so it
     * must not be offered unless the observation can actually be stored.
     */
    val pronunciationReports: Boolean = false,
    val deltaSync: Boolean = false,
    val batchProgress: Boolean = false,
    val audioContentHash: Boolean = false,
    val deviceManagement: Boolean = false,
    /**
     * A server-side cross-library queue the app can read and mutate.
     *
     * Its own flag rather than folded into another: a client that builds its own queue keeps
     * working, and the Android Auto "Up Next" node is only offered when the server can back it.
     */
    val queue: Boolean = false,

    /**
     * Per-user libraries. When false, `/api/mobile/library` is still the whole shared list and the
     * app must not offer a follow control it cannot honour.
     */
    val follows: Boolean = false,

    /**
     * `DELETE /api/mobile/library/follows` — empty the shelf in one call.
     *
     * Its own flag rather than folded into [follows], because a server can have follow and unfollow
     * without this route. It matters most on a phone: per-user libraries arrived by giving every
     * existing account a follow of every existing fiction, and every one of those follows raises
     * new-chapter notices for serials nobody picked.
     */
    val bulkUnfollow: Boolean = false,
    val libraryEndings: Boolean = false,
    val backlogNotifications: Boolean = false,

    /**
     * The shared player/reader preference vocabulary on `/api/me/preferences`.
     *
     * The server gates this on its *schema* route rather than on the preferences endpoint, because
     * that endpoint predates the vocabulary: an older server answers PATCH happily and drops the
     * keys it has never heard of. So this flag, and not a 404 probe, is what says the account can
     * actually hold these settings.
     */
    val playerPreferences: Boolean = false,

    /**
     * Adding, editing and deleting fictions over `/api/mobile/fictions`.
     *
     * The same handlers the web console uses, behind the mobile door so the add-fields-don't-rename
     * guarantee and the mobile contract test cover them. The routes are admin-gated server-side; the
     * flag says the server *has* them, not that this account may use them — see [SessionState.isAdmin]
     * for that half.
     */
    val fictionManagement: Boolean = false,

    /**
     * Whole-fiction M4B exports can be listed and downloaded (#113).
     *
     * Says the API surface exists, not that the server can currently produce one — that depends on
     * ffmpeg, which `/api/mobile/exports` reports per request.
     */
    val audiobookExport: Boolean = false,

    val ebookExport: Boolean = false,

    /** Multipart EPUB import over the mobile surface (#114). Separate from [fictionManagement]. */
    val epubUpload: Boolean = false,

    /**
     * Repair one chapter: retry it, exclude it, delete it (#107).
     *
     * Retry is open to any account and the destructive pair is admin-only, exactly as on the web —
     * so this flag says the routes exist and [SessionState.isAdmin] says which of them this account
     * may reach. A client needs both before it draws a button.
     */
    val chapterMaintenance: Boolean = false,

    /**
     * Act on a whole fiction: poll now, requeue its failures, re-run its chapter filter, rewrite
     * its MP3 tags, re-narrate the lot (#112).
     *
     * The counterpart to the metadata editing that shipped in 0.11.0. The app can now put a fiction
     * into a state — a renamed book whose files still carry the old title — whose fix used to be
     * reachable only from a browser.
     */
    val fictionMaintenance: Boolean = false,

    /**
     * The listening figures the web `/stats` page renders, as JSON on `/api/mobile/stats` (#117).
     *
     * The phone and the car write nearly every playback row those figures are computed from, and
     * were the only clients that could not show them. False means the server predates the endpoint,
     * and the Stats screen falls back to what this device can work out on its own.
     */
    val listeningStats: Boolean = false,

    /**
     * The podcast URLs this account can hand to a podcast app, and the lever that revokes them
     * (#115).
     *
     * Its own flag because the client's whole use for it is a share sheet: a server that cannot
     * list the URLs cannot have that button drawn at all.
     */
    val feedUrls: Boolean = false,

    /**
     * Export and restore where you are in everything (#116).
     *
     * The phone writes most of that state — positions from the media service, marks made in the
     * car — and could not save a copy of it.
     */
    val listeningStateBackup: Boolean = false,

    /**
     * Change the password and enrol or drop a second factor, without a browser (#118).
     *
     * The app has always handled the 2FA *login* challenge and could never be the thing that turns
     * the factor on. An admin who set the server up from a phone is soft-gated by `auth_middleware`
     * toward an account page that only exists in one.
     */
    val accountSecurity: Boolean = false,

    /** The server can plan a download batch: which chapters, in what order, how many bytes. */
    val offlineDownloads: Boolean = false,

    /** Short-lived signed audio URLs, for players that cannot attach a header. Android can. */
    val signedAudioUrls: Boolean = false,

    /** A server-push event stream. Browser-only by design; listed so the panel can say so. */
    val liveEvents: Boolean = false,

    /**
     * The narrators this server can convert with, over `/api/mobile/voices` (#156).
     *
     * Listing them is open to any signed-in account; *applying* one is admin-gated by the `PATCH`
     * that stores it. So this flag is only half a gate — see [SessionState.isAdmin] for the other
     * half, and `canPickVoice` for the pair. A picker offered to a regular account is a control
     * whose save is a 403, which is a worse answer than not offering it.
     */
    val voiceCatalogue: Boolean = false,

    /**
     * Server-side voice previews exist. Deliberately not mirrored here.
     *
     * The route is admin-only and a cache miss spends an outbound synthesis request to Microsoft,
     * so hearing a voice before choosing it stays on the web console. Listed so the capability
     * panel can say that in words rather than leaving a raw flag name on screen (#111, #156).
     */
    val voicePreview: Boolean = false,

    /**
     * The pipeline's own log is readable over `/api/mobile/logs` (#124).
     *
     * Says the route exists, not that this account may use it: the server answers 403 to a
     * non-admin, exactly as the web page does. A client needs this flag *and* [SessionState.isAdmin]
     * before it draws the screen. Worth advertising separately from anything else, because without
     * it an app on an older server would show an empty log — which is the one answer that must
     * never be invented, since an empty log means nothing has gone wrong.
     */
    val logs: Boolean = false,

    /**
     * Disk usage, per fiction, over `/api/mobile/storage` (#124).
     *
     * Its own flag rather than folded in with [logs]: a deployment may reasonably expose one and
     * not the other, and nothing about seeing the log implies seeing the volume's free space.
     * Read-only on both sides — the server publishes no mobile mirror of the cleanup actions, and
     * this client offers none.
     */
    val storage: Boolean = false,

    /**
     * New-chapter notices for followed serials, over `/api/mobile/notifications` (#175).
     *
     * Gated on the dismiss route as well as the list one server-side, because the contract a client
     * depends on is not "there is a list" but "the server will refuse to clear a chapter that
     * cannot be played yet". Says nothing about push: a deployment with no FCM credential still
     * serves this and the app polls it.
     */
    val notifications: Boolean = false,

    /**
     * The server can say which seconds of a chapter are advert or disclaimer, over
     * `/api/mobile/chapters/{id}/skips`.
     *
     * Its own flag because the skipping is done *here*: a capable server holds the rules and answers
     * the endpoint while an older client plays the plug straight through, and nothing about the
     * server's side of it changes. Says nothing about whether any fiction has such a rule — that is
     * a per-chapter answer, and an empty segment list is the normal response on an installation
     * where nobody has written one. So the setting is worth showing on any server that advertises
     * this, not only on one that currently has something to skip.
     */
    val playbackSkips: Boolean = false,

    /**
     * `POST /api/mobile/session-proof` (#437): the server can prove it holds this phone's session
     * without the token being sent to it. What the address check uses before `/me` goes anywhere.
     */
    val sessionProof: Boolean = false,

    /**
     * "Read the whole book first, take out what every chapter repeats, then narrate": the
     * `strip_repeated_sections` field on both add routes, `import_scan` on the fiction payload and
     * `GET /api/mobile/fictions/{id}/import-scan`.
     *
     * The switch must not be drawn without it. A server too old to know the field ignores it and
     * converts straight away, so the option would look taken and do nothing — and the plug it was
     * meant to remove would be in every chapter by the time anyone noticed.
     */
    val importScan: Boolean = false,

    /**
     * Fiction Hunt's private ratings, notes and known-work register, under `/api/me/hunt` (#566).
     *
     * This app uses one route of it: `GET /api/me/hunt/report`, the canonical JSON the web's Hunt
     * page copies and downloads. Editing a rating stays on the web, and the flag does not mean
     * that activity tracking is on or that this app records anything. That is `hunt_activity`, and
     * the server is explicit that no native client captures it.
     */
    val fictionHunt: Boolean = false,

    /**
     * One year of the account's listening told as a story, over `GET /api/me/wrapped` (server
     * 1.10.0).
     *
     * Its own flag because the recap is the server's arithmetic and nothing here can stand in for
     * it: "a chapter counts towards the year it was last heard in" and "bulk marks are not
     * listening" are rules about rows only the server holds. Without the flag there is no Wrapped
     * entry at all, rather than one that opens on an error.
     */
    val wrapped: Boolean = false,

    /**
     * Every flag the server advertised, exactly as sent, including ones this build has never heard
     * of.
     *
     * Kept alongside the typed fields rather than instead of them: the fields are what gates UI,
     * and this is what the Settings panel lists. A newer server's flag has no field to land in, and
     * dropping it would make the panel quietly wrong about what the server can do (#120).
     */
    val advertised: Map<String, Boolean> = emptyMap(),
    val maxChaptersPerPage: Int? = null,
    /**
     * How many items `/playback/sync` accepts in one batch. Null on a server that does not say, in
     * which case the client uses its own conservative default rather than guessing high and
     * having a whole flush rejected with a 400.
     */
    val maxPlaybackSyncItems: Int? = null,
    /** The largest EPUB the server will accept, for checking a file before uploading it (#114). */
    val maxEpubBytes: Long? = null,
    val discoveryBaseUrl: String? = null,
) {
    /**
     * The EPUB ceiling to enforce on this server, advertised or assumed.
     *
     * A server can have the upload route and still not publish the limit — the flag and the limit
     * shipped together, but a client cannot count on that. [DefaultMaxEpubBytes] is the value the
     * server compiles in, so assuming it refuses exactly what the server would have refused.
     */
    val effectiveMaxEpubBytes: Long
        get() = maxEpubBytes ?: DefaultMaxEpubBytes

    companion object {
        /** What an older server — or an unreachable one — is assumed to support. */
        val Baseline = ServerCapabilities()

        fun from(response: CapabilitiesResponse): ServerCapabilities {
            val flags = response.capabilities
            return ServerCapabilities(
                serverName = response.server?.name ?: "TTSRoad",
                serverVersion = response.server?.version,
                serverBaseUrl = response.server?.baseUrl?.takeIf { it.isNotBlank() },
                serverInstanceId = normalizeInstanceId(response.server?.instanceId),
                apiVersion = response.apiVersion,
                readAlong = flags.flag("readalong"),
                search = flags.flag("search"),
                bookmarks = flags.flag("bookmarks"),
                pronunciationReports = flags.flag("pronunciation_reports"),
                deltaSync = flags.flag("delta_sync"),
                batchProgress = flags.flag("batch_progress"),
                audioContentHash = flags.flag("audio_content_hash"),
                deviceManagement = flags.flag("device_management"),
                queue = flags.flag("queue"),
                follows = flags.flag("follows"),
                bulkUnfollow = flags.flag("bulk_unfollow"),
                libraryEndings = flags.flag("library_endings"),
                backlogNotifications = flags.flag("backlog_notifications"),
                playerPreferences = flags.flag("player_preferences"),
                fictionManagement = flags.flag("fiction_management"),
                audiobookExport = flags.flag("audiobook_export"),
                ebookExport = flags.flag("ebook_export"),
                epubUpload = flags.flag("epub_upload"),
                chapterMaintenance = flags.flag("chapter_maintenance"),
                fictionMaintenance = flags.flag("fiction_maintenance"),
                listeningStats = flags.flag("listening_stats"),
                feedUrls = flags.flag("feed_urls"),
                listeningStateBackup = flags.flag("listening_state_backup"),
                accountSecurity = flags.flag("account_security"),
                offlineDownloads = flags.flag("offline_downloads"),
                signedAudioUrls = flags.flag("signed_audio_urls"),
                liveEvents = flags.flag("live_events"),
                voiceCatalogue = flags.flag("voice_catalogue"),
                voicePreview = flags.flag("voice_preview"),
                logs = flags.flag("logs"),
                storage = flags.flag("storage"),
                notifications = flags.flag("notifications"),
                playbackSkips = flags.flag("playback_skips"),
                sessionProof = flags.flag("session_proof"),
                importScan = flags.flag("import_scan"),
                fictionHunt = flags.flag("fiction_hunt"),
                wrapped = flags.flag("wrapped"),
                // Only entries that are actually booleans. A server sending something else for a
                // key is saying something this build cannot read, and listing it as "off" would be
                // a guess presented as fact.
                advertised = flags.mapNotNull { (key, value) ->
                    (value as? Boolean)?.let { key to it }
                }.toMap(),
                maxChaptersPerPage = response.limits.intLimit("max_chapters_per_page"),
                maxPlaybackSyncItems = response.limits.intLimit("max_playback_sync_items"),
                maxEpubBytes = response.limits.longLimit("max_epub_bytes"),
            )
        }

        /**
         * Only a literal JSON `true` enables a feature. A string, a number, or null means the server
         * is saying something this client does not understand, and guessing would break playback.
         */
        private fun Map<String, Any?>.flag(key: String): Boolean = this[key] == true

        /** Moshi parses every JSON number as a Double, so accept any [Number] and drop the rest. */
        private fun Map<String, Any?>.intLimit(key: String): Int? = (this[key] as? Number)?.toInt()

        /** As [intLimit], for a limit that can exceed what an Int holds — a byte count. */
        private fun Map<String, Any?>.longLimit(key: String): Long? = (this[key] as? Number)?.toLong()
    }
}
