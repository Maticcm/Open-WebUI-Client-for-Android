@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.AccountSession
import com.maticcm.openwebuiclient.core.AccountSessions
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.core.SessionListing
import kotlinx.coroutines.launch
import platform.Foundation.*
import platform.UIKit.*

internal fun UIViewController.presentPhoneSessions(chat: DarwinChat) {
    val opened = chat.state.value
    val profile = opened.activeProfile ?: return
    val sessions = chat.accountSessions() ?: return
    fun ownsPanel(state: ClientState) = state.destination == Destination.CHAT &&
        state.activeProfile?.id == profile.id && state.accountName == opened.accountName &&
        state.sessionGeneration == opened.sessionGeneration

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
                SessionsPanel(sessions, profile.name, { ownsPanel(chat.state.value) }, ::close)
            }
        } else LaunchedEffect(host) { close() }
    }
}

@Composable
private fun SessionsPanel(repository: AccountSessions, server: String, isCurrent: () -> Boolean, close: () -> Unit) {
    val host = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    var listing by remember { mutableStateOf<SessionListing?>(null) }
    var writing by remember { mutableStateOf(false) }
    val format = remember {
        NSDateFormatter().apply {
            dateStyle = NSDateFormatterMediumStyle
            timeStyle = NSDateFormatterShortStyle
        }
    }
    fun date(seconds: Long) = format.stringFromDate(NSDate.dateWithTimeIntervalSince1970(seconds.toDouble()))
    fun started(session: AccountSession) = "Started ${date(session.createdAt)} · ${session.id.takeLast(6)}"

    LaunchedEffect(repository) { listing = repository.list() }

    fun confirm(session: AccountSession) {
        if (writing || !isCurrent()) return
        val alert = UIAlertController.alertControllerWithTitle(
            "Revoke session?", "${session.name}\n${started(session)}\n\nThis app will need to sign in again.",
            UIAlertControllerStyleAlert,
        )
        alert.addAction(UIAlertAction.actionWithTitle("Cancel", UIAlertActionStyleCancel, null))
        alert.addAction(UIAlertAction.actionWithTitle("Revoke", UIAlertActionStyleDestructive) {
            if (writing || !isCurrent()) return@actionWithTitle
            writing = true
            scope.launch {
                try {
                    listing = repository.revoke(session)
                } finally {
                    writing = false
                }
            }
        })
        host.presentViewController(alert, !UIAccessibilityIsReduceMotionEnabled(), null)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("App sessions", 23, strong = true, modifier = Modifier.weight(1f).semantics { heading() })
            Control(Symbol.Close, !writing, close)
        }
        Label(server, 15, secondary = true, lines = 2,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
        val current = listing
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Label("Open WebUI lists renewable app sessions here. Browser sign-ins are separate.", 15, secondary = true)
            }
            if (current == null || writing) {
                item {
                    Label(if (writing) "Revoking session…" else "Loading sessions…", 16,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            } else {
                current.notice?.let {
                    item { Label(it, 16, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                }
                if (current.sessions.isEmpty() && current.notice == null) item { Label("No active app sessions.", 16) }
                items(current.sessions, key = { it.id }) { session ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Label(session.name, 17, strong = true)
                            Label(started(session), 14, secondary = true)
                            Label("Expires ${date(session.expiresAt)}", 14, secondary = true)
                        }
                        if (session.current) Label("This device", 15, secondary = true)
                        else Action("Revoke") { confirm(session) }
                    }
                }
                item {
                    Action("Refresh sessions", Modifier.fillMaxWidth()) {
                        listing = null
                        scope.launch { listing = repository.list() }
                    }
                }
            }
        }
    }
}
