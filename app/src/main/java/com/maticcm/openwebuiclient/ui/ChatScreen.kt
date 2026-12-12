package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.Citation
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.Role
import kotlinx.coroutines.launch

@Composable
internal fun ChatScreen(
    state: ClientState,
    onAction: (ClientAction) -> Unit,
    onHistory: (() -> Unit)?,
    onModels: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val messages = state.conversation?.messages.orEmpty()
    val title = state.conversation?.title
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        ChatBar(state, onHistory, onModels, onNew = { onAction(ClientAction.NewChat) })
        Box(
            Modifier.weight(1f).widthIn(max = Layout.contentWidth).fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            if (messages.isEmpty()) {
                if (state.isBusy) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(Layout.gutter).semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        Text("Loading conversation", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    EmptyChat(state, onSuggestion = {
                        onAction(ClientAction.Draft(it))
                        focusRequester.requestFocus()
                    }, onAction)
                }
            } else {
                ConversationContent(
                    state.conversation?.id, title, messages, state.isStreaming,
                    reading = state.reading,
                    onRegenerate = if (!state.isBusy && state.selectedModel != null) {
                        { onAction(ClientAction.Regenerate) }
                    } else null,
                )
            }
        }
        Composer(
            draft = state.draft,
            onDraft = { onAction(ClientAction.Draft(it)) },
            onSend = {
                if (state.reading.hideKeyboardAfterSending) keyboard?.hide()
                onAction(ClientAction.Send)
            },
            onStop = { onAction(ClientAction.Stop) },
            canSend = state.selectedModel != null && !state.isBusy,
            streaming = state.isStreaming,
            animate = state.reading.animateComposer,
            focusRequester = focusRequester,
        )
    }
}

@Composable
private fun ChatBar(
    state: ClientState,
    onHistory: (() -> Unit)?,
    onModels: () -> Unit,
    onNew: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onHistory != null) IconAction(Glyph.Menu, "Conversations", onHistory)
        else Box(Modifier.size(Layout.touchTarget), contentAlignment = Alignment.Center) {
            BrandMark(26.dp, framed = false)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable(role = SemanticRole.Button, onClickLabel = "Choose model", onClick = onModels)
                    .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val model = state.selectedModel
                Text(
                    model?.name ?: "Choose model",
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                )
                AppIcon(Glyph.Down, color = colors.onSurfaceVariant, size = 15.dp)
            }
        }
        IconAction(Glyph.Write, "New chat", onNew)
    }
}

private data class Prompt(val label: String, val draft: String, val icon: Glyph)

private val StartingPrompts = listOf(
    Prompt("Explain a concept", "Explain how ", Glyph.Spark),
    Prompt("Draft a message", "Help me write a message about ", Glyph.Write),
    Prompt("Work through code", "Help me understand this code:\n", Glyph.Code),
)

