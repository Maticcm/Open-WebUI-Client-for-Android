package com.maticcm.openwebuiclient.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*

@Composable
internal fun AppearancePicker(current: Appearance, theme: ThemePreferences, onSelect: (Appearance) -> Unit) {
    val context = LocalContext.current
    val day = remember(theme, context) { resolveThemeColors(context, false, theme) }
    val night = remember(theme, context) { resolveThemeColors(context, true, theme) }
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Appearance.entries.forEach { option ->
            PreviewChoice(
                label = option.name.lowercase().replaceFirstChar(Char::uppercaseChar),
                colors = if (option == Appearance.DARK) night else day,
                split = night.takeIf { option == Appearance.SYSTEM },
                selected = current == option,
                available = true,
                onClick = { onSelect(option) },
            )
        }
    }
}

@Composable
internal fun ThemeScreen(state: ClientState, onAction: (ClientAction) -> Unit) {
    val selected = state.reading.theme
    val dark = when (state.appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.DARK -> true
        Appearance.LIGHT -> false
    }
    val context = LocalContext.current
    fun update(value: ThemePreferences) = onAction(ClientAction.SetReading(state.reading.copy(theme = value)))
    WorkspacePage("Color theme", { onAction(ClientAction.OpenSettings) }) {
        Row(Modifier.fillMaxWidth().selectableGroup()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp))
            .padding(3.dp)) {
            Appearance.entries.forEach { option ->
                val active = state.appearance == option
                val colors = MaterialTheme.colorScheme
                Box(Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                    .background(if (active) colors.onSurface else Color.Transparent)
                    .selectable(active, role = Role.RadioButton) { onAction(ClientAction.SetAppearance(option)) }
                    .heightIn(min = Layout.touchTarget), contentAlignment = Alignment.Center) {
                    Text(option.name.lowercase().replaceFirstChar(Char::uppercaseChar),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) colors.surface else colors.onSurfaceVariant)
                }
            }
        }
        PreferenceToggle("Tint backgrounds", selected.tintedBackgrounds) {
            update(selected.copy(tintedBackgrounds = it))
        }
        SectionLabel("Palette")
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale
            val columns = when {
                maxWidth / scale >= 328.dp -> 3
                maxWidth / scale >= 216.dp -> 2
                else -> 1
            }
            Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ColorTheme.entries.chunked(columns).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        group.forEach { option ->
                            val available = option != ColorTheme.DYNAMIC || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            val prefs = selected.copy(theme = option)
                            // Moving an RGB slider only invalidates the custom swatch.
                            val preview = remember(context, dark, option, prefs.tintedBackgrounds,
                                prefs.customAccent.takeIf { option == ColorTheme.CUSTOM }) {
                                resolveThemeColors(context, dark, prefs)
                            }
                            PreviewChoice(option.label, preview, selected.theme == option, available) {
                                update(prefs)
                            }
                        }
                        repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (selected.theme == ColorTheme.CUSTOM) {
            CustomAccent(selected.customAccent) { update(selected.copy(customAccent = it)) }
        }
        Hairline(Modifier.padding(vertical = 8.dp))
        SettingsAction("Reset appearance", Glyph.Refresh) {
            onAction(ClientAction.SetAppearance(Appearance.SYSTEM, resetPalette = true))
        }
    }
}

