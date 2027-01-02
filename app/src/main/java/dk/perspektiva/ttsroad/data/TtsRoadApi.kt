package dk.perspektiva.ttsroad.data

import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

/**
 * Marks a request the shared auth interceptor must leave alone. The header never reaches the wire —
 * the interceptor strips it. Discovery runs while the user is still typing a server URL, so a token
 * left over from a previous session must not travel to an unrelated host.
 */
const val NoAuthHeader = "X-TtsRoad-No-Auth"

/**
 * Marks a request that may legitimately take minutes, so the shared client lends it a longer clock.
 *
 * The client's 60-second read timeout is sized for JSON, and an EPUB upload is not: the phone may
 * be pushing a hundred megabytes up a mobile connection, and the server then parses the book,
 * splits its chapters and writes them all before it answers `201`. Timing that out would report a
 * failure for an import that in fact succeeded — and the retry it invites comes back `409`. Stripped
 * by the interceptor, like [NoAuthHeader]; it never reaches the wire.
 */
const val SlowUploadHeader = "X-TtsRoad-Slow-Upload"

/** Prevent a transport retry from consuming a second entry after a lost response. */
internal const val SingleAttemptHeader = "X-TtsRoad-Single-Attempt"

interface TtsRoadApi {
    @Headers("$NoAuthHeader: 1")
    @GET("api/mobile/capabilities")
    suspend fun capabilities(): CapabilitiesResponse

    @Headers("$NoAuthHeader: 1")
    @POST("api/mobile/login")
    suspend fun login(@Body request: LoginRequest): LoginResponse

    /** Unauthenticated on purpose (#437): it is how an address is checked before the token goes there. */
    @Headers("$NoAuthHeader: 1")
    @POST("api/mobile/session-proof")
    suspend fun sessionProof(@Body request: SessionProofRequest): SessionProofResponse

    @POST("api/mobile/logout")
    suspend fun logout(): LogoutResponse

    @GET("api/mobile/me")
    suspend fun me(): CurrentUserResponse

    @GET("api/mobile/devices")
    suspend fun devices(): DevicesResponse

    // Both revoke calls answer with a small status object whose shape is not part of the documented
    // contract, so the body is ignored and the list is refetched instead.
    @DELETE("api/mobile/devices/{token_id}")
    suspend fun revokeDevice(@Path("token_id") tokenId: Int)

    /** Revokes every other mobile session; the token making the request is deliberately kept. */
    @POST("api/mobile/devices/revoke-others")
    suspend fun revokeOtherDevices()

    /**
     * [scope] is `followed` (the caller's shelf) or `all` (everything on the server, for browsing
     * and following from). A server without per-user libraries ignores it and answers the whole
     * shared list either way, which is why the response echoes the scope it actually applied.
     */
    @GET("api/mobile/library")
    suspend fun library(
        @Query("scope") scope: String = LibraryScopeFollowed,
        @Query("updated_since") updatedSince: String? = null,
    ): LibraryResponse

    @Streaming
    @GET("api/fictions/{fiction_id}/export.epub")
    suspend fun exportEbook(@Path("fiction_id") fictionId: Int): Response<ResponseBody>

    @GET("api/fictions/{fiction_id}/notification-settings")
    suspend fun fictionNotificationSettings(
        @Path("fiction_id") fictionId: Int,
    ): FictionNotificationSettings

    @PATCH("api/fictions/{fiction_id}/notification-settings")
    suspend fun updateFictionNotificationSettings(
        @Path("fiction_id") fictionId: Int,
        @Body request: FictionNotificationSettingsRequest,
    ): FictionNotificationSettings

    @GET("api/mobile/fictions/{fiction_id}/chapters")
    suspend fun chapters(
        @Path("fiction_id") fictionId: Int,
        @Query("playable_only") playableOnly: Boolean = false,
        @Query("include_excluded") includeExcluded: Boolean = false,
        @Query("updated_since") updatedSince: String? = null,
        @Query("limit") limit: Int? = null,
    ): ChaptersResponse

