package com.maticcm.openwebuiclient.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.RegistrationNotice
import com.maticcm.openwebuiclient.core.RegistrationRequest
import com.maticcm.openwebuiclient.core.ServerProfile

private const val SupportUrl = "https://ko-fi.com/maticcukimikeln"

@Composable
internal fun SupportButton(inSettings: Boolean = false) {
    val handler = LocalUriHandler.current
    var unavailable by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val open: () -> Unit = {
            try {
                handler.openUri(SupportUrl)
            } catch (_: IllegalArgumentException) {
                unavailable = true
            }
        }
        if (inSettings) SettingsAction("Support development", Glyph.Heart, onClick = open)
        else Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button,
            onClickLabel = "Open Ko-fi in browser", onClick = open).heightIn(min = 48.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(Glyph.Heart, size = 16.dp, color = color)
            Text("Support on Ko-fi", style = MaterialTheme.typography.bodyMedium, color = color)
        }
        if (unavailable) SetupNotice("Open $SupportUrl in a browser to support this project.")
    }
}

@Composable
internal fun SetupNotice(message: String) {
    Text(message, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun SetupPage(content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .heightIn(min = maxHeight).padding(horizontal = 24.dp, vertical = 12.dp), content = content)
    }
}

@Composable
private fun Welcome(state: ClientState, onAction: (ClientAction) -> Unit, start: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    SetupPage {
        Spacer(Modifier.weight(1f).heightIn(min = 36.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            BrandMark(76.dp)
            Spacer(Modifier.height(24.dp))
            Text("Open WebUI Client", Modifier.semantics { heading() }, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Text("Chat with your models, share files and pick up conversations from your server.",
                Modifier.widthIn(max = 310.dp), style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.weight(1.15f))
        Spacer(Modifier.height(24.dp))
        Text("Appearance", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))
        val selector = Modifier.fillMaxWidth().selectableGroup()
            .background(colors.surfaceContainer, RoundedCornerShape(15.dp)).padding(4.dp)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 296.dp || LocalDensity.current.fontScale > 1.3f) {
                Column(selector) {
                    Appearance.entries.forEach { option ->
                        ChoiceRow(option.name.lowercase().replaceFirstChar(Char::uppercaseChar), state.appearance == option) {
                            onAction(ClientAction.SetAppearance(option))
                        }
                    }
                }
            } else Row(selector, verticalAlignment = Alignment.CenterVertically) {
                Appearance.entries.forEach { option ->
                    val selected = state.appearance == option
                    val fill by animateColorAsState(if (selected) colors.onSurface else colors.surfaceContainer,
                        tween(170), label = "Appearance")
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(fill)
                        .selectable(selected, role = Role.RadioButton) {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onAction(ClientAction.SetAppearance(option))
                            }
                        }.heightIn(min = 48.dp).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text(option.name.lowercase().replaceFirstChar(Char::uppercaseChar),
                            color = if (selected) colors.surface else colors.onSurfaceVariant,
                            style = if (selected) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        InkButton("Get started", {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            start()
        }, Modifier.fillMaxWidth().heightIn(min = 54.dp))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SupportButton() }
    }
}

@Composable
private fun SetupHeading(title: String, description: String, busy: Boolean, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 26.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Glyph.Back, "Back", back, modifier = Modifier.offset(x = (-12).dp), enabled = !busy)
        Spacer(Modifier.weight(1f))
        BrandMark(32.dp)
    }
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(8.dp))
    Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(26.dp))
}

@Composable
private fun SubmitSetup(title: String, waiting: String, state: ClientState, enabled: Boolean, submit: () -> Unit) {
    Spacer(Modifier.height(12.dp))
    state.notice?.let {
        SetupNotice(it)
        Spacer(Modifier.height(10.dp))
    }
    if (state.isBusy) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            InkProgress()
            Text(waiting, style = MaterialTheme.typography.bodyMedium)
        }
    } else InkButton(title, submit, Modifier.fillMaxWidth().heightIn(min = 54.dp), enabled = enabled)
}

