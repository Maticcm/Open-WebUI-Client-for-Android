package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * In-memory FIFO owned by the session, independent of the call and its socket.
 * Access on one dispatcher. The caller publishes each returned chat before saving the next turn.
 */
class VoiceTurnQueue(private val identifier: () -> String) {
    private class Turn(val user: ChatMessage, val assistant: ChatMessage)
    private val turns = ArrayDeque<Turn>()
    private var generation = 0L
    private var profileId: String? = null
    private var leaf: String? = null
    private var saving = false
    private var ambiguousCreate = false
    var chatId: String? = null
        private set
    var failed = false
        private set
    val pending: Int get() = turns.size
    val canRetry: Boolean get() = failed && !ambiguousCreate && !saving

    fun transcript(): String = turns.joinToString("\n\n") {
        "You: ${it.user.text}\n\nAssistant: ${it.assistant.text}"
    }

    private fun ClientState.available() = destination == Destination.CHAT && !staleConversation

    private fun owns(state: ClientState) = state.available() && state.sessionGeneration == generation &&
        state.activeProfile?.id == profileId

    fun matches(state: ClientState): Boolean = owns(state) && state.conversation?.id == chatId &&
        state.conversation?.messages?.lastOrNull()?.id == leaf

    fun enqueue(state: ClientState, prompt: String, response: String, model: String): Boolean {
        if (!state.available() || prompt.isBlank() || response.isBlank()) return false
        if (turns.isEmpty()) {
            generation = state.sessionGeneration
            profileId = state.activeProfile?.id
            chatId = state.conversation?.id
            leaf = state.conversation?.messages?.lastOrNull()?.id
        } else if (!matches(state)) return false
        turns.addLast(Turn(
            ChatMessage(identifier(), Role.USER, prompt),
            ChatMessage(identifier(), Role.ASSISTANT, response, modelId = model),
        ))
        return true
    }

    fun discard() {
        turns.clear()
        chatId = null
        leaf = null
        profileId = null
        failed = false
        ambiguousCreate = false
        saving = false
    }

    private fun Conversation.confirms(turn: Turn): Boolean {
        if (id.isBlank() || (chatId != null && id != chatId)) return false
        val index = messages.indexOfFirst { it.id == turn.user.id }
        if (index < 0 || messages.getOrNull(index - 1)?.id != leaf) return false
        val reply = messages.getOrNull(index + 1) ?: return false
        return messages[index].role == Role.USER && reply.id == turn.assistant.id && reply.role == Role.ASSISTANT
    }

    private fun acknowledge(saved: Conversation) {
        chatId = saved.id
        leaf = turns.removeFirst().assistant.id
        failed = false
        ambiguousCreate = false
        saving = false
    }

    /** An unacknowledged /new has no idempotency key. Only the original message IDs prove success. */
    fun recover(state: ClientState): Boolean {
        val chat = state.conversation ?: return false
        if (!failed || saving || !owns(state) || !chat.confirms(turns.first())) return false
        acknowledge(chat)
        return true
    }

    suspend fun saveNext(
        state: ClientState,
        load: suspend (String) -> Conversation,
        save: suspend (Conversation) -> Conversation,
        retry: Boolean = false,
    ): Conversation? {
        val turn = turns.firstOrNull() ?: return null
        if (saving || !matches(state) || (failed && (!retry || !canRetry))) return null
        saving = true
        var creationStarted = false
        try {
            var base = state.conversation
            if (failed && base != null) {
                val latest = load(base.id)
                currentCoroutineContext().ensureActive()
                if (turns.firstOrNull() !== turn) return null
                if (latest.confirms(turn)) {
                    acknowledge(latest)
                    return latest
                }
                if (latest.id != chatId || latest.messages.lastOrNull()?.id != leaf ||
                    latest.messages.any { it.id == turn.user.id || it.id == turn.assistant.id }) {
                    throw ApiException(409, "The conversation changed. Reopen it before saving voice messages.")
                }
                base = latest
            }
            val chat = base ?: Conversation("", turn.user.text.take(64), emptyList())
            val request = chat.copy(messages = chat.messages + turn.user + turn.assistant, modelId = turn.assistant.modelId)
            currentCoroutineContext().ensureActive()
            creationStarted = base == null
            val saved = save(request)
            currentCoroutineContext().ensureActive()
            if (turns.firstOrNull() !== turn) return null
            if (!saved.confirms(turn)) throw ApiException(null, "The server did not confirm both voice messages.")
            acknowledge(saved)
            return saved
        } catch (error: Exception) {
            // A discarded request must never change a replacement queue or expire its account.
            if (turns.firstOrNull() !== turn) {
                currentCoroutineContext().ensureActive()
                return null
            }
            failed = true
            val rejected = error is ApiException && error.status in setOf(400, 401, 403, 404, 413, 422, 429)
            ambiguousCreate = creationStarted && !rejected
            throw error
        } finally {
            if (turns.firstOrNull() === turn) saving = false
        }
    }
}