    /** Cheap change index used before pulling sparse library and chapter payloads (#110). */
    @GET("api/mobile/sync")
    suspend fun deltaSync(@Query("updated_since") updatedSince: String): DeltaSyncResponse

    /**
     * Content hashes for one fiction's converted chapters — what a download index needs and nothing
     * else (#109).
     *
     * Deliberately not the chapter list. That carries titles, statuses, per-user playback and
     * read-along flags, and on a several-hundred-chapter serial it is a lot of bytes to re-fetch in
     * order to be told nothing changed. This is the same question asked directly.
     *
     * Gated on the `audio_content_hash` capability: an older server has no route here at all.
     */
    @GET("api/mobile/fictions/{fiction_id}/audio-hashes")
    suspend fun audioHashes(@Path("fiction_id") fictionId: Int): AudioHashesResponse

    /**
     * Returns the raw [Response] rather than the body so the caller can see the `ETag` and a `304`.
     * Chapter text never changes after conversion, so revalidation is the normal path for any
     * chapter opened twice, and re-downloading a megabyte of cues to be told nothing changed is
     * exactly what the conditional request avoids.
     *
     * A null [ifNoneMatch] is omitted by Retrofit, which is the first-fetch case.
     */
    @GET("api/mobile/chapters/{chapter_id}/readalong")
    suspend fun readAlong(
        @Path("chapter_id") chapterId: Int,
        @Header("If-None-Match") ifNoneMatch: String? = null,
    ): Response<ReadAlongResponse>

    @GET("api/mobile/chapters/{chapter_id}/skips")
    suspend fun playbackSkips(
        @Path("chapter_id") chapterId: Int,
        @Header("If-None-Match") ifNoneMatch: String? = null,
    ): Response<ChapterSkipsResponse>

    @POST("api/mobile/playback/progress")
    suspend fun saveProgress(@Body request: PlaybackProgressRequest): PlaybackProgressResponse

    /**
     * Batched, timestamped progress — the endpoint that can be *ordered* against writes from other
     * clients. Preferred over [saveProgress] whenever the server advertises `batch_progress`; see
     * `PendingProgressStore` for why the app queues positions rather than posting them directly.
     */
    @POST("api/mobile/playback/sync")
    suspend fun syncProgress(@Body request: PlaybackSyncRequest): PlaybackSyncResponse

    @POST("api/mobile/playback/mark")
    suspend fun markPlayback(@Body request: PlaybackMarkRequest): PlaybackMarkResponse

    /** The shared Up Next queue — the same rows the browser reads. */
    @GET("api/mobile/queue")
    suspend fun queue(): QueueResponse

    /** Every mutation, including `advance`, whose reply carries the item to play. */
    @Headers("$SingleAttemptHeader: 1")
    @POST("api/mobile/queue")
    suspend fun updateQueue(@Body request: QueueRequest): QueueAdvanceResponse

    /**
     * Server-side search across fiction metadata, chapter titles and the narration text itself.
     *
     * The last of those is the reason this exists: the app's local filter can only match what it
     * has already loaded, and cannot match chapter text at all. [fictionId] narrows the same query
     * to one book.
     */
    @GET("api/mobile/search")
    suspend fun search(
        @Query("q") query: String,
        @Query("fiction_id") fictionId: Int? = null,
        @Query("limit") limit: Int? = null,
    ): SearchResponse

    /**
     * Fiction management. Admin-only server-side, and mirrored onto the mobile surface rather than
     * called across on `/api/fictions` so the add-fields-don't-rename guarantee and the mobile
     * contract test both cover it.
     *
     * A rejected URL comes back 400 and a fiction already tracked comes back 409, both with a
     * `detail` the caller should show rather than replace — the server knows which sites it accepts.
     */
    @POST("api/mobile/fictions")
    suspend fun addFiction(@Body request: AddFictionRequest): FictionWriteResponse

