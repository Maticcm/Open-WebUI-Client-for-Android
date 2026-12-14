package com.maticcm.openwebuiclient.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*
import java.util.Calendar

@Composable
private fun rememberHistoryCutoffs(visible: Boolean): HistoryCutoffs {
    var cutoffs by remember { mutableStateOf(localBoundaries()) }
    val context = LocalContext.current
    if (visible) LifecycleResumeEffect(context) {
        cutoffs = localBoundaries()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                cutoffs = localBoundaries()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onPauseOrDispose { context.unregisterReceiver(receiver) }
    }
    return cutoffs
}

internal fun localBoundaries(now: Calendar = Calendar.getInstance()): HistoryCutoffs {
    val clock = (now.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    fun daysBack(days: Int): Long {
        clock.add(Calendar.DATE, -days)
        return clock.timeInMillis / 1000
    }
    return HistoryCutoffs(daysBack(0), daysBack(1), daysBack(6), daysBack(23))
}

private fun HistoryPeriod.label() = when (this) {
    HistoryPeriod.TODAY -> "Today"
    HistoryPeriod.YESTERDAY -> "Yesterday"
    HistoryPeriod.WEEK -> "Previous 7 days"
    HistoryPeriod.MONTH -> "Previous 30 days"
    HistoryPeriod.OLDER -> "Older"
    HistoryPeriod.UNKNOWN -> "Chats"
}

@Composable
internal fun HistoryPanel(
    state: ClientState,
    onAction: (ClientAction) -> Unit,
    onClose: (() -> Unit)?,
    visible: Boolean = true,
) {
    var historyQuery by rememberSaveable { mutableStateOf("") }
    var archiveQuery by rememberSaveable { mutableStateOf("") }
    var showArchive by rememberSaveable { mutableStateOf(false) }
    var requestedArchive by remember { mutableStateOf(false) }
    var delete by rememberSaveable { mutableStateOf<String?>(null) }
    var rename by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    val historyScroll = rememberLazyListState()
    val archiveScroll = rememberLazyListState()
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val compactHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() < 480.dp }
    val density = LocalDensity.current
    val rowHeight = if (state.reading.compactSpacing && density.fontScale <= 1.15f) 40.dp else Layout.touchTarget
    val ime = WindowInsets.ime
    var searching by remember { mutableStateOf(false) }
    val editing by remember(ime, density, visible) {
        derivedStateOf { visible && searching && ime.getBottom(density) > 0 }
    }
    val query = if (showArchive) archiveQuery else historyQuery
    val entries = if (showArchive) state.archivedHistory.orEmpty() else state.history
    var toggled by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var parent by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by rememberSaveable { mutableStateOf<String?>(null) }
    var byName by rememberSaveable { mutableStateOf(false) }
    val cutoffs = rememberHistoryCutoffs(visible)
    val folders = state.folders
    val alphabetical = byName && !showArchive
    val large = entries.size + folders.size > 500
    val dataset = remember(entries, folders, cutoffs, alphabetical) { Any() }
    val ready = key(dataset) {
        if (large) produceState<HistoryIndex?>(null) {
            value = withContext(Dispatchers.Default) {
                HistoryIndex(entries, folders, cutoffs, alphabetical).also {
                    it.groups()
                    it.tree
                }
            }
        }.value else remember { HistoryIndex(entries, folders, cutoffs, alphabetical) }
    }
    val index = ready ?: remember(cutoffs) { HistoryIndex(emptyList(), emptyList(), cutoffs) }
    val groups = index.groups()
    val expanded = remember(index, toggled) {
        val overrides = toggled.toSet()
        state.folders.filter { it.isExpanded != (it.id in overrides) }.mapTo(mutableSetOf()) { it.id }
    }
    val tree = remember(index, expanded) { index.visibleFolders(expanded) }
    val flat = showArchive || query.isNotBlank()
    val matches = key(index, flat, query) {
        when {
            !flat -> emptyList()
            large -> produceState<List<ConversationSummary>?>(null) {
                value = withContext(Dispatchers.Default) { index.search(query) }
            }.value
            else -> remember { index.search(query) }
        }
    }
    val searchScroll = rememberLazyListState()
    var lastFilter by rememberSaveable { mutableStateOf(query) }
    LaunchedEffect(query, showArchive) {
        if (lastFilter != query) searchScroll.requestScrollToItem(0)
        lastFilter = query
    }
    val service = LocalConversationSearch.current
    var refreshRevision by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var showProgress by remember { mutableStateOf(false) }
    LaunchedEffect(refreshing, state.isBusy) {
        if (refreshing && state.isBusy) {
            kotlinx.coroutines.delay(220)
            showProgress = true
        } else {
            showProgress = false
            refreshing = false
        }
    }
    val term = query.trim()
    val remote = remember(service, term, showArchive, entries, refreshRevision) {
        if (service != null && !showArchive && term.isNotEmpty())
            ConversationMatches(service, term) else null
    }
    val results = key(remote) { remote?.state?.collectAsState()?.value ?: SearchResults() }
    // Keep the last hits on screen during the exit animation, but cancel page requests.
    LaunchedEffect(remote, visible) {
        if (visible && remote != null && !remote.state.value.started) remote.next()
    }
    val additional = remember(results.page, matches, byName) {
        results.additionalChats(matches.orEmpty(), byName)
    }
    BackHandler(enabled = visible && (showArchive || onClose != null || searching) && query.isNotEmpty()) {
        focus.clearFocus()
        if (showArchive) archiveQuery = "" else historyQuery = ""
    }
    val returnToHistory = {
        focus.clearFocus()
        showArchive = false
    }
    val openArchive = {
        focus.clearFocus()
        requestedArchive = false
        showArchive = true
    }
    BackHandler(enabled = visible && showArchive && query.isEmpty(), onBack = returnToHistory)
    LaunchedEffect(visible, showArchive, state.isBusy) {
        if (visible && showArchive && !state.isBusy && !requestedArchive) {
            requestedArchive = true
            onAction(ClientAction.LoadArchivedHistory)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
        if (showArchive && (!editing || !compactHeight)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconAction(Glyph.Back, "Back to conversations", returnToHistory)
                Text(
                    "Archived", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    maxLines = if (density.fontScale > 1.3f) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showProgress) RefreshIndicator()
                else IconAction(Glyph.Refresh, "Refresh archive", {
                    refreshing = true
                    onAction(ClientAction.LoadArchivedHistory)
                },
                    enabled = !state.isBusy, tint = colors.onSurfaceVariant, iconSize = 19.dp)
                if (onClose != null) IconAction(Glyph.Menu, "Close conversations", onClose, tint = colors.onSurfaceVariant, iconSize = 19.dp)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            InkField(
                query,
                { if (showArchive) archiveQuery = it else historyQuery = it },
                if (showArchive) "Search archive" else "Search chats",
                Modifier.weight(1f).onFocusChanged { searching = it.hasFocus }, search = true,
            )
            if (!showArchive && showProgress) RefreshIndicator()
            else if (!showArchive) HistoryOptions(
                byName, { byName = it }, state.isBusy, openArchive,
                {
                    refreshing = true
                    if (term.isNotEmpty()) refreshRevision++
                    onAction(ClientAction.RefreshHistory)
                },
                { onAction(ClientAction.MarkAllRead) },
                if (state.workspacePrompts) ({ onAction(ClientAction.OpenPrompts) }) else null,
                if (state.foldersEnabled) ({ parent = null; creating = true }) else null,
            )
            if (!showArchive && onClose != null) {
                IconAction(Glyph.Menu, "Close conversations", onClose, tint = colors.onSurfaceVariant, iconSize = 19.dp)
            }
        }
        val openChat: (String) -> Unit = { onAction(ClientAction.OpenConversation(it)) }
        val renameChat: (ConversationSummary) -> Unit = { entry ->
            onAction(ClientAction.ClearTitleSuggestion)
            rename = entry.id
            title = entry.title
        }
        fun LazyListScope.chatRows(chats: List<ConversationSummary>, depth: Int = 0) {
            items(chats, key = { "chat:" + it.id }, contentType = { "chat" }) { entry ->
                HistoryRow(entry, rowHeight, state.conversation?.id == entry.id, !state.isBusy, onAction, openChat,
                    renameChat, { delete = it },
                    state.chatImportAllowed && !(state.staleConversation && state.conversation?.id == entry.id),
                    if (state.foldersEnabled && state.folders.isNotEmpty() && !showArchive) ({ moving = entry.id }) else null,
                    Modifier.animateItem().padding(start = (depth.coerceAtMost(4) * 14).dp))
            }
        }
        LazyColumn(
            state = when {
                query.isNotBlank() -> searchScroll
                showArchive -> archiveScroll
                else -> historyScroll
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            if (!showArchive && state.foldersEnabled && query.isBlank()) {
                tree.forEach { node ->
                    val folder = node.folder
                    val open = folder.id in expanded
                    item("folder:" + folder.id, contentType = "folder") {
                        FolderRow(node, open, rowHeight, Modifier.animateItem(), toggle = {
                            toggled = if (folder.id in toggled) toggled - folder.id else toggled + folder.id
                        }, add = { parent = folder.id; creating = true })
                    }
                    if (open) {
                        val children = index.chatsIn(folder.id)
                        if (children.isEmpty() && state.folders.none { it.parentId == folder.id }) {
                            item("empty:" + folder.id) {
                                Text("No chats yet", Modifier.animateItem().padding(start = 40.dp, bottom = 10.dp),
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        chatRows(children, node.depth + 1)
                    }
                }
            }
            if (showArchive && state.archivedHistory == null) {
                item("archive-loading") {
                    if (state.isBusy) InkProgress(Modifier.padding(12.dp))
                    else InkButton("Retry archive", { onAction(ClientAction.LoadArchivedHistory) },
                        leading = Glyph.Refresh, filled = false)
                }
            } else if (ready == null || matches == null) {
                item("index-loading") { InkProgress(Modifier.padding(12.dp)) }
            } else if (remote != null) {
                if (matches.isNotEmpty()) {
                    item("titles") { HistorySection("Chats") }
                    chatRows(matches)
                }
                if (additional.isNotEmpty()) {
                    item("in-messages") { HistorySection("In messages") }
                    items(additional, key = { "chat:" + it.id }, contentType = { "match" }) { entry ->
                        MessageMatch(entry, remote,
                            selected = state.conversation?.id == entry.id, enabled = !state.isBusy,
                            onOpen = openChat)
                    }
                }
                val noHits = matches.isEmpty() && additional.isEmpty()
                if (noHits || results.loading || results.failure != null || results.page.nextPage != null) {
                    item("server-status") {
                        SearchStatus(remote, results, noHits)
                    }
                }
            } else if (entries.isEmpty() || (flat && matches.isEmpty())) {
                item("empty-history") {
                    Text(when {
                        query.isNotBlank() -> "No matching conversations."
                        showArchive -> "No archived conversations."
                        state.isBusy -> "Loading conversations…"
                        else -> "Your conversations will appear here."
                    }, Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            } else if (flat) {
                if (query.isNotBlank()) item("results") { HistorySection("Search results") }
                chatRows(matches)
            } else {
                if (index.pinned.isNotEmpty()) item("pins") { HistorySection("Pinned") }
                chatRows(index.pinned)
                groups.forEach { (period, entries) ->
                    item("period:" + period.name) { HistorySection(if (byName) "Chats" else period.label()) }
                    chatRows(entries)
                }
            }
        }
        if (!editing) {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                var servers by remember { mutableStateOf(false) }
                if (servers) ServerSelector(state, { servers = false }) {
                    servers = false
                    onAction(it)
                }
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).heightIn(min = Layout.touchTarget)
                        .clickable(enabled = !state.isBusy, role = Role.Button, onClickLabel = "Switch server") {
                            servers = true
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(26.dp).background(colors.surfaceContainerHigh, RoundedCornerShape(50)),
                        contentAlignment = Alignment.Center) {
                        val name = state.accountName.orEmpty().trim()
                        val initial = if (name.isBlank()) "" else name.take(name.offsetByCodePoints(0, 1))
                        Text(initial.uppercase(), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    Text(state.accountName ?: "Choose a server", Modifier.weight(1f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
                IconAction(Glyph.Settings, "Settings", { onAction(ClientAction.OpenSettings) }, iconSize = 19.dp)
                if (!showArchive) {
                    val dark = colors.surface.luminance() < 0.5f
                    val buttonColor = if (dark) Color.White else Color.Black
                    val iconColor = if (dark) Color.Black else Color.White
                    val interaction = remember { MutableInteractionSource() }
                    val down by interaction.collectIsPressedAsState()
                    val scale = animateFloatAsState(if (down) .92f else 1f, UiMotion.settle(), label = "New chat press")
                    Box(
                        Modifier.size(Layout.touchTarget).graphicsLayer { alpha = if (state.isBusy) 0.45f else 1f }
                            .clip(RoundedCornerShape(50))
                            .clickable(interactionSource = interaction, indication = LocalIndication.current,
                                enabled = !state.isBusy, role = Role.Button, onClickLabel = "New Chat") {
                                onAction(ClientAction.NewChat)
                            }.semantics { contentDescription = "New Chat" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(40.dp).graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        }.background(buttonColor, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                            AppIcon(Glyph.ChatPlus, color = iconColor, size = 22.dp)
                        }
                    }
                }
            }
        }
    }
    if (creating) {
        var name by rememberSaveable { mutableStateOf("") }
        InkDialog(if (parent == null) "New folder" else "New subfolder", { creating = false }, "Create", {
            onAction(ClientAction.CreateFolder(name.trim(), parent))
            creating = false
        }, enabled = name.isNotBlank() && !state.isBusy) {
            InkField(name, { name = it.take(100) }, "Folder name", Modifier.fillMaxWidth())
        }
    }
    entries.find { it.id == moving }?.let { chat ->
        MoveSheet(chat, index, { moving = null }) { destination ->
            moving = null
            onAction(ClientAction.MoveToFolder(chat.id, destination))
        }
    }
    if (delete != null) {
        InkDialog("Delete this conversation?", { delete = null }, "Delete conversation", {
            delete?.let { onAction(ClientAction.DeleteConversation(it)) }
            delete = null
        }, destructive = true) {
            Text("This deletes the conversation from your Open WebUI server.", style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (rename != null) {
        val suggestion = state.titleSuggestion?.takeIf { it.chatId == rename }
        LaunchedEffect(suggestion) { suggestion?.title?.let { title = it } }
        InkDialog("Rename conversation", {
            rename = null
            onAction(ClientAction.ClearTitleSuggestion)
        }, "Save name", {
            rename?.let { onAction(ClientAction.RenameConversation(it, title)) }
            rename = null
            onAction(ClientAction.ClearTitleSuggestion)
        }, enabled = title.isNotBlank() && !state.isBusy, dismissible = !state.isBusy) {
            InkField(title, { if (!state.isBusy) title = it.take(100) }, "Conversation name", Modifier.fillMaxWidth(), readOnly = state.isBusy)
            suggestion?.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            InkButton(if (state.isBusy) "Generating…" else "Generate title", {
                rename?.let { onAction(ClientAction.SuggestConversationTitle(it)) }
            }, enabled = !state.isBusy, filled = false)
        }
    }
}

@Composable
private fun HistorySection(label: String) {
    Text(label, Modifier.padding(start = 12.dp, top = 9.dp, bottom = 3.dp).semantics { heading() },
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun FolderRow(node: HistoryIndex.Node, open: Boolean, rowHeight: Dp, modifier: Modifier, toggle: () -> Unit, add: () -> Unit) {
    val rotation = animateFloatAsState(if (open) 90f else 0f, UiMotion.settle(), label = "Expand folder")
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().padding(start = (14 * node.depth.coerceAtMost(4)).dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
            .clickable(role = Role.Button, onClick = toggle)
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .heightIn(min = rowHeight).padding(start = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(Glyph.Folder, size = 16.dp)
            Text(node.folder.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium)
            AppIcon(Glyph.Forward, Modifier.padding(end = if (open) 0.dp else 17.dp).graphicsLayer { rotationZ = rotation.value }, colors.onSurfaceVariant, 14.dp)
        }
        if (open) IconAction(Glyph.Plus, "New subfolder in " + node.folder.name, add, Modifier.height(rowHeight), tint = colors.onSurfaceVariant)

    }
}

@Composable
private fun HistoryRow(
    entry: ConversationSummary, rowHeight: Dp, selected: Boolean, enabled: Boolean,
    onAction: (ClientAction) -> Unit, onOpen: (String) -> Unit,
    onRename: (ConversationSummary) -> Unit, onDelete: (String) -> Unit,
    canClone: Boolean, onMove: (() -> Unit)?, modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var menuOpen by remember(entry.id) { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val focused by interactions.collectIsFocusedAsState()
    val unread = !selected && entry.isUnread(null)
    val activity = when {
        entry.pendingApproval -> "Waiting for approval"
        entry.generating -> "Generating response"
        else -> null
    }
    val opacity = animateFloatAsState(when {
        pressed -> .15f
        selected -> .08f
        hovered || focused -> .06f
        else -> 0f
    }, UiMotion.settle(), label = "Conversation highlight")
    Box(modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
        .drawBehind {
            drawRect(colors.onSurface.copy(alpha = opacity.value))
        }
        .hoverable(interactions)
        .semantics {
            this.selected = selected
            if (activity != null || unread) {
                stateDescription = listOfNotNull(activity, "Unread".takeIf { unread }).joinToString(", ")
            }
        }
        .combinedClickable(
            interactionSource = interactions, indication = null, enabled = enabled,
            role = Role.Button, onLongClickLabel = "Conversation actions",
            onLongClick = { menuOpen = true }, onClick = { onOpen(entry.id) },
        ).heightIn(min = rowHeight).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
            if (entry.pinned) {
                AppIcon(Glyph.Pin, size = 16.dp, color = colors.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
            }
            Text(entry.title.ifBlank { "Untitled chat" }, Modifier.weight(1f), maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                fontWeight = when {
                    unread -> FontWeight.SemiBold
                    selected -> FontWeight.Medium
                    else -> FontWeight.Normal
                })
            if (activity != null) AppIcon(if (entry.pendingApproval) Glyph.Clock else Glyph.Wave,
                Modifier.padding(start = 8.dp), color = colors.onSurfaceVariant, size = 16.dp)
            if (unread) Box(Modifier.padding(start = 8.dp).size(6.dp).background(colors.onSurface, RoundedCornerShape(50)))
    }
    HistoryActions(entry, enabled, canClone, onAction, { onRename(entry) }, { onDelete(entry.id) }, onMove,
        open = menuOpen, close = { menuOpen = false })
    }
}

@Composable
private fun MoveSheet(entry: ConversationSummary, index: HistoryIndex, dismiss: () -> Unit, move: (String?) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    InkSheet(dismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            SheetHeading("Move to folder", dismiss)
            if (entry.pinned) Text("Moving to a folder unpins this chat.", style = MaterialTheme.typography.bodySmall)
            if (index.tree.size > 6) InkField(query, { query = it }, "Search folders", search = true)
            val choices = index.tree.filter { it.folder.name.contains(query.trim(), true) }
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (query.isBlank()) item {
                    MenuAction("All chats", { move(null) }, Glyph.Chat, selected = entry.folderId == null,
                        enabled = entry.folderId != null)
                }
                items(choices, key = { it.folder.id }) { node ->
                    val folder = node.folder
                    MenuAction(folder.name, { move(folder.id) }, Glyph.Folder, index.foldersById[folder.parentId]?.name,
                        selected = entry.folderId == folder.id, enabled = entry.folderId != folder.id)
                }
                if (choices.isEmpty()) item { Text("No matching folders.", Modifier.padding(12.dp)) }
            }
        }
    }
}

@Composable
private fun HistoryActions(
    entry: ConversationSummary,
    enabled: Boolean,
    canClone: Boolean,
    onAction: (ClientAction) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: (() -> Unit)?,
    open: Boolean,
    close: () -> Unit,
) {
        InkMenu(expanded = open, onClose = close) {
            if (!entry.archived) {
                MenuAction(if (entry.pinned) "Unpin" else "Pin", {
                    close()
                    onAction(ClientAction.SetConversationPinned(entry.id, !entry.pinned))
                }, leading = Glyph.Pin, enabled = enabled)
            }
            if (canClone) MenuAction("Clone", {
                close()
                onAction(ClientAction.CloneConversation(entry.id))
            }, Glyph.Copy, enabled = enabled)
            if (onMove != null) MenuAction("Move to folder", {
                close()
                onMove()
            }, Glyph.Folder, enabled = enabled)
            MenuAction("Rename", {
                close()
                onRename()
            }, leading = Glyph.Write, enabled = enabled)
            if (!entry.archived) MenuAction("Mark as unread", {
                close()
                onAction(ClientAction.MarkUnread(entry.id))
            }, Glyph.Unread, enabled = enabled)
            MenuAction(if (entry.archived) "Restore to history" else "Archive", {
                close()
                onAction(ClientAction.SetConversationArchived(entry.id, !entry.archived))
            }, leading = if (entry.archived) Glyph.Unarchive else Glyph.Archive,
                enabled = enabled)
            MenuAction("Delete", {
                close()
                onDelete()
            }, leading = Glyph.Trash, enabled = enabled, destructive = true)
        }
}

@Composable
private fun RefreshIndicator() {
    Box(Modifier.size(Layout.touchTarget), contentAlignment = Alignment.Center) {
        InkProgress(Modifier.semantics {
            contentDescription = "Refreshing chats"
            liveRegion = LiveRegionMode.Polite
        })
    }
}

@Composable
private fun HistoryOptions(
    byName: Boolean,
    change: (Boolean) -> Unit,
    busy: Boolean,
    archive: () -> Unit,
    refresh: () -> Unit,
    readAll: () -> Unit,
    prompts: (() -> Unit)?,
    create: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(Glyph.Sort, "History options", { open = true }, tint = MaterialTheme.colorScheme.onSurfaceVariant, iconSize = 19.dp)
        InkMenu(open, { open = false }) {
            if (create != null) MenuAction("New folder", { open = false; create() }, Glyph.Folder, enabled = !busy)
            if (prompts != null) MenuAction("Workspace prompts", { open = false; prompts() }, Glyph.File, enabled = !busy)
            MenuAction("Mark all as read", { open = false; readAll() }, Glyph.Check, enabled = !busy)
            MenuAction("Archived chats", { open = false; archive() }, Glyph.Archive, enabled = !busy)
            MenuAction("Refresh chats", { open = false; refresh() }, Glyph.Refresh, enabled = !busy)
            Hairline()
            MenuAction("Last activity", { change(false); open = false }, Glyph.Clock, selected = !byName)
            MenuAction("Title", { change(true); open = false }, Glyph.Sort, selected = byName)
        }
    }
}