@Composable
private fun RowScope.PreviewChoice(
    label: String,
    colors: ColorScheme,
    selected: Boolean,
    available: Boolean,
    split: ColorScheme? = null,
    onClick: () -> Unit,
) {
    val ink = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.weight(1f).clip(shape).selectable(selected, enabled = available,
        role = Role.RadioButton, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(76.dp).clip(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) ink.primary else ink.outlineVariant, shape)) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                fun render(palette: ColorScheme) {
                    fun bar(x: Float, y: Float, width: Float, height: Float, color: Color) {
                        drawRoundRect(color, Offset(w * x, h * y), Size(w * width, h * height), CornerRadius(h * height / 2))
                    }
                    drawRect(palette.background)
                    val accent = palette.primary
                    val text = palette.onBackground
                    bar(.09f, .14f, .23f, .045f, text)
                    bar(.48f, .32f, .43f, .12f, lerp(palette.surfaceContainerHigh, accent, .22f))
                    bar(.09f, .50f, .64f, .04f, text.copy(alpha = .7f))
                    bar(.09f, .60f, .43f, .04f, text.copy(alpha = .4f))
                    bar(.07f, .74f, .86f, .17f, palette.surfaceContainerHigh)
                    drawCircle(accent, h * .06f, Offset(w * .85f, h * .825f))
                    drawCircle(text.copy(alpha = .6f), h * .024f, Offset(w * .15f, h * .825f))
                }
                render(colors)
                if (split != null) clipRect(left = w / 2) { render(split) }
            }
            if (selected) Box(Modifier.align(Alignment.TopEnd).padding(5.dp)
                .size(18.dp).background(ink.primary, CircleShape), contentAlignment = Alignment.Center) {
                AppIcon(Glyph.Check, size = 13.dp, color = ink.onPrimary)
            }
        }
        Text(label, Modifier.padding(top = 7.dp, start = 2.dp), style = MaterialTheme.typography.bodyMedium,
            color = if (available) ink.onSurface else ink.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        if (!available) Text("Android 12 or later", Modifier.padding(start = 2.dp),
            style = MaterialTheme.typography.bodySmall, color = ink.onSurfaceVariant)
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CustomAccent(accent: Long, onChange: (Long) -> Unit) {
    var hex by rememberSaveable { mutableStateOf("%06X".format(accent and 0xffffff)) }
    LaunchedEffect(accent) {
        val current = hex.removePrefix("#").toLongOrNull(16)
        if (current != (accent and 0xffffff)) hex = "%06X".format(accent and 0xffffff)
    }
    SectionLabel("Custom accent")
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(0xff526fa8L, 0xff286b47L, 0xff76538cL, 0xff934d61L, 0xff815b18L, 0xff075f87L).forEach { color ->
            val chosen = (accent and 0xffffff) == (color and 0xffffff)
            Box(Modifier.size(48.dp).clip(CircleShape).selectable(
                selected = chosen, role = Role.RadioButton,
            ) { onChange(color) }.semantics { contentDescription = "Accent ${"%06X".format(color and 0xffffff)}" },
                contentAlignment = Alignment.Center) {
                if (chosen) Box(Modifier.size(36.dp).border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape))
                Box(Modifier.size(28.dp).background(Color(color), CircleShape))
            }
        }
    }
    InkField(hex, { input ->
        val digits = input.trim().removePrefix("#").uppercase()
        if (digits.length > 6 || digits.any { it !in '0'..'9' && it !in 'A'..'F' }) return@InkField
        hex = digits
        if (hex.length == 6) onChange(0xff000000 or hex.toLong(16))
    }, "HEX color", placeholder = "RRGGBB", modifier = Modifier.fillMaxWidth())
    if (hex.length != 6) Text("Enter six hexadecimal digits.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    listOf("Red" to 16, "Green" to 8, "Blue" to 0).forEach { (name, shift) ->
        val channel = ((accent shr shift) and 0xff).toInt()
        val mask = 0xffL shl shift
        val base = accent and mask.inv()
        val scale = LocalDensity.current.fontScale
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.width(54.dp * scale), style = MaterialTheme.typography.bodyMedium)
            Slider(value = channel.toFloat(), onValueChange = { value ->
                val next = value.roundToInt()
                if (next != channel) onChange(base or (next.toLong() shl shift))
            }, valueRange = 0f..255f, modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics {
                contentDescription = name
                stateDescription = "$channel of 255"
            },
                interactionSource = remember { MutableInteractionSource() },
                thumb = {
                    Box(Modifier.size(22.dp).background(MaterialTheme.colorScheme.onSurface, CircleShape)
                        .padding(3.dp).background(Color(accent), CircleShape))
                },
                track = {
                    Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(Color(base), Color(base or mask)))))
                })
            Text(channel.toString(), Modifier.width(32.dp * scale), style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End)
        }
    }
}
