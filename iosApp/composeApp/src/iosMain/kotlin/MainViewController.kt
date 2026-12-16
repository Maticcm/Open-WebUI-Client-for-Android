@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import platform.Foundation.NSCalendar
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ComposeUIViewController
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.launch
import platform.UIKit.*

fun MainViewController(): UIViewController = ComposeUIViewController {
    val chat = remember { DarwinChat() }
    val lifecycle = rememberCoroutineScope()
    var foregroundActive by remember { mutableStateOf(true) }
    DisposableEffect(chat) {
        val center = platform.Foundation.NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(UIApplicationWillResignActiveNotification,
            null, platform.Foundation.NSOperationQueue.mainQueue) { foregroundActive = false; chat.checkpoint() }
        val foreground = center.addObserverForName(UIApplicationDidBecomeActiveNotification,
            null, platform.Foundation.NSOperationQueue.mainQueue) { foregroundActive = true; lifecycle.launch { chat.refreshIdentity() } }
        onDispose {
            center.removeObserver(observer)
            center.removeObserver(foreground)
            chat.close()
        }
    }
    LaunchedEffect(chat) { chat.restore() }
    val state by chat.state.collectAsState()
    LaunchedEffect(foregroundActive, state.activeProfile, state.accountName) {
        if (foregroundActive && state.accountName != null) chat.monitorAccess()
    }
    PhoneSurface(state) {
        SupporterWelcome(Ink.current, Paper.current) {
            if (state.destination == Destination.CHAT) Transcript(state, chat)
            else Connect(state, chat)
        }
    }
}

@Composable
internal fun PhoneSurface(state: ClientState, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val palette = paletteFor(state.reading.theme.theme)
    val colors = if (dark) palette?.dark else palette?.light
    val paper = colors?.let { Color(it.background) } ?: if (dark) Color(0xff171717) else Color.White
    val ink = colors?.let { Color(it.text) } ?: if (dark) Color(0xfffafafa) else Color(0xff171717)
    CompositionLocalProvider(Ink provides ink, Paper provides paper) {
        Box(Modifier.fillMaxSize().background(paper).safeDrawingPadding().imePadding(), contentAlignment = Alignment.Center) {
            content()
        }
    }
}

internal val Ink = staticCompositionLocalOf { Color.Black }
private val Paper = staticCompositionLocalOf { Color.White }
private val tile = RoundedCornerShape(18.dp)

