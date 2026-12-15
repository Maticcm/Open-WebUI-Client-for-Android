@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import platform.Foundation.NSDate
import platform.Foundation.dateByAddingTimeInterval
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.*
import platform.UniformTypeIdentifiers.UTTypePlainText

@Composable
internal fun PhoneMfaSignIn(
    repository: MfaRepository,
    challenge: MfaChallenge,
    onAuthenticated: suspend (Account) -> Unit,
    onCancel: () -> Unit,
) {
    key(challenge) {
        PhoneMfaFlow(repository, challenge, onCancel) { account -> onAuthenticated(checkNotNull(account)) }
    }
}

internal fun UIViewController.presentPhoneMfa(chat: DarwinChat) {
    val opened = chat.state.value
    val repository = chat.accountMfa() ?: return
    val profile = opened.activeProfile ?: return
    presentPhoneSheet {
        DisposableEffect(chat) {
            chat.holdIdentityRefresh(true)
            onDispose { chat.holdIdentityRefresh(false) }
        }
        val host = LocalUIViewController.current
        val state by chat.state.collectAsState()
        fun close() = host.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled(), null)
        if (state.destination != Destination.CHAT || state.activeProfile?.id != profile.id ||
            state.sessionGeneration != opened.sessionGeneration || state.accountName != opened.accountName
        ) {
            LaunchedEffect(host) { close() }
        } else PhoneSurface(state) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Label(profile.name, 15, secondary = true, lines = 2)
                PhoneMfaFlow(repository, null, ::close) { chat.mfaChanged() }
            }
        }
    }
}

private enum class MfaAction { Replace, Regenerate }

