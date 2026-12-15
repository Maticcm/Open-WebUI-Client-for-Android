package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.launch

internal val LocalAccountMfa = staticCompositionLocalOf<MfaRepository?> { null }

@Composable
internal fun AccountMfaAction(onSignOut: () -> Unit) {
    val repository = LocalAccountMfa.current ?: return
    key(repository) {
        var open by remember { mutableStateOf(false) }
        SettingsAction("Two-step verification", Glyph.Key) { open = true }
        if (open) MfaPanel(repository, null, onCancel = { open = false }) {
            open = false
            onSignOut()
        }
    }
}

@Composable
internal fun MfaLoginDialog(
    challenge: MfaChallenge,
    repository: MfaRepository,
    onComplete: (Account) -> Unit,
    onCancel: () -> Unit,
) {
    key(repository, challenge) {
        MfaPanel(repository, challenge, onCancel) { account ->
            if (account == null) onCancel() else onComplete(account)
        }
    }
}

private enum class MfaPanelStep(val title: String, val action: String) {
    Status("Two-step verification", "Done"),
    Verify("Verify your sign-in", "Verify"),
    Recover("Recover your account", "Continue"),
    Enroll("Set up an authenticator", "Confirm"),
    Replace("Replace authenticator", "Continue"),
    Regenerate("New recovery codes", "Generate"),
    Codes("Save recovery codes", "I’ve saved my codes"),
}

private fun MfaStep.panel() = when (this) {
    MfaStep.Enroll -> MfaPanelStep.Enroll
    MfaStep.Recover -> MfaPanelStep.Recover
    MfaStep.Verify -> MfaPanelStep.Verify
}

