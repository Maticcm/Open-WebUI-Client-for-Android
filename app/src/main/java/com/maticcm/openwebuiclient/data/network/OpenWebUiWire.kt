package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ChatAttachment
import com.maticcm.openwebuiclient.core.ChatFolder
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.chatSummary
import com.maticcm.openwebuiclient.core.readConversationGraph
import com.maticcm.openwebuiclient.core.selectedChatLeaf
import com.maticcm.openwebuiclient.core.chatPatch
import com.maticcm.openwebuiclient.core.chatFile
import com.maticcm.openwebuiclient.core.completionMessage
import com.maticcm.openwebuiclient.core.MAX_EVENT_CHARS
import com.maticcm.openwebuiclient.core.ReplyStreamDecoder
import com.maticcm.openwebuiclient.core.Conversation
import com.maticcm.openwebuiclient.core.ConversationSummary
import com.maticcm.openwebuiclient.core.ReplyEvent
import com.maticcm.openwebuiclient.core.Role
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.BufferedSource

private const val MAX_JSON_BYTES = 16L * 1024 * 1024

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
internal fun JsonObject.toConversationSummary(): ConversationSummary = chatSummary()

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

internal fun JsonObject.toConversation(): Conversation = readConversationGraph(::normalizeCitationUrl)
internal fun branchConflict() = ApiException(409, "This conversation changed. Reopen it to see the latest replies.")
internal fun JsonObject.selectedLeaf(from: String, to: String): String = selectedChatLeaf(from, to)
internal fun Conversation.toChatPayload(existing: JsonObject?, timestampMillis: Long = System.currentTimeMillis()) =
    chatPatch(existing, timestampMillis)
internal fun ChatAttachment.toWireFile() = chatFile()
internal fun ChatMessage.toCompletionMessage() = completionMessage()

internal fun normalizeCitationUrl(raw: String): String? = raw.toHttpUrlOrNull()
    ?.takeIf { it.username.isEmpty() && it.password.isEmpty() }?.toString()

internal suspend fun Response.readChatEvents(emit: suspend (ReplyEvent) -> Unit) =
    readChatEvents(body?.source() ?: throw invalidResponse(), emit)

internal suspend fun readChatEvents(source: BufferedSource, emit: suspend (ReplyEvent) -> Unit) {
    val decoder = ReplyStreamDecoder(::normalizeCitationUrl)
    while (!decoder.done && !source.exhausted()) {
        val line = source.readUtf8LineStrict(MAX_EVENT_CHARS.toLong())
        decoder.feed(line).forEach { emit(it) }
    }
    decoder.end()
}
