package com.maticcm.openwebuiclient.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.launch

@Composable
internal fun PromptEditor(
    library: PromptLibrary, editing: PromptEditing, change: (PromptEditing) -> Unit, close: (Boolean) -> Unit,
) {
    val original = editing.original
    val initial = remember(original) { PromptDraft.from(original) }
    val draft = editing.draft
    val tag = editing.pendingTag
    var saving by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val changed = draft != initial || tag.isNotBlank()
    fun back() {
        if (saving) return
        if (changed) discard = true else close(false)
    }
    fun update(value: PromptDraft) = change(editing.copy(draft = value))
    BackHandler { back() }
    if (discard) InkDialog("Discard changes?", { discard = false }, "Discard",
        { close(false) }, destructive = true) { Text("Your edits haven’t been saved.") }
    Column(Modifier.fillMaxSize()) {
        ScreenBar(if (editing.clone) "Clone prompt" else if (original == null) "New prompt" else "Edit prompt", ::back) {
            InkButton(if (saving) "Saving…" else "Save", {
                if (!saving) {
                    val request = editing.withTag()
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            val source = editing.cloneSource
                            if (editing.clone && source != null) library.clone(source, request, editing.copySharing)
                            else library.save(original, request)
                            close(true)
                        } catch (failure: ApiException) {
                            error = if (failure.status == null) "Save unconfirmed. Check Workspace before retrying."
                                else failure.promptError()
                        } finally {
                            saving = false
                        }
                    }
                }
            }, enabled = changed && draft.valid && !saving, filled = false)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error) }
            if (editing.cloneSource?.accessGrants?.isNotEmpty() == true) {
                PreferenceToggle("Keep original sharing access", editing.copySharing) {
                    if (!saving) change(editing.copy(copySharing = it))
                }
                Text("The server applies your sharing permissions when creating the clone.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            InkField(draft.name, { if (!saving) update(draft.copy(name = it)) }, "Name")
            InkField(draft.command, { if (!saving) update(draft.copy(command = it)) }, "Command",
                placeholder = "/example")
            if (draft.command.isNotBlank() && !draft.validCommand) {
                Text("Use letters A–Z, numbers, hyphens or underscores.", style = MaterialTheme.typography.bodySmall)
            }
            InkField(draft.content, { if (!saving) update(draft.copy(content = it)) }, "Prompt",
                placeholder = "Write a reusable instruction…", lines = 12)
            Row(verticalAlignment = Alignment.Bottom) {
                InkField(tag, { if (!saving) change(editing.copy(pendingTag = it)) }, "Tags", Modifier.weight(1f), placeholder = "Add a tag")
                IconAction(Glyph.Plus, "Add tag", { change(editing.copy(draft = editing.withTag(), pendingTag = "")) }, enabled = !saving && tag.isNotBlank())
            }
            draft.tags.forEach { name ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    IconAction(Glyph.Close, "Remove tag $name", {
                        update(draft.copy(tags = draft.tags - name))
                    }, enabled = !saving)
                }
            }
        }
    }
}
