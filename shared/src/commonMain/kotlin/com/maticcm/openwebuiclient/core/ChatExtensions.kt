package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.*

interface ChatExtensionsGateway {
    suspend fun chatExtensions(server: ServerEndpoint, token: String, modelId: String): ChatExtensionCatalog

    fun streamReply(
        server: ServerEndpoint,
        token: String,
        modelId: String,
        messages: List<ChatMessage>,
        extensions: ChatExtensionSelection,
    ): Flow<ReplyEvent>
}

data class ChatExtensionItem(val id: String, val name: String, val description: String? = null)

data class ChatExtensionCatalog(
    val webSearch: Boolean = false,
    val confirmWebSearch: Boolean = false,
    val tools: List<ChatExtensionItem> = emptyList(),
    val knowledge: List<ChatExtensionItem> = emptyList(),
    val allowParameters: Boolean = false,
)

data class ChatExtensionSelection(
    val webSearch: Boolean = false,
    val toolIds: Set<String> = emptySet(),
    val knowledgeIds: Set<String> = emptySet(),
    val temporary: Boolean = false,
    val webSearchConfirmed: Boolean = false,
    val parameters: GenerationParameters = GenerationParameters(),
) {
    val needsCatalog get() = !parameters.isEmpty || webSearch || toolIds.isNotEmpty() || knowledgeIds.isNotEmpty()
    val isEmpty get() = !needsCatalog && !temporary
}

private fun JsonObject.text(key: String) =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content

private fun JsonObject.enabled(key: String, default: Boolean = false): Boolean =
    if (key in this) get(key) == JsonPrimitive(true) else default

private fun JsonObject.item(): ChatExtensionItem? {
    val id = text("id") ?: return null
    return ChatExtensionItem(id, text("name") ?: id, text("description") ?: (get("meta") as? JsonObject)?.text("description"))
}

/** Uses the authenticated read catalogs, which enforce resource grants separately from workspace edit rights. */
class ChatExtensionRepository(
    private val get: suspend (path: List<String>, query: Map<String, String>) -> JsonElement,
) {
    /** Recheck permissions before sending, without listing unrelated tools or collections. */
    suspend fun load(modelId: String, selected: ChatExtensionSelection? = null): ChatExtensionCatalog = coroutineScope {
        val session = get(listOf("api", "v1", "auths", ""), emptyMap()) as? JsonObject ?: invalidCatalog()
        val admin = session.text("role") == "admin"
        if (!admin && session.text("role") != "user") return@coroutineScope ChatExtensionCatalog()
        val permissions = session["permissions"] as? JsonObject
        val config = async { get(listOf("api", "config"), emptyMap()) as? JsonObject }
        val models = get(listOf("api", "models"), emptyMap()) as? JsonObject
        val model = (models?.get("data") as? JsonArray)?.filterIsInstance<JsonObject>()
            ?.firstOrNull { it.text("id") == modelId }
            ?: throw ApiException(null, "This model is unavailable. Refresh your models and try again.")
        val meta = (model["info"] as? JsonObject)?.get("meta") as? JsonObject
        val capabilities = meta?.get("capabilities") as? JsonObject
        val features = config.await()?.get("features") as? JsonObject ?: invalidCatalog()
        val webSearch = features.enabled("enable_web_search") &&
            (admin || (permissions?.get("features") as? JsonObject)?.enabled("web_search") == true) &&
            capabilities?.enabled("web_search", default = true) != false
        val allowKnowledge = (admin || (permissions?.get("chat") as? JsonObject)?.enabled("file_upload") == true) &&
            capabilities?.enabled("file_upload", default = true) != false &&
            capabilities?.enabled("file_context", default = true) != false
        val tools = async {
            // A plain completion stream cannot present Socket.IO tool approval requests.
            if (selected?.toolIds?.isEmpty() == true || features.enabled("enable_tool_permissions") ||
                (!features.enabled("enable_tools") && !features.enabled("enable_tool_servers"))
            ) emptyList() else loadTools(features)
        }
        val knowledge = if (allowKnowledge && selected?.knowledgeIds?.isEmpty() != true) {
            loadKnowledge(selected?.knowledgeIds)
        } else emptyList()
        val chat = permissions?.get("chat") as? JsonObject
        ChatExtensionCatalog(
            allowParameters = admin || (chat?.enabled("controls", true) != false && chat?.enabled("params", true) != false),
            webSearch = webSearch,
            confirmWebSearch = webSearch && features.enabled("enable_web_search_confirmation"),
            tools = tools.await(),
            knowledge = knowledge,
        )
    }

    private suspend fun optional(resource: String, query: Map<String, String> = emptyMap()): JsonElement? = try {
        get(listOf("api", "v1", resource, ""), query)
    } catch (failure: ApiException) {
        if (failure.status == 403 || failure.status == 404) null else throw failure
    }

    private suspend fun loadTools(features: JsonObject): List<ChatExtensionItem> {
        val response = optional("tools") ?: return emptyList()
        return (response as? JsonArray ?: invalidCatalog()).filterIsInstance<JsonObject>()
            .filter { it.enabled("authenticated", default = true) && it.enabled("is_active", default = true) }
            .mapNotNull { it.item() }
            .filter { features.enabled(if (it.id.startsWith("server:")) "enable_tool_servers" else "enable_tools") }
            .distinctBy { it.id }
    }

    private suspend fun loadKnowledge(required: Set<String>?): List<ChatExtensionItem> {
        val items = linkedMapOf<String, ChatExtensionItem>()
        for (page in 1..100) {
            val response = optional("knowledge", mapOf("page" to page.toString())) ?: return emptyList()
            val result = response as? JsonObject ?: invalidCatalog()
            val rows = result["items"] as? JsonArray ?: invalidCatalog()
            val total = (result["total"] as? JsonPrimitive)?.intOrNull ?: invalidCatalog()
            val before = items.size
            rows.filterIsInstance<JsonObject>().mapNotNull { it.item() }.forEach { items[it.id] = it }
            if (items.size >= total || items.size == before || (required != null && items.keys.containsAll(required))) break
        }
        return items.values.toList()
    }

    private fun invalidCatalog(): Nothing = throw ApiException(null, "The server returned an invalid list of chat options.")
}

