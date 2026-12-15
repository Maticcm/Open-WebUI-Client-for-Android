@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.Destination
import kotlinx.coroutines.launch
import platform.UIKit.*

internal fun UIViewController.presentPhoneProfiles(chat: DarwinChat) {
    presentPhoneSheet {
        val state by chat.state.collectAsState()
        val profiles by chat.profiles.collectAsState()
        val host = LocalUIViewController.current
        val scope = rememberCoroutineScope()
        val idle = !state.isBusy
        fun close() { host.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled(), null) }

        SideEffect { host.modalInPresentation = !idle }
        PhoneSurface(state) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("Server accounts", 23, strong = true, modifier = Modifier.weight(1f))
                    Control(Symbol.Close, idle, ::close)
                }
                state.notice?.let {
                    Label(it, 15, modifier = Modifier.padding(vertical = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite })
                }
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (profiles.isEmpty()) item {
                        Label("Saved accounts appear here after you sign in over HTTPS.", 15,
                            secondary = true, modifier = Modifier.padding(12.dp))
                    }
                    items(profiles, key = { it.id }) { profile ->
                        val active = profile.id == state.activeProfile?.id
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                Modifier.weight(1f).clickable(enabled = idle && !active, role = Role.Button) {
                                    scope.launch { if (chat.switchProfile(profile.id)) close() }
                                }.heightIn(min = 60.dp).padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SystemGlyph("person.crop.circle", Ink.current, 21)
                                Column(Modifier.weight(1f)) {
                                    Label(profile.name, 16, strong = true, lines = 2)
                                    Label(profile.server, 14, secondary = true, lines = 2)
                                    if (!profile.hasSession) Label("Sign in again", 13, secondary = true)
                                }
                                if (active) Label("Current", 13, secondary = true)
                            }
                            if (!active) Control(Symbol.RemoveProfile, idle) {
                                host.confirmProfileRemoval(profile.name) { scope.launch { chat.removeProfile(profile.id) } }
                            }
                        }
                    }
                }
                Action("Add account", Modifier.fillMaxWidth().padding(bottom = 14.dp), enabled = idle, filled = true) {
                    scope.launch {
                        chat.addAccount()
                        if (chat.state.value.destination != Destination.CHAT) close()
                    }
                }
            }
        }
    }
}

private fun UIViewController.confirmProfileRemoval(name: String, remove: () -> Unit) {
    val alert = UIAlertController.alertControllerWithTitle(
        "Remove saved account?",
        "This removes the saved login and drafts for $name from this iPhone.",
        UIAlertControllerStyleAlert,
    )
    alert.addAction(UIAlertAction.actionWithTitle("Cancel", UIAlertActionStyleCancel, null))
    alert.addAction(UIAlertAction.actionWithTitle("Remove", UIAlertActionStyleDestructive) { remove() })
    presentViewController(alert, !UIAccessibilityIsReduceMotionEnabled(), null)
}
