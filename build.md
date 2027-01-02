# TTSRoad Android Build Brief

This file is the handoff brief for creating a separate native Android repository for TTSRoad. The backend in this repo now exposes a mobile API designed for a sideloaded Android app with Android Auto media support.

## Goal

Build a private Android app that talks natively to TTSRoad's FastAPI backend. Do not use the podcast RSS feed as the app's primary data source. The app will only be installed manually on one phone, so it does not need Play Store release work.

Target app behavior:

- Phone UI for server setup, login, fiction list, chapter list, playback, and resume state.
- Android Auto support through a native media service.
- Stream MP3 audio from TTSRoad using bearer-token authentication.
- Save playback progress back to TTSRoad.
- Keep admin-heavy workflows out of Android Auto. Optional phone-only admin features can come later.

## Recommended Stack

Use a native Android project, not Expo Go.

- Kotlin
- Gradle Kotlin DSL
- Jetpack Compose for phone UI
- AndroidX Media3 / ExoPlayer for playback
- `MediaLibraryService` and `MediaSession` for Android Auto
- Retrofit or Ktor client for JSON API calls
- OkHttp for authenticated audio streaming headers
- DataStore for server URL and bearer token storage
- Coil for cover images
- Optional later: Room and Media3 cache for offline downloads

Project location: this repository root.

## Backend Assumptions

The backend server must be reachable from the phone over HTTPS for real use. Local HTTP is fine for LAN testing if Android network security config allows it.

The Android app should let the user enter a base URL, for example:

```text
https://ttsroad.example.com
```

All API paths below are relative to that base URL.

Use this header for authenticated API and audio requests:

```http
Authorization: Bearer <token>
```

## Capability discovery — call this first

Before presenting optional features, call:

```http
GET /api/mobile/capabilities
```

This endpoint is unauthenticated so it can also be used while validating a server URL. Call it
again after login before loading the library. Cache the result per base URL, and refresh it when
`server.version` changes or periodically:

```json
{
  "api_version": 1,
  "server": {
    "name": "TTSRoad",
    "version": "1.5.7",
    "base_url": "https://ttsroad.example.com",
    "instance_id": "3f0c9a52-7d1e-4f63-9a0b-2c4e8d6b1f70"
  },
  "capabilities": {
    "readalong": true,
    "search": false,
    "bookmarks": false,
    "delta_sync": false,
    "batch_progress": false,
    "audio_content_hash": false,
    "device_management": true,
    "session_proof": true
  },
  "limits": {
    "max_chapters_per_page": 200,
    "max_epub_bytes": 104857600
  }
}
```

Treat an unknown capability as `false` and ignore keys the client does not recognise. A `404` means
an older server: continue with the baseline API and treat every optional capability as `false`.
Never use `api_version` as a proxy for an additive feature — it tracks breaking changes to the
baseline, so inferring an additive one from it lights up UI the server cannot serve.

### Server identity and session proof (server 1.5.7+)

