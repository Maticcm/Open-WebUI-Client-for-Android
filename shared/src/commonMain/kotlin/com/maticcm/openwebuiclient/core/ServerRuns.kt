package com.maticcm.openwebuiclient.core

enum class RunProtocol { RUNS, TASKS }

/** The server accepts chat-wide cancellation only. Bind consent to the observed work. */
data class ServerRuns(val chatId: String, val ids: Set<String>, val protocol: RunProtocol) {
    init {
        require(chatId.isNotBlank() && ids.none(String::isBlank))
    }
}

/** Completed assistant leaves can still have background title or follow-up work. */
fun ServerRuns.forReply(chat: Conversation): ServerRuns {
    require(chat.id == chatId)
    val tail = chat.messages.lastOrNull()
    return if (tail?.role == Role.ASSISTANT && tail.serverDone == true && ids.isNotEmpty())
        copy(ids = emptySet()) else this
}

fun ClientState.canStopRuns(action: ClientAction.CancelServerRuns): Boolean =
    destination == Destination.CHAT && !isBusy && !isStreaming && !pendingUserSave && !staleConversation &&
        conversation?.unconfirmedReply == false && conversation.id == action.expected.chatId &&
        sessionGeneration == action.generation && serverRuns == action.expected && action.expected.ids.isNotEmpty()
