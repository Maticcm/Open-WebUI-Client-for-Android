import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ComposeUIViewController
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.launch
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController = ComposeUIViewController {
    val chat = remember { DarwinChat() }
    DisposableEffect(chat) { onDispose { chat.close() } }
    LaunchedEffect(chat) { chat.restore() }
    val state by chat.state.collectAsState()
    val dark = isSystemInDarkTheme()
    val palette = paletteFor(state.reading.theme.theme)
    val colors = if (dark) palette?.dark else palette?.light
    val paper = colors?.let { Color(it.background) } ?: if (dark) Color(0xff171717) else Color.White
    val ink = colors?.let { Color(it.text) } ?: if (dark) Color(0xfffafafa) else Color(0xff171717)
    CompositionLocalProvider(Ink provides ink, Paper provides paper) {
        Box(Modifier.fillMaxSize().background(paper).safeDrawingPadding().imePadding()) {
            if (state.destination == Destination.CHAT) Transcript(state, chat)
            else Connect(state, chat)
        }
    }
}

private val Ink = staticCompositionLocalOf { Color.Black }
private val Paper = staticCompositionLocalOf { Color.White }
private val tile = RoundedCornerShape(18.dp)

@Composable
private fun Label(value: String, size: Int = 17, strong: Boolean = false, secondary: Boolean = false,
                  modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) {
    BasicText(value, modifier, style = TextStyle(
        color = Ink.current.copy(alpha = if (secondary) .68f else 1f),
        fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
        fontSize = size.sp, lineHeight = (size + 6).sp
    ), maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Action(text: String, modifier: Modifier = Modifier, enabled: Boolean = true,
                   filled: Boolean = false, onClick: () -> Unit) {
    val ink = Ink.current
    Box(modifier.defaultMinSize(minHeight = 46.dp).clip(tile)
        .background(if (filled) ink.copy(alpha = if (enabled) 1f else .38f) else Color.Transparent)
        .clickable(enabled = enabled, role = SemanticRole.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(Ink provides if (filled) Paper.current else ink) {
            Label(text, 16, strong = filled, secondary = !enabled && !filled, lines = 1)
        }
    }
}

@Composable
private fun Entry(value: String, hint: String, type: KeyboardType, enabled: Boolean,
                  modifier: Modifier = Modifier, change: (String) -> Unit) {
    val secret = type == KeyboardType.Password
    val single = type != KeyboardType.Text
    BasicTextField(value, change, modifier.semantics { contentDescription = hint }
        .background(Ink.current.copy(alpha = .065f), tile).padding(16.dp),
        enabled = enabled, textStyle = TextStyle(color = Ink.current, fontSize = 17.sp, lineHeight = 23.sp),
        cursorBrush = SolidColor(Ink.current), singleLine = single, maxLines = if (single) 1 else 6,
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = !single),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { field -> Box { if (value.isEmpty()) Label(hint, secondary = true); field() } })
}

@Composable
private fun Connect(state: ClientState, chat: DarwinChat) {
    val temporary by chat.temporarySession.collectAsState()
    var address by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val idle = !state.isBusy
    val full = Modifier.fillMaxWidth()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Label("Open WebUI Mobile", 15, strong = true, secondary = true)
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
        Label("Connect to your server", 32, strong = true)
        Label(if (temporary) "Sign in for this session only. Keychain is unavailable, so reopening the app will require sign-in."
            else "Use your Open WebUI email and password. Your session is stored in this iPhone’s Keychain.",
            16, secondary = true, modifier = Modifier.padding(bottom = 16.dp))
        Entry(address, "https://your.server", KeyboardType.Uri, idle, full) { address = it }
        Entry(email, "Email", KeyboardType.Email, idle, full) { email = it }
        Entry(password, "Password", KeyboardType.Password, idle, full) { password = it }
        state.notice?.let { Label(it, 15, strong = true) }
        Action(if (idle) "Sign in" else "Connecting…", full.padding(top = 8.dp),
            idle && address.isNotBlank() && email.isNotBlank() && password.isNotEmpty(), filled = true) {
            scope.launch { chat.connect(address, email, password) }
        }
        Label("Independent client for Open WebUI", 13, secondary = true,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun Transcript(state: ClientState, chat: DarwinChat) {
    var options by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val idle = !state.isBusy
    val messages = state.conversation?.messages.orEmpty()
    val list = rememberLazyListState()
    LaunchedEffect(state.isStreaming) {
        if (state.isStreaming) list.animateScrollToItem(0)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Action(if (options) "Done" else (state.selectedModel?.name ?: "Models") + "  ⌄",
                Modifier.weight(1f), enabled = idle) { options = !options }
            Action("New chat", enabled = idle && messages.isNotEmpty() && !options) { chat.newChat() }
        }
        if (options) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(state.models, key = { it.id }) { model ->
                    val selected = model.id == state.selectedModel?.id
                    Label((if (selected) "✓  " else "") + model.name, strong = selected,
                        modifier = Modifier.fillMaxWidth().clip(tile).clickable {
                            chat.select(model)
                            options = false
                        }.padding(16.dp))
                }
            }
            Action("Sign out", Modifier.fillMaxWidth()) { scope.launch { chat.disconnect() } }
            return@Column
        }
        if (messages.isEmpty() && idle) {
            Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Label("How can I help?", 27, strong = true)
                Label("Temporary chat · No saved history", 14, secondary = true)
            }
        } else {
            // Anchor the newest response at the bottom without scrolling readers
            // back down when they move up to review an earlier turn.
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.Top),
                contentPadding = PaddingValues(8.dp)) {
                items(messages.asReversed(), key = { it.id }) { message ->
                    if (message.role == Role.USER) {
                        Prompt(message.text)
                    } else {
                        val latest = message.id == messages.lastOrNull()?.id
                        Reply(message, streaming = latest && state.isStreaming,
                            interrupted = latest && !state.isStreaming && state.conversation?.unconfirmedReply == true)
                    }
                }
            }
        }
        state.notice?.let { Label(it, 15, strong = true, modifier = Modifier.padding(8.dp)) }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            Entry(if (idle) state.draft else "", "Message", KeyboardType.Text, idle,
                Modifier.weight(1f), chat::draft)
            if (state.isStreaming) {
                Action("Stop", Modifier.widthIn(min = 70.dp), filled = true, onClick = chat::stop)
            } else {
                Action("Send", Modifier.widthIn(min = 70.dp), enabled = idle && state.draft.isNotBlank(), filled = true) {
                    scope.launch { chat.send() }
                }
            }
        }
    }
}

