package com.maticcm.openwebuiclient.core

enum class RunProtocol { RUNS, TASKS }

/** The server accepts chat-wide cancellation only. Bind consent to the observed work. */
data class ServerRuns(val chatId: String, val ids: Set<String>, val protocol: RunProtocol) {
    init {
        require(chatId.isNotBlank() && ids.none(String::isBlank))
    }
}

fun ClientState.canStopRuns(action: ClientAction.CancelServerRuns): Boolean =
    destination == Destination.CHAT && !isBusy && !isStreaming && !pendingUserSave && !staleConversation &&
        conversation?.unconfirmedReply == false && conversation.id == action.expected.chatId &&
        sessionGeneration == action.generation && serverRuns == action.expected && action.expected.ids.isNotEmpty()
