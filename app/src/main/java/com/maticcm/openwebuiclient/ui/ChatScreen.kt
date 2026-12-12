package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ChatMessage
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
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onHistory != null) IconAction(Glyph.Menu, "Conversations", onHistory)
        else Box(Modifier.padding(start = 12.dp)) { BrandMark(30.dp) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.clip(MaterialTheme.shapes.medium)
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
                    style = MaterialTheme.typography.titleMedium,
                )
                AppIcon(Glyph.Down, color = colors.onSurfaceVariant, size = 15.dp)
            }
        }
        IconAction(Glyph.Plus, "New chat", onNew)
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
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BrandMark(50.dp)
                Spacer(Modifier.height(4.dp))
                val hasModel = state.selectedModel != null
                Text(
                    if (hasModel) "Where should\nwe start?" else "Start a conversation",
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.displaySmall,
                )
                Text(
                    when {
                        state.activeProfile == null -> "Connect your Open WebUI server first."
                        !hasModel -> "Choose an available model to send a message."
                        else -> "Start with a question or pick an idea below."
                    },
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (hasModel && state.reading.starterIdeas && state.draft.isBlank()) {
                    Spacer(Modifier.height(7.dp))
                    StartingPrompts.forEach { suggestion ->
                        Surface(
                            onClick = { onSuggestion(suggestion.draft) },
                            modifier = Modifier.fillMaxWidth(),
                            color = colors.surface,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Row(
                                Modifier.heightIn(min = 48.dp).padding(horizontal = 13.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AppIcon(suggestion.icon, size = 18.dp, color = colors.primary)
                                Text(suggestion.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                                AppIcon(Glyph.ArrowUpRight, size = 16.dp, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (state.activeProfile == null) {
                    Surface(
                        onClick = { onAction(ClientAction.OpenServers) },
                        color = colors.primary,
                        contentColor = colors.onPrimary,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Connect server", Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
                    }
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
    val hasTitle = !title.isNullOrBlank()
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
                        TextButton(onRegenerate, Modifier.align(Alignment.End)) { Text("Retry response") }
                    }
                }
                Role.ASSISTANT -> AssistantReply(
                    message.text, streaming && index == messages.lastIndex,
                    reading,
                    onRegenerate.takeIf { index == messages.lastIndex },
                )
            }
        }
    }
}

@Composable
private fun UserReply(text: String, reading: ReadingPreferences) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            modifier = Modifier.widthIn(max = maxWidth * .87f),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.medium,
        ) {
            SelectionContainer {
                Text(text, Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                    style = MaterialTheme.typography.bodyLarge.forReading(reading, applyTypeface = false))
            }
        }
    }
}

@Composable
private fun AssistantReply(text: String, streaming: Boolean, reading: ReadingPreferences, onRegenerate: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BrandMark(25.dp)
            Text(
                if (streaming) "Generating response" else "Assistant",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (text.isNotBlank()) Markdown(text, Modifier.fillMaxWidth(), reading)
        if (streaming && text.isBlank()) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        }
        if (!streaming && text.isNotBlank()) {
            Row {
                IconAction(Glyph.Copy, "Copy response", {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Response", text))) }
                }, tint = colors.onSurfaceVariant)
                Box {
                    IconAction(Glyph.More, "Response actions", { menuOpen = true }, tint = colors.onSurfaceVariant)
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (onRegenerate != null) {
                            DropdownMenuItem(
                                text = { Text("Regenerate") },
                                leadingIcon = { AppIcon(Glyph.Refresh) },
                                onClick = {
                                    menuOpen = false
                                    onRegenerate()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Share response") },
                            leadingIcon = { AppIcon(Glyph.Share) },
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
    var focused by remember { mutableStateOf(false) }
    val enabled = streaming || (canSend && draft.isNotBlank())
    Surface(
        modifier = Modifier.widthIn(max = Layout.contentWidth).fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)
            .border(1.dp, if (focused) colors.primary else colors.outlineVariant, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
    ) {
        Row(
            modifier = (if (animate) Modifier.animateContentSize() else Modifier)
                .padding(start = 15.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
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
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (draft.isEmpty()) {
                            Text("Message", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                        }
                        field()
                    }
                },
            )
            Box(Modifier.size(Layout.touchTarget), contentAlignment = Alignment.Center) {
                Surface(
                    modifier = Modifier.size(39.dp),
                    shape = CircleShape,
                    color = if (enabled) colors.primary else colors.surfaceContainerHigh,
                    contentColor = if (enabled) colors.onPrimary else colors.onSurfaceVariant,
                ) {}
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