@Composable
private fun Prompt(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Label(text, modifier = Modifier.widthIn(max = 300.dp)
            .background(Ink.current.copy(alpha = .075f), tile).padding(13.dp))
    }
}

@Composable
private fun Reply(message: ChatMessage, streaming: Boolean, interrupted: Boolean) {
    var expanded by remember(message.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (interrupted) {
            Label("Partial reply · Replaced on retry", 14, secondary = true)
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
            if (expanded) SelectionContainer { Label(message.reasoning, 15, secondary = true) }
        } else if (streaming && message.text.isBlank()) {
            Label("Thinking…", 15, secondary = true)
        }
        if (message.text.isNotBlank()) Answer(message.text, streaming)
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
                    is MarkdownBlock.Code -> SourcePanel(block.language, block.displaySource)
                    is MarkdownBlock.Math -> SourcePanel("LaTeX", block.latex)
                    is MarkdownBlock.Mermaid -> SourcePanel("Mermaid", block.source)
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
private fun SourcePanel(language: String, source: String) {
    Column(Modifier.fillMaxWidth().background(Ink.current.copy(alpha = .055f), RoundedCornerShape(12.dp))
        .padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (language.isNotBlank()) Label(language, 13, secondary = true)
        BasicText(source.trimEnd('\n'), Modifier.horizontalScroll(rememberScrollState()),
            style = TextStyle(color = Ink.current, fontFamily = FontFamily.Monospace,
                fontSize = 14.sp, lineHeight = 21.sp))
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
