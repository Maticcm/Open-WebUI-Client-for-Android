package com.maticcm.openwebuiclient.ui

import android.content.ClipData
import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.ByteArrayOutputStream
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val LocalPromptEditor = staticCompositionLocalOf<MutableStateFlow<PromptEditing?>?> { null }
internal val LocalPromptLibrary = staticCompositionLocalOf<PromptLibrary?> { null }

internal fun ApiException.promptError() = when {
    offline -> "Offline. Reconnect to load prompts."
    status == 409 -> "This prompt changed elsewhere. Reopen it before making changes."
    status == 400 -> "Check the prompt fields and choose a unique command."
    status == 403 -> "You don’t have access to these prompts."
    status == 404 -> "This resource is unavailable."
    else -> "Couldn’t load prompts."
}

@Composable
internal fun PromptScreen(back: () -> Unit) {
    val library = LocalPromptLibrary.current
    var query by rememberSaveable { mutableStateOf("") }
    var view by rememberSaveable { mutableStateOf(PromptView.ALL) }
    var order by rememberSaveable { mutableStateOf(PromptOrder.UPDATED) }
    var tag by rememberSaveable { mutableStateOf("") }
    var ascending by rememberSaveable { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    val editor = LocalPromptEditor.current ?: remember { MutableStateFlow<PromptEditing?>(null) }
    val editing = editor.collectAsState().value
    var revision by remember { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val filter = PromptFilter(query.trim(), tag, view, order, ascending)
    val color = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var importAllowed by remember(library) { mutableStateOf(false) }
    var imported by remember { mutableStateOf<List<PromptDraft>?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var completed by remember { mutableIntStateOf(0) }
    var result by remember(library) { mutableStateOf<String?>(null) }
    var acknowledging by remember { mutableStateOf(false) }
    val journal = remember(context) { PromptImportJournal(context) }
    val recoveryOwner = library?.importRecoveryOwner
    LaunchedEffect(library) {
        recoveryOwner?.let { owner ->
            withContext(Dispatchers.IO) { journal.read(owner) }?.let { pending ->
                result = if (pending.confirmed == pending.total)
                    "A previous import was interrupted. All ${pending.total} prompts were confirmed. Check Workspace."
                else "A previous import was interrupted. ${pending.confirmed} of ${pending.total} prompts were confirmed. Another prompt may also have been created. Check Workspace before retrying."
            }
        }
        importAllowed = try { library?.canImport() == true } catch (_: ApiException) { false }
    }
    fun acknowledgeImport() {
        if (acknowledging) return
        acknowledging = true
        scope.launch {
            val cleared = recoveryOwner == null || withContext(Dispatchers.IO) { journal.clear(recoveryOwner) }
            if (cleared) result = null
            else result = "Could not clear the recovery notice. Check device storage and try again."
            acknowledging = false
        }
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && uri.scheme == "content") scope.launch {
            try {
                val contents = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                    input.use { stream ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val count = stream.read(buffer)
                            if (count < 0) break
                            if (output.size() + count > 16 * 1024 * 1024) throw IllegalArgumentException("The file exceeds 16 MB.")
                            output.write(buffer, 0, count)
                        }
                        output.toString(Charsets.UTF_8.name())
                    }
                }
                imported = parsePromptImport(contents)
            } catch (failure: IllegalArgumentException) {
                importError = failure.message ?: "This file cannot be imported."
            } catch (_: IOException) {
                importError = "The selected file could not be read."
            } catch (_: SecurityException) {
                importError = "Android could not access the selected file."
            }
        }
    }
    importError?.let { message ->
        InkDialog("Could not import prompts", { importError = null }, "OK", { importError = null }) { Text(message) }
    }
    result?.let { message ->
        InkDialog("Import status", ::acknowledgeImport, "OK", ::acknowledgeImport,
            enabled = !acknowledging, dismissible = !acknowledging, showCancel = false) { Text(message) }
    }
    imported?.let { drafts ->
        InkDialog("Import prompts?", { if (!importing) imported = null },
            if (importing) "Importing…" else "Import", {
                if (!importing && library != null) {
                    importing = true
                    completed = 0
                    scope.launch {
                        val owner = recoveryOwner
                        if (owner == null || !withContext(Dispatchers.IO) { journal.save(owner, 0, drafts.size) }) {
                            importing = false
                            imported = null
                            importError = "Import recovery is unavailable. Reopen this session and try again."
                            return@launch
                        }
                        var failure: ApiException? = null
                        var journalFailed = false
                        for (draft in drafts) {
                            if (!withContext(Dispatchers.IO) { journal.save(owner, completed, drafts.size) }) {
                                journalFailed = true
                                break
                            }
                            try { library.importPrompt(draft); completed++ }
                            catch (error: ApiException) { failure = error; break }
                        }
                        // Record the last confirmed write before showing a summary.
                        if (!withContext(Dispatchers.IO) { journal.save(owner, completed, drafts.size) }) journalFailed = true
                        importing = false
                        imported = null
                        revision++
                        result = if (journalFailed) "$completed prompts confirmed. Recovery storage failed. Check Workspace before retrying."
                        else if (failure == null) "Imported $completed ${if (completed == 1) "prompt" else "prompts"}."
                        else if (failure.status == null) "$completed prompts imported. The next save could not be confirmed. Check Workspace before retrying."
                        else "$completed prompts imported. Import stopped: ${failure.promptError()} Check Workspace before retrying."
                    }
                }
            }, enabled = !importing, dismissible = !importing) {
            Text(if (importing) "Imported $completed of ${drafts.size} prompts." else
                "Create ${drafts.size} ${if (drafts.size == 1) "prompt" else "prompts"} on your server? Existing commands may stop the import. If interrupted, some prompts may already have been created. Check Workspace before retrying.")
        }
    }
    if (library != null && editing != null) {
        PromptEditor(library, editing, { editor.value = it }, close = { changed ->
            editor.value = null
            if (changed) {
                revision++
                query = ""
                tag = ""
                view = PromptView.ALL
            }
        })
        return
    }
    Column(Modifier.fillMaxSize()) {
        ScreenBar("Workspace prompts", back) {
            if (library != null && importAllowed) IconAction(Glyph.Import, "Import prompts", {
                try { importPicker.launch(arrayOf("application/json", "text/json")) }
                catch (_: ActivityNotFoundException) { importError = "Android could not find a file picker." }
            })
            if (library != null) IconAction(Glyph.Plus, "New prompt", { editor.value = PromptEditing(null) })
        }
        if (library == null) {
            Text("Prompt access is unavailable.", Modifier.padding(20.dp))
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            InkField(query, { query = it }, "Search prompts", Modifier.weight(1f), search = true)
            IconAction(Glyph.Sort, "Filter and sort prompts", { focus.clearFocus(); options = true })
        }
        if (view != PromptView.ALL || tag.isNotBlank()) {
            Row(Modifier.padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(listOf(view.label(), tag).filter(String::isNotBlank).joinToString(" · "),
                    Modifier.weight(1f), style = type.bodySmall, color = color.onSurfaceVariant)
                IconAction(Glyph.Close, "Clear filters", { tag = ""; view = PromptView.ALL })
            }
        }
        key(library, filter, revision) {
            var page by remember { mutableStateOf(PromptPage()) }
            var number by remember { mutableIntStateOf(1) }
            var retry by remember { mutableIntStateOf(0) }
            var loading by remember { mutableStateOf(true) }
            var error by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(number, retry) {
                loading = true
                error = null
                try {
                    if (number == 1 && filter.query.isNotEmpty()) delay(200)
                    page = page.append(library.page(filter, number))
                } catch (failure: ApiException) {
                    error = failure.promptError()
                } finally {
                    loading = false
                }
            }
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 10.dp)) {
                items(page.items, key = { it.id }) { prompt ->
                    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Open prompt") {
                        focus.clearFocus()
                        selected = prompt.id
                    }.padding(horizontal = 20.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(prompt.name, style = type.bodyMedium, fontWeight = FontWeight.Medium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(prompt.command, "Read only".takeUnless { prompt.writable },
                            "Disabled".takeUnless { prompt.active }).joinToString(" · "),
                            style = type.bodySmall, color = color.onSurfaceVariant)
                        if (prompt.preview.isNotBlank()) Text(prompt.preview, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, style = type.bodySmall, color = color.onSurfaceVariant)
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
                        when {
                            loading -> InkProgress()
                            error != null -> PromptError(error.orEmpty()) { retry++ }
                            page.items.isEmpty() -> Text(if (query.isBlank() && view == PromptView.ALL &&
                                tag.isEmpty()) "No prompts yet." else "No matching prompts.",
                                style = type.bodyMedium, color = color.onSurfaceVariant)
                            else -> page.nextPage?.let { next ->
                                InkButton("Load more", { number = next }, filled = false)
                            }
                        }
                    }
                }
            }
            selected?.let { id ->
                PromptDetail(library, id, page.items.find { it.id == id }?.author,
                    edit = { selected = null; editor.value = it },
                    deleted = { selected = null; revision++ },
                    close = { selected = null })
            }
        }
        if (options) PromptOptions(library, filter, { options = false }) {
            view = it.view
            order = it.order
            ascending = it.ascending
            tag = it.tag
            options = false
        }
    }
}

