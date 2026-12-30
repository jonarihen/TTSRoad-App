package dk.perspektiva.ttsroad.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One palette for Compose and all the custom controls. */
data class AarisPalette(
    val bg: Color,
    val bgRaise: Color,
    val bgHover: Color,
    val bgInput: Color,
    val ink: Color,
    val muted: Color,
    val dim: Color,
    val disabled: Color,
    val controlOutline: Color,
    val line: Color,
    val lineSoft: Color,
    val accent: Color,
    val ok: Color,
    val warning: Color,
    val danger: Color,
) {
    companion object {
        val Standard = AarisPalette(
            bg = Color(0xFF0D1320),
            bgRaise = Color(0xFF192334),
            bgHover = Color(0xFF232F41),
            bgInput = Color(0xFF101927),
            ink = Color(0xFFF9F6EE),
            muted = Color(0xFFB7C4D5),
            dim = Color(0xFF9EAEC2),
            disabled = Color(0xFF65748A),
            controlOutline = Color(0xFF7F92AC),
            line = Color(0xFF344256),
            lineSoft = Color(0xFF263347),
            accent = Color(0xFF79E0C4),
            ok = Color(0xFF9BE1A3),
            warning = Color(0xFFFFCB82),
            danger = Color(0xFFFF999B),
        )

        /** True black for OLED panels, with a gentler foreground for bedtime listening. */
        val Night = AarisPalette(
            bg = Color.Black,
            bgRaise = Color(0xFF0C1119),
            bgHover = Color(0xFF171E28),
            bgInput = Color.Black,
            ink = Color(0xFFD4DBE1),
            muted = Color(0xFFA3AEC0),
            dim = Color(0xFF8F9BAE),
            disabled = Color(0xFF586373),
            controlOutline = Color(0xFF728097),
            line = Color(0xFF283340),
            lineSoft = Color(0xFF1E2834),
            accent = Color(0xFF70C6B0),
            ok = Color(0xFF92C69A),
            warning = Color(0xFFDBB27C),
            danger = Color(0xFFEC8D92),
        )

        val all: List<AarisPalette> = listOf(Standard, Night)
    }
}

object AarisColor {
    // Snapshot state makes switching the bedtime palette immediate, even in a sheet.
    var palette: AarisPalette by mutableStateOf(AarisPalette.Standard)

    val Bg: Color get() = palette.bg
    val BgRaise: Color get() = palette.bgRaise
    val BgHover: Color get() = palette.bgHover
    val BgInput: Color get() = palette.bgInput
    val Ink: Color get() = palette.ink
    val Muted: Color get() = palette.muted
    val Dim: Color get() = palette.dim
    val Disabled: Color get() = palette.disabled
    val ControlOutline: Color get() = palette.controlOutline
    val Line: Color get() = palette.line
    val LineSoft: Color get() = palette.lineSoft
    val Accent: Color get() = palette.accent
    val Ok: Color get() = palette.ok
    val Warning: Color get() = palette.warning
    val Danger: Color get() = palette.danger
}

/** Reserve fixed-width type for technical data and clocks. */
val MonoFamily: FontFamily = FontFamily.Monospace

private fun AarisPalette.colorScheme() = darkColorScheme(
    primary = accent,
    onPrimary = bg,
    primaryContainer = Color(0xFF1A443F),
    onPrimaryContainer = Color(0xFFA5F2DD),
    inversePrimary = Color(0xFF16614F),
    secondary = Color(0xFFAECAEF),
    onSecondary = bg,
    secondaryContainer = Color(0xFF253E51),
    onSecondaryContainer = Color(0xFFD7EBFF),
    tertiary = warning,
    onTertiary = bg,
    tertiaryContainer = Color(0xFF4F361D),
    onTertiaryContainer = Color(0xFFFFDDB0),
    background = bg,
    onBackground = ink,
    surface = bgRaise,
    onSurface = ink,
    surfaceVariant = bgHover,
    onSurfaceVariant = muted,
    surfaceTint = accent,
    inverseSurface = ink,
    inverseOnSurface = bg,
    surfaceDim = bg,
    surfaceBright = bgHover,
    surfaceContainerLowest = bgInput,
    surfaceContainerLow = bgRaise,
    surfaceContainer = bgRaise,
    surfaceContainerHigh = bgHover,
    surfaceContainerHighest = line,
    outline = controlOutline,
    outlineVariant = line,
    error = danger,
    onError = bg,
    errorContainer = Color(0xFF532633),
    onErrorContainer = Color(0xFFFFDADF),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private fun type(
    size: Int,
    height: Int,
    weight: FontWeight = FontWeight.Normal,
    family: FontFamily = FontFamily.Default,
) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = height.sp,
    letterSpacing = 0.sp,
)

