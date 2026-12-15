@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.maticcm.openwebuiclient.core.ChatAttachment
import com.maticcm.openwebuiclient.core.AttachmentInput
import com.maticcm.openwebuiclient.core.MaxDraftAttachments
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.canReuse
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ServerFile
import com.maticcm.openwebuiclient.core.ServerFiles
import com.maticcm.openwebuiclient.core.previewSections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.UIKit.*

@Composable
internal fun DraftFiles(files: List<ChatAttachment>, enabled: Boolean, remove: (String) -> Unit) {
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(files, key = { it.id }) { file ->
            Row(Modifier.background(Ink.current.copy(alpha = .07f), RoundedCornerShape(14.dp))
                .padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                SystemGlyph(if (file.isImage) "photo" else "doc", Ink.current, 17)
                Label(file.name, 15, modifier = Modifier.padding(start = 8.dp).widthIn(max = 176.dp), lines = 2)
                Box(Modifier.size(44.dp).semantics { contentDescription = "Remove ${file.name}" }
                    .clickable(enabled = enabled, role = Role.Button) { remove(file.id) },
                    contentAlignment = Alignment.Center) {
                    SystemGlyph("xmark.circle.fill", Ink.current.copy(alpha = .58f), 18)
                }
            }
        }
    }
}

