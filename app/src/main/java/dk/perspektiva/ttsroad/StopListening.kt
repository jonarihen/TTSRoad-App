package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.EndingChoice
import dk.perspektiva.ttsroad.data.EndingNoteLabel
import dk.perspektiva.ttsroad.data.EndingNoteMaxLength
import dk.perspektiva.ttsroad.data.EndingNotePlaceholder
import dk.perspektiva.ttsroad.data.KnownBook
import dk.perspektiva.ttsroad.data.RemoveFromServerLabel
import dk.perspektiva.ttsroad.data.ResumeDownloadsLabel
import dk.perspektiva.ttsroad.data.StopForEveryoneLabel
import dk.perspektiva.ttsroad.data.deleteForEveryoneWarning
import dk.perspektiva.ttsroad.data.endingChoice
import dk.perspektiva.ttsroad.data.endingChoiceDescription
import dk.perspektiva.ttsroad.data.knownBookWarning
import dk.perspektiva.ttsroad.data.stoppedBannerText
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.SectionHeader
import dk.perspektiva.ttsroad.ui.labelCase

/*
 * Stopping a book, on its own screen (#573): the Stop listening sheet, reached from MORE, the banner
 * a stopped book shows in place of it with the one way back, and the notice the add form shows for a
 * book you have been through before. What they say, and what each choice sends, is
 * `data/BookEndings.kt`; this file only lays it out.
 */

/**
 * Stop listening: DNF it, or never again.
 *
 * Both choices are the listener's own and change nothing for anyone else. The two switches that do
 * — stop downloads for everyone, delete for everyone — are offered only when [canStopForEveryone]
 * or [canRemoveFromServer] says this account may use them on this book, and both start **off**.
 * The web ticks them when nobody else follows the book; this app is not told who else does, and a
 * switch that deletes a book for everyone does not start on without knowing that.
 *
 * Deleting is asked about a second time, with what it takes and what it keeps.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StopListeningSheet(
    fictionTitle: String,
    canStopForEveryone: Boolean,
    canRemoveFromServer: Boolean,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (EndingChoice) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AarisColor.BgRaise,
    ) {
        StopListeningForm(
            fictionTitle = fictionTitle,
            canStopForEveryone = canStopForEveryone,
            canRemoveFromServer = canRemoveFromServer,
            busy = busy,
            error = error,
            onCancel = onDismiss,
            onSubmit = onSubmit,
            modifier = Modifier
                .navigationBarsPadding()
                .imePadding(),
        )
    }
}

/** The sheet's contents, apart from the sheet, so they render in a test. */
@Composable
internal fun StopListeningForm(
    fictionTitle: String,
    canStopForEveryone: Boolean,
    canRemoveFromServer: Boolean,
    busy: Boolean,
    error: String?,
    onCancel: () -> Unit,
    onSubmit: (EndingChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    var ending by rememberSaveable { mutableStateOf(BookEnding.Dnf) }
    var note by rememberSaveable { mutableStateOf("") }
    var stopForEveryone by rememberSaveable { mutableStateOf(false) }
    var removeFromServer by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val choice = endingChoice(
        ending = ending,
        note = note,
        stopForEveryone = stopForEveryone,
        removeFromServer = removeFromServer,
        canStopForEveryone = canStopForEveryone,
        canRemoveFromServer = canRemoveFromServer,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(kicker = "STOP", title = "Stop listening")
        MetaText(text = fictionTitle, color = AarisColor.Ink, maxLines = 2)

        Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (option in BookEnding.entries) {
                EndingOptionRow(
                    ending = option,
                    selected = option == ending,
                    enabled = !busy,
                    onSelect = { ending = option },
                )
            }
        }

        // Each switch belongs to one choice and is shown only beside it, as on the web: a stop for
        // everyone under DNF, a delete for everyone under Never again.
        if (ending == BookEnding.Dnf && canStopForEveryone) {
            AddFictionSwitchRow(
                title = StopForEveryoneLabel,
                subtitle = "Admin. The server stops asking the source for this book, for every " +
                    "listener. What is already here stays.",
                checked = stopForEveryone,
                enabled = !busy,
                onCheckedChange = { stopForEveryone = it },
            )
        }
        if (ending == BookEnding.NeverAgain && canRemoveFromServer) {
            AddFictionSwitchRow(
                title = RemoveFromServerLabel,
                subtitle = "Admin. Asked again before anything is deleted.",
                checked = removeFromServer,
                enabled = !busy,
                onCheckedChange = { removeFromServer = it },
            )
        }

        OutlinedTextField(
            value = note,
            onValueChange = { note = it.take(EndingNoteMaxLength) },
            label = { Text(EndingNoteLabel) },
            placeholder = { Text(EndingNotePlaceholder) },
            minLines = 3,
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ending-note"),
        )

        error?.let {
            Text(
                text = it,
                color = AarisColor.Danger,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.heightIn(min = MinTouchTargetSize),
            ) {
                Text(labelCase("Cancel"))
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = { if (choice.destructive) confirmRemove = true else onSubmit(choice) },
                enabled = !busy,
                shape = RectangleShape,
                colors = if (choice.destructive) {
                    ButtonDefaults.buttonColors(containerColor = AarisColor.Danger)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .heightIn(min = MinTouchTargetSize)
                    .testTag("ending-submit"),
            ) {
                Text(labelCase(if (busy) "Working" else choice.label))
            }
        }
    }

    if (confirmRemove) {
        ConfirmDialog(
            title = "Delete for everyone?",
            body = deleteForEveryoneWarning(fictionTitle),
            confirmLabel = labelCase("Delete for everyone"),
            onDismiss = { confirmRemove = false },
            onConfirm = {
                confirmRemove = false
                onSubmit(choice)
            },
        )
    }
}

/** One of the two endings: a radio row with the web's own description under its name. */
@Composable
private fun EndingOptionRow(ending: BookEnding, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTargetSize)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = ending.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) AarisColor.Ink else AarisColor.Muted,
            )
            MetaText(text = endingChoiceDescription(ending), color = AarisColor.Dim)
        }
    }
}

