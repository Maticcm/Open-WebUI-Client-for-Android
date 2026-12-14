package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.MemoryRepository
import com.maticcm.openwebuiclient.core.PersonalMemory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalMemoryRepository = staticCompositionLocalOf<MemoryRepository?> { null }

@Composable
internal fun MemorySettings() {
    val repository = LocalMemoryRepository.current ?: return
    key(repository) {
        var available by remember { mutableStateOf(false) }
        var open by remember { mutableStateOf(false) }
        LaunchedEffect(repository) {
            available = try {
                repository.available()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        }
        if (available) {
            SettingsLink("Memories", "Manage", { AppIcon(Glyph.Pin, size = 18.dp) }) { open = true }
            if (open) MemorySheet(repository) { open = false }
        }
    }
}

private data class MemoryAction(val original: PersonalMemory? = null, val delete: Boolean = false)

@Composable
private fun MemorySheet(repository: MemoryRepository, close: () -> Unit) {
    var entries by remember { mutableStateOf<List<PersonalMemory>?>(null) }
    var query by remember { mutableStateOf("") }
    var action by remember { mutableStateOf<MemoryAction?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(reload) {
        failed = false
        entries = null
        try {
            entries = repository.list()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val matches = remember(entries, query) {
        val term = query.trim()
        entries.orEmpty().filter {
            it.content.contains(term, true) || it.type.contains(term, true) || it.path.contains(term, true)
        }
    }
    InkSheet(close) {
        val colors = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            SheetHeading("Memories", close)
            Text("Saved to your account on this server.", color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
            if (entries != null && entries.orEmpty().isNotEmpty()) {
                InkField(query, { query = it }, "Search memories", placeholder = "Search memories", search = true)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    MenuAction("Add memory", { action = MemoryAction() }, Glyph.Plus, enabled = entries != null)
                }
                IconAction(Glyph.Refresh, "Refresh memories", { reload++ }, enabled = entries != null || failed)
            }
            if (matches.isEmpty()) {
                Text(when {
                    failed -> "Couldn’t load memories. Check your connection and account access, then refresh."
                    entries == null -> "Loading memories…"
                    entries.orEmpty().isEmpty() -> "No saved memories yet."
                    else -> "No memories match your search."
                }, Modifier.padding(vertical = 18.dp), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
            }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(matches, key = { it.id }) { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Edit memory") {
                            action = MemoryAction(item)
                        }.heightIn(min = 48.dp).padding(vertical = 10.dp), verticalArrangement = Arrangement.Center) {
                            if (item.path.isNotBlank()) Text(item.path, style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.content, style = MaterialTheme.typography.bodyMedium, maxLines = 4,
                                overflow = TextOverflow.Ellipsis)
                        }
                        IconAction(Glyph.Trash, "Delete memory", { action = MemoryAction(item, delete = true) },
                            tint = colors.onSurfaceVariant, iconSize = 18.dp)
                    }
                }
            }
        }
    }
    action?.let { selected ->
        MemoryEditor(repository, selected) { refresh ->
            action = null
            if (refresh) {
                query = ""
                reload++
            }
        }
    }
}

@Composable
private fun MemoryEditor(repository: MemoryRepository, action: MemoryAction, close: (Boolean) -> Unit) {
    val original = action.original
    var content by remember { mutableStateOf(original?.content.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    InkDialog(
        title = when {
            action.delete -> "Delete memory?"
            original == null -> "Add memory"
            else -> "Edit memory"
        },
        onClose = { close(error != null) },
        confirmLabel = if (action.delete) "Delete" else "Save",
        enabled = !busy && (action.delete || (content.isNotBlank() && content.trim() != original?.content)),
        destructive = action.delete,
        dismissible = !busy,
        onConfirm = {
            if (!busy) {
                busy = true
                error = null
                scope.launch {
                    try {
                        when {
                            action.delete -> repository.delete(checkNotNull(original))
                            original == null -> repository.add(content)
                            else -> repository.edit(original, content)
                        }
                        close(true)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = when ((failure as? ApiException)?.status) {
                            409 -> if (original == null) "This memory is already saved."
                                else "This memory changed elsewhere. Cancel to reload it."
                            403, 404 -> "This memory is no longer available to your account."
                            else -> "Couldn’t confirm the change. Cancel to check the latest memories."
                        }
                    } finally {
                        busy = false
                    }
                }
            }
        },
    ) {
        if (action.delete) {
            Text("This removes the memory from your account on all devices.")
            Text(content, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            InkField(content, { content = it }, "Memory", lines = 6, readOnly = busy,
                placeholder = "What should Open WebUI remember?")
        }
        if (busy) Text("Saving…", style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    }
}