fun JsonObjectBuilder.putChatExtensions(
    selection: ChatExtensionSelection,
    catalog: ChatExtensionCatalog,
    documents: List<JsonElement>,
) {
    val collections = catalog.knowledge.associateBy { it.id }
    if ((!selection.parameters.isEmpty && !catalog.allowParameters) || (selection.webSearch && !catalog.webSearch) ||
        !catalog.tools.map { it.id }.containsAll(selection.toolIds) ||
        !collections.keys.containsAll(selection.knowledgeIds)
    ) throw ApiException(null, "A chat option is no longer available. Review your selection and try again.")
    if (selection.webSearch && catalog.confirmWebSearch && !selection.webSearchConfirmed) {
        throw ApiException(null, "Confirm web search before sending this message.")
    }
    if (selection.webSearch || selection.temporary) putJsonObject("features") {
        if (selection.webSearch) put("web_search", true)
        if (selection.temporary) put("memory", false)
    }
    // Both 0.13 and 0.14 reserve native built-in tools for a live socket session.
    // Use their server-side retrieval and tool handler for direct SSE requests.
    if (selection.needsCatalog) putJsonObject("params") {
        if (selection.webSearch || selection.knowledgeIds.isNotEmpty() || selection.toolIds.isNotEmpty())
            put("function_calling", "legacy")
        putGenerationParameters(selection.parameters)
    }
    if (selection.toolIds.isNotEmpty()) put("tool_ids", JsonArray(selection.toolIds.map { JsonPrimitive(it) }))
    if (documents.isNotEmpty() || selection.knowledgeIds.isNotEmpty()) putJsonArray("files") {
        documents.forEach { add(it) }
        selection.knowledgeIds.forEach { id ->
            addJsonObject {
                put("type", "collection")
                put("id", id)
                put("name", collections.getValue(id).name)
            }
        }
    }
}
