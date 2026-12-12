package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.PromptFilter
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
    private val token: String,
) : PromptLibrary {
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
    return WorkspacePrompt(summary, content)
}
