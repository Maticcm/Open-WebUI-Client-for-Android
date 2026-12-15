package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.maticcm.openwebuiclient.core.AccountApiKey
import com.maticcm.openwebuiclient.core.AccountApiKeyChanged
import com.maticcm.openwebuiclient.core.AccountApiKeys
import com.maticcm.openwebuiclient.core.ApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalAccountApiKeys = staticCompositionLocalOf<AccountApiKeys?> { null }

@Composable
internal fun AccountApiKeyAction() {
    val repository = LocalAccountApiKeys.current ?: return
    // Keep the dialog, confirmation and any revealed value scoped to the current session.
    var open by remember(repository) { mutableStateOf(false) }
    SettingsAction("API key", Glyph.Key) { open = true }
    if (open) AccountApiKeyDialog(repository) { open = false }
}

private enum class KeyChange { Generate, Revoke }

@Composable
private fun AccountApiKeyDialog(repository: AccountApiKeys, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    var key by remember(repository) { mutableStateOf<AccountApiKey?>(null) }
    var known by remember(repository) { mutableStateOf(false) }
    var busy by remember(repository) { mutableStateOf(true) }
    var notice by remember(repository) { mutableStateOf<String?>(null) }
    var change by remember(repository) { mutableStateOf<KeyChange?>(null) }
    var reveal by remember(repository) { mutableStateOf(false) }
    var lookup by remember(repository) { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) reveal = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(repository, lookup) {
        busy = true
        known = false
        key = null
        reveal = false
        notice = null
        try {
            key = repository.current()
            known = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ApiException) {
            notice = if (error.status == 403) "API key access is disabled for this account."
                else "Couldn’t load the API key status."
        } finally {
            busy = false
        }
    }

    fun applyChange(proposed: KeyChange) {
        if (busy || !known) return
        val expected = key?.hint
        if (proposed == KeyChange.Revoke && expected == null) return
        busy = true
        change = null
        reveal = false
        notice = null
        scope.launch {
            try {
                when (proposed) {
                    KeyChange.Generate -> {
                        key = repository.generate(expected)
                        notice = "Copy the new key before closing this window."
                    }
                    KeyChange.Revoke -> {
                        repository.revoke(checkNotNull(expected))
                        key = null
                        notice = "API key revoked."
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (different: AccountApiKeyChanged) {
                key = different.current
                notice = "The key changed. Review it before trying again."
            } catch (error: ApiException) {
                // A failed receipt can follow a successful write. Require a fresh read before another write.
                known = false
                key = null
                notice = if (error.status == 403) "API key access is disabled for this account."
                    else "Couldn’t confirm the change. Check the key status before trying again."
            } finally {
                busy = false
            }
        }
    }

    val active = key
    val confirm = change
    val writing = busy && known
    val title = when (confirm) {
        KeyChange.Generate -> if (active == null) "Create API key?" else "Replace API key?"
        KeyChange.Revoke -> "Revoke API key?"
        null -> "API key"
    }
    InkDialog(title, { if (confirm == null) onClose() else change = null },
        confirmLabel = if (confirm == null) "Done" else title.removeSuffix("?"),
        onConfirm = { if (confirm == null) onClose() else applyChange(confirm) },
        enabled = !writing, destructive = confirm != null && active != null, dismissible = !writing,
        showCancel = confirm != null, secure = true) {
        when {
            confirm == KeyChange.Generate -> Text(
                if (active == null) "Open WebUI keeps one API key per account."
                else "This revokes the existing key. Update any integrations using it.",
                style = MaterialTheme.typography.bodyMedium,
            )
            confirm == KeyChange.Revoke -> Text("Apps using this key will lose access immediately.",
                style = MaterialTheme.typography.bodyMedium)
            busy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InkProgress()
                Text(if (known) "Updating key…" else "Checking key status…",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
            }
            else -> {
                notice?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!known) {
                    SettingsAction("Check key status", Glyph.Refresh) {
                        busy = true
                        lookup++
                    }
                } else if (active == null) {
                    Text("No API key found.", style = MaterialTheme.typography.bodyMedium)
                    SettingsAction("Create API key", Glyph.Plus) { change = KeyChange.Generate }
                } else {
                    val secret = active.secret?.value
                    Text(if (reveal && secret != null) secret else active.hint,
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        softWrap = true)
                    if (secret != null) {
                        SettingsAction(if (reveal) "Hide key" else "Show key", Glyph.Key) { reveal = !reveal }
                        SettingsAction("Copy key", Glyph.Copy, clipboard != null) {
                            val clip = ClipData.newPlainText("Open WebUI API key", secret)
                            clip.description.extras = PersistableBundle().apply {
                                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                            }
                            notice = try {
                                clipboard?.setPrimaryClip(clip)
                                "API key copied."
                            } catch (_: SecurityException) {
                                "Clipboard access is unavailable."
                            }
                        }
                    } else {
                        Text("This server returns only a key hint. Replace the key to get a new value.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SettingsAction("Replace API key", Glyph.Refresh) { change = KeyChange.Generate }
                    SettingsAction("Revoke API key", Glyph.Trash) { change = KeyChange.Revoke }
                }
            }
        }
    }
}