private val AppTypography = Typography(
    displaySmall = type(34, 40, FontWeight.Bold, FontFamily.Serif),
    headlineMedium = type(28, 34, FontWeight.Bold, FontFamily.Serif),
    headlineSmall = type(24, 29, FontWeight.Bold, FontFamily.Serif),
    titleLarge = type(20, 25, FontWeight.Bold),
    titleMedium = type(16, 21, FontWeight.SemiBold),
    titleSmall = type(14, 19, FontWeight.SemiBold),
    bodyLarge = type(16, 24),
    bodyMedium = type(14, 20),
    bodySmall = type(13, 18),
    labelLarge = type(14, 19, FontWeight.SemiBold),
    labelMedium = type(13, 18, FontWeight.Medium),
    labelSmall = type(12, 16, FontWeight.Medium),
)

val LocalReadableText = staticCompositionLocalOf { false }

private val ReadableTypography = AppTypography.copy(
    bodyLarge = type(17, 26),
    bodyMedium = type(16, 23),
    bodySmall = type(14, 20),
    labelLarge = type(16, 22, FontWeight.SemiBold),
    labelMedium = type(15, 21, FontWeight.Medium),
    labelSmall = type(14, 20, FontWeight.Medium),
)

@Composable
fun TtsRoadTheme(readableText: Boolean = false, content: @Composable () -> Unit) {
    val palette = AarisColor.palette
    CompositionLocalProvider(LocalReadableText provides readableText) {
        MaterialTheme(
            colorScheme = remember(palette) { palette.colorScheme() },
            shapes = AppShapes,
            typography = if (readableText) ReadableTypography else AppTypography,
            content = content,
        )
    }
}

/** Headings are explicit so a server-provided string can never change a label's role. */
@Composable
fun MetaHeading(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AarisColor.Muted,
) {
    Text(
        text = text,
        modifier = modifier.semantics { heading() },
        color = color,
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
fun MetaText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AarisColor.Muted,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        minLines = minLines,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
fun AarisTag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AarisColor.Muted,
) {
    Text(
        text = text,
        modifier = modifier
            .background(color.copy(alpha = 0.09f), MaterialTheme.shapes.small)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        color = color,
        style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
fun ThinProgress(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 4.dp,
) {
    val shape = RoundedCornerShape(50)
    Box(modifier.height(height).clip(shape).background(AarisColor.Line)) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(AarisColor.Accent, shape),
        )
    }
}

@Composable
fun AarisCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = AarisColor.BgRaise, contentColor = AarisColor.Ink)
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, colors = colors) { content() }
    } else {
        Card(modifier = modifier, colors = colors) { content() }
    }
}

val MinTouchTargetSize = 48.dp

@Composable
fun <T> AarisChoiceRow(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FlowRow(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            OutlinedButton(
                onClick = { onSelect(option) },
                enabled = enabled,
                modifier = Modifier
                    .heightIn(min = MinTouchTargetSize)
                    .semantics { this.selected = isSelected },
                border = BorderStroke(
                    1.dp,
                    when {
                        !enabled -> AarisColor.Line
                        isSelected -> AarisColor.Accent
                        else -> AarisColor.ControlOutline
                    },
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (isSelected) AarisColor.Accent.copy(alpha = 0.10f) else Color.Transparent,
                    contentColor = if (isSelected) AarisColor.Accent else AarisColor.Muted,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(label(option))
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            modifier = Modifier.align(Alignment.CenterVertically).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                modifier = Modifier.heightIn(min = MinTouchTargetSize),
            ) {
                Text(actionLabel)
            }
        }
    }
}

/** A less frequent action with room to explain its effect or why it is unavailable. */
@Composable
fun AarisActionRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Overrides the title colour. For a destructive row — pass [AarisColor.Danger]. */
    color: Color = Color.Unspecified,
) {
    Column(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MinTouchTargetSize)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                // Disabled, not de-emphasised: Dim is readable body text, and reusing it here
                // would leave an unavailable row looking available.
                color = when {
                    !enabled -> AarisColor.Disabled
                    color != Color.Unspecified -> color
                    else -> AarisColor.Ink
                },
            )
            Spacer(modifier = Modifier.height(2.dp))
            MetaText(text = subtitle, color = AarisColor.Dim)
        }
        HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)
    }
}
