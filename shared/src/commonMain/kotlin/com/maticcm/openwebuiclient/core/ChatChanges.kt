package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.*

/** A signal asks the consumer to reconcile with server history. Never append a socket payload. */
interface ChatChanges {
    fun changes(server: ServerEndpoint, token: String, chatId: String): Flow<Unit>
}

fun invalidatesChat(packet: String, chatId: String): Boolean {
    if (chatId.isBlank() || !packet.startsWith("42[") || packet.length > MAX_EVENT_CHARS) return false
    val event = try {
        Json.parseToJsonElement(packet.substring(2)) as? JsonArray
    } catch (_: IllegalArgumentException) {
        null
    } ?: return false
    if (event.firstOrNull() != JsonPrimitive("events")) return false
    val item = event.getOrNull(1) as? JsonObject ?: return false
    if (item["chat_id"] != JsonPrimitive(chatId) || item["internal"] == JsonPrimitive(true)) return false
    val data = item["data"] as? JsonObject ?: return false
    val body = data["data"] as? JsonObject
    if (body?.containsKey("chat_id") == true && body["chat_id"] != item["chat_id"]) return false
    return when ((data["type"] as? JsonPrimitive)?.content) {
        "chat:message", "chat:messages", "chat:reload", "chat:active", "chat:runs:cancel",
        "chat:message:error", "response:completion", "chat:title" -> true
        "chat:completion" -> body?.get("done") == JsonPrimitive(true) ||
            body?.get("error")?.let { it != JsonNull } == true
        else -> false
    }
}
