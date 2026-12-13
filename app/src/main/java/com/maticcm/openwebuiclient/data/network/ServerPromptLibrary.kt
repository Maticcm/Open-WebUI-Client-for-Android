package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.PromptDraft
import com.maticcm.openwebuiclient.core.PromptFilter
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import com.maticcm.openwebuiclient.core.PromptLibrary
import com.maticcm.openwebuiclient.core.PromptOrder
import com.maticcm.openwebuiclient.core.PromptPage
import com.maticcm.openwebuiclient.core.PromptSummary
import com.maticcm.openwebuiclient.core.PromptView
import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.WorkspacePrompt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** The Workspace tab is gated separately from chat slash completion and import/export. */
internal fun JsonObject.canViewWorkspacePrompts(): Boolean = when (string("role")) {
    "admin" -> true
    "user" -> nested("permissions")?.nested("workspace")?.boolean("prompts") == true
    else -> false
}

internal class ServerPromptLibrary(
    private val api: OpenWebUiApi,
    private val server: ServerEndpoint,
    private val currentToken: () -> String,
) : PromptLibrary {
    constructor(api: OpenWebUiApi, server: ServerEndpoint, token: String) : this(api, server, { token })
    private val token get() = currentToken()

    private val path = listOf("api", "v1", "prompts")

    override suspend fun page(filter: PromptFilter, number: Int): PromptPage {
        require(number > 0) { "Prompt pages start at one." }
        val query = buildMap {
            filter.query.trim().takeIf(String::isNotEmpty)?.let { put("query", it) }
            if (filter.tag.isNotBlank()) put("tag", filter.tag)
            when (filter.view) {
                PromptView.CREATED -> put("view_option", "created")
                PromptView.SHARED -> put("view_option", "shared")
                PromptView.ALL -> Unit
            }
            put("order_by", when (filter.order) {
                PromptOrder.UPDATED -> "updated_at"
                PromptOrder.CREATED -> "created_at"
                PromptOrder.NAME -> "name"
            })
            put("direction", if (filter.ascending) "asc" else "desc")
            put("page", number.toString())
        }
        val data = api.request(server, path + "list", token, query).objectValue()
        val total = (data["total"] as? JsonPrimitive)?.takeUnless { it.isString }
            ?.intOrNull?.takeIf { it >= 0 } ?: throw invalidResponse()
        val items = data.array("items").map { it.objectValue().prompt().summary }
        return PromptPage.fromServer(items, total, number)
    }

    override suspend fun tags(): List<String> {
        val tags = api.request(server, path + "tags", token) as? JsonArray ?: throw invalidResponse()
        return tags.tagNames()
    }

    override suspend fun canImport(): Boolean = api.getChatPermissions(server, token).importPrompts

    override suspend fun importPrompt(draft: PromptDraft): WorkspacePrompt {
        // Upstream JSON import sends these fields as supplied, dropping one leading slash.
        // The editor's command rules are intentionally not applied to imported legacy data.
        val command = draft.command.removePrefix("/")
        val payload = buildJsonObject {
            put("command", command)
            put("name", draft.name)
            put("content", draft.content)
            putJsonArray("tags") { draft.tags.forEach { add(it) } }
        }
        val raw = api.request(server, path + "create", token, body = payload).objectValue()
        if (raw.string("command") != command || raw.string("content") != draft.content) throw invalidResponse()
        return raw.prompt()
    }

    override suspend fun canExport(): Boolean = api.getChatPermissions(server, token).exportPrompts

    override suspend fun export(id: String): String {
        require(id.isNotBlank())
        val raw = api.request(server, path + listOf("id", id), token).objectValue()
        if (raw.prompt().summary.id != id) throw invalidResponse()
        return JsonArray(listOf(raw)).toString()
    }

    private suspend fun checkCurrent(original: WorkspacePrompt): JsonObject {
        if (!original.summary.writable) throw ApiException(403, "Read-only prompt.")
        val raw = api.request(server, path + listOf("id", original.summary.id), token).objectValue()
        val latest = raw.prompt()
        if (!latest.summary.writable) throw ApiException(403, "Read-only prompt.")
        if (latest.summary.id != original.summary.id || latest.versionId != original.versionId ||
            latest.summary.updatedAt != original.summary.updatedAt || PromptDraft.from(latest) != PromptDraft.from(original)
        ) throw ApiException(409, "This prompt changed. Reopen it before saving.")
        return raw
    }

    override suspend fun clone(source: WorkspacePrompt, draft: PromptDraft, copySharing: Boolean): WorkspacePrompt {
        require(draft.valid)
        val payload = buildJsonObject {
            put("name", draft.name.trim())
            put("command", draft.slug)
            put("content", draft.content)
            putJsonArray("tags") { draft.tags.distinct().forEach { add(it) } }
            put("access_grants", if (copySharing) source.accessGrants else JsonArray(emptyList()))
        }
        val result = api.request(server, path + "create", token, body = payload).objectValue().prompt()
        if (result.summary.command != "/" + draft.slug || result.content != draft.content) throw invalidResponse()
        return result
    }

    override suspend fun save(original: WorkspacePrompt?, draft: PromptDraft): WorkspacePrompt {
        require(draft.valid)
        val raw = original?.let { checkCurrent(it) }
        val payload = buildJsonObject {
            put("name", draft.name.trim())
            put("command", draft.slug)
            put("content", draft.content)
            put("is_production", true)
            putJsonArray("tags") { draft.tags.distinct().forEach { add(it) } }
            if (raw == null) putJsonArray("access_grants") {}
            else for (key in listOf("data", "meta")) raw[key]?.let { put(key, it) }
        }
        val route = if (original == null) path + "create" else path + listOf("id", original.summary.id, "update")
        val result = api.request(server, route, token, body = payload).objectValue().prompt()
        if ((original != null && result.summary.id != original.summary.id) ||
            result.summary.command != "/" + draft.slug || result.content != draft.content) throw invalidResponse()
        return result
    }

    override suspend fun delete(original: WorkspacePrompt) {
        checkCurrent(original)
        val route = path + listOf("id", original.summary.id, "delete")
        if (api.request(server, route, token, delete = true) != JsonPrimitive(true)) throw invalidResponse()
    }

    override suspend fun detail(id: String): WorkspacePrompt {
        require(id.isNotBlank()) { "Choose a prompt first." }
        val result = api.request(server, path + listOf("id", id), token).objectValue().prompt()
        if (result.summary.id != id) throw invalidResponse()
        return result
    }
}

