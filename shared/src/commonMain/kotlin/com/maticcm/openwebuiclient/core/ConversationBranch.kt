package com.maticcm.openwebuiclient.core

/** Reuse the user's latest prompt while preserving the previous reply as a server-side sibling. */
fun Conversation.replyBranch(modelId: String): Conversation? {
    val lastPrompt = messages.indexOfLast { it.role == Role.USER }
    if (lastPrompt < 0 || modelId.isBlank()) return null
    return copy(messages = messages.take(lastPrompt + 1), modelId = modelId)
}

/** A revision creates a sibling and never rewrites the original node or its descendants. */
fun Conversation.reviseTurn(messageId: String, text: String, newId: String, model: String?): ChatMessage? {
    if (!supportsBranchEdits || newId.isBlank() || messages.any { it.id == newId }) return null
    val original = messages.find { it.id == messageId } ?: return null
    if (original.attachments.isNotEmpty() || text.isBlank() || text == original.text || text.length > 12_000) return null
    if (original.role == Role.USER && model.isNullOrBlank()) return null
    return ChatMessage(newId, original.role, text,
        modelId = if (original.role == Role.ASSISTANT) original.modelId ?: model else model)
}
