@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIViewController

internal fun UIViewController.presentPhoneServerInformation(chat: DarwinChat) {
    val repository = chat.serverInformation() ?: return
    presentPhoneSheet {
        val state by chat.state.collectAsState()
        val host = LocalUIViewController.current
        LaunchedEffect(state.destination) {
            if (state.destination != Destination.CHAT)
                host.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled(), null)
        }
        PhoneSurface(state) { PhoneServerInformation(repository) }
    }
}

@Composable
private fun PhoneServerInformation(repository: ServerInformationRepository) {
    val host = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<ServerInformation?>(null) }
    var notes by remember { mutableStateOf<List<ServerReleaseNotes>?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    var attempt by remember { mutableIntStateOf(0) }

    suspend fun load(defaultError: String, request: suspend () -> Unit) {
        busy = true
        feedback = null
        try {
            request()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            feedback = (failure as? ApiException)?.message ?: defaultError
        } finally {
            busy = false
        }
    }

    LaunchedEffect(attempt) { load("Couldn’t load server information.") { info = repository.load() } }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Server information", 23, strong = true, modifier = Modifier.weight(1f))
            Control(Symbol.Close) { host.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled(), null) }
        }
        LazyColumn(contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (busy) item { Label("Checking server…", 15, secondary = true) }
            feedback?.let { message -> item {
                Label(message, 15, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            } }
            val snapshot = info
            if (snapshot == null) {
                if (!busy) item { Action("Retry") { attempt++ } }
            } else {
                item {
                    Label(snapshot.name, 22, strong = true)
                    Label("Open WebUI ${snapshot.version}", 15, secondary = true)
                }
                items(snapshot.capabilities.entries.toList(), key = { it.key }) { (capability, enabled) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Label(capability.displayName(), 16, modifier = Modifier.weight(1f))
                        Label(if (enabled) "Enabled" else "Disabled", 14, secondary = true)
                    }
                }
                if (snapshot.updateCheckEnabled) item {
                    Action("Check server updates", enabled = !busy) {
                        scope.launch {
                            load("Couldn’t check for updates.") {
                                val result = repository.checkForUpdates()
                                feedback = result.latest?.let { "Installed ${result.current} · Latest $it" }
                                    ?: "The server did not report a newer version."
                            }
                        }
                    }
                }
                if (notes == null) item {
                    Action("Load release notes", enabled = !busy) {
                        scope.launch { load("Release notes are unavailable.") { notes = repository.releaseNotes() } }
                    }
                }
                notes?.let { releases ->
                    if (releases.isEmpty()) item { Label("This server returned no release notes.", 15, secondary = true) }
                    items(releases, key = { it.version }) { release ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Label(release.version, 19, strong = true)
                            release.date?.let { Label(it, 14, secondary = true) }
                            for (section in release.sections) {
                                Label(section.name, 16, strong = true)
                                for (entry in section.entries) {
                                    entry.title?.let { Label(it, 15, strong = true) }
                                    Label(entry.content, 15)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun ServerCapability.displayName() = when (this) {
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
