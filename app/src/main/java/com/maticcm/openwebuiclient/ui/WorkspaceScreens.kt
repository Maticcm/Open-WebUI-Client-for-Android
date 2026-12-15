package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ChatModel
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.ReadingSize
import com.maticcm.openwebuiclient.core.ServerProfile

@Composable
internal fun WorkspacePage(
    title: String?,
    onBack: (() -> Unit)?,
    centered: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        if (title != null) Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = if (centered) 408.dp else 540.dp)) {
            ScreenBar(title, onBack)
        }
        BoxWithConstraints(Modifier.weight(1f).align(Alignment.CenterHorizontally)
            .widthIn(max = if (centered) 408.dp else 540.dp).fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = if (centered) maxHeight else 0.dp)
                    .padding(horizontal = Layout.gutter, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp, if (centered) Alignment.CenterVertically else Alignment.Top),
                content = content,
            )
        }
    }
}

@Composable
internal fun ServerScreen(state: ClientState, onAction: (ClientAction) -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by rememberSaveable { mutableStateOf<String?>(null) }
    if (state.profiles.isEmpty() || adding) {
        ServerSetup(state, onAction, state.profiles.find { it.id == editId }) {
            adding = false
            editId = null
        }
        return
    }
    WorkspacePage("Servers", if (state.accountName == null) null else ({
        if (!state.isBusy) onAction(ClientAction.OpenChat)
    })) {
        state.notice?.let { SetupNotice(it) }
        state.profiles.forEach { profile ->
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).clickable(enabled = !state.isBusy) {
                            if (profile.endpoint.baseUrl.startsWith("http://") && !profile.endpoint.allowInsecure) {
                                editId = profile.id
                                adding = true
                            } else {
                                onAction(ClientAction.SelectServer(profile.id))
                            }
                        }.heightIn(min = Layout.touchTarget).padding(vertical = 8.dp),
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
        SettingsAction("Add server", Glyph.Plus, !state.isBusy) { adding = true }
        if (state.accountName != null) ServerInformationAction()
        if (state.isBusy) InkProgress()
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
internal fun SettingsScreen(state: ClientState, onAction: (ClientAction) -> Unit) {
    var defaultModelOpen by rememberSaveable { mutableStateOf(false) }
    WorkspacePage("Settings", { onAction(ClientAction.OpenChat) }) {
        SectionLabel("Appearance")
        AppearancePicker(state.appearance, state.reading.theme) {
            onAction(ClientAction.SetAppearance(it))
        }
        Column {
            SettingsLink("Color theme", state.reading.theme.theme.label, {
                Box(Modifier.size(18.dp).border(1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    .padding(3.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            }) { onAction(ClientAction.OpenThemes) }
            SettingsLink("Typography", state.reading.typography.applicationFont.label, {
                Text("Aa", style = MaterialTheme.typography.labelLarge)
            }) { onAction(ClientAction.OpenTypography) }
            VoiceSettings(state, onAction)
            if (state.accountName != null) MemorySettings()
        }
        Hairline(Modifier.padding(vertical = 8.dp))
        ReadingSettings(state.reading) { onAction(ClientAction.SetReading(it)) }
        Hairline(Modifier.padding(vertical = 8.dp))
        SectionLabel("Connection")
        state.activeProfile?.let { profile ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(profile.name, style = MaterialTheme.typography.titleSmall)
                Text(profile.endpoint.baseUrl, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
                profile.version?.let {
                    Text("Open WebUI $it", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.models.isNotEmpty()) {
                val defaultModel = state.models.find { it.id == profile.defaultModelId }
                PreferenceRow("Default model for new chats", defaultModel?.name ?: "Automatic") { defaultModelOpen = true }
            }
        }
        Column {
            SettingsAction("Manage servers", Glyph.Server) { onAction(ClientAction.OpenServers) }
            if (state.accountName != null) {
                ServerInformationAction()
                if (state.signInCapabilities.passwordEnabled) {
                    AccountPasswordAction(!state.isBusy) { onAction(ClientAction.SignOut) }
                }
                AccountMfaAction { onAction(ClientAction.SignOut) }
                AccountSessionsAction()
                AccountApiKeyAction()
                SettingsAction("Refresh server data", Glyph.Refresh, !state.isBusy) { onAction(ClientAction.Refresh) }
                SettingsAction("Sign out", Glyph.SignOut, !state.isBusy) { onAction(ClientAction.SignOut) }
            }
        }
        Text("Open WebUI Client · Independent Android client", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        SupportButton(inSettings = true)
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
internal fun SettingsLink(
    label: String,
    value: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
        .clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp)
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { icon() }
        if (LocalDensity.current.fontScale > 1.25f) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                Text(value, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        } else {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text(value, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        AppIcon(Glyph.Forward, color = colors.onSurfaceVariant, size = 16.dp)
    }
}

@Composable
internal fun SettingsAction(label: String, icon: Glyph, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = Layout.touchTarget).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
        AppIcon(icon, color = colors.onSurfaceVariant, size = 17.dp)
    }
}

@Composable
private fun ReadingSettings(reading: ReadingPreferences, onChange: (ReadingPreferences) -> Unit) {
    SectionLabel("Chat controls")
    Column(Modifier.fillMaxWidth()) {
        PreferenceToggle("Compact conversation spacing", reading.compactSpacing) {
            onChange(reading.copy(compactSpacing = it))
        }
        PreferenceToggle("Show recent chats and suggestions", reading.starterIdeas) {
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
        .padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        AppIcon(Glyph.Forward, color = MaterialTheme.colorScheme.onSurfaceVariant, size = 17.dp)
    }
}

@Composable
internal fun PreferenceToggle(label: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget)
        .toggleable(enabled, role = Role.Switch, onValueChange = onChange)
        .padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        InkSwitch(enabled)
    }
}

@Composable
internal fun ServerSelector(state: ClientState, onClose: () -> Unit, onAction: (ClientAction) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val matches = state.profiles.filter {
        it.name.contains(query.trim(), true) || it.endpoint.baseUrl.contains(query.trim(), true)
    }
    InkSheet(onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            SheetHeading("Switch server", onClose)
            if (state.profiles.size > 6) InkField(query, { query = it }, "Search servers", search = true)
            LazyColumn(Modifier.heightIn(max = 400.dp).selectableGroup()) {
                items(matches, key = { it.id }) { profile ->
                    MenuAction(profile.name, { onAction(ClientAction.SelectServer(profile.id)) }, Glyph.Server,
                        profile.endpoint.baseUrl, profile.id == state.activeProfile?.id, enabled = !state.isBusy)
                }
                if (matches.isEmpty()) item { Text("No matching servers.", Modifier.padding(12.dp)) }
                item { MenuAction("Manage servers", { onAction(ClientAction.OpenServers) }, Glyph.Settings) }
            }
        }
    }
}

@Composable
internal fun ModelMenu(state: ClientState, onAction: (ClientAction) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    fun dismiss() {
        open = false
        query = ""
    }
    Box {
        Row(Modifier.clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !state.isBusy, role = Role.Button, onClickLabel = "Choose model") { open = true }
            .heightIn(min = Layout.touchTarget).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(state.selectedModel?.name ?: "Choose model", Modifier.weight(1f, fill = false),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant)
            AppIcon(Glyph.Down, color = colors.onSurfaceVariant, size = 14.dp)
        }
        val useSheet = state.models.size > 8 || LocalDensity.current.fontScale > 1.3f ||
            with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() < 480.dp }
        val onSelect: (String) -> Unit = { id ->
            onAction(ClientAction.SelectModel(id))
            dismiss()
        }
        val model = state.selectedModel
        val setDefault: (() -> Unit)? = if (model != null && model.id != state.activeProfile?.defaultModelId) ({
            onAction(ClientAction.SetDefaultModel(model.id))
            dismiss()
        }) else null
        if (useSheet) {
            if (open) ModelPicker(state, ::dismiss, onSelect, onSetDefault = setDefault)
        } else InkMenu(open, ::dismiss, filtering = query.isNotEmpty()) {
            InkField(query, { query = it }, "Search a model", Modifier.width(294.dp), search = true)
            val matches = state.models.filter { it.matches(query.trim()) }
            if (matches.isEmpty()) Text("No matching models.", Modifier.padding(start = 38.dp, top = 12.dp, bottom = 12.dp))
            matches.forEach { entry ->
                key(entry.id) {
                    MenuAction(entry.name, { onSelect(entry.id) }, Glyph.Chat, entry.summary(), selected = entry.id == model?.id)
                }
            }
            if (query.isBlank() && setDefault != null) {
                MenuAction("Set as default", setDefault, Glyph.Pin)
            }
        }
    }
}

private fun ChatModel.matches(needle: String) = name.contains(needle, ignoreCase = true) ||
    id.contains(needle, ignoreCase = true) || description?.contains(needle, ignoreCase = true) == true

private fun ChatModel.summary(): String? {
    val capabilities = listOfNotNull("Image input".takeIf { vision == true },
        "File uploads".takeIf { fileUpload == true }).joinToString(" · ").takeIf(String::isNotBlank)
    return listOfNotNull(description, capabilities).joinToString("\n").takeIf(String::isNotBlank)
        ?: id.takeUnless { it == name }
}

@Composable
internal fun ModelPicker(
    state: ClientState,
    onClose: () -> Unit,
    onSelect: (String) -> Unit,
    forDefault: Boolean = false,
    onClearDefault: () -> Unit = {},
    onSetDefault: (() -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val selectedId = if (forDefault) state.activeProfile?.defaultModelId else state.selectedModel?.id
    val needle = query.trim()
    val matches = remember(state.models, needle) { state.models.filter { it.matches(needle) } }
    InkSheet(onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            SheetHeading(if (forDefault) "Default model" else "Choose a model", onClose)
            InkField(query, { query = it }, "Search models", Modifier.fillMaxWidth().padding(bottom = 12.dp),
                search = true)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp).selectableGroup()) {
                if (forDefault && query.isBlank()) item {
                    MenuAction("Automatic", onClearDefault, Glyph.Chat, "Use the available server models", selectedId == null)
                }
                if (matches.isEmpty()) item {
                    Text(if (state.models.isEmpty()) "This server has no available models." else "No matching models.",
                        Modifier.padding(start = 38.dp, top = 12.dp, bottom = 12.dp))
                }
                items(matches, key = { it.id }) { model ->
                    MenuAction(model.name, { onSelect(model.id) }, Glyph.Chat, model.summary(), model.id == selectedId)
                }
                if (query.isBlank() && onSetDefault != null) item {
                    MenuAction("Set as default", onSetDefault, Glyph.Pin)
                }
            }
        }
    }
}

@Composable
internal fun ChoiceRow(label: String, selected: Boolean, subtitle: String? = null, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
        .selectable(selected, role = Role.RadioButton, onClick = onSelect).heightIn(min = Layout.touchTarget)
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterEnd) {
            if (selected) AppIcon(Glyph.Check, size = 18.dp, color = inkAccent())
        }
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
