package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.maticcm.openwebuiclient.core.ServerProfile

@Composable
internal fun WorkspacePage(title: String?, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (title != null) ScreenBar(title, onBack)
        Column(
            Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 540.dp)
                .fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Layout.gutter, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
            Column {
                Hairline()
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
                        }.heightIn(min = Layout.touchTarget).padding(vertical = 8.dp, horizontal = 4.dp),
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
            InkField(address, { address = it.take(2048) }, "Server address", Modifier.fillMaxWidth(),
                placeholder = "https://openwebui.example", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            InkField(name, { name = it.take(80) }, "Name (optional)", Modifier.fillMaxWidth())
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
                InkSwitch(allowHttp)
            }
            InkButton(
                "Connect",
                onClick = {
                    focus.clearFocus()
                    onAction(ClientAction.Connect(name, address, allowHttp))
                },
                enabled = address.isNotBlank() && !state.isBusy,
                leading = Glyph.Forward,
            )
        } else {
            InkButton("Add server", { adding = true }, leading = Glyph.Plus)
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
    InkDialog("Remove ${profile.name}?", onClose, "Remove server", onConfirm, destructive = true) {
        Text("This device will forget the server and its sign-in. Conversations stay on the server.",
            style = MaterialTheme.typography.bodyMedium)
    }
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
        InkField(email, { email = it.take(254) }, "Email", Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        InkField(password, { password = it.take(4096) }, "Password", Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        InkButton(
            "Sign in",
            onClick = {
                focus.clearFocus()
                onAction(ClientAction.SignIn(email, password))
                password = ""
            },
            enabled = email.isNotBlank() && password.isNotEmpty() && !state.isBusy,
            leading = Glyph.Forward,
        )
        if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
internal fun SettingsScreen(state: ClientState, onAction: (ClientAction) -> Unit) {
    var defaultModelOpen by rememberSaveable { mutableStateOf(false) }
    WorkspacePage("Settings", { onAction(ClientAction.OpenChat) }) {
        SectionLabel("Appearance")
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            Appearance.entries.forEach { appearance ->
                ChoiceRow(appearance.name.lowercase().replaceFirstChar(Char::uppercaseChar),
                    state.appearance == appearance) { onAction(ClientAction.SetAppearance(appearance)) }
            }
        }
        PreferenceRow("Typography", state.reading.typography.applicationFont.label) {
            onAction(ClientAction.OpenTypography)
        }
        Hairline(Modifier.padding(vertical = 8.dp))
        ReadingSettings(state.reading) { onAction(ClientAction.SetReading(it)) }
        Hairline(Modifier.padding(vertical = 8.dp))
        SectionLabel("Connection")
        state.activeProfile?.let { profile ->
            Text(profile.name, style = MaterialTheme.typography.titleMedium)
            Text(profile.endpoint.baseUrl, color = MaterialTheme.colorScheme.onSurfaceVariant)
            profile.version?.let { Text("Open WebUI $it", style = MaterialTheme.typography.bodySmall) }
            if (state.models.isNotEmpty()) {
                val defaultModel = state.models.find { it.id == profile.defaultModelId }
                PreferenceRow("Default model for new chats", defaultModel?.name ?: "Automatic") { defaultModelOpen = true }
            }
        }
        InkButton("Manage servers", { onAction(ClientAction.OpenServers) }, leading = Glyph.Server, filled = false)
        if (state.accountName != null) {
            InkButton("Refresh server data", { onAction(ClientAction.Refresh) }, leading = Glyph.Refresh,
                enabled = !state.isBusy, filled = false)
            InkButton("Sign out", { onAction(ClientAction.SignOut) }, leading = Glyph.SignOut,
                enabled = !state.isBusy, filled = false)
        }
    }
    if (defaultModelOpen) {
        ModelPicker(state, onClose = { defaultModelOpen = false }, onSelect = { id ->
            onAction(ClientAction.SetDefaultModel(id))
            defaultModelOpen = false
        }, forDefault = true, onClearDefault = {
            onAction(ClientAction.SetDefaultModel(null))
            defaultModelOpen = false
        })
    }
}

@Composable
private fun ReadingSettings(reading: ReadingPreferences, onChange: (ReadingPreferences) -> Unit) {
    SectionLabel("Chat controls")
    Column(Modifier.fillMaxWidth()) {
        PreferenceToggle("Compact conversation spacing", reading.compactSpacing) {
            onChange(reading.copy(compactSpacing = it))
        }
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

internal fun ReadingSize.title(): String = when (this) {
    ReadingSize.COMPACT -> "Compact"
    ReadingSize.STANDARD -> "Standard"
    ReadingSize.LARGE -> "Large"
    ReadingSize.EXTRA_LARGE -> "Extra large"
}

@Composable
internal fun PreferenceRow(label: String, summary: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
        .clickable(role = Role.Button, onClick = onClick).heightIn(min = Layout.touchTarget)
        .padding(horizontal = 4.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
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
        .padding(horizontal = 4.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        InkSwitch(enabled)
    }
}

@Composable
internal fun HistoryPanel(state: ClientState, onAction: (ClientAction) -> Unit, onClose: (() -> Unit)?) {
    var query by rememberSaveable { mutableStateOf("") }
    var delete by rememberSaveable { mutableStateOf<String?>(null) }
    var rename by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    val matches = state.history.filter { it.title.contains(query.trim(), ignoreCase = true) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandMark(30.dp, framed = false)
            Text("Conversations", Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge)
            if (onClose != null) IconAction(Glyph.Close, "Close conversations", onClose, tint = colors.onSurfaceVariant)
        }
        InkButton("New chat", { onAction(ClientAction.NewChat) }, leading = Glyph.Write, enabled = !state.isBusy)
        InkField(query, { query = it }, "Search chats",
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp), search = true)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item {
                Box(Modifier.padding(start = 4.dp, top = 7.dp, bottom = 6.dp)) {
                    SectionLabel(if (query.isBlank()) "Recent chats" else "Search results")
                }
            }
            if (matches.isEmpty()) item {
                Text(
                    if (query.isBlank()) "Your conversations will appear here." else "No matching conversations.",
                    Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            items(matches, key = { it.id }) { conversation ->
                val selected = state.conversation?.id == conversation.id
                val shape = RoundedCornerShape(8.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape)
                        .background(if (selected) colors.surfaceContainerHigh else Color.Transparent),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.weight(1f)
                            .selectable(selected, enabled = !state.isBusy, role = Role.Tab) {
                                onAction(ClientAction.OpenConversation(conversation.id))
                            }.heightIn(min = Layout.touchTarget).padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        AppIcon(Glyph.Chat, size = 16.dp, color = if (selected) InkAccent() else colors.onSurfaceVariant)
                        Text(conversation.title.ifBlank { "Untitled chat" }, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    }
                    HistoryActions(
                        enabled = !state.isBusy,
                        onRename = {
                            rename = conversation.id
                            title = conversation.title
                        },
                        onDelete = { delete = conversation.id },
                    )
                }
            }
        }
        Hairline()
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).heightIn(min = Layout.touchTarget)
                    .clickable(role = Role.Button, onClickLabel = "Switch server") { onAction(ClientAction.OpenServers) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier.size(32.dp).background(colors.surfaceContainerHigh, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) { AppIcon(Glyph.Server, color = colors.onSurfaceVariant, size = 17.dp) }
                Column(Modifier.weight(1f)) {
                    Text("Server", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Text(state.activeProfile?.name ?: "Choose a server", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall)
                }
                AppIcon(Glyph.Forward, color = colors.onSurfaceVariant, size = 14.dp)
            }
            IconAction(Glyph.Settings, "Settings", { onAction(ClientAction.OpenSettings) })
        }
    }
    if (delete != null) {
        InkDialog("Delete this conversation?", { delete = null }, "Delete conversation", {
            delete?.let { onAction(ClientAction.DeleteConversation(it)) }
            delete = null
        }, destructive = true) {
            Text("This deletes the conversation from your Open WebUI server.", style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (rename != null) {
        InkDialog("Rename conversation", { rename = null }, "Save name", {
            rename?.let { onAction(ClientAction.RenameConversation(it, title)) }
            rename = null
        }, enabled = title.isNotBlank()) {
            InkField(title, { title = it.take(100) }, "Conversation name", Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun HistoryActions(enabled: Boolean, onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(Glyph.More, "Conversation actions", { open = true }, enabled = enabled,
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        InkMenu(expanded = open, onClose = { open = false }) {
            InkButton("Rename", {
                open = false
                onRename()
            }, Modifier.fillMaxWidth(), leading = Glyph.Write, filled = false)
            InkButton("Delete", {
                open = false
                onDelete()
            }, Modifier.fillMaxWidth(), leading = Glyph.Trash, filled = false, destructive = true)
        }
    }
}

@Composable
internal fun ModelPicker(
    state: ClientState,
    onClose: () -> Unit,
    onSelect: (String) -> Unit,
    forDefault: Boolean = false,
    onClearDefault: () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    val selectedId = if (forDefault) state.activeProfile?.defaultModelId else state.selectedModel?.id
    val matches = state.models.filter { it.name.contains(query.trim(), ignoreCase = true) || it.id.contains(query.trim(), ignoreCase = true) }
    InkSheet(onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Text(if (forDefault) "Default model" else "Choose a model", Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall)
            state.activeProfile?.let { profile ->
                Text(profile.name, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            InkField(query, { query = it }, "Search models", Modifier.fillMaxWidth().padding(vertical = 12.dp),
                search = true)
            LazyColumn(Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 390.dp)) {
                if (forDefault && query.isBlank()) item {
                    ChoiceRow("Automatic", selectedId == null, subtitle = "Use the available server models", onSelect = onClearDefault)
                }
                if (matches.isEmpty()) item {
                    Text(if (state.models.isEmpty()) "This server has no available models." else "No matching models.",
                        Modifier.padding(vertical = 12.dp))
                }
                items(matches, key = { it.id }) { model ->
                    ChoiceRow(model.name, model.id == selectedId,
                        subtitle = model.id.takeUnless { it == model.name }) { onSelect(model.id) }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, subtitle: String? = null, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
        .background(if (selected) colors.surfaceContainer else Color.Transparent)
        .selectable(selected, role = Role.RadioButton, onClick = onSelect).heightIn(min = Layout.touchTarget)
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) AppIcon(Glyph.Check, size = 18.dp, color = InkAccent())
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
