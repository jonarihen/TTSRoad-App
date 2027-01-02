package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dk.perspektiva.ttsroad.core.CrashReporter
import dk.perspektiva.ttsroad.core.ServerUrls
import dk.perspektiva.ttsroad.core.plainLanguageForStatus
import dk.perspektiva.ttsroad.core.toUserFacingError
import dk.perspektiva.ttsroad.download.DownloadCacheKeys
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

/**
 * How long a discovered capability set is trusted before it is re-asked. The server advertises new
 * features when it is upgraded under a long-lived app process, so this is short enough to notice an
 * upgrade the same day without making discovery a per-screen cost.
 */
private val CapabilityTtlMillis = TimeUnit.HOURS.toMillis(6)

/**
 * How long a request marked [SlowUploadHeader] is given to write its body and hear an answer.
 *
 * Sized for the worst realistic case rather than the common one: a hundred-megabyte illustrated
 * book pushed up a mobile connection, which the server then parses and splits into chapters before
 * it replies. Five minutes is generous for that and still short enough that a genuinely dead
 * connection is reported rather than left spinning.
 */
private const val SlowUploadTimeoutMinutes = 5
private const val ApiCacheServerLimit = 4

/** Parsed read-along documents held in memory: the open chapter and the couple either side of it. */
internal const val ReadAlongMemoryLimit = 3

/**
 * Batch size to use when the server advertises `batch_progress` but names no limit.
 *
 * Deliberately well under the 500 the backend actually enforces: guessing high costs a whole flush
 * to a 400, while guessing low costs one extra round trip in a case that is already rare.
 */
const val DefaultPlaybackSyncBatchLimit: Int = 100

/**
 * Weeks of activity grid to ask for, and the range the server accepts.
 *
 * Twelve is the server's own default and what the web page shows. The bounds are the server's too:
 * anything outside them is a `422` rather than a clamp, so the client clamps before asking.
 */
const val DefaultActivityWeeks: Int = 12
const val MinActivityWeeks: Int = 1
const val MaxActivityWeeks: Int = 53

/**
 * How many log lines to ask for at a time, and the ceiling the server enforces (#124).
 *
 * Fifty is the server's own default and about a screenful with the message wrapped; the cap is 200,
 * above which the server silently gives 200 back. Clamped here anyway, so the request says what it
 * means rather than relying on the server to correct it.
 */
const val DefaultLogPageSize: Int = 50
const val MinLogPageSize: Int = 1
const val MaxLogPageSize: Int = 200

/**
 * The three levels the log column holds, most severe first — the order the filter offers them in.
 *
 * The server matches case-insensitively and answers **400** to anything else rather than an empty
 * list, which is the right call: on this screen an empty list means "nothing has gone wrong", and
 * that is the one answer a typo must not be able to invent. This client never sends a level that is
 * not in here, so it never provokes that 400.
 */
val ServerLogLevels: List<String> = listOf("ERROR", "WARNING", "INFO")

/**
 * Outcome of tracking a new fiction.
 *
 * A sealed result rather than an exception because every failure here is one the user can act on by
 * editing what they pasted, and a thrown [HttpException] would lose the server's explanation of
 * *which* sites it accepts — which is the only thing that makes the error useful.
 */
sealed interface FictionAddResult {
    data class Added(val fiction: FictionSummary?) : FictionAddResult
    /** The server said no, with its own words: an unsupported host, or a fiction already tracked. */
    data class Refused(val message: String) : FictionAddResult
    /** This server has no fiction management. The control should not have been shown. */
    data object Unsupported : FictionAddResult
}

/**
 * Outcome of editing a fiction's metadata, or of replacing its cover.
 *
 * Shaped like [FictionAddResult] and for the same reason: the user is standing in front of a form
 * waiting to hear whether it took, and the server's own words — "title must not be empty", "that
 * file is not an image" — are more use than any message this client could invent.
 *
 * [Saved] carries the fiction *as the server now holds it*, which is the only trustworthy account of
 * what an edit did. It is also how a server too old to know a field is detected: it echoes a fiction
 * with no `metadata_overrides` rather than failing.
 */
sealed interface FictionEditResult {
    data class Saved(val fiction: FictionSummary?) : FictionEditResult
    data class Refused(val message: String) : FictionEditResult
    /** This server cannot do this at all — no fiction management, or no cover route. */
    data object Unsupported : FictionEditResult
}

sealed interface EbookExportResult {
    data class Ready(val body: ResponseBody, val filename: String?) : EbookExportResult
    data class Refused(val message: String) : EbookExportResult
    data object Unsupported : EbookExportResult
}

enum class LoginField { Address, Password, Code }

/** Outcome of a mobile login attempt. */
sealed interface LoginResult {
    data object Success : LoginResult
    /** Password was accepted but a valid 2FA code is required; resubmit with [totpCode]. */
    data object TotpRequired : LoginResult
    /** [details] is the raw failure behind a plain-language [message], when there is one (#360). */
    data class Failure(
        val message: String,
        val details: String? = null,
        val field: LoginField? = null,
    ) : LoginResult
}

