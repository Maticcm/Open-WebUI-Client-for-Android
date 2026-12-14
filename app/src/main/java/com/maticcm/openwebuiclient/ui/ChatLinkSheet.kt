package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import android.os.PersistableBundle
import com.maticcm.openwebuiclient.data.network.normalizeCitationUrl
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import android.content.ClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalChatSharing = staticCompositionLocalOf<ChatSharing?> { null }

internal fun chatLinkClip(url: String): ClipData = ClipData.newPlainText("Chat link", url).apply {
    description.extras = PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
}

private enum class LinkAction { LOAD, PUBLISH, ACCESS, REVOKE, COPY, OPEN }

private val LinkAudience.label get() = when (this) {
    LinkAudience.RESTRICTED -> "Restricted"
    LinkAudience.MEMBERS -> "Everyone on this server"
    LinkAudience.ANYONE -> "Anyone with the link"
    LinkAudience.CUSTOM -> "Specific people or groups"
}

@Composable
internal fun ChatLinkSheet(service: ChatSharing, id: String, reading: ReadingPreferences, close: () -> Unit) = key(service, id) {
    var preview by remember { mutableStateOf<Conversation?>(null) }
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<ChatLink?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<LinkAction?>(null) }
    var target by remember { mutableStateOf(LinkAudience.RESTRICTED) }

    fun run(action: LinkAction) {
        if (busy) return
        val expected = snapshot
        busy = true
        feedback = null
        confirm = null
        scope.launch {
            try {
                snapshot = when (action) {
                    LinkAction.LOAD -> service.read(id)
                    LinkAction.PUBLISH -> service.publish(checkNotNull(expected))
                    LinkAction.REVOKE -> service.revoke(checkNotNull(expected))
                    LinkAction.ACCESS -> service.access(checkNotNull(expected), target)
                    LinkAction.OPEN -> {
                        preview = service.open(checkNotNull(expected), ::normalizeCitationUrl)
                        expected
                    }
                    LinkAction.COPY -> {
                        val fresh = service.read(id)
                        if (fresh != expected) throw ApiException(409, "Link changed")
                        clipboard.setPrimaryClip(chatLinkClip(checkNotNull(fresh.link)))
                        feedback = "Link copied"
                        fresh
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                snapshot = null
                feedback = when ((error as? ApiException)?.status) {
                    403 -> "Only the owner can manage this link. Check your sharing permissions."
                    409 -> "Sharing changed. Refresh to see the latest access."
                    else -> "Couldn’t confirm the link status. Refresh before trying again."
                }
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { run(LinkAction.LOAD) }
    val current = snapshot
    val colors = MaterialTheme.colorScheme
    val opened = preview
    InkSheet({ if (opened != null) preview = null else close() }) {
        if (opened != null) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(.85f)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    IconAction(Glyph.Back, "Back to sharing", { preview = null })
                    Text("Shared conversation", Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                    IconAction(Glyph.Close, "Close sharing", close)
                }
                if (opened.messages.isEmpty()) Text("No messages in this snapshot.", Modifier.padding(18.dp))
                else CompositionLocalProvider(LocalVoice provides null) {
                    ConversationContent(opened.id, opened.messages, streaming = false, replyRuns = null,
                        reading = reading, busy = false, onRegenerate = null, onEdit = null,
                        onFork = null, onDelete = null, deleteUserMessages = false,
                        deleteResponses = false, onSelectBranch = null)
                }
            }
            return@InkSheet
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Box(Modifier.fillMaxWidth()) {
                SheetHeading("Share chat", close)
                if (busy) InkProgress(Modifier.align(androidx.compose.ui.Alignment.CenterEnd).padding(end = 54.dp))
            }
            feedback?.takeIf { current == null }?.let {
                Text(it, Modifier.padding(8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            if (current == null) {
                if (!busy) MenuAction("Refresh", { run(LinkAction.LOAD) }, Glyph.Refresh)
            } else if (current.link == null) {
                Text("Create a snapshot on your server. It can include other branches, files and reasoning. Later messages stay out until you update it.",
                    Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                if (current.canPublish && current.audience == LinkAudience.RESTRICTED) {
                    MenuAction("Create restricted link", { run(LinkAction.PUBLISH) }, Glyph.Link,
                        "Choose who can read it after creation", enabled = !busy)
                } else Text("Review sharing permissions in Open WebUI before creating a link.", Modifier.padding(8.dp))
            } else {
                MenuAction(feedback ?: "Copy link", { run(LinkAction.COPY) },
                    if (feedback == null) Glyph.Copy else Glyph.Check, enabled = !busy)
                MenuAction("Open shared link", { run(LinkAction.OPEN) }, Glyph.Chat, enabled = !busy)
                Text("Who can read", Modifier.padding(start = 10.dp, top = 14.dp, bottom = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                if (current.choices.isEmpty()) {
                    Text(current.audience.label + " · Manage access in Open WebUI", Modifier.padding(10.dp))
                } else for (choice in current.choices + current.audience) {
                    MenuAction(choice.label, {
                        if (choice != current.audience) {
                            target = choice
                            confirm = LinkAction.ACCESS
                        }
                    }, selected = choice == current.audience, enabled = !busy)
                }
                Spacer(Modifier.height(8.dp))
                if (current.canPublish) MenuAction("Update snapshot", { confirm = LinkAction.PUBLISH }, Glyph.Refresh, enabled = !busy)
                MenuAction("Revoke link", { confirm = LinkAction.REVOKE }, Glyph.Trash, enabled = !busy, destructive = true)
            }
        }
    }
    confirm?.let { action ->
        val title = when (action) {
            LinkAction.PUBLISH -> "Update snapshot?"
            LinkAction.REVOKE -> "Revoke link?"
            else -> "Change access?"
        }
        val detail = when (action) {
            LinkAction.PUBLISH -> "The current audience will see the latest conversation, including other branches and any attached files."
            LinkAction.REVOKE -> "The shared copy and its access grants will be removed. Your original conversation stays."
            else -> when (target) {
                LinkAudience.ANYONE -> "Anyone with this link can read the snapshot and its files without signing in."
                LinkAudience.MEMBERS -> "Everyone signed in to this server can read the snapshot and its files."
                else -> "Remove link access for other readers on this server."
            }
        }
        InkDialog(title, { confirm = null }, if (action == LinkAction.REVOKE) "Revoke" else "Confirm",
            { run(action) }, destructive = action == LinkAction.REVOKE) {
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
