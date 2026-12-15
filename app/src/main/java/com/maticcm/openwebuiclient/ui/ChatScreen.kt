package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.ChatAttachment
import com.maticcm.openwebuiclient.core.AttachmentProgress
import com.maticcm.openwebuiclient.core.AttachmentStage
import com.maticcm.openwebuiclient.core.Citation
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.canAttachRecording
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.Role
import com.maticcm.openwebuiclient.core.ReplyRecovery
import com.maticcm.openwebuiclient.core.RunProtocol
import com.maticcm.openwebuiclient.core.ServerRuns
import com.maticcm.openwebuiclient.core.chatQueue
import com.maticcm.openwebuiclient.core.canQueueOnServer
import com.maticcm.openwebuiclient.core.PendingTurn
import androidx.compose.ui.draw.rotate
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun ChatScreen(
    state: ClientState,
    onAction: (ClientAction) -> Unit,
    onHistory: (() -> Unit)?,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val voice = LocalVoice.current
    val scrollStates = rememberSaveableStateHolder()
    val chat = state.conversation
    if (state.recordingUploadFailed) {
        val discard = { onAction(ClientAction.DismissAttachmentError) }
        InkDialog("Recording couldn’t be attached", discard, "Retry upload",
            { onAction(ClientAction.RetryRecording) }, enabled = state.canAttachRecording(),
            dismissible = false, showCancel = false) {
            Text(state.attachmentError.orEmpty(), style = MaterialTheme.typography.bodyMedium)
            Text("Your recording is still in memory. Retrying may create another copy on the server.",
                style = MaterialTheme.typography.bodySmall)
            InkButton("Discard recording", discard, filled = false, destructive = true)
        }
    }
    var revisionId by rememberSaveable(chat?.id, state.sessionGeneration, state.savedEditCount) { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable(chat?.id) { mutableStateOf<String?>(null) }
    val canEdit = !state.isTemporary && state.chatEditAllowed && chat?.supportsBranchEdits == true && !state.staleConversation &&
        voice?.recording != true && voice?.transcribing != true && (state.activeServerRuns ?: 0) == 0 && state.selectedModel != null
    if (chat != null && revisionId != null) {
        val id = checkNotNull(revisionId)
        TurnEditor(id, chat.messages.find { it.id == id }, state.isBusy, canEdit, state.notice,
            onClose = { revisionId = null },
            onSave = { text, base, role ->
                voice?.stopPlayback()
                onAction(ClientAction.EditTurn(chat.id, id, text, base, role))
            })
    }
    if (chat != null && deletingId != null) {
        val target = chat.messages.find { it.id == deletingId }
        if (target == null) {
            LaunchedEffect(deletingId) { deletingId = null }
        } else {
            InkDialog("Delete message?", { deletingId = null }, "Delete", {
                voice?.stopPlayback()
                onAction(ClientAction.DeleteMessage(chat.id, target.id))
                deletingId = null
            }, enabled = !state.isBusy, destructive = true) {
                Text("This deletes the selected message and its direct replies. Later messages are reconnected to the conversation.",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    val pendingFile = state.processingFile
    val retryAvailable = pendingFile != null && state.processingRetry(pendingFile.id) != null
    LaunchedEffect(state.captureSessionId, state.conversation?.id, pendingFile?.id, retryAvailable) {
        if (pendingFile != null && retryAvailable && state.attachmentError == null) {
            onAction(ClientAction.ResumeProcessing(pendingFile.id))
        }
    }
    val messages = state.conversation?.messages.orEmpty()
    val welcome = messages.isEmpty() && state.selectedModel != null && !state.isBusy
    var editorFocused by remember { mutableStateOf(false) }
    val editorActive = editorFocused && LocalWindowInfo.current.isWindowFocused
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val keyboardVisible by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val emptyDraft = state.draft.isBlank() && state.draftAttachments.isEmpty()
    val resting = welcome && emptyDraft && !(editorActive && keyboardVisible)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        ChatBar(state, onHistory, onAction)
        if (state.pendingUserSave && !state.isSending) {
            Column(Modifier.widthIn(max = Layout.contentWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("The server may have saved your message. Check history before trying again to avoid a duplicate.",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkButton("Check history", { onAction(ClientAction.CheckPendingUserSave) }, enabled = !state.isBusy, filled = false)
                    InkButton("Allow retry", { onAction(ClientAction.AllowPendingUserRetry) }, enabled = !state.isBusy, filled = false)
                }
            }
        }
        if ((state.activeServerRuns ?: 0) > 0 && !state.staleConversation && !state.pendingUserSave &&
            !state.isStreaming && chat?.unconfirmedReply == false) {
            Row(Modifier.widthIn(max = Layout.contentWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val runs = state.serverRuns
                var confirmStop by remember(state.sessionGeneration, runs) { mutableStateOf(false) }
                if (confirmStop && runs != null) {
                    InkDialog("Stop replies across devices?", { confirmStop = false }, "Stop replies", {
                        confirmStop = false
                        onAction(ClientAction.CancelServerRuns(runs, state.sessionGeneration))
                    }, enabled = !state.isBusy, destructive = true) {
                        Text("This stops all your running replies in this chat, including those started on other devices. Pending tool requests may also be cancelled.",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (runs != null && runs.chatId == chat.id) {
                    RunningWork(runs, state.sessionGeneration, Modifier.weight(1f))
                }
                InkButton("Refresh", { onAction(ClientAction.RefreshConversation(chat.id)) },
                    enabled = !state.isBusy, filled = false)
                InkButton("Stop", { confirmStop = true }, enabled = !state.isBusy, filled = false)
            }
        }
        if (state.staleConversation) {
            Row(Modifier.widthIn(max = Layout.contentWidth).fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val pending = chat?.unconfirmedReply == true
                var confirmReload by remember(state.sessionGeneration, chat?.id, chat?.messages?.lastOrNull()?.id) {
                    mutableStateOf(false)
                }
                val explanation = when (chat?.recovery) {
                    ReplyRecovery.LOCAL_COPY -> "Response interrupted. This reply is saved only on this device."
                    ReplyRecovery.IN_MEMORY -> "Response interrupted. Copy this reply before leaving."
                    ReplyRecovery.RESTORED -> "Recovered a partial reply from this device."
                    null -> if (pending) "Save unconfirmed. Copy this reply before reloading." else "Offline · Saved copy"
                }
                Text(explanation, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                fun reload() {
                    confirmReload = false
                    chat?.let { onAction(ClientAction.OpenConversation(it.id)) }
                }
                InkButton(if (pending) "Reload" else "Retry", {
                    if (pending) confirmReload = true else reload()
                }, enabled = !state.isBusy, filled = false)
                if (pending && confirmReload) InkDialog("Reload from server?", { confirmReload = false },
                    "Discard and reload", ::reload, enabled = !state.isBusy, destructive = true) {
                    Text("This replaces the local reply with the server’s history. Copy anything you want to keep first.",
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Box(
            Modifier.weight(1f)
                .widthIn(max = Layout.contentWidth).fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            if (welcome) {
                if (resting && state.isTemporary) {
                    Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 26.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppIcon(Glyph.Temporary, size = 32.dp)
                        Text("Temporary chat", style = MaterialTheme.typography.headlineSmall)
                        Text("This chat won’t appear in your history. Your server and model provider still receive your messages.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                } else if (resting) {
                    val firstName = state.accountName.orEmpty().trim().substringBefore(' ')
                    val greeting = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
                        in 5..11 -> "Good morning"
                        in 12..17 -> "Good afternoon"
                        else -> "Good evening"
                    }
                    Text(
                        if (firstName.isEmpty()) "Hello." else "$greeting, $firstName.",
                        Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 22.dp)
                            .semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall.copy(
                            letterSpacing = 0.sp, fontWeight = FontWeight.Normal, fontSize = 24.sp, lineHeight = 32.sp,
                        ),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (messages.isEmpty()) {
                if (state.isBusy && state.attachmentProgress == null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(Layout.gutter).semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        InkProgress()
                        Text(when {
                            state.isSending -> "Saving message"
                            state.selectedModel == null -> "Connecting to server"
                            else -> "Loading conversation"
                        },
                            style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    if (state.selectedModel == null) EmptyChat(state, onAction)
                }
            } else {
                scrollStates.SaveableStateProvider(state.conversation?.id.orEmpty()) {
                    ConversationContent(
                        state.conversation?.id, messages, state.isStreaming,
                        replyRuns = state.activeServerRuns.takeUnless { state.staleConversation },
                        reading = state.reading, busy = state.isBusy,
                        onEdit = if (canEdit) ({ revisionId = it }) else null,
                        onSelectBranch = if (state.isTemporary || state.staleConversation || state.isBusy || (state.activeServerRuns ?: 0) > 0 ||
                            voice?.recording == true || voice?.transcribing == true) null else { from, to ->
                            state.conversation?.let { chat ->
                                voice?.stopPlayback()
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                onAction(ClientAction.SelectBranch(chat.id, from, to))
                            }
                        },
                        onFork = state.conversation?.id?.takeIf {
                            !state.isTemporary && it.isNotBlank() && state.chatImportAllowed && !state.staleConversation
                        }?.let { chatId ->
                            { messageId -> onAction(ClientAction.ForkConversation(chatId, messageId)) }
                        },
                        onDelete = if (!state.isTemporary && (state.chatDeleteMessageAllowed || state.chatDeleteResponseAllowed) && chat?.supportsBranchEdits == true &&
                            !state.staleConversation && !state.pendingUserSave && !state.isBusy && !state.isStreaming && (state.activeServerRuns ?: 0) == 0 &&
                            chat.unconfirmedReply.not() && voice?.recording != true && voice?.transcribing != true) {
                            { messageId -> deletingId = messageId }
                        } else null,
                        deleteUserMessages = state.chatDeleteMessageAllowed,
                        deleteResponses = state.chatDeleteResponseAllowed,
                        onRegenerate = if (!state.isTemporary && !state.staleConversation && (state.activeServerRuns ?: 0) == 0 && state.selectedModel != null) {
                            { onAction(ClientAction.Regenerate) }
                        } else null,
                    )
                }
            }
        }
        if (!state.isTemporary && chat == null && state.alternateDrafts.isNotEmpty() && !state.pendingUserSave) {
            Row(Modifier.widthIn(max = Layout.contentWidth).fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Another draft is available", Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                InkButton("Switch draft", { onAction(ClientAction.SwitchDraft) }, filled = false,
                    enabled = !state.isBusy && voice?.recording != true && voice?.transcribing != true)
            }
        }
        if (!state.isTemporary && chat != null && (state.queuedTurns.isNotEmpty() || chat.pendingTurns.isNotEmpty() || state.isStreaming || state.canQueueOnServer())) {
            FollowUpQueue(state, onAction)
        }
        Composer(
            placeholder = if (messages.isEmpty()) "How can I help you today?" else "Send a Message",
            modelMenu = { ModelMenu(state, onAction) },
            attachmentMenu = { AttachmentMenu(state, onAction) },
            temporary = state.isTemporary, optionsSelected = !state.extensions.isEmpty,
            activeExtensions = { ActiveExtensions(state, onAction) },
            draft = state.draft,
            onDraft = { onAction(ClientAction.Draft(it)) },
            onSend = {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                if (state.reading.hideKeyboardAfterSending) {
                    keyboard?.hide()
                    focus.clearFocus()
                }
                onAction(ClientAction.Send)
            },
            onStop = { onAction(ClientAction.Stop) },
            canSend = !state.staleConversation && !state.pendingUserSave && (state.activeServerRuns ?: 0) == 0 && state.selectedModel != null && !state.isBusy && state.attachmentsSupported,
            streaming = state.isStreaming,
            animate = state.reading.animateComposer,
            focusRequester = focusRequester,
            focused = editorFocused,
            onEditorFocus = { editorFocused = it },
            canAttach = !state.isBusy && !state.pendingUserSave,
            attachments = state.draftAttachments,
            onRemove = { onAction(ClientAction.RemoveDraftAttachment(it)) },
            progress = state.attachmentProgress,
            attachmentError = state.attachmentError,
            onDismissAttachmentError = { onAction(ClientAction.DismissAttachmentError) },
            onCancelUpload = { onAction(ClientAction.CancelUpload) },
            onCheckProcessing = { onAction(ClientAction.ResumeProcessing(it)) },
            blockedByModel = !state.attachmentsSupported && (pendingFile == null || !state.canAttachFiles),
        )
        if (messages.isEmpty()) {
            WelcomeFooter(
                reserveSpace = welcome && emptyDraft,
                editorActive = editorActive,
                animate = state.reading.animateComposer && !keyboardVisible,
            ) {
                if (resting && !state.isTemporary && state.reading.starterIdeas) {
                    val recent = state.history.take(3)
                    Text(if (recent.isEmpty()) "Suggestions" else "Recent chats",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    if (recent.isEmpty()) StartingPrompts.forEach { suggestion ->
                        StartRow(suggestion.label, suggestion.icon) {
                            onAction(ClientAction.Draft(suggestion.draft))
                            focusRequester.requestFocus()
                        }
                    } else recent.forEach { entry ->
                        StartRow(entry.title, Glyph.Chat) { onAction(ClientAction.OpenConversation(entry.id)) }
                    }
                }
            }
        }
    }
}

// The parent Column measures this after the header and editor, before the
// weighted conversation area. Only measurement needs the per-frame IME insets.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeFooter(
    reserveSpace: Boolean,
    editorActive: Boolean,
    animate: Boolean,
    content: @Composable () -> Unit,
) {
    val ime = WindowInsets.ime
    val source = WindowInsets.imeAnimationSource
    val target = WindowInsets.imeAnimationTarget
    val bars = WindowInsets.navigationBars
    val fraction = animateFloatAsState(
        targetValue = if (reserveSpace) 1f else 0f,
        animationSpec = if (animate) UiMotion.composerSize() else snap(),
        label = "Welcome footer",
    )
    Column(
        Modifier.widthIn(max = Layout.contentWidth).fillMaxWidth()
            .layout { measurable, constraints ->
                val navigation = bars.getBottom(this)
                val keyboard = (ime.getBottom(this) - navigation).coerceAtLeast(0)
                val fullSpace = constraints.maxHeight + keyboard
                // Leave 3/8 above the resting editor. A popup's keyboard only
                // consumes spare area below it. Editor focus follows the IME.
                val restingTop = fullSpace * .375f
                val openHeight = (maxOf(source.getBottom(this), target.getBottom(this)) - navigation)
                    .coerceAtLeast(keyboard)
                val progress = if (editorActive && openHeight > 0) keyboard.toFloat() / openHeight else 0f
                val editorTop = restingTop + (fullSpace - openHeight - restingTop) * progress
                val height = ((constraints.maxHeight - editorTop) * fraction.value).roundToInt()
                    .coerceIn(constraints.minHeight, constraints.maxHeight)
                val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(child.width, height) { child.placeRelative(0, 0) }
            }
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 18.dp),
    ) { content() }
}

@Composable
private fun StartRow(label: String, icon: Glyph, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
        .clickable(role = SemanticRole.Button, onClick = onClick).heightIn(min = Layout.touchTarget),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        AppIcon(icon, size = 16.dp)
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ChatBar(state: ClientState, onHistory: (() -> Unit)?, onAction: (ClientAction) -> Unit) {
    val voice = LocalVoice.current
    val idle = !state.isBusy && !state.pendingUserSave && voice?.recording != true &&
        voice?.transcribing != true && voice?.call != true
    val exportChat = rememberConversationExport(state)
    val sharing = LocalChatSharing.current
    val ownerChat = state.conversation?.takeIf {
        sharing != null && state.chatSharingAllowed && !state.isTemporary && !state.staleConversation &&
            !it.unconfirmedReply && it.messages.isNotEmpty() && (state.activeServerRuns ?: 0) == 0
    }
    var showLink by remember(state.sessionGeneration, ownerChat?.id) { mutableStateOf(false) }
    if (showLink && ownerChat != null && sharing != null && idle) {
        ChatLinkSheet(sharing, ownerChat.id, state.reading) { showLink = false }
    }
    var menu by remember(state.sessionGeneration, state.conversation?.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget), verticalAlignment = Alignment.CenterVertically) {
        if (onHistory != null) IconAction(Glyph.Menu, "Conversations", onHistory,
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        val title = if (state.isTemporary) "Temporary chat" else state.conversation?.title
        if (title != null) {
            Text(title, Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            if (!state.isTemporary && (ownerChat != null || exportChat != null || state.temporaryChatAllowed)) Box {
                IconAction(Glyph.More, "Chat options", { menu = true }, enabled = idle)
                InkMenu(menu, { menu = false }) {
                    if (state.temporaryChatAllowed) MenuAction("Temporary chat", {
                        menu = false
                        onAction(ClientAction.NewTemporaryChat)
                    }, Glyph.Temporary)
                    if (ownerChat != null) MenuAction("Share chat", { menu = false; showLink = true }, Glyph.Link)
                    if (exportChat != null) MenuAction("Export chat", { menu = false; exportChat() }, Glyph.Share)
                }
            }
            if (!state.isTemporary || state.temporaryChatEnforced)
                IconAction(Glyph.Write, "New chat", { onAction(ClientAction.NewChat) }, enabled = idle)
            else IconAction(Glyph.Close, "Leave temporary chat", { onAction(ClientAction.NewChat) }, enabled = idle)
        } else if (state.temporaryChatAllowed) {
            Spacer(Modifier.weight(1f))
            IconAction(Glyph.Temporary, "Temporary chat", { onAction(ClientAction.NewTemporaryChat) }, enabled = idle)
        }
    }
}

private data class Prompt(val label: String, val draft: String, val icon: Glyph)

private val StartingPrompts = listOf(
    Prompt("Explain a difficult concept", "Explain a difficult concept with an everyday example: ", Glyph.Chat),
    Prompt("Turn notes into a draft", "Turn these notes into a clear, concise draft:\n", Glyph.Write),
    Prompt("Walk through a piece of code", "Walk me through this code step by step:\n", Glyph.Code),
)

@Composable
private fun EmptyChat(state: ClientState, onAction: (ClientAction) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (state.activeProfile == null) {
            InkButton("Connect server", { onAction(ClientAction.OpenServers) }, leading = Glyph.Server)
        } else if (state.models.isNotEmpty()) {
            var choosing by rememberSaveable { mutableStateOf(false) }
            InkButton("Choose model", { choosing = true })
            if (choosing) ModelPicker(state, { choosing = false }, { id ->
                choosing = false
                onAction(ClientAction.SelectModel(id))
            })
        } else {
            Text("No models available", style = MaterialTheme.typography.titleMedium)
            Text("Check model access with your server administrator, then refresh.",
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            InkButton("Refresh models", { onAction(ClientAction.Refresh) }, leading = Glyph.Refresh, filled = false)
        }
    }
}

@Composable
internal fun ConversationContent(
    id: String?,
    messages: List<ChatMessage>,
    streaming: Boolean,
    replyRuns: Int?,
    reading: ReadingPreferences,
    busy: Boolean,
    onRegenerate: (() -> Unit)?,
    onEdit: ((String) -> Unit)?,
    onFork: ((String) -> Unit)?,
    onDelete: ((String) -> Unit)?,
    deleteUserMessages: Boolean,
    deleteResponses: Boolean,
    onSelectBranch: ((String, String) -> Unit)?,
) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val nearTailPx = with(LocalDensity.current) { 64.dp.roundToPx() }
    val reversedMessages = messages.asReversed()
    val lastMessage = messages.last()
    var followTail by remember(id) {
        mutableStateOf(list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset <= nearTailPx)
    }
    val nearTail by remember(list, nearTailPx) {
        derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset <= nearTailPx }
    }
    LaunchedEffect(list, id) {
        snapshotFlow { nearTail to list.isScrollInProgress }.collect { (atTail, scrolling) ->
            if (scrolling) followTail = atTail
        }
    }
    // Reverse layout already keeps item zero at the bottom as its text grows.
    // Only insertion of a new tail item requires overriding the previous key.
    LaunchedEffect(lastMessage.id) {
        if (followTail && !list.isScrollInProgress) list.requestScrollToItem(0)
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            reverseLayout = true,
            contentPadding = PaddingValues(start = Layout.gutter, end = Layout.gutter, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(
                if (reading.compactSpacing) 12.dp else 22.dp, Alignment.Top,
            ),
            modifier = Modifier.fillMaxSize().semantics { isTraversalGroup = true },
        ) {
            itemsIndexed(
                reversedMessages,
                key = { _, message -> message.id },
                contentType = { _, message -> message.role },
            ) { index, message ->
                // A sibling occupies the same coordinates. Remove the old text before revealing its replacement.
                Box(Modifier.animateItem(fadeInSpec = tween(UiMotion.pressMs), placementSpec = null, fadeOutSpec = null).semantics {
                    isTraversalGroup = true
                    traversalIndex = (messages.lastIndex - index).toFloat()
                }) {
                    val edit = onEdit?.takeIf { message.attachments.isEmpty() && message.text.length <= 12_000 }
                        ?.let { start -> { start(message.id) } }
                    when (message.role) {
                        Role.USER -> Column {
                            UserReply(message.text, reading, message.attachments, showActions = true, busy = busy, onEdit = edit,
                                onFork = onFork?.let { fork -> { fork(message.id) } },
                                onDelete = onDelete?.takeIf { deleteUserMessages && (message.id != messages.first().id || message.alternatives.size > 1) }
                                    ?.let { delete -> { delete(message.id) } })
                            BranchSelector(message, onSelectBranch, Modifier.align(Alignment.End))
                            if (index == 0 && onRegenerate != null) {
                                InkButton("Retry response", onRegenerate, Modifier.align(Alignment.End),
                                    leading = Glyph.Refresh, filled = false, enabled = !busy)
                            }
                        }
                        Role.ASSISTANT -> AssistantReply(
                            message, index == 0 && (streaming || (message.serverDone == false && (replyRuns ?: 0) > 0)),
                            reading, busy, edit,
                            onRegenerate.takeIf { index == 0 },
                            onFork?.let { fork -> { fork(message.id) } }, onSelectBranch,
                            onDelete?.takeIf { deleteResponses && message.alternatives.size > 1 }
                                ?.let { delete -> { delete(message.id) } },
                            interrupted = index == 0 && message.serverDone == false && replyRuns == 0,
                        )
                    }
                }
            }
        }
        if (!nearTail) {
            IconAction(Glyph.Down, "Jump to latest", {
                followTail = true
                scope.launch { list.scrollToItem(0) }
            }, Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp)))
        }
    }
}

@Composable
internal fun UserReply(
    text: String,
    reading: ReadingPreferences,
    files: List<ChatAttachment> = emptyList(),
    showActions: Boolean = false,
    busy: Boolean = false,
    onEdit: (() -> Unit)? = null,
    onFork: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        if (showActions && (text.isNotBlank() || onFork != null)) {
            var open by remember { mutableStateOf(false) }
            val clipboard = LocalClipboard.current
            val scope = rememberCoroutineScope()
            Box {
                IconAction(Glyph.More, "Message actions", { open = true },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, iconSize = 17.dp)
                InkMenu(open, { open = false }) {
                    if (text.isNotBlank()) MenuAction("Copy message", {
                        open = false
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Message", text))) }
                    }, Glyph.Copy)
                    if (onEdit != null) MenuAction("Edit message", { open = false; onEdit() }, Glyph.Write, enabled = !busy)
                    if (onFork != null) MenuAction("Fork from here", { open = false; onFork() }, Glyph.Fork, enabled = !busy)
                    if (onDelete != null) MenuAction("Delete message", { open = false; onDelete() }, Glyph.Trash, enabled = !busy, destructive = true)
                }
            }
        }
        Surface(
            modifier = Modifier.layout { measurable, constraints ->
                val limit = if (constraints.hasBoundedWidth) {
                    if (showActions) constraints.maxWidth else (constraints.maxWidth * .87f).roundToInt().coerceAtLeast(constraints.minWidth)
                } else constraints.maxWidth
                val child = measurable.measure(constraints.copy(maxWidth = limit))
                layout(child.width, child.height) { child.placeRelative(0, 0) }
            },
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 8.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                files.forEach { FileLabel(it, Modifier.fillMaxWidth()) }
                if (text.isNotBlank()) SelectionContainer {
                    Text(text, style = MaterialTheme.typography.bodyLarge.forReading(reading))
                }
            }
        }
    }
}

@Composable
private fun RunningWork(runs: ServerRuns, generation: Long, modifier: Modifier) {
    var show by remember(generation, runs.chatId, runs.protocol) { mutableStateOf(false) }
    val tasks = runs.protocol == RunProtocol.TASKS
    val count = runs.ids.size
    val label = when {
        tasks -> if (count == 1) "1 task running" else "$count tasks running"
        count == 1 -> "Reply in progress"
        else -> "$count replies in progress"
    }
    val colors = MaterialTheme.colorScheme
    Row(modifier.heightIn(min = Layout.touchTarget)
        .clickable(role = SemanticRole.Button, onClickLabel = "Show running work") { show = true }
        .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant)
        AppIcon(Glyph.Down, color = colors.onSurfaceVariant, size = 14.dp)
    }
    if (!show) return
    val ids = remember(runs.ids) { runs.ids.sorted() }
    val close = { show = false }
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            SheetHeading(if (tasks) "Running tasks" else "Running replies", close)
            Text(label, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            LazyColumn(Modifier.heightIn(max = 420.dp).padding(vertical = 8.dp)) {
                itemsIndexed(ids, key = { _, id -> id }) { index, id ->
                    var expanded by remember(id) { mutableStateOf(false) }
                    Column(Modifier.fillMaxWidth().animateContentSize()
                        .clickable(role = SemanticRole.Button,
                            onClickLabel = if (expanded) "Hide server ID" else "Show server ID") { expanded = !expanded }
                        .padding(vertical = 6.dp)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(if (tasks) "Task ${index + 1}" else "Reply ${index + 1}",
                                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            if (!expanded) Text(id.takeLast(8), Modifier.padding(end = 8.dp),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            AppIcon(if (expanded) Glyph.Down else Glyph.Forward, color = colors.onSurfaceVariant, size = 16.dp)
                        }
                        if (expanded) Text(id, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun TurnEditor(
    id: String, original: ChatMessage?, busy: Boolean, canEdit: Boolean, notice: String?,
    onClose: () -> Unit, onSave: (String, String, Role) -> Unit,
) {
    var base by rememberSaveable(id) { mutableStateOf(original?.text.orEmpty()) }
    val role = rememberSaveable(id) { original?.role ?: Role.USER }
    var text by rememberSaveable(id) { mutableStateOf(base) }
    var attempted by rememberSaveable(id) { mutableStateOf(false) }
    val prompt = role == Role.USER
    val latest = original?.takeIf { it.role == role && it.attachments.isEmpty() }?.text
    val conflict = latest != base
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    InkDialog(
        title = if (prompt) "Edit message" else "Edit response",
        onClose = onClose,
        confirmLabel = if (latest == null) "Copy draft" else if (busy) "Saving…" else if (prompt) "Send" else "Save copy",
        onConfirm = {
            if (latest == null) {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Draft", text)))
                    onClose()
                }
            } else {
                attempted = true
                onSave(text, base, role)
            }
        },
        enabled = text.isNotBlank() && (latest == null || (canEdit && !busy && !conflict && text != base)),
        dismissible = !busy && !conflict,
        showCancel = !conflict,
    ) {
        InkField(text, { if (!busy && it.length <= 12_000) text = it },
            if (prompt) "Message" else "Response", Modifier.fillMaxWidth(), lines = 7)
        if (conflict) {
            if (latest == null) {
                Text("This message is no longer editable on this branch. Copy your draft to keep it.",
                    style = MaterialTheme.typography.bodyMedium)
                InkButton("Discard draft", onClose, filled = false, destructive = true)
            } else {
                Text("Updated on another device", style = MaterialTheme.typography.titleSmall)
                Text(latest, style = MaterialTheme.typography.bodyMedium)
                InkButton("Keep my edit", { base = latest; attempted = false }, enabled = !busy)
                InkButton("Use latest text", { base = latest; text = latest; attempted = false },
                    filled = false, enabled = !busy)
            }
            return@InkDialog
        }
        val problem = notice.takeIf { attempted && !busy }
        Text(problem ?: if (prompt) "Send as a new branch. You can return to the original message."
            else "The original response will stay available.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BranchSelector(
    message: ChatMessage,
    onSelect: ((String, String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    com.maticcm.openwebuiclient.shared.ui.BranchSelector(
        message, onSelect, MaterialTheme.typography.labelMedium, MaterialTheme.colorScheme.onSurfaceVariant, modifier,
    )
}

@Composable
private fun AssistantReply(
    message: ChatMessage,
    streaming: Boolean,
    reading: ReadingPreferences,
    busy: Boolean,
    onEdit: (() -> Unit)?,
    onRegenerate: (() -> Unit)?,
    onFork: (() -> Unit)?,
    onSelectBranch: ((String, String) -> Unit)?,
    onDelete: (() -> Unit)?,
    interrupted: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val text = message.text
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(
                when {
                    interrupted -> "Response interrupted"
                    !streaming && message.serverDone == false -> "Partial response"
                    !streaming -> message.modelId ?: "Assistant"
                    text.isNotBlank() -> "Responding"
                    message.reasoning.isNotBlank() -> "Reasoning"
                    else -> "Waiting for response"
                },
                Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
            BranchSelector(message, onSelectBranch)
        }
        if (message.reasoning.isNotBlank()) {
            DetailPanel("Model reasoning") {
                val guideColor = colors.outlineVariant
                Box(
                    Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            val strokeWidth = 2.dp.toPx()
                            drawRoundRect(
                                color = guideColor,
                                size = androidx.compose.ui.geometry.Size(strokeWidth, size.height),
                                cornerRadius = CornerRadius(strokeWidth / 2f, strokeWidth / 2f),
                            )
                        }
                        .padding(start = 12.dp),
                ) {
                    Markdown(
                        text = message.reasoning,
                        modifier = Modifier.fillMaxWidth(),
                        reading = reading,
                        streaming = streaming,
                        contentColor = colors.onSurfaceVariant,
                    )
                }
            }
        }
        if (text.isNotBlank()) Markdown(text, Modifier.fillMaxWidth(), reading, streaming)
        if (message.attachments.isNotEmpty()) ReplyFiles(message)
        if (interrupted && text.isBlank() && onRegenerate != null) {
            InkButton("Retry response", onRegenerate, enabled = !busy, filled = false)
        }
        if (streaming && text.isBlank()) {
            InkProgress()
        }
        if (streaming && LocalVoice.current?.speakingId == message.id) Row { ReadAction(message) }
        if (!streaming && text.isNotBlank()) {
            if (message.citations.isNotEmpty()) {
                DetailPanel("Sources (${message.citations.size})") {
                    SourceList(message.citations)
                }
            }
            Row {
                ReadAction(message)
                IconAction(Glyph.Copy, "Copy response", {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Response", text))) }
                }, tint = colors.onSurfaceVariant)
                Box {
                    IconAction(Glyph.More, "Response actions", { menuOpen = true }, tint = colors.onSurfaceVariant)
                    InkMenu(expanded = menuOpen, onClose = { menuOpen = false }) {
                        if (onRegenerate != null) {
                            MenuAction(
                                label = "Regenerate", enabled = !busy,
                                leading = Glyph.Refresh,
                                onClick = {
                                    menuOpen = false
                                    onRegenerate()
                                },
                            )
                        }
                        if (onEdit != null) MenuAction("Edit response", {
                            menuOpen = false
                            onEdit()
                        }, Glyph.Write, enabled = !busy)
                        if (onFork != null) MenuAction("Fork from here", {
                            menuOpen = false
                            onFork()
                        }, Glyph.Fork, enabled = !busy)
                        if (onDelete != null) MenuAction("Delete response", { menuOpen = false; onDelete() }, Glyph.Trash, enabled = !busy, destructive = true)
                        MenuAction(
                            label = "Share response",
                            leading = Glyph.Share,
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
            AppIcon(if (expanded) Glyph.Down else Glyph.Forward, color = inkAccent(), size = 15.dp)
            Text(title, Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(start = 24.dp, end = 4.dp, bottom = 8.dp)) { content() }
        }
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
private fun FollowUpQueue(state: ClientState, dispatch: (ClientAction) -> Unit) {
    val items = state.chatQueue
    val remote = state.conversation?.pendingTurns.orEmpty()
    val count = items.size + remote.size
    var removing by remember(state.sessionGeneration, state.conversation?.id) { mutableStateOf<PendingTurn?>(null) }
    val canRemove = state.chatDeleteMessageAllowed && !state.staleConversation && !state.pendingUserSave &&
        !state.isBusy && !state.isStreaming && state.conversation?.unconfirmedReply == false
    val serverQueue = state.extensions.isEmpty && state.canQueueOnServer()
    val canAdd = serverQueue || (state.isStreaming && state.draft.isNotBlank() && state.draftAttachments.isEmpty())
    var open by remember(state.sessionGeneration, state.conversation?.id) { mutableStateOf(false) }
    if (count == 0) LaunchedEffect(Unit) { open = false; removing = null }
    if (count == 0 && !canAdd) return
    val active = state.isStreaming && items.all { it.replyId == state.conversation?.messages?.lastOrNull()?.id &&
        it.modelId == state.selectedModel?.id }
    Row(Modifier.widthIn(max = Layout.contentWidth).fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (count > 0) {
            val label = when {
                remote.isNotEmpty() && items.isNotEmpty() -> "$count follow-ups"
                remote.isNotEmpty() || active -> "$count queued"
                else -> "$count paused"
            }
            InkButton(label, { open = true }, leading = Glyph.Clock, filled = false)
        }
        Spacer(Modifier.weight(1f))
        if (canAdd) InkButton(if (serverQueue) "Queue on server" else "Queue", {
            if (serverQueue) {
                val chat = checkNotNull(state.conversation)
                dispatch(ClientAction.QueueOnServer(chat.id, chat.messages.last().id, state.sessionGeneration))
            } else dispatch(ClientAction.QueueDraft)
        }, leading = Glyph.Plus, filled = false)
    }
    val target = removing
    if (target != null) {
        if (target !in remote || !canRemove) {
            LaunchedEffect(target) { removing = null }
        } else {
            InkDialog("Remove queued message?", { removing = null }, "Remove", {
                removing = null
                open = false
                dispatch(ClientAction.RemovePendingTurn(target, state.sessionGeneration))
            }, destructive = true) {
                Text(target.text.ifBlank { "Attachment" }, maxLines = 4, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium)
                Text("This affects all devices. If processing starts during removal, the server may also delete the reply.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        return
    }
    if (!open || count == 0) return
    val close = { open = false }
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            SheetHeading("Follow-ups", close)
            LazyColumn(Modifier.heightIn(max = 420.dp).padding(vertical = 8.dp)) {
                if (remote.isNotEmpty()) item {
                    Text("On the server", style = MaterialTheme.typography.labelLarge)
                }
                itemsIndexed(remote, key = { _, turn -> "remote-${turn.id}" }) { index, turn ->
                    Row(Modifier.fillMaxWidth().animateItem().heightIn(min = Layout.touchTarget),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            if (turn.text.isNotBlank() || turn.files.isEmpty()) Text(turn.text.ifBlank { "Queued message" },
                                maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            if (turn.files.isNotEmpty()) Text(turn.files.joinToString { it.name },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (canRemove) IconAction(Glyph.Trash, "Remove server follow-up ${index + 1}", { removing = turn })
                    }
                }
                if (items.isNotEmpty()) item {
                    Text("This session only", style = MaterialTheme.typography.labelLarge)
                    Text(if (active) "These send together after the reply finishes if the composer is empty."
                        else "Sending paused. Move a follow-up to the empty composer to review it.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                itemsIndexed(items, key = { _, turn -> "local-${turn.id}" }) { index, turn ->
                    Row(Modifier.fillMaxWidth().animateItem().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(turn.text, Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium)
                        IconAction(Glyph.Down, "Move follow-up ${index + 1} earlier",
                            { dispatch(ClientAction.MoveQueuedEarlier(turn.id)) }, Modifier.rotate(180f), enabled = index > 0)
                        IconAction(Glyph.Write, "Edit follow-up ${index + 1}", {
                            dispatch(ClientAction.RestoreQueued(turn.id))
                            close()
                        }, enabled = state.draft.isEmpty() && state.draftAttachments.isEmpty() && !state.pendingUserSave)
                        IconAction(Glyph.Trash, "Remove follow-up ${index + 1}", { dispatch(ClientAction.RemoveQueued(turn.id)) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Composer(
    placeholder: String,
    draft: String,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    canSend: Boolean,
    streaming: Boolean,
    animate: Boolean,
    focusRequester: FocusRequester,
    focused: Boolean,
    onEditorFocus: (Boolean) -> Unit,
    modelMenu: @Composable () -> Unit,
    attachmentMenu: @Composable () -> Unit,
    temporary: Boolean,
    optionsSelected: Boolean,
    activeExtensions: @Composable () -> Unit,
    canAttach: Boolean,
    attachments: List<ChatAttachment>,
    onRemove: (String) -> Unit,
    progress: AttachmentProgress?,
    attachmentError: String?,
    onDismissAttachmentError: () -> Unit,
    onCancelUpload: () -> Unit,
    onCheckProcessing: (String) -> Unit,
    blockedByModel: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val enabled = streaming || (canSend && (draft.isNotBlank() || attachments.isNotEmpty()))
    val shape = RoundedCornerShape(24.dp)
    val dark = colors.background.luminance() < .5f
    Box(
        Modifier.widthIn(max = Layout.contentWidth).fillMaxWidth()
            .padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 12.dp)
            .shadow(if (dark) 0.dp else 2.dp, shape)
            .clip(shape).background(if (dark) colors.surfaceContainerLow else colors.surface)
            .border(1.dp, if (focused) colors.outline else colors.outlineVariant, shape),
    ) {
        Column(
            modifier = (if (animate) Modifier.animateContentSize(UiMotion.composerSize()) else Modifier)
                .padding(horizontal = 2.dp),
        ) {
            if (!temporary) activeExtensions()
            if (attachments.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 4.dp, top = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    attachments.filterNot { it.id == progress?.fileId }.forEach { file ->
                        Row(Modifier.background(colors.surfaceContainerHigh, RoundedCornerShape(8.dp)).padding(start = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (file.processing && canAttach && !blockedByModel) {
                                IconAction(Glyph.Refresh, "Check processing for ${file.name}", { onCheckProcessing(file.id) })
                            }
                            FileLabel(file, Modifier.widthIn(max = 168.dp))
                            IconAction(Glyph.Close, "Remove ${file.name}", { onRemove(file.id) }, enabled = canAttach)
                        }
                    }
                }
            }
            if (progress != null || attachmentError != null || blockedByModel) {
                val stage = if (progress?.stage == AttachmentStage.PROCESSING) "Processing" else "Uploading"
                Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            progress != null -> "$stage ${progress.name}"
                            attachmentError != null -> attachmentError
                            else -> "Remove the attachments or choose a model that supports them."
                        },
                        Modifier.weight(1f).padding(vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (attachmentError != null && progress == null) colors.error else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (progress != null) IconAction(Glyph.Close,
                        if (progress.fileId == null) "Cancel upload" else "Remove ${progress.name} from draft", onCancelUpload)
                    else if (attachmentError != null) IconAction(Glyph.Close, "Dismiss attachment error", onDismissAttachmentError)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                BasicTextField(
                    value = draft,
                    onValueChange = onDraft,
                    modifier = Modifier.weight(1f).padding(horizontal = 14.dp).focusRequester(focusRequester)
                        .onFocusChanged { onEditorFocus(it.isFocused) }
                        .semantics { contentDescription = "Message" },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface, fontSize = 15.sp),
                    cursorBrush = SolidColor(colors.primary),
                    maxLines = 5,
                    decorationBox = { field ->
                        Box(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(top = 9.dp, bottom = 3.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (draft.isEmpty()) {
                                Text(placeholder, Modifier.clearAndSetSemantics { }, color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp))
                            }
                            field()
                        }
                    },
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                VoiceToolbar(draft.isBlank() && attachments.isEmpty() && !streaming, canSend,
                    attachmentMenu, modelMenu, temporary = temporary, optionsSelected = optionsSelected) {
                    SendAction(enabled, streaming, animate, onSend, onStop)
                }
            }
        }
    }
}

@Composable
private fun SendAction(
    enabled: Boolean,
    streaming: Boolean,
    animate: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val actionRadius = animateDpAsState(
        targetValue = if (streaming) 9.dp else 18.dp,
        animationSpec = if (animate) UiMotion.actionShape() else snap(),
        label = "Composer action shape",
    )
    val fill = if (enabled) colors.primary else colors.surfaceContainerHigh
    Box(Modifier.size(Layout.touchTarget), contentAlignment = Alignment.Center) {
        Box(Modifier.size(32.dp).drawBehind {
            drawRoundRect(fill, cornerRadius = CornerRadius(actionRadius.value.toPx()))
        })
        IconAction(
            if (streaming) Glyph.Stop else Glyph.Send,
            if (streaming) "Stop generation" else "Send message",
            if (streaming) onStop else onSend,
            enabled = enabled,
            tint = if (enabled) colors.onPrimary else colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun FileLabel(file: ChatAttachment, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(if (file.isImage) Glyph.Image else Glyph.File, color = colors.onSurfaceVariant, size = 17.dp)
        Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
