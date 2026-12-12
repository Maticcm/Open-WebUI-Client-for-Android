package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ChatAttachment
import com.maticcm.openwebuiclient.core.ChatFolder
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.Citation
import com.maticcm.openwebuiclient.core.Conversation
import com.maticcm.openwebuiclient.core.ConversationSummary
import com.maticcm.openwebuiclient.core.ReplyEvent
import com.maticcm.openwebuiclient.core.Role
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.BufferedSource

private const val MAX_JSON_BYTES = 16L * 1024 * 1024
private const val MAX_EVENT_CHARS = 2 * 1024 * 1024

internal val Role.wireName: String
    get() = when (this) {
        Role.USER -> "user"
        Role.ASSISTANT -> "assistant"
    }

internal fun invalidResponse() = ApiException(null, "The server returned an unexpected response.")

internal fun JsonElement.objectValue(): JsonObject = this as? JsonObject ?: throw invalidResponse()
internal fun JsonObject.string(key: String): String? = get(key).stringValue()
internal fun JsonObject.boolean(key: String): Boolean? =
    (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
internal fun JsonObject.requiredString(key: String): String = string(key)?.takeIf(String::isNotBlank)
    ?: throw invalidResponse()
internal fun JsonObject.array(key: String): JsonArray = get(key) as? JsonArray ?: throw invalidResponse()
internal fun JsonObject.toConversationSummary(): ConversationSummary {
    fun timestamp(key: String) = (get(key) as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }
    return ConversationSummary(
        id = requiredString("id"),
        title = string("title").orEmpty(),
        pinned = boolean("pinned") == true,
        archived = boolean("archived") == true,
        folderId = string("folder_id")?.takeIf(String::isNotBlank),
        updatedAt = timestamp("updated_at") ?: timestamp("created_at"),
        lastReadAt = when (val value = get("last_read_at")) {
            null -> null
            JsonNull -> 0L
            else -> (value as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull?.takeIf { it >= 0 }
        },
    )
}

internal fun JsonObject.toChatFolder() = ChatFolder(
    id = requiredString("id"),
    name = requiredString("name"),
    parentId = string("parent_id")?.takeIf(String::isNotBlank),
    isExpanded = boolean("is_expanded") == true,
)

private fun JsonElement?.stringValue(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonObject.nested(key: String): JsonObject? = get(key) as? JsonObject

internal fun Response.readJson(): JsonElement {
    val source = body?.source() ?: throw invalidResponse()
    if (source.request(MAX_JSON_BYTES + 1)) {
        throw ApiException(null, "The server response exceeded the size supported by this client.")
    }
    return Json.parseToJsonElement(source.readUtf8())
}

internal fun JsonObject.toConversation(): Conversation {
    val summary = toConversationSummary()
    val chat = nested("chat") ?: throw invalidResponse()
    val history = chat.nested("history")
    val messageIndex = history?.nested("messages")
    val branch = if (messageIndex != null) {
        messageIndex.branchEndingAt(history.string("currentId"))
    } else {
        (chat["messages"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    }
    val choices = navigationIndex()
    val messages = branch.mapNotNull { raw ->
        val role = when (raw.string("role")) {
            "user" -> Role.USER
            "assistant" -> Role.ASSISTANT
            else -> return@mapNotNull null
        }
        val messageId = raw.string("id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        val text = raw.string("content") ?: (raw["content"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.string("text") }.joinToString("\n")
        ChatMessage(
            id = messageId, role = role, text = text,
            reasoning = raw.reasoningText().orEmpty(),
            citations = raw.citations(),
            attachments = raw.chatAttachments(),
            modelId = raw["model"].stringValue(),
            alternatives = choices?.siblings(messageId).orEmpty(),
        )
    }
    return Conversation(
        id = summary.id,
        supportsBranchEdits = choices != null && boolean("write_access") == true,
        title = string("title") ?: chat.string("title").orEmpty(),
        messages = messages,
        modelId = (chat["models"] as? JsonArray)?.firstNotNullOfOrNull { it.stringValue() },
        pinned = summary.pinned,
        archived = summary.archived,
        folderId = summary.folderId,
        updatedAt = summary.updatedAt,
    )
}

// Database-backed versions merge a currentId-only patch. Never send that patch to older
// servers where an incomplete history may replace the whole tree.
private fun JsonObject.navigationIndex(): JsonObject? {
    if (boolean("write_access") == false) return null
    val current = string("current_message_id") ?: return null
    val history = nested("chat")?.nested("history") ?: return null
    if (history.string("currentId") != current) return null
    return history.nested("messages")
}

private fun JsonObject.siblings(id: String): List<String> {
    val node = nested(id) ?: return emptyList()
    val parent = node["parentId"]
    val ids = if (parent == JsonNull) keys else {
        val parentId = parent.stringValue() ?: return emptyList()
        val children = nested(parentId)?.get("childrenIds") as? JsonArray ?: return emptyList()
        if (children.size < 2) return emptyList()
        children.mapNotNull { it.stringValue() }
    }
    val siblings = ids.filter { candidate ->
        val other = nested(candidate)
        candidate.isNotBlank() && other?.string("id") == candidate && other["parentId"] == parent &&
            other.string("role") == node.string("role")
    }.distinct()
    return if (siblings.size > 1 && id in siblings) siblings else emptyList()
}

internal fun branchConflict() = ApiException(409, "This conversation changed. Reopen it to see the latest replies.")

internal fun JsonObject.selectedLeaf(from: String, to: String): String {
    if (boolean("write_access") == false) throw ApiException(403, "You cannot change this conversation.")
    val index = navigationIndex() ?: throw branchConflict()
    val path = index.branchEndingAt(string("current_message_id"))
    if (path.firstOrNull()?.get("parentId") != JsonNull ||
        path.any { index.nested(it.requiredString("id")) !== it } ||
        path.none { it.string("id") == from } || from == to || to !in index.siblings(from)
    ) throw branchConflict()
    if (path.any { it.boolean("done") == false }) throw ApiException(409, "Wait for the current response to finish.")
    // Match getDeepestChildId in Open WebUI. Each hop must agree in both directions.
    val seen = path.mapTo(mutableSetOf()) { it.requiredString("id") }
    var cursor = to
    while (seen.add(cursor)) {
        val node = index.nested(cursor) ?: throw branchConflict()
        if (node.string("id") != cursor || node.boolean("done") == false) throw branchConflict()
        val children = node["childrenIds"] as? JsonArray ?: throw branchConflict()
        if (children.isEmpty()) return cursor
        val child = children.last().stringValue() ?: throw branchConflict()
        if (index.nested(child)?.string("parentId") != cursor) throw branchConflict()
        cursor = child
    }
    throw branchConflict()
}

private fun JsonObject.branchEndingAt(lastId: String?): List<JsonObject> {
    if (lastId == null) return emptyList()
    val visited = mutableSetOf<String>()
    val branch = mutableListOf<JsonObject>()
    var cursor: String? = lastId
    while (cursor != null) {
        val id = cursor
        if (!visited.add(id)) throw invalidResponse()
        val message = nested(id) ?: break
        branch.add(message)
        cursor = message.string("parentId")
    }
    return branch.asReversed()
}

internal fun Conversation.toChatPayload(existing: JsonObject?, timestampMillis: Long = System.currentTimeMillis()): JsonObject {
    val existingChat = existing?.nested("chat")
    val existingHistory = existingChat?.nested("history")
    val existingMessages = existingHistory?.nested("messages")
    val storedIds = existingMessages?.keys ?: (existingChat?.get("messages") as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonObject)?.string("id") }.toSet()
    val seen = mutableSetOf<String>()
    val newMessages = buildJsonObject {
        for ((index, message) in messages.withIndex()) {
            if (message.id.isBlank() || !seen.add(message.id)) {
                throw ApiException(null, "The conversation contains an invalid message identifier.")
            }
            if (message.id in storedIds) continue
            put(message.id, buildJsonObject {
                put("id", message.id)
                put("role", message.role.wireName)
                put("content", message.text)
                put("parentId", messages.getOrNull(index - 1)?.let { JsonPrimitive(it.id) } ?: JsonNull)
                put("childrenIds", JsonArray(listOfNotNull(messages.getOrNull(index + 1)?.let { JsonPrimitive(it.id) })))
                put("timestamp", timestampMillis / 1000)
                if (message.role == Role.ASSISTANT) {
                    put("done", true)
                    modelId?.let { put("model", it) }
                    if (message.reasoning.isNotBlank()) put("reasoning_content", message.reasoning)
                    if (message.citations.isNotEmpty()) {
                        put("sources", JsonArray(message.citations.map { citation ->
                            buildJsonObject {
                                put("source", buildJsonObject {
                                    put("name", citation.title)
                                    citation.url?.let { put("url", it) }
                                })
                                citation.excerpt?.let { put("document", JsonArray(listOf(JsonPrimitive(it)))) }
                            }
                        }))
                    }
                } else {
                    modelId?.let { put("models", JsonArray(listOf(JsonPrimitive(it)))) }
                    if (message.attachments.isNotEmpty()) {
                        put("files", JsonArray(message.attachments.map(ChatAttachment::toWireFile)))
                    }
                }
            })
        }
    }

    return buildJsonObject {
        put("chat", buildJsonObject {
            if (existing == null || existing.string("title") != title) put("title", title)
            if (existing == null) put("timestamp", timestampMillis)
            if (modelId != null && (existingChat?.get("models") as? JsonArray)?.firstOrNull().stringValue() != modelId) {
                put("models", JsonArray(listOf(JsonPrimitive(modelId))))
            }
            if (existing == null || newMessages.isNotEmpty()) {
                put("history", buildJsonObject {
                    put("currentId", messages.lastOrNull()?.let { JsonPrimitive(it.id) } ?: JsonNull)
                    // The server merges submitted nodes and reconstructs children from parentId.
                    put("messages", newMessages)
                })
            }
        })
    }
}

private fun JsonObject.chatAttachments(): List<ChatAttachment> =
    (get("files") as? JsonArray).orEmpty().mapNotNull { item ->
        val file = item as? JsonObject ?: return@mapNotNull null
        if (file.string("type") != "file") return@mapNotNull null
        val id = file.string("id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        ChatAttachment(id, file.string("name") ?: "Attachment", file.string("content_type").orEmpty())
    }

internal fun ChatAttachment.toWireFile(): JsonObject = buildJsonObject {
    put("type", "file")
    put("id", id)
    put("url", id)
    put("name", name)
    put("content_type", contentType)
}

internal fun ChatMessage.toCompletionMessage(): JsonObject = buildJsonObject {
    put("role", role.wireName)
    val images = if (role == Role.USER) attachments.filter(ChatAttachment::isImage) else emptyList()
    if (images.isEmpty()) {
        put("content", text)
    } else {
        put("content", JsonArray(buildList {
            add(buildJsonObject {
                put("type", "text")
                put("text", text)
            })
            images.forEach { attachment ->
                add(buildJsonObject {
                    put("type", "image_url")
                    put("image_url", buildJsonObject { put("url", attachment.id) })
                })
            }
        }))
    }
}

private fun JsonObject.primaryChoice(): JsonObject? = (get("choices") as? JsonArray).orEmpty()
    .mapNotNull { it as? JsonObject }
    .firstOrNull { ((it["index"] as? JsonPrimitive)?.intOrNull ?: 0) == 0 }

private fun JsonObject.reasoningText(): String? =
    listOf("reasoning_content", "reasoning", "thinking").firstNotNullOfOrNull { key -> string(key) }

private fun JsonObject.citations(): List<Citation> =
    (this["sources"] as? JsonArray).orEmpty().take(40).mapNotNull { item ->
        val entry = item as? JsonObject ?: return@mapNotNull null
        val source = entry.nested("source") ?: entry
        val url = source.string("url")?.toHttpUrlOrNull()
            ?.takeIf { it.username.isEmpty() && it.password.isEmpty() }?.toString()
        val excerpt = (entry["document"] as? JsonArray)?.firstNotNullOfOrNull { it.stringValue() }
            ?.take(600)?.trim()?.takeIf(String::isNotEmpty)
        val title = (source.string("name") ?: source.string("title") ?: url.orEmpty()).take(160).trim()
        if (title.isEmpty() && excerpt == null) null else Citation(title.ifEmpty { "Source" }, url, excerpt)
    }.distinct()

internal fun JsonObject.replyEvents(container: String): List<ReplyEvent> {
    if (get("error")?.let { it != JsonNull } == true) {
        throw ApiException(null, "The model provider could not complete this response.")
    }
    val choice = primaryChoice()
    if (choice?.string("finish_reason") in setOf("tool_calls", "function_call")) {
        throw ApiException(null, "This response requires a tool the client cannot run.")
    }
    val data = choice?.nested(container)
    val sources = citations()
    return buildList {
        if (sources.isNotEmpty()) add(ReplyEvent.Sources(sources))
        data?.reasoningText()?.takeIf(String::isNotEmpty)?.let { add(ReplyEvent.Reasoning(it)) }
        data?.string("content")?.takeIf(String::isNotEmpty)?.let { add(ReplyEvent.Text(it)) }
    }
}

internal suspend fun Response.readChatEvents(emit: suspend (ReplyEvent) -> Unit) =
    readChatEvents(body?.source() ?: throw invalidResponse(), emit)

internal suspend fun readChatEvents(source: BufferedSource, emit: suspend (ReplyEvent) -> Unit) {
    val event = StringBuilder()
    var sawFinish = false
    var firstLine = true
    while (!source.exhausted()) {
        var line = source.readUtf8LineStrict(MAX_EVENT_CHARS.toLong())
        if (firstLine) {
            line = line.removePrefix("\ufeff")
            firstLine = false
        }
        if (line.isEmpty()) {
            if (event.isEmpty()) continue
            val payload = event.toString()
            event.clear()
            if (payload == "[DONE]") return
            val parsed = try {
                Json.parseToJsonElement(payload).objectValue()
            } catch (_: SerializationException) {
                throw ApiException(null, "The server returned an invalid streaming event.")
            }
            parsed.replyEvents("delta").forEach { emit(it) }
            val finish = parsed.primaryChoice()?.string("finish_reason")
            if (finish != null) sawFinish = true
            continue
        }
        if (line == "data" || line.startsWith("data:")) {
            val newData = line.substringAfter(':', "").removePrefix(" ")
            if (event.length + newData.length >= MAX_EVENT_CHARS) {
                throw ApiException(null, "A streaming response exceeded the size supported by this client.")
            }
            if (event.isNotEmpty()) event.append('\n')
            event.append(newData)
        }
    }
    if (!sawFinish) throw ApiException(null, "The streaming response ended before it finished.")
}