    /**
     * Correct scraped metadata by hand. Admin-only, and answers the fiction as it now stands.
     *
     * The reply is the only way to tell an edit that was applied from one a server too old to know
     * the field quietly dropped, so callers read the echoed fiction rather than the status.
     */
    @PATCH("api/mobile/fictions/{fiction_id}")
    suspend fun updateFiction(
        @Path("fiction_id") fictionId: Int,
        @Body request: FictionUpdateRequest,
    ): FictionWriteResponse

    /**
     * Replace the cover with an image from the device. Admin-only.
     *
     * An upload rather than a URL field on the PATCH above, because a pasted link renders in a
     * browser and then fails to embed in any MP3: the ID3 writer only fetches art from hosts a
     * source adapter allows. Uploading puts the bytes on the server, where every consumer of the
     * cover can reach them.
     *
     * The part must be named `file`, and 404 here means the server predates the route — not that
     * the fiction is missing.
     */
    @Multipart
    @POST("api/mobile/fictions/{fiction_id}/cover")
    suspend fun uploadFictionCover(
        @Path("fiction_id") fictionId: Int,
        @Part file: MultipartBody.Part,
    ): FictionWriteResponse

    /**
     * Import a book from the device. Admin-only, and answers the same envelope as [addFiction] with
     * the fiction the EPUB became.
     *
     * Gated on `epub_upload` rather than on `fiction_management`, which is the server's own
     * distinction: taking files is a different thing to accept than taking JSON, and a deployment
     * may reasonably do one without the other.
     *
     * The part must be named `file`; anything else is a 422. `voice`, `rate` and `enabled` are
     * optional form fields this client leaves to the server's defaults — the same argument the
     * add-by-URL form makes, that a voice is a poor thing to be choosing on a phone.
     *
     * [stripRepeatedSections] is the `strip_repeated_sections` form field (capability
     * `import_scan`). Null leaves the part out altogether, which is every upload with the switch
     * off and every upload to a server that would not understand it.
     */
    @Multipart
    @Headers("$SlowUploadHeader: 1")
    @POST("api/mobile/fictions/upload-epub")
    suspend fun uploadEpub(
        @Part file: MultipartBody.Part,
        @Part stripRepeatedSections: MultipartBody.Part? = null,
    ): FictionWriteResponse

    /**
     * How far the read-before-narrating scan of a book has got. Any signed-in account.
     *
     * Only on a server advertising `import_scan`; a 404 there means the fiction is gone.
     */
    @GET("api/mobile/fictions/{fiction_id}/import-scan")
    suspend fun importScan(@Path("fiction_id") fictionId: Int): ImportScanResponse

    /** File impact only. The preview excludes completed exports and Publisher manuscripts. */
    @GET("api/fictions/{fiction_id}/deletion-preview")
    suspend fun deletionPreview(@Path("fiction_id") fictionId: Int): FictionDeletionPreview

    /** Destroys the fiction, its chapters and its audio, for every account on the server. */
    @DELETE("api/mobile/fictions/{fiction_id}")
    suspend fun deleteFiction(@Path("fiction_id") fictionId: Int): FictionDeleteResponse

    /** Put a fiction on this account's shelf. 404 when the fiction does not exist. */
    @POST("api/mobile/fictions/{fiction_id}/follow")
    suspend fun followFiction(@Path("fiction_id") fictionId: Int): FollowResponse

    /** Take it off. The fiction stays on the server, reachable through `scope=all`. */
    @DELETE("api/mobile/fictions/{fiction_id}/follow")
    suspend fun unfollowFiction(@Path("fiction_id") fictionId: Int): FollowResponse

    /**
     * Empty the caller's shelf in one call, answering how many follows went.
     *
     * Under `/library/` because it names no fiction. Gate it on the `bulk_unfollow` capability
     * rather than on `follows`: a server can have follow and unfollow without this route, and that
     * is precisely the server the flag exists to describe.
     */
    @DELETE("api/mobile/library/follows")
    suspend fun unfollowAllFictions(): UnfollowAllResponse

