package com.maticcm.openwebuiclient.core

import kotlinx.serialization.Serializable

/** Local recovery only. Never include private reasoning, citations or attachment contents. */
@Serializable
data class InterruptedReply private constructor(
    val chatId: String,
    val replyId: String,
    private val promptId: String,
    private val prompt: String,
    private val files: List<String>,
    private val modelId: String,
    private val text: String,
) {
    fun restore(chat: Conversation): Conversation? {
        val user = chat.messages.lastOrNull() ?: return null
        if (chat.id != chatId || user.role != Role.USER || user.id != promptId || user.text != prompt ||
            user.attachments.map { it.id } != files || chat.messages.any { it.id == replyId }) return null
        val answer = ChatMessage(replyId, Role.ASSISTANT, text, modelId = modelId)
        return chat.copy(messages = chat.messages + answer, unconfirmedReply = true, recovery = ReplyRecovery.RESTORED)
    }

    companion object {
        fun capture(chat: Conversation, answer: ChatMessage): InterruptedReply? {
            val user = chat.messages.lastOrNull() ?: return null
            if (chat.id.isBlank() || user.role != Role.USER || user.id.isBlank() || answer.role != Role.ASSISTANT ||
                answer.text.isBlank() || answer.id.isBlank() || answer.modelId.isNullOrBlank()) return null
            return InterruptedReply(chat.id, answer.id, user.id, user.text, user.attachments.map { it.id },
                answer.modelId, answer.text)
        }
    }
}
