package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.AccountSession
import com.maticcm.openwebuiclient.core.AccountSessions
import com.maticcm.openwebuiclient.core.SessionListing
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

internal val LocalAccountSessions = staticCompositionLocalOf<AccountSessions?> { null }

@Composable
internal fun AccountSessionsAction() {
    val repository = LocalAccountSessions.current ?: return
    key(repository) {
        var open by remember { mutableStateOf(false) }
        SettingsAction("App sessions", Glyph.Clock) { open = true }
        if (open) SessionsDialog(repository) { open = false }
    }
}

@Composable
private fun SessionsDialog(repository: AccountSessions, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var listing by remember { mutableStateOf<SessionListing?>(null) }
    var selected by remember { mutableStateOf<AccountSession?>(null) }
    var writing by remember { mutableStateOf(false) }
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    fun date(seconds: Long) = format.format(Date(seconds * 1000L))

    LaunchedEffect(repository) { listing = repository.list() }

    val target = selected
    val current = listing
    InkDialog(
        title = if (target == null) "App sessions" else "Revoke session?",
        onClose = { if (target == null) close() else selected = null },
        confirmLabel = if (target == null) "Done" else "Revoke",
        onConfirm = {
            if (target == null) close()
            else if (!writing) {
                writing = true
                selected = null
                scope.launch {
                    try {
                        listing = repository.revoke(target)
                    } finally {
                        writing = false
                    }
                }
            }
        },
        enabled = !writing, destructive = target != null, dismissible = !writing, showCancel = target != null,
    ) {
        val secondary = MaterialTheme.colorScheme.onSurfaceVariant
        val body = MaterialTheme.typography.bodyMedium
        when {
            target != null -> {
                Text(target.name, style = MaterialTheme.typography.titleMedium)
                Text("Started ${date(target.createdAt)} · ${target.id.takeLast(6)}", style = body, color = secondary)
                Text("This app will need to sign in again.", style = body)
            }
            writing || current == null -> Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InkProgress()
                Text(if (writing) "Revoking session…" else "Loading sessions…", style = body)
            }
            else -> {
                Text("Open WebUI lists renewable app sessions here. Browser sign-ins are separate.",
                    style = body, color = secondary)
                current.notice?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = body)
                }
                if (current.sessions.isEmpty() && current.notice == null) Text("No active app sessions.", style = body)
                current.sessions.forEach { session ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(session.name, style = MaterialTheme.typography.titleSmall)
                            Text("Started ${date(session.createdAt)} · ${session.id.takeLast(6)}",
                                style = MaterialTheme.typography.bodySmall, color = secondary)
                            Text("Expires ${date(session.expiresAt)}", style = MaterialTheme.typography.bodySmall,
                                color = secondary)
                        }
                        if (session.current) Text("This device", style = body)
                        else InkButton("Revoke", { selected = session }, filled = false)
                    }
                }
                SettingsAction("Refresh sessions", Glyph.Refresh) {
                    listing = null
                    scope.launch { listing = repository.list() }
                }
            }
        }
    }
}
