package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.*

/** A signal asks the consumer to reconcile with server history. Never append a socket payload. */
interface ChatChanges {
    fun changes(server: ServerEndpoint, token: String, openChat: Flow<String?>): Flow<ChatChange>
}

/** A null ID is reserved for local connection establishment, never an unscoped server event. */
data class ChatChange(val id: String?, val history: Boolean, val conversation: Boolean) {
    fun affects(chatId: String) = conversation && chatId.isNotBlank() && (id == null || id == chatId)
}

fun chatChange(packet: String): ChatChange? {
    if (!packet.startsWith("42[") || packet.length > MAX_EVENT_CHARS) return null
    val event = try {
        Json.parseToJsonElement(packet.substring(2)) as? JsonArray
    } catch (_: IllegalArgumentException) {
        null
    } ?: return null
    if (event.firstOrNull() != JsonPrimitive("events")) return null
    val item = event.getOrNull(1) as? JsonObject ?: return null
    val id = (item["chat_id"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content ?: return null
    if (item["internal"] == JsonPrimitive(true)) return null
    val data = item["data"] as? JsonObject ?: return null
    val body = data["data"] as? JsonObject
    if (body?.containsKey("chat_id") == true && body["chat_id"] != item["chat_id"]) return null
    return when ((data["type"] as? JsonPrimitive)?.content) {
        "chat:list" -> ChatChange(id, history = true, conversation = false)
        "chat:access", "chat:title", "chat:active", "chat:messages" -> ChatChange(id, history = true, conversation = true)
        "chat:message", "chat:reload", "chat:runs:cancel", "chat:message:error",
        "response:completion" -> ChatChange(id, history = false, conversation = true)
        "chat:completion" -> if (body?.get("done") == JsonPrimitive(true) ||
            body?.get("error")?.let { it != JsonNull } == true) ChatChange(id, true, true) else null
        else -> null
    }
}
