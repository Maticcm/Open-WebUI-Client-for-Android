package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.ChatModel
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.ReadingSize
import com.maticcm.openwebuiclient.core.ReadingTypeface
import com.maticcm.openwebuiclient.core.ServerProfile

@Composable
private fun WorkspacePage(title: String?, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (title != null) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) IconAction(Glyph.Back, "Back", onBack)
                Text(title, Modifier.padding(horizontal = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
            }
        }
        Column(
            Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 540.dp)
                .fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
internal fun ServerScreen(state: ClientState, onAction: (ClientAction) -> Unit) {
    val focus = LocalFocusManager.current
    var address by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var allowHttp by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var remove by rememberSaveable { mutableStateOf<String?>(null) }
    val initial = state.profiles.isEmpty()
    WorkspacePage(
        title = if (initial) null else "Servers",
        onBack = if (state.accountName != null) ({ onAction(ClientAction.OpenChat) }) else null,
    ) {
        if (initial) {
            Spacer(Modifier.height(20.dp))
            BrandMark(56.dp)
            Text("Connect to your\nOpen WebUI server", Modifier.semantics { heading() },
                style = MaterialTheme.typography.displaySmall)
            Text("Enter the address you use to access Open WebUI.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
        }
        state.profiles.forEach { profile ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).clickable(enabled = !state.isBusy) {
                            if (profile.endpoint.baseUrl.startsWith("http://") && !profile.endpoint.allowInsecure) {
                                address = profile.endpoint.baseUrl
                                name = profile.name
                                adding = true
                            } else {
                                onAction(ClientAction.SelectServer(profile.id))
                            }
                        }.padding(16.dp),
                    ) {
                        Text(profile.name, style = MaterialTheme.typography.titleMedium)
                        Text(profile.endpoint.baseUrl, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.activeProfile?.id == profile.id) {
                        AppIcon(Glyph.Check, color = MaterialTheme.colorScheme.primary)
                    }
                    IconAction(Glyph.Trash, "Remove ${profile.name}", { remove = profile.id }, enabled = !state.isBusy)
                }
            }
        }
        if (initial || adding) {
            OutlinedTextField(address, { address = it.take(2048) }, Modifier.fillMaxWidth(),
                label = { Text("Server address") }, placeholder = { Text("https://openwebui.example") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = MaterialTheme.shapes.medium)
            OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(),
                label = { Text("Name (optional)") }, singleLine = true, shape = MaterialTheme.shapes.medium)
            Row(
                Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget)
                    .toggleable(value = allowHttp, role = Role.Switch, onValueChange = { allowHttp = it }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Allow HTTP", style = MaterialTheme.typography.titleSmall)
                    Text("HTTP sends credentials and conversations without encryption.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = allowHttp, onCheckedChange = null)
            }
            Button(
                onClick = {
                    focus.clearFocus()
                    onAction(ClientAction.Connect(name, address, allowHttp))
                },
                enabled = address.isNotBlank() && !state.isBusy,
                modifier = Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget),
            ) { Text("Connect") }
        } else {
            Button({ adding = true }, Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget)) {
                Text("Add server")
            }
        }
        if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    val selected = state.profiles.find { it.id == remove }
    if (selected != null) ConfirmRemoval(selected, { remove = null }) {
        onAction(ClientAction.RemoveServer(selected.id))
        remove = null
    }
}