    /**
     * Account preferences. Note the path: these are `/api/me/...`, not `/api/mobile/...` — the same
     * rows the web console reads, which is the point of syncing them. The global auth middleware
     * resolves a bearer token before falling back to the session cookie, so the mobile token
     * authenticates here exactly as it does on the mobile routes.
     */
    @GET("api/me/preferences")
    suspend fun accountPreferences(): AccountPreferencesResponse

    /**
     * Only the keys being changed. The server merges the body into the stored blob and echoes the
     * result, so sending a full snapshot would let this phone's stale copy of a setting overwrite
     * one changed elsewhere.
     */
    @PATCH("api/me/preferences")
    suspend fun updateAccountPreferences(
        @Body changes: Map<String, @JvmSuppressWildcards Any?>,
    ): AccountPreferencesResponse

    // Account security (#118). The app already handles the 2FA *login* challenge and could not be
    // the thing that turns the factor on — and an admin who set the server up from a phone is
    // soft-gated toward an account page that only exists in a browser.

    /**
     * Change the password, and receive a replacement token.
     *
     * The old token is dead the moment this returns 200 — a credential minted under the old
     * password does not outlive it — so the answer must be stored, not merely inspected.
     */
    @POST("api/mobile/account/password")
    suspend fun changePassword(@Body request: PasswordChangeRequest): PasswordChangeResponse

    @GET("api/mobile/account/2fa")
    suspend fun twoFactorStatus(): TwoFactorStatus

    @POST("api/mobile/account/2fa/setup")
    suspend fun startTwoFactorSetup(): TwoFactorSetup

    @POST("api/mobile/account/2fa/enable")
    suspend fun enableTwoFactor(@Body request: TwoFactorEnableRequest): TwoFactorCodes

    /** The server requires the password: each code stands in for the authenticator. */
    @POST("api/mobile/account/2fa/recovery-codes")
    suspend fun reissueRecoveryCodes(@Body request: RecoveryCodesRequest): TwoFactorCodes

    /**
     * Turn the factor off. Requires the current password, not just the bearer token.
     *
     * A stolen token must not be enough to strip the factor that would have stopped it being
     * useful, which is the same reason the web route asks.
     */
    @POST("api/mobile/account/2fa/disable")
    suspend fun disableTwoFactor(@Body request: TwoFactorDisableRequest): TwoFactorCodes

    /**
     * This account's listening totals, streaks, activity grid and badges (#117).
     *
     * Returns the raw [Response] rather than the body for the same reason [readAlong] does: the
     * route carries an `ETag` and honours `If-None-Match`, and this is per-user aggregation over
     * every playback row the account owns. A Stats screen that gets opened often should be sending
     * the conditional request.
     *
     * [weeks] sizes the activity grid and nothing else — every other figure is lifetime. It is
     * validated server-side to 1..53 and answers a `422` outside that, so the caller clamps rather
     * than passing a user-supplied number straight through.
     */
    @GET("api/mobile/stats")
    suspend fun listeningStats(
        @Query("weeks") weeks: Int,
        @Header("If-None-Match") ifNoneMatch: String? = null,
    ): Response<ListeningStatsResponse>

    /**
     * One year's Wrapped (server 1.10.0, capability `wrapped`).
     *
     * Outside `/api/mobile` because it is the web page's own payload: the server built it as JSON
     * so a native client could tell the same story from the same numbers. A null [year] lets the
     * server choose (December's own year, otherwise the last complete one). [tz] is the phone's
     * IANA zone and [offset] its minutes east of UTC, the fallback for a name the server cannot
     * read. Answered `private, no-store`, so there is nothing to make conditional.
     */
    @GET("api/me/wrapped")
    suspend fun wrapped(
        @Query("year") year: Int?,
        @Query("tz") tz: String?,
        @Query("offset") offset: Int,
    ): WrappedRecap

    /**
     * Every podcast URL this account can hand to a podcast app (#115).
     *
     * Scoped to the caller's shelf by default — the URLs they would actually share — the same
     * scoping `/library` uses.
     */
    @GET("api/mobile/feeds")
    suspend fun feeds(@Query("scope") scope: String = LibraryScopeFollowed): FeedsResponse

