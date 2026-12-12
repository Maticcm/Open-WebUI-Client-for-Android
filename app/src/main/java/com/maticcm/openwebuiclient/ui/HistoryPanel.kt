package com.maticcm.openwebuiclient.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*
import java.util.Calendar

private fun localBoundaries(): HistoryCutoffs {
    val clock = Calendar.getInstance().apply {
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
    val cutoffs = remember(visible) { localBoundaries() }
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
    val searchScroll = key(query, showArchive) { rememberLazyListState() }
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

    Column(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
        if (!editing || !compactHeight) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = Layout.touchTarget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showArchive) IconAction(Glyph.Back, "Back to conversations", returnToHistory)
                else Box(Modifier.width(38.dp), contentAlignment = Alignment.Center) { BrandMark(26.dp) }
                Text(
                    if (showArchive) "Archived" else "Open WebUI Client",
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (compactHeight && !showArchive) {
                    IconAction(Glyph.Write, "New Chat", { onAction(ClientAction.NewChat) }, enabled = !state.isBusy)
                    SortHistory(byName) { byName = it }
                    IconAction(Glyph.Archive, "Archived chats", openArchive, enabled = !state.isBusy)
                }
                if (onClose != null) IconAction(Glyph.Menu, "Close conversations", onClose, tint = colors.onSurfaceVariant)
            }
        }
        if (!showArchive && !compactHeight) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                MenuActionInRow("New Chat", Glyph.Write, !state.isBusy) { onAction(ClientAction.NewChat) }
                SortHistory(byName) { byName = it }
            }
        }
        InkField(
            query,
            { if (showArchive) archiveQuery = it else historyQuery = it },
            if (showArchive) "Search archive" else "Search chats",
            Modifier.fillMaxWidth().onFocusChanged { searching = it.hasFocus }, search = true,
        )
        val openChat: (String) -> Unit = { onAction(ClientAction.OpenConversation(it)) }
        val renameChat: (ConversationSummary) -> Unit = { entry ->
            rename = entry.id
            title = entry.title
        }
        fun LazyListScope.chatRows(chats: List<ConversationSummary>, depth: Int = 0) {
            items(chats, key = { "chat:" + it.id }, contentType = { "chat" }) { entry ->
                HistoryRow(entry, state.conversation?.id == entry.id, !state.isBusy, onAction, openChat,
                    renameChat, { delete = it },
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
                item("folders") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HistorySection("Folders")
                        Spacer(Modifier.weight(1f))
                        IconAction(Glyph.Plus, "New folder", { parent = null; creating = true },
                            enabled = !state.isBusy, tint = colors.onSurfaceVariant)
                    }
                }
                tree.forEach { node ->
                    val folder = node.folder
                    val open = folder.id in expanded
                    item("folder:" + folder.id, contentType = "folder") {
                        FolderRow(node, open, Modifier.animateItem(), toggle = {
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
        if (!showArchive && !compactHeight && !editing) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !state.isBusy, role = Role.Button, onClick = openArchive)
                    .heightIn(min = Layout.touchTarget).padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppIcon(Glyph.Archive, color = colors.onSurfaceVariant, size = 18.dp)
                Text("Archived chats", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                AppIcon(Glyph.Forward, color = colors.onSurfaceVariant, size = 14.dp)
            }
        }
        if (!editing) {
            Hairline()
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                var accountMenu by remember { mutableStateOf(false) }
                var servers by remember { mutableStateOf(false) }
                if (servers) ServerSelector(state, { servers = false }) {
                    servers = false
                    onAction(it)
                }
                Box(Modifier.weight(1f)) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).heightIn(min = Layout.touchTarget)
                            .clickable(role = Role.Button, onClickLabel = "Account menu") { accountMenu = true }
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
                        Column(Modifier.weight(1f)) {
                            Text(state.accountName ?: "Choose a server", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium)
                            state.activeProfile?.let { profile ->
                                Text(profile.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        AppIcon(Glyph.Down, size = 14.dp, color = colors.onSurfaceVariant)
                    }
                    InkMenu(accountMenu, { accountMenu = false }) {
                        MenuAction("Settings", {
                            accountMenu = false
                            onAction(ClientAction.OpenSettings)
                        }, Glyph.Settings)
                        MenuAction(if (state.profiles.size > 1) "Switch server" else "Manage servers", {
                            accountMenu = false
                            if (state.profiles.size > 1) servers = true else onAction(ClientAction.OpenServers)
                        }, Glyph.Server, state.activeProfile?.name, enabled = !state.isBusy)
                    }
                }
                IconAction(Glyph.Settings, "Settings", { onAction(ClientAction.OpenSettings) })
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
        InkDialog("Rename conversation", { rename = null }, "Save name", {
            rename?.let { onAction(ClientAction.RenameConversation(it, title)) }
            rename = null
        }, enabled = title.isNotBlank()) {
            InkField(title, { title = it.take(100) }, "Conversation name", Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun HistorySection(label: String) {
    Text(label, Modifier.padding(start = 12.dp, top = 10.dp, bottom = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RowScope.MenuActionInRow(label: String, icon: Glyph, enabled: Boolean, click: () -> Unit) {
    Box(Modifier.weight(1f)) { MenuAction(label, click, icon, enabled = enabled) }
}

@Composable
private fun FolderRow(node: HistoryIndex.Node, open: Boolean, modifier: Modifier, toggle: () -> Unit, add: () -> Unit) {
    val rotation = animateFloatAsState(if (open) 90f else 0f, UiMotion.settle(), label = "Expand folder")
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().padding(start = (14 * node.depth.coerceAtMost(4)).dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
            .clickable(role = Role.Button, onClick = toggle)
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .heightIn(min = Layout.touchTarget).padding(start = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(Glyph.Folder, size = 18.dp)
            Text(node.folder.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium)
            AppIcon(Glyph.Forward, Modifier.graphicsLayer { rotationZ = rotation.value }, colors.onSurfaceVariant, 14.dp)
        }
        if (open) IconAction(Glyph.Plus, "New subfolder in " + node.folder.name, add, tint = colors.onSurfaceVariant)
        else Spacer(Modifier.width(Layout.touchTarget))
    }
}

@Composable
private fun HistoryRow(
    entry: ConversationSummary, selected: Boolean, enabled: Boolean,
    onAction: (ClientAction) -> Unit, onOpen: (String) -> Unit,
    onRename: (ConversationSummary) -> Unit, onDelete: (String) -> Unit,
    onMove: (() -> Unit)?, modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val focused by interactions.collectIsFocusedAsState()
    val opacity = animateFloatAsState(when {
        pressed -> .15f
        selected -> .095f
        hovered || focused -> .06f
        else -> 0f
    }, UiMotion.settle(), label = "Conversation highlight")
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
        .drawBehind {
            drawRect(colors.onSurface.copy(alpha = opacity.value))
            if (selected) {
                val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) 3.dp.toPx() else size.width - 3.dp.toPx()
                drawLine(colors.onSurface, androidx.compose.ui.geometry.Offset(x, center.y - 8.dp.toPx()),
                    androidx.compose.ui.geometry.Offset(x, center.y + 8.dp.toPx()), 2.dp.toPx(),
                    androidx.compose.ui.graphics.StrokeCap.Round)
            }
        },
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).hoverable(interactions)
            .selectable(selected, interactions, null, enabled, Role.Button) { onOpen(entry.id) }
            .heightIn(min = Layout.touchTarget).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (entry.pinned) AppIcon(Glyph.Pin, size = 16.dp, color = colors.onSurfaceVariant)
            Text(entry.title.ifBlank { "Untitled chat" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
        }
        HistoryActions(entry, enabled, onAction, { onRename(entry) }, { onDelete(entry.id) }, onMove)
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
    onAction: (ClientAction) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(Glyph.More, "Actions for ${entry.title.ifBlank { "Untitled chat" }}", { open = true }, enabled = enabled,
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        InkMenu(expanded = open, onClose = { open = false }) {
            if (!entry.archived) {
                MenuAction(if (entry.pinned) "Unpin" else "Pin", {
                    open = false
                    onAction(ClientAction.SetConversationPinned(entry.id, !entry.pinned))
                }, leading = Glyph.Pin, enabled = enabled)
            }
            if (onMove != null) MenuAction("Move to folder", {
                open = false
                onMove()
            }, Glyph.Folder, enabled = enabled)
            MenuAction("Rename", {
                open = false
                onRename()
            }, leading = Glyph.Write, enabled = enabled)
            MenuAction(if (entry.archived) "Restore to history" else "Archive", {
                open = false
                onAction(ClientAction.SetConversationArchived(entry.id, !entry.archived))
            }, leading = if (entry.archived) Glyph.Unarchive else Glyph.Archive,
                enabled = enabled)
            MenuAction("Delete", {
                open = false
                onDelete()
            }, leading = Glyph.Trash, enabled = enabled, destructive = true)
        }
    }
}

@Composable
private fun SortHistory(byName: Boolean, change: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(Glyph.Sort, "Sort conversations", { open = true }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        InkMenu(open, { open = false }) {
            MenuAction("Last activity", { change(false); open = false }, selected = !byName)
            MenuAction("Title", { change(true); open = false }, selected = byName)
        }
    }
}
