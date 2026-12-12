package dk.perspektiva.ttsroad

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.HuntReportOptions
import dk.perspektiva.ttsroad.data.HuntReportResult
import dk.perspektiva.ttsroad.data.HuntReportWindow
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.huntReportFileName
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisChoiceRow
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.ErrorLine
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.labelCase
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Save the Fiction Hunt report from the phone (#566).
 *
 * The report is the JSON the web's Hunt page copies and downloads: this account's private ratings,
 * notes and preferences, plus the register of every book it already knows, for handing to a
 * recommender the listener picks. The options are the web export's, with the same defaults, and
 * the server does the redaction. This card only asks for the report and writes it where it is told.
 *
 * **The report is fetched before the picker opens, not after.** Asked the other way round, a
 * failed request would leave behind the empty file the picker had already created. Removing that
 * file is not safe either, because the system picker can hand back an *existing* file the user
 * chose to overwrite, and deleting it would lose a report that a failure should have left alone.
 *
 * The report is held in memory only while the picker is open. It is not written to the app's
 * storage, and it is not put in saved state, which would be the wrong place for a document of
 * several megabytes.
 *
 * **What this does not survive.** If the activity is recreated while the picker is open (the phone
 * is rotated, or the process is reclaimed), the app's navigation starts again at Home, as it does
 * on every screen. This card is then not there to take the picker's answer. The new file stays
 * empty and nothing says it was saved. The listening-state backup and the EPUB export have the
 * same limit, and the fix belongs to navigation rather than to any one of them. The `ready ?:
 * fetch()` below and the saved options are for the day the card *is* recomposed after recreation.
 * The report is then fetched again with the same options, and never quietly with notes put back.
 */
@Composable
internal fun FictionHuntSettings(repository: TtsRoadRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var window by rememberSaveable { mutableStateOf(HuntReportWindow.Last30Days) }
    var excludeNotes by rememberSaveable { mutableStateOf(false) }
    var excludeTimestamps by rememberSaveable { mutableStateOf(false) }
    var detailed by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun options() = HuntReportOptions(
        window = window,
        excludeNotes = excludeNotes,
        excludeTimestamps = excludeTimestamps,
        detailed = detailed,
    )

    /** The report as text, or null after saying why there is none. */
    suspend fun fetch(): String? {
        when (val result = repository.huntReport(options())) {
            is HuntReportResult.Ready -> return result.json
            is HuntReportResult.Refused -> error = result.message
            HuntReportResult.Unsupported -> error = "This server has no Fiction Hunt."
        }
        return null
    }

    val saveTo = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        val ready = pending
        pending = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            try {
                val json = ready ?: fetch() ?: return@launch
                withContext(Dispatchers.IO) {
                    writeReplacing(context.contentResolver, uri, json.toByteArray())
                }
                note = "Saved. Share it only with a service you trust."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.userMessage("Could not save the Fiction Hunt report")
            } finally {
                busy = false
            }
        }
    }

    FictionHuntSection(
        options = options(),
        busy = busy,
        note = note,
        error = error,
        onWindow = { window = it },
        onExcludeNotes = { excludeNotes = it },
        onExcludeTimestamps = { excludeTimestamps = it },
        onDetailed = { detailed = it },
        onSave = {
            scope.launch {
                busy = true
                note = null
                error = null
                try {
                    pending = fetch() ?: return@launch
                    saveTo.launch(huntReportFileName())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Most likely no app on the phone can save a document. Nothing will collect
                    // the report, so it is not held on to.
                    pending = null
                    error = e.userMessage("Could not get the Fiction Hunt report")
                } finally {
                    busy = false
                }
            }
        },
    )
}

/**
 * The band itself, split from the fetching so its states can be drawn in a test.
 *
 * Every control is disabled while a request is in flight. That stops a second press, and it
 * stops a change to the options being mistaken for a change to the report already on its way.
 */