`server.instance_id` (in capabilities, the login response and `/api/mobile/library`) is a random
UUID the server mints on first start and keeps in its database: stable across restarts and
`BASE_URL` changes, different between installs. `base_url` is configuration — every unconfigured
install reports `http://localhost:8787` — so the app records `instance_id` at sign-in and prefers it
when checking another address of the signed-in server (#437). Absent on older servers; the app then
falls back to comparing `base_url`, and refuses a placeholder one.

When capability `session_proof` is true, an address can prove it holds this phone's session without
being sent the token:

```http
POST /api/mobile/session-proof
Content-Type: application/json

{"device_id": 42, "nonce": "<base64url of 32 fresh random bytes>"}
```

Send **no** `Authorization` header. Always `200 {"proof": "<base64url, unpadded>", "instance_id": "…"}`;
an unknown, revoked or expired `device_id` gets a non-matching proof rather than an error. The client
computes:

```text
key      = lowercase hex SHA-256 of the UTF-8 token, as its 64 ASCII bytes (not the 32 raw bytes)
msg      = "ttsroad-session-proof" + 0x00 + the decoded nonce bytes
expected = base64url-without-padding(HMAC-SHA256(key, msg))
```

compares it in constant time, and accepts the address only if the proof matches **and**
`instance_id` is the recorded one; only then does it call `/api/mobile/me` there with the token.
`422` for a nonce outside 16–64 bytes or a non-positive `device_id`; `429` with `Retry-After` (30
requests per 15 minutes per IP, and while that IP is login-throttled) — a refusal, never a reason to
send the token instead. Sessions without a stored `device_id` fall back to the identity comparison.

## Mobile API

### Login

```http
POST /api/mobile/login
Content-Type: application/json
```

Request:

```json
{
  "username": "admin",
  "password": "password",
  "device_name": "Pixel 8"
}
```

Success response:

```json
{
  "token": "ttsr_...",
  "token_type": "bearer",
  "device_id": 42,
  "expires_at": "2026-10-26T12:00:00Z",
  "user": {
    "id": 1,
    "username": "admin",
    "is_admin": true
  },
  "server": {
    "name": "TTSRoad",
    "base_url": "https://ttsroad.example.com",
    "api_version": 1,
    "instance_id": "3f0c9a52-7d1e-4f63-9a0b-2c4e8d6b1f70"
  }
}
```

Store `token` in DataStore. Never log it.

`device_id` identifies this token among the account's mobile sessions; store it so the device list
can mark the current row, and so another address can be asked for a session proof. `expires_at` is when the token lapses **if it goes unused** — tokens last
90 days, and every authenticated request silently renews the expiry. Store it for display only. Do
not build a refresh loop around the absolute timestamp: an app in daily use will never reach it, and
a client that pre-emptively signed out on it would be wrong far more often than right.

Both fields are absent on servers that predate the devices endpoints. Treat them as optional.

Errors:

- `401` invalid credentials
- `401` with `detail.code == "totp_required"` when 2FA is enabled — resubmit with `totp_code`. This
  is **not** a dead session and must not clear stored credentials.
- `429` throttled, with `Retry-After`

### Logout

```http
POST /api/mobile/logout
Authorization: Bearer <token>
```

Response:

```json
{
  "status": "ok",
  "revoked": true
}
```

### Expired Or Revoked Sessions

An authenticated request whose bearer token can no longer be used answers `401` with a structured
body, so the client can tell a dead session apart from a bad password:

```json
{
  "detail": {
    "message": "This device session expired. Sign in again.",
    "reason": "token_expired"
  }
}
```

`reason` is one of:

| `reason`         | Meaning                                                              |
| ---------------- | -------------------------------------------------------------------- |
| `token_expired`  | Unused for 90 days. Any authenticated request would have renewed it.  |
| `token_revoked`  | Signed out from the web console or another device's session list.     |
| `invalid_token`  | Not recognised at all — a reset database, or a mangled value.         |

On any of these: clear the stored credential, **stop retrying**, and show `message`. Retrying can
never succeed, and the app should land on the login screen with the reason rather than leaving every
screen showing "HTTP 401 Unauthorized".

An unrecognised or absent `reason` still means the token does not work — sign out, and fall back to
generic wording. Only the explanation is lost.

This applies to JSON API requests **and** to bearer-authenticated `/audio/...` requests. A 401 on an
audio stream must take the same route: it is not a transient network failure, and must not enter the
player's retry backoff.

### Current User

```http
GET /api/mobile/me
Authorization: Bearer <token>
```

Response:

```json
{
  "user": {
    "id": 1,
    "username": "admin",
    "is_admin": true
  }
}
```

### Library

```http
GET /api/mobile/library
Authorization: Bearer <token>
```

Use this as the app home payload. It contains fictions, continue-listening items, and recent chapters.

Important fields:

- `fictions[]`: all tracked fictions with counts and cover URLs.
- `continue_listening[]`: resume/up-next items. Items may include `audio` with an authenticated stream URL.
  **Ordered most recently listened first**: one item per fiction with listening history, sorted by
  the `last_listened_at` of the chapter it resumes (or the fiction's latest listening activity when
  nothing is mid-chapter), newest first. Clients may take the first item as "the book to resume" —
  the media service's playback resumption does exactly that. Since server 1.15.2, a pause in the
  first five seconds or a rewind of a started, unfinished chapter to zero keeps its place. An
  explicit mark-unplayed clears the chapter's listening timestamp.
- `recent_chapters[]`: recent backend chapters, including status.

**`last_chapter_at` is the one clock on a fiction that means "this book gained a chapter."** It is
`max(created_at)` over the fiction's non-excluded chapters, ISO-8601 with a trailing `Z` like every
other timestamp here, and `null` for a fiction that has none yet. Order a "what's new" shelf on it.

Do **not** use `updated_at` for that. It is an `onupdate` row clock: the poller writes
`last_polled_at` on every cycle before it knows whether anything arrived, which bumps `updated_at`
on every enabled fiction every sweep. That makes it right for the delta cursors below — a row that
moved for any reason has to come back down — and wrong as an answer to "which of my books has a new
chapter".

A server predating TTSRoad#189 omits `last_chapter_at`. Treat an absent key as **unknown** and sort
those entries to the tail; never render or order one as an epoch. The client cannot reconstruct the
value from anything else in this payload, so an order that depends on it degrades to the server's
own order on such a deployment rather than to a wrong one.

Each fiction's caller-scoped `progress` object also carries `last_listened_at`: the newest playback
clock across this account's chapters in that fiction, ISO-8601 with a trailing `Z`, or `null` when
this account has never listened. Order **Recently listened** on it with nulls last. It is nested
under `progress`, not flattened onto the fiction, because another account hearing the same shared
book must not move this listener's shelf. Servers predating TTSRoad#339 omit it; that is also
unknown, never an epoch.

Audio object shape:

```json
{
  "filename": "0001.mp3",
  "path": "/audio/my-fiction/0001.mp3",
  "url": "https://ttsroad.example.com/audio/my-fiction/0001.mp3",
  "requires_bearer_auth": true
}
```

Even when `url` is absolute, still attach the bearer token header when streaming.

### Fiction Chapters

```http
GET /api/mobile/fictions/{fiction_id}/chapters?playable_only=false&include_excluded=false
Authorization: Bearer <token>
```

Use `playable_only=true` for Android Auto browse trees and playback queues.

An administrator with `chapter_maintenance` can open **Excluded chapters**. It requests a fresh
`include_excluded=true` list without a sync cursor and shows only excluded rows. This list is
independent of the normal chapter cache, feed, queue and bulk actions. To include a chapter,
send `POST /api/mobile/chapters/{chapter_id}/exclude` with `{"excluded":false}`, then refresh
both lists. Setting the flag to true and reapplying a book’s title filter both require confirmation
because they affect every listener. The filter leaves existing exclusions in place.

Any listener can retry a failed conversion through `POST /api/mobile/chapters/{chapter_id}/retry`.
A finished recording requires admin confirmation before it returns to processing and becomes
unavailable for new playback. The app skips pending, processing and excluded chapters. A `409`
includes a reason in `detail`. Show that reason and refresh the chapter list.

Response:

```json
{
  "api_version": 1,
  "fiction": {
    "id": 1,
    "title": "Example Fiction",
    "author": "Author",
    "slug": "example-fiction",
    "cover_image_url": "https://...",
    "total_chapters": 120,
    "done_chapters": 118
  },
  "total": 118,
  "chapters": [
    {
      "id": 10,
      "fiction_id": 1,
      "title": "Chapter 1",
      "chapter_number": 1,
      "display_number": 1,
      "player_index": 0,
      "status": "done",
      "playable": true,
      "audio_duration": 1420.5,
      "audio_duration_label": "23:40",
      "audio_filesize": 12345678,
      "audio": {
        "filename": "0001.mp3",
        "path": "/audio/example-fiction/0001.mp3",
        "url": "https://ttsroad.example.com/audio/example-fiction/0001.mp3",
        "requires_bearer_auth": true
      },
      "playback": {
        "position_seconds": 120.0,
        "is_played": false,
        "last_listened_at": "2026-06-23T12:00:00Z",
        "updated_at": "2026-06-23T12:00:01Z",
        "client_updated_at": "2026-06-23T12:00:00Z",
        "remaining_seconds": 1300.5,
        "remaining_label": "21:40"
      }
    }
  ]
}
```

For an unheard chapter the server can send an all-zero playback row with all three dates null.
A reset clears `last_listened_at` but can retain its edit time in `client_updated_at` or
`updated_at`. These clocks are optional. Compare a confirmed reset with the time of a local
pause before deciding whether to reuse the queue.

### Fiction Metadata Editing

Admin-only. `is_admin` on `GET /api/mobile/me` says whether this account may use any of it; the
`fiction_management` capability says whether the server has the routes at all. A client needs both
before it offers the controls — the server enforces admin either way, so hiding them only avoids
offering a button that 403s.

```http
PATCH /api/mobile/fictions/{fiction_id}
Authorization: Bearer <token>
Content-Type: application/json

{
  "title": "Ashfall",
  "author": "R. Vane",
  "description": "A city under ash.",
  "tags": ["Fantasy", "Slow burn"],
  "clear_overrides": ["description"]
}
```

Every field is optional, and an absent or `null` field is left alone. An **empty string** clears
`author` and `description`; an **empty array** clears `tags`. A blank `title` is a `400` — a fiction
has to be called something. The server trims tags, drops duplicates case-insensitively, and caps
them at 50 of 100 characters, so echo its answer rather than the request.

The response is the fiction as the server now holds it:

```json
{
  "api_version": 1,
  "status": "ok",
  "fiction": {
    "id": 7,
    "title": "Ashfall",
    "metadata_overrides": ["title", "description"]
  }
}
```

**`metadata_overrides` is the point of the feature.** It lists the fields a human has edited —
drawn from `title`, `author`, `description`, `cover_image_url`, `tags` — and the server stops
refilling exactly those from the source on every poll. It rides on every fiction payload, not just
this one.

Two consequences for a client:

- **Send only what changed.** A `PATCH` marks each field it *sets* as hand-edited. Sending an
  untouched field freezes it against its own updates, for every account, until someone clears it.
  The editor saves each touched field with the value it replaced. When it reopens, untouched
  fields come from the restored book. Before saving, the app reads the current fiction from
  `GET /api/mobile/fictions/{fiction_id}/chapters?limit=1`, skips values already on the server
  and asks before replacing any field that changed there too. It checks again on confirmation.
  The server has no conditional PATCH, so this cannot detect a change between the read and write.
- **`clear_overrides` is the undo, and it is not a revert.** It removes names from the list so the
  next poll may refill them. It does not restore the previous value: what is stored now stays until
  the source replaces it. Say so before doing it.

Cover art is an upload, not a URL field — a pasted link renders in a browser and then fails to
embed in any MP3, because the ID3 writer only fetches art from hosts a source adapter allows:

```http
POST /api/mobile/fictions/{fiction_id}/cover
Authorization: Bearer <token>
Content-Type: multipart/form-data

file=<jpeg|png|webp|gif, 10 MB max>
```

The part must be named exactly `file`. Answers the same `{api_version, status, fiction}` envelope,
with the new `cover_image_url`. A non-image is a `400`, and anything over the ceiling is a `413`, so
check the type and size before spending a mobile connection on them.

This is all additive — `api_version` stays `1`. Against an older server:

- the cover route `404`s, which means "no cover uploads here", not "no such fiction";
- the `PATCH` accepts `description`, `tags` and `clear_overrides`, drops them, and answers `ok`.
  The echoed fiction is the only place the difference shows: **no `metadata_overrides` key means the
  server cannot hold a hand-edited field**, and a client should not offer one. Note that absent and
  `[]` are different answers — the second means "nothing has been edited yet".

### Deleting a book for everyone

Both **Delete book** and **Never again → Remove from server** ask the admin to confirm the same
shared loss. Before confirmation, the app requests an optional estimate with the session bearer.

```http
GET /api/fictions/{fiction_id}/deletion-preview
Authorization: Bearer <token>
```

The app reads `fiction_id`, `source_deleted`, `cover_deleted` and `total_label`. The two flags
identify the original EPUB and cover files that will be removed. Shared files are spared. The
storage estimate covers audio, EPUB and cover files only. A timeout, missing route or malformed
preview falls back to a warning about any unshared files. Both routes also remove all chapters
(including excluded ones), a Publisher manuscript, completed exports and every listener's saved
positions and bookmarks. Fiction Hunt retains its listening history, reviews and ratings.

```http
DELETE /api/mobile/fictions/{fiction_id}
Authorization: Bearer <token>
```

The mobile route requires `fiction_management` and answers with
`{"api_version":1,"status":"ok","fiction_id":7,"deleted":true}`. An already missing book
(`404`) is also gone. Never again reports `removed` on its own route. Only a confirmed removal
clears the matching session, widget and cached shelves. Local downloads are independent.

### Importing an EPUB

Admin-only, and gated on its own capability: `epub_upload` is deliberately separate from
`fiction_management`, because a deployment may accept JSON fiction CRUD without accepting files.
A client needs the flag *and* `is_admin` before it offers the control.

```http
POST /api/mobile/fictions/upload-epub
Authorization: Bearer <token>
Content-Type: multipart/form-data

file=<the .epub, 100 MB max>
```

The part must be named exactly `file`. `voice`, `rate` and `enabled` are optional form fields; left
out, the server applies its own defaults. `strip_repeated_sections` is a fourth, sent only on a
server with `import_scan` — see "Removing repeated sections before narrating". Answers `201` with the same `{api_version, status,
fiction}` envelope as `POST /api/mobile/fictions`, carrying the fiction the book became — chapters
are split out of the EPUB and queued for narration in the background.

Two of the server's rules matter on the client side:

- **The filename decides, not the content type.** Anything whose name does not end in `.epub` is a
  `400`, and the `Content-Type` of the part is never inspected. A document provider that reports an
  EPUB as `application/octet-stream` is common, so filter the picker loosely and check the name.
- **The ceiling is published.** `limits.max_epub_bytes` is there so a client can refuse an oversized
  file *before* uploading it; the server answers `413` only after the bytes have arrived. Fall back
  to 100 MB when a server offers the route without publishing the limit.

A book the server has seen before is a `409` — it deduplicates on the content hash of the file, so
this means "already in the library", not "that failed". Show the `detail` verbatim.

### Adding a fiction by URL

Admin-only, behind `fiction_management`. The body is the web form's, and since #564 the app's
add-book sheet asks the same question in the same words — "Where should listening start?" — so a
book added from the phone and from the browser start in the same place.

```http
POST /api/mobile/fictions
Authorization: Bearer <token>
Content-Type: application/json

{
  "fiction_url": "https://www.royalroad.com/fiction/12345/…",
  "sync_limit": 25,
  "sync_direction": "last",
  "skip_announcements": true,
  "voice": "en-GB-SoniaNeural",
  "rate": "+0%",
  "enabled": true
}
```

| Choice on the sheet | `sync_limit` | `sync_direction` |
| --- | --- | --- |
| From the beginning (the default) | omitted | omitted |
| Only recent chapters | `10` | `"last"` |
| Only import *N*, first or last | *N* (1–9999) | `"first"` or `"last"` |

**An omitted `sync_limit` is the whole backlog**, not "no preference" — the server branches on its
presence. `skip_announcements` imports "Hiatus" and "New story is out" posts excluded rather than
narrated; it defaults to on server-side and the app sends it either way. `voice` and `rate` are left
out unless the user touched them, so `DEFAULT_VOICE` and `DEFAULT_RATE` stay the server's to decide.

The phone restores the URL, count, direction, mode and narration options together. A partial count
outside 1–9999 disables Add. A running submission survives activity recreation and is never replayed
automatically. If the process was lost during submission, check the library before retrying. An
incoming link waits for an open form to finish or close. A link received before discovery succeeds
can be reviewed or cancelled after connectivity returns.

On a server with Fiction Hunt (1.8.0+), the first press of Add asks
`GET /api/me/hunt/known` before it sends this request. A book this account once DNF'd, swore off
or simply heard is shown instead, and a second press adds it anyway. See "A book met before".

### Removing repeated sections before narrating (capability: `import_scan`, server 1.6.4+)

An author who pastes a Patreon plug under every chapter, or a fan fiction that opens every chapter
with "I don't own Marvel…", used to be dealt with after the book was narrated, on the web's Text
Tools page. A capable server can do it at add time: it downloads every chapter first, narrates
nothing meanwhile, finds what the chapters repeat at their beginnings and endings, writes cleaning
rules for it, and only then converts.

- `POST /api/mobile/fictions` takes `"strip_repeated_sections": true`.
- `POST /api/mobile/fictions/upload-epub` takes a form field of the same name with the value `true`.
- The app sends it **only when the switch is on and the server advertises `import_scan`**; otherwise
  the field is absent and both requests are byte-for-byte what they were. A server without the
  capability ignores the field and converts at once, so the switch is hidden there, and a
  remembered "on" is dropped in the repository rather than sent.
- The switch is off the first time and its last position is remembered on the device (with the
  browse settings, since that is the screen the add form lives on). One answer covers the sheet and
  the EPUB upload.

Every fiction payload then carries `import_scan`: `null` (never asked), `"pending"` (being
downloaded and read — **no chapter is converting yet**) or `"done"`. Only `"pending"` means anything
to the app; anything else, including a value this build has never seen, shows nothing.

```http
GET /api/mobile/fictions/{fiction_id}/import-scan
Authorization: Bearer <token>
```

```json
{"api_version": 1, "fiction_id": 12, "state": "pending", "total": 412, "downloaded": 137}
```

Any signed-in account. `total` and `downloaded` count chapters and are `0` unless `state` is
`"pending"`; `total` is `0` while the chapter list has not arrived. The book screen polls this every
five seconds while its fiction is pending and it is in the foreground, shows "Downloading the whole
book before narrating any of it: 137 of 412 chapters", and pulls the chapter list once when the
state stops being pending. A failed poll is no answer — never "finished". There is no push event.
The server gives up waiting on an unreadable source after four polls and converts what it has, so
the note cannot stay for ever.

### Voices, the default voice and favourites

```http
GET /api/mobile/voices
Authorization: Bearer <token>
```

```json
{
  "api_version": 1,
  "voices": [{"name": "en-GB-SoniaNeural", "locale": "en-GB", "gender": "Female"}],
  "default_voice": "en-GB-SoniaNeural",
  "default_rate": "+0%"
}
```

`default_voice` and `default_rate` arrive from server 1.6.1 and are absent before it. They are what
a fiction gets when none is chosen, and exist so a picker opened for a new book can say *which* voice
that is: the app tags the row "Default" and marks it as the one in force. On a server that does not
send them the button says "server default" and no row is tagged — the app never guesses.

Starred narrators are an account preference, not app state:

```http
PATCH /api/me/preferences
{"voice_favourites": ["en-US-BrianNeural", "en-GB-SoniaNeural"]}
```

The same key the web picker reads and writes, so a voice starred on the phone is starred in the
browser. Newest first, at most 12; the server canonicalises, de-duplicates and caps the list and
echoes the stored blob, and the echo is what the app shows. The key is deliberately outside
`AccountPreferenceKeys.Synced` — there is no local copy to reconcile — and a server that holds
account preferences but predates the key drops it silently, which the app reads from the echo and
reports as not saved rather than as a star.

### Re-narrating a fiction

`POST /api/mobile/fictions/{id}/reconvert-all` answers `{status, fiction_id, reset_count,
deferred_count}`. `reset_count` is every chapter the request touched. `deferred_count` (server
1.6.0+) is how many of those **keep their audio and stay playable** until the server's scheduler
re-narrates each one in the background; the difference is chapters that had no audio to keep and
were simply queued. Before 1.6.0 the field is absent and every chapter left the player at once. The
app words its warning and its confirmation from the server's version and from this count.

### Up Next

When `queue` is advertised, `GET /api/mobile/queue` returns the ordered `items`.
Use the positive queue row `id` for remove and reorder and `chapter_id` for playback.

At the end of a book, `POST /api/mobile/queue` with `{"action":"advance"}` consumes the
head or uses the account's `when_empty` preference. For `status: "playing"`, the
returned `item` can have a null or absent `id` for either `source: "queue"` or
`source: "continue"`. It still has `fiction_id`, `chapter_id`, `audio` and the saved
position. The remaining `items` retain their own row IDs. An empty queue set to stop
returns `status: "empty"` with a null item. The server commits before the response
arrives, so a client must avoid automatically replaying a failed advance.

### Save Playback Progress

```http
POST /api/mobile/playback/progress
Authorization: Bearer <token>
Content-Type: application/json
```

Request:

```json
{
  "fiction_id": 1,
  "chapter_id": 10,
  "position_seconds": 180.5,
  "is_played": false
}
```

Response:

```json
{
  "status": "saved",
  "chapter_id": 10
}
```

Call this periodically during playback, on pause, and near completion. Mark `is_played=true` when playback reaches the app's completion threshold, for example 96% or last 20 seconds.

**Conflicts with other devices (server 1.5.11+, TTSRoad#473/#474; client #526).** The app sends
an optional `client_updated_at` (ISO-8601 UTC, at most 3 fractional digits) on every save: the
moment the position was read off the player, not the moment it is sent. A 1.5.11 server applies it
only if strictly newer than what it holds; otherwise it answers `200`
`{"status": "stale", "reason": "newer_server_position", "chapter_id", "server_state": {...}}`, and
the app drops that queued save rather than retrying it. An older server ignores the field and stays
last-write-wins. `POST /api/mobile/playback/sync` (preferred when `batch_progress` is advertised)
already orders by the same stamp.

Every progress answer may also carry `other_device`: `null`, or
`{"device", "chapter_id", "position_seconds", "last_listened_at", "window_seconds"}` for the newest
position another token (or the web player, `"Web"`) moved in that fiction within the window.
`/playback/sync` returns it as an object keyed by fiction id (string). No capability flag: an absent
key means an older server and nothing happens. The app treats the first report after local play
starts as a baseline (the other device may have just stopped); if a later save sees a different
report for the playing fiction, it pauses, says "Paused: now playing on <device>", and skips the
save that pause would make. It is advisory; the server never locks anything.

### Chapter Read-Along

Gated on the `readalong` capability. Do not call it on a server that does not advertise the flag.

```http
GET /api/mobile/chapters/{chapter_id}/readalong
Authorization: Bearer <token>
If-None-Match: "<etag>"
```

Response:

```json
{
  "api_version": 1,
  "chapter": {
    "id": 10,
    "fiction_id": 1,
    "title": "Chapter 1",
    "chapter_number": 1,
    "audio_duration": 1420.5,
    "has_timings": true,
    "timing_version": 1
  },
  "text": "The knight rode north.\n\nSnow fell on the pass.",
  "paragraphs": [[0, 22], [24, 46]],
  "cues": [[0, 3, 0.0], [4, 10, 0.42], [11, 15, 0.98]]
}
```

`paragraphs` are `[char_start, char_end]` and `cues` are `[char_start, char_end, start_seconds]`,
both indexing into the same `text` string. Ranges are half-open **Unicode code-point offsets**,
matching Python string indexing, not UTF-16 code units, UTF-8 bytes, or grapheme clusters. The example
text above has exactly **46 code points**: its paragraphs are `[0, 22)` and `[24, 46)`.
They are bare arrays rather than objects because a chapter runs to tens of thousands of cues and
object keys would roughly triple the payload.

Android converts both kinds of wire spans to UTF-16 once when constructing `ReadAlongDocument`,
using a shared O(n) code-point-boundary map. All document spans and tap offsets then use UTF-16,
matching Kotlin strings and Compose. The disk cache keeps the unmodified response in code-point
units; rebuilding a cached document uses the same conversion, never a second conversion of spans
already in UTF-16.

Rules the client depends on:

- Offsets must be finite integers with `0 <= char_start < char_end <= code_point_length(text)`.
  Invalid cue rows are dropped, not rounded or clamped into unrelated words.
- Paragraphs must be ordered, disjoint, and cover all non-whitespace text. Whitespace gaps and padding
  are allowed. Any malformed row, overlap, backward span, or uncovered prose makes Android replace
  the entire paragraph list with text-derived paragraphs, rather than hide or duplicate prose.
  Coverage and order validation is linear in text length plus paragraph count.
- A cue's **end time is the next cue's start time**; the last cue runs to `audio_duration`.
- Cues are **sorted by start time**, so lookup is a binary search. Android sorts on load and then
  drops spatially backward or overlapping ranges. Consecutive **identical** ranges are valid:
  pronunciation expansion can map several spoken units to the same original term. A tap on that
  term seeks to the first retained cue of the expansion.
- Cue start times must be **finite and nonnegative**, in **media seconds**, so a listener at 2x
  needs no adjustment. Android rejects starts above `Long.MAX_VALUE / 1000.0`, which no supported
  millisecond position can reach. `seekMillisForOffset` selects the **first nonnegative integer
  millisecond** whose `ms / 1000.0 >= start_seconds`, using the same floating-point conversion as
  highlight lookup. It checks and corrects the rounded-up product in both directions, with a bounded
  binary-search fallback for large timestamps. This avoids both seeking before a fractional start
  and unnecessarily delaying an exactly reachable start. The seconds API retains the original precision.
- `cues` is `[]`, never absent, for a chapter with no timings. Still show the text; there is just
  nothing to follow.
- Where a pronunciation rule applies, cues point at the **original** term, not what was spoken: the
  reader sees "INT" while the listener hears "Intelligence", and the highlight covers "INT" for the
  whole spoken word.
- Open a saved document for this account first, then revalidate its strong `ETag` with
  `If-None-Match`. A `304` keeps the same document. After a recording replacement completes, the old
  text can still be read, but its timings and `ETag` are retired until the new document is fetched.
  The automatic download uses the same network requirements as the audio.
- A `404` is an ordinary answer meaning this chapter has no read-along. It is not an error and must
  not be surfaced as one.

`GET /api/mobile/fictions/{id}/chapters` also carries `has_timings` per chapter, so the reader
affordance can be decided without a request per row.

### Mark Played/Unplayed

```http
POST /api/mobile/playback/mark
Authorization: Bearer <token>
Content-Type: application/json
```

Request:

```json
{
  "chapter_ids": [10, 11, 12],
  "played": true
}
```

Response:

```json
{
  "status": "ok",
  "played": true,
  "chapter_ids": [10, 11, 12],
  "count": 3
}
```

Before a bulk change, load the current chapter states and send only IDs that need changing.
Marking an already played chapter can replace its original listening date. Marking an unfinished
chapter unplayed can erase its saved position. Only apply the IDs acknowledged in `chapter_ids`.
An undo after Jump back also checks that the current listening timestamp matches a completion
observed by this phone in the interrupted session.

### Device Sessions

Lists and revokes the account's mobile sign-ins. Additive: `api_version` stays `1`, so there is no
version to test against — a `404` is the only signal that the backend predates these endpoints, and
the client should degrade quietly (say "not supported") rather than surface an HTTP error.

```http
GET /api/mobile/devices
Authorization: Bearer <token>
```

Response:

```json
{
  "api_version": 1,
  "devices": [
    {
      "id": 42,
      "device_name": "Pixel 8",
      "created_at": "2026-07-01T09:15:00Z",
      "last_used_at": "2026-08-01T18:04:00Z",
      "expires_at": "2026-10-30T09:15:00Z",
      "last_ip": "192.168.1.24",
      "status": "active",
      "is_current": true
    }
  ]
}
```

`is_current` marks the session making the request — match it against the `device_id` stored at login
as a second opinion. `last_ip` is null until the session has actually been used; treat every field
but `id` as optional.

Revoke one session:

```http
DELETE /api/mobile/devices/{token_id}
Authorization: Bearer <token>
```

Revokes that session if it belongs to the current user. Refetch the list afterwards rather than
guessing what survived.

Revoke every other session:

```http
POST /api/mobile/devices/revoke-others
Authorization: Bearer <token>
```

Revokes every **other** mobile session, deliberately keeping the token used for the request. This is
one server-side call rather than a client-side loop of deletes precisely so the client cannot get
the "which one am I" question wrong.

### Per-fiction notification settings and backlog alarms

Gate these bearer-authenticated routes on `backlog_notifications` and following the fiction:

```http
GET /api/fictions/{fiction_id}/notification-settings
PATCH /api/fictions/{fiction_id}/notification-settings
```

PATCH accepts only `mode` (`every`, `off`, or `backlog`) and `backlog_hours` (finite, greater than
zero and at most 1000). Send both fields; omitted hours default to 2 rather than preserving the old
threshold. GET and PATCH return the saved settings:

```json
{
  "mode": "backlog",
  "backlog_hours": 2.0,
  "remaining_seconds": 3600.0,
  "backlog_armed": true
}
```

`remaining_seconds` is ready, unplayed audio after saved progress, measured at 1× — never a countdown.
`backlog_armed` is read-only and authoritative: true means armed, false in backlog mode means waiting
until listening takes the backlog strictly below the threshold. Waiting does not prove an alert fired:
changing settings while enough audio already exists establishes that state silently. Dismissing a
notice does not re-arm the alarm. Changing mode or threshold clears outstanding notices for the book.

Servers predating TTSRoad#342 omit `backlog_armed`; decode it as nullable and show status unavailable,
not false or a duration-derived guess. Missing follows return 404; expired sessions return 401.

`GET /api/mobile/notifications` adds `kind` (`chapter` or `backlog`), nullable `backlog_seconds` (the
amount when an alert fired), and nullable `message`. Prefer a nonblank message over the chapter title.
Backlog alerts arrive directly in `ready` state; announce newly seen ready IDs only after the first
successful poll. Keep using the server's `playable` and `dismissible` flags for actions.

With server 1.15.1 and later, `GET /api/mobile/notifications` returns a nullable
`next_before_id`. Send its value as `before_id` for the next page of up to 200 rows.
The server sorts by descending creation time and notice ID. Each page carries the full
`unread` and `ready` counts. A missing or null cursor ends the list. Check the distinct notice IDs
against `unread` before offering Play new or Clear ready. The open screen and an explicit Play
action from a notification may load additional pages. Background checks request just the first page.

The nullable `ready_at` records when a notice became ready. Seeing an older ready ID for the first
time after a page shift does not by itself establish a transition. A prior waiting state or a
`ready_at` later than the first account poll does. Keep the notification and download acknowledgements
separate so a failed chapter lookup can retry without another alert.

Dismiss only reviewed, dismissible IDs using
`POST /api/mobile/notifications/{notification_id}/dismiss` once per notice. A conversion in progress
can return 409. Retain the failed notices and refresh after the batch.

Group by `fiction.id` and use the included title and `cover_image_url`. For Play new,
intersect the notice chapter IDs marked `playable` with the book's playable chapter
response and take the first match in that response's reading order. Individual chapter
actions remain scoped to the selected notice.

### Listening-state backup

With `listening_state_backup`, use the signed-in account's bearer token for
`GET /api/mobile/listening-state` and `POST /api/mobile/listening-state`. Save the GET
response's `document` as a standalone JSON file. The document has
`"format":"ttsroad-listening-state"`, integer `"format_version":1` and a `fictions`
array. Preserve the numeric types, explicit nulls, the optional `hunt` object and
unknown keys. The version is independent of the mobile API version.

Before export the app flushes the signed-in listener's queued positions. A retryable sync
failure or refused update requires an explicit choice to save the server's copy without it.
The optional nested `report.hunt` object reports `fictions_added`, `changes_added` and
the boolean `profile_restored`. The app shows these counts without copying profile text.

Import accepts both a standalone file and the mobile envelope. The app posts
`{"document": …}` and displays counts from the returned `report`. The server merges
positions by recency and deduplicates bookmarks. The server's request limit is 256 MiB.
Older Android files with `format_version: 1.0` need a compatibility pass for exact
integer fields and required nulls in the v1 Hunt format.

### Fiction Hunt report

Gate on `fiction_hunt`, treating a missing key as false. The app reads the report with this route.

```http
GET /api/me/hunt/report?include_notes=true&include_timestamps=true&detailed=false&window_days=30
```

There is no `/api/mobile/hunt` alias. Bearer auth works here as on every `/api/...` route. The answer
is a bare JSON object, not a mobile envelope, sent with `Cache-Control: private, no-store`.
`window_days` is `30`, `90`, or omitted for all time. Anything else is a `422` with a `detail`. The
`X-TTSRoad-Hunt-Account` header is the web editor's guard against a stale account and is optional.
The app does not send it.

The app treats the report as opaque. It accepts the document only if `schema` is
`ttsroad-fiction-hunt`, `version` is a whole number of at least 1, and `fictions` and `exclusions`
are arrays, which is the check the web export makes. It saves the document with two-space
indentation and keeps every key, null and number literal as sent. It never caches the report.
Editing the profile, ratings or notes, Forget, and activity capture (`hunt_activity`) all stay on
the web. The book page labels the source rating separately and opens the listener’s review at
`/fiction/{id}#hunt-feedback-title`. The browser uses its own sign-in. The link carries no token.
The full contract is in the backend's `build.md` under "Fiction Hunt".

### Stopping a book: DNF, Never again, Pick back up (server 1.8.0+)

There is no capability flag. These routes arrived with Hunt's other 1.8.0 routes, so the app
gates on `fiction_hunt` **and** `follows` **and** a server version of at least 1.8
(`ServerCapabilities.canStopBooks` in `data/BookEndings.kt`). The version check works like the
one for `defersRenarration`. Like follow and unfollow, the routes are caller-scoped. They live
under `/api/fictions`, not `/api/mobile`, and take a bearer token, as every `/api/...` route does.

```http
POST /api/fictions/{fiction_id}/dnf
POST /api/fictions/{fiction_id}/never-again
POST /api/fictions/{fiction_id}/pick-up
Authorization: Bearer <token>
Content-Type: application/json

{"note": "A character died…", "stop_for_everyone": false, "remove_from_server": false, "resume_downloads": false}
```

All three take the same body and return the same answer:

```json
{"status": "dnf", "fiction_id": 12, "following": false, "enabled": true, "removed": false}
```

- `status` is `dnf`, `never_again` or `listening`. `following` says whether the book is on the
  caller's shelf now, which is false after either ending. Never again leaves out `enabled`.
  `removed` is true only when Never again deleted the book.
- `note` is optional and holds at most 4000 characters. It is saved as the Hunt feedback's
  `notes.stopped`. The app trims it and leaves it out when blank, so an empty field never replaces
  a saved note.
- **Each switch belongs to one route and to an admin only.** `stop_for_everyone` goes with DNF
  and turns auto-poll off for everyone. `remove_from_server` goes with Never again and deletes the
  book through the normal delete path. `resume_downloads` goes with Pick back up. A flag set to
  true on the wrong route, or by an account that is not an admin, gets a `422`. So does
  `stop_for_everyone` on a book the server does not fetch (an EPUB or a Publisher book). Flags left
  false are harmless. The app works out the whole request in `endingChoice`. It drops any switch
  that does not apply rather than sending it. It offers the stop switch only to an admin on a book
  where `fetchesNewChapters` is true, and the delete switch only to an admin. Both switches start
  off. The web ticks them by default when nobody else follows the book, but the app cannot see how
  many others do.
- Removing the book requires the same final confirmation as **Delete book**. See “Deleting a book
  for everyone” for its file preview and effects.

**Which book counts as stopped** is the server's rule (`services/dnf.ending_of`), applied to
`GET /api/me/hunt/fiction/{fiction_id}`. That route returns this account's Hunt memory of the book,
or a JSON `null` when there is none. Its `feedback.do_not_recommend` means Never again; otherwise a
`feedback.status` of `"dnf"` means DNF. Like the web's banner, the book screen asks only for a book
the listener does not follow. Following a book is listening to it, whatever its Hunt feedback says.
A failed lookup keeps the last answer on screen. A stopped book shows a banner in place of the
listening controls, with the date and the saved reason, and a **Pick back up** button. For an admin
looking at a book whose `enabled` is false, the banner adds a switch to resume downloads too. That
switch starts on. Pick back up re-follows the book, sets the status to `listening` and clears
do-not-recommend. The stopped note is kept.

If the stopped book is the one playing, it is paused where it is, so that it does not go on into
its next chapter. If it was deleted, the player is cleared. A different book that is playing
carries on, as on the web.

### Stopped-book lists (server 1.15.1+)

Home shows these two lists when discovery advertises `library_endings`.
`GET /api/mobile/library/endings` uses bearer authentication. It returns `api_version`,
`totals` keyed by `dnf` and `never_again`, and the two arrays of the same names.
Each includes the latest 100 matches in descending order. An entry contains `memory_id`,
nullable `fiction_id`, `title`, nullable `author`, `cover_image_url` and `note`,
`updated_at`, `on_server` and nullable `enabled`. Only live entries with a fiction ID
can be opened or picked back up. The full Hunt report is never needed for either list.

### Stopped books in Browse

`GET /api/mobile/library?scope=all` includes stopped books. An unfollow by itself leaves a
book in All. Pair each full catalogue or merged delta with the listener's current endings
before showing counts, filters, books or search hits. `following_ids` is complete even
when `fictions` is sparse. Browse → Stopped shows only live books in the chosen category.

On a Hunt server that supports stopping books but predates `library_endings`, or if the
shelf totals exceed the returned rows and unfollowed books remain unclassified, the app
reads `GET /api/me/hunt/fictions` with the same bearer token. This is a JSON array of the
listener's memories. Stream it one record at a time and keep only live IDs and endings.
Apply the feedback rule above to unfollowed books. For a memory with no linked
`fiction_id`, resolve `identity` and its `aliases` by `(source_type, source_id)` against
the catalogue's `(source_type, fiction_id)`. Only a unique match counts. Never match titles.
Keep this lookup in memory for the current account and clear it on sign-out.

### Search in Browse

With the `search` capability, `GET /api/mobile/search?q=<term>&offset=<n>` pages across
`fictions`, `chapters` and `text`. Each group has `items`, `total`, `capped` and `has_more`.
The default page has up to 20 results **per group**. The common offset advances by a server
page, including hits outside the current view. At the count cap, a full page can still have
a successor even when `has_more` is false. Browse continues in bounded batches and offers
Search more while further hits are possible. Only local eligible rows contribute to displayed
counts. Returning from a book keeps the current search and scroll position for this login.

A passage may have a zero-based `char_offset` in Unicode code points in the chapter’s cleaned
text. Convert it to a UTF-16 index when looking up an Android paragraph. Opening the hit
positions the reader without seeking the player. A missing offset opens the chapter normally.

### A book met before (server 1.8.0+)

On the first press of Add, the add-book sheet asks whether this account already has a Hunt memory
of the book at that URL:

```http
GET /api/me/hunt/known?url=https%3A%2F%2Fwww.royalroad.com%2Ffiction%2F25225
Authorization: Bearer <token>
```

The answer is a JSON `null`, or the memory: `ending` (`dnf`, `never_again` or `null` for a book
simply heard before), `title`, `author`, `status_label`, `overall` (1–5, or null), `notes`
(`stopped`, `did_not_work`, `worked`), `updated_at`, `on_server` and more. The match is by the
source's own id, never by title. The route answers `422` for a `url` longer than 2048 characters,
so the app does not ask for one that long.

When there is a memory, the sheet shows it above the button instead of adding the book
(`knownBookWarning`, worded as the web's add form). The button then says **Add anyway**. A second
press on the same URL adds the book, and any edit to the field asks again. The warning is a
courtesy, never a gate. The lookup is gated on `fiction_hunt` and server 1.8
(`canCheckKnownBooks`). A server without either, a refused lookup, a network failure or an
unreadable answer all add the book as if the answer had been `null`. Only a `401` is different: it
ends the session, as everywhere else.

### Wrapped (capability: `wrapped`, server 1.10.0+)

One year of listening, told a card at a time. It is the same recap as the web's `/wrapped` page,
opened from a card at the top of Listening stats. No flag means no entry, rather than one that
opens on an error.

```http
GET /api/me/wrapped?year=2026&tz=Europe%2FCopenhagen&offset=60
Authorization: Bearer <token>
```

- `year` is optional. Without it the server chooses: the current year in December, otherwise the
  last complete one. `years` lists every year with something in it, newest first, and the year
  chips are those plus the one shown.
- `tz` is the phone's IANA zone. `offset` is its offset from UTC right now, in minutes east, for
  a server that cannot read the name. The route answers `422` past 64 characters or ±840 minutes,
  so a longer name is left out rather than sent. "Your biggest day" and the listening clock mean
  the phone's own midnight.
- The answer is a bare JSON object (`api_version: 1`), sent `private, no-store`. It is never
  cached and never made conditional.
- **Every number is the server's.** Labels such as `time_label`, `hours_label` and `words_label`
  arrive ready-made, so the app and the browser cannot round differently. What the app decides is
  only which cards to show and what each one says. `wrappedCards` in `data/Wrapped.kt` does that
  exactly as `app/static/wrapped.js` does: the same order, rules and sentences. That was checked by
  running the web's script on the same payloads.
- `has_data: false` is an empty year with the same keys and nothing in them. The screen says so and
  offers the other years. Chapters marked played in bulk (`marked`) are counted apart and never as
  listening, and the last card and the small print say how many.

### Publisher books (server 1.7.0+)

A Publisher book has `source_type: "publisher"`. Its writer pushes chapters in through the server's
Publisher API, and the server never polls it. The app labels it "Publisher" and treats it like an
EPUB wherever "the source" would mean something (`FictionSummary.fetchesNewChapters`, false for
both):

- **Poll** and **Choose what to poll** are not offered. The server would accept the request and
  find nothing.
- The chapter-delete confirmation does not promise that the next poll will bring the chapter back
  (`chapterDeleteWarning`). Since server 1.11.0, deleting a Publisher chapter deletes the writer's
  text for that number too. It comes back only if the writer publishes that number again, and then
  it arrives as a new chapter. An EPUB's deleted chapter never comes back.
- DNF's admin switch to stop downloads for everyone is not offered, because the server refuses it.

The writer's own routes (`/api/publisher/*`) take a book token, not a user's, and are no part of
this app.

## Existing API Access

Bearer tokens are also accepted by the existing protected `/api/...` endpoints through backend middleware. That means the Android app can optionally use existing endpoints such as:

- `GET /api/fictions`
- `GET /api/fictions/{fiction_id}`
- `GET /api/fictions/{fiction_id}/status`
- `GET /api/fictions/{fiction_id}/chapter-meta`
- `POST /api/fictions` for adding Royal Road fictions

Keep first Android MVP on the mobile endpoints unless a specific existing endpoint is needed.

## Audio Streaming

Stream chapter audio with Media3/ExoPlayer from the `audio.url` value.

The same MP3 URL can serve a new recording. When present, `audio.sha256` or the flat
`audio_sha256` identifies the audio bytes. Include that version in the streaming cache key.
Keep the URL-based key for downloads and for streams with no known hash. The Android client
carries the version in the playback URI fragment so it survives a controller round trip without
changing the HTTP request. Server 1.15.1 also supplies the recording hash on Up Next and queue advance. Older servers can omit the hash on queue entries.

The backend accepts bearer auth on `/audio/{fiction_slug}/{filename}`. Configure the Media3 data source to send:

```http
Authorization: Bearer <token>
```

Recommended Media3 pieces:

- `ExoPlayer`
- `DefaultMediaSourceFactory`
- `DefaultHttpDataSource.Factory` or OkHttp data source with default request properties
- `MediaItem` with metadata title, artist/author, artwork URI, duration if available

## Android Auto Architecture

Implement Android Auto as a media app, not as a templated car app.

Core service:

- Create a `MediaLibraryService` subclass.
- Create a `MediaSession`/`MediaLibrarySession` backed by ExoPlayer.
- Expose browse roots that Android Auto can render safely.

Suggested browse tree:

```text
Root
- Continue Listening
- Fictions
  - Fiction title
    - Playable chapters
- Recent
```

For each playable chapter, build a Media3 `MediaItem` using:

- media ID: stable ID such as `chapter:<chapter_id>`
- URI: `audio.url`
- title: chapter title
- album/title group: fiction title
- artist: author if available
- artwork URI: fiction cover URL if available
- extras: `fiction_id`, `chapter_id`, `display_number`, `position_seconds`

On playback start, seek to `playback.position_seconds` when appropriate.

On playback events, call `/api/mobile/playback/progress`.

## Android Manifest Requirements

Add Android Auto media metadata.

Example concept only; adapt to the generated project/package names:

```xml
<application>
    <meta-data
        android:name="com.google.android.gms.car.application"
        android:resource="@xml/automotive_app_desc" />

    <service
        android:name=".media.TtsRoadMediaService"
        android:exported="true"
        android:foregroundServiceType="mediaPlayback">
        <intent-filter>
            <action android:name="androidx.media3.session.MediaSessionService" />
            <action android:name="android.media.browse.MediaBrowserService" />
        </intent-filter>
    </service>
</application>
```

`res/xml/automotive_app_desc.xml`:

```xml
<automotiveApp>
    <uses name="media" />
</automotiveApp>
```

Also include the permissions needed by the target SDK, for example internet and foreground media playback permissions.

## Phone UI MVP

Screens:

1. Server setup/login
2. Library
3. Fiction detail/chapter list
4. Player
5. Settings/logout

Avoid admin features in v1. The existing web UI remains the admin surface.

## Suggested Implementation Order

1. Create native Android project.
2. Add dependencies: Compose, Navigation, Media3, Retrofit/Ktor, DataStore, Coil.
3. Implement API client and DTOs for the endpoints in this file.
4. Implement token storage and login flow.
5. Implement library and chapter list screens.
6. Implement ExoPlayer playback on phone.
7. Implement playback progress sync.
8. Add `MediaLibraryService` and Android Auto manifest metadata.
9. Build Android Auto browse tree from cached/latest API data.
10. Test sideloaded APK on phone.
11. Enable Android Auto developer mode and unknown sources if needed.
12. Test with Android Auto Desktop Head Unit and then the real car.

## Personal Install Notes

Because this app is only for one phone, use a debug or release APK installed manually:

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For Android Auto sideload visibility during personal testing, enable Android Auto developer settings on the phone and allow unknown sources. The app still must expose a valid media service; Android Auto will not show an arbitrary normal Activity as a car app.

## Backend Files Changed For This Support

In the TTSRoad backend repo:

- `app/database.py`
  - Added `MobileApiToken` table and `User.mobile_tokens` relationship.
- `app/services/mobile_auth.py`
  - Generates, hashes, resolves, and revokes bearer tokens.
- `app/main.py`
  - Registers mobile router.
  - Allows `/api/mobile/login` without a session.
  - Resolves bearer-token users before falling back to browser sessions.
- `app/routers/feeds.py`
  - Allows bearer-token access to feed/audio endpoints.
- `app/routers/mobile.py`
  - Adds the native/mobile API described above.

## Verification Done In Backend Repo

The backend source compiles with:

```bash
python -m compileall -q -f app
```

In the current environment, `pytest` reports no tests and the direct import smoke test cannot run because the local Python environment does not have FastAPI installed. Run full backend verification in an environment with `requirements.txt` installed.