/**
 * A stopped book says so where you would otherwise reach for play, with the one way back.
 *
 * [offerResumeDownloads] is for an admin looking at a book whose new chapters are paused for
 * everyone — usually by their own DNF — so picking it back up can undo that half too. It starts on,
 * as on the web: someone picking a paused book back up almost always wants its new chapters.
 */
@Composable
internal fun StoppedBookBanner(
    ending: BookEnding,
    /** The day it was stopped, already in the phone's date format, or null when unknown. */
    stoppedOn: String?,
    why: String?,
    offerResumeDownloads: Boolean,
    busy: Boolean,
    onPickUp: (resumeDownloads: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var resumeDownloads by rememberSaveable { mutableStateOf(true) }
    val tone = if (ending == BookEnding.NeverAgain) AarisColor.Danger else AarisColor.Warning
    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, tone)
            .background(tone.copy(alpha = 0.08f))
            .padding(16.dp)
            .testTag("stopped-banner"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stoppedBannerText(ending, stoppedOn),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = AarisColor.Ink,
        )
        why?.trim()?.takeIf { it.isNotEmpty() }?.let {
            Text(text = "Why: $it", style = MaterialTheme.typography.bodyMedium, color = AarisColor.Muted)
        }
        if (offerResumeDownloads) {
            AddFictionSwitchRow(
                title = ResumeDownloadsLabel,
                subtitle = "Admin. New chapters of this book are paused for every listener.",
                checked = resumeDownloads,
                enabled = !busy,
                onCheckedChange = { resumeDownloads = it },
            )
        }
        OutlinedButton(
            onClick = { onPickUp(offerResumeDownloads && resumeDownloads) },
            enabled = !busy,
            shape = RectangleShape,
            modifier = Modifier.heightIn(min = MinTouchTargetSize),
        ) {
            Text(labelCase(if (busy) "Working" else "Pick back up"))
        }
    }
}

/**
 * What this account once wrote about a book it is about to add again (`GET /api/me/hunt/known`),
 * where the web's add form shows it: right above the button, which now reads Add anyway.
 *
 * Everything here is the listener's own words or the book's own name, so none of it is put in
 * label case. A live region, because it appears in answer to a press of Add and a screen reader
 * would otherwise only hear the button change its name.
 */
@Composable
internal fun KnownBookNotice(known: KnownBook, modifier: Modifier = Modifier) {
    val warning = knownBookWarning(known)
    val tone = if (BookEnding.fromWire(known.ending) == BookEnding.NeverAgain) AarisColor.Danger else AarisColor.Warning
    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, tone)
            .background(tone.copy(alpha = 0.08f))
            .padding(12.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .testTag("known-book-warning"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = warning.heading,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = tone,
        )
        if (warning.facts.isNotEmpty()) {
            Text(text = warning.facts, style = MaterialTheme.typography.bodySmall, color = AarisColor.Muted)
        }
        warning.notes.forEach { note ->
            Text(text = note, style = MaterialTheme.typography.bodyMedium, color = AarisColor.Ink)
        }
        Text(text = warning.foot, style = MaterialTheme.typography.bodySmall, color = AarisColor.Dim)
    }
}