@Composable
internal fun Label(value: String, size: Int = 17, strong: Boolean = false, secondary: Boolean = false,
                  modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) {
    BasicText(value, modifier, style = TextStyle(
        color = Ink.current.copy(alpha = if (secondary) PhoneStyle.secondary else 1f),
        fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
        fontSize = size.sp, lineHeight = (size + 6).sp
    ), maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun Action(text: String, modifier: Modifier = Modifier, enabled: Boolean = true,
                   filled: Boolean = false, onClick: () -> Unit) {
    val ink = Ink.current
    Box(modifier.defaultMinSize(minHeight = if (filled) 50.dp else 44.dp).clip(RoundedCornerShape(26.dp))
        .background(if (filled) ink.copy(alpha = if (enabled) 1f else .38f) else Color.Transparent)
        .clickable(enabled = enabled, role = SemanticRole.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(Ink provides if (filled) Paper.current else ink) {
            Label(text, 16, strong = filled, secondary = !enabled && !filled, lines = 1)
        }
    }
}

@Composable
internal fun Entry(value: String, hint: String, type: KeyboardType, enabled: Boolean,
                  modifier: Modifier = Modifier, change: (String) -> Unit) {
    val secret = type == KeyboardType.Password
    val icon = when (type) {
        KeyboardType.Uri -> "network"
        KeyboardType.Email -> "envelope"
        KeyboardType.Ascii, KeyboardType.Text -> "person.crop.circle"
        else -> "lock"
    }
    BasicTextField(value, change, modifier.semantics { contentDescription = hint }
        .padding(horizontal = 16.dp, vertical = 15.dp),
        enabled = enabled, textStyle = TextStyle(color = Ink.current, fontSize = 17.sp, lineHeight = 23.sp),
        cursorBrush = SolidColor(Ink.current), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { field ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                SystemGlyph(icon, Ink.current.copy(alpha = .62f), 19)
                Spacer(Modifier.width(13.dp))
                Box(Modifier.weight(1f)) { if (value.isEmpty()) Label(hint, secondary = true); field() }
            }
        })
}

@Composable
private fun Connect(state: ClientState, chat: DarwinChat) {
    val host = LocalUIViewController.current
    val temporary by chat.temporarySession.collectAsState()
    val factor by chat.loginFactor.collectAsState()
    val reconnectAddress by chat.reconnectAddress.collectAsState()
    var address by remember(reconnectAddress) { mutableStateOf(reconnectAddress.orEmpty()) }
    var checked by remember(reconnectAddress) { mutableStateOf<PhoneServerDiscovery?>(null) }
    val profiles by chat.profiles.collectAsState()
    var checking by remember { mutableStateOf(false) }
    var checkError by remember { mutableStateOf<String?>(null) }
    var method by remember { mutableStateOf(PhoneSignInMethod.Password) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var attempt by remember { mutableStateOf<LoginAttempt?>(null) }
    var registering by remember(reconnectAddress) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val idle = !state.isBusy && !checking
    val full = Modifier.fillMaxWidth()
    factor?.let { login ->
        LaunchedEffect(login) {
            password = ""
            registering = false
            focus.clearFocus()
        }
        PhoneMfaSignIn(remember(login) { chat.loginRepository(login) }, login.challenge,
            { chat.completeFactor(login, it) }, { chat.cancelFactor(login) })
        return
    }
    Column(Modifier.widthIn(max = 500.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SystemGlyph("bubble.left.and.bubble.right.fill", Ink.current, 25)
            Spacer(Modifier.width(9.dp))
            Label("OpenWebUI Mobile", 16, strong = true)
        }
        if (state.restoringSession) {
            Label(if (state.notice == null) "Reconnecting…" else "Connection paused", 30, strong = true)
            state.notice?.let {
                Label(it, secondary = true)
                Action("Retry", full, enabled = idle, filled = true) { scope.launch { chat.restore() } }
                Action("Sign in without saving", full, enabled = idle) { chat.continueWithoutSaving() }
                Label("A previous session may return when you reopen the app.", 14, secondary = true)
                Action("Forget saved session", full, enabled = idle) { scope.launch { chat.disconnect() } }
            }
            return@Column
        }
        val resize = if (UIAccessibilityIsReduceMotionEnabled()) Modifier else Modifier.animateContentSize(tween(180))
        Column(full.then(resize), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val server = checked
            if (server == null) {
                Label("Connect to your server", 32, strong = true)
                Label("Enter the address you use to open Open WebUI, including any proxy path.",
                    16, secondary = true)
                if (address.trimStart().startsWith("http://", ignoreCase = true)) {
                    Label("Private HTTP connections are unencrypted and sessions are never saved.", 14, secondary = true)
                }
                Column(full.background(Ink.current.copy(alpha = .06f), tile)) {
                    Entry(address, "https://your.server", KeyboardType.Uri, idle, full) {
                        address = it
                        checkError = null
                    }
                }
                val notice = checkError ?: state.notice
                notice?.let {
                    Label(it, 15, strong = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                Action(if (checking) "Checking server…" else "Check server", full,
                    enabled = idle && address.isNotBlank(), filled = true) {
                    focus.clearFocus()
                    val target = try {
                        phoneEndpoint(address)
                    } catch (error: ApiException) {
                        checkError = error.message
                        return@Action
                    }
                    val check: () -> Unit = {
                        checking = true
                        checkError = null
                        scope.launch {
                            try {
                                val result = chat.discover(target.baseUrl, target.takeIf { it.allowInsecure })
                                method = if (result.methods.passwordEnabled) PhoneSignInMethod.Password else PhoneSignInMethod.Ldap
                                checked = result
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                checkError = (error as? ApiException)?.message
                                    ?: "Could not reach Open WebUI. Check the address and your connection."
                            } finally {
                                checking = false
                            }
                        }
                    }
                    if (target.allowInsecure) {
                        val authority = target.baseUrl.substringAfter("://").substringBefore('/')
                        host.confirmLocalSignIn(authority, check)
                    } else check()
                }
            } else {
                Label(server.name, 30, strong = true)
                Label("Open WebUI ${server.version} · ${server.endpoint.baseUrl}", 14, secondary = true)
                val hasSignInForm = server.methods.passwordEnabled || server.methods.ldapEnabled
                if (registering) {
                    PhoneRegistrationForm(server, state, idle, chat) { registering = false }
                    return@Column
                }
                if (server.setupRequired && !server.registration.available && !server.methods.ldapEnabled) {
                    Label("Set up the first administrator in Open WebUI in your browser, then reconnect.", 15)
                } else if (!server.accountsEnabled) {
                    Label("This server runs without accounts. Ask your administrator about app access.", 15)
                }
                if (server.methods.browserEnabled) {
                    if (server.endpoint.allowInsecure) {
                        if (!hasSignInForm) Label("Browser sign-in requires an HTTPS server address.", 15, secondary = true)
                    } else {
                        Action("Continue in browser", full, enabled = idle, filled = true) {
                            focus.clearFocus()
                            password = ""
                            attempt = LoginAttempt.Browser
                            scope.launch { chat.connectBrowser(server.endpoint, host) }
                        }
                        if (attempt == LoginAttempt.Browser) state.notice?.let {
                            Label(it, 15, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        if (temporary && !hasSignInForm)
                            Label("Keychain is unavailable. Sign in again after closing the app.", 15, secondary = true)
                    }
                }
                if (hasSignInForm) {
                    Label(when {
                        server.endpoint.allowInsecure -> "This private HTTP session will not be saved."
                        temporary -> "Sign in for this session only. Keychain is unavailable, so reopening the app will require sign-in."
                        else -> "Your session is stored in this iPhone’s Keychain."
                    }, 15, secondary = true)
                    if (server.methods.passwordEnabled && server.methods.ldapEnabled) {
                        Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PhoneSignInMethod.entries.forEach { option ->
                                Action(if (option == PhoneSignInMethod.Password) "Email and password" else "LDAP",
                                    Modifier.weight(1f).semantics { selected = method == option },
                                    enabled = idle, filled = method == option) {
                                    if (method != option) {
                                        focus.clearFocus()
                                        method = option
                                        username = ""
                                        password = ""
                                        attempt = null
                                    }
                                }
                            }
                        }
                    } else Label(if (server.methods.ldapEnabled) "LDAP sign-in" else "Email and password", 17, strong = true)
                    Column(full.background(Ink.current.copy(alpha = .06f), tile)) {
                        val ldap = method == PhoneSignInMethod.Ldap
                        Entry(username, if (ldap) "LDAP username" else "Email",
                            if (ldap) KeyboardType.Ascii else KeyboardType.Email, idle, full) { username = it }
                        Box(Modifier.padding(start = 48.dp)) { Hairline() }
                        Entry(password, "Password", KeyboardType.Password, idle, full) { password = it }
                    }
                    if (attempt == LoginAttempt.Form) state.notice?.let {
                        Label(it, 15, strong = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    val canSubmit = username.isNotBlank() && if (method == PhoneSignInMethod.Ldap) {
                        password.isNotBlank()
                    } else password.isNotEmpty()
                    Action(if (idle) "Sign in" else "Signing in…", full, filled = true,
                        enabled = idle && canSubmit) {
                        focus.clearFocus()
                        attempt = LoginAttempt.Form
                        scope.launch {
                            chat.connect(server.endpoint.baseUrl, username, password,
                                approved = server.endpoint.takeIf { it.allowInsecure }, method = method)
                        }
                    }
                } else if (!server.setupRequired && server.accountsEnabled && !server.methods.browserEnabled) {
                    Label("This server offers no password or LDAP sign-in. Ask your administrator about app access.", 15)
                }
                if (server.registration.available) {
                    Action(if (server.registration.initialSetup) "Create administrator account" else "Create account",
                        full, enabled = idle, filled = !hasSignInForm) {
                        focus.clearFocus()
                        username = ""
                        password = ""
                        attempt = null
                        registering = true
                    }
                }
                if (server.accountsEnabled && !server.endpoint.allowInsecure && !server.setupRequired) {
                    PhoneTokenSignIn(server.endpoint, state.notice.takeIf { attempt == LoginAttempt.Token }, idle, chat) {
                        password = ""
                        attempt = LoginAttempt.Token
                    }
                }
                Action("Change server", full, enabled = idle) {
                    focus.clearFocus()
                    checked = null
                    checkError = null
                    username = ""
                    password = ""
                    attempt = null
                }
            }
        }
        if (checked == null && profiles.isNotEmpty()) {
            Action("Saved accounts", full, enabled = idle) { host.presentPhoneProfiles(chat) }
        }
        Label("Independent client for Open WebUI", 13, secondary = true,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun PhoneRegistrationForm(
    server: PhoneServerDiscovery, state: ClientState, idle: Boolean, chat: DarwinChat, cancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var attempted by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    val confirm = server.registration.confirmPassword
    val matches = !confirm || password == confirmation
    val full = Modifier.fillMaxWidth()
    Label(if (server.registration.initialSetup) "Create administrator account" else "Create account", 20, strong = true)
    if (pending) {
        Label("Awaiting approval", 17, strong = true,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Label("Your account was created. Sign in with $email once an administrator approves it.", 15, secondary = true)
        Action("Back to sign-in", full, enabled = idle, filled = true) { cancel() }
        return
    }
    Column(full.background(Ink.current.copy(alpha = .06f), tile)) {
        Entry(name, "Name", KeyboardType.Text, idle, full) { name = it.take(100) }
        Box(Modifier.padding(start = 48.dp)) { Hairline() }
        Entry(email, "Email", KeyboardType.Email, idle, full) { email = it.take(254) }
        Box(Modifier.padding(start = 48.dp)) { Hairline() }
        Entry(password, "Password", KeyboardType.Password, idle, full) { password = it.take(4096) }
        if (confirm) {
            Box(Modifier.padding(start = 48.dp)) { Hairline() }
            Entry(confirmation, "Confirm password", KeyboardType.Password, idle, full) {
                confirmation = it.take(4096)
            }
        }
    }
    if (!matches && confirmation.isNotEmpty()) Label("Passwords need to match.", 14, secondary = true)
    if (attempted) state.notice?.let {
        Label(it, 15, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Action(if (idle) "Create account" else "Creating account…", full, filled = true,
        enabled = idle && name.isNotBlank() && email.isNotBlank() && password.isNotEmpty() && matches) {
        val request = RegistrationRequest(name, email, password)
        password = ""
        confirmation = ""
        attempted = true
        focus.clearFocus()
        scope.launch { chat.register(server.endpoint, request) { pending = true } }
    }
    Action("Back to sign-in", full, enabled = idle) { cancel() }
}

@Composable
private fun PhoneTokenSignIn(endpoint: ServerEndpoint, notice: String?, idle: Boolean, chat: DarwinChat, onSubmit: () -> Unit) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var expanded by remember(endpoint) { mutableStateOf(false) }
    var token by remember(endpoint) { mutableStateOf("") }
    var attempted by remember(endpoint) { mutableStateOf(false) }
    Action(if (expanded) "Hide token sign-in" else "Use an access token or API key",
        Modifier.fillMaxWidth(), enabled = idle) {
        expanded = !expanded
        token = ""
        attempted = false
        if (!expanded) focus.clearFocus()
    }
    if (expanded) {
        Entry(token, "Access token or API key", KeyboardType.Password, idle, Modifier.fillMaxWidth()) {
            token = it.take(16_384)
        }
        Action("Sign in with token", Modifier.fillMaxWidth(), enabled = idle && token.isNotBlank()) {
            val submitted = token
            token = ""
            onSubmit()
            attempted = true
            focus.clearFocus()
            scope.launch { chat.connectToken(endpoint.baseUrl, submitted) }
        }
        if (attempted) notice?.let {
            Label(it, 15, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

internal enum class Symbol(val label: String, val systemName: String) {
    History("Chat history", "sidebar.left"),
    Settings("Settings", "gearshape"),
    RemoveProfile("Remove saved account", "ellipsis.circle"),
    Files("My files", "folder"),
    Attach("Attach from My files", "paperclip"),
    FileRefresh("Refresh files", "arrow.clockwise"),
    FileActions("File actions", "ellipsis.circle"),
    FileBack("Back", "chevron.left"),
    Compose("New chat", "square.and.pencil"),
    Send("Send", "arrow.up"),
    Stop("Stop response", "stop.fill"),
    Close("Close", "xmark"),
    Clear("Clear search", "xmark.circle.fill"),
    Refresh("Refresh models", "arrow.clockwise"),
    Copy("Copy response", "doc.on.doc"),
    ShareResponse("Share response", "square.and.arrow.up"),
    MessageActions("Message actions", "ellipsis.circle"),
    CopyCode("Copy code", "doc.on.doc"),
    Copied("Copied", "checkmark"),
    Latest("Jump to latest", "arrow.down")
}

@Composable
internal fun Control(symbol: Symbol, enabled: Boolean = true, onClick: () -> Unit) {
    if (symbol == Symbol.History || symbol == Symbol.Compose || symbol == Symbol.Latest) {
        NavigationButton(symbol.systemName, symbol.label, enabled, Paper.current, onClick)
        return
    }
    val filled = symbol == Symbol.Send || symbol == Symbol.Stop
    val ink = Ink.current
    val compact = symbol == Symbol.Close || filled
    Box(Modifier.size(PhoneStyle.target).clip(RoundedCornerShape(22.dp))
        .semantics { contentDescription = symbol.label }
        .clickable(enabled = enabled, role = SemanticRole.Button, onClick = onClick),
        contentAlignment = Alignment.Center) {
        val surface = when {
            filled -> ink.copy(alpha = if (enabled) 1f else .26f)
            symbol == Symbol.Close -> ink.copy(alpha = .08f)
            else -> Color.Transparent
        }
        Box(Modifier.size(32.dp).background(surface, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            SystemGlyph(symbol.systemName, when {
                filled -> Paper.current
                symbol == Symbol.Clear -> ink.copy(alpha = .38f)
                !enabled -> ink.copy(alpha = .4f)
                else -> ink
            }, when {
                symbol == Symbol.Stop -> 12
                symbol == Symbol.CopyCode || symbol == Symbol.Copied -> 16
                symbol == Symbol.Close -> 16
                compact || symbol == Symbol.Clear || symbol == Symbol.Copy ||
                    symbol == Symbol.ShareResponse || symbol == Symbol.MessageActions -> 20
                else -> 25
            })
        }
    }
}

@Composable
internal fun SearchField(value: String, hint: String, change: (String) -> Unit) {
    val ink = Ink.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)
        .background(ink.copy(alpha = .065f), RoundedCornerShape(13.dp)).padding(start = 11.dp)
        .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        SystemGlyph("magnifyingglass", ink.copy(alpha = .58f), 17)
        BasicTextField(value, change, Modifier.weight(1f).semantics { contentDescription = hint }
            .padding(horizontal = 8.dp, vertical = 10.dp), singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            textStyle = TextStyle(color = ink, fontSize = 17.sp, lineHeight = 22.sp),
            cursorBrush = SolidColor(ink),
            decorationBox = { field -> Box { if (value.isEmpty()) Label(hint, secondary = true, lines = 1); field() } })
        if (value.isNotEmpty()) Control(Symbol.Clear) { change("") }
    }
}

private enum class Panel { History, Archive, Models, Files }

private fun UIViewController.presentPanel(chat: DarwinChat, initial: Panel) {
    presentPhoneSheet {
        val state by chat.state.collectAsState()
        PhoneSurface(state) { SelectionPanel(state, chat, initial) }
    }
}

internal fun UIViewController.presentPhoneSheet(content: @Composable () -> Unit) {
    if (presentedViewController != null) return
    view.endEditing(true)
    val sheet = ComposeUIViewController { content() }
    sheet.modalPresentationStyle = UIModalPresentationPageSheet
    sheet.sheetPresentationController?.prefersGrabberVisible = true
    presentViewController(sheet, !UIAccessibilityIsReduceMotionEnabled(), null)
}

@Composable
private fun SelectionPanel(state: ClientState, chat: DarwinChat, initial: Panel) {
    val host = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    val idle = !state.isBusy
    var panel by remember { mutableStateOf(initial) }
    val next by chat.nextPage.collectAsState()
    fun close() = host.dismissViewControllerAnimated(!UIAccessibilityIsReduceMotionEnabled(), null)
    if (panel != Panel.Files || state.destination != Destination.CHAT) {
        SideEffect { host.modalInPresentation = !idle }
    }
    LaunchedEffect(initial) { if (initial == Panel.History) chat.refreshHistory() }
    LaunchedEffect(state.destination, idle) { if (idle && state.destination != Destination.CHAT) close() }
    if (panel == Panel.Files && state.destination == Destination.CHAT) {
        val files = remember(chat, state.activeProfile) { chat.serverFiles() }
        val attach = remember(files) { chat.attachmentPicker() }
        FilePanel(files, state, attach, remember(files) { chat.documentUploader() }, if (initial == Panel.Files) null else ({ panel = Panel.History }), ::close)
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 12.dp)) {
        val history = panel != Panel.Models
        val archive = panel == Panel.Archive
        var query by remember(panel) { mutableStateOf("") }
        var revision by remember { mutableStateOf(0) }
        var renameRow by remember(panel, state.activeProfile) { mutableStateOf<ConversationSummary?>(null) }
        val listState = rememberLazyListState()
        var matches by remember(query) { mutableStateOf<ChatSearchPage?>(null) }
        var searchPage by remember(query) { mutableStateOf(1) }
        var searchError by remember(query) { mutableStateOf(false) }
        var searching by remember(query) { mutableStateOf(false) }
        val remote = history && !archive && query.isNotBlank()
        LaunchedEffect(remote, query, searchPage, revision) {
            if (!remote) return@LaunchedEffect
            searchError = false
            searching = true
            try {
                if (searchPage == 1) delay(280)
                val page = chat.search(query, searchPage)
                matches = if (searchPage == 1) page else matches?.append(page) ?: page
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                searchError = true
            } finally {
                searching = false
            }
        }
        val editing = renameRow
        if (editing != null) {
            val suggest = remember(chat, editing.id) { chat.titleSuggester(editing.id) }
            RenameChatEditor(
                row = editing,
                busy = !idle,
                notice = state.notice,
                suggest = suggest,
                close = { renameRow = null },
                save = { title ->
                    chat.manage(editing, ChatOperation.Rename, title, archive)
                    if (chat.state.value.notice == null) {
                        if (remote) {
                            searchPage = 1
                            revision++
                        }
                        renameRow = null
                    }
                },
            )
            return@Column
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(if (archive) "Archived" else if (history) "Chats" else "Models", 25, strong = true,
                modifier = Modifier.weight(1f).padding(start = 10.dp))
            if (history) Action(if (archive) "Chats" else "Archived", enabled = idle) {
                panel = if (archive) Panel.History else Panel.Archive
                scope.launch { chat.refreshHistory(archived = !archive) }
            }
            if (!history) Control(Symbol.Refresh, idle) { scope.launch { chat.refreshModels() } }
            Control(Symbol.Close, idle) { close() }
        }
        SearchField(query, if (archive) "Filter loaded titles" else if (history) "Search chats" else "Search models") { query = it }
        state.notice?.let { Label(it, 14, modifier = Modifier.padding(10.dp)) }
        val calendar = remember { NSCalendar.currentCalendar }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(vertical = 10.dp)) {
            if (history) {
                val loaded = if (archive) state.archivedHistory.orEmpty() else state.history
                val results = matches?.chats ?: loaded.filter { it.title.contains(query.trim(), true) }
                if (searchError) item { Label("Server search failed. Showing available matches.", 14, secondary = true) }
                if (results.isEmpty()) item {
                    Label(if (!idle || searching) "Loading chats…" else "No chats here", secondary = true,
                        modifier = Modifier.padding(14.dp))
                }
                val sections = results.groupBy {
                    when {
                        it.pinned -> "Pinned"
                        remote -> "Matches"
                        archive -> "Archived chats"
                        else -> it.historySection(calendar)
                    }
                }
                for (section in listOf("Pinned", "Matches", "Archived chats", "Today", "Yesterday", "Earlier")) {
                    val group = sections[section] ?: continue
                    item(key = "heading-$section") {
                        Label(section, 14, strong = true, secondary = true,
                            modifier = Modifier.padding(12.dp))
                    }
                    items(group, key = { it.id }) { row ->
                        val density = LocalDensity.current.density
                        val anchor = remember { mutableStateOf(0.0) }
                        val active = row.id == state.conversation?.id
                        Label(row.title.ifBlank { "Untitled chat" }, 16, strong = active, lines = 1,
                            modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                                anchor.value = (it.boundsInRoot().center.y / density).toDouble()
                            }.clip(tile)
                                .background(Ink.current.copy(alpha = if (active) .08f else 0f))
                                .combinedClickable(enabled = idle, onLongClickLabel = "Chat actions",
                                    onLongClick = {
                                        host.showChatActions(row, anchor.value, rename = { renameRow = row }) { action, title ->
                                            scope.launch {
                                                chat.manage(row, action, title, archive)
                                                if (remote) {
                                                    searchPage = 1
                                                    revision++
                                                }
                                            }
                                        }
                                    }, onClick = {
                                    scope.launch {
                                        chat.openConversation(row.id)
                                        if (chat.state.value.notice == null) close()
                                    }
                                }).padding(12.dp))
                    }
                }
                (if (remote) matches?.nextPage else next)?.let { page -> item {
                    Action("Load more", Modifier.fillMaxWidth(), idle && !searching) {
                        if (remote) searchPage = page else scope.launch { chat.refreshHistory(page, archive) }
                    }
                } }
            } else {
                val choices = state.models.filter { it.name.contains(query.trim(), true) || it.id.contains(query.trim(), true) }
                if (choices.isEmpty()) item {
                    Label(when {
                        !idle -> "Refreshing models…"
                        state.models.isEmpty() -> "No models available. Refresh to check again."
                        else -> "No matching models"
                    }, secondary = true, modifier = Modifier.padding(12.dp))
                }
                items(choices, key = { it.id }) { model ->
                    val chosen = model.id == state.selectedModel?.id
                    Row(Modifier.fillMaxWidth().semantics { selected = chosen }.clip(tile).clickable(enabled = idle) {
                        chat.select(model)
                        close()
                    }.padding(horizontal = 12.dp).heightIn(min = 50.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Label(model.name, strong = chosen)
                            model.description?.takeIf { it.isNotBlank() }?.let {
                                Label(it, 14, secondary = true, lines = 2)
                            }
                        }
                        if (chosen) SystemGlyph("checkmark", Ink.current, 18)
                    }
                }
            }
        }
        if (history) {
            Hairline()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Action("Temporary chat", enabled = idle) { chat.newChat(true); close() }
                Spacer(Modifier.weight(1f))
                Control(Symbol.Files, idle) { panel = Panel.Files }
                val browser = androidx.compose.ui.platform.LocalUriHandler.current
                Control(Symbol.Settings, idle) {
                    host.showAccountSettings(browser, accounts = { host.presentPhoneProfiles(chat) },
                        serverInformation = { host.presentPhoneServerInformation(chat) },
                        mfa = chat.accountMfa()?.let { { host.presentPhoneMfa(chat) } },
                        keys = chat.accountApiKeys()?.let { { host.presentPhoneApiKeys(chat) } },
                        password = chat.accountPassword()?.let { { host.presentPhonePassword(chat) } },
                        sessions = chat.accountSessions()?.let { { host.presentPhoneSessions(chat) } }) {
                        scope.launch { chat.disconnect() }
                    }
                }
                Control(Symbol.Compose, idle) { chat.newChat(); close() }
            }
        }
    }
}

@Composable
private fun Transcript(state: ClientState, chat: DarwinChat) {
    val host = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    val idle = !state.isBusy
    val files = remember(chat, state.activeProfile) { chat.serverFiles() }
    val messages = state.conversation?.messages.orEmpty()
    val temporary by chat.temporary.collectAsState()
    val forkId = state.conversation?.id?.takeIf {
        it.isNotBlank() && state.chatImportAllowed && !temporary && !state.staleConversation && idle
    }
    val list = key(state.conversation?.id) { rememberLazyListState() }
    val motion = !UIAccessibilityIsReduceMotionEnabled()
    val focus = LocalFocusManager.current
    LaunchedEffect(list.isScrollInProgress) {
        if (list.isScrollInProgress) focus.clearFocus()
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Control(Symbol.History, idle) { host.presentPanel(chat, Panel.History) }
            Column(Modifier.weight(1f).clip(tile).clickable(enabled = idle, role = SemanticRole.Button) {
                host.presentPanel(chat, Panel.Models)
            }.heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                val title = state.conversation?.title?.takeUnless { temporary }
                if (title != null) Label(title, 16, strong = true, lines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(state.selectedModel?.name ?: "Choose model", if (title == null) 17 else 13,
                        strong = title == null, secondary = title != null, lines = 1,
                        modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(5.dp))
                    SystemGlyph("chevron.down", Ink.current.copy(alpha = .6f), 10)
                }
            }
            Control(Symbol.Compose, idle) { chat.newChat() }
        }
        if (temporary) Label("Temporary chat · Not saved", 14, secondary = true,
            modifier = Modifier.align(Alignment.CenterHorizontally))
        if (state.models.isEmpty()) Label("No models available. You can still browse your chats.", 15,
            secondary = true, modifier = Modifier.padding(10.dp))
        Spacer(Modifier.height(6.dp))
        if (messages.isEmpty() && idle) {
            Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Label("How can I help?", 27, strong = true)
            }
        } else {
            // Anchor the newest response at the bottom without scrolling readers
            // back down when they move up to review an earlier turn.
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(Modifier.fillMaxSize(), state = list, reverseLayout = true,
                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Top),
                    contentPadding = PaddingValues(8.dp)) {
                    items(messages.asReversed(), key = { it.id }) { message ->
                        val onFork: (() -> Unit)? = forkId?.let { id ->
                            { scope.launch { chat.forkConversation(id, message.id) } }
                        }
                        if (message.role == Role.USER) {
                            message.attachments.forEach { MessageAttachment(files, it, state, true) }
                            Prompt(message, onFork)
                        } else {
                            message.attachments.forEach { MessageAttachment(files, it, state, false) }
                            val latest = message.id == messages.lastOrNull()?.id
                            Reply(message, state.selectedModel?.id, streaming = latest && state.isStreaming,
                                interrupted = latest && !state.isStreaming && state.conversation?.unconfirmedReply == true,
                                onFork = onFork)
                        }
                    }
                }
                val away by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 160 } }
                if (away) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) {
                    Control(Symbol.Latest) {
                        scope.launch { if (motion) list.animateScrollToItem(0) else list.scrollToItem(0) }
                    }
                }
            }
        }
        state.notice?.let { notice ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                SystemGlyph("info.circle", Ink.current.copy(alpha = PhoneStyle.secondary), 17)
                Label(notice, 15, modifier = Modifier.weight(1f))
            }
        }
        val ink = Ink.current
        var focused by remember { mutableStateOf(false) }
        if (state.draftAttachments.isNotEmpty()) {
            DraftFiles(files, state.draftAttachments, idle, chat::detach)
            if (!state.attachmentsSupported) Label("Choose a compatible model or remove the files.", 15)
        }
        val allowFiles = state.canAttachFiles
        val outline = RoundedCornerShape(PhoneStyle.composer)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)
            .background(ink.copy(alpha = if (PhoneStyle.highContrast) .13f else .055f), outline)
            .border(if (PhoneStyle.highContrast) 1.5.dp else .75.dp,
                ink.copy(alpha = if (PhoneStyle.highContrast) .55f else if (focused) .24f else .10f), outline)
            .then(if (motion) Modifier.animateContentSize(tween(PhoneStyle.resizeMs)) else Modifier)
            .padding(start = if (allowFiles) 2.dp else 17.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.Bottom) {
            if (allowFiles) Control(Symbol.Attach, idle && state.draftAttachments.size < MaxDraftAttachments) {
                focus.clearFocus()
                host.presentPanel(chat, Panel.Files)
            }
            BasicTextField(state.draft, chat::draft, Modifier.weight(1f).onFocusChanged { focused = it.isFocused }.semantics {
                contentDescription = "Message"
            }.padding(vertical = 11.dp), maxLines = 6,
                textStyle = TextStyle(color = ink, fontSize = 17.sp, lineHeight = 22.sp),
                cursorBrush = SolidColor(ink), decorationBox = { field ->
                    Box { if (state.draft.isEmpty()) Label("Message", secondary = true); field() }
                })
            if (state.isStreaming) Control(Symbol.Stop, onClick = chat::stop)
            else Control(Symbol.Send, idle && state.attachmentsSupported &&
                (state.draft.isNotBlank() || state.draftAttachments.isNotEmpty()) && state.selectedModel != null) {
                scope.launch { chat.send() }
            }
        }
    }
}

@Composable
private fun Prompt(message: ChatMessage, onFork: (() -> Unit)?) {
    val text = message.text
    if (text.isBlank() && onFork == null) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        if (onFork != null) ForkMessage(onFork)
        if (text.isNotBlank()) Label(text, modifier = Modifier.widthIn(max = 300.dp)
            .background(Ink.current.copy(alpha = .075f), RoundedCornerShape(PhoneStyle.bubble))
            .padding(horizontal = PhoneStyle.gutter, vertical = 10.dp))
    }
}

@Composable
private fun Reply(
    message: ChatMessage, currentModel: String?, streaming: Boolean, interrupted: Boolean,
    onFork: (() -> Unit)?,
) {
    var expanded by remember(message.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        message.modelId?.takeIf { it != currentModel }?.let { Label(it, 14, secondary = true, lines = 1) }
        if (interrupted) {
            Label("Partial reply · Not confirmed", 14, secondary = true)
        }
        if (message.reasoning.isNotBlank()) {
            val label = when {
                expanded -> "Hide reasoning"
                streaming && message.text.isBlank() -> "Thinking…"
                else -> "Show reasoning"
            }
            Label(label, 15, secondary = true, modifier = Modifier
                .clickable(role = SemanticRole.Button) { expanded = !expanded }
                .padding(vertical = 12.dp))
            val detail = @Composable {
                Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.fillMaxHeight().width(2.dp).background(Ink.current.copy(alpha = .22f)))
                    SelectionContainer { Label(message.reasoning, 16, secondary = true, modifier = Modifier.padding(start = PhoneStyle.inset)) }
                }
            }
            if (UIAccessibilityIsReduceMotionEnabled()) {
                if (expanded) detail()
            } else AnimatedVisibility(expanded) { detail() }
        } else if (streaming && message.text.isBlank()) {
            Label("Thinking…", 15, secondary = true)
        }
        if (message.text.isNotBlank()) Answer(message.text, streaming)
        if (!streaming && (message.text.isNotBlank() || onFork != null)) {
            Row {
                if (message.text.isNotBlank()) {
                    Control(Symbol.Copy) {
                        UIPasteboard.generalPasteboard.string = message.text
                        UISelectionFeedbackGenerator().selectionChanged()
                    }
                    ShareResponse(message.text)
                }
                if (onFork != null) ForkMessage(onFork)
            }
        }
        if (!streaming && message.citations.isNotEmpty()) {
            Label("Sources", 14, strong = true)
            message.citations.forEach { Label(it.title, 14, secondary = true) }
        }
    }
}