class TtsRoadRepository(
    private val tokenStore: SessionStore,
    /** Injectable so the capability cache's expiry can be tested without waiting on wall time. */
    private val clock: () -> Long = System::currentTimeMillis,
    /** Where read-along documents survive a restart. Defaults to not persisting at all. */
    private val readAlongStore: ReadAlongStore = ReadAlongStore.None,
    /**
     * Runs on an explicit [logout], so per-account state the repository cannot see — the offline
     * progress backlog — is cleared with the rest rather than flushing under the next account. A
     * callback rather than a reference: this class must not depend on player.
     */
    private val onSessionCleared: () -> Unit = {},
    /**
     * Runs when the server ends the session (a 401, see [endSession]). Unlike [onSessionCleared]
     * the user did not sign out: the offline backlog is kept, because the likeliest next step is
     * signing back in to the same account, and its entries carry their owner so they can never be
     * sent as anyone else (#311).
     */
    private val onSessionExpired: () -> Unit = {},
    /**
     * Runs after a successful [login] with the new session, so per-account state recorded under a
     * *different* account or server can be dropped then (#311).
     */
    private val onSignedIn: (SessionState) -> Unit = {},
    httpClient: OkHttpClient = OkHttpClient(),
) {
    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private class RequestAuth(
        val serverUrl: String,
        val authorizationHeader: String?,
    )

    private val failoverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val failingOver = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var lastFailoverAttemptMs = Long.MIN_VALUE / 2

    private val _addressFailover = MutableStateFlow<AddressFailover?>(null)

    /** The last automatic switch to another saved address (#505), or null if there has been none. */
    val addressFailover: StateFlow<AddressFailover?> = _addressFailover.asStateFlow()

    /**
     * The address in use could not be reached at all (no DNS answer, refused, no route, connect
     * timeout): try the session's other saved addresses, each through the same identity and
     * account checks as a manual switch, and keep the first that passes (#505). The call that
     * failed still fails; the next one goes to the new address. Single-flight and rate-limited, so
     * an offline phone does not probe every address on every request.
     */
    private fun noteUnreachable(requestUrl: String) {
        val now = clock()
        if (now - lastFailoverAttemptMs < FailoverCooldownMs) return
        if (!failingOver.compareAndSet(false, true)) return
        lastFailoverAttemptMs = now
        failoverScope.launch {
            try {
                val session = tokenStore.current()
                if (!session.isLoggedIn || session.alternateUrls.isEmpty()) return@launch
                // Only a failure of the address in use counts; a probe of a candidate failing is
                // exactly what this loop is for.
                if (!ServerUrls.isSameOrigin(requestUrl, session.serverUrl)) return@launch
                for (alternate in session.alternateUrls) {
                    if (verifyServerAddress(alternate, ServerAddressAction.Use) == ServerAddressResult.Done) {
                        _addressFailover.value = AddressFailover(session.serverUrl, alternate, clock())
                        return@launch
                    }
                }
            } finally {
                failingOver.set(false)
            }
        }
    }

    private val client = httpClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            try {
                chain.proceed(chain.request())
            } catch (e: java.io.IOException) {
                if (isHostUnreachable(e)) noteUnreachable(chain.request().url.toString())
                throw e
            }
        }
        .addInterceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder().removeHeader("Authorization")
            if (request.header(NoAuthHeader) != null) {
                builder.removeHeader(NoAuthHeader)
                    .tag(RequestAuth::class.java, null)
            }
            if (request.header(SingleAttemptHeader) != null) {
                val body = requireNotNull(request.body)
                builder.removeHeader(SingleAttemptHeader).method(request.method, object : RequestBody() {
                    override fun contentType() = body.contentType()
                    override fun contentLength() = body.contentLength()
                    override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
                    override fun isOneShot() = true
                })
            }
            // A file upload borrows a longer clock from the same client rather than getting a
            // client of its own: sharing the connection pool is the whole reason there is one
            // client, and the timeouts are the only thing an EPUB actually needs changed.
            val slow = request.header(SlowUploadHeader) != null
            if (slow) builder.removeHeader(SlowUploadHeader)
            val proceed = if (slow) {
                chain
                    .withWriteTimeout(SlowUploadTimeoutMinutes, TimeUnit.MINUTES)
                    .withReadTimeout(SlowUploadTimeoutMinutes, TimeUnit.MINUTES)
            } else {
                chain
            }
            proceed.proceed(builder.build())
        }
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val auth = request.tag(RequestAuth::class.java)
            val builder = request.newBuilder().removeHeader("Authorization")
            if (auth != null && ServerUrls.isSameOrigin(request.url.toString(), auth.serverUrl)) {
                auth.authorizationHeader?.let { builder.header("Authorization", it) }
            }
            chain.proceed(builder.build())
        }
        .build()

    private class CachedApi(val retrofit: Retrofit) {
        val unauthenticated: TtsRoadApi = retrofit.create(TtsRoadApi::class.java)
        var authenticated: CachedAuthenticatedApi? = null
    }

    private class CachedAuthenticatedApi(
        val auth: RequestAuth,
        val service: TtsRoadApi,
    )

    private val apiCache = LinkedHashMap<String, CachedApi>(ApiCacheServerLimit, 0.75f, true)

    /**
     * Discovered capabilities per normalized base URL. Kept in memory rather than on disk: it is one
     * cheap unauthenticated call per launch, and a stale flag surviving a reinstall would be worse
     * than refetching.
     */
    private val capabilityCache = HashMap<String, CachedCapabilities>()

    private data class CachedCapabilities(
        val value: ServerCapabilities,
        val fetchedAtMillis: Long,
    )

    /**
     * Parsed read-along documents by chapter id, with the ETag they were served under.
     *
     * The parsed document is held, not the payload, because a chapter runs to tens of thousands of
     * cues: re-deriving spans and sentences on every 304 would put a visible pause on the way back
     * into a chapter the user just left.
     *
     * Access-ordered and capped at [ReadAlongMemoryLimit]: the reader follows the playing chapter, so
     * an unbounded map grew by one document per chapter for the life of the process. An evicted
     * document is promoted back from [readAlongStore] by [cachedReadAlong] when it is next opened.
     */
    private val readAlongCache = object : LinkedHashMap<Int, CachedReadAlongDocument>(
        ReadAlongMemoryLimit + 1,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, CachedReadAlongDocument>?): Boolean =
            size > ReadAlongMemoryLimit
    }

    private data class CachedReadAlongDocument(
        val etag: String?,
        val document: ReadAlongDocument,
        val owner: String,
        val recordingHash: String? = null,
    )

    private val playbackSkipsCache = HashMap<PlaybackSkipsCacheKey, CachedPlaybackSkips>()

    private data class PlaybackSkipsCacheKey(
        val serverUrl: String,
        val username: String?,
        val chapterId: Int,
    )

    private data class CachedPlaybackSkips(
        val etag: String?,
        val skips: ChapterSkips,
    )

    /**
     * The last stats payload seen for each `weeks` value, with the `ETag` that answered it.
     *
     * In memory only: these are lifetime figures that move every time anything is played, so a
     * copy surviving a process restart would be stale far more often than it would be useful.
     */
    private val listeningStatsCache = HashMap<Int, CachedListeningStats>()
    private var listeningStatsOwner: StatsSessionKey? = null
    private var listeningStatsGeneration = 0L

    private data class StatsSessionKey(
        val serverUrl: String,
        val username: String?,
        val token: String,
    )

    /**
     * Last-seen feeds and bookmarks, so a screen can paint them at once and refresh behind them.
     * In memory, and keyed by the session (server, user, token) that fetched them: a response that
     * lands after a sign-out can never be read back by the next account.
     */
    private val peekCache = HashMap<String, Any>()

    private fun SessionState.cacheKey(what: String) = "$serverUrl|$username|$token|$what"

    /** Bumped by every drop, so a response that was in flight across one cannot be cached. */
    private var peekGeneration = 0L

    private fun dropPeeked(prefix: String) = synchronized(peekCache) {
        peekGeneration++
        peekCache.keys.removeAll { it.substringAfterLast('|').startsWith(prefix) }
    }

    private fun peekGeneration() = synchronized(peekCache) { peekGeneration }

    private fun putPeeked(key: String, value: Any, generation: Long) = synchronized(peekCache) {
        if (generation == peekGeneration) peekCache[key] = value
    }

    private fun invalidateListeningStats() = synchronized(listeningStatsCache) {
        synchronized(peekCache) {
            peekGeneration++
            peekCache.clear()
        }
        listeningStatsCache.clear()
        listeningStatsOwner = null
        listeningStatsGeneration++
    }

    private data class CachedListeningStats(
        val etag: String?,
        val response: ListeningStatsResponse,
    )

    private val _currentCapabilities = MutableStateFlow(ServerCapabilities.Baseline)

    /**
     * What the signed-in server supports. Optional UI observes this and stays hidden at the
     * baseline, which is also what an older or unreachable server resolves to.
     */
    val currentCapabilities: StateFlow<ServerCapabilities> = _currentCapabilities.asStateFlow()

    private val _currentCapabilitiesResolved = MutableStateFlow(false)
    val currentCapabilitiesResolved: StateFlow<Boolean> = _currentCapabilitiesResolved.asStateFlow()

    private val _sessionEnd = MutableStateFlow<SessionEnd?>(null)
    private val sessionMutation = Mutex()

    /**
     * Why the stored token was dropped, or null while the session is still usable.
     *
     * Set once an authenticated call — or an audio request, via [endSession] — came back 401, so the
     * login screen can say why it is being shown rather than appearing out of nowhere. Cleared by a
     * successful [login].
     */
    val sessionEnd: StateFlow<SessionEnd?> = _sessionEnd.asStateFlow()

    suspend fun login(
        baseUrl: String,
        username: String,
        password: String,
        deviceName: String,
        totpCode: String? = null,
    ): LoginResult = withContext(Dispatchers.IO) {
        try {
            // Inside the try: normalizeBaseUrl throws on a missing http:// or https://
            // scheme, and that is a user-correctable typo, not a crash.
            val normalized = normalizeBaseUrl(baseUrl)
            CrashReporter.rememberServer(normalized)
            val response = api(normalized).login(
                LoginRequest(
                    username = username.trim(),
                    password = password,
                    deviceName = deviceName.trim().ifBlank { "Android" },
                    totpCode = totpCode?.trim()?.ifBlank { null },
                ),
            )
            sessionMutation.withLock {
                coroutineContext.ensureActive()
                tokenStore.saveLogin(normalized, response)
                invalidateListeningStats()
                _sessionEnd.value = null
                _currentCapabilitiesResolved.value = false
                onSignedIn(tokenStore.current())
            }
            LoginResult.Success
        } catch (e: CancellationException) {
            // Cancellation is not a failed login; reporting it as one would break structured
            // concurrency for any caller whose scope outlives the login screen.
            throw e
        } catch (e: HttpException) {
            val body = e.response()?.errorBody()?.string()
            if (e.code() == 401 && body?.contains("totp_required") == true) {
                LoginResult.TotpRequired
            } else {
                // A 502 from a proxy or a 404 from a wrong path is not a wrong password, and
                // saying so sends people to reset a password that was fine.
                val detail = detailMessage(body)
                when {
                    e.code() == 429 -> {
                        val seconds = e.response()?.headers()?.get("Retry-After")?.trim()
                            ?.toLongOrNull()?.takeIf { it > 0 }
                        val reason = (detail ?: "Too many sign-in attempts").trimEnd('.', ' ')
                        val retry = seconds?.let { "Try again in ${waitDescription(it)}." } ?: "Try again later."
                        LoginResult.Failure("$reason. $retry")
                    }
                    e.code() == 401 -> LoginResult.Failure(
                        detail ?: "Invalid username or password", field = LoginField.Password,
                    )
                    detail != null -> LoginResult.Failure(detail)
                    e.code() == 403 -> LoginResult.Failure("Invalid username or password")
                    else -> LoginResult.Failure(plainLanguageForStatus(e.code()), "HTTP ${e.code()}")
                }
            }
        } catch (e: Exception) {
            val described = e.toUserFacingError("Login failed")
            LoginResult.Failure(
                described.message, described.details,
                field = if (e is IllegalArgumentException) LoginField.Address else null,
            )
        }
    }

    /**
     * Drop the session because the server refused the credential.
     *
     * Public because the audio path reaches the same conclusion from somewhere this class cannot
     * see: a 401 on a `/audio/...` request means exactly what a 401 on an API call means, and both
     * should land on the same login screen with the same explanation. See
     * [dk.perspektiva.ttsroad.media.TtsRoadMediaService].
     */
    suspend fun endSession(end: SessionEnd) = withContext(Dispatchers.IO) {
        sessionMutation.withLock { clearEndedSession(end) }
    }

    suspend fun endSessionIfCurrent(
        serverUrl: String,
        authorizationHeader: String,
        end: SessionEnd,
    ): Boolean = withContext(Dispatchers.IO) {
        sessionMutation.withLock {
            val current = tokenStore.current()
            if (!current.isLoggedIn || normalizeBaseUrl(current.serverUrl) != normalizeBaseUrl(serverUrl) ||
                current.authorizationHeader != authorizationHeader
            ) {
                return@withLock false
            }
            clearEndedSession(end)
            true
        }
    }

    /** The session API calls are currently made as. */
    suspend fun currentSession(): SessionState = tokenStore.current()

    /** Serialize the final offline metadata write with sign-in, expiry and sign-out. The poll
     * fetches and prepares everything first. This block only touches local storage. */
    internal suspend fun saveDownloadedBookMetadataIfCurrent(owner: SessionState, write: () -> Unit) {
        sessionMutation.withLock {
            if (owner.isLoggedIn && owner.isSameSession(currentSession())) write()
        }
    }

    private suspend fun clearEndedSession(end: SessionEnd) {
        tokenStore.clearToken()
        invalidateListeningStats()
        invalidateReader()
        onSessionExpired()
        _currentCapabilitiesResolved.value = false
        _sessionEnd.value = end
    }

    /**
     * Revoke the token on the server, then forget it here.
     *
     * The local sign-out always happens. Answers whether the server confirmed it (#480): an offline
     * sign-out leaves the token valid on the server until it ages out, and the user should hear
     * that rather than believe the device is cut off. A 401 counts as revoked — the server already
     * refuses the token. When the revoke fails, [sessionEnd] carries the explanation to the login
     * screen, which is the screen the user lands on.
     */
    suspend fun logout(): Boolean = withContext(Dispatchers.IO) {
        val session = tokenStore.current()
        val revoked = !session.isLoggedIn || try {
            api(session.serverUrl, session).logout().revoked
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e is HttpException && e.code() == 401
        }
        withContext(NonCancellable) {
            sessionMutation.withLock {
                tokenStore.clearToken()
                invalidateListeningStats()
                // Discovery is per server, and the next sign-in may be a different one. Leaving the old
                // flags in place would show read-along or device management on a server without them.
                forgetCapabilities(session.serverUrl)
                _currentCapabilities.value = ServerCapabilities.Baseline
                _currentCapabilitiesResolved.value = false
                // Chapter text is account-visible content, and chapter ids are only unique per server, so a
                // cached read-along must never outlive the session that fetched it.
                invalidateReader()
                synchronized(playbackSkipsCache) { playbackSkipsCache.clear() }
                onSessionCleared()
                _sessionEnd.value = if (revoked) null else NotRevokedSessionEnd
            }
        }
        revoked
    }

    /**
     * Ask [baseUrl] which optional features it supports.
     *
     * Never throws. Discovery is a convenience, not a gate on signing in: a server that 404s (too
     * old to have the endpoint) and a server that cannot be reached at all both resolve to
     * [ServerCapabilities.Baseline] so the baseline login, library and playback flow is untouched.
     *
     * A definitive 404 is cached — that server will not grow the endpoint under us — but a transient
     * failure is not, and leaves any previously discovered capabilities in place. Downgrading a
     * working server to baseline over one dropped request would make features flicker.
     */
    suspend fun capabilities(
        baseUrl: String,
        forceRefresh: Boolean = false,
    ): ServerCapabilities = withContext(Dispatchers.IO) {
        val normalized = runCatching { normalizeBaseUrl(baseUrl) }.getOrNull()
            ?: return@withContext ServerCapabilities.Baseline
        val cached = synchronized(capabilityCache) { capabilityCache[normalized] }
        if (!forceRefresh && cached != null && clock() - cached.fetchedAtMillis < CapabilityTtlMillis) {
            return@withContext cached.value
        }
        try {
            val discovered = ServerCapabilities.from(api(normalized).capabilities())
            synchronized(capabilityCache) {
                capabilityCache[normalized] = CachedCapabilities(discovered, clock())
            }
            discovered
        } catch (e: HttpException) {
            if (e.code() == 404) {
                synchronized(capabilityCache) {
                    capabilityCache[normalized] =
                        CachedCapabilities(ServerCapabilities.Baseline, clock())
                }
                ServerCapabilities.Baseline
            } else {
                cached?.value ?: ServerCapabilities.Baseline
            }
        } catch (_: Exception) {
            cached?.value ?: ServerCapabilities.Baseline
        }
    }

    /**
     * Re-ask the signed-in server what it supports and publish the answer to [currentCapabilities].
     *
     * Called after login before the library loads, so optional UI is gated by the time there is
     * anything to gate. Signed out, it resets to the baseline rather than leaving the previous
     * account's flags standing.
     */
    suspend fun refreshCurrentCapabilities(forceRefresh: Boolean = false): ServerCapabilities {
        val session = tokenStore.current()
        if (!session.isLoggedIn) {
            _currentCapabilities.value = ServerCapabilities.Baseline
            _currentCapabilitiesResolved.value = false
            return ServerCapabilities.Baseline
        }
        val fetched = capabilities(session.serverUrl, forceRefresh)
        val current = tokenStore.current()
        if (!current.isSameSession(session)) return fetched
        // A cache entry exists only after a successful response or a definitive old-server 404.
        // A transient failure with no earlier answer returns Baseline too, but stays unresolved:
        // treating that provisional value as proof of a shared catalogue could destroy a saved
        // filter whose source exists only outside the followed shelf.
        val resolved = cachedCapabilities(session.serverUrl)
        return (resolved ?: fetched).also {
            _currentCapabilities.value = it.copy(discoveryBaseUrl = session.serverUrl)
            _currentCapabilitiesResolved.value = resolved != null
        }
    }

    private val discoveryRetry = Mutex()

    /** The car can start without the phone UI. Join any ongoing discovery on this path. */
    internal suspend fun ensureCurrentCapabilities(): Unit = discoveryRetry.withLock {
        val session = tokenStore.current()
        if (session.isLoggedIn &&
            (!_currentCapabilitiesResolved.value || _currentCapabilities.value.discoveryBaseUrl != session.serverUrl)
        ) refreshCurrentCapabilities()
    }

    /** Recover optional controls and pending reader pins after starting offline. A resolved
     * 404 is authoritative. Registration, validation and a manual reload can all signal
     * the same reconnect, so allow just one probe to run at a time. */
    internal suspend fun recoverDiscovery(): Boolean {
        if (_currentCapabilitiesResolved.value || !discoveryRetry.tryLock()) return false
        try {
            val url = _currentCapabilities.value.discoveryBaseUrl ?: return false
            val session = tokenStore.current()
            if (!session.isLoggedIn || url != session.serverUrl || _currentCapabilitiesResolved.value) return false
            refreshCurrentCapabilities()
            return _currentCapabilitiesResolved.value && session.isSameSession(tokenStore.current())
        } finally {
            discoveryRetry.unlock()
        }
    }

    /**
     * The cached answer for [baseUrl], whatever this call's own request returned. Two discoveries
     * of one server can overlap — the UI's refresh and an owner-progress flush, say — and when one
     * succeeds while the other fails transiently, the failure's provisional Baseline must not be
     * reported as resolved: on a `batch_progress` server it would send stamped progress down the
     * unordered legacy endpoint.
     */
    private fun cachedCapabilities(baseUrl: String): ServerCapabilities? {
        val normalized = runCatching { normalizeBaseUrl(baseUrl) }.getOrNull() ?: return null
        return synchronized(capabilityCache) { capabilityCache[normalized]?.value }
    }

    /**
     * What [baseUrl] supports, but only once that is actually known: a successful discovery or a
     * definitive old-server 404, fresh or cached. Null while it is unresolved (a transient failure
     * with no earlier answer), which callers must treat as "do not decide yet" rather than as the
     * baseline — unlike [currentCapabilities], this never answers with another server's flags or
     * with the placeholder published before discovery for a new session has finished.
     */
    suspend fun resolvedCapabilitiesFor(baseUrl: String): ServerCapabilities? {
        val normalized = runCatching { normalizeBaseUrl(baseUrl) }.getOrNull() ?: return null
        capabilities(normalized)
        return cachedCapabilities(normalized)
    }

    /** Drop discovered capabilities for [baseUrl], so the next call re-asks. Used on sign-out. */
    fun forgetCapabilities(baseUrl: String) {
        val normalized = runCatching { normalizeBaseUrl(baseUrl) }.getOrNull() ?: return
        synchronized(capabilityCache) { capabilityCache.remove(normalized) }
    }

    /**
     * Check [address] as another address of the signed-in server and, if it passes, save it or put
     * it in use according to [action] — without signing out (#372).
     *
     * The order of the checks is the security property, so it is spelled out:
     *
     * 1. **Identity, without the token.** `/api/mobile/capabilities` at [address] is unauthenticated;
     *    the server it names must be the session's. When the session knows the server's random
     *    `instance_id` (#437), that is what is compared, and the candidate must report the same one;
     *    otherwise its `base_url` must match the recorded identity, which is refused outright when it
     *    is a placeholder every unconfigured install shares. For a session signed in before either
     *    was recorded, the address in use's own (unauthenticated) answer stands in. A different
     *    server, a server that does not say, a 404 or no answer all stop here, and the token has
     *    gone nowhere.
     *
     *    Then, when the candidate advertises `session_proof` and the session has a `device_id`, it
     *    is challenged with a fresh nonce and must return the HMAC only a server holding this
     *    session can compute, under the same `instance_id`. A wrong proof, a 429 or any failure
     *    stops here too, still without the token. See [SessionProof].
     * 2. **Account, with the token.** Only then is `/api/mobile/me` called at [address] with the
     *    session's credential — sent by the same per-origin interceptor as every other call, tagged
     *    for that one origin, so a redirect elsewhere still carries nothing. It must answer as the
     *    same account. A 401 here is not the session ending: the address in use never refused it.
     * 3. **Commit, if nothing moved.** The address is stored only if the session is still the one
     *    that was checked; a sign-out or another sign-in during the check wins.
     *
     * Nothing about the address in use changes on any refusal.
     */
    suspend fun verifyServerAddress(
        address: String,
        action: ServerAddressAction,
    ): ServerAddressResult = withContext(Dispatchers.IO) {
        val session = tokenStore.current()
        if (!session.isLoggedIn) return@withContext ServerAddressResult.Refused("Sign in first.")
        val candidate = try {
            normalizeBaseUrl(address)
        } catch (e: IllegalArgumentException) {
            return@withContext ServerAddressResult.Refused(e.message ?: "That is not a server address.")
        }
        if (sameServerAddress(candidate, session.serverUrl)) {
            return@withContext ServerAddressResult.Refused("That is the address already in use.")
        }

        // What the session knows about its server. Recorded at sign-in; for a session from before
        // that, the address in use's last discovery answer (unauthenticated, already cached, so no
        // request) fills the gap — and only when neither is known is the address in use asked now.
        var inUse = cachedCapabilities(session.serverUrl)
        var expectedInstance = session.serverInstanceId ?: inUse?.serverInstanceId
        var expectedBase = session.serverIdentity ?: DownloadCacheKeys.serverIdentity(inUse?.serverBaseUrl)
        if (expectedInstance == null && expectedBase == null) {
            inUse = try {
                ServerCapabilities.from(api(session.serverUrl).capabilities())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            expectedInstance = inUse?.serverInstanceId
            expectedBase = DownloadCacheKeys.serverIdentity(inUse?.serverBaseUrl)
        }
        if (expectedInstance == null && expectedBase == null) {
            return@withContext ServerAddressResult.Refused(
                "The server in use did not say which server it is, so another address cannot be " +
                    "checked against it. Connect over the current address and try again; if this keeps " +
                    "happening, the server is too old to support more than one address.",
            )
        }
        if (expectedInstance == null && isPlaceholderIdentity(expectedBase)) {
            // The backend's default BASE_URL is http://localhost:8787, and every instance left on
            // it reports the same identity: matching it would prove nothing, so the token stays.
            // An instance id (#437) does not have this problem, which is why this is only reached
            // on the base_url path.
            return@withContext ServerAddressResult.Refused(
                "This server identifies itself as $expectedBase, which every server left on default " +
                    "settings shares, so another address cannot be confirmed as this one. Set BASE_URL " +
                    "on the server to its real address, then try again. Your sign-in was not sent anywhere.",
            )
        }

        val offered = try {
            ServerCapabilities.from(api(candidate).capabilities())
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            return@withContext ServerAddressResult.Refused(
                if (e.code() == 404) {
                    "That address does not answer as a TTSRoad server new enough to identify itself. " +
                        "Your sign-in was not sent there."
                } else {
                    "${plainLanguageForStatus(e.code())} Your sign-in was not sent there."
                },
            )
        } catch (e: Exception) {
            val described = e.toUserFacingError("Could not reach that address")
            return@withContext ServerAddressResult.Refused("${described.message} Your sign-in was not sent there.", details = described.details)
        }
        val reportedInstance = offered.serverInstanceId
        val reportedBase = DownloadCacheKeys.serverIdentity(offered.serverBaseUrl)
        val sameIdentity = if (expectedInstance != null) {
            // Not "fall back to base_url when the candidate leaves instance_id out": the same server
            // reports the same id on every address, so an answer without one is not it — and an
            // impostor could otherwise opt out of the stronger check by omitting a field.
            reportedInstance == expectedInstance
        } else {
            reportedBase == expectedBase
        }
        if (!sameIdentity) {
            val said = if (expectedInstance != null) reportedInstance else reportedBase
            return@withContext ServerAddressResult.Refused(
                if (said == null) {
                    "That address does not say which server it is, so it cannot be confirmed as this " +
                        "one. Your sign-in was not sent there."
                } else {
                    "That address is a different server. Your sign-in was not sent there."
                },
            )
        }

        // Proof of the session, still without the token (#437). An instance id is public — anything
        // at the typed address can repeat it — but only the server holding this session can answer
        // the challenge. A session with no device id (signed in before it was kept, or on a server
        // that never sent one) cannot ask, and stops at the identity comparison above.
        val deviceId = session.deviceId
        if (deviceId != null) {
            if (!offered.sessionProof && (expectedInstance != null || inUse?.sessionProof == true)) {
                // Same server, same features on every address: one that stops offering the proof
                // when asked from elsewhere is not it. A server with an instance id offers the
                // proof (both arrived in 1.5.7), so that alone is enough to insist — on a cold
                // start away from home nothing about the address in use has been cached to say so.
                return@withContext ServerAddressResult.Refused(
                    "That address does not offer the check this server offers, so it cannot be " +
                        "confirmed as this one. Your sign-in was not sent there.",
                )
            }
            if (offered.sessionProof) {
                proveSession(candidate, deviceId, session.token.orEmpty(), expectedInstance ?: reportedInstance)
                    ?.let { return@withContext it }
            }
        }

        val me = try {
            api(candidate, session.copy(serverUrl = candidate)).me()
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            return@withContext ServerAddressResult.Refused(
                if (e.code() == 401 || e.code() == 403) {
                    "That address answered as this server but did not accept this sign-in. " +
                        "Nothing was changed."
                } else {
                    plainLanguageForStatus(e.code())
                },
                tokenSent = true,
            )
        } catch (e: Exception) {
            val described = e.toUserFacingError("Could not reach that address")
            return@withContext ServerAddressResult.Refused(described.message, tokenSent = true, details = described.details)
        }
        if (me.user.username != session.username || (session.userId != null && me.user.id != session.userId)) {
            return@withContext ServerAddressResult.Refused(
                "That address knows this sign-in as a different account. Nothing was changed.",
                tokenSent = true,
            )
        }

        val stored = sessionMutation.withLock {
            when (action) {
                ServerAddressAction.Remember -> tokenStore.rememberAddress(session, candidate, expectedBase, expectedInstance ?: reportedInstance)
                ServerAddressAction.Use -> tokenStore.useAddress(session, candidate, expectedBase, expectedInstance ?: reportedInstance).also { switched ->
                    if (switched) {
                        // Per-address caches: the stats and read-along owners include the address,
                        // and discovery is per address. The next refresh re-asks the new one.
                        invalidateListeningStats()
                        _currentCapabilitiesResolved.value = false
                    }
                }
            }
        }
        if (!stored) {
            return@withContext ServerAddressResult.Refused(
                "You signed out or in while the address was being checked. Nothing was changed.",
                tokenSent = true,
            )
        }
        if (action == ServerAddressAction.Use) refreshCurrentCapabilities(forceRefresh = true)
        ServerAddressResult.Done
    }

    /**
     * Challenge [candidate] to prove it holds the session [deviceId] names, without sending
     * [token] (#437). Null when it did; otherwise the refusal to return, with the token unsent.
     *
     * The request goes through the unauthenticated service and carries [NoAuthHeader], so no
     * `Authorization` header can reach it. The answer must carry both the right HMAC for a nonce
     * chosen here and now — so a recorded answer is worth nothing — and [expectedInstance].
     */
    private suspend fun proveSession(
        candidate: String,
        deviceId: Int,
        token: String,
        expectedInstance: String?,
    ): ServerAddressResult.Refused? {
        val nonce = SessionProof.newNonce()
        val answer = try {
            api(candidate).sessionProof(SessionProofRequest(deviceId, SessionProof.encodeNonce(nonce)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            return ServerAddressResult.Refused(
                if (e.code() == 429) {
                    val wait = e.response()?.headers()?.get("Retry-After")?.trim()?.toLongOrNull()
                    "That address is limiting how often it can be checked. " +
                        (wait?.let { "Try again in ${waitDescription(it)}. " } ?: "Try again later. ") +
                        "Your sign-in was not sent there."
                } else {
                    "${plainLanguageForStatus(e.code())} Your sign-in was not sent there."
                },
            )
        } catch (e: Exception) {
            val described = e.toUserFacingError("Could not reach that address")
            return ServerAddressResult.Refused("${described.message} Your sign-in was not sent there.", details = described.details)
        }
        val provedInstance = normalizeInstanceId(answer.instanceId)
        if (!SessionProof.matches(token, nonce, answer.proof) ||
            provedInstance == null ||
            (expectedInstance != null && provedInstance != expectedInstance)
        ) {
            // A wrong proof means "not this server, or this session is no longer alive there" — the
            // server answers an unknown or revoked device the same way, by design. Either way the
            // token has no business going there.
            return ServerAddressResult.Refused(
                "That address could not prove it holds this sign-in, so it was not sent there.",
            )
        }
        return null
    }

    private fun waitDescription(seconds: Long): String = when {
        seconds <= 1 -> "1 second"
        seconds <= 90 -> "$seconds seconds"
        else -> "${(seconds - 1) / 60 + 1} minutes"
    }

    /** Forget a saved address of this server. The address in use cannot be forgotten this way. */
    suspend fun forgetServerAddress(address: String) = withContext(Dispatchers.IO) {
        tokenStore.forgetAddress(address)
    }

    /**
     * The caller's shelf, or the whole catalogue with [scope] = [LibraryScopeAll].
     *
     * The parameter is always sent. A server without per-user libraries ignores it and answers the
     * shared list either way, and the response says which scope it actually applied.
     */
    suspend fun library(
        scope: String = LibraryScopeFollowed,
        updatedSince: String? = null,
        asSession: SessionState? = null,
    ): LibraryResponse = withOwnedApi(asSession) { it.library(scope, updatedSince) }

    /**
     * Publish one catalogue for one listener. A stop can change without a fiction row changing,
     * so pair even an empty delta with fresh endings. Never cache the unfiltered intermediate result.
     */
    internal suspend fun browseLibrary(current: LibraryResponse?, cursor: String?): LibraryResponse =
        withContext(Dispatchers.IO) {
            authorizedWithSession { api, owner ->
                val capabilities = _currentCapabilities.value
                val update = api.library(LibraryScopeAll, cursor.takeIf { capabilities.deltaSync })
                val catalogue = if (current == null) update else mergeLibraryDelta(current, update)
                val endings = api.browseEndings(catalogue.fictions, capabilities, moshi)
                check(owner.isSameSession(currentSession())) { "Sign-in changed. Reload your books." }
                // A stop between the two requests can leave the older library row followed.
                val stopped = endings.orEmpty().keys
                if (stopped.isEmpty() || catalogue.fictions.none { it.following && it.id in stopped }) {
                    catalogue.copy(browseEndings = endings)
                } else {
                    catalogue.copy(
                        browseEndings = endings,
                        followingIds = catalogue.followingIds - stopped,
                        fictions = catalogue.fictions.map {
                            if (it.following && it.id in stopped) it.copy(following = false) else it
                        },
                    )
                }
            }
        }

    suspend fun exportEbook(fictionId: Int): EbookExportResult {
        if (!_currentCapabilities.value.ebookExport) return EbookExportResult.Unsupported
        val response = withAuthorizedApi {
            it.exportEbook(fictionId).also { response ->
                if (response.code() == 401) throw HttpException(response)
            }
        }
        if (response.isSuccessful) {
            val body = response.body()
                ?: return EbookExportResult.Refused("The server returned an empty EPUB.")
            return EbookExportResult.Ready(
                body = body,
                filename = response.headers()["Content-Disposition"]?.attachmentFilename(),
            )
        }
        val message = response.errorBody().use { errorBody ->
            detailMessage(errorBody?.string())
        } ?: when (response.code()) {
            404 -> "Book not found."
            else -> "Export failed (HTTP ${response.code()})."
        }
        return EbookExportResult.Refused(message)
    }

    /** Ask whether anything moved before spending requests on sparse payloads. */
    suspend fun deltaSync(updatedSince: String): DeltaSyncResponse? {
        if (!_currentCapabilities.value.deltaSync) return null
        return withAuthorizedApi { it.deltaSync(updatedSince) }
    }

    /**
     * Follow or unfollow a fiction. Answers the resulting state, or null when the server has no
     * per-user libraries and the control should not have been offered.
     *
     * A 404 means the fiction is gone from the server — not a failure to report as one, but it
     * cannot be followed either, so the caller is told what is true: it is not followed.
     */
    suspend fun setFollowing(fictionId: Int, following: Boolean, owner: SessionState? = null): Boolean? {
        if (!_currentCapabilities.value.follows) return null
        return try {
            val result = withOwnedApi(owner) {
                if (following) it.followFiction(fictionId) else it.unfollowFiction(fictionId)
            }
            check(result.fictionId == fictionId) { "The server did not confirm the shelf change for this book." }
            result.following
        } catch (e: HttpException) {
            if (e.code() == 404) false else throw e
        }
    }

    // Stopping a book (#573): DNF, Never again and Pick back up. Null from any of these means this
    // server cannot do it at all (older than 1.8.0, or without Hunt), which the screen never offers.
    // A *failure* throws — these are buttons the listener pressed and is waiting to hear about.

    /** DNF or Never again for this account, as [choice] says, with its admin switch if it has one. */
    suspend fun stopBook(
        fictionId: Int,
        choice: EndingChoice,
        owner: SessionState? = null,
    ): FictionEndingResponse? {
        if (!_currentCapabilities.value.canStopBooks) return null
        return withOwnedApi(owner) { api ->
            val response = when (choice.ending) {
                BookEnding.Dnf -> api.dnfFiction(fictionId, choice.request)
                BookEnding.NeverAgain -> api.neverAgainFiction(fictionId, choice.request)
            }
            check(response.fictionId == fictionId) { "Could not verify the book that was stopped." }
            response
        }
    }

    suspend fun libraryEndings(): LibraryEndings? =
        if (_currentCapabilities.value.libraryEndings) withAuthorizedApi { it.libraryEndings() } else null

    /** Undo either ending: back on the shelf, status listening. [resumeDownloads] is admin-only. */
    suspend fun pickUpBook(
        fictionId: Int,
        resumeDownloads: Boolean = false,
        owner: SessionState? = null,
    ): FictionEndingResponse? {
        if (!_currentCapabilities.value.canStopBooks && !_currentCapabilities.value.libraryEndings) return null
        val result = withOwnedApi(owner) { api ->
            api.pickUpFiction(fictionId, FictionEndingRequest(resumeDownloads = resumeDownloads))
        }
        check(result.fictionId == fictionId && result.following && !result.removed) {
            "The server did not confirm that this book is on your shelf."
        }
        return result
    }

    /**
     * This account's Hunt memory of one book, or null when it has none (or the server keeps none).
     *
     * Read for a book the listener does not follow, to say whether they stopped it. A failure throws,
     * so the caller can tell "no memory" from "could not ask".
     */
    suspend fun huntMemory(fictionId: Int): HuntMemory? {
        if (!_currentCapabilities.value.canStopBooks) return null
        return withAuthorizedApi { api ->
            val response = api.huntMemoryForFiction(fictionId)
            // Thrown inside the call, so a 401 still ends the session as every other one does.
            if (!response.isSuccessful) throw HttpException(response)
            response.body()
        }
    }

    /**
     * This account's memory of the book at [url], or null: none, a server that cannot say, or a
     * lookup that failed.
     *
     * The add form asks this as a courtesy before it adds anything, and a lookup that fails must
     * never stop the add — so everything but a dead session (401) and cancellation answers null.
     */
    suspend fun knownBook(url: String, owner: SessionState? = null): KnownBook? {
        if (!_currentCapabilities.value.canCheckKnownBooks) return null
        val address = url.trim()
        // The route refuses anything longer with a 422; nothing that long names a book.
        if (address.isEmpty() || address.length > MaxKnownBookUrlLength) return null
        return try {
            withOwnedApi(owner) { api ->
                val response = api.knownBook(address)
                if (response.code() == 401) throw HttpException(response)
                if (response.isSuccessful) response.body() else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() == 401) throw e
            null
        } catch (_: Exception) {
            // Unreachable, unreadable or refused: the add goes ahead without the warning.
            null
        }
    }

    suspend fun fictionNotificationSettings(fictionId: Int): FictionNotificationSettingsResult {
        if (!_currentCapabilities.value.backlogNotifications) {
            return FictionNotificationSettingsResult.Unsupported
        }
        return notificationSettingsResult {
            withAuthorizedApi { it.fictionNotificationSettings(fictionId) }
        }
    }

    suspend fun updateFictionNotificationSettings(
        fictionId: Int,
        request: FictionNotificationSettingsRequest,
    ): FictionNotificationSettingsResult {
        if (!_currentCapabilities.value.backlogNotifications) {
            return FictionNotificationSettingsResult.Unsupported
        }
        return notificationSettingsResult {
            withAuthorizedApi { it.updateFictionNotificationSettings(fictionId, request) }
        }
    }

    private suspend fun notificationSettingsResult(
        request: suspend () -> FictionNotificationSettings,
    ): FictionNotificationSettingsResult = try {
        FictionNotificationSettingsResult.Loaded(request())
    } catch (e: HttpException) {
        if (e.code() == 401) throw e
        FictionNotificationSettingsResult.Refused(
            detailMessage(e.response()?.errorBody()?.string())
                ?: "The server would not load chapter notification settings.",
        )
    } catch (_: IOException) {
        FictionNotificationSettingsResult.Refused(
            "Could not reach the server. Check your connection and try again.",
        )
    }

    /**
     * Empty this account's shelf, answering how many follows went, or null when this server has no
     * such route and the control should not have been offered.
     *
     * Gated on `bulkUnfollow` rather than on `follows` for the reason the flag exists: a server can
     * have follow and unfollow and still not have this one call.
     *
     * A failure is *not* swallowed. The user confirmed a destructive action against a stated count
     * and is waiting to hear whether it happened; answering 0 to a call that failed would read as
     * "there was nothing to remove", which is the opposite of what went wrong.
     */
    suspend fun unfollowAllFictions(): Int? {
        if (!_currentCapabilities.value.bulkUnfollow) return null
        return withAuthorizedApi { it.unfollowAllFictions() }.removed
    }

    /**
     * Track a new fiction, or report why the server would not.
     *
     * Unlike most of this class, a failure here is *not* swallowed: the user typed something and is
     * waiting to hear whether it worked, so the server's own explanation — which URLs it accepts, or
     * that this fiction is already tracked — is the whole value of the response. [FictionAddResult]
     * carries that message rather than throwing, because none of these are exceptional conditions.
     *
     * Adding is admin-only server-side. The UI hides the control for a non-admin account, so a
     * [FictionAddResult.Refused] here means the session lost admin since it signed in.
     *
     * [options] carries everything the endpoint accepts besides the URL, and passing it is not
     * cosmetic: with no `sync_limit` the server converts the *entire* backlog, so every fiction
     * this app added used to queue every chapter it had. See [AddFictionOptions].
     */
    suspend fun addFiction(
        url: String,
        options: AddFictionOptions = AddFictionOptions(),
        owner: SessionState? = null,
    ): FictionAddResult {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return FictionAddResult.Refused("Paste a book URL or Royal Road link first.")
        if (!_currentCapabilities.value.fictionManagement) {
            return FictionAddResult.Unsupported
        }
        return try {
            // The switch is hidden on a server without `import_scan`, but the remembered choice
            // is not — it was made against whichever server was signed in at the time. Cleared
            // here so the field is never sent where it would be silently ignored.
            val sendable = options.copy(
                stripRepeatedSections = options.stripRepeatedSections && _currentCapabilities.value.importScan,
            )
            val added = withOwnedApi(owner) { it.addFiction(sendable.toRequest(trimmed)) }
            FictionAddResult.Added(added.fiction)
        } catch (e: HttpException) {
            if (e.code() == 401) throw e
            FictionAddResult.Refused(
                detailMessage(e.response()?.errorBody()?.string())
                    ?: "The server would not add that book.",
            )
        }
    }

    /**
     * Import a book that is already on the phone.
     *
     * The interesting half is what happens *before* the request. `/api/mobile/capabilities`
     * publishes `max_epub_bytes` so that a client can refuse an oversized file itself, and this is
     * where that promise is kept: a book past the ceiling never reaches the wire, because the
     * alternative is spending a hundred megabytes of someone's data allowance to be told 413.
     * [epubRejectionReason] applies the server's own two rules — the name has to end in `.epub`,
     * the file has to fit — against the limit this server actually advertised.
     *
     * The bytes are streamed off the content provider rather than read into memory first; see
     * [PickedEpub.Ready]. Nothing here holds the book.
     *
     * Gated on `epub_upload`, not on `fiction_management`: the server treats "accepts files" as a
     * separate thing to advertise, and a 404 here means this server is one that does not.
     */
    suspend fun uploadEpub(
        book: PickedEpub.Ready,
        /** Read the whole book for repeated sections before narrating it. Needs `import_scan`. */
        stripRepeatedSections: Boolean = false,
        owner: SessionState? = null,
    ): FictionAddResult {
        val capabilities = _currentCapabilities.value
        if (!capabilities.epubUpload) return FictionAddResult.Unsupported
        epubRejectionReason(book.filename, book.sizeBytes, capabilities.effectiveMaxEpubBytes)
            ?.let { return FictionAddResult.Refused(it) }
        val part = MultipartBody.Part.createFormData(
            // The server looks for a part with exactly this name; anything else is a 422.
            "file",
            book.filename,
            book.requestBody(),
        )
        val stripPart = if (stripRepeatedSections && capabilities.importScan) {
            MultipartBody.Part.createFormData("strip_repeated_sections", "true")
        } else {
            null
        }
        return try {
            FictionAddResult.Added(withOwnedApi(owner) { it.uploadEpub(part, stripPart) }.fiction)
        } catch (e: HttpException) {
            when (e.code()) {
                401 -> throw e
                404 -> FictionAddResult.Unsupported
                else -> FictionAddResult.Refused(
                    // 409 is the one worth reading: "This EPUB has already been uploaded" is the
                    // server recognising the file by content hash, which is a useful thing to be
                    // told and not a failure to retry.
                    detailMessage(e.response()?.errorBody()?.string())
                        ?: "The server would not accept that book.",
                )
            }
        }
    }

    /**
     * How far the server has got with reading a book before narrating it, or null when there is
     * nothing to say: the server cannot answer, the fiction is gone, or the request failed.
     *
     * Null is never "finished". The caller already knows the scan is pending from the fiction
     * payload and keeps its note up; this only fills in the numbers. A 401 is rethrown like
     * everywhere else, so an expired session ends the session rather than a progress line.
     */
    suspend fun importScanProgress(fictionId: Int): ImportScanResponse? {
        if (fictionId <= 0 || !_currentCapabilities.value.importScan) return null
        return try {
            withAuthorizedApi { it.importScan(fictionId) }.takeIf { it.fictionId == fictionId }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() == 401) throw e
            null
        } catch (_: Exception) {
            // Offline, or a body this build cannot read. Either way: no numbers this time.
            null
        }
    }

    /** Every chapter page carries the complete current book. Never cache this one-row slice. */
    internal suspend fun fictionForEdit(fictionId: Int, owner: SessionState): FictionSummary =
        withOwnedApi(owner) { api ->
            val latest = api.chapters(fictionId, limit = 1).fiction
            check(latest.id == fictionId) { "Could not verify the current book. Try again." }
            latest
        }

    /**
     * Correct a fiction's metadata by hand, or hand a field back to the source.
     *
     * [changes] must carry only what actually changed — `fictionMetadataPatch` is where that is
     * decided — because the server marks every field a PATCH sets as hand-edited and stops
     * refreshing it. [FictionUpdateRequest.clearOverrides] is the reverse, and is deliberately a
     * field on the same request rather than a route of its own: it is the same edit, from the other
     * direction.
     *
     * Admin-only server-side. The editor is hidden for a non-admin account, so a [Refused] here
     * means the session lost admin since it signed in.
     */
    suspend fun updateFiction(
        fictionId: Int,
        changes: FictionUpdateRequest,
        owner: SessionState? = null,
    ): FictionEditResult {
        if (!_currentCapabilities.value.fictionManagement) return FictionEditResult.Unsupported
        return try {
            withOwnedApi(owner) { api ->
                FictionEditResult.Saved(api.updateFiction(fictionId, changes).fiction)
            }
        } catch (e: HttpException) {
            if (e.code() == 401) throw e
            FictionEditResult.Refused(
                detailMessage(e.response()?.errorBody()?.string())
                    ?: "The server would not save that change.",
            )
        }
    }

    /**
     * Replace the cover with an image from the device.
     *
     * The size and type are checked here as well as on the screen, because this is the last place
     * before the bytes leave the phone: the ceiling matches the server's, and a mobile connection is
     * the wrong place to discover a 413.
     *
     * [FictionEditResult.Unsupported] covers a 404, which on this route almost always means the
     * server predates cover uploads — the fiction was loaded a moment ago, and the PATCH route
     * shares its id space. The caller says so rather than reporting a failure the user can act on.
     */
    suspend fun uploadFictionCover(
        fictionId: Int,
        bytes: ByteArray,
        mimeType: String,
        filename: String = coverFilename(mimeType),
    ): FictionEditResult {
        if (!_currentCapabilities.value.fictionManagement) return FictionEditResult.Unsupported
        coverRejectionReason(mimeType, bytes.size.toLong())
            ?.let { return FictionEditResult.Refused(it) }
        val part = MultipartBody.Part.createFormData(
            // The server looks for a part with exactly this name; anything else is a 422.
            "file",
            filename,
            bytes.toRequestBody(mimeType.toMediaTypeOrNull()),
        )
        return try {
            FictionEditResult.Saved(
                withAuthorizedApi { it.uploadFictionCover(fictionId, part) }.fiction,
            )
        } catch (e: HttpException) {
            when (e.code()) {
                401 -> throw e
                404 -> FictionEditResult.Unsupported
                else -> FictionEditResult.Refused(
                    detailMessage(e.response()?.errorBody()?.string())
                        ?: "The server would not accept that image.",
                )
            }
        }
    }

    /** Older servers and an unavailable preview still need the full conditional warning. */
    internal suspend fun deletionPreview(fictionId: Int): FictionDeletionPreview? {
        val capabilities = _currentCapabilities.value
        if (fictionId <= 0 || (!capabilities.fictionManagement && !capabilities.canStopBooks)) return null
        return try {
            withAuthorizedApi { it.deletionPreview(fictionId) }.takeIf { it.fictionId == fictionId }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() == 401) throw e
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Delete a fiction, its chapters and its audio. True when it is gone.
     *
     * A 404 counts as gone: deleting something already deleted — from the browser, or a second tap
     * on a stale list — is the outcome the caller wanted. Null means this server has no fiction
     * management at all, which is a different answer from "the delete failed".
     */
    suspend fun deleteFiction(fictionId: Int, owner: SessionState? = null): Boolean? {
        if (!_currentCapabilities.value.fictionManagement) return null
        return try {
            val response = withOwnedApi(owner) { it.deleteFiction(fictionId) }
            response.deleted && response.fictionId == fictionId
        } catch (e: HttpException) {
            if (e.code() == 404) true else throw e
        }
    }

    suspend fun chapters(
        fictionId: Int,
        playableOnly: Boolean = false,
        includeExcluded: Boolean = false,
        updatedSince: String? = null,
        asSession: SessionState? = null,
    ): ChaptersResponse = withOwnedApi(asSession) {
        it.chapters(
            fictionId = fictionId,
            playableOnly = playableOnly,
            includeExcluded = includeExcluded,
            updatedSince = updatedSince,
        )
    }

    /**
     * What each converted chapter of [fictionId] currently hashes to, or null when this server
     * cannot answer.
     *
     * Null rather than an exception for both refusals — an older server without the capability, and
     * a request that failed — because the caller is a background freshness check. Every answer it
     * cannot get means "carry on with what is on disk", which is also the answer when nothing has
     * changed, so a failure here must not surface as an error on a screen the user opened to read.
     */
    suspend fun audioHashes(fictionId: Int): AudioHashesResponse? {
        if (!_currentCapabilities.value.audioContentHash) return null
        return runCatching { withAuthorizedApi { it.audioHashes(fictionId) } }.getOrNull()
    }

    /**
     * Save one position. With [asSession], the request carries that session's credentials (bound
     * by its [RequestAuth] tag) whatever is signed in by the time it is sent — a queued position
     * belongs to the account that listened, not to whoever is current when the network returns.
     */
    suspend fun saveProgress(
        fictionId: Int,
        chapterId: Int,
        positionSeconds: Double,
        isPlayed: Boolean,
        asSession: SessionState? = null,
        clientUpdatedAt: String? = null,
    ): PlaybackProgressResponse? = withContext(Dispatchers.IO) {
        // Progress saves fire in the background; a missing token is not worth an exception.
        if (!(asSession ?: tokenStore.current()).isLoggedIn) return@withContext null
        authorizedWithSession(asSession) { api, _ ->
            api.saveProgress(
                PlaybackProgressRequest(
                    fictionId = fictionId,
                    chapterId = chapterId,
                    positionSeconds = positionSeconds.coerceAtLeast(0.0),
                    isPlayed = isPlayed,
                    clientUpdatedAt = clientUpdatedAt,
                ),
            )
        }
    }

    /**
     * The read-along document for [chapterId], or null when this chapter simply does not have one.
     *
     * A `404` is an ordinary answer, not a failure: plenty of chapters were converted before timing
     * existed, and the reader's job there is to say "no read-along", quietly. Only a genuine
     * failure with nothing cached to fall back on throws.
     *
     * The three caches stack. In memory, a repeat open costs nothing at all. On disk, a chapter
     * opened once reads with the phone offline. On the wire, the stored `ETag` turns every reopen
     * into a `304` — chapter text never changes after conversion, so that is the normal case, and
     * it is what keeps re-entering a chapter from re-downloading a megabyte of cues.
     */
    private val readerMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile private var readerGeneration = 0L
    private val readerPinLock = Any()
    private var readerPinGeneration = 0L
    private val readerPins = mutableMapOf<Int, Long>()

    /** [completed] once the old audio is gone. [revision] tells an open reader that new text was saved. */
    internal data class ReaderRecording(
        val owner: String,
        val hash: String,
        val completed: Boolean,
        val revision: Int = 0,
    )
    private val recordings = MutableStateFlow<Map<Int, ReaderRecording>>(emptyMap())
    internal val readerRecordings = recordings.asStateFlow()

    /**
     * A queued replacement still plays the old recording. The downloader drops those bytes as soon
     * as it starts, so [completed] means started, failed or finished. Retire the timings then, even
     * if a network restriction or server failure delays the new transcript. Persist the text-only
     * fallback before starting that request so it also survives a cold offline open.
     */
    internal suspend fun readerRecordingChanged(
        session: SessionState,
        chapterId: Int,
        hash: String,
        completed: Boolean,
    ) = withContext(Dispatchers.IO) {
        val owner = readerOwner(session)
        val context = kotlin.coroutines.coroutineContext
        readerAccess(session, readerGeneration) {
            context.ensureActive()
            val held = storedReadAlong(chapterId, owner)
            // A restarted download returns to the queue with its old audio already gone.
            val change = ReaderRecording(owner, hash, completed || held?.recordingHash == hash)
            if (recordings.value[chapterId]?.copy(revision = 0) == change) return@readerAccess
            readerPins.remove(chapterId)
            if (change.completed) {
                if (held != null && held.recordingHash != hash) {
                    val textOnly = held.copy(
                        etag = null,
                        response = held.response.copy(cues = emptyList()),
                        recordingHash = hash,
                        needsRefresh = true,
                    )
                    // A failed atomic replacement leaves the previous file intact. In this case
                    // that file's timings are unsafe, so explicitly retire it.
                    if (!readAlongStore.pin(chapterId, textOnly)) readAlongStore.remove(chapterId)
                }
                // Preserve an open reader in memory. A successful re-pin replaces that entry
                // immediately, even when the reader closed before the request finished.
                val open = synchronized(readAlongCache) { readAlongCache[chapterId] }
                if (open != null && open.owner == owner && open.recordingHash != hash) {
                    val updated = if (held?.recordingHash == hash) {
                        CachedReadAlongDocument(held.etag, ReadAlongDocument.from(held.response), owner, hash)
                    } else {
                        open.copy(etag = null, document = open.document.copy(cues = emptyList()), recordingHash = hash)
                    }
                    synchronized(readAlongCache) { readAlongCache[chapterId] = updated }
                }
            }
            recordings.value = recordings.value + (chapterId to change)
        }
    }

    private fun recordingFor(chapterId: Int, owner: String): ReaderRecording? =
        recordings.value[chapterId]?.takeIf { it.owner == owner }

    private suspend fun invalidateReader() {
        readerMutex.lock()
        try {
            readerGeneration++
            synchronized(readAlongCache) { readAlongCache.clear() }
            synchronized(readerPinLock) {
                readerPins.clear()
                recordings.value = emptyMap()
                readAlongStore.clear()
            }
        } finally {
            readerMutex.unlock()
        }
    }

    private fun readerOwner(session: SessionState): String = readAlongOwnerOf(session)

    private suspend fun <T> readerAccess(session: SessionState, generation: Long, block: () -> T): T {
        readerMutex.lock()
        try {
            check(session.isLoggedIn && tokenStore.current() == session && generation == readerGeneration) {
                "Read-along session changed"
            }
            return synchronized(readerPinLock) { block() }
        } finally {
            readerMutex.unlock()
        }
    }

    /** Discovery can be unanswered on a cold start. Only an owned, pinned copy opens that door. */
    internal suspend fun offlineReaderAvailable(chapterId: Int): Boolean = withContext(Dispatchers.IO) {
        if (chapterId <= 0 || currentCapabilitiesResolved.value) return@withContext false
        val session = tokenStore.current()
        if (!session.isLoggedIn) return@withContext false
        val generation = readerGeneration
        try {
            readerAccess(session, generation) {
                readAlongStore.isPinned(chapterId) && storedReadAlong(chapterId, readerOwner(session)) != null
            } && !currentCapabilitiesResolved.value && session.isSameSession(tokenStore.current())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /** Load on IO before revalidation so a slow server never hides a usable saved chapter. */
    internal suspend fun localReadAlong(chapterId: Int, session: SessionState): ReadAlongDocument? =
        withContext(Dispatchers.IO) {
            readerAccess(session, readerGeneration) { cachedReadAlong(chapterId, readerOwner(session))?.document }
        }

    suspend fun readAlong(chapterId: Int, asSession: SessionState? = null): ReadAlongDocument? =
        withContext(Dispatchers.IO) {
            val session = asSession ?: tokenStore.current()
            val generation = readerGeneration
            val owner = readerOwner(session)
            val (cached, persisted, recording) = readerAccess(session, generation) {
                Triple(cachedReadAlong(chapterId, owner), readAlongStore.holds(chapterId), recordingFor(chapterId, owner))
            }
            // A queued update still plays the previous recording, which the held text matches.
            val queued = recording?.completed == false
            if (queued && cached != null) return@withContext cached.document
            try {
                authorizedWithSession(session) { api, _ ->
                    val response = api.readAlong(chapterId, cached?.etag?.takeIf { persisted })
                    if (response.code() != 304 && response.code() != 404 && !response.isSuccessful) {
                        // Surface a 401 through the session expiry path before considering any fallback.
                        throw HttpException(response)
                    }
                    val body = response.body()
                    val document = body?.let {
                        check(it.chapter.id == chapterId) {
                            "Read-along chapter ID mismatch: requested $chapterId, received ${it.chapter.id}"
                        }
                        ReadAlongDocument.from(it)
                    }
                    readerAccess(session, generation) {
                        when {
                            recordingFor(chapterId, owner) != recording -> cachedReadAlong(chapterId, owner)?.document
                            response.code() == 304 -> {
                                readAlongStore.touch(chapterId)
                                cached?.document
                            }
                            response.code() == 404 -> {
                                synchronized(readAlongCache) { readAlongCache.remove(chapterId) }
                                readAlongStore.remove(chapterId)
                                null
                            }
                            body == null || document == null -> null
                            // The server's timings belong to the recording still waiting to download.
                            queued -> document.copy(cues = emptyList())
                            pairedWithDownload(chapterId, owner) -> cached?.document
                            else -> {
                                val etag = response.headers()["ETag"]
                                val hash = recording?.hash ?: cached?.recordingHash
                                synchronized(readAlongCache) {
                                    readAlongCache[chapterId] = CachedReadAlongDocument(etag, document, owner, hash)
                                }
                                readAlongStore.write(chapterId, CachedReadAlong(etag, body, owner, hash))
                                document
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is HttpException && e.code() == 401) throw e
                readerAccess(session, generation) { cachedReadAlong(chapterId, owner)?.document ?: throw e }
            }
        }

    suspend fun playbackSkips(chapterId: Int): ChapterSkips = withContext(Dispatchers.IO) {
        if (chapterId <= 0 || !_currentCapabilities.value.playbackSkips) {
            return@withContext ChapterSkips.empty(chapterId)
        }
        val session = tokenStore.current()
        if (!session.isLoggedIn) return@withContext ChapterSkips.empty(chapterId)
        val key = PlaybackSkipsCacheKey(session.serverUrl, session.username, chapterId)
        val cached = synchronized(playbackSkipsCache) { playbackSkipsCache[key] }
        try {
            authorized { api ->
                val response = api.playbackSkips(chapterId, cached?.etag)
                when {
                    response.code() == 304 -> cached?.skips ?: ChapterSkips.empty(chapterId)
                    response.isSuccessful -> response.body()?.let { body ->
                        if (body.chapterId != chapterId) return@let ChapterSkips.empty(chapterId)
                        ChapterSkips.from(body, chapterId).also { skips ->
                            synchronized(playbackSkipsCache) {
                                playbackSkipsCache[key] = CachedPlaybackSkips(
                                    response.headers()["ETag"],
                                    skips,
                                )
                            }
                        }
                    } ?: ChapterSkips.empty(chapterId)
                    else -> throw HttpException(response)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            cached?.skips ?: ChapterSkips.empty(chapterId)
        }
    }

    /**
     * Hold [chapterId]'s read-along document for as long as its audio is downloaded.
     *
     * Downloads used to fetch the MP3 and nothing else, so a chapter taken on a flight played
     * offline and could not be *read* offline unless the reader had happened to be opened on it
     * beforehand (#123). The backend's own `download-plan` endpoint treats the audio and its
     * companion documents as one unit for exactly this reason.
     *
     * Answers whether a document is now held.
     *
     * Best-effort by design: no failure here is rethrown, because this runs in the background behind
     * a download the user asked for and a prefetch that did not land must not fail that download.
     *
     * A 401 is the exception worth being precise about. [authorized] expires the session *before*
     * rethrowing, so a revoked token still signs the user out from here — the swallow only stops
     * the exception propagating, not the expiry. That is deliberate: the token really is invalid,
     * every other call is about to fail too, and hiding it in this one path would leave the app
     * quietly half-broken rather than asking for a sign-in.
     */
    suspend fun pinReadAlong(chapterId: Int): Boolean {
        val context = kotlin.coroutines.coroutineContext
        val pinGeneration = synchronized(readerPinLock) {
            context.ensureActive()
            (++readerPinGeneration).also { readerPins[chapterId] = it }
        }
        return withContext(Dispatchers.IO) {
            val session = tokenStore.current()
            if (!session.isLoggedIn) return@withContext false
            val generation = readerGeneration
            val owner = readerOwner(session)
            try {
                val promoted = readerPinAccess(chapterId, pinGeneration, session, generation) {
                    val held = storedReadAlong(chapterId, owner)
                    when {
                        recordingFor(chapterId, owner)?.completed == false -> held != null && readAlongStore.isPinned(chapterId)
                        held == null || held.needsRefresh -> null
                        readAlongStore.isPinned(chapterId) -> true
                        else -> readAlongStore.pin(chapterId, held)
                    }
                }
                if (promoted != null) return@withContext promoted
                authorizedWithSession(session) { api, _ ->
                    val response = api.readAlong(chapterId, null)
                    when {
                        response.code() == 404 -> readerPinAccess(chapterId, pinGeneration, session, generation) {
                            synchronized(readAlongCache) { readAlongCache.remove(chapterId) }
                            readAlongStore.remove(chapterId)
                            false
                        }
                        response.isSuccessful -> response.body()?.let { body ->
                            if (body.chapter.id != chapterId) return@let false
                            readerPinAccess(chapterId, pinGeneration, session, generation) {
                                val etag = response.headers()["ETag"]
                                val hash = recordingFor(chapterId, owner)?.hash
                                val pinned = readAlongStore.pin(chapterId, CachedReadAlong(etag, body, owner, hash))
                                if (pinned && synchronized(readAlongCache) { readAlongCache.containsKey(chapterId) }) {
                                    val document = ReadAlongDocument.from(body)
                                    synchronized(readAlongCache) {
                                        readAlongCache[chapterId] = CachedReadAlongDocument(etag, document, owner, hash)
                                    }
                                }
                                if (pinned) recordings.value[chapterId]?.takeIf { it.owner == owner }?.let {
                                    recordings.value = recordings.value + (chapterId to it.copy(revision = it.revision + 1))
                                }
                                pinned
                            }
                        } ?: false

                        else -> throw HttpException(response)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
    }

    private suspend fun <T> readerPinAccess(
        chapterId: Int,
        pinGeneration: Long,
        session: SessionState,
        generation: Long,
        block: () -> T,
    ): T {
        val context = kotlin.coroutines.coroutineContext
        return readerAccess(session, generation) {
            context.ensureActive()
            check(readerPins[chapterId] == pinGeneration) { "Read-along download changed" }
            block()
        }
    }

    /** Release a pinned document, when its chapter's audio is deleted. */
    fun unpinReadAlong(chapterId: Int) {
        synchronized(readerPinLock) {
            readerPins.remove(chapterId)
            recordings.value = recordings.value - chapterId
            readAlongStore.unpin(chapterId)
        }
    }

    /**
     * The read-along document for [chapterId] **only if it is already in memory**, else null.
     *
     * For the one caller that must not wait: the media-session capture of a mispronunciation, which
     * runs on the main thread at the instant of a press, often with the phone locked (#125). The
     * word under the playhead is a bonus on that capture and never a precondition — the contract
     * says a report without one still points a human at ten seconds to listen to — so this is
     * deliberately the cheapest possible lookup and nothing else.
     *
     * Note what it does *not* do. It never fetches, and unlike [readAlong] it never falls back to
     * the on-disk store: parsing a chapter's worth of cues off the filesystem is tens of
     * milliseconds of a locked phone's main thread spent on an optional field. In-memory means the
     * reader has this chapter open, or had it open this session — which is exactly the case the
     * issue describes as "a read-along document happens to be loaded".
     */
    suspend fun loadedReadAlong(chapterId: Int): ReadAlongDocument? =
        memoryReadAlong(chapterId, tokenStore.current())

    /** Memory only. This never suspends between the sampled instant and the selected word. */
    internal fun memoryReadAlong(chapterId: Int, session: SessionState): ReadAlongDocument? {
        if (!session.isLoggedIn) return null
        return synchronized(readAlongCache) {
            readAlongCache[chapterId]?.takeIf { it.owner == readerOwner(session) }?.document
        }
    }

    /**
     * Text saved with a download belongs to that audio. A newer transcript describes a recording
     * the listener has not downloaded yet, so its timings must wait for the audio update.
     */
    private fun pairedWithDownload(chapterId: Int, owner: String): Boolean =
        readAlongStore.isPinned(chapterId) && storedReadAlong(chapterId, owner)?.needsRefresh == false

    private fun storedReadAlong(chapterId: Int, owner: String): CachedReadAlong? {
        val stored = readAlongStore.read(chapterId) ?: return null
        if (stored.response.chapter.id != chapterId) {
            readAlongStore.remove(chapterId)
            return null
        }
        return stored.takeIf { it.owner == owner }
    }

    /** Whatever copy of [chapterId] we already hold, promoting the on-disk one into memory. */
    private fun cachedReadAlong(chapterId: Int, owner: String): CachedReadAlongDocument? {
        synchronized(readAlongCache) { readAlongCache[chapterId] }?.takeIf { it.owner == owner }?.let { return it }
        val stored = storedReadAlong(chapterId, owner) ?: return null
        val restored = CachedReadAlongDocument(stored.etag, ReadAlongDocument.from(stored.response), owner, stored.recordingHash)
        synchronized(readAlongCache) { readAlongCache[chapterId] = restored }
        return restored
    }

    private val markMutex = Mutex()

    /**
     * The mark endpoint replaces listening dates even on a repeated "played" and clears partial
     * positions on "unplayed". Re-read the affected books before a bulk edit, in the same session
     * as the write. Never expand the set the listener reviewed. Serialize repeated submissions and
     * respect any changes made while the action sheet was open.
     *
     * Jump back also requires evidence that a mark belongs to the interrupted session. Missing or
     * newer server dates are left alone. Return just the IDs the server says it changed.
     */
    internal suspend fun markPlayedChanges(
        byFiction: Map<Int, Collection<Int>>,
        played: Boolean,
        asSession: SessionState? = null,
        eligible: (ChapterSummary) -> Boolean = { true },
    ): List<Int> = withContext(Dispatchers.IO) {
        authorizedWithSession(asSession) { api, session ->
            markMutex.withLock {
                check(session.isSameSession(tokenStore.current())) { "Sign-in changed. Open the book again." }
                val changes = byFiction.flatMap { (fictionId, ids) ->
                    val rows = api.chapters(fictionId).chapters.filter(eligible)
                    rows.idsNeedingMark(ids, played)
                }.distinct()
                if (changes.isEmpty()) return@withLock emptyList()
                check(session.isSameSession(tokenStore.current())) { "Sign-in changed. Open the book again." }
                val result = api.markPlayback(PlaybackMarkRequest(changes, played))
                check(session.isSameSession(tokenStore.current())) { "Sign-in changed. Open the book again." }
                changes.intersect(result.chapterIds.toSet()).toList()
            }
        }
    }

    suspend fun markPlayed(
        chapterIds: List<Int>,
        played: Boolean,
        asSession: SessionState? = null,
    ): PlaybackMarkResponse = withContext(Dispatchers.IO) {
        authorizedWithSession(asSession) { api, session ->
            markMutex.withLock {
                check(session.isSameSession(tokenStore.current())) { "Sign-in changed. Open the book again." }
                val result = api.markPlayback(PlaybackMarkRequest(chapterIds, played))
                check(session.isSameSession(tokenStore.current())) { "Sign-in changed. Open the book again." }
                result
            }
        }
    }

    /**
     * The shared Up Next queue, or null on a server without one.
     *
     * Null is not an empty queue: it means this server has no cross-library queue at all, so the
     * browse node and the queue controls should not be offered.
     */
    suspend fun queue(owner: SessionState? = null): QueueResponse? {
        if (!_currentCapabilities.value.queue) return null
        return withOwnedApi(owner) { it.queue() }
    }

    /** Append chapters to the queue, or slot them in right after what is playing. */
    suspend fun addToQueue(
        chapterIds: List<Int>,
        playNext: Boolean = false,
        owner: SessionState? = null,
    ): QueueAdvanceResponse? {
        if (chapterIds.isEmpty()) return null
        if (!_currentCapabilities.value.queue) return null
        return withOwnedApi(owner) {
            it.updateQueue(
                QueueRequest(
                    action = QueueActionAdd,
                    chapterIds = chapterIds,
                    mode = if (playNext) QueueModeNext else QueueModeEnd,
                ),
            )
        }
    }

    /** Remove by *queue row* id — the item's `id`, not its chapter id. */
    suspend fun removeFromQueue(itemIds: List<Int>, owner: SessionState? = null): QueueAdvanceResponse? {
        if (itemIds.isEmpty()) return null
        if (!_currentCapabilities.value.queue) return null
        return withOwnedApi(owner) {
            it.updateQueue(QueueRequest(action = QueueActionRemove, itemIds = itemIds))
        }
    }

    /**
     * Rewrite the queue's order from the complete list of *row* ids, head first.
     *
     * The whole order rather than "move item 4 up one" because that is what the server takes, and
     * because it is the only shape that survives two clients touching the same queue: a move
     * instruction applied to an order that has since changed lands somewhere nobody asked for.
     */
    suspend fun reorderQueue(itemIds: List<Int>, owner: SessionState? = null): QueueAdvanceResponse? {
        if (itemIds.isEmpty()) return null
        if (!_currentCapabilities.value.queue) return null
        return withOwnedApi(owner) {
            it.updateQueue(QueueRequest(action = QueueActionReorder, itemIds = itemIds))
        }
    }

    suspend fun clearQueue(owner: SessionState? = null): QueueAdvanceResponse? {
        if (!_currentCapabilities.value.queue) return null
        return withOwnedApi(owner) { it.updateQueue(QueueRequest(action = QueueActionClear)) }
    }

    /**
     * Take the head of the queue, or — when it is empty and the account says `continue` — the
     * oldest unplayed chapter in the library.
     *
     * The decision is the server's on purpose. `queue_when_empty` is an account preference, and
     * `advance` reads it, so calling this rather than deciding locally is what makes the phone and
     * the browser agree about what comes after the last chapter of a book.
     */
    suspend fun advanceQueue(owner: SessionState? = null): QueueAdvanceResponse? {
        if (!_currentCapabilities.value.queue) return null
        return withContext(Dispatchers.IO) {
            if (owner != null && !owner.isSameSession(tokenStore.current())) return@withContext null
            authorizedWithSession(owner) { api, _ -> api.updateQueue(QueueRequest(action = QueueActionAdvance)) }
        }
    }

    /**
     * Set what playback does when the queue runs dry: [QueueWhenEmptyStop] or
     * [QueueWhenEmptyContinue].
     *
     * An account preference rather than a device one, and deliberately so — `advance` reads it
     * server-side, which is what makes the phone and the browser agree about what comes after the
     * last chapter of a book. There is no local copy to keep in step, so this is a plain PATCH
     * rather than anything in [AccountPreferenceSync]; the queue payload is where the current value
     * is read back from.
     *
     * Gated on `queue` rather than on `player_preferences`: a server with a queue is a server whose
     * `advance` reads this key, and the app has no use for the setting on one without.
     */
    suspend fun setQueueWhenEmpty(value: String, owner: SessionState? = null): Boolean {
        if (!_currentCapabilities.value.queue) return false
        val patch = queueWhenEmptyPatch(value)
        return try {
            val result = withOwnedApi(owner) { it.updateAccountPreferences(patch) }
            result.preferences[AccountPreferenceKeys.QueueWhenEmpty] == patch[AccountPreferenceKeys.QueueWhenEmpty]
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    // Account security (#118).

    /**
     * Change the password, and adopt the replacement credential the server hands back.
     *
     * **This is the whole reason the method exists rather than the call site doing it.** A password
     * change revokes every mobile token, including the one making the request — a credential minted
     * under the old password must not outlive it. The server therefore answers with a fresh token,
     * and a client that merely inspects the body has signed itself out and will find out on its
     * next request. Saving it here means no call site can forget.
     *
     * Saved through the same [SessionStore.saveLogin] a sign-in uses, because the payload is
     * deliberately [LoginResponse]'s shape; a second way to persist a session is a second way to
     * get it subtly wrong.
     *
     * [deviceName] is left null on purpose when the caller has nothing better to say: the server
     * then reuses the name the old token already had, so the device list does not gain a nameless
     * entry as a side effect of a password change.
     */
    suspend fun changePassword(
        currentPassword: String,
        newPassword: String,
        deviceName: String? = null,
    ): AccountActionResult<Unit> {
        if (!_currentCapabilities.value.accountSecurity) return AccountActionResult.Unsupported
        val currentSession = tokenStore.current()
        if (!currentSession.isLoggedIn) {
            return AccountActionResult.Refused("You are not signed in.")
        }
        return try {
            val response = withAuthorizedApi {
                it.changePassword(
                    PasswordChangeRequest(
                        currentPassword = currentPassword,
                        newPassword = newPassword,
                        deviceName = deviceName?.trim()?.takeIf { name -> name.isNotEmpty() },
                    ),
                )
            }
            sessionMutation.withLock {
                tokenStore.saveLogin(
                    currentSession.serverUrl,
                    LoginResponse(
                        token = response.token,
                        tokenType = response.tokenType,
                        deviceId = response.deviceId,
                        expiresAt = response.expiresAt,
                        user = response.user,
                        // The password response intentionally carries credentials, not server
                        // discovery metadata. Preserve the name already shown in Settings instead of
                        // letting saveLogin replace a branded server name with its default.
                        //
                        // No base_url or instance_id: the server did not report them here, and the
                        // address in use is not the server's identity. Passing it would read as a
                        // different server and wipe the saved addresses (#372); null keeps the
                        // recorded identity and instance id (#437). The new device_id is stored,
                        // which is what a later session proof has to name.
                        server = ServerInfo(
                            name = currentSession.serverName,
                            baseUrl = null,
                        ),
                    ),
                )
            }
            AccountActionResult.Done(Unit)
        } catch (e: HttpException) {
            // A 400 is the server telling the user something: a wrong current password, or a new
            // one the strength policy refuses. Both are meant to be read.
            if (e.code() != 400) throw e
            AccountActionResult.Refused(
                detailMessage(e.response()?.errorBody()?.string())
                    ?: "The server would not change your password.",
            )
        }
    }

    suspend fun twoFactorStatus(): TwoFactorStatus? {
        if (!_currentCapabilities.value.accountSecurity) return null
        return withAuthorizedApi { it.twoFactorStatus() }
    }

    /** A provisional secret. The factor is not active until [enableTwoFactor] confirms a code. */
    suspend fun startTwoFactorSetup(): AccountActionResult<TwoFactorSetup> =
        accountAction("The server would not start two-factor setup.") { it.startTwoFactorSetup() }

    /**
     * Confirm setup with a code from the authenticator, and receive the recovery codes.
     *
     * The codes come back exactly once — they are hashed before storage — so the caller must put
     * them in front of the user rather than storing them for later.
     */
    suspend fun enableTwoFactor(code: String): AccountActionResult<TwoFactorCodes> =
        accountAction("That code didn't match.") {
            it.enableTwoFactor(TwoFactorEnableRequest(code = code.trim()))
        }

    /** A fresh set of one-time codes. The previous set stops working immediately. */
    suspend fun reissueRecoveryCodes(password: String): AccountActionResult<TwoFactorCodes> =
        accountAction("The server would not issue new recovery codes.") {
            it.reissueRecoveryCodes(RecoveryCodesRequest(password))
        }

    /**
     * Turn the factor off. Requires the password and a current second factor, not just the session.
     *
     * A stolen token must not be enough to strip the factor that would have stopped it being
     * useful, and neither should a stolen token plus a phished password (TTSRoad#423) — which is
     * why this takes both. [code] is an authenticator code or a recovery code; the server spends
     * it, so a wrong one counts against the login throttle and a refusal must not be retried.
     */
    suspend fun disableTwoFactor(password: String, code: String): AccountActionResult<TwoFactorCodes> =
        accountAction("Password or code is incorrect.") {
            it.disableTwoFactor(
                TwoFactorDisableRequest(
                    password = password,
                    code = code.trim().takeIf { trimmed -> trimmed.isNotEmpty() },
                ),
            )
        }

    /**
     * The shared shape of the four 2FA calls: capability gate, then a 400 or 429 read as an answer.
     *
     * [fallback] is only used when the server refused without a `detail`, which it does not do for
     * any of these routes — but a client that showed nothing in that case would be worse than one
     * that showed a guess.
     */
    private suspend fun <T> accountAction(
        fallback: String,
        call: suspend (TtsRoadApi) -> T,
    ): AccountActionResult<T> {
        if (!_currentCapabilities.value.accountSecurity) return AccountActionResult.Unsupported
        return try {
            AccountActionResult.Done(withAuthorizedApi { call(it) })
        } catch (e: HttpException) {
            // 400 is the server's answer (wrong password, wrong code, or its throttle message);
            // 429 is the throttle itself. Both are shown as-is and never retried — every retry of
            // a wrong password or code is another strike against the account's login throttle.
            val body = e.response()?.errorBody()?.string()
            when (e.code()) {
                400 -> AccountActionResult.Refused(detailMessage(body) ?: fallback)
                429 -> AccountActionResult.Refused(detailMessage(body) ?: TooManyAttemptsMessage)
                else -> throw e
            }
        }
    }

    /**
     * Every podcast URL this account can hand to a podcast app, or null on a server without them.
     *
     * Null is not "no feeds" — it means this server has no way to *tell* the app what the URLs are,
     * so nothing should be drawn rather than a share button that shares nothing.
     */
    /**
     * This account's listening totals, or null when the server has no such endpoint.
     *
     * Null and a thrown failure mean different things to the screen and must stay distinguishable:
     * null is "this server cannot answer that", a permanent state the UI explains once, while a
     * throw is "it could not answer *now*", which is worth a retry button.
     *
     * The `ETag` is what makes reopening the screen cheap. This is aggregation over every playback
     * row the account owns, and the server offers a conditional request precisely because a Stats
     * screen is the kind of thing people bounce in and out of. A `304` carries no body, which is
     * why the cached payload rather than the empty response is what answers one.
     */
    suspend fun listeningStats(weeks: Int = DefaultActivityWeeks): ListeningStatsResponse? =
        withContext(Dispatchers.IO) {
            if (!_currentCapabilities.value.listeningStats) return@withContext null
            // Clamped rather than passed through: the server answers 422 outside 1..53, and a
            // screen choosing its own grid size should never be able to produce one.
            val requested = weeks.coerceIn(MinActivityWeeks, MaxActivityWeeks)
            authorizedWithSession { api, session ->
                val owner = StatsSessionKey(session.serverUrl, session.username, session.token!!)
                val (cached, generation) = synchronized(listeningStatsCache) {
                    if (listeningStatsOwner != owner) {
                        listeningStatsCache.clear()
                        listeningStatsOwner = owner
                        listeningStatsGeneration++
                    }
                    listeningStatsCache[requested] to listeningStatsGeneration
                }
                val response = api.listeningStats(requested, cached?.etag)
                if (!response.isSuccessful && response.code() != 304) throw HttpException(response)
                check(tokenStore.current() == session) { "Listening stats session changed" }
                synchronized(listeningStatsCache) {
                    check(listeningStatsOwner == owner && listeningStatsGeneration == generation) {
                        "Listening stats session changed"
                    }
                    when {
                        response.code() == 304 -> cached?.response
                        else -> response.body()?.also { body ->
                            listeningStatsCache[requested] = CachedListeningStats(response.headers()["ETag"], body)
                        }
                    }
                }
            }
        }

    /**
     * One year's Wrapped for this account, or null when the server has no such endpoint.
     *
     * Null and a throw mean what they mean for [listeningStats]: the server cannot tell this story
     * at all, against could not tell it *now*. Not cached — the recap is read in a timezone and
     * answered `no-store`, and a screen opened once a year has no use for a conditional request.
     */
    suspend fun wrapped(year: Int? = null, zone: WrappedZone = WrappedZone.current()): WrappedRecap? {
        if (!_currentCapabilities.value.wrapped) return null
        return withAuthorizedApi { it.wrapped(year, zone.name, zone.offsetMinutes) }
    }

    suspend fun feeds(scope: String = LibraryScopeFollowed): FeedsResponse? {
        if (!_currentCapabilities.value.feedUrls) return null
        return withAuthorizedApi { it.feeds(scope) }
    }

    /**
     * One fiction's podcast URL. The server only offers the whole list, so that list is fetched
     * once per session and every fiction screen after the first reads it from memory; rotating a
     * link drops it. Null when the server has no feeds or the fiction is not in the list.
     */
    suspend fun feedUrlFor(fictionId: Int): String? {
        if (!_currentCapabilities.value.feedUrls) return null
        return withContext(Dispatchers.IO) {
            authorizedWithSession { api, session ->
                val key = session.cacheKey("feeds:all")
                val cached = synchronized(peekCache) { peekCache[key] as? FeedsResponse }
                cached?.fictions?.firstOrNull { it.fictionId == fictionId }?.feedUrl
                    // A miss may only mean the list is older than the fiction: ask once more.
                    ?: run {
                        val generation = peekGeneration()
                        val fresh = api.feeds(LibraryScopeAll)
                        putPeeked(key, fresh, generation)
                        fresh.fictions.firstOrNull { it.fictionId == fictionId }?.feedUrl
                    }
            }
        }
    }

    /** Revoke and reissue this account's combined feed and OPML links. Self-service. */
    suspend fun rotateLibraryFeed(): LibraryFeedRotateResponse? {
        if (!_currentCapabilities.value.feedUrls) return null
        return withAuthorizedApi { it.rotateLibraryFeed() }.also { dropPeeked("feeds:") }
    }

    /**
     * Revoke and reissue one fiction's feed link. Admin only, server-side.
     *
     * Gated on `fiction_maintenance` rather than `feed_urls`: the route lives with the other
     * whole-fiction admin actions, and a server could advertise the read-only feed list without it.
     */
    suspend fun rotateFictionFeedToken(fictionId: Int): MaintenanceResponse? {
        if (!_currentCapabilities.value.fictionMaintenance) return null
        return withAuthorizedApi { it.rotateFictionFeedToken(fictionId) }.also { dropPeeked("feeds:") }
    }

    /**
     * The finished M4B audiobooks on the server, or null on a server without the route (#113).
     *
     * Gated on the capability here and on `is_admin` at the call site, the same two-part gate the
     * other admin surfaces use: the flag says the server has the route, the session says whether
     * this account may reach it. A non-admin asking gets a 403, which is a thrown exception dressed
     * up as a feature that does not exist — so the caller does not ask.
     *
     * The whole response is returned rather than just the list, because `ffmpeg_available` is the
     * difference between "nothing has been exported" and "this server cannot export anything".
     */
    suspend fun audiobookExports(): AudiobookExportsResponse? {
        if (!_currentCapabilities.value.audiobookExport) return null
        return withAuthorizedApi { it.audiobookExports() }
    }

    /**
     * A page of the pipeline's log, newest first, or null on a server without the route (#124).
     *
     * Gated on the capability here and on `is_admin` at the call site — the same two-part gate every
     * other admin surface uses. Null is "this server cannot answer that", which the screen has its
     * own sentence for; it must never be shown as an empty log, because an empty log is the answer
     * that means nothing has gone wrong.
     *
     * [level] is normalised to the server's own vocabulary and dropped if it is not one of
     * [ServerLogLevels]. The server answers 400 rather than an empty list to an unrecognised level,
     * and a client that let a stray value through would turn a filter into an error dialog.
     *
     * [beforeId] is a cursor taken from the previous page's `next_before_id`, never an offset: the
     * id is a monotonic primary key, so a page boundary holds still while the pipeline keeps writing
     * rows above it. Paging on a second-resolution timestamp would not.
     */
    /**
     * New-chapter notices, or null on a server that does not advertise them (#175).
     *
     * Gated on the capability the way [serverLogs] is: a client that asked anyway would get a 404
     * it has no better answer for than "hide the surface", which is what the null already says.
     */
    suspend fun chapterNotifications(beforeId: Int? = null, owner: SessionState? = null): ChapterNotificationsResponse? {
        if (!_currentCapabilities.value.notifications) return null
        return withOwnedApi(owner) { it.chapterNotifications(beforeId) }
    }

    /**
     * Clears one notice. False when the server refused it.
     *
     * The **409** is caught rather than thrown, because it is not a failure — it is the server
     * enforcing the rule this feature exists for, and it reaches a caller that already knew not to
     * offer the control. A 404 is the same shape of answer: somebody else's notice, or one already
     * gone. Both mean "the list you are looking at is out of date", which a refresh says better
     * than an error would. Everything else still propagates.
     */
    suspend fun dismissChapterNotification(notificationId: Int, owner: SessionState): Boolean = withContext(Dispatchers.IO) {
        if (!_currentCapabilities.value.notifications || notificationId <= 0 ||
            !owner.isLoggedIn || !owner.isSameSession(tokenStore.current())
        ) return@withContext false
        try {
            authorizedWithSession(owner) { api, _ -> api.dismissChapterNotification(notificationId) }
            owner.isSameSession(tokenStore.current())
        } catch (e: HttpException) {
            if (e.code() == 409 || e.code() == 404) false else throw e
        }
    }

    suspend fun serverLogs(
        limit: Int = DefaultLogPageSize,
        level: String? = null,
        fictionId: Int? = null,
        beforeId: Int? = null,
    ): ServerLogsResponse? {
        if (!_currentCapabilities.value.logs) return null
        val wanted = level?.trim()?.uppercase()?.takeIf { it in ServerLogLevels }
        return withAuthorizedApi {
            it.serverLogs(
                limit = limit.coerceIn(MinLogPageSize, MaxLogPageSize),
                level = wanted,
                fictionId = fictionId,
                beforeId = beforeId,
            )
        }
    }

    /**
     * How much disk the server is using, per fiction, or null on a server without the route (#124).
     *
     * The whole response rather than the rows, because the totals, the volume's free space and
     * `ffmpeg_available` are the parts a per-fiction table cannot say. Every figure arrives with a
     * label the server already rendered; nothing here re-formats one.
     *
     * Read-only, deliberately. The server publishes no mobile mirror of the orphan scan or of any
     * delete, and this client offers none: they are irreversible and confirmed badly on a phone.
     */
    suspend fun serverStorage(): ServerStorageResponse? {
        if (!_currentCapabilities.value.storage) return null
        return withAuthorizedApi { it.serverStorage() }
    }

    /**
     * Every narrator this server can convert with, or null on a server without the route (#156).
     *
     * Null and an empty list are different answers and the picker draws them differently: null is
     * "this server does not publish a catalogue", an empty list is "it published one and it is
     * empty", which on an install whose edge-tts refresh has never run is a real state.
     *
     * Gated on the capability here and on `is_admin` at the call site — the same two-part gate the
     * other admin surfaces use, and here for an unusual reason. *Listing* voices is open to any
     * account; it is storing the choice that a non-admin gets a 403 for. So the gate is not about
     * this request at all, it is about the `PATCH` the picker exists to make.
     */
    suspend fun voices(): List<MobileVoice>? = voiceCatalogue()?.voices

    /**
     * [voices], together with the voice and rate a fiction gets when none is chosen (#564).
     *
     * Null on a server without the route, exactly as [voices] is. The two defaults are null on a
     * server older than 1.6.1, which is not an error and is not papered over: a picker that cannot
     * be told the default says "server default" and marks no row.
     */
    suspend fun voiceCatalogue(): VoiceCatalogue? {
        if (!_currentCapabilities.value.voiceCatalogue) return null
        val response = withAuthorizedApi { it.voices() }
        return VoiceCatalogue(
            voices = response.voices,
            defaultVoice = response.defaultVoice?.trim()?.takeIf { it.isNotEmpty() },
            defaultRate = response.defaultRate?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    /**
     * The narrators this account has starred, or null when they cannot be read.
     *
     * Null covers a server without account preferences and a request that failed alike: either
     * way the picker draws no stars, because a star that cannot be stored is a promise it cannot
     * keep. An account that has starred nothing answers an empty list, which is different.
     */
    suspend fun voiceFavourites(): List<String>? =
        accountPreferences()?.let(::voiceFavouritesFrom)

    /**
     * Store [names] as this account's starred narrators, and answer what the server kept.
     *
     * The echo is authoritative — the server canonicalises, de-duplicates and caps the list — so
     * the picker adopts it rather than assuming its own copy landed. Null when the write did not
     * happen, **or** when the server accepted the request and stored nothing: one that holds
     * account preferences but predates this key drops it silently, and reporting that as success
     * would leave a star that is gone the next time the picker opens.
     */
    suspend fun setVoiceFavourites(names: List<String>): List<String>? =
        updateAccountPreferences(mapOf(AccountPreferenceKeys.VoiceFavourites to names))
            ?.takeIf { it.containsKey(AccountPreferenceKeys.VoiceFavourites) }
            ?.let(::voiceFavouritesFrom)

    /** Pin both operations to the login that opened the picker, even across a token change. */
    suspend fun exportListeningState(
        cacheDir: java.io.File,
        owner: SessionState? = null,
    ): ListeningStateBackup? {
        if (!_currentCapabilities.value.listeningStateBackup) return null
        var opened: ListeningStateBackup? = null
        try {
            return withContext(Dispatchers.IO) {
                val session = tokenStore.current()
                check(owner == null || owner.isSameSession(session)) { "Sign-in changed. Start the export again." }
                authorizedWithSession(session) { api, _ ->
                    api.exportListeningState().use { body ->
                        ListeningStateBackup.read(body.byteStream(), cacheDir).also { opened = it }
                    }
                }
            }
        } catch (e: Throwable) {
            // Cancellation can arrive between returning the file and resuming its caller.
            opened?.close()
            throw e
        }
    }

    suspend fun importListeningState(
        document: ListeningStateBackup,
        owner: SessionState? = null,
    ): Map<String, Any?>? {
        if (!_currentCapabilities.value.listeningStateBackup) return null
        return withContext(Dispatchers.IO) {
            val session = tokenStore.current()
            check(owner == null || owner.isSameSession(session)) { "Sign-in changed. Choose the file again." }
            authorizedWithSession(session) { api, _ -> api.importListeningState(document.requestBody()).report }
        }
    }

    /**
     * The caller's Fiction Hunt report, checked and laid out for a file (#566).
     *
     * A 401 throws, through [authorized], so it ends the session the way it would on any other
     * call. Any other refusal comes back as [HuntReportResult.Refused] with the server's own
     * `detail`. For example, a window the route does not accept is a 422 whose wording is better
     * than anything this app could write. A 200 that is not a report is refused too, before
     * anything is written, which is the check the web makes before it offers a download.
     */
    suspend fun huntReport(options: HuntReportOptions = HuntReportOptions()): HuntReportResult {
        if (!_currentCapabilities.value.fictionHunt) return HuntReportResult.Unsupported
        val raw = try {
            withAuthorizedApi { api ->
                api.huntReport(
                    includeNotes = !options.excludeNotes,
                    includeTimestamps = !options.excludeTimestamps,
                    detailed = options.detailed,
                    windowDays = options.window.days,
                ).use { it.string() }
            }
        } catch (e: HttpException) {
            if (e.code() == 401) throw e
            return HuntReportResult.Refused(
                detailMessage(e.response()?.errorBody()?.string()) ?: plainLanguageForStatus(e.code()),
            )
        }
        // A whole account's register can be a few megabytes, and laying it out is CPU work.
        val json = withContext(Dispatchers.Default) { huntReportFileContents(raw) }
            ?: return HuntReportResult.Refused(NotAHuntReportMessage)
        return HuntReportResult.Ready(json)
    }

    // Maintenance (#107, #112). Every call answers a [MaintenanceResponse] or null, and null means
    // exactly one thing: this server does not have the route. A *failure* throws, because unlike the
    // background freshness check these are actions the user pressed a button for and expects to be
    // told about — "Poll" quietly doing nothing is worse than "Poll" saying it could not.

    private suspend fun chapterAction(
        owner: SessionState?,
        fallback: String = "The chapter has changed. Check its current status before trying again.",
        action: suspend (TtsRoadApi) -> MaintenanceResponse,
    ): MaintenanceResponse? {
        if (!_currentCapabilities.value.chapterMaintenance) return null
        return try {
            withOwnedApi(owner, action)
        } catch (e: HttpException) {
            if (e.code() != 409) throw e
            throw ChapterActionRefused(
                detailMessage(e.response()?.errorBody()?.string()) ?: fallback,
            )
        }
    }

    /** Repairing failures is open to listeners. Replacing finished audio requires admin confirmation. */
    suspend fun retryChapter(chapterId: Int, owner: SessionState? = null): MaintenanceResponse? =
        chapterAction(owner, "That chapter is already converting, or is excluded") { it.retryChapter(chapterId) }

    /**
     * An admin's unconfirmed retry must still be a repair. This endpoint can also replace a
     * finished chapter, so check the live status if the cached failure could have recovered.
     */
    internal suspend fun retryFailedChapter(fictionId: Int, chapterId: Int, owner: SessionState): MaintenanceResponse? {
        if (!_currentCapabilities.value.chapterMaintenance) return null
        if (owner.isAdmin) {
            val response = withOwnedApi(owner) { it.chapters(fictionId, includeExcluded = true) }
            check(response.fiction.id == fictionId) { "Could not verify this book." }
            val current = response.chapters.firstOrNull {
                it.resolvedChapterId == chapterId && (it.resolvedFictionId == 0 || it.resolvedFictionId == fictionId)
            }
            if (current?.repairFor(isAdmin = true) != ChapterRepair.RetryFailure) {
                val reason = when {
                    current?.excluded == true -> "This chapter is now excluded."
                    current?.status == ChapterStatus.Done -> "This chapter is ready. Open its actions again to replace the audio."
                    else -> "This chapter is no longer marked as failed."
                }
                throw ChapterActionRefused(reason)
            }
        }
        return retryChapter(chapterId, owner)
    }

    /** A separate full page. Its rows never enter the normal playback or bulk-action cache. */
    internal suspend fun excludedChapters(fictionId: Int): List<ChapterSummary> {
        val response = chapters(fictionId, includeExcluded = true)
        check(response.fiction.id == fictionId) { "Could not verify this book." }
        return response.chapters.filter { it.excluded && it.resolvedChapterId > 0 }
    }

    /** Take one chapter off every feed and player, or put it back. Admin only, server-side. */
    suspend fun setChapterExcluded(chapterId: Int, excluded: Boolean, owner: SessionState? = null): MaintenanceResponse? =
        chapterAction(owner) { it.setChapterExcluded(chapterId, ChapterExcludeRequest(excluded = excluded)) }

    /** Delete one chapter and its audio. Admin only, server-side. */
    suspend fun deleteChapter(chapterId: Int): MaintenanceResponse? {
        if (!_currentCapabilities.value.chapterMaintenance) return null
        return withAuthorizedApi { it.deleteChapter(chapterId) }
    }

    suspend fun pollFiction(
        fictionId: Int,
        scope: PollScope = PollScope.Recent,
    ): MaintenanceResponse? {
        if (!_currentCapabilities.value.fictionMaintenance) return null
        return when (val validScope = scope.validated()) {
            PollScope.Recent -> withAuthorizedApi { it.pollFiction(fictionId) }
            PollScope.All -> withAuthorizedApi { it.pollFiction(fictionId, full = true) }
            is PollScope.First -> withAuthorizedApi {
                it.pollFiction(fictionId, firstN = validScope.count)
            }
            is PollScope.Last -> withAuthorizedApi {
                it.pollFiction(fictionId, lastN = validScope.count)
            }
        }
    }

    suspend fun retryFailedChapters(fictionId: Int): MaintenanceResponse? {
        if (!_currentCapabilities.value.fictionMaintenance) return null
        return withAuthorizedApi { it.retryFailedChapters(fictionId) }
    }

    suspend fun retryAllFailed(): MaintenanceResponse? {
        if (!_currentCapabilities.value.fictionMaintenance) return null
        return withAuthorizedApi { it.retryAllFailed() }
    }

    /** Re-narrate every chapter. Expensive — a 400-chapter serial is 400 conversions. */
    suspend fun reconvertAllChapters(fictionId: Int): MaintenanceResponse? {
        if (!_currentCapabilities.value.fictionMaintenance) return null
        return withAuthorizedApi { it.reconvertAllChapters(fictionId) }
    }

    /** Rewrite the ID3 tags on existing MP3s. No TTS is re-run. */
    suspend fun retagFiction(fictionId: Int): MaintenanceResponse? {
        if (!_currentCapabilities.value.fictionMaintenance) return null
        return withAuthorizedApi { it.retagFiction(fictionId) }
    }

    /** Re-run the fiction's title filter over chapters that already exist. Excludes only. */
    suspend fun applyChapterFilter(fictionId: Int, owner: SessionState? = null): MaintenanceResponse? {
        if (!_currentCapabilities.value.fictionMaintenance) return null
        return withOwnedApi(owner) { it.applyChapterFilter(fictionId) }
    }

    /**
     * Server-side search, or null when this server cannot do it.
     *
     * Null is not "no results" — the caller falls back to the local filter, which is still the
     * instant path and the only one that works offline.
     */
    suspend fun search(query: String, fictionId: Int? = null): SearchResponse? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        if (!_currentCapabilities.value.search) return null
        return withAuthorizedApi { it.search(query = trimmed, fictionId = fictionId) }
    }

    /** Every page of this search belongs to the account that submitted the term. */
    internal suspend fun browseSearchPage(term: String, offset: Int, owner: SessionState): SearchResponse =
        withContext(Dispatchers.IO) {
            check(owner.isSameSession(currentSession())) { "Sign-in changed. Search again." }
            authorizedWithSession(owner) { api, _ ->
                api.search(query = term, offset = offset.takeIf { it > 0 })
            }
        }

    /**
     * The account's stored preference blob, or null when this server cannot hold one.
     *
     * Gated on the discovered `player_preferences` capability rather than on a 404: an older server
     * answers `/api/me/preferences` perfectly well and simply drops every key it does not know, so
     * probing the endpoint would report success while the settings quietly went nowhere.
     */
    suspend fun accountPreferences(owner: SessionState? = null): Map<String, Any?>? {
        if (!_currentCapabilities.value.playerPreferences) return null
        return ifPreferencesSupported(owner) { it.accountPreferences() }?.preferences
    }

    /**
     * PATCHes [changes] and answers the echoed blob, or null when the server cannot hold it.
     *
     * [changes] must carry only the keys being changed — see `chapterFilterPatch` and friends.
     */
    suspend fun updateAccountPreferences(
        changes: Map<String, Any?>,
        owner: SessionState? = null,
    ): Map<String, Any?>? {
        if (changes.isEmpty()) return null
        if (!_currentCapabilities.value.playerPreferences) return null
        return ifPreferencesSupported(owner) { it.updateAccountPreferences(changes) }?.preferences
    }

    /**
     * Settings are optional on startup. Authorization still handles an expired session
     * before the failure reaches this boundary. Never send a remembered edit as a later login.
     */
    private suspend fun <T> ifPreferencesSupported(
        owner: SessionState?,
        block: suspend (TtsRoadApi) -> T,
    ): T? = withContext(Dispatchers.IO) {
        try {
            val session = owner ?: tokenStore.current()
            if (!session.isLoggedIn || !session.isSameSession(tokenStore.current())) return@withContext null
            val result = authorizedWithSession(session) { api, _ -> block(api) }
            result.takeIf { session.isSameSession(tokenStore.current()) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A malformed preferences blob or a server outage leaves local settings intact.
            null
        }
    }

    /**
     * The account's bookmarks, or null on a server without the `bookmarks` capability.
     *
     * Null and empty mean different things and the caller must keep them apart: null is "this
     * server cannot do bookmarks", which hides the UI; empty is "you have not made any yet".
     */
    suspend fun bookmarks(fictionId: Int? = null, chapterId: Int? = null): List<Bookmark>? {
        if (!_currentCapabilities.value.bookmarks) return null
        return withContext(Dispatchers.IO) {
            authorizedWithSession { api, session ->
                val generation = peekGeneration()
                api.bookmarks(fictionId = fictionId, chapterId = chapterId).bookmarks.also {
                    putPeeked(session.cacheKey("bookmarks:$fictionId:$chapterId"), it, generation)
                }
            }
        }
    }

    /** The last list [bookmarks] returned for these filters this session, or null if none yet. */
    @Suppress("UNCHECKED_CAST")
    suspend fun peekBookmarks(fictionId: Int? = null, chapterId: Int? = null): List<Bookmark>? {
        val key = tokenStore.current().cacheKey("bookmarks:$fictionId:$chapterId")
        return synchronized(peekCache) { peekCache[key] as? List<Bookmark> }
    }

    /** The last stats [listeningStats] returned for [weeks] this session, or null if none yet. */
    suspend fun peekListeningStats(weeks: Int = DefaultActivityWeeks): ListeningStatsResponse? {
        val session = tokenStore.current()
        val owner = StatsSessionKey(session.serverUrl, session.username, session.token ?: return null)
        return synchronized(listeningStatsCache) {
            if (listeningStatsOwner == owner) listeningStatsCache[weeks.coerceIn(MinActivityWeeks, MaxActivityWeeks)]?.response else null
        }
    }

    /**
     * The account's jump-back breadcrumbs, or null on a server without the `bookmarks` capability.
     *
     * Separate from [bookmarks] rather than a parameter on it so the two can never be confused at a
     * call site: this list is machine-written and can run to hundreds of rows, and rendering it
     * where the user's own marks belong is the bug this filter exists to prevent.
     */
    suspend fun breadcrumbs(owner: SessionState? = null): List<Bookmark>? {
        if (!_currentCapabilities.value.bookmarks) return null
        return withOwnedApi(owner) { it.bookmarks(kind = BookmarkKindAuto) }.bookmarks
    }

    /** The created bookmark, or null when the server cannot hold one. Throws on a real failure. */
    suspend fun createBookmark(
        chapterId: Int,
        positionSeconds: Double,
        label: String? = null,
        note: String? = null,
        kind: String = BookmarkKindManual,
        owner: SessionState? = null,
    ): Bookmark? {
        if (!_currentCapabilities.value.bookmarks) return null
        return withOwnedApi(owner) {
            it.createBookmark(
                CreateBookmarkRequest(
                    chapterId = chapterId,
                    positionSeconds = positionSeconds.coerceAtLeast(0.0),
                    label = label?.trim()?.takeIf { text -> text.isNotEmpty() },
                    note = note?.trim()?.takeIf { text -> text.isNotEmpty() },
                    kind = kind,
                ),
            )
        }.bookmark.also { dropPeeked("bookmarks:") }
    }

    suspend fun updateBookmark(bookmarkId: Int, label: String?, note: String?): Bookmark? {
        if (!_currentCapabilities.value.bookmarks) return null
        return withAuthorizedApi {
            it.updateBookmark(bookmarkId, UpdateBookmarkRequest(label = label, note = note))
        }.bookmark.also { dropPeeked("bookmarks:") }
    }

    /** True when the bookmark is gone. A 404 counts: it is already not there. */
    suspend fun deleteBookmark(bookmarkId: Int, owner: SessionState? = null): Boolean {
        if (!_currentCapabilities.value.bookmarks) return false
        return try {
            withOwnedApi(owner) { it.deleteBookmark(bookmarkId) }
            dropPeeked("bookmarks:")
            true
        } catch (e: HttpException) {
            // Deleting something already deleted — from the browser, or a double tap — is the
            // outcome the caller wanted, not an error to put on screen.
            if (e.code() == 404) true else throw e
        }
    }

    /**
     * This account's captured pronunciation problems, or null when the server has no capture store.
     *
     * Null and empty are deliberately different: null hides the feature, while an empty list is a
     * supported server on which the listener has not filed anything matching the filters.
     */
    suspend fun pronunciationReports(
        fictionId: Int? = null,
        includeResolved: Boolean = false,
    ): List<PronunciationReport>? {
        if (!_currentCapabilities.value.pronunciationReports) return null
        return withAuthorizedApi {
            it.pronunciationReports(
                fictionId = fictionId,
                includeResolved = includeResolved,
            )
        }.reports
    }

    /**
     * Capture where a pronunciation problem was heard, or null when the server cannot store one.
     *
     * [word] is optional by contract and must stay that way: a media-session command normally has
     * the chapter and position but no timed read-along document. Non-finite and negative positions
     * are flattened before Moshi sees them; NaN and infinity are not valid JSON, and losing the
     * entire locked-phone capture over a bad clock value would lose the only useful information.
     *
     * A real server refusal, including the open-report ceiling's 409, propagates as an
     * [HttpException] so the UI can show the backend's specific `detail`.
     */
    suspend fun createPronunciationReport(
        chapterId: Int,
        positionSeconds: Double = 0.0,
        fictionId: Int? = null,
        word: String? = null,
        note: String? = null,
        owner: SessionState? = null,
    ): PronunciationReport? {
        if (!_currentCapabilities.value.pronunciationReports) return null
        val safePosition = positionSeconds.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        return withOwnedApi(owner) {
            it.createPronunciationReport(
                CreatePronunciationReportRequest(
                    chapterId = chapterId,
                    fictionId = fictionId,
                    positionSeconds = safePosition,
                    word = word?.trim()?.takeIf { text -> text.isNotEmpty() },
                    note = note?.trim()?.takeIf { text -> text.isNotEmpty() },
                ),
            )
        }.report
    }

    /** True when the report is gone. A 404 counts because it is already not there. */
    suspend fun deletePronunciationReport(reportId: Int, owner: SessionState? = null): Boolean {
        if (!_currentCapabilities.value.pronunciationReports) return false
        return try {
            withOwnedApi(owner) { it.deletePronunciationReport(reportId) }
            true
        } catch (e: HttpException) {
            if (e.code() == 404) true else throw e
        }
    }

    /**
     * Batched, timestamped progress. Answers null when the server has no `batch_progress` support,
     * which is the caller's signal to fall back to the single-item endpoint.
     */
    suspend fun syncProgress(items: List<PlaybackSyncItem>, asSession: SessionState? = null): PlaybackSyncResponse? {
        if (items.isEmpty()) return null
        // Bound to a session, the endpoint is chosen by that session's own server's resolved
        // capabilities — the published ones may still be another server's, or the placeholder.
        val capabilities = if (asSession != null) resolvedCapabilitiesFor(asSession.serverUrl) else _currentCapabilities.value
        if (capabilities?.batchProgress != true) return null
        // [asSession] binds the request to the credentials the items were selected for; see
        // [saveProgress].
        return withContext(Dispatchers.IO) {
            authorizedWithSession(asSession) { api, _ -> api.syncProgress(PlaybackSyncRequest(items = items)) }
        }
    }

    /** How many items one `/playback/sync` call may carry against the current server. */
    fun playbackSyncBatchLimit(capabilities: ServerCapabilities = _currentCapabilities.value): Int =
        capabilities.maxPlaybackSyncItems?.takeIf { it > 0 }
            ?: DefaultPlaybackSyncBatchLimit

    /** Every mobile session on this account, or null on a server that has no devices endpoint. */
    suspend fun devices(): List<DeviceSession>? = ifDevicesSupported { it.devices() }?.devices

    /** Revokes one session. False means the server has no devices endpoint, not that it refused. */
    suspend fun revokeDevice(tokenId: Int): Boolean =
        ifDevicesSupported { it.revokeDevice(tokenId) } != null

    /**
     * Revokes every *other* mobile session.
     *
     * One server-side call rather than a loop of deletes, precisely so the client cannot get the
     * "which one am I" question wrong: the token making the request is the one kept.
     */
    suspend fun revokeOtherDevices(): Boolean =
        ifDevicesSupported { it.revokeOtherDevices() } != null

    /**
     * Run a devices call, answering null when the server has never heard of the endpoint.
     *
     * The devices API is additive and `api_version` did not change with it, so there is no version
     * to test against — a 404 is the only signal that the backend predates it. Treating that as
     * "not supported" lets the screen say so instead of showing an HTTP error the user cannot act
     * on. Anything else, including a 401, keeps its normal meaning.
     */
    private suspend fun <T> ifDevicesSupported(block: suspend (TtsRoadApi) -> T): T? = try {
        withAuthorizedApi(block)
    } catch (e: HttpException) {
        if (e.code() == 404) null else throw e
    }

    /** A screen's row IDs and delayed responses belong to the login that displayed them. */
    private suspend fun <T> withOwnedApi(owner: SessionState?, block: suspend (TtsRoadApi) -> T): T {
        if (owner == null) return withAuthorizedApi(block)
        return withContext(Dispatchers.IO) {
            val current = tokenStore.current()
            check(owner.isSameSession(current)) { "Sign-in changed. Try again." }
            val result = authorizedWithSession(current) { api, _ -> block(api) }
            // A late list must not be used to prune IDs after another account has signed in.
            check(owner.isSameSession(tokenStore.current())) { "Sign-in changed. Try again." }
            result
        }
    }

    private suspend fun <T> withAuthorizedApi(block: suspend (TtsRoadApi) -> T): T =
        withContext(Dispatchers.IO) { authorized(block) }

    /**
     * Runs an authenticated call, turning a server-side 401 into a forced sign-out.
     *
     * A 401 on an authenticated endpoint means the stored token is no longer valid — expired after
     * 90 days unused, revoked from another device, or the server database was reset — so retrying
     * can never succeed. Dropping the token lets the session observer in `TtsRoadApp` fall back to
     * the login screen (which also stops playback) instead of every screen showing "HTTP 401
     * Unauthorized" until the user finds Settings > Sign out.
     *
     * The server distinguishes those cases in the 401 body, so the reason is carried through to
     * the login screen rather than reduced to a generic "signed out".
     *
     * [login] deliberately does not go through here: it answers 401 for a wrong password and
     * for `totp_required`, neither of which should clear a stored session.
     */
    private suspend fun <T> authorized(block: suspend (TtsRoadApi) -> T): T =
        authorizedWithSession { api, _ -> block(api) }

    private suspend fun <T> authorizedWithSession(
        block: suspend (TtsRoadApi, SessionState) -> T,
    ): T = authorizedWithSession(null, block)

    /**
     * As [authorized], but made as [asSession] when given: the API is built with that session's
     * [RequestAuth] tag, so the network interceptor attaches exactly its credentials (and only on
     * its own origin) even if another account signs in while the call is in flight. A 401 ends
     * the session only if that credential is still the current one.
     */
    private suspend fun <T> authorizedWithSession(
        asSession: SessionState?,
        block: suspend (TtsRoadApi, SessionState) -> T,
    ): T {
        val session = asSession ?: tokenStore.current()
        require(session.isLoggedIn) { "Not logged in" }
        return try {
            block(api(session.serverUrl, session), session)
        } catch (e: HttpException) {
            if (e.code() == 401) {
                // A password change deliberately rotates this credential. A request that began
                // just before the rotation can come back 401 just after the fresh token was saved;
                // it must not erase that newer session. Only the token that actually failed is
                // allowed to end the session.
                endSessionIfCurrent(
                    session.serverUrl,
                    requireNotNull(session.authorizationHeader),
                    parseSessionEnd(e.response()?.errorBody()?.string()),
                )
            }
            throw e
        }
    }

    private fun String.attachmentFilename(): String? {
        val encoded = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE)
            .find(this)?.groupValues?.get(1)
        if (encoded != null) {
            return runCatching { java.net.URLDecoder.decode(encoded, Charsets.UTF_8.name()) }.getOrNull()
        }
        return Regex("filename=\\\"([^\\\"]+)\\\"|filename=([^;]+)", RegexOption.IGNORE_CASE)
            .find(this)
            ?.groupValues
            ?.drop(1)
            ?.firstOrNull { it.isNotBlank() }
            ?.trim()
    }

    private fun api(baseUrl: String, session: SessionState? = null): TtsRoadApi {
        val normalized = normalizeBaseUrl(baseUrl)
        return synchronized(apiCache) {
            val cached = apiCache.getOrPut(normalized) {
                CachedApi(
                    Retrofit.Builder()
                        .baseUrl(normalized)
                        .client(client)
                        .addConverterFactory(MoshiConverterFactory.create(moshi))
                        .build(),
                )
            }
            if (apiCache.size > ApiCacheServerLimit) {
                val oldest = apiCache.entries.iterator()
                oldest.next()
                oldest.remove()
            }
            if (session == null) return@synchronized cached.unauthenticated
            val authServerUrl = normalizeBaseUrl(session.serverUrl)
            val authorizationHeader = session.authorizationHeader
            cached.authenticated?.let {
                if (it.auth.serverUrl == authServerUrl &&
                    it.auth.authorizationHeader == authorizationHeader
                ) {
                    return@synchronized it.service
                }
            }
            val auth = RequestAuth(authServerUrl, authorizationHeader)
            val service = cached.retrofit.newBuilder()
                .callFactory(Call.Factory { request ->
                    client.newCall(request.newBuilder().tag(RequestAuth::class.java, auth).build())
                })
                .build()
                .create(TtsRoadApi::class.java)
            cached.authenticated = CachedAuthenticatedApi(auth, service)
            service
        }
    }
}

/** Shown for a 429 from an account-security call that carried no `detail` of its own. */
private const val TooManyAttemptsMessage = "Too many failed attempts. Wait a few minutes and try again."
