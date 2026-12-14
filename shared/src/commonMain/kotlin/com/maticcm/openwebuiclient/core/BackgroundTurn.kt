package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.*

/** A prepared operation is single use. An ambiguous write must be reconciled by user message ID. */
interface BackgroundTurns {
    suspend fun prepareBackgroundTurn(
        server: ServerEndpoint, token: String, previous: Conversation?,
        model: String, user: ChatMessage, answerId: String,
    ): suspend () -> ServerRuns
}

fun ClientState.backgroundAction(): ClientAction.SendInBackground? {
    if (destination != Destination.CHAT || isBusy || isStreaming || isTemporary || temporaryChatEnforced ||
        pendingUserSave || staleConversation || selectedModel == null || draft.isBlank() ||
        draftAttachments.isNotEmpty() || !extensions.isEmpty || (activeServerRuns ?: 0) > 0) return null
    val profile = activeProfile ?: return null
    if (profile.version?.removePrefix("v")?.startsWith("0.14.") != true) return null
    val chat = conversation
    val tail = chat?.messages?.lastOrNull()
    if (chat != null && (!chat.supportsBranchEdits || chat.unconfirmedReply || chat.pendingTurns.isNotEmpty() ||
            tail?.role != Role.ASSISTANT || tail.serverDone == false)) return null
    return ClientAction.SendInBackground(chat?.id, tail?.id, sessionGeneration)
}

fun backgroundTurnBody(
    sid: String, previous: Conversation?, model: String, user: ChatMessage, answerId: String, timestamp: Long,
): JsonObject = buildJsonObject {
    require(user.role == Role.USER && user.text.isNotBlank() && user.attachments.isEmpty())
    require(listOf(sid, model, user.id, answerId).all { it.isNotBlank() } && user.id != answerId)
    val parent = previous?.let { JsonPrimitive(it.messages.last().id) } ?: JsonNull
    put("session_id", sid)
    if (previous != null) put("chat_id", previous.id)
    else putJsonObject("background_tasks") {
        // Use the first message as the title without starting a separate model request.
        put("title_generation", false)
    }
    put("parent_id", parent)
    put("id", answerId)
    put("model", model)
    put("stream", true)
    putJsonObject("user_message") {
        put("id", user.id)
        put("parentId", parent)
        put("role", "user")
        put("content", user.text)
        put("timestamp", timestamp)
    }
    put("messages", JsonArray((previous?.messages.orEmpty() + user).map(ChatMessage::completionMessage)))
}

fun JsonObject.backgroundReceipt(expectedChat: String?): ServerRuns {
    fun invalid(): Nothing = throw ApiException(null, "Could not confirm the background response. Check history before retrying.")
    fun JsonElement?.id() = (this as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content ?: invalid()
    val chat = get("chat_id").id()
    if (get("status") != JsonPrimitive(true) || (expectedChat != null && chat != expectedChat)) invalid()
    val ids = get("run_ids") as? JsonArray ?: invalid()
    if (ids.size !in 1..1000) invalid()
    return ServerRuns(chat, ids.map { it.id() }.toSet(), RunProtocol.RUNS)
}