@Composable
private fun Answer(text: String, streaming: Boolean) {
    val blocks = remember(text) { parseMarkdown(text) }
    SelectionContainer {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            blocks.forEachIndexed { index, block ->
                val live = streaming && index == blocks.lastIndex
                when (block) {
                    is MarkdownBlock.Text -> InlineBody(block.body, live, block.level)
                    is MarkdownBlock.Item -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Label(when (block.checked) {
                            true -> "☑"
                            false -> "☐"
                            null -> block.marker
                        })
                        InlineBody(block.body, live)
                    }
                    is MarkdownBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                        Spacer(Modifier.width(3.dp).fillMaxHeight().background(Ink.current.copy(alpha = .22f)))
                        Spacer(Modifier.width(12.dp))
                        InlineBody(block.body, live)
                    }
                    is MarkdownBlock.Code -> SourcePanel(block.language, block.displaySource, live, block.source)
                    is MarkdownBlock.Math -> SourcePanel("LaTeX source", block.latex, live)
                    is MarkdownBlock.Mermaid -> SourcePanel("Mermaid source", block.source, live)
                    is MarkdownBlock.Table -> ReplyTable(block, live)
                    MarkdownBlock.Rule -> Hairline()
                }
            }
        }
    }
}

@Composable
private fun Hairline() {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Ink.current.copy(alpha = .12f)))
}