@Composable
private fun EmptyChat(
    state: ClientState,
    onSuggestion: (String) -> Unit,
    onAction: (ClientAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height)
                .padding(start = Layout.gutter, end = Layout.gutter, top = 16.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BrandMark(52.dp)
                val hasModel = state.selectedModel != null
                Text(
                    if (hasModel) "What are we\nworking on?" else "Start a conversation",
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.displaySmall,
                )
                if (!hasModel) {
                    Text(
                        if (state.activeProfile == null) "Connect your Open WebUI server first."
                        else "Choose an available model to send a message.",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                if (hasModel && state.reading.starterIdeas && state.draft.isBlank()) {
                    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        StartingPrompts.forEach { suggestion ->
                            Hairline()
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable(role = SemanticRole.Button) { onSuggestion(suggestion.draft) }
                                    .heightIn(min = Layout.touchTarget).padding(horizontal = 4.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AppIcon(suggestion.icon, size = 18.dp, color = InkAccent())
                                Text(suggestion.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                                AppIcon(Glyph.ArrowUpRight, size = 16.dp, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (state.activeProfile == null) {
                    InkButton("Connect server", { onAction(ClientAction.OpenServers) }, leading = Glyph.Server)
                }
            }
        }
    }
}

@Composable
private fun ConversationContent(
    id: String?,
    title: String?,
    messages: List<ChatMessage>,
    streaming: Boolean,
    reading: ReadingPreferences,
    onRegenerate: (() -> Unit)?,
) {
    val list = rememberLazyListState()
    val lastMessage = messages.last()
    val hasTitle = !title.isNullOrBlank() && title.trim() != messages.firstOrNull()?.text?.trim()
    val lastListIndex = messages.lastIndex + if (hasTitle) 1 else 0
    LaunchedEffect(id) { list.scrollToItem(lastListIndex) }
    LaunchedEffect(lastMessage.id, lastMessage.text.length) {
        val visible = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: lastListIndex
        if (visible >= lastListIndex - 1) {
            withFrameNanos { }
            list.scrollToItem(lastListIndex)
            val info = list.layoutInfo
            val tail = info.visibleItemsInfo.lastOrNull()
            if (tail != null && tail.index == lastListIndex) {
                list.scrollBy((tail.offset + tail.size - info.viewportEndOffset).coerceAtLeast(0).toFloat())
            }
        }
    }
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(start = Layout.gutter, end = Layout.gutter, top = 12.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (reading.compactSpacing) 12.dp else 22.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (hasTitle) {
            item(key = "conversation-title") {
                Text(
                    title.orEmpty(),
                    Modifier.semantics { heading() },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
        itemsIndexed(messages, key = { _, message -> "message-${message.id}" }) { index, message ->
            when (message.role) {
                Role.USER -> Column {
                    UserReply(message.text, reading)
                    if (index == messages.lastIndex && onRegenerate != null) {
                        InkButton("Retry response", onRegenerate, Modifier.align(Alignment.End), leading = Glyph.Refresh, filled = false)
                    }
                }
                Role.ASSISTANT -> AssistantReply(
                    message, streaming && index == messages.lastIndex,
                    reading,
                    onRegenerate.takeIf { index == messages.lastIndex },
                )
            }
        }
    }
}

@Composable
internal fun UserReply(text: String, reading: ReadingPreferences) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            modifier = Modifier.widthIn(max = maxWidth * .87f),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp),
        ) {
            SelectionContainer {
                Text(text, Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge.forReading(reading))
            }
        }
    }
}

@Composable
private fun AssistantReply(message: ChatMessage, streaming: Boolean, reading: ReadingPreferences, onRegenerate: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val text = message.text
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BrandMark(23.dp, framed = false)
            Text(
                if (streaming) "Generating response" else "Assistant",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (message.reasoning.isNotBlank()) {
            DetailPanel("Model reasoning") {
                Markdown(message.reasoning, Modifier.fillMaxWidth(), reading)
            }
        }
        if (text.isNotBlank()) Markdown(text, Modifier.fillMaxWidth(), reading)
        if (streaming && text.isBlank()) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        }
        if (!streaming && text.isNotBlank()) {
            if (message.citations.isNotEmpty()) {
                DetailPanel("Sources (${message.citations.size})") {
                    SourceList(message.citations)
                }
            }
            Row {
                IconAction(Glyph.Copy, "Copy response", {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Response", text))) }
                }, tint = colors.onSurfaceVariant)
                Box {
                    IconAction(Glyph.More, "Response actions", { menuOpen = true }, tint = colors.onSurfaceVariant)
                    InkMenu(expanded = menuOpen, onClose = { menuOpen = false }) {
                        if (onRegenerate != null) {
                            InkButton(
                                label = "Regenerate",
                                modifier = Modifier.fillMaxWidth(),
                                leading = Glyph.Refresh,
                                filled = false,
                                onClick = {
                                    menuOpen = false
                                    onRegenerate()
                                },
                            )
                        }
                        InkButton(
                            label = "Share response",
                            modifier = Modifier.fillMaxWidth(),
                            leading = Glyph.Share,
                            filled = false,
                            onClick = {
                                menuOpen = false
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                                context.startActivity(Intent.createChooser(send, "Share response"))
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailPanel(title: String, content: @Composable () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).heightIn(min = Layout.touchTarget)
                .clickable(role = SemanticRole.Button) { expanded = !expanded }
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIcon(if (expanded) Glyph.Down else Glyph.Forward, color = InkAccent(), size = 15.dp)
            Text(title, Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
        if (expanded) Column(Modifier.padding(start = 24.dp, end = 4.dp, bottom = 8.dp)) { content() }
    }
}

@Composable
private fun SourceList(sources: List<Citation>) {
    val uriHandler = LocalUriHandler.current
    var openError by remember { mutableStateOf(false) }
    sources.forEachIndexed { index, source ->
        val url = source.url
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            if (url == null) {
                Text("${index + 1}. ${source.title}", style = MaterialTheme.typography.titleSmall)
            } else {
                InkButton("${index + 1}. ${source.title}", {
                    try {
                        uriHandler.openUri(url)
                    } catch (_: IllegalArgumentException) {
                        openError = true
                    }
                }, leading = Glyph.Link, filled = false)
            }
            source.excerpt?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium) }
        }
    }
    if (openError) Text("Could not open this source.", color = MaterialTheme.colorScheme.error)
}

@Composable
private fun Composer(
    draft: String,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    canSend: Boolean,
    streaming: Boolean,
    animate: Boolean,
    focusRequester: FocusRequester,
) {
    val colors = MaterialTheme.colorScheme
    val actionRadius by animateDpAsState(
        targetValue = if (streaming) 9.dp else 13.dp,
        animationSpec = if (animate) UiMotion.actionShape() else snap(),
        label = "Composer action shape",
    )
    var focused by remember { mutableStateOf(false) }
    val enabled = streaming || (canSend && draft.isNotBlank())
    val shape = RoundedCornerShape(17.dp)
    Box(
        Modifier.widthIn(max = Layout.contentWidth).fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 5.dp, bottom = 12.dp)
            .clip(shape).background(colors.surfaceContainer)
            .then(if (focused) Modifier.border(1.dp, colors.outline, shape) else Modifier),
    ) {
        Row(
            modifier = (if (animate) Modifier.animateContentSize(UiMotion.composerSize()) else Modifier)
                .padding(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicTextField(
                value = draft,
                onValueChange = onDraft,
                modifier = Modifier.weight(1f).focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = "Message" },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                maxLines = 5,
                decorationBox = { field ->
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget).padding(vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (draft.isEmpty()) {
                            Text("Write a message", Modifier.clearAndSetSemantics { }, color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge)
                        }
                        field()
                    }
                },
            )
            Box(Modifier.size(Layout.touchTarget), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp).background(
                    if (enabled) colors.primary else colors.surfaceContainerHigh,
                    RoundedCornerShape(actionRadius),
                ))
                IconAction(
                    if (streaming) Glyph.Stop else Glyph.Send,
                    if (streaming) "Stop generation" else "Send message",
                    if (streaming) onStop else onSend,
                    enabled = enabled,
                    tint = if (enabled) colors.onPrimary else colors.onSurfaceVariant,
                )
            }
        }
    }
}
