package dk.perspektiva.ttsroad

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.MobileVoice
import dk.perspektiva.ttsroad.data.VoiceChoice
import dk.perspektiva.ttsroad.data.favouriteVoiceChoices
import dk.perspektiva.ttsroad.data.initiallyExpandedVoiceLocale
import dk.perspektiva.ttsroad.data.toggledVoiceFavourite
import dk.perspektiva.ttsroad.data.voiceGroups
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.AarisTag
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.labelCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The narrators this account has starred, as a picker on screen holds them (#564).
 *
 * The list lives on the account (`voice_favourites`), so a voice starred here is starred in the web
 * console's picker and the other way round. Nothing is kept on the phone: [refresh] reads it when a
 * picker opens and [toggle] writes it when a star is tapped.
 *
 * [available] is the gate for drawing stars at all. It stays false on a server that cannot hold
 * account preferences and when the list could not be read, because a star that cannot be stored is
 * a promise the picker cannot keep — and most people opening this sheet are choosing a voice, not
 * curating a list, so the picker must work exactly as it did without it.
 */
@Stable
internal class VoiceFavouritesState(
    private val scope: CoroutineScope,
    private val load: suspend () -> List<String>?,
    private val save: suspend (List<String>) -> List<String>?,
) {
    var names by mutableStateOf<List<String>>(emptyList())
        private set

    var available by mutableStateOf(false)
        private set

    /** Why the last star did not stick, or null. Cleared by the next tap. */
    var error by mutableStateOf<String?>(null)
        private set

    // One write at a time, in the order the taps were made: two PATCHes in flight can arrive the
    // wrong way round, and the server would then hold the older list while the screen showed the
    // newer one.
    private val writes = Mutex()
    private var latestTap = 0
    private var unsavedTaps = 0

    // Moves on every tap and every write that finishes. A read that was out across either may have
    // left the server before that write landed, however late its answer arrives.
    private var changes = 0

    /** Read the account's list. Leaves what is on screen alone when it cannot be read. */
    suspend fun refresh() {
        val before = changes
        val loaded = quietly { load() } ?: return
        // A tap still being saved is newer than anything this read can return — and so is one that
        // was saved while the read was out: "nothing unsaved" at the moment the answer arrives says
        // nothing about when the question was asked. Adopting it would put the old list back on
        // screen, and the next tap would then write that old list over the star just saved.
        if (unsavedTaps == 0 && before == changes) names = loaded
        available = true
    }

    /** Star [name], or un-star it. The row changes at once and is corrected by the server's echo. */
    fun toggle(name: String) {
        if (!available) return
        val wanted = toggledVoiceFavourite(names, name)
        if (wanted == names) return
        names = wanted
        error = null
        val tap = ++latestTap
        unsavedTaps++
        changes++
        scope.launch {
            try {
                val stored = writes.withLock { quietly { save(wanted) } }
                // A later tap owns the list now; its own echo is the one to adopt.
                if (tap != latestTap) return@launch
                if (stored != null) {
                    names = stored
                } else {
                    // Not "put it back how it was": an earlier tap in the same burst may have
                    // landed. What the account holds is the only honest thing to show.
                    val held = quietly { load() }
                    // The write lock is free by now, so a tap made while that read was out may
                    // already have been saved. It owns the list, and it cleared this failure.
                    if (tap != latestTap) return@launch
                    held?.let { names = it }
                    error = "Could not save that favourite. Check the connection and try again."
                }
            } finally {
                unsavedTaps--
                changes++
            }
        }
    }

    private suspend fun <T> quietly(block: suspend () -> T?): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

@Composable
internal fun rememberVoiceFavourites(
    load: suspend () -> List<String>?,
    save: suspend (List<String>) -> List<String>?,
): VoiceFavouritesState {
    val scope = rememberCoroutineScope()
    return remember { VoiceFavouritesState(scope, load, save) }
}

/**
 * The server's several-hundred-row voice catalogue, grouped into something a phone can browse.
 *
 * Search opens every matching group because making someone guess which locale a name belongs to is
 * exactly what search should remove. With no query, one group is open at a time and the fiction's
 * current locale starts open, so the sheet stays compact without hiding the nearby alternatives.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoicePickerSheet(
    voices: List<MobileVoice>,
    current: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    defaultVoice: String? = null,
    favourites: VoiceFavouritesState? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AarisColor.BgRaise) {
        VoicePickerContent(
            voices = voices,
            current = current,
            onSelect = onSelect,
            defaultVoice = defaultVoice,
            favourites = favourites?.names.orEmpty(),
            onToggleFavourite = favourites?.toggleOrNull(),
            favouritesError = favourites?.error,
        )
    }
}

/** The star's handler, or null while this account's list cannot be read — which hides the stars. */
internal fun VoiceFavouritesState.toggleOrNull(): ((String) -> Unit)? =
    if (available) ::toggle else null

/**
 * The picker itself, with no sheet around it.
 *
 * Split out so the add-fiction form can offer the same control without a second [ModalBottomSheet]
 * inside the one it already lives in — nested sheets fight over the scrim and the back gesture, and
 * the catalogue is the same several hundred rows either way.
 *
 * Two things sit above the locale groups, and both exist because the catalogue is several hundred
 * rows and most people use two of them (#564):
 *
 * - **Favourites**, when [onToggleFavourite] is given. Every row carries a star; the starred ones
 *   are repeated here, in starred order, so the usual choice is one tap from opening the sheet.
 * - **The default**, when [defaultVoice] is known. Its row is tagged, and with nothing chosen yet
 *   ([current] null, as on the add form) it is the row marked as in force — because it is the voice
 *   the book will actually be narrated with, and "server default" on its own names nothing.
 */
@Composable
internal fun VoicePickerContent(
    voices: List<MobileVoice>,
    current: String?,
    onSelect: (String) -> Unit,
    defaultVoice: String? = null,
    favourites: List<String> = emptyList(),
    /** Null hides every star: this account's list cannot be stored, so none is offered. */
    onToggleFavourite: ((String) -> Unit)? = null,
    favouritesError: String? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val inForce = current?.trim()?.takeIf { it.isNotEmpty() } ?: defaultVoice
    val groups = remember(voices, inForce, query) {
        voiceGroups(voices = voices, current = inForce, query = query)
    }
    val starred = remember(voices, favourites, query) {
        favouriteVoiceChoices(voices = voices, favourites = favourites, query = query)
    }
    var expandedLocale by rememberSaveable(inForce) {
        mutableStateOf(initiallyExpandedVoiceLocale(voiceGroups(voices, inForce), inForce))
    }
    LaunchedEffect(groups, query) {
        if (query.isBlank() && groups.none { it.locale == expandedLocale }) {
            expandedLocale = initiallyExpandedVoiceLocale(groups, inForce)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MetaText(text = "// Choose voice", color = AarisColor.Accent)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(labelCase("Search name or locale")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (groups.isEmpty() && starred.isEmpty()) {
            MetaText(
                text = "No voice matches that search.",
                color = AarisColor.Dim,
                modifier = Modifier.padding(vertical = 20.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .selectableGroup(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                // While searching, an empty favourites section is just a heading with nothing
                // under it; with no search it is where the hint about the star belongs.
                if (onToggleFavourite != null && (starred.isNotEmpty() || query.isBlank())) {
                    item(key = "voice-favourites-heading") {
                        Column(
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MetaText(text = "// Favourites", color = AarisColor.Accent)
                            if (starred.isEmpty()) {
                                MetaText(
                                    text = "Tap the star on a voice to keep it here.",
                                    color = AarisColor.Dim,
                                )
                            }
                            favouritesError?.let { MetaText(text = it, color = AarisColor.Danger) }
                        }
                    }
                    items(
                        items = starred,
                        // Its own prefix: a starred voice is also a row of its locale group below,
                        // and a lazy list needs keys unique across the whole list.
                        key = { choice -> "voice-favourite-${choice.name}" },
                    ) { choice ->
                        VoiceChoiceRow(
                            choice = choice,
                            selected = choice.name == inForce,
                            onSelect = { onSelect(choice.name) },
                            isDefault = choice.name == defaultVoice,
                            isFavourite = true,
                            onToggleFavourite = { onToggleFavourite(choice.name) },
                        )
                    }
                    item(key = "voice-all-heading") {
                        MetaText(
                            text = "// All voices",
                            color = AarisColor.Accent,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                }
                groups.forEach { group ->
                    val isExpanded = query.isNotBlank() || expandedLocale == group.locale
                    item(key = "voice-locale-${group.locale}") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sizeIn(minHeight = 48.dp)
                                .clickable(enabled = query.isBlank(), role = Role.Button) {
                                    expandedLocale = group.locale.takeUnless {
                                        it == expandedLocale
                                    }
                                }
                                .semantics {
                                    stateDescription = if (isExpanded) "Expanded" else "Collapsed"
                                    contentDescription = "${group.label}, ${group.locale}, " +
                                        "${group.voices.size} voices"
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = group.label, style = MaterialTheme.typography.titleMedium)
                                MetaText(
                                    text = "${group.locale}  ·  ${group.voices.size} voices",
                                    color = AarisColor.Dim,
                                )
                            }
                            if (query.isBlank()) {
                                Icon(
                                    imageVector = if (isExpanded) {
                                        Icons.Default.KeyboardArrowUp
                                    } else {
                                        Icons.Default.KeyboardArrowDown
                                    },
                                    contentDescription = null,
                                    tint = AarisColor.Muted,
                                )
                            }
                        }
                        HorizontalDivider(color = AarisColor.Line)
                    }
                    if (isExpanded) {
                        itemsIndexed(
                            items = group.voices,
                            key = { _, choice -> "voice-${choice.name}" },
                        ) { _, choice ->
                            VoiceChoiceRow(
                                choice = choice,
                                selected = choice.name == inForce,
                                onSelect = { onSelect(choice.name) },
                                isDefault = choice.name == defaultVoice,
                                isFavourite = choice.name in favourites,
                                onToggleFavourite = onToggleFavourite?.let { toggle ->
                                    { toggle(choice.name) }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * One narrator: tap the row to choose it, tap the star to keep it.
 *
 * Two targets side by side rather than one row with a star drawn in it. Choosing closes the picker
 * and starring must not, so they cannot share a click — and a star inside a selectable row would be
 * announced as part of the row's label instead of as a control with a state of its own.
 */
@Composable
internal fun VoiceChoiceRow(
    choice: VoiceChoice,
    selected: Boolean,
    onSelect: () -> Unit,
    /** The voice a fiction gets when none is chosen. Tagged, so "server default" has a name. */
    isDefault: Boolean = false,
    isFavourite: Boolean = false,
    /** Null draws no star at all — see [VoiceFavouritesState.available]. */
    onToggleFavourite: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minHeight = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .sizeIn(minHeight = 56.dp)
                .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = choice.shortName,
                        color = if (selected) AarisColor.Accent else AarisColor.Ink,
                    )
                    if (isDefault) AarisTag(text = "Default")
                }
                MetaText(text = choice.detail, color = AarisColor.Dim)
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = AarisColor.Accent,
                )
            }
        }
        onToggleFavourite?.let { toggle ->
            IconToggleButton(checked = isFavourite, onCheckedChange = { toggle() }) {
                Icon(
                    imageVector = ImageVector.vectorResource(
                        if (isFavourite) R.drawable.ic_star else R.drawable.ic_star_border,
                    ),
                    // The name is in the label because a screen reader lands on the star without
                    // the row beside it: "Favourite, not ticked" eleven times says nothing.
                    contentDescription = "Favourite ${choice.shortName}",
                    tint = if (isFavourite) AarisColor.Accent else AarisColor.Muted,
                )
            }
        }
    }
    HorizontalDivider(color = AarisColor.LineSoft)
}
