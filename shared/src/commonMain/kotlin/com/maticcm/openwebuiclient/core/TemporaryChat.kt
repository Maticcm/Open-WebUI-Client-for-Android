package com.maticcm.openwebuiclient.core

/** A unique local identity fences off delayed composer callbacks and never enters history. */
fun ChatEditors.beginTemporaryChat(state: ClientState, identity: String): ClientState? {
    if (!state.temporaryChatAllowed || state.pendingUserSave || state.unsavedVoice != null ||
        state.isStreaming || state.queuedTurns.isNotEmpty() || identity.isBlank()) return null
    val chat = Conversation("temporary-$identity", "Temporary chat", emptyList(), state.selectedModel?.id)
    switch(state, chat, fromTemporary = state.isTemporary, toTemporary = true)
    return state.copy(isTemporary = true, conversation = chat, draft = "", draftAttachments = emptyList(),
        staleConversation = false, serverRuns = null, titleSuggestion = null, attachmentError = null,
        extensions = ChatExtensionSelection(), extensionError = null, notice = null)
}

/** A write already scheduled before switching may run while the temporary editor is visible. */
fun ChatEditors.forEachRecoverableDraft(state: ClientState, retain: (String?, EditorDraft) -> Unit) {
    fun emit(id: String?, editor: EditorDraft) {
        if (editor.text.isNotBlank() || editor.files.isNotEmpty() || (id != null && editor.modelId != null))
            retain(id, editor)
    }
    val activeId = state.conversation?.id
    for ((id, editor) in inactive) if (state.isTemporary || id != activeId) emit(id, editor)
    if (!state.isTemporary) emit(activeId, active(state))
    state.alternateDrafts.forEach { emit(null, it) }
}