@Composable
private fun MfaPanel(
    repository: MfaRepository,
    login: MfaChallenge?,
    onCancel: () -> Unit,
    onComplete: (Account?) -> Unit,
) {
    // All credentials and one-time codes stay in memory, never in the saved state bundle.
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var challenge by remember { mutableStateOf(login) }
    var step by remember { mutableStateOf(login?.step?.panel() ?: MfaPanelStep.Status) }
    var status by remember { mutableStateOf<MfaStatus?>(null) }
    var setup by remember { mutableStateOf<MfaSetup?>(null) }
    var codes by remember { mutableStateOf(emptyList<String>()) }
    var account by remember { mutableStateOf<Account?>(null) }
    var writing by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var recovery by remember(step) { mutableStateOf(false) }
    var input by remember(step, recovery) { mutableStateOf("") }

    LaunchedEffect(step, revision) {
        if (step != MfaPanelStep.Status && step != MfaPanelStep.Enroll) return@LaunchedEffect
        reading = true
        error = null
        try {
            if (step == MfaPanelStep.Status) status = repository.status()
            else setup = repository.start(checkNotNull(challenge))
        } catch (exception: ApiException) {
            error = exception.message
        } finally {
            reading = false
        }
    }

    val busy = reading || writing
    val needsKey = step == MfaPanelStep.Enroll && setup == null
    val canRecover = step == MfaPanelStep.Verify || step == MfaPanelStep.Replace || step == MfaPanelStep.Regenerate
    val reset = step == MfaPanelStep.Recover
    val ready = !busy && !needsKey && when {
        step == MfaPanelStep.Status || step == MfaPanelStep.Codes -> true
        reset -> input.length in 20..160
        recovery -> input.isNotBlank()
        else -> input.length == 6
    }

    fun submit() {
        if (!ready || writing) return
        if (step == MfaPanelStep.Status) return onCancel()
        if (step == MfaPanelStep.Codes) return onComplete(account)
        focus.clearFocus()
        val code = input
        input = ""
        error = null
        writing = true
        scope.launch {
            try {
                when (step) {
                    MfaPanelStep.Verify -> onComplete(repository.verify(checkNotNull(challenge), code, recovery))
                    MfaPanelStep.Recover -> {
                        challenge = repository.recover(checkNotNull(challenge), code)
                        step = MfaPanelStep.Enroll
                    }
                    MfaPanelStep.Replace -> {
                        challenge = repository.replace(code, recovery)
                        step = MfaPanelStep.Enroll
                    }
                    MfaPanelStep.Regenerate -> {
                        codes = repository.regenerate(code, recovery)
                        step = MfaPanelStep.Codes
                    }
                    MfaPanelStep.Enroll -> {
                        val result = repository.confirm(checkNotNull(challenge), code)
                        account = result.account
                        codes = result.recoveryCodes
                        challenge = null
                        setup = null
                        step = MfaPanelStep.Codes
                    }
                    else -> Unit
                }
            } catch (exception: ApiException) {
                error = exception.message
            } finally {
                writing = false
            }
        }
    }

    val saving = step == MfaPanelStep.Codes
    InkDialog(step.title, onCancel, if (writing) "Working…" else step.action, ::submit,
        enabled = ready, dismissible = !writing && !saving, secure = true,
        showCancel = !saving && step != MfaPanelStep.Status) {
        val body = MaterialTheme.typography.bodyMedium
        when {
            reading || writing -> InkProgress()
            step == MfaPanelStep.Status -> status?.let { state ->
                if (state.enabled) {
                    Text("Authenticator enabled · ${state.recoveryCodesRemaining} recovery codes left", style = body)
                    SettingsAction("Replace authenticator", Glyph.Refresh) { step = MfaPanelStep.Replace }
                    SettingsAction("Generate new recovery codes", Glyph.Key) { step = MfaPanelStep.Regenerate }
                } else {
                    Text(if (state.required) "Sign in again to finish setting up your authenticator."
                        else "Two-step verification is off. Your server controls enrollment at sign-in.", style = body)
                }
            }
            saving -> {
                Text("Each code works once. Save these in a password manager before leaving this screen.", style = body)
                if (login == null) Text("This change signs you out on all devices.", style = body)
                MfaSecret(codes.joinToString("\n"), "Copy recovery codes")
            }
            !needsKey -> {
                when (step) {
                    MfaPanelStep.Enroll -> {
                        Text("In your authenticator, add a time-based account with this setup key.", style = body)
                        MfaSecret(checkNotNull(setup).manualKey, "Copy setup key")
                        if (login == null) Text("Confirming replaces your old authenticator and signs you out.", style = body)
                    }
                    MfaPanelStep.Recover -> Text("Enter the reset token from your server administrator.", style = body)
                    MfaPanelStep.Replace -> Text("Verify your current authenticator before adding a new one.", style = body)
                    MfaPanelStep.Regenerate -> Text("This invalidates old recovery codes and signs you out on all devices.", style = body)
                    MfaPanelStep.Verify -> Text(if (recovery) "Enter one unused recovery code."
                        else "Enter the six-digit code from your authenticator.", style = body)
                    else -> Unit
                }
                InkField(input, { value ->
                    input = when {
                        reset -> value.trim().take(160)
                        recovery -> value.trim().take(128)
                        else -> value.filter { it in '0'..'9' }.take(6)
                    }
                    error = null
                }, when {
                    reset -> "Reset token"
                    recovery -> "Recovery code"
                    else -> "Authenticator code"
                }, Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(
                    keyboardType = if (reset || recovery) KeyboardType.Password else KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done,
                ), visualTransformation = PasswordVisualTransformation(), onSubmit = ::submit)
                if (canRecover) SettingsAction(if (recovery) "Use authenticator" else "Use a recovery code", Glyph.Key) {
                    error = null
                    recovery = !recovery
                }
            }
        }
        error?.let {
            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = body, color = MaterialTheme.colorScheme.error)
            if ((needsKey && challenge?.expired != true) || step == MfaPanelStep.Status) SettingsAction("Try again", Glyph.Refresh) { revision++ }
        }
    }
}

@Composable
private fun MfaSecret(value: String, copyLabel: String) {
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    var notice by remember(value) { mutableStateOf<String?>(null) }
    Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
    SettingsAction(copyLabel, Glyph.Copy, enabled = clipboard != null) {
        val clip = ClipData.newPlainText("Open WebUI verification", value)
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        notice = try {
            clipboard?.setPrimaryClip(clip)
            "Copied. Clear your clipboard after saving."
        } catch (_: SecurityException) {
            "Clipboard access is unavailable."
        }
    }
    notice?.let {
        Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall)
    }
}