    /**
     * Invalidate this account's combined feed and OPML URLs.
     *
     * Self-service, not admin-gated: it revokes only the caller's own credential, and if a private
     * token leaks the device in your hand is the natural place to respond from.
     */
    @POST("api/mobile/feeds/rotate")
    suspend fun rotateLibraryFeed(): LibraryFeedRotateResponse

    /**
     * Invalidate one fiction's feed URL. Admin only, because that token is *shared* — every
     * account subscribed to the fiction has to re-subscribe afterwards.
     */
    @POST("api/mobile/fictions/{fiction_id}/feed-token/rotate")
    suspend fun rotateFictionFeedToken(
        @Path("fiction_id") fictionId: Int,
    ): MaintenanceResponse

    /**
     * The finished M4B audiobooks on the server (#113).
     *
     * Admin-only server-side, and read-only by design: starting an export and deleting one stay on
     * the web console. The reply also carries `ffmpeg_available`, which is what lets a client say
     * "this server cannot make one right now" instead of offering a button that would fail.
     */
    @GET("api/mobile/exports")
    suspend fun audiobookExports(): AudiobookExportsResponse

    /**
     * The pipeline's own log, newest first (#124).
     *
     * Admin-only server-side, and read-only — there is no mobile route that clears or writes one.
     *
     * [level] must be `INFO`, `WARNING` or `ERROR`; anything else is a **400, not an empty list**,
     * which is the right call on a screen where an empty list means "nothing has gone wrong". Send
     * null for all three. [beforeId] is a cursor, not an offset: it is the monotonic primary key,
     * so a page boundary holds still while the pipeline keeps writing rows above it.
     *
     * [limit] is capped at 200 server-side; asking for more is answered with 200 rather than an
     * error, but the caller clamps anyway so the request says what it means.
     */
    /**
     * New chapters on the serials this account follows.
     *
     * Dismissed rows are deliberately not requested: the surface is "what is still coming", and a
     * list that carried everything ever cleared would need paging to say the same thing.
     */
    @GET("api/mobile/notifications")
    suspend fun chapterNotifications(@Query("before_id") beforeId: Int? = null): ChapterNotificationsResponse

    /**
     * Clears one notice.
     *
     * Answers **409** while the chapter is still converting. That is the contract rather than an
     * edge case — the notice is the only record that the chapter is coming — so the server refuses
     * regardless of what the client drew.
     */
    @POST("api/mobile/notifications/{notification_id}/dismiss")
    suspend fun dismissChapterNotification(@Path("notification_id") notificationId: Int)

    /** Clears everything that plays, and deliberately nothing that does not. */
    @POST("api/mobile/notifications/dismiss-read")
    suspend fun dismissReadChapterNotifications()

    @GET("api/mobile/logs")
    suspend fun serverLogs(
        @Query("limit") limit: Int,
        @Query("level") level: String? = null,
        @Query("fiction_id") fictionId: Int? = null,
        @Query("before_id") beforeId: Int? = null,
    ): ServerLogsResponse

    /**
     * How much disk the install is using, per fiction (#124). Admin-only, read-only.
     *
     * The same summary the web storage page renders, labels included. **Deliberately no mirror of
     * the cleanup actions** — the orphan scan and every delete stay on the web console, because
     * they are irreversible and are confirmed badly on a small screen.
     */
    @GET("api/mobile/storage")
    suspend fun serverStorage(): ServerStorageResponse

    /**
     * Every narrator this server can convert with (#156).
     *
     * Open to any signed-in account, unlike almost everything else in this region of the API — it
     * is a catalogue, not a setting. Storing a choice is the admin-gated half, and it goes out on
     * [updateFiction] as `voice`, which has always accepted it.
     *
     * There is deliberately no preview route here. `POST /api/voices/{voice}/preview` exists, is
     * admin-only, and spends an outbound synthesis request on a cache miss; hearing a voice before
     * picking it stays on the web console.
     */
    @GET("api/mobile/voices")
    suspend fun voices(): VoicesResponse