@Composable
private fun PromptError(message: String, retry: () -> Unit) {
    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
    InkButton("Retry", retry, filled = false)
}

private fun PromptView.label() = when (this) {
    PromptView.ALL -> "All prompts"
    PromptView.CREATED -> "Created by me"
    PromptView.SHARED -> "Shared with me"
}

@Composable
private fun PromptOptions(library: PromptLibrary, filter: PromptFilter, close: () -> Unit, apply: (PromptFilter) -> Unit) {
    var tags by remember { mutableStateOf<List<String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(retry) {
        error = null
        try { tags = library.tags() } catch (failure: ApiException) { error = failure.promptError() }
    }
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            SheetHeading("Filter and sort", close)
            LazyColumn {
                items(PromptView.entries) { choice ->
                    MenuAction(choice.label(), { apply(filter.copy(view = choice)) }, selected = filter.view == choice)
                }
                item { Hairline() }
                items(PromptOrder.entries) { choice ->
                    val title = when (choice) {
                        PromptOrder.UPDATED -> "Last updated"
                        PromptOrder.CREATED -> "Date created"
                        PromptOrder.NAME -> "Name"
                    }
                    MenuAction(title, { apply(filter.copy(order = choice, ascending = choice == PromptOrder.NAME)) },
                        selected = filter.order == choice)
                }
                item {
                    MenuAction(if (filter.ascending) "Sort descending" else "Sort ascending",
                        { apply(filter.copy(ascending = !filter.ascending)) })
                    Hairline()
                    if (error != null) PromptError(error.orEmpty()) { retry++ }
                    else if (tags == null) InkProgress()
                    else if (tags.orEmpty().isNotEmpty()) {
                        MenuAction("All tags", { apply(filter.copy(tag = "")) }, selected = filter.tag.isEmpty())
                        if (tags.orEmpty().size > 6) InkField(search, { search = it }, "Search tags", search = true)
                    }
                }
                items(tags.orEmpty().filter { it.contains(search.trim(), true) }) { tag ->
                    MenuAction(tag, { apply(filter.copy(tag = tag)) }, selected = tag == filter.tag)
                }
            }
        }
    }
}

