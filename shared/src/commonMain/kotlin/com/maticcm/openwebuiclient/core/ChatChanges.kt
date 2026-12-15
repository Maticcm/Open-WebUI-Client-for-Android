package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.*
import kotlin.time.TimeSource

/** A signal asks the consumer to reconcile with server history. Never append a socket payload. */
interface ChatChanges {
    fun changes(server: ServerEndpoint, token: String, openChat: Flow<String?>): Flow<ChatChange>
}

/** Only local connection establishment may invalidate all conversations. Access changes invalidate grants only. */
data class ChatChange(val id: String?, val history: Boolean, val conversation: Boolean,
                      val terminal: Boolean = false, val accessChanged: Boolean = false) {
    fun affects(chatId: String) = conversation && chatId.isNotBlank() && (id == null || id == chatId)
}

/** A terminal socket event may be the last one. Retry only its idempotent snapshot read.
 * Null denotes a timeout. Leave throttling and access errors to the caller. */
suspend fun <T : Any> readChatSnapshot(
    shouldRetry: () -> Boolean = { true },
    read: suspend () -> T?,
): T? {
    for (wait in listOf(1_000L, 3_000L)) {
        try {
            read()?.let { return it }
        } catch (failure: ApiException) {
            if (failure.status != null && failure.status !in listOf(408, 500, 502, 503, 504)) throw failure
        }
        kotlinx.coroutines.delay(wait)
        if (!shouldRetry()) return null
    }
    return read()
}

fun chatChange(packet: String): ChatChange? = decodeChange(packet, null)

/** One serial socket listener. OWUI can deliver a sequenced delta in both the
 * user's room and the shared chat room. Only suppress the matching second copy.
 * A sequence alone isn't an identity across runs, connections or messages. */
class ChatChangeFeed(private val clock: TimeSource = TimeSource.Monotonic) {
    private data class Delta(val chat: String, val message: String, val body: JsonObject)
    private data class Delivery(val shared: Boolean, val at: kotlin.time.TimeMark)
    private val unmatched = linkedMapOf<Delta, Delivery>()

    fun receive(packet: String): ChatChange? = decodeChange(packet, this)

    internal fun paired(chat: String, item: JsonObject, body: JsonObject): Boolean {
        val message = (item["message_id"] as? JsonPrimitive)
            ?.takeIf { it.isString && it.content.isNotBlank() }?.content ?: return false
        val sequence = body["sequence"] as? JsonPrimitive ?: return false
        if (sequence.isString || (sequence.longOrNull ?: 0) <= 0) return false
        val shared = item["shared"] == JsonPrimitive(true)
        val key = Delta(chat, message, body)
        val previous = unmatched.remove(key)
        if (previous != null && previous.shared != shared && previous.at.elapsedNow().inWholeSeconds < 5)
            return true
        if (unmatched.size >= 16) unmatched.remove(unmatched.keys.first())
        unmatched[key] = Delivery(shared, clock.markNow())
        return false
    }
}

private fun decodeChange(packet: String, feed: ChatChangeFeed?): ChatChange? {
    if (!packet.startsWith("42[") || packet.length > MAX_EVENT_CHARS) return null
    val event = try {
        Json.parseToJsonElement(packet.substring(2)) as? JsonArray
    } catch (_: IllegalArgumentException) {
        null
    } ?: return null
    if (event.firstOrNull() != JsonPrimitive("events")) return null
    val item = event.getOrNull(1) as? JsonObject ?: return null
    if ("chat_id" !in item && item["internal"] != JsonPrimitive(true) &&
        (item["data"] as? JsonObject)?.get("type") == JsonPrimitive("access:updated")) {
        return ChatChange(null, history = false, conversation = false, accessChanged = true)
    }
    val id = (item["chat_id"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content ?: return null
    if (item["internal"] == JsonPrimitive(true)) return null
    val data = item["data"] as? JsonObject ?: return null
    val body = data["data"] as? JsonObject
    if (body?.containsKey("chat_id") == true && body["chat_id"] != item["chat_id"]) return null
    return when ((data["type"] as? JsonPrimitive)?.content) {
        "chat:list" -> ChatChange(id, history = true, conversation = false)
        "chat:access", "chat:title", "chat:active", "chat:messages" -> ChatChange(id, history = true, conversation = true)
        "chat:message", "chat:reload" ->
            ChatChange(id, history = false, conversation = true)
        "chat:runs:cancel", "chat:message:error" ->
            ChatChange(id, history = false, conversation = true, terminal = true)
        "response:completion" -> {
            if (packet.length <= 8192 && body != null && feed?.paired(id, item, body) == true) return null
            ChatChange(id, history = false, conversation = true)
        }
        "chat:completion" -> if (body?.get("done") == JsonPrimitive(true) ||
            body?.get("error")?.let { it != JsonNull } == true) ChatChange(id, true, true, terminal = true) else null
        else -> null
    }
}