    /** Every position and chosen mark on this account, as a portable document (#116). */
    @Streaming
    @GET("api/mobile/listening-state")
    suspend fun exportListeningState(): ResponseBody

    /**
     * Merge a previously exported document back in.
     *
     * The server takes it bare or wrapped in `{"document": …}` — this sends it wrapped, which is
     * exactly the shape the export handed over, so nothing has to unwrap and re-wrap a payload it
     * does not otherwise read.
     */
    @POST("api/mobile/listening-state")
    suspend fun importListeningState(
        @Body document: RequestBody,
    ): ListeningStateImportResponse

    /**
     * The caller's Fiction Hunt report, the canonical JSON the web's Hunt page exports (#566).
     *
     * Outside `/api/mobile` because the server deliberately has no mobile alias for Hunt. Bearer
     * auth works there as on every other `/api/...` route. A raw body rather than a model, so the
     * bytes are never decoded into a shape this build knows. A null [windowDays] omits the
     * parameter, which the server reads as all time. `download` is left at its default: it only
     * adds a `Content-Disposition` header, and the file name is chosen in the picker.
     */
    @GET("api/me/hunt/report")
    suspend fun huntReport(
        @Query("include_notes") includeNotes: Boolean,
        @Query("include_timestamps") includeTimestamps: Boolean,
        @Query("detailed") detailed: Boolean,
        @Query("window_days") windowDays: Int?,
    ): ResponseBody

    // Stopping a book (server 1.8.0, #573). Caller-scoped like follow and unfollow, and under
    // `/api/fictions` for the same reason the Hunt routes are outside `/api/mobile`: the web page's
    // own routes, which take a bearer token as every `/api/...` route does. The body's three
    // switches are admin-only, and each is refused (422) by the routes it does not belong to.

    @GET("api/mobile/library/endings")
    suspend fun libraryEndings(): LibraryEndings

    /** Unpaginated. Browse reads just the ending and book identity from each memory. */
    @Streaming
    @GET("api/me/hunt/fictions")
    suspend fun huntFictions(): ResponseBody

    @POST("api/fictions/{fiction_id}/dnf")
    suspend fun dnfFiction(
        @Path("fiction_id") fictionId: Int,
        @Body request: FictionEndingRequest,
    ): FictionEndingResponse

    @POST("api/fictions/{fiction_id}/never-again")
    suspend fun neverAgainFiction(
        @Path("fiction_id") fictionId: Int,
        @Body request: FictionEndingRequest,
    ): FictionEndingResponse

    @POST("api/fictions/{fiction_id}/pick-up")
    suspend fun pickUpFiction(
        @Path("fiction_id") fictionId: Int,
        @Body request: FictionEndingRequest,
    ): FictionEndingResponse

    /**
     * This account's Hunt memory of one book. The body is JSON `null` when there is none, which is
     * why this answers a [Response]: a body declared non-null would make "no memory" a crash.
     */
    @GET("api/me/hunt/fiction/{fiction_id}")
    suspend fun huntMemoryForFiction(@Path("fiction_id") fictionId: Int): Response<HuntMemory>

    /** This account's memory of the book at [url], or JSON `null`. Asked before adding a book. */
    @GET("api/me/hunt/known")
    suspend fun knownBook(@Query("url") url: String): Response<KnownBook>

    // Maintenance (#107, #112). Nine routes, one response shape, two capability flags: `retry`,
    // `exclude` and `delete` for a chapter, and poll / retry-failed / retry-all / reconvert-all /
    // retag / apply-filter for a fiction. Which of them an *account* may use is `me.is_admin` —
    // the flags only say the server has them. Retry and poll are the two the server deliberately
    // leaves open to any account.

    @POST("api/mobile/chapters/{chapter_id}/retry")
    suspend fun retryChapter(@Path("chapter_id") chapterId: Int): MaintenanceResponse