@Composable
private fun PhoneMfaFlow(
    repository: MfaRepository,
    initial: MfaChallenge?,
    close: () -> Unit,
    finish: suspend (Account?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val host = LocalUIViewController.current
    val full = Modifier.fillMaxWidth()
    val panel = full.background(Ink.current.copy(alpha = .06f), RoundedCornerShape(14.dp))
    val settings = initial == null

    // Credentials and single-use recovery codes live only in this presentation.
    var status by remember { mutableStateOf<MfaStatus?>(null) }
    var challenge by remember { mutableStateOf(initial) }
    var action by remember { mutableStateOf<MfaAction?>(null) }
    var manualKey by remember { mutableStateOf<String?>(null) }
    var codes by remember { mutableStateOf<List<String>?>(null) }
    var verified by remember { mutableStateOf<Account?>(null) }
    var recovery by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var lookup by remember { mutableIntStateOf(0) }
    val step = challenge?.step
    val setup = step == MfaStep.Enroll
    val reset = step == MfaStep.Recover
    val overview = settings && challenge == null && action == null
    val issued = codes
    val blockDismiss = busy || issued != null
    if (settings) SideEffect { host.modalInPresentation = blockDismiss }

    suspend fun perform(change: Boolean = false, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        notice = null
        try {
            work()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val failure = error as? ApiException
            notice = if (change && failure?.status == null && challenge?.expired != true)
                "Couldn’t confirm the change. Check your account before trying again."
            else failure?.message ?: "Couldn’t reach the server. Check your connection and try again."
        } finally {
            busy = false
        }
    }

    LaunchedEffect(challenge, lookup) {
        val current = challenge
        if (current == null) perform { status = repository.status() }
        else if (current.step == MfaStep.Enroll) perform { manualKey = repository.start(current).manualKey }
    }

    val title = when {
        issued != null -> "Save recovery codes"
        overview -> "Two-step verification"
        setup -> "Set up an authenticator"
        reset -> "Reset verification"
        action == MfaAction.Replace -> "Replace authenticator"
        action == MfaAction.Regenerate -> "New recovery codes"
        else -> "Verify your sign-in"
    }
    Row(full, verticalAlignment = Alignment.CenterVertically) {
        Label(title, 23, strong = true, modifier = Modifier.weight(1f).semantics { heading() })
        if (settings && issued == null) Control(Symbol.Close, !busy, close)
    }
    if (issued != null) {
        Label("Keep these single-use codes in a safe place. They won’t appear again." +
            if (settings) " Your previous codes no longer work. Sign in again after saving." else "", 16)
        MfaSecret(issued.joinToString("\n"), "recovery codes")
        Action("I’ve saved my codes", full,
            enabled = !busy, filled = true) { scope.launch { perform { finish(verified) } } }
    } else if (overview) {
        val current = status
        if (current != null) {
            Label(if (current.enabled) "Authenticator enabled" else "No authenticator configured", 18, strong = true)
            Label(if (current.required) "Your server requires two-step verification for this sign-in method."
                else "Your server doesn’t require verification for this sign-in method.", 15, secondary = true)
            if (current.enabled) {
                Label("Recovery codes remaining · ${current.recoveryCodesRemaining}", 16,
                    modifier = panel.padding(16.dp))
                Action("Replace authenticator", full, enabled = !busy) { action = MfaAction.Replace }
                Action("Generate new recovery codes", full, enabled = !busy) { action = MfaAction.Regenerate }
            }
        }
    } else if (!setup || manualKey != null) {
        Label(when {
            setup -> "Add this setup key to your authenticator as a time-based account. Enter the six-digit code it generates."
            reset -> "Enter the reset token provided by your administrator to set up a new authenticator."
            action == MfaAction.Replace -> "Verify your current account first. Confirming the new authenticator will replace your recovery codes and sign you out."
            action == MfaAction.Regenerate -> "Generating new codes invalidates all previous codes and signs you out on all devices."
            recovery -> "Enter one unused recovery code. Each code works only once."
            else -> "Enter the six-digit code from your authenticator."
        }, 16, secondary = true)
        manualKey?.let { MfaSecret(it, "setup key") }
        val text = if (recovery) code.replace(" ", "") else code.trim()
        val valid = when {
            reset -> text.length in 20..160
            recovery -> text.length in 1..128
            else -> text.length == 6 && text.all { it in '0'..'9' }
        }
        Entry(code, when {
            reset -> "Reset token"
            recovery -> "Recovery code"
            else -> "Six-digit code"
        }, if (recovery || reset) KeyboardType.Password else KeyboardType.Number, !busy, panel) {
            if (it.length <= 160) code = it
        }
        Action(when {
            busy -> "Verifying…"
            setup -> "Confirm authenticator"
            reset -> "Continue"
            action == MfaAction.Regenerate -> "Replace all recovery codes"
            else -> "Verify"
        }, full, enabled = !busy && valid, filled = true) {
            focus.clearFocus()
            val current = challenge
            code = ""
            scope.launch {
                perform(change = setup || reset || action != null) {
                    when {
                        current == null && action == MfaAction.Regenerate -> codes = repository.regenerate(text, recovery)
                        current == null -> {
                            challenge = repository.replace(text, recovery)
                            recovery = false
                        }
                        current.step == MfaStep.Recover -> challenge = repository.recover(current, text)
                        current.step == MfaStep.Enroll -> {
                            val result = repository.confirm(current, text)
                            manualKey = null
                            verified = result.account
                            codes = result.recoveryCodes
                        }
                        else -> finish(repository.verify(current, text, recovery))
                    }
                }
            }
        }
        if (!setup && !reset) Action(if (recovery) "Use authenticator" else "Use a recovery code", full, enabled = !busy) {
            focus.clearFocus()
            code = ""
            recovery = !recovery
            notice = null
        }
    }
    notice?.let { Label(it, 15, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    if (issued == null && ((overview && status == null) || (setup && manualKey == null))) {
        if (busy || notice == null) Label("Loading…", 16, secondary = true)
        else Action("Try again", full) { lookup++ }
    }
    if (!settings && issued == null) Action("Back to sign-in", full, enabled = !busy, onClick = close)
}

@Composable
private fun MfaSecret(value: String, description: String) {
    var revealed by remember(value) { mutableStateOf(false) }
    var copied by remember(value) { mutableStateOf(false) }
    DisposableEffect(value) {
        val center = NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(UIApplicationWillResignActiveNotification, null,
            NSOperationQueue.mainQueue) { revealed = false }
        onDispose { center.removeObserver(observer) }
    }
    Column(Modifier.fillMaxWidth().background(Ink.current.copy(alpha = .06f), RoundedCornerShape(14.dp))) {
        if (revealed) {
            value.lines().forEach { line ->
                BasicText(line.chunked(4).joinToString(" "), Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    style = TextStyle(color = Ink.current, fontSize = 15.sp, fontFamily = FontFamily.Monospace))
            }
        }
        Action(if (revealed) "Hide $description" else "Show $description", Modifier.fillMaxWidth()) { revealed = !revealed }
        Action("Copy $description", Modifier.fillMaxWidth()) {
            UIPasteboard.generalPasteboard.setItems(
                listOf(mapOf(UTTypePlainText.identifier to value)),
                mapOf(UIPasteboardOptionLocalOnly to true,
                    UIPasteboardOptionExpirationDate to NSDate().dateByAddingTimeInterval(120.0)),
            )
            copied = true
        }
    }
    if (copied) Label("Copied for two minutes on this iPhone.", 15, secondary = true,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}
