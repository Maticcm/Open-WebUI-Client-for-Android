package com.maticcm.openwebuiclient.core

interface ChatReadGateway {
    /** A single owned chat. Returns server time in seconds after confirmation. */
    suspend fun markChatRead(server: ServerEndpoint, token: String, id: String): Long

    suspend fun markChatUnread(server: ServerEndpoint, token: String, id: String)

    /** Updates all owned, non-archived, non-internal chats. Returns the server row count. */
    suspend fun markAllChatsRead(server: ServerEndpoint, token: String): Int
}

/** Missing projections are unknown. Both an explicit null and the unread action map to zero. */
fun ConversationSummary.isUnread(activeId: String?): Boolean {
    val readAt = lastReadAt ?: return false
    // Archive projections on both supported versions supply a placeholder null.
    return !archived && id != activeId && (readAt == 0L || (updatedAt != null && updatedAt > readAt))
}

/** Mirrors the server's mark-all operation without trusting the device clock. */
fun ConversationSummary.markedRead(): ConversationSummary =
    if (archived) this else copy(lastReadAt = updatedAt)
