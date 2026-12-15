package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.maticcm.openwebuiclient.core.AccountPassword
import com.maticcm.openwebuiclient.core.ApiException
import kotlinx.coroutines.launch

internal val LocalAccountPassword = staticCompositionLocalOf<AccountPassword?> { null }

@Composable
internal fun AccountPasswordAction(enabled: Boolean, onChanged: () -> Unit) {
    val account = LocalAccountPassword.current ?: return
    var open by remember(account) { mutableStateOf(false) }
    SettingsAction("Change password", Glyph.Key, enabled) { open = true }
    if (!open) return
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var current by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var writing by remember { mutableStateOf(false) }
    val warning = AccountPassword.warning(current, replacement, confirmation) ?: error
    val ready = enabled && !writing && current.isNotEmpty() && replacement.isNotEmpty() &&
        confirmation.isNotEmpty() && warning == null

    fun submit() {
        if (!ready || writing) return
        focus.clearFocus()
        writing = true
        scope.launch {
            try {
                account.change(current, replacement, confirmation)
                open = false
                onChanged()
            } catch (failure: ApiException) {
                error = failure.message
            } finally {
                current = ""
                confirmation = ""
                replacement = ""
                writing = false
            }
        }
    }

    InkDialog("Change password", { open = false }, if (writing) "Saving…" else "Save", ::submit,
        enabled = ready, dismissible = !writing, secure = true) {
        Text("Use your Open WebUI password. You’ll need to sign in again after saving.",
            style = MaterialTheme.typography.bodyMedium)
        val keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next)
        InkField(current, { current = it; error = null }, "Current password", Modifier.fillMaxWidth(),
            keyboardOptions = keyboard, visualTransformation = PasswordVisualTransformation(),
            readOnly = writing, autofill = ContentType.Password)
        InkField(replacement, { replacement = it; error = null }, "New password", Modifier.fillMaxWidth(),
            keyboardOptions = keyboard, visualTransformation = PasswordVisualTransformation(),
            readOnly = writing, autofill = ContentType.NewPassword)
        InkField(confirmation, { confirmation = it; error = null }, "Confirm new password", Modifier.fillMaxWidth(),
            keyboardOptions = keyboard.copy(imeAction = ImeAction.Done), visualTransformation = PasswordVisualTransformation(),
            readOnly = writing, autofill = ContentType.NewPassword, onSubmit = ::submit)
        warning?.let {
            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}
