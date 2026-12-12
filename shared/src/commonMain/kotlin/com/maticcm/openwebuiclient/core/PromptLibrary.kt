package com.maticcm.openwebuiclient.core

import doist.x.normalize.Form
import doist.x.normalize.normalize
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Workspace access for one authenticated session. Keep template contents in memory. */
interface PromptLibrary {
    /** Opaque identifier for the currently persisted session, not a credential. */
    val importRecoveryOwner: String? get() = null
    suspend fun page(filter: PromptFilter = PromptFilter(), number: Int = 1): PromptPage
    suspend fun tags(): List<String>
    /** JSON array compatible with the upstream prompt importer. */
    suspend fun canImport(): Boolean
    suspend fun importPrompt(draft: PromptDraft): WorkspacePrompt
    suspend fun canExport(): Boolean
    suspend fun export(id: String): String
    suspend fun detail(id: String): WorkspacePrompt
    suspend fun clone(source: WorkspacePrompt, draft: PromptDraft, copySharing: Boolean): WorkspacePrompt
    suspend fun save(original: WorkspacePrompt?, draft: PromptDraft): WorkspacePrompt
    suspend fun delete(original: WorkspacePrompt)
}

enum class PromptView { ALL, CREATED, SHARED }
enum class PromptOrder { UPDATED, CREATED, NAME }

data class PromptFilter(
    val query: String = "",
    val tag: String = "",
    val view: PromptView = PromptView.ALL,
    val order: PromptOrder = PromptOrder.UPDATED,
    val ascending: Boolean = false,
)

data class PromptSummary(
    val id: String,
    val name: String,
    /** Display format includes the leading slash. */
    val command: String,
    val author: String? = null,
    val tags: List<String> = emptyList(),
    val active: Boolean = true,
    val writable: Boolean = false,
    val updatedAt: Long? = null,
    val preview: String = "",
)

/** Raw template text, including variables, is never evaluated by the library. */
data class WorkspacePrompt(
    val summary: PromptSummary,
    val content: String,
    val versionId: String? = null,
    val accessGrants: JsonArray = JsonArray(emptyList()),
)

data class PromptDraft(val name: String, val command: String, val content: String, val tags: List<String>) {
    val slug get() = command.trim().removePrefix("/")
    val validCommand get() = slug.matches(Regex("[a-zA-Z0-9_-]+"))
    val valid get() = name.isNotBlank() && content.isNotBlank() && validCommand

    companion object {
        fun from(prompt: WorkspacePrompt?) = PromptDraft(
            prompt?.summary?.name.orEmpty(), prompt?.summary?.command.orEmpty(),
            prompt?.content.orEmpty(), prompt?.summary?.tags.orEmpty(),
        )
    }
}

data class PromptPage(
    val items: List<PromptSummary> = emptyList(),
    val total: Int = 0,
    val nextPage: Int? = null,
) {
    /** Retain server ordering across page boundaries even when prompts are edited during a search. */
    fun append(other: PromptPage): PromptPage {
        val merged = (items + other.items).distinctBy { it.id }
        return PromptPage(merged, other.total, other.nextPage?.takeIf { merged.size > items.size })
    }

    companion object {
        // Both 0.13.5 and 0.14.0 use a fixed PAGE_ITEM_COUNT in routers/prompts.py.
        private const val PAGE_SIZE = 30

        fun fromServer(items: List<PromptSummary>, total: Int, number: Int): PromptPage {
            require(number > 0 && total >= 0)
            val more = items.isNotEmpty() && number.toLong() * PAGE_SIZE < total
            return PromptPage(items.distinctBy { it.id }, total, if (more) number + 1 else null)
        }
    }
}

/** Kept in the current account's memory only. Large templates never enter Android saved state. */
data class PromptEditing(
    val original: WorkspacePrompt?,
    val draft: PromptDraft = PromptDraft.from(original),
    val pendingTag: String = "",
    val clone: Boolean = false,
    val cloneSource: WorkspacePrompt? = null,
    val copySharing: Boolean = true,
) {
    fun withTag(): PromptDraft = if (pendingTag.isBlank()) draft else
        draft.copy(tags = (draft.tags + pendingTag.trim()).distinct())

    companion object {
        fun copyOf(source: WorkspacePrompt): PromptEditing {
            val template = PromptDraft.from(source)
            val command = (template.command.removePrefix("/") + " clone")
                .normalize(Form.NFD)
                .replace(Regex("[\u0300-\u036f]"), "")
                .replace(Regex("\\s+"), "-")
                .filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
                .lowercase()
            return PromptEditing(null, template.copy(
                name = template.name + " (Clone)", command = "/" + command,
            ), clone = true, cloneSource = source)
        }
    }
}

/** Parse exported prompt arrays before making any server changes. Unknown metadata stays local. */
fun parsePromptImport(json: String): List<PromptDraft> {
    if (json.length > 16 * 1024 * 1024) throw IllegalArgumentException("The file exceeds 16 MB.")
    val array = try { Json.parseToJsonElement(json) as? JsonArray } catch (_: Exception) { null }
        ?: throw IllegalArgumentException("Choose a JSON array of prompts.")
    if (array.isEmpty()) throw IllegalArgumentException("The file contains no prompts.")
    return array.mapIndexed { index, value ->
        val row = value as? JsonObject ?: throw IllegalArgumentException("Prompt ${index + 1} is invalid.")
        fun string(key: String) = (row[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            ?: throw IllegalArgumentException("Prompt ${index + 1} is missing $key.")
        val tags = when (val t = row["tags"]) {
            null, JsonNull -> emptyList()
            is JsonArray -> t.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull
                ?: throw IllegalArgumentException("Prompt ${index + 1} has invalid tags.") }
            else -> throw IllegalArgumentException("Prompt ${index + 1} has invalid tags.")
        }
        PromptDraft(string("name"), string("command"), string("content"), tags)
    }
}
