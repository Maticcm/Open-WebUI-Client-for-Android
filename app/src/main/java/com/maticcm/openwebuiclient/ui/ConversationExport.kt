package com.maticcm.openwebuiclient.ui

import android.content.ContentResolver
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LocalChatExportCheck = staticCompositionLocalOf<suspend (ClientState) -> Boolean> { { false } }

internal fun ClientState.canExportTranscript(): Boolean = chatExportAllowed && !isTemporary && !isBusy && !isStreaming && !isSending &&
    !staleConversation && !pendingUserSave && (activeServerRuns ?: 0) == 0 &&
    conversation?.let { it.messages.isNotEmpty() && !it.unconfirmedReply } == true

/** Register at screen scope so dismissing the menu cannot discard the picker result. */
@Composable
internal fun rememberConversationExport(state: ClientState): (() -> Unit)? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val checkAccess = LocalChatExportCheck.current
    val current by rememberUpdatedState(state)
    var choosing by remember(state.sessionGeneration, state.conversation?.id) { mutableStateOf(false) }
    // Never serialize the chat into saved instance state. A recreated picker must fail closed.
    var pending by remember { mutableStateOf<ClientState?>(null) }
    fun report(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    suspend fun permitted(snapshot: ClientState): Boolean = checkAccess(snapshot) &&
        current.sessionGeneration == snapshot.sessionGeneration && current.activeProfile == snapshot.activeProfile &&
        current.conversation == snapshot.conversation && current.canExportTranscript()

    fun finish(format: ChatExportFormat, uri: Uri?) {
        val snapshot = pending
        if (uri == null) {
            pending = null
            return
        }
        scope.launch(Dispatchers.Main.immediate) {
            try {
                if (uri.scheme != ContentResolver.SCHEME_CONTENT || snapshot == null || !permitted(snapshot)) {
                    report("Export cancelled. Reopen the chat and check your access.")
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    val stream = checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                    stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                        ensureActive()
                        checkNotNull(snapshot.conversation).writeTranscript(writer, format)
                    }
                }
                report("Chat exported")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                report("Couldn’t save the chat. Check your connection and file access.")
            } finally {
                pending = null
            }
        }
    }

    val markdown = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ChatExportFormat.MARKDOWN.mediaType)
    ) { finish(ChatExportFormat.MARKDOWN, it) }
    val text = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ChatExportFormat.TEXT.mediaType)
    ) { finish(ChatExportFormat.TEXT, it) }
    fun choose(format: ChatExportFormat) {
        choosing = false
        if (pending != null || !state.canExportTranscript()) return
        pending = state
        scope.launch(Dispatchers.Main.immediate) {
            try {
                if (!permitted(state)) {
                    pending = null
                    report("Export isn’t available for this chat.")
                    return@launch
                }
                val picker = if (format == ChatExportFormat.MARKDOWN) markdown else text
                picker.launch(checkNotNull(state.conversation).exportName(format))
            } catch (cancelled: CancellationException) {
                pending = null
                throw cancelled
            } catch (_: Exception) {
                pending = null
                report("Couldn’t start export. Check your connection and try again.")
            }
        }
    }
    if (!state.canExportTranscript() || pending != null) return null
    if (choosing) ConversationExportSheet({ choosing = false }, ::choose)
    return { choosing = true }
}

@Composable
internal fun ConversationExportSheet(close: () -> Unit, choose: (ChatExportFormat) -> Unit) {
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SheetHeading("Export chat", close)
            Text("Save the current branch without attachments or reasoning.",
                modifier = Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            MenuAction("Markdown", { choose(ChatExportFormat.MARKDOWN) }, Glyph.Code, "Formatted transcript · .md")
            MenuAction("Plain text", { choose(ChatExportFormat.TEXT) }, Glyph.File, "Open WebUI transcript · .txt")
        }
    }
}
