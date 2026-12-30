package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.canStepSpeed
import dk.perspektiva.ttsroad.data.speedOptions
import dk.perspektiva.ttsroad.data.stepSpeed
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.AarisTag
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize

/** The speed and timer sheets both have a finite set of options. Scroll even at 200% font size. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerOptionsSheet(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AarisColor.BgRaise,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { content() }
    }
}

@Composable
internal fun PlayerSheetHeading(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val titleText: @Composable (Modifier) -> Unit = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = AarisColor.Ink,
                modifier = it.semantics { heading() },
            )
        }
        if (action != null && maxWidth < 260.dp * LocalDensity.current.fontScale) {
            Column {
                titleText(Modifier.fillMaxWidth())
                action()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                titleText(Modifier.weight(1f))
                action?.invoke()
            }
        }
    }
}

/** Announce both the switch and its label as one action. */
@Composable
internal fun PerBookSpeedSwitch(
    isPinned: Boolean,
    speedLabel: String,
    onPinnedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(AarisColor.BgHover)
            .toggleable(value = isPinned, role = Role.Switch, onValueChange = onPinnedChange)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Only for this book", style = MaterialTheme.typography.titleMedium, color = AarisColor.Ink)
            MetaText(
                text = if (isPinned) "This book uses $speedLabel. Turn off to use your usual speed."
                else "Save $speedLabel for this book without changing your usual speed.",
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = isPinned, onCheckedChange = null)
    }
}

/** Fine adjustments stay open so the listener can make several changes and hear the result. */
@Composable
internal fun FineSpeedStepper(speed: Float, speedLabel: String, onSpeedChange: (Float) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SpeedStepButton(speed, -1, onSpeedChange)
        Text(
            text = speedLabel,
            style = MaterialTheme.typography.titleLarge,
            color = AarisColor.Accent,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        SpeedStepButton(speed, 1, onSpeedChange)
    }
}

@Composable
private fun SpeedStepButton(speed: Float, direction: Int, onSpeedChange: (Float) -> Unit) {
    val faster = direction > 0
    Button(
        onClick = { onSpeedChange(stepSpeed(speed, direction)) },
        enabled = canStepSpeed(speed, direction),
        shape = CircleShape,
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = AarisColor.BgHover, contentColor = AarisColor.Ink),
        modifier = Modifier.size(52.dp)
            .testTag(if (faster) "speed_step_up" else "speed_step_down")
            .semantics { contentDescription = if (faster) "Faster" else "Slower" },
    ) {
        Text(if (faster) "+" else "−", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun PlayerSpeedOptions(speed: Float, onChoose: (Float) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 252.dp * LocalDensity.current.fontScale) 2 else 3
        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            speedOptions(speed).chunked(columns).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { preset ->
                        SpeedOptionRow(
                            label = formatSpeed(preset),
                            selected = kotlin.math.abs(preset - speed) < 0.01f,
                            modifier = Modifier.weight(1f),
                            onClick = { onChoose(preset) },
                        )
                    }
                    repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun SpeedOptionRow(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .heightIn(min = MinTouchTargetSize)
            .clip(MaterialTheme.shapes.medium)
            .background(if (selected) AarisColor.Accent else AarisColor.BgHover)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
    ) {
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = AarisColor.Bg, modifier = Modifier.size(16.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) AarisColor.Bg else AarisColor.Ink,
        )
    }
}

@Composable
internal fun PlayerChapterChoice(index: Int, title: String, status: String?, onClick: () -> Unit) {
    val current = status != null
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(if (current) AarisColor.BgHover else AarisColor.BgRaise)
            .clickable(role = Role.Button, onClickLabel = "Go to chapter", onClick = onClick)
            .semantics { selected = current }
            .heightIn(min = MinTouchTargetSize)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MetaText(text = (index + 1).toString(), color = if (current) AarisColor.Accent else AarisColor.Dim)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = AarisColor.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (status != null) MetaText(status, color = AarisColor.Accent)
        }
    }
}

@Composable
internal fun JumpBackSleepTimeField(
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    onJump: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val field: @Composable (Modifier) -> Unit = { modifier ->
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text("Fell asleep at") },
                placeholder = { Text("23:49") },
                singleLine = true,
                isError = error != null,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onJump() }),
                modifier = modifier,
            )
        }
        if (maxWidth < 260.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field(Modifier.fillMaxWidth())
                Button(onClick = onJump, modifier = Modifier.fillMaxWidth()) { Text("Jump") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                field(Modifier.weight(1f))
                Button(onClick = onJump) { Text("Jump") }
            }
        }
    }
    error?.let { AnnouncedError(text = it, modifier = Modifier.padding(top = 4.dp)) }
}

/** Errors in response to a listener action should be heard as well as seen. */
@Composable
internal fun AnnouncedError(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = AarisColor.Danger,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun SleepTimerOption(
    label: String,
    isDefault: Boolean = false,
    supporting: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(AarisColor.BgHover)
            .clickable(onClickLabel = "Start sleep timer", role = Role.Button, onClick = onClick)
            .heightIn(min = MinTouchTargetSize)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = AarisColor.Ink)
            supporting?.let { MetaText(it) }
        }
        if (isDefault) AarisTag(text = "Default", color = AarisColor.Accent)
    }
}