@Composable
internal fun FilePanel(files: ServerFiles, state: ClientState, attach: (ServerFile) -> Boolean,
                       upload: suspend (AttachmentInput, (String) -> Unit) -> Unit,
                       back: (() -> Unit)?, close: () -> Unit) {
    val host = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var selection by remember { mutableStateOf<ServerFile?>(null) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val selected = selection
    SideEffect { host.modalInPresentation = busy }
    fun change(file: ServerFile, name: String?) {
        if (busy || file != selection) return
        if (name != null && !ServerFiles.validName(name)) {
            notice = "Choose a filename without slashes or control characters."
            return
        }
        busy = true
        notice = null
        scope.launch {
            try {
                if (name == null) files.delete(file.id) else files.rename(file.id, name)
                revision++
                selection = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notice = "Couldn’t confirm the change. Refresh your files before trying again."
            } finally {
                busy = false
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (back != null || selected != null) Control(Symbol.FileBack, !busy) {
                host.view.endEditing(true)
                notice = null
                if (selected == null) back?.invoke() else selection = null
            }
            Label(selected?.name ?: "My files", if (selected == null) 23 else 17,
                strong = true, modifier = Modifier.weight(1f), lines = 2)
            if (selected == null) Control(Symbol.FileRefresh, !busy) { revision++ }
            else Control(Symbol.FileActions, !busy) {
                host.fileActions(selected) { change(selected, it) }
            }
            Control(Symbol.Close, !busy, close)
        }
        if (selected == null) {
            SearchField(query, "Search files") { query = it.take(255) }
            if (state.canAttachFiles) UploadFromFiles(
                remaining = MaxDraftAttachments - state.draftAttachments.size, upload = upload,
                photos = state.canAttachImages,
                onBusy = { busy = it }, refresh = { revision++ }, close = close,
            )
        }
        key(files, query.trim(), revision) {
            val scroll = rememberLazyListState()
            var offset by remember { mutableIntStateOf(0) }
            var loading by remember { mutableStateOf(true) }
            var failed by remember { mutableStateOf(false) }
            var more by remember { mutableStateOf(false) }
            var rows by remember { mutableStateOf(emptyList<ServerFile>()) }
            LaunchedEffect(offset) {
                loading = true
                try {
                    if (offset == 0 && query.isNotBlank()) delay(300)
                    val page = files.search(query, offset)
                    rows = (rows + page).distinctBy { it.id }
                    more = page.size == ServerFiles.PAGE
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed = true
                } finally {
                    loading = false
                }
            }
            if (selected == null) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = scroll) {
                    items(rows, key = { it.id }) { row ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = !busy, role = Role.Button) {
                            host.view.endEditing(true)
                            selection = row
                        }.heightIn(min = 54.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SystemGlyph(if (row.attachment.isImage) "photo" else "doc", Ink.current, 20)
                            Label(row.name, 16, lines = 2, modifier = Modifier.weight(1f))
                            SystemGlyph("chevron.right", Ink.current.copy(alpha = .45f), 13)
                        }
                    }
                    item {
                        when {
                            failed -> Action("Couldn’t load files. Retry") { revision++ }
                            loading -> Label("Loading files…", secondary = true, modifier = Modifier.padding(12.dp))
                            more -> Action("Load more files") { offset += ServerFiles.PAGE }
                            rows.isEmpty() -> Label(if (query.isBlank()) "No uploaded files yet." else "No matching files.",
                                secondary = true, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
        if (selected != null) {
            var preview by remember(selected) { mutableStateOf<List<String>?>(null) }
            var error by remember(selected) { mutableStateOf(false) }
            var attempt by remember(selected) { mutableIntStateOf(0) }
            LaunchedEffect(selected, attempt) {
                error = false
                try {
                    preview = if (selected.attachment.isImage) emptyList() else {
                        val text = files.text(selected.id)
                        withContext(Dispatchers.Default) { previewSections(text) }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = true
                }
            }
            if (busy) Label("Saving changes…", 15, secondary = true, modifier = Modifier.padding(10.dp))
            notice?.let { Label(it, 15, modifier = Modifier.padding(10.dp)) }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(10.dp)) {
                when {
                    error -> item { Action("Couldn’t load preview. Retry") { attempt++ } }
                    preview == null -> item { Label("Loading preview…", secondary = true) }
                    preview.isNullOrEmpty() -> item { Label("No extracted text available.", secondary = true) }
                    else -> items(preview.orEmpty()) { part -> SelectionContainer { Label(part) } }
                }
            }
            if (state.canAttachFiles) {
                val attached = state.draftAttachments.any { it.id == selected.id }
                Action(when {
                    attached -> "Already attached"
                    selected.failed -> "Processing failed"
                    selected.attachment.processing -> "Still processing"
                    !state.canReuse(selected) -> "Cannot attach this file"
                    else -> "Attach to message"
                }, Modifier.fillMaxWidth().padding(bottom = 10.dp), enabled = !busy && state.canReuse(selected),
                    filled = true) {
                    if (attach(selected)) close() else notice = "Reopen My files for the current conversation."
                }
            }
        }
    }
}

private fun UIViewController.fileActions(file: ServerFile, commit: (String?) -> Unit) {
    if (presentedViewController != null) return
    view.endEditing(true)
    val menu = UIAlertController.alertControllerWithTitle(null, null, UIAlertControllerStyleActionSheet)
    menu.addAction(UIAlertAction.actionWithTitle("Rename", UIAlertActionStyleDefault) {
        editFile(file, false, commit)
    })
    menu.addAction(UIAlertAction.actionWithTitle("Delete from Server", UIAlertActionStyleDestructive) {
        editFile(file, true, commit)
    })
    menu.addAction(UIAlertAction.actionWithTitle("Cancel", UIAlertActionStyleCancel, null))
    menu.popoverPresentationController?.let { popover ->
        popover.sourceView = view
        popover.sourceRect = view.bounds.useContents { CGRectMake(size.width - 104.0, 12.0, 44.0, 44.0) }
    }
    presentViewController(menu, !UIAccessibilityIsReduceMotionEnabled(), null)
}

private fun UIViewController.editFile(file: ServerFile, delete: Boolean, commit: (String?) -> Unit) {
    val dialog = UIAlertController.alertControllerWithTitle(if (delete) "Delete file?" else "Rename file",
        if (delete) "“${file.name}” will be permanently removed from the server. Chats that use it may lose access." else null,
        UIAlertControllerStyleAlert)
    dialog.addAction(UIAlertAction.actionWithTitle("Cancel", UIAlertActionStyleCancel, null))
    if (delete) {
        dialog.addAction(UIAlertAction.actionWithTitle("Delete", UIAlertActionStyleDestructive) { commit(null) })
    } else {
        dialog.addTextFieldWithConfigurationHandler { field ->
            field?.text = file.name
            field?.placeholder = "Filename"
            field?.clearButtonMode = UITextFieldViewMode.UITextFieldViewModeWhileEditing
        }
        val field = dialog.textFields?.firstOrNull() as? UITextField
        dialog.addAction(UIAlertAction.actionWithTitle("Save", UIAlertActionStyleDefault) {
            val name = field?.text?.trim()
            if (name != null && name != file.name) commit(name)
        })
    }
    presentViewController(dialog, !UIAccessibilityIsReduceMotionEnabled(), null)
}
