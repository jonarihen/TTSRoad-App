package dk.perspektiva.ttsroad.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/**
 * A playback speed remembered per fiction, overriding the global one.
 *
 * Different voices and different narrators want different paces, and switching between two books
 * meant re-setting the speed every time. The global speed stays the default; a book with an
 * override uses it, and clearing the override hands the book back to the global rather than
 * freezing it at whatever the global happened to be.
 *
 * **Deliberately its own store, and deliberately device-local.** `/api/me/preferences` has a key for
 * the global speed and none for a per-fiction map, so keeping this out of [PlaybackPrefs] is what
 * stops [AccountPreferenceSync] from ever being handed something it has nowhere to put. #68 flags
 * that making it an account preference is a backend change; until that exists, this is honest about
 * being a property of the phone.
 */
private val Context.fictionSpeedDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ttsroad_fiction_speeds",
)

/**
 * The stored map as one string: `id=speed` pairs separated by commas.
 *
 * A single key rather than one per fiction because the whole map is read together — deciding what
 * speed to play at needs all of it — and because a preference store with an unbounded number of
 * dynamically named keys is a thing nobody can inspect or clear.
 *
 * Written in [Locale.US] so the decimal point is a point. A store written on a phone set to a
 * comma-decimal locale and read on the same phone after a locale change would otherwise parse back
 * as nothing, and the book would silently revert to the global speed.
 */
internal fun encodeFictionSpeeds(speeds: Map<Int, Float>): String =
    speeds.entries
        .filter { it.key > 0 }
        .sortedBy { it.key }
        .joinToString(",") { (id, speed) ->
            "$id=" + String.format(Locale.US, "%.2f", sanitizeSpeed(speed))
        }

/**
 * Read [raw] back, dropping anything unparseable.
 *
 * Nothing here throws. This runs while restoring preferences at startup and while deciding what
 * speed to play at, and a corrupted entry is worth ignoring rather than crashing over — the book
 * falls back to the global speed, which is the same thing that happens for a book with no override.
 */
internal fun decodeFictionSpeeds(raw: String?): Map<Int, Float> {
    if (raw.isNullOrBlank()) return emptyMap()
    val speeds = LinkedHashMap<Int, Float>()
    for (entry in raw.split(',')) {
        val id = entry.substringBefore('=', "").trim().toIntOrNull() ?: continue
        if (id <= 0) continue
        val speed = entry.substringAfter('=', "").trim().toFloatOrNull() ?: continue
        if (speed.isNaN()) continue
        speeds[id] = sanitizeSpeed(speed)
    }
    return speeds
}

/**
 * The speed to actually play at: the fiction's own, or [globalSpeed] when it has none.
 *
 * A null [fictionId] is "nothing is playing, or the item does not say which book it belongs to",
 * and takes the global — an item with no fiction id has no override to look up, and guessing would
 * apply one book's pace to another's.
 */
fun effectiveSpeed(globalSpeed: Float, overrides: Map<Int, Float>, fictionId: Int?): Float =
    sanitizeSpeed(fictionId?.let { overrides[it] } ?: globalSpeed)

class FictionSpeedPreferences(
    private val context: Context,
    private val sessions: Flow<SessionState>,
) {
    // Pre-1.1 book IDs have no owner. Guessing one would transfer overrides to unrelated
    // books, so leave that key untouched and fall back to the device's global speed.
    private fun speedsKey(owner: String) = stringPreferencesKey("fiction_playback_speeds.$owner")

    private val stored = context.fictionSpeedDataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }

    private fun Preferences.forOwners(owners: List<String>): Map<Int, Float> =
        buildMap {
            for (owner in owners.asReversed()) putAll(decodeFictionSpeeds(this@forOwners[speedsKey(owner)]))
        }

    private val owners = sessions.map { it.preferenceOwners() }.distinctUntilChanged().onEach { keys ->
        if (keys.size > 1) {
            try {
                context.fictionSpeedDataStore.edit { prefs ->
                    if (keys.drop(1).any { prefs[speedsKey(it)] != null }) {
                        prefs[speedsKey(keys.first())] = encodeFictionSpeeds(prefs.forOwners(keys))
                        keys.drop(1).forEach { prefs.remove(speedsKey(it)) }
                    }
                }
            } catch (_: IOException) {
                // Storage may be read-only. The reader below still understands the earlier keys.
            }
        }
    }

    val overrides: Flow<Map<Int, Float>> = combine(owners, stored) { keys, prefs ->
        prefs.forOwners(keys)
    }.distinctUntilChanged()

    suspend fun setSpeed(fictionId: Int, speed: Float) = update(fictionId, sanitizeSpeed(speed))

    suspend fun clearSpeed(fictionId: Int) = update(fictionId, null)

    private suspend fun update(fictionId: Int, speed: Float?) {
        if (fictionId <= 0) return
        val keys = sessions.first().preferenceOwners()
        val key = speedsKey(keys.firstOrNull() ?: return)
        context.fictionSpeedDataStore.edit { prefs ->
            val current = prefs.forOwners(keys)
            keys.drop(1).forEach { prefs.remove(speedsKey(it)) }
            val updated = if (speed == null) current - fictionId else current + (fictionId to speed)
            if (updated.isEmpty()) prefs.remove(key) else prefs[key] = encodeFictionSpeeds(updated)
        }
    }
}