@Composable
private fun SourcePanel(language: String, display: String, live: Boolean, rawCode: String? = null) {
    val dark = isSystemInDarkTheme()
    val formatted = remember(display, language, dark, rawCode != null) {
        formatSource(display, language.takeIf { rawCode != null }, dark)
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.current.copy(alpha = .055f))) {
        DisableSelection {
            Row(Modifier.fillMaxWidth().heightIn(min = PhoneStyle.target).padding(start = 14.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Label(language.ifBlank { "Code" }, 13, strong = true, secondary = true,
                    modifier = Modifier.weight(1f), lines = 1)
                if (!live && !rawCode.isNullOrEmpty()) {
                    var copied by remember(rawCode) { mutableStateOf(false) }
                    if (copied) LaunchedEffect(rawCode) { delay(1500); copied = false }
                    Control(if (copied) Symbol.Copied else Symbol.CopyCode) {
                        UIPasteboard.generalPasteboard.string = rawCode
                        UISelectionFeedbackGenerator().selectionChanged()
                        copied = true
                    }
                }
            }
        }
        BasicText(formatted, Modifier.padding(bottom = 14.dp).horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp), softWrap = false,
            style = TextStyle(color = Ink.current, fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "'liga' 0, 'calt' 0", fontSize = 14.sp, lineHeight = 21.sp))
    }
}

