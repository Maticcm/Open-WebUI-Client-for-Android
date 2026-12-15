package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState

@Composable
internal fun TokenSignIn(state: ClientState, onAction: (ClientAction) -> Unit) {
    val profile = state.activeProfile ?: return
    val focus = LocalFocusManager.current
    var expanded by remember(profile.id) { mutableStateOf(false) }
    var token by remember(profile.id) { mutableStateOf("") }
    val ready = token.isNotBlank() && !state.isBusy

    fun submit() {
        if (!ready) return
        val credential = token
        token = ""
        focus.clearFocus()
        onAction(ClientAction.SignInWithToken(credential))
    }

    InkButton(if (expanded) "Hide token sign-in" else "Use an access token or API key", {
        expanded = !expanded
        token = ""
        if (!expanded) focus.clearFocus()
    }, Modifier.fillMaxWidth(), enabled = !state.isBusy, filled = false)
    if (expanded) {
        Spacer(Modifier.height(8.dp))
        InkField(token, { token = it.take(16_384) }, "Access token or API key",
            Modifier.fillMaxWidth(), readOnly = state.isBusy, onSubmit = ::submit,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done))
        Spacer(Modifier.height(8.dp))
        InkButton("Sign in with token", ::submit, Modifier.fillMaxWidth(), enabled = ready)
    }
}
