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
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*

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
        Text("Make it yours", style = MaterialTheme.typography.titleLarge)
        Text("Choose a palette for your conversations and controls.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ColorTheme.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { option ->
                        val available = option != ColorTheme.DYNAMIC || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        val preview = remember(context, dark, option, selected.customAccent, selected.tintedBackgrounds) {
                            resolveThemeColors(context, dark, selected.copy(theme = option))
                        }
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                            .selectable(selected = selected.theme == option, enabled = available, role = Role.RadioButton) {
                                update(selected.copy(theme = option))
                            }.padding(bottom = 4.dp)) {
                            MiniThemePreview(preview, selected.theme == option)
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 2.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(option.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                                    color = if (available) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (selected.theme == option) FontWeight.SemiBold else FontWeight.Normal)
                                if (selected.theme == option) AppIcon(Glyph.Check, size = 17.dp, color = MaterialTheme.colorScheme.primary)
                            }
                            if (!available) Text("Android 12 or later", Modifier.padding(start = 2.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Hairline(Modifier.padding(vertical = 8.dp))
        PreferenceToggle("Tint backgrounds", selected.tintedBackgrounds) {
            update(selected.copy(tintedBackgrounds = it))
        }
        if (selected.theme == ColorTheme.CUSTOM) {
            CustomAccent(selected.customAccent) { update(selected.copy(customAccent = it)) }
        }
        SettingsAction("Reset appearance", Glyph.Refresh) {
            update(ThemePreferences())
            onAction(ClientAction.SetAppearance(Appearance.SYSTEM))
        }
    }
}

@Composable
private fun MiniThemePreview(colors: androidx.compose.material3.ColorScheme, selected: Boolean) {
    Box(Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(12.dp))
        .background(colors.background)
        .border(if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            RoundedCornerShape(12.dp)).padding(11.dp)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.width(42.dp).height(5.dp).clip(CircleShape).background(colors.onBackground.copy(alpha = .8f)))
            Spacer(Modifier.weight(1f))
            Box(Modifier.width(54.dp).height(13.dp).align(Alignment.End).clip(RoundedCornerShape(6.dp)).background(colors.surfaceContainerHigh))
            Box(Modifier.fillMaxWidth(.7f).height(4.dp).clip(CircleShape).background(colors.onBackground.copy(alpha = .5f)))
            Box(Modifier.fillMaxWidth(.5f).height(4.dp).clip(CircleShape).background(colors.onBackground.copy(alpha = .25f)))
            Row(Modifier.fillMaxWidth().height(17.dp).clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainerHigh)
                .padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(9.dp).background(colors.primary, CircleShape))
            }
        }
    }
}

@Composable
private fun CustomAccent(accent: Long, onChange: (Long) -> Unit) {
    var hex by rememberSaveable { mutableStateOf("%06X".format(accent and 0xffffff)) }
    LaunchedEffect(accent) {
        val current = hex.removePrefix("#").toLongOrNull(16)
        if (current != (accent and 0xffffff)) hex = "%06X".format(accent and 0xffffff)
    }
    Text("Custom accent", style = MaterialTheme.typography.titleSmall)
    Column {
      listOf(0xff526fa8L, 0xff286b47L, 0xff76538cL, 0xff934d61L, 0xff815b18L, 0xff075f87L).chunked(3).forEach { group ->
       Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        group.forEach { color ->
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
      }
    }
    InkField(hex, { input ->
        hex = input.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
        if (hex.length == 6) onChange(0xff000000 or hex.toLong(16))
    }, "HEX color", placeholder = "RRGGBB", modifier = Modifier.fillMaxWidth())
    if (hex.length != 6) Text("Enter six hexadecimal digits.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    listOf("Red" to 16, "Green" to 8, "Blue" to 0).forEach { (name, shift) ->
        val channel = ((accent shr shift) and 0xff).toInt()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.width(54.dp), style = MaterialTheme.typography.bodyMedium)
            Slider(value = channel.toFloat(), onValueChange = { value ->
                val mask = 0xffL shl shift
                onChange((accent and mask.inv()) or (value.toInt().toLong() shl shift))
            }, valueRange = 0f..255f, modifier = Modifier.weight(1f).semantics { contentDescription = name },
                colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary))
            Text(channel.toString(), Modifier.width(32.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}