private fun JsonArray.tagNames() = map {
    (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content ?: throw invalidResponse()
}.filter(String::isNotBlank).distinct()

private fun JsonObject.prompt(): WorkspacePrompt {
    val content = string("content") ?: throw invalidResponse()
    val command = "/" + requiredString("command").trimStart('/')
    val user = nested("user")
    val tags = when (val value = get("tags")) {
        null, JsonNull -> emptyList()
        is JsonArray -> value.tagNames()
        else -> throw invalidResponse()
    }
    val summary = PromptSummary(
        id = requiredString("id"),
        name = string("name")?.ifBlank { command } ?: throw invalidResponse(),
        command = command,
        author = user?.string("name")?.takeIf(String::isNotBlank) ?: user?.string("email"),
        tags = tags,
        active = boolean("is_active") != false,
        writable = boolean("write_access") == true,
        updatedAt = (get("updated_at") as? JsonPrimitive)?.longOrNull,
        preview = content.take(240).dropLastWhile(Char::isHighSurrogate).replace(Regex("""\s+"""), " ").trim(),
    )
    val grants = when (val value = get("access_grants")) {
        null, JsonNull -> JsonArray(emptyList())
        is JsonArray -> value
        else -> throw invalidResponse()
    }
    return WorkspacePrompt(summary, content, string("version_id"), grants)
}
