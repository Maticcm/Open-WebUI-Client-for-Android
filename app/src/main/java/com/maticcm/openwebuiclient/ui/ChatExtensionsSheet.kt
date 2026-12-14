package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ChatExtensionItem
import com.maticcm.openwebuiclient.core.ChatExtensionSelection
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState

@Composable
internal fun ActiveExtensions(state: ClientState, onAction: (ClientAction) -> Unit) {
    val selected = state.extensions
    if (selected.isEmpty) return
    var show by remember(state.sessionGeneration, state.conversation?.id) { mutableStateOf(false) }
    val catalog = state.extensionCatalog
    val summary = buildList {
        if (!selected.parameters.isEmpty) add("Generation settings")
        if (selected.webSearch) add("Web search")
        for (id in selected.toolIds) add(catalog?.tools?.find { it.id == id }?.name ?: "Tool")
        for (id in selected.knowledgeIds) add(catalog?.knowledge?.find { it.id == id }?.name ?: "Knowledge")
    }.joinToString(" · ")
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !state.isBusy, role = Role.Button, onClickLabel = "Edit selection") {
                show = true
                onAction(ClientAction.LoadChatExtensions)
            }.heightIn(min = 48.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(when {
                selected.webSearch -> Glyph.Globe
                selected.knowledgeIds.isNotEmpty() -> Glyph.Folder
                else -> Glyph.Sliders
            }, size = 17.dp)
            Text(summary, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconAction(Glyph.Close, "Clear search and tools",
            { onAction(ClientAction.SelectChatExtensions(ChatExtensionSelection())) }, enabled = !state.isBusy)
    }
    if (show) ChatExtensionsSheet(state, onAction) { show = false }
}

private fun Set<String>.flip(id: String) = if (id in this) this - id else this + id

@Composable
internal fun ChatExtensionsSheet(state: ClientState, onAction: (ClientAction) -> Unit, close: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var confirmWeb by remember { mutableStateOf(false) }
    val selected = state.extensions
    val catalog = state.extensionCatalog
    fun select(next: ChatExtensionSelection) = onAction(ClientAction.SelectChatExtensions(next))
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 14.dp)) {
            SheetHeading("Search & tools", close)
            val colors = MaterialTheme.colorScheme
            when {
                state.extensionsLoading || (catalog == null && state.extensionError == null) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        InkProgress()
                        Text("Checking availability…", style = MaterialTheme.typography.bodyMedium)
                    }
                state.extensionError != null -> {
                    Text(state.extensionError.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    InkButton("Try again", { onAction(ClientAction.LoadChatExtensions) }, filled = false)
                }
                catalog != null -> {
                    val count = catalog.tools.size + catalog.knowledge.size
                    if (!catalog.allowParameters && !catalog.webSearch && count == 0) {
                        Text("No search, tools or knowledge collections are available for this model and account.",
                            Modifier.padding(vertical = 16.dp), color = colors.onSurfaceVariant)
                    } else {
                        Text("Use with your next message", style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
                        if (count > 6) InkField(query, { query = it }, "Filter tools and knowledge",
                            Modifier.fillMaxWidth().padding(bottom = 8.dp), search = true)
                        val filter = if (count > 6) query.trim() else ""
                        fun matches(item: ChatExtensionItem) = item.name.contains(filter, true) ||
                            item.description?.contains(filter, true) == true
                        val tools = remember(catalog, filter) { catalog.tools.filter(::matches) }
                        val knowledge = remember(catalog, filter) { catalog.knowledge.filter(::matches) }
                        val web = catalog.webSearch && "Web search".contains(filter, true)
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
                            if (catalog.allowParameters && filter.isEmpty()) item("parameters") {
                                GenerationParametersRow(selected.parameters) { select(selected.copy(parameters = it)) }
                            }
                            if (web) item("web") {
                                ExtensionRow("Web search", "Searches may be sent to a third party.", Glyph.Globe, selected.webSearch) {
                                    if (!selected.webSearch && catalog.confirmWebSearch) confirmWeb = true
                                    else select(selected.copy(webSearch = !selected.webSearch, webSearchConfirmed = false))
                                }
                            }
                            if (tools.isNotEmpty()) item("tools") { ExtensionHeading("Tools") }
                            items(tools, key = { "tool/" + it.id }) { item ->
                                ExtensionRow(item.name, item.description, Glyph.Sliders, item.id in selected.toolIds) {
                                    select(selected.copy(toolIds = selected.toolIds.flip(item.id)))
                                }
                            }
                            if (knowledge.isNotEmpty()) item("knowledge") { ExtensionHeading("Knowledge") }
                            items(knowledge, key = { "collection/" + it.id }) { item ->
                                ExtensionRow(item.name, item.description, Glyph.Folder, item.id in selected.knowledgeIds) {
                                    select(selected.copy(knowledgeIds = selected.knowledgeIds.flip(item.id)))
                                }
                            }
                            if ((!catalog.allowParameters || filter.isNotEmpty()) && !web && tools.isEmpty() && knowledge.isEmpty()) item {
                                Text("No matches", Modifier.padding(vertical = 20.dp), color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmWeb) InkDialog("Use web search?", { confirmWeb = false }, "Use web search", {
        confirmWeb = false
        select(selected.copy(webSearch = true, webSearchConfirmed = true))
    }) {
        Text("Your server may send search queries based on this conversation to an external search provider.")
    }
}

@Composable
private fun ExtensionHeading(title: String) {
    Text(title, Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ExtensionRow(name: String, description: String?, icon: Glyph, checked: Boolean, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .background(colors.onSurface.copy(alpha = if (checked) .06f else 0f))
        .toggleable(checked, role = Role.Switch) { toggle() }
        .heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(icon, size = 19.dp)
        Column(Modifier.weight(1f)) {
            Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            if (!description.isNullOrBlank()) Text(description, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        InkSwitch(checked)
    }
}
