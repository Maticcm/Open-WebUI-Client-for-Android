package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ServerCapability
import com.maticcm.openwebuiclient.core.ServerInformationRepository
import com.maticcm.openwebuiclient.core.ServerReleaseNotes
import kotlinx.coroutines.CancellationException

internal val LocalServerInformation = staticCompositionLocalOf<ServerInformationRepository?> { null }

@Composable
internal fun ServerInformationAction() {
    val repository = LocalServerInformation.current ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsAction("Server information", Glyph.Server) { open = true }
    if (open) ServerInformationSheet(repository) { open = false }
}

@Composable
private fun ServerInformationSheet(repository: ServerInformationRepository, onClose: () -> Unit) {
    var notes by remember { mutableStateOf(false) }
    var checkUpdates by remember { mutableStateOf(false) }
    InkSheet(onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Layout.gutter)) {
            SheetHeading(if (notes) "Server release notes" else "Server information", onClose)
            ServerRead(repository, "Loading server information…", "Couldn’t load server information.", repository::load) { info ->
                if (notes) {
                    SettingsAction("Back to server information", Glyph.Back) { notes = false }
                    ServerRead(repository, "Loading release notes…", "Server release notes are unavailable.",
                        repository::releaseNotes) { releases -> ReleaseNotes(releases) }
                } else Column(
                    Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState())
                        .padding(top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(info.name, style = MaterialTheme.typography.titleLarge)
                            Text("Open WebUI ${info.version}", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (info.capabilities.isNotEmpty()) {
                        SectionLabel("Server features")
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            info.capabilities.forEach { (feature, enabled) ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(feature.label(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    Text(if (enabled) "Enabled" else "Disabled", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    Hairline()
                    SettingsAction("Server release notes", Glyph.Forward) { notes = true }
                    if (info.updateCheckEnabled) {
                        SettingsAction(if (checkUpdates) "Hide update status" else "Check for server updates",
                            Glyph.Refresh) { checkUpdates = !checkUpdates }
                        if (checkUpdates) ServerRead(repository, "Checking for server updates…",
                            "Couldn’t check for server updates.", repository::checkForUpdates) { update ->
                            val latest = update.latest
                            Text(if (latest == null) "The server could not check for updates."
                                else "Installed ${update.current} · Latest reported $latest",
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ServerRead(
    repository: ServerInformationRepository,
    pending: String,
    failure: String,
    read: suspend () -> T,
    content: @Composable (T) -> Unit,
) {
    var attempt by remember(repository) { mutableIntStateOf(0) }
    val result by produceState<Result<T>?>(null, repository, attempt) {
        value = null
        value = try {
            Result.success(read())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ApiException) {
            Result.failure(error)
        }
    }
    val response = result
    when {
        response == null -> Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InkProgress()
            Text(pending, style = MaterialTheme.typography.bodyMedium)
        }
        response.isSuccess -> content(response.getOrThrow())
        else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(failure, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium)
            InkButton("Retry", { attempt++ }, filled = false)
        }
    }
}

@Composable
private fun ReleaseNotes(releases: List<ServerReleaseNotes>) {
    if (releases.isEmpty()) {
        Text("The server returned no release notes.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        releases.forEach { release ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionLabel("Open WebUI ${release.version}")
                    release.date?.let { date ->
                        Text(date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            release.sections.forEach { section ->
                item {
                    Text(section.name.replaceFirstChar { it.titlecase() }, style = MaterialTheme.typography.titleSmall)
                }
                items(section.entries) { entry ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        entry.title?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
                        Text(entry.content, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

private fun ServerCapability.label(): String = when (this) {
    ServerCapability.Folders -> "Folders"
    ServerCapability.Channels -> "Channels"
    ServerCapability.Notes -> "Notes"
    ServerCapability.Tools -> "Tools"
    ServerCapability.WebSearch -> "Web search"
    ServerCapability.Images -> "Image generation"
    ServerCapability.Video -> "Video generation"
    ServerCapability.Memory -> "Memory"
    ServerCapability.ApiKeys -> "API keys"
}
