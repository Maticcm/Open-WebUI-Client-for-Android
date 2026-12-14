package com.maticcm.openwebuiclient.core

interface ServerTurnQueue {
    /** Read-only checks precede recording a pending write. Invoke the returned submission once. */
    suspend fun prepareQueuedTurn(
        server: ServerEndpoint, token: String, chatId: String, parentId: String,
        model: String, user: ChatMessage, answerId: String,
    ): suspend () -> Unit
}

fun ClientState.canQueueOnServer(): Boolean {
    val chat = conversation ?: return false
    val runs = serverRuns ?: return false
    val tail = chat.messages.lastOrNull() ?: return false
    return destination == Destination.CHAT && !isBusy && !isStreaming && !pendingUserSave && !staleConversation &&
        !chat.unconfirmedReply && chat.supportsBranchEdits && runs.protocol == RunProtocol.RUNS &&
        runs.chatId == chat.id && runs.ids.isNotEmpty() && tail.role == Role.ASSISTANT && tail.serverDone == false &&
        selectedModel != null && attachmentsSupported && (draft.isNotBlank() || draftAttachments.isNotEmpty())
}

/** Server queue entries are children of the visible leaf, never part of the current prompt. */
data class PendingTurn(val chatId: String, val parentId: String, val id: String, val text: String,
    val files: List<ChatAttachment> = emptyList())

suspend fun OpenWebUiGateway.removePendingTurn(
    server: ServerEndpoint, token: String, turn: PendingTurn,
): Conversation {
    if (!getChatPermissions(server, token).deleteMessages)
        throw ApiException(403, "Message removal is no longer allowed.")
    val latest = loadConversation(server, token, turn.chatId)
    if (!latest.supportsBranchEdits || latest.messages.lastOrNull()?.id != turn.parentId ||
        turn !in latest.pendingTurns) throw ApiException(409, "The queue changed. Refresh this chat before trying again.")
    // The upstream route has no conditional delete. Never retry a failed write.
    return try {
        deleteMessage(server, token, turn.chatId, turn.id)
    } catch (failure: ApiException) {
        if (failure.status != 401) throw failure
        getChatPermissions(server, token)
        throw ApiException(403, "You cannot remove this queued message.")
    }
}

/** Direct-stream follow-ups live only in this client session. */
data class QueuedTurn(val id: String, val generation: Long, val chatId: String, val replyId: String,
    val modelId: String, val text: String)

val ClientState.chatQueue: List<QueuedTurn>
    get() = queuedTurns.filter { it.generation == sessionGeneration && it.chatId == conversation?.id }

private fun List<QueuedTurn>.combined() = joinToString("\n\n") { it.text }

fun ClientState.queueDraft(id: String): ClientState {
    val chat = conversation ?: return this
    val reply = chat.messages.lastOrNull() ?: return this
    val model = selectedModel ?: return this
    if (destination != Destination.CHAT || !isStreaming || reply.role != Role.ASSISTANT || chat.id.isBlank() ||
        staleConversation || pendingUserSave || (reply.modelId != null && reply.modelId != model.id) || draft.isBlank() || draftAttachments.isNotEmpty() ||
        queuedTurns.size >= 20 || queuedTurns.any { it.id == id }) return this
    val entry = QueuedTurn(id, sessionGeneration, chat.id, reply.id, model.id, draft.trim())
    if ((chatQueue + entry).combined().length > 12_000) return this
    return copy(queuedTurns = queuedTurns + entry, draft = "")
}

fun ClientState.removeQueued(id: String): ClientState {
    val item = chatQueue.singleOrNull { it.id == id } ?: return this
    return copy(queuedTurns = queuedTurns - item)
}

fun ClientState.moveQueuedEarlier(id: String): ClientState {
    val items = chatQueue
    val index = items.indexOfFirst { it.id == id }
    if (index <= 0) return this
    val previous = items[index - 1]
    val moving = items[index]
    return copy(queuedTurns = queuedTurns.map { when (it) {
        moving -> previous
        previous -> moving
        else -> it
    } })
}

fun ClientState.restoreQueued(id: String): ClientState {
    val item = chatQueue.singleOrNull { it.id == id } ?: return this
    if (draft.isNotEmpty() || draftAttachments.isNotEmpty() || pendingUserSave) return this
    return removeQueued(id).copy(draft = item.text)
}

/** Called only after our own stream and its server save both finish successfully. */
fun ClientState.consumeQueue(replyId: String): ClientState {
    val items = chatQueue
    if (items.isEmpty() || destination != Destination.CHAT || isBusy || isStreaming || staleConversation ||
        pendingUserSave || draft.isNotEmpty() || draftAttachments.isNotEmpty() || (activeServerRuns ?: 0) > 0 ||
        conversation?.messages?.lastOrNull()?.id != replyId || conversation.unconfirmedReply ||
        items.any { it.replyId != replyId || it.modelId != selectedModel?.id }) return this
    return copy(queuedTurns = queuedTurns - items.toSet(), draft = items.combined())
}