    @POST("api/mobile/chapters/{chapter_id}/exclude")
    suspend fun setChapterExcluded(
        @Path("chapter_id") chapterId: Int,
        @Body request: ChapterExcludeRequest,
    ): MaintenanceResponse

    @DELETE("api/mobile/chapters/{chapter_id}")
    suspend fun deleteChapter(@Path("chapter_id") chapterId: Int): MaintenanceResponse

    @POST("api/mobile/fictions/{fiction_id}/poll")
    suspend fun pollFiction(
        @Path("fiction_id") fictionId: Int,
        @Query("full") full: Boolean? = null,
        @Query("last_n") lastN: Int? = null,
        @Query("first_n") firstN: Int? = null,
    ): MaintenanceResponse

    @POST("api/mobile/fictions/{fiction_id}/retry-failed")
    suspend fun retryFailedChapters(@Path("fiction_id") fictionId: Int): MaintenanceResponse

    @POST("api/mobile/retry-all-failed")
    suspend fun retryAllFailed(): MaintenanceResponse

    @POST("api/mobile/fictions/{fiction_id}/reconvert-all")
    suspend fun reconvertAllChapters(@Path("fiction_id") fictionId: Int): MaintenanceResponse

    /**
     * Rewrite the ID3 tags on existing MP3s. No TTS is re-run.
     *
     * The counterpart to the metadata editing that shipped in 0.11.0: a title or cover changed from
     * a phone is only half applied while the files carrying the old one cannot be rewritten from
     * the same place.
     */
    @POST("api/mobile/fictions/{fiction_id}/retag")
    suspend fun retagFiction(@Path("fiction_id") fictionId: Int): MaintenanceResponse

    @POST("api/mobile/fictions/{fiction_id}/apply-chapter-filter")
    suspend fun applyChapterFilter(@Path("fiction_id") fictionId: Int): MaintenanceResponse

    /**
     * Bookmarks. The same rows as the web's `/api/bookmarks` — both routers call into the one
     * service — so a mark made in the car is the same record as one made in the browser.
     *
     * [kind] defaults to `manual`: the `auto` rows are the jump-back breadcrumbs the web player
     * writes, and a list of user-chosen marks drowned in them would be useless.
     */
    @GET("api/mobile/bookmarks")
    suspend fun bookmarks(
        @Query("fiction_id") fictionId: Int? = null,
        @Query("chapter_id") chapterId: Int? = null,
        @Query("kind") kind: String? = BookmarkKindManual,
    ): BookmarksResponse

    @POST("api/mobile/bookmarks")
    suspend fun createBookmark(@Body request: CreateBookmarkRequest): BookmarkWriteResponse

    @PATCH("api/mobile/bookmarks/{bookmark_id}")
    suspend fun updateBookmark(
        @Path("bookmark_id") bookmarkId: Int,
        @Body request: UpdateBookmarkRequest,
    ): BookmarkWriteResponse

    @DELETE("api/mobile/bookmarks/{bookmark_id}")
    suspend fun deleteBookmark(@Path("bookmark_id") bookmarkId: Int): BookmarkDeleteResponse

    /**
     * The caller's captured pronunciation problems, newest first.
     *
     * Resolved rows are hidden by default because the action creates open work; callers opt in when
     * they need to show that an administrator has dealt with a report.
     */
    @GET("api/mobile/pronunciation-reports")
    suspend fun pronunciationReports(
        @Query("fiction_id") fictionId: Int? = null,
        @Query("include_resolved") includeResolved: Boolean = false,
    ): PronunciationReportsResponse

    /** Store the listening moment, not a pronunciation rule. Any signed-in account may call it. */
    @POST("api/mobile/pronunciation-reports")
    suspend fun createPronunciationReport(
        @Body request: CreatePronunciationReportRequest,
    ): PronunciationReportWriteResponse

    /** Undo the caller's own mistaken capture. Somebody else's id is intentionally a 404. */
    @DELETE("api/mobile/pronunciation-reports/{report_id}")
    suspend fun deletePronunciationReport(
        @Path("report_id") reportId: Int,
    ): PronunciationReportDeleteResponse
}
