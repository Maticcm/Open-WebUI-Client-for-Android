@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.AccountPassword
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Destination
import kotlinx.coroutines.launch
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.*

internal fun UIViewController.presentPhonePassword(chat: DarwinChat) {
    val opened = chat.state.value
    val profile = opened.activeProfile ?: return
    val password = chat.accountPassword() ?: return
    fun ownsPanel(state: ClientState) = state.destination == Destination.CHAT &&
        state.activeProfile?.id == profile.id && state.sessionGeneration == opened.sessionGeneration &&
        state.accountName == opened.accountName
    val presenter = this
    presentPhoneSheet {
        val state by chat.state.collectAsState()
        val host = LocalUIViewController.current
        fun close() {
            if (presenter.presentedViewController == host) {
                presenter.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled(), null)
            }
        }
        if (ownsPanel(state)) {
            PhoneSurface(state) {
                PasswordPanel(password, profile.name, !state.isBusy, ::close) {
                    if (ownsPanel(chat.state.value)) chat.passwordChanged()
                }
            }
        } else LaunchedEffect(host) { close() }
    }
}

@Composable
private fun PasswordPanel(
    account: AccountPassword,
    server: String,
    enabled: Boolean,
    close: () -> Unit,
    changed: suspend () -> Unit,
) {
    val host = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var current by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var writing by remember { mutableStateOf(false) }
    SideEffect { host.modalInPresentation = writing }
    val warning = AccountPassword.warning(current, replacement, confirmation) ?: error
    val full = Modifier.fillMaxWidth()
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp).padding(top = 12.dp)) {
        Row(full, verticalAlignment = Alignment.CenterVertically) {
            Label("Change password", 23, strong = true, modifier = Modifier.weight(1f).semantics { heading() })
            Control(Symbol.Close, !writing, close)
        }
        Label(server, 15, secondary = true, lines = 2, modifier = Modifier.padding(start = 4.dp))
        Column(full.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(full.background(Ink.current.copy(alpha = .055f), RoundedCornerShape(16.dp))) {
                Entry(current, "Current password", KeyboardType.Password, !writing, full) {
                    current = it
                    error = null
                }
                Entry(replacement, "New password", KeyboardType.Password, !writing, full) {
                    replacement = it
                    error = null
                }
                Entry(confirmation, "Confirm new password", KeyboardType.Password, !writing, full) {
                    confirmation = it
                    error = null
                }
            }
            Label(warning ?: "Use your Open WebUI password. You’ll need to sign in again after saving.",
                15, secondary = warning == null, modifier = Modifier.padding(horizontal = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite })
            Action(if (writing) "Saving…" else "Save password", full, filled = true,
                enabled = enabled && !writing && current.isNotEmpty() && replacement.isNotEmpty() &&
                    confirmation.isNotEmpty() && warning == null) {
                if (writing) return@Action
                focus.clearFocus()
                writing = true
                scope.launch {
                    try {
                        account.change(current, replacement, confirmation)
                        changed()
                    } catch (failure: ApiException) {
                        error = failure.message
                    } finally {
                        current = ""
                        replacement = ""
                        confirmation = ""
                        writing = false
                    }
                }
            }
        }
    }
}