@Composable
private fun ConfirmRemoval(profile: ServerProfile, onClose: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Remove ${profile.name}?") },
        text = { Text("This device will forget the server and its sign-in. Conversations stay on the server.") },
        confirmButton = { TextButton(onConfirm) { Text("Remove server") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

@Composable
internal fun SignInScreen(state: ClientState, onAction: (ClientAction) -> Unit) {
    val focus = LocalFocusManager.current
    val profile = state.activeProfile
    var email by rememberSaveable(profile?.id) { mutableStateOf("") }
    var password by remember(profile?.id) { mutableStateOf("") }
    WorkspacePage("Sign in", { onAction(ClientAction.OpenServers) }) {
        BrandMark(48.dp)
        Text(profile?.name ?: "Open WebUI", Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
        profile?.endpoint?.baseUrl?.let {
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        if (profile?.endpoint?.allowInsecure == true) {
            Text("This server uses unencrypted HTTP.", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(email, { email = it.take(254) }, Modifier.fillMaxWidth(), label = { Text("Email") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            shape = MaterialTheme.shapes.medium)
        OutlinedTextField(password, { password = it.take(4096) }, Modifier.fillMaxWidth(), label = { Text("Password") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), shape = MaterialTheme.shapes.medium)
        Button(
            onClick = {
                focus.clearFocus()
                onAction(ClientAction.SignIn(email, password))
                password = ""
            },
            enabled = email.isNotBlank() && password.isNotEmpty() && !state.isBusy,
            modifier = Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget),
        ) { Text("Sign in") }
        if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
internal fun SettingsScreen(state: ClientState, onAction: (ClientAction) -> Unit) {
    WorkspacePage("Settings", { onAction(ClientAction.OpenChat) }) {
        Text("Appearance", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Appearance.entries.forEach { appearance ->
                    ChoiceRow(appearance.name.lowercase().replaceFirstChar(Char::uppercaseChar),
                        state.appearance == appearance) { onAction(ClientAction.SetAppearance(appearance)) }
                }
            }
        }
        ReadingSettings(state.reading) { onAction(ClientAction.SetReading(it)) }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text("Connection", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        state.activeProfile?.let { profile ->
            Text(profile.name, style = MaterialTheme.typography.titleMedium)
            Text(profile.endpoint.baseUrl, color = MaterialTheme.colorScheme.onSurfaceVariant)
            profile.version?.let { Text("Open WebUI $it", style = MaterialTheme.typography.bodySmall) }
        }
        TextButton({ onAction(ClientAction.OpenServers) }) { Text("Manage servers") }
        if (state.accountName != null) {
            TextButton({ onAction(ClientAction.Refresh) }, enabled = !state.isBusy) { Text("Refresh server data") }
            TextButton({ onAction(ClientAction.SignOut) }, enabled = !state.isBusy) { Text("Sign out") }
        }
    }
}

@Composable
private fun ReadingSettings(reading: ReadingPreferences, onChange: (ReadingPreferences) -> Unit) {
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    Text("Reading", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            PreferenceRow("Message text size", reading.size.title()) { picker = "size" }
            PreferenceRow("Reply typeface", if (reading.typeface == ReadingTypeface.SYSTEM) "System sans" else "Serif") {
                picker = "typeface"
            }
            PreferenceToggle("Compact conversation spacing", reading.compactSpacing) {
                onChange(reading.copy(compactSpacing = it))
            }
        }
    }
    Text("Chat controls", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            PreferenceToggle("Show starter suggestions", reading.starterIdeas) {
                onChange(reading.copy(starterIdeas = it))
            }
            PreferenceToggle("Animate composer size", reading.animateComposer) {
                onChange(reading.copy(animateComposer = it))
            }
            PreferenceToggle("Hide keyboard after sending", reading.hideKeyboardAfterSending) {
                onChange(reading.copy(hideKeyboardAfterSending = it))
            }
        }
    }
    if (reading != ReadingPreferences()) {
        TextButton({ onChange(ReadingPreferences()) }) { Text("Reset reading and chat controls") }
    }
    if (picker != null) {
        val chooseSize = picker == "size"
        AlertDialog(
            onDismissRequest = { picker = null },
            title = { Text(if (chooseSize) "Message text size" else "Reply typeface") },
            text = {
                Column {
                    if (chooseSize) {
                        ReadingSize.entries.forEach { size ->
                            ChoiceRow(size.title(), reading.size == size) {
                                onChange(reading.copy(size = size))
                                picker = null
                            }
                        }
                    } else {
                        ReadingTypeface.entries.forEach { typeface ->
                            ChoiceRow(if (typeface == ReadingTypeface.SYSTEM) "System sans" else "Serif",
                                reading.typeface == typeface) {
                                onChange(reading.copy(typeface = typeface))
                                picker = null
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ picker = null }) { Text("Cancel") } },
        )
    }
}

private fun ReadingSize.title(): String = when (this) {
    ReadingSize.COMPACT -> "Compact"
    ReadingSize.STANDARD -> "Standard"
    ReadingSize.LARGE -> "Large"
    ReadingSize.EXTRA_LARGE -> "Extra large"
}

@Composable
private fun PreferenceRow(label: String, summary: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget).clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        AppIcon(Glyph.Forward, color = MaterialTheme.colorScheme.onSurfaceVariant, size = 17.dp)
    }
}

@Composable
private fun PreferenceToggle(label: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget)
        .toggleable(enabled, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(enabled, onCheckedChange = null)
    }
}

@Composable
internal fun HistoryPanel(state: ClientState, onAction: (ClientAction) -> Unit, onClose: (() -> Unit)?) {
    var query by rememberSaveable { mutableStateOf("") }
    var delete by rememberSaveable { mutableStateOf<String?>(null) }
    var rename by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    val matches = state.history.filter { it.title.contains(query.trim(), ignoreCase = true) }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Conversations", Modifier.weight(1f).padding(start = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge)
            if (onClose != null) IconAction(Glyph.Close, "Close conversations", onClose)
        }
        Button({ onAction(ClientAction.NewChat) }, Modifier.fillMaxWidth(), enabled = !state.isBusy) {
            Text("New chat")
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 10.dp),
            leadingIcon = { AppIcon(Glyph.Search) }, label = { Text("Search chats") }, singleLine = true,
            shape = MaterialTheme.shapes.medium)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (matches.isEmpty()) item {
                Text(if (query.isBlank()) "Your conversations will appear here." else "No matching conversations.",
                    Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(matches, key = { it.id }) { conversation ->
                Surface(
                    color = if (state.conversation?.id == conversation.id) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(conversation.title.ifBlank { "Untitled chat" }, Modifier.weight(1f)
                            .clickable(enabled = !state.isBusy) { onAction(ClientAction.OpenConversation(conversation.id)) }
                            .heightIn(min = Layout.touchTarget).padding(horizontal = 12.dp, vertical = 14.dp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        HistoryActions(
                            enabled = !state.isBusy,
                            onRename = { rename = conversation.id; title = conversation.title },
                            onDelete = { delete = conversation.id },
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = Layout.touchTarget)
                    .clickable(onClickLabel = "Switch server") { onAction(ClientAction.OpenServers) }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppIcon(Glyph.Server, color = MaterialTheme.colorScheme.primary, size = 20.dp)
                Column(Modifier.weight(1f)) {
                    Text("Server", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(state.activeProfile?.name ?: "Choose a server", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall)
                }
                AppIcon(Glyph.Forward, color = MaterialTheme.colorScheme.onSurfaceVariant, size = 16.dp)
            }
            IconAction(Glyph.Settings, "Settings", { onAction(ClientAction.OpenSettings) })
        }
    }
    if (delete != null) {
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text("Delete this conversation?") },
            text = { Text("This deletes the conversation from your Open WebUI server.") },
            confirmButton = { TextButton({
                delete?.let { onAction(ClientAction.DeleteConversation(it)) }
                delete = null
            }) { Text("Delete conversation") } },
            dismissButton = { TextButton({ delete = null }) { Text("Cancel") } },
        )
    }
    if (rename != null) {
        AlertDialog(
            onDismissRequest = { rename = null },
            title = { Text("Rename conversation") },
            text = { OutlinedTextField(title, { title = it.take(100) }, label = { Text("Conversation name") },
                singleLine = true) },
            confirmButton = {
                TextButton({
                    rename?.let { onAction(ClientAction.RenameConversation(it, title)) }
                    rename = null
                }, enabled = title.isNotBlank()) { Text("Save name") }
            },
            dismissButton = { TextButton({ rename = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun HistoryActions(enabled: Boolean, onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(Glyph.More, "Conversation actions", { open = true }, enabled = enabled)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Rename") }, onClick = {
                open = false
                onRename()
            })
            DropdownMenuItem(text = { Text("Delete") }, onClick = {
                open = false
                onDelete()
            })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelPicker(state: ClientState, onClose: () -> Unit, onSelect: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val matches = state.models.filter { it.name.contains(query.trim(), ignoreCase = true) || it.id.contains(query.trim(), ignoreCase = true) }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text("Choose a model", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            state.activeProfile?.let { profile ->
                Text(profile.name, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 12.dp),
                label = { Text("Search models") }, singleLine = true, leadingIcon = { AppIcon(Glyph.Search) },
                shape = MaterialTheme.shapes.medium)
            LazyColumn(Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 390.dp)) {
                if (matches.isEmpty()) item {
                    Text(if (state.models.isEmpty()) "This server has no available models." else "No matching models.",
                        Modifier.padding(vertical = 14.dp))
                }
                items(matches, key = { it.id }) { model ->
                    ChoiceRow(model.name, model.id == state.selectedModel?.id,
                        subtitle = model.id.takeUnless { it == model.name }) { onSelect(model.id) }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, subtitle: String? = null, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).heightIn(min = Layout.touchTarget)
        .padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        RadioButton(selected = selected, onClick = null)
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewServers() = OpenWebUiApp(ClientState(), {})

@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewChat() {
    val model = ChatModel("preview", "Local model")
    OpenWebUiApp(ClientState(destination = Destination.CHAT, selectedModel = model, models = listOf(model)), {})
}
