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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maticcm.openwebuiclient.core.AccountApiKey
import com.maticcm.openwebuiclient.core.AccountApiKeyChanged
import com.maticcm.openwebuiclient.core.AccountApiKeys
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Destination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import platform.Foundation.NSDate
import platform.Foundation.dateByAddingTimeInterval
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.*
import platform.UniformTypeIdentifiers.UTTypePlainText

internal fun UIViewController.presentPhoneApiKeys(chat: DarwinChat) {
    val opened = chat.state.value
    val profile = opened.activeProfile ?: return
    val keys = chat.accountApiKeys() ?: return
    fun ownsPanel(state: ClientState): Boolean = state.destination == Destination.CHAT &&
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
                ApiKeyPanel(keys, profile.name, isCurrent = { ownsPanel(chat.state.value) }, close = ::close)
            }
        } else LaunchedEffect(host) {
            close()
        }
    }
}

private enum class PhoneKeyChange { Generate, Revoke }

@Composable
private fun ApiKeyPanel(keys: AccountApiKeys, serverName: String, isCurrent: () -> Boolean, close: () -> Unit) {
    val host = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    var key by remember(keys) { mutableStateOf<AccountApiKey?>(null) }
    var known by remember(keys) { mutableStateOf(false) }
    var reading by remember(keys) { mutableStateOf(true) }
    var writing by remember(keys) { mutableStateOf(false) }
    var reveal by remember(keys) { mutableStateOf(false) }
    var notice by remember(keys) { mutableStateOf<String?>(null) }
    var lookup by remember(keys) { mutableIntStateOf(0) }

    SideEffect { host.modalInPresentation = writing }
    DisposableEffect(keys) {
        val center = NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(UIApplicationWillResignActiveNotification, null,
            NSOperationQueue.mainQueue) { reveal = false }
        onDispose { center.removeObserver(observer) }
    }
    LaunchedEffect(keys, lookup) {
        reading = true
        known = false
        key = null
        reveal = false
        notice = null
        try {
            key = keys.current()
            known = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ApiException) {
            notice = if (error.status == 403) "API key access is disabled for this account."
                else "Couldn’t load the API key status."
        } finally {
            reading = false
        }
    }

    fun confirm(change: PhoneKeyChange) {
        if (reading || writing || !known || !isCurrent() || host.presentedViewController != null) return
        val expected = key?.hint
        val title = when (change) {
            PhoneKeyChange.Generate -> if (expected == null) "Create API key" else "Replace API key"
            PhoneKeyChange.Revoke -> "Revoke API key"
        }
        val message = when (change) {
            PhoneKeyChange.Generate -> if (expected == null) "Open WebUI keeps one API key per account."
                else "This revokes the existing key. Update any integrations using it."
            PhoneKeyChange.Revoke -> "Apps using this key will lose access immediately."
        }
        val alert = UIAlertController.alertControllerWithTitle("$title?", message, UIAlertControllerStyleAlert)
        alert.addAction(UIAlertAction.actionWithTitle("Cancel", UIAlertActionStyleCancel, null))
        alert.addAction(UIAlertAction.actionWithTitle(title,
            if (expected == null) UIAlertActionStyleDefault else UIAlertActionStyleDestructive) {
            if (writing || !isCurrent()) return@actionWithTitle
            writing = true
            reveal = false
            notice = null
            scope.launch {
                try {
                    when (change) {
                        PhoneKeyChange.Generate -> {
                            key = keys.generate(expected)
                            notice = "Copy the new key before closing this sheet."
                        }
                        PhoneKeyChange.Revoke -> {
                            keys.revoke(checkNotNull(expected))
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
                    // A missing receipt may follow a successful write. Refresh status before writing again.
                    known = false
                    key = null
                    notice = if (error.status == 403) "API key access is disabled for this account."
                        else "Couldn’t confirm the change. Check the key status before trying again."
                } finally {
                    writing = false
                }
            }
        })
        host.presentViewController(alert, !UIAccessibilityIsReduceMotionEnabled(), null)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("API key", 23, strong = true, modifier = Modifier.weight(1f).semantics { heading() })
            Control(Symbol.Close, !writing, close)
        }
        Label(serverName, 15, secondary = true, lines = 2,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (reading || writing) {
                Label(if (writing) "Updating key…" else "Checking key status…", 16,
                    modifier = Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
            } else {
                notice?.let {
                    Label(it, 15, secondary = true,
                        modifier = Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
                }
                val active = key
                if (!known) {
                    Action("Check key status", Modifier.fillMaxWidth(), filled = true) {
                        reading = true
                        lookup++
                    }
                } else if (active == null) {
                    Label("No API key found.", 16, modifier = Modifier.padding(horizontal = 4.dp))
                    Action("Create API key", Modifier.fillMaxWidth(), filled = true) { confirm(PhoneKeyChange.Generate) }
                } else {
                    val secret = active.secret?.value
                    BasicText(
                        if (reveal && secret != null) secret else active.hint,
                        Modifier.fillMaxWidth().background(Ink.current.copy(alpha = .07f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        style = TextStyle(color = Ink.current, fontSize = 17.sp, fontFamily = FontFamily.Monospace),
                    )
                    if (secret != null) {
                        Action(if (reveal) "Hide key" else "Show key", Modifier.fillMaxWidth()) {
                            if (isCurrent()) reveal = !reveal
                        }
                        Action("Copy key", Modifier.fillMaxWidth(), filled = true) {
                            if (isCurrent()) {
                                UIPasteboard.generalPasteboard.setItems(
                                    listOf(mapOf(UTTypePlainText.identifier to secret)),
                                    mapOf(UIPasteboardOptionLocalOnly to true,
                                        UIPasteboardOptionExpirationDate to NSDate().dateByAddingTimeInterval(120.0)),
                                )
                                notice = "API key copied for two minutes on this iPhone."
                            }
                        }
                    } else {
                        Label("This server returns only a key hint. Replace the key to get a new value.",
                            15, secondary = true, modifier = Modifier.padding(horizontal = 4.dp))
                    }
                    Action("Replace API key", Modifier.fillMaxWidth()) { confirm(PhoneKeyChange.Generate) }
                    Action("Revoke API key", Modifier.fillMaxWidth()) { confirm(PhoneKeyChange.Revoke) }
                }
            }
        }
    }
}
