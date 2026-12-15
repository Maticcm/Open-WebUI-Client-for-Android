package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.*

/** A preflight read found a different active branch. No write has been attempted. */
class ConversationChanged(val latest: Conversation) :
    ApiException(409, "Conversation changed. Reopen it before sending.")

private fun List<ChatAttachment>.matchesFiles(expected: List<ChatAttachment>) =
    size == expected.size && indices.all { this[it].id == expected[it].id }

private fun ChatMessage.matchesReceipt(expected: ChatMessage) =
    id == expected.id && role == expected.role && text == expected.text &&
        attachments.matchesFiles(expected.attachments)

/** Recovery can find the prompt below a newer reply or still queued on the server. */
fun Conversation.confirmsPrompt(prompt: ChatMessage): Boolean =
    prompt.role == Role.USER && (messages.any { it.matchesReceipt(prompt) } ||
        pendingTurns.any { it.chatId == id && it.id == prompt.id && it.text == prompt.text &&
            it.files.matchesFiles(prompt.attachments) })

private fun Conversation.requireReceipt(message: ChatMessage) {
    // A mismatched POST response is ambiguous. Keep the recovery record.
    if (messages.lastOrNull()?.matchesReceipt(message) != true)
        throw ApiException(null, "Message save could not be confirmed. Check history before retrying.")
}

/** Per-account transport. Pass path segments separately so URL prefixes and escaping stay native. */
fun interface ConversationTransport {
    suspend fun exchange(path: List<String>, body: JsonObject?, delete: Boolean): JsonElement
}

class ConversationRepository(
    private val transport: ConversationTransport,
    private val normalizeCitation: (String) -> String?,
) {
    private suspend fun call(id: String, body: JsonObject? = null, operation: String? = null): JsonObject {
        require(id.isNotBlank())
        val result = transport.exchange(listOfNotNull(id, operation), body, false) as? JsonObject
            ?: invalid()
        if (result["id"] != JsonPrimitive(id)) invalid()
        return result
    }

    private fun invalid(): Nothing = throw ApiException(null, "The server returned an unexpected response.")

    suspend fun load(id: String) = call(id).readConversationGraph(normalizeCitation)

    suspend fun selectBranch(id: String, fromMessageId: String, toMessageId: String): Conversation {
        fun conflict(): Nothing = throw ApiException(409, "This conversation changed. Reopen it to see the latest replies.")
        if (id.isBlank() || fromMessageId.isBlank() || toMessageId.isBlank()) conflict()
        val leaf = call(id).selectedChatLeaf(fromMessageId, toMessageId)
        val patch = buildJsonObject {
            putJsonObject("chat") { putJsonObject("history") { put("currentId", leaf) } }
        }
        val response = call(id, patch)
        if (response["current_message_id"] != JsonPrimitive(leaf)) conflict()
        return response.readConversationGraph(normalizeCitation).also { chat ->
            if (chat.messages.lastOrNull()?.id != leaf || chat.messages.none { it.id == toMessageId }) conflict()
        }
    }

    suspend fun rename(id: String, title: String): Conversation {
        require(title.isNotBlank())
        val body = buildJsonObject { putJsonObject("chat") { put("title", title.trim()) } }
        return call(id, body).readConversationGraph(normalizeCitation)
    }

    suspend fun pin(id: String, target: Boolean) = flag(id, "pin", target) { it.pinned }
    suspend fun archive(id: String, target: Boolean) = flag(id, "archive", target) { it.archived }

    private suspend fun flag(
        id: String, operation: String, target: Boolean, current: (ConversationSummary) -> Boolean,
    ): ConversationSummary {
        val chat = call(id).chatSummary()
        if (current(chat) == target) return chat
        // Both endpoints toggle. A missing acknowledgement must never replay the mutation.
        return call(id, buildJsonObject {}, operation).chatSummary()
    }

    suspend fun delete(id: String) {
        require(id.isNotBlank())
        if (transport.exchange(listOf(id), null, true) != JsonPrimitive(true))
            throw ApiException(null, "Deletion was not confirmed. Refresh your chats before trying again.")
    }

    suspend fun save(conversation: Conversation, now: Long): Conversation {
        val raw = conversation.id.takeIf { it.isNotEmpty() }?.let { call(it) }
        return write(conversation, raw, now).also { saved ->
            if (raw == null) conversation.messages.lastOrNull()?.takeIf { it.role == Role.USER }
                ?.let(saved::requireReceipt)
        }
    }

    /** Direct streaming clients persist one new node per acknowledgement. */
    suspend fun append(base: Conversation?, message: ChatMessage, model: String, now: Long): Conversation {
        val raw = base?.let { call(it.id) }
        if (raw?.get("write_access") == JsonPrimitive(false))
            throw ApiException(403, "This chat is read-only.")
        val latest = raw?.readConversationGraph(normalizeCitation)
        if (latest != null && base != null && (latest.messages.size != base.messages.size ||
                latest.messages.indices.any { index ->
                    val old = base.messages[index]
                    val fresh = latest.messages[index]
                    old.id != fresh.id || old.role != fresh.role || old.text != fresh.text ||
                        old.attachments != fresh.attachments
                })) throw ConversationChanged(latest)
        val previous = latest ?: Conversation("", message.text.lineSequence().first().take(72), emptyList())
        val next = previous.copy(messages = previous.messages + message, modelId = model)
        return try {
            write(next, raw, now).also { it.requireReceipt(message) }
        } catch (failure: Exception) {
            // A dropped response can follow a committed write. Never replay the POST
            // or guess which newly created chat belongs to this request.
            if (failure is CancellationException || base == null ||
                (failure is ApiException && failure.status != null && failure.status < 500)
            ) throw failure
            currentCoroutineContext().ensureActive()
            val recovered = try {
                load(base.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                throw failure
            }
            // A different ancestor or a newer leaf requires explicit review.
            if (recovered.messages.size != next.messages.size ||
                next.messages.indices.any { !recovered.messages[it].matchesReceipt(next.messages[it]) }
            ) throw failure
            recovered
        }
    }

    private suspend fun write(chat: Conversation, raw: JsonObject?, now: Long): Conversation {
        val body = chat.chatPatch(raw, now)
        val result = if (raw == null) {
            transport.exchange(listOf("new"), body, false) as? JsonObject ?: invalid()
        } else call(chat.id, body)
        return result.readConversationGraph(normalizeCitation)
    }
}