@Composable
internal fun FictionHuntSection(
    options: HuntReportOptions,
    busy: Boolean,
    note: String?,
    error: String?,
    onWindow: (HuntReportWindow) -> Unit,
    onExcludeNotes: (Boolean) -> Unit,
    onExcludeTimestamps: (Boolean) -> Unit,
    onDetailed: (Boolean) -> Unit,
    onSave: () -> Unit,
) {
    SettingsSectionHeader(SettingsSection.FictionHunt)
    AarisCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetaText(
                text = "Your hunt profile, ratings and notes, and every book you already know, in " +
                    "the JSON file the web's Hunt page downloads. It is for a recommender you " +
                    "choose. The app sends it nowhere; once saved, the file is yours to share.",
                color = AarisColor.Dim,
            )
            HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            MetaText(text = "Recent activity")
            AarisChoiceRow(
                options = HuntReportWindow.entries,
                selected = options.window,
                label = { it.label },
                onSelect = onWindow,
                enabled = !busy,
            )
            MetaText(
                text = "Limits recent changes and explored tags. Every book you know is in the " +
                    "file whichever you pick.",
                color = AarisColor.Dim,
            )
            HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            HuntReportSwitch(
                title = "Leave out personal notes",
                subtitle = "Your brief, requirements, traits and rating notes are blanked.",
                checked = options.excludeNotes,
                enabled = !busy,
                onCheckedChange = onExcludeNotes,
                tag = FictionHuntExcludeNotesTag,
            )
            HuntReportSwitch(
                title = "Leave out dates and times",
                subtitle = "Also blanks any of your own text that could hold a date, which can " +
                    "include your brief.",
                checked = options.excludeTimestamps,
                enabled = !busy,
                onCheckedChange = onExcludeTimestamps,
                tag = FictionHuntExcludeTimestampsTag,
            )
            HuntReportSwitch(
                title = "Include feedback history",
                subtitle = "Every saved change to a rating or status, not only the latest.",
                checked = options.detailed,
                enabled = !busy,
                onCheckedChange = onDetailed,
                tag = FictionHuntDetailedTag,
            )
            HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
            when {
                error != null -> ErrorLine(error)
                busy -> MetaText(text = "Preparing the report…", color = AarisColor.Muted)
                note != null -> MetaText(text = note, color = AarisColor.Ok)
            }
            OutlinedButton(
                onClick = onSave,
                enabled = !busy,
                shape = RectangleShape,
                modifier = Modifier
                    .heightIn(min = MinTouchTargetSize)
                    .testTag(FictionHuntSaveTag),
            ) {
                Text(labelCase("Save JSON"))
            }
            MetaText(
                text = "Leaving things out is not anonymising: the books and where they come from " +
                    "stay in. Listening time is an estimate from your positions, not measured.",
                color = AarisColor.Dim,
            )
        }
    }
}

/**
 * Make [bytes] the whole of the file at [uri], replacing whatever it held.
 *
 * The picker can return an existing file the user chose to replace, and plain `"w"` does not
 * truncate on every document provider. A shorter report written over a longer one would keep the
 * old file's tail. The result would not be JSON, and the tail could carry notes from an earlier
 * export into one that was meant to leave them out.
 *
 * So `"wt"` is asked for first, and `"w"` is the fallback for a provider that refuses it. Either
 * way, a file still longer than what was written is cut to length before it is closed. If that cut
 * fails, the save fails, rather than reporting success over a file that is not what it says. A
 * provider that hands out a pipe instead of a file receives exactly these bytes and has no tail.
 */
private fun writeReplacing(resolver: ContentResolver, uri: Uri, bytes: ByteArray) {
    val descriptor = openForWriting(resolver, uri) ?: throw IOException("Could not write to that file.")
    ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { output ->
        output.write(bytes)
        val channel = output.channel
        // Only a regular file has a length to read; a pipe reports none, or refuses.
        val length = runCatching { channel.size() }.getOrDefault(0L)
        if (length > bytes.size) channel.truncate(bytes.size.toLong())
    }
}

private fun openForWriting(resolver: ContentResolver, uri: Uri): ParcelFileDescriptor? =
    try {
        resolver.openFileDescriptor(uri, "wt")
    } catch (_: FileNotFoundException) {
        resolver.openFileDescriptor(uri, "w")
    } catch (_: IllegalArgumentException) {
        resolver.openFileDescriptor(uri, "w")
    } catch (_: UnsupportedOperationException) {
        resolver.openFileDescriptor(uri, "w")
    }

@Composable
private fun HuntReportSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTargetSize)
            .testTag(tag)
            .toggleable(
                value = checked,
                role = Role.Switch,
                enabled = enabled,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MetaText(text = title)
            MetaText(text = subtitle, color = AarisColor.Dim)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

internal const val FictionHuntExcludeNotesTag = "fiction_hunt_exclude_notes"
internal const val FictionHuntExcludeTimestampsTag = "fiction_hunt_exclude_timestamps"
internal const val FictionHuntDetailedTag = "fiction_hunt_detailed"
internal const val FictionHuntSaveTag = "fiction_hunt_save"