@Composable
private fun ReplyTable(table: MarkdownBlock.Table, streaming: Boolean) {
    val count = table.rows.maxOfOrNull { it.size } ?: return
    if (count == 0) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = maxOf(112.dp, maxWidth / count)
        Column(Modifier.horizontalScroll(rememberScrollState()).width(cell * count)) {
            table.rows.forEachIndexed { rowIndex, row ->
                if (rowIndex > 0) Hairline()
                Row {
                    row.forEachIndexed { col, value ->
                        val alignment = when (table.alignments.getOrNull(col)) {
                            ColumnAlignment.RIGHT -> Alignment.TopEnd
                            ColumnAlignment.CENTER -> Alignment.TopCenter
                            else -> Alignment.TopStart
                        }
                        Box(Modifier.width(cell).padding(horizontal = 6.dp, vertical = 7.dp), alignment) {
                            InlineBody(value, streaming && rowIndex == table.rows.lastIndex,
                                if (rowIndex == 0) 4 else 0)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineBody(text: String, streaming: Boolean, level: Int = 0) {
    val styled = remember(text, streaming) {
        buildAnnotatedString {
            parseInlineSegments(text, streaming = streaming).forEach { segment ->
                when (segment) {
                    is InlineSegment.Math -> append(segment.latex)
                    is InlineSegment.Text -> withStyle(SpanStyle(
                        fontWeight = if (segment.bold) FontWeight.Bold else null,
                        fontStyle = if (segment.italic) FontStyle.Italic else null,
                        fontFamily = if (segment.code) FontFamily.Monospace else null,
                    )) { append(segment.text) }
                }
            }
        }
    }
    val size = when (level) {
        1 -> 25
        2 -> 22
        3 -> 19
        else -> 17
    }
    BasicText(styled, style = TextStyle(color = Ink.current, fontSize = size.sp,
        lineHeight = (size + 8).sp, fontWeight = if (level > 0) FontWeight.SemiBold else FontWeight.Normal))
}