@Composable
private fun PromptDetail(
    library: PromptLibrary, id: String, author: String?,
    edit: (PromptEditing) -> Unit, deleted: () -> Unit, close: () -> Unit,
) {
    var detail by remember(id) { mutableStateOf<WorkspacePrompt?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var exporting by remember { mutableStateOf(false) }
    var exportAllowed by remember(id) { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val contents = snapshot
        snapshot = null
        if (uri != null) {
            scope.launch {
                val saved = if (contents == null || uri.scheme != "content") false else withContext(Dispatchers.IO) {
                    try {
                        val output = context.contentResolver.openOutputStream(uri, "wt") ?: return@withContext false
                        output.bufferedWriter(Charsets.UTF_8).use { it.write(contents) }
                        true
                    } catch (_: IOException) { false }
                    catch (_: SecurityException) { false }
                    catch (_: IllegalArgumentException) { false }
                }
                Toast.makeText(context, if (saved) "Prompt exported" else "Could not save prompt. Try again.", Toast.LENGTH_SHORT).show()
            }
        }
    }
    LaunchedEffect(id, retry) {
        error = null
        exportAllowed = false
        try {
            detail = library.detail(id)
        } catch (failure: ApiException) {
            error = failure.promptError()
            return@LaunchedEffect
        }
        // A temporary failure in the optional export permission check should not
        // hide a prompt that was already loaded successfully.
        try { exportAllowed = library.canExport() }
        catch (_: ApiException) { exportAllowed = false }
    }
    val target = detail
    if (confirm && target != null) {
        InkDialog("Delete this prompt?", { if (!deleting) confirm = false },
            if (deleting) "Deleting…" else "Delete", {
                if (!deleting) {
                    deleting = true
                    scope.launch {
                        try {
                            library.delete(target)
                            deleted()
                        } catch (failure: ApiException) {
                            deleteError = failure.promptError()
                        } finally {
                            deleting = false
                        }
                    }
                }
            }, enabled = !deleting, destructive = true, dismissible = !deleting) {
            Text("“" + target.summary.name + "” will be deleted from the server.")
            deleteError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        return
    }
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetHeading(detail?.summary?.name ?: "Prompt", close)
            val item = detail
            when {
                error != null -> PromptError(error.orEmpty()) { retry++ }
                item == null -> InkProgress()
                else -> {
                    Text((listOfNotNull(item.summary.command, item.summary.author ?: author) + item.summary.tags)
                        .joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SelectionContainer { Text(item.content, style = MaterialTheme.typography.bodyLarge) }
                    Column {
                        MenuAction("Copy prompt", {
                            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Prompt", item.content))) }
                        }, Glyph.Copy)
                        if (exportAllowed) MenuAction(if (exporting) "Preparing export…" else "Export prompt", {
                            if (!exporting) {
                                exporting = true
                                scope.launch {
                                    try {
                                        snapshot = library.export(id)
                                        try { picker.launch("prompt-export.json") }
                                        catch (_: ActivityNotFoundException) {
                                            snapshot = null
                                            Toast.makeText(context, "No document picker is available.", Toast.LENGTH_SHORT).show()
                                        }
                                    } catch (failure: ApiException) {
                                        Toast.makeText(context, failure.promptError(), Toast.LENGTH_SHORT).show()
                                    } finally { exporting = false }
                                }
                            }
                        }, Glyph.Share)
                        MenuAction("Clone prompt", { edit(PromptEditing.copyOf(item)) }, Glyph.Fork)
                        if (item.summary.writable) {
                            MenuAction("Edit prompt", { edit(PromptEditing(item)) }, Glyph.Write)
                            MenuAction("Delete prompt", { deleteError = null; confirm = true }, Glyph.Trash, destructive = true)
                        }
                    }
                }
            }
        }
    }
}
