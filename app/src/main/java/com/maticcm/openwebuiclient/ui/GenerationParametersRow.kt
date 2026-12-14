package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.GenerationParameterInput
import com.maticcm.openwebuiclient.core.GenerationParameters

@Composable
internal fun GenerationParametersRow(parameters: GenerationParameters, onApply: (GenerationParameters) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val summary = if (parameters.isEmpty) "Use model defaults" else buildList {
        parameters.temperature?.let { add("Temperature $it") }
        parameters.topP?.let { add("Top P $it") }
        parameters.maxTokens?.let { add("Max tokens $it") }
        parameters.seed?.let { add("Seed $it") }
    }.joinToString(" · ")
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .clickable(role = Role.Button) { editing = true }
        .heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(Glyph.Sliders, size = 19.dp)
        Column(Modifier.weight(1f)) {
            Text("Generation settings", style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        AppIcon(Glyph.Forward, color = colors.onSurfaceVariant, size = 17.dp)
    }
    if (!editing) return
    var temperature by rememberSaveable { mutableStateOf(parameters.temperature?.toString().orEmpty()) }
    var topP by rememberSaveable { mutableStateOf(parameters.topP?.toString().orEmpty()) }
    var limit by rememberSaveable { mutableStateOf(parameters.maxTokens?.toString().orEmpty()) }
    var seed by rememberSaveable { mutableStateOf(parameters.seed?.toString().orEmpty()) }
    val input = GenerationParameterInput(temperature, topP, limit, seed)
    InkDialog("Generation settings", { editing = false }, "Apply", {
        input.parameters?.let(onApply)
        editing = false
    }, enabled = input.parameters != null) {
        Text("Leave a field blank to use the model default. Some models ignore these settings.",
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        ParameterPair({
            ParameterField("Temperature", temperature, { temperature = it }, "0–2", KeyboardType.Decimal,
                if (input.invalidTemperature) "Enter 0 to 2" else null)
        }, {
            ParameterField("Top P", topP, { topP = it }, "0–1", KeyboardType.Decimal,
                if (input.invalidTopP) "Enter 0 to 1" else null)
        })
        ParameterPair({
            ParameterField("Max tokens", limit, { limit = it }, "Default", KeyboardType.Number,
                if (input.invalidMaxTokens) "Enter an integer from −2 to 2147483647" else null)
        }, {
            ParameterField("Seed", seed, { seed = it }, "Default", KeyboardType.Number,
                if (input.invalidSeed) "Enter a nonnegative 64-bit integer" else null, last = true)
        })
        InkButton("Reset to defaults", {
            temperature = ""
            topP = ""
            limit = ""
            seed = ""
        }, Modifier.fillMaxWidth(), filled = false, enabled = input.parameters?.isEmpty != true)
    }
}

@Composable
private fun ParameterPair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 266.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { first(); second() }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { first() }
                Box(Modifier.weight(1f)) { second() }
            }
        }
    }
}

@Composable
private fun ParameterField(
    label: String, value: String, onChange: (String) -> Unit, placeholder: String, type: KeyboardType,
    issue: String?, last: Boolean = false,
) {
    Column(Modifier.fillMaxWidth().semantics { if (issue != null) error(issue) },
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        InkField(value, onChange, label, placeholder = placeholder,
            keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = if (last) ImeAction.Done else ImeAction.Next))
        if (issue != null) Text(issue, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}