@Composable
internal fun ServerSetup(state: ClientState, onAction: (ClientAction) -> Unit, edit: ServerProfile?, close: () -> Unit) {
    val first = state.profiles.isEmpty()
    var welcome by rememberSaveable { mutableStateOf(first) }
    var address by rememberSaveable { mutableStateOf(edit?.endpoint?.baseUrl.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(edit?.name.orEmpty()) }
    var named by rememberSaveable { mutableStateOf(edit != null) }
    var allowed by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val http = address.trimStart().startsWith("http://", true)
    val ready = address.isNotBlank() && (!http || allowed) && !state.isBusy
    fun dismissError() {
        if (state.notice != null) onAction(ClientAction.DismissNotice)
    }
    fun back() {
        if (state.isBusy) return
        focus.clearFocus()
        dismissError()
        if (first) welcome = true else close()
    }
    fun connect() {
        if (!ready) return
        focus.clearFocus()
        onAction(ClientAction.Connect(name, address, allowed))
    }
    BackHandler(!welcome, ::back)
    AnimatedContent(welcome, transitionSpec = {
        val direction = if (targetState) -1 else 1
        (fadeIn(tween(190, 65)) + slideInHorizontally(tween(260)) { direction * it / 12 }) togetherWith
            (fadeOut(tween(115)) + slideOutHorizontally(tween(165)) { -direction * it / 16 })
    }, label = "Server setup") { intro ->
        if (intro) Welcome(state, onAction) { welcome = false }
        else SetupPage {
            SetupHeading("Connect your server", "Enter the address you use to open Open WebUI in your browser.",
                state.isBusy, ::back)
            InkField(address, {
                if (it != address) {
                    allowed = false
                    dismissError()
                    address = it.take(2048)
                }
            }, "Server address", Modifier.fillMaxWidth(), placeholder = "https://chat.example.com",
                readOnly = state.isBusy, onSubmit = ::connect,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go))
            AnimatedVisibility(http) {
                Row(Modifier.fillMaxWidth().toggleable(allowed, enabled = !state.isBusy, role = Role.Switch,
                    onValueChange = { allowed = it }).padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Allow HTTP", style = MaterialTheme.typography.titleSmall)
                        Text("Your password and chats will travel without encryption. Only use a trusted network.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    InkSwitch(allowed)
                }
            }
            if (named) {
                Spacer(Modifier.height(12.dp))
                InkField(name, { name = it.take(80) }, "Name (optional)", Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), readOnly = state.isBusy, onSubmit = ::connect)
            } else InkButton("Add a name", { named = true }, leading = Glyph.Plus, enabled = !state.isBusy, filled = false)
            SubmitSetup("Connect", "Checking server…", state, ready, ::connect)
            Spacer(Modifier.height(10.dp))
            InkButton("Connection help", { help = !help }, leading = if (help) Glyph.Down else Glyph.Forward, filled = false)
            AnimatedVisibility(help) {
                Text("Include the port and any path after the hostname. For a home server, connect to its Wi-Fi or VPN and use its network address. Leave out chat links and sign-in pages.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun SignInScreen(state: ClientState, onAction: (ClientAction) -> Unit) {
    val profile = state.activeProfile ?: return
    val focus = LocalFocusManager.current
    var email by rememberSaveable(profile.id) { mutableStateOf("") }
    var password by remember(profile.id) { mutableStateOf("") }
    val capabilities = state.signInCapabilities
    val registration = capabilities.registration
    var signUp by remember(profile.id, registration.initialSetup) { mutableStateOf(registration.initialSetup) }
    val registering = signUp && registration.available
    val registrationStatus = state.registrationNotice
    var ldap by remember(profile.id, capabilities) { mutableStateOf(capabilities.ldapEnabled) }
    val ready = email.isNotBlank() && password.isNotEmpty() && !state.isBusy &&
        (if (ldap) capabilities.ldapEnabled else capabilities.passwordEnabled)
    fun submit() {
        if (!ready) return
        focus.clearFocus()
        onAction(if (ldap) ClientAction.SignInLdap(email, password) else ClientAction.SignIn(email, password))
        password = ""
    }
    SetupPage {
        val title = when {
            registrationStatus == RegistrationNotice.PendingApproval -> "Account awaiting approval"
            registrationStatus == RegistrationNotice.VerificationRequired -> "Finish account verification"
            registering && registration.initialSetup -> "Set up Open WebUI"
            registering -> "Create an account"
            else -> "Sign in to Open WebUI"
        }
        val description = when {
            registrationStatus == RegistrationNotice.PendingApproval ->
                "Sign in again after an administrator approves this account."
            registrationStatus == RegistrationNotice.VerificationRequired ->
                "Open this server in your browser and finish verification before signing in here."
            registering && registration.initialSetup -> "Create the first administrator account on this server."
            registering -> "Use your name and email address to register on this server."
            ldap -> "Use your LDAP account on this server."
            else -> "Use your account on this server."
        }
        SetupHeading(title, description, state.isBusy) {
            if (!state.isBusy) onAction(ClientAction.OpenServers)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppIcon(Glyph.Server, size = 17.dp)
            Text(profile.endpoint.baseUrl, style = MaterialTheme.typography.bodyMedium)
        }
        if (profile.endpoint.allowInsecure) Text("This connection uses unencrypted HTTP.",
            Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(22.dp))
        if (state.awaitingBrowser) {
            androidx.activity.compose.BackHandler { onAction(ClientAction.CancelBrowserSignIn) }
            Text("Sign in through your browser, then return here.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            InkButton("Cancel sign-in", { onAction(ClientAction.CancelBrowserSignIn) }, Modifier.fillMaxWidth())
            return@SetupPage
        }
        if (registrationStatus != null) {
            InkButton("Back to sign in", {
                signUp = false
                onAction(ClientAction.DismissRegistrationNotice)
            }, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = !state.isBusy)
            return@SetupPage
        }
        if (registering) {
            SignUpForm(state, profile.id, email, { email = it }, onAction) {
                signUp = false
                onAction(ClientAction.DismissNotice)
            }
            return@SetupPage
        }
        val hasForm = capabilities.passwordEnabled || capabilities.ldapEnabled
        if (!profile.endpoint.allowInsecure) TokenSignIn(state, onAction)
        if (!hasForm) state.notice?.let { SetupNotice(it) }
        if (capabilities.browserEnabled) InkButton("Continue in browser", {
            focus.clearFocus()
            password = ""
            onAction(ClientAction.BrowserSignIn)
        }, Modifier.fillMaxWidth().heightIn(min = 50.dp).then(
            if (hasForm) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            else Modifier
        ), leading = Glyph.Link, enabled = !state.isBusy, filled = !hasForm)
        if (!hasForm) return@SetupPage
        if (capabilities.browserEnabled) Spacer(Modifier.height(12.dp))
        InkField(email, { email = it.take(254) }, if (ldap) "Username" else "Email", Modifier.fillMaxWidth(), autofill = ContentType.Username,
            readOnly = state.isBusy, keyboardOptions = KeyboardOptions(keyboardType = if (ldap) KeyboardType.Text else KeyboardType.Email, imeAction = ImeAction.Next))
        Spacer(Modifier.height(16.dp))
        InkField(password, {
            password = it.take(4096)
            if (state.notice != null && it.isNotEmpty()) onAction(ClientAction.DismissNotice)
        }, "Password", Modifier.fillMaxWidth(),
            readOnly = state.isBusy, autofill = ContentType.Password, onSubmit = ::submit,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done))
        Spacer(Modifier.height(12.dp))
        SubmitSetup("Sign in", "Signing in…", state, ready, ::submit)
        if (registration.available) {
            Spacer(Modifier.height(8.dp))
            InkButton("Create an account", {
                focus.clearFocus()
                password = ""
                signUp = true
                onAction(ClientAction.DismissNotice)
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !state.isBusy, filled = false)
        }
        if (capabilities.ldapEnabled && capabilities.passwordEnabled) {
            Spacer(Modifier.height(8.dp))
            InkButton(if (ldap) "Use email instead" else "Use LDAP instead", {
                ldap = !ldap
                email = ""
                password = ""
                if (state.notice != null) onAction(ClientAction.DismissNotice)
            }, enabled = !state.isBusy, filled = false)
        }
    }
}

@Composable
private fun SignUpForm(
    state: ClientState, profileId: String, email: String, setEmail: (String) -> Unit,
    onAction: (ClientAction) -> Unit, back: () -> Unit,
) {
    val focus = LocalFocusManager.current
    val registration = state.signInCapabilities.registration
    var name by remember(profileId) { mutableStateOf("") }
    var password by remember(profileId) { mutableStateOf("") }
    var confirmation by remember(profileId) { mutableStateOf("") }
    val valid = name.isNotBlank() && email.isNotBlank() && password.isNotEmpty() &&
        (!registration.confirmPassword || password == confirmation)
    fun submit() {
        if (!valid || state.isBusy) return
        focus.clearFocus()
        onAction(ClientAction.Register(RegistrationRequest(name, email, password)))
        password = ""
        confirmation = ""
    }
    InkField(name, { name = it }, "Name", Modifier.fillMaxWidth(), readOnly = state.isBusy,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
    Spacer(Modifier.height(14.dp))
    InkField(email, { setEmail(it.take(254)) }, "Email", Modifier.fillMaxWidth(), readOnly = state.isBusy,
        autofill = ContentType.NewUsername, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
    Spacer(Modifier.height(14.dp))
    InkField(password, { password = it.take(4096) }, "Password", Modifier.fillMaxWidth(), readOnly = state.isBusy,
        autofill = ContentType.NewPassword, visualTransformation = PasswordVisualTransformation(),
        onSubmit = if (registration.confirmPassword) null else ::submit,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password,
            imeAction = if (registration.confirmPassword) ImeAction.Next else ImeAction.Done))
    if (registration.confirmPassword) {
        Spacer(Modifier.height(14.dp))
        InkField(confirmation, { confirmation = it.take(4096) }, "Confirm password", Modifier.fillMaxWidth(),
            readOnly = state.isBusy, visualTransformation = PasswordVisualTransformation(), onSubmit = ::submit,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done))
        if (confirmation.isNotEmpty() && password != confirmation) {
            Spacer(Modifier.height(8.dp))
            SetupNotice("The passwords need to match.")
        }
    }
    SubmitSetup(if (registration.initialSetup) "Create administrator account" else "Create account",
        "Creating account…", state, valid, ::submit)
    Spacer(Modifier.height(8.dp))
    InkButton("Back to sign in", back, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !state.isBusy, filled = false)
}
