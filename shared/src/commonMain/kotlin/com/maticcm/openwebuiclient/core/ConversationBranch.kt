package com.maticcm.openwebuiclient.core

/** Reuse the user's latest prompt while preserving the previous reply as a server-side sibling. */
fun Conversation.replyBranch(modelId: String): Conversation? {
    val lastPrompt = messages.indexOfLast { it.role == Role.USER }
    if (lastPrompt < 0 || modelId.isBlank()) return null
    return copy(messages = messages.take(lastPrompt + 1), modelId = modelId)
}
