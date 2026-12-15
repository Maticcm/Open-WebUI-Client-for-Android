package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val LocalServerFiles = staticCompositionLocalOf<ServerFiles?> { null }

@Composable
private fun ServerFile.description(): String {
    val type = when (attachment.contentType.substringBefore(';').lowercase()) {
        "text/plain" -> "Plain text"
        "text/markdown" -> "Markdown"
        "text/csv" -> "CSV spreadsheet"
        "application/pdf" -> "PDF document"
        else -> name.substringAfterLast('.', "").takeIf {
            it.length in 1..10 && it.all(Char::isLetterOrDigit)
        }?.uppercase() ?: "File"
    }
    val size = bytes?.let { android.text.format.Formatter.formatShortFileSize(LocalContext.current, it) }
    return listOfNotNull(type, size).joinToString(" · ")
}

@Composable
internal fun ReplyFiles(message: ChatMessage) {
    val service = LocalServerFiles.current ?: return
    var selected by remember(service, message.id) { mutableStateOf<String?>(null) }
    message.attachments.distinctBy { it.id }.forEach { attachment ->
        val image = attachment.isImage || attachment.outputMedia == OutputMedia.IMAGE
        MenuAction(attachment.name, { selected = attachment.id }, if (image) Glyph.Image else Glyph.File)
    }
    val id = selected ?: return
    if (message.attachments.none { it.id == id }) return
    InkSheet({ selected = null }) {
        var result by remember(id) { mutableStateOf<ServerFile?>(null) }
        var failed by remember(id) { mutableStateOf(false) }
        var attempt by remember(id) { mutableIntStateOf(0) }
        LaunchedEffect(service, id, attempt) {
            failed = false
            try {
                result = service.detail(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            val file = result
            SheetHeading(file?.name ?: "File", maxLines = 2) { selected = null }
            when {
                failed -> MenuAction("File unavailable. Try again", { attempt++ }, Glyph.Refresh)
                file == null -> FileHint("Checking access…")
                else -> {
                    if (file.attachment.isImage && service.canDownload) ServerImagePreview(service, file)
                    FileHint(file.description())
                    if (service.canDownload) FileTransferActions(service, file)
                }
            }
        }
    }
}

@Composable
internal fun ServerFileSheet(files: ServerFiles, state: ClientState, dispatch: (ClientAction) -> Unit, close: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<ServerFile?>(null) }
    val current = selected
    if (current != null) {
        FileDetails(files, current, state, back = { changed ->
            if (changed) revision++
            selected = null
        }, attach = {
            dispatch(ClientAction.ReuseFile(state.sessionGeneration, state.conversation?.id, current))
            close()
        })
        return
    }
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            SheetHeading("My files", close)
            Row(verticalAlignment = Alignment.CenterVertically) {
                InkField(query, { query = it.take(255) }, "Search files", Modifier.weight(1f),
                    placeholder = "Search files", search = true)
                IconAction(Glyph.Refresh, "Refresh files", { revision++ })
            }
            key(query.trim(), revision) {
                var entries by remember { mutableStateOf(emptyList<ServerFile>()) }
                var offset by remember { mutableIntStateOf(0) }
                var more by remember { mutableStateOf(false) }
                var loading by remember { mutableStateOf(true) }
                var failed by remember { mutableStateOf(false) }
                LaunchedEffect(offset) {
                    loading = true
                    if (query.isNotBlank() && offset == 0) delay(300)
                    try {
                        val page = files.search(query, offset)
                        entries = (entries + page).distinctBy { it.id }
                        more = page.size == ServerFiles.PAGE
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        loading = false
                    }
                }
                val context = LocalContext.current
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 164.dp)) {
                    items(entries, key = { it.id }) { row ->
                        val subtitle = when {
                            row.failed -> "Processing failed"
                            row.attachment.processing -> "Processing…"
                            else -> row.bytes?.let { android.text.format.Formatter.formatShortFileSize(context, it) }
                        }
                        MenuAction(row.name, { selected = row }, if (row.attachment.isImage) Glyph.Image else Glyph.File,
                            subtitle = subtitle)
                    }
                    item {
                        when {
                            failed -> MenuAction("Couldn’t load files. Try again", { revision++ }, Glyph.Refresh)
                            loading -> FileHint("Loading files…")
                            more -> MenuAction("Load more files", { offset += ServerFiles.PAGE }, Glyph.Down)
                            entries.isEmpty() -> FileHint(if (query.isBlank()) "No uploaded files yet." else "No matching files.")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileHint(text: String) {
    Text(text, Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun FileDetails(files: ServerFiles, file: ServerFile, state: ClientState, back: (Boolean) -> Unit, attach: () -> Unit) {
    var deleting by remember { mutableStateOf<Boolean?>(null) }
    val attached = state.draftAttachments.any { it.id == file.id }
    val ready = !file.failed && !file.attachment.processing
    InkSheet({ back(false) }) {
        var preview by remember(file.id) { mutableStateOf<String?>(null) }
        var failed by remember(file.id) { mutableStateOf(false) }
        var attempt by remember(file.id) { mutableIntStateOf(0) }
        LaunchedEffect(files, file.id, attempt) {
            if (ready && !file.attachment.isImage) {
                failed = false
                try {
                    preview = files.text(file.id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed = true
                }
            }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            SheetHeading(file.name, maxLines = 2) { back(false) }
            val content = preview
            when {
                !ready -> FileHint(if (file.failed) "Processing failed." else "Still processing. Refresh the list to check again.")
                file.attachment.isImage -> {
                    if (files.canDownload) ServerImagePreview(files, file)
                    FileHint(file.description())
                }
                failed -> MenuAction("Couldn’t load preview. Try again", { attempt++ }, Glyph.Refresh)
                content == null -> FileHint("Loading preview…")
                content.isBlank() -> FileHint("No extracted text available.")
                else -> {
                    val parts = remember(content) { previewSections(content) }
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                        items(parts) { part ->
                            SelectionContainer { Text(part, style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
            }
            MenuAction(if (attached) "Already attached" else "Attach to message", attach, Glyph.Attach,
                enabled = state.canReuse(file))
            if (files.canDownload) FileTransferActions(files, file)
            MenuAction("Rename", { deleting = false }, Glyph.Write, enabled = !attached)
            MenuAction("Delete from server", { deleting = true }, Glyph.Trash, enabled = !attached, destructive = true)
        }
    }
    deleting?.let { delete ->
        var name by remember { mutableStateOf(file.name) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        InkDialog(if (delete) "Delete file?" else "Rename file", { deleting = null },
            if (delete) "Delete" else "Save", {
                if (!busy) {
                    busy = true
                    scope.launch {
                        try {
                            if (delete) files.delete(file.id) else files.rename(file.id, name)
                            back(true)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            busy = false
                            error = true
                        }
                    }
                }
            }, enabled = !busy && !attached && (delete || (ServerFiles.validName(name) && name.trim() != file.name)),
            destructive = delete, dismissible = !busy) {
            if (delete) Text("This permanently removes “${file.name}” from the server. Chats that use it may lose access.")
            else InkField(name, { name = it }, "Filename", readOnly = busy)
            if (error) Text("Couldn’t confirm the change. Refresh your files before trying again.",
                color = MaterialTheme.colorScheme.error)
        }
    }
}
