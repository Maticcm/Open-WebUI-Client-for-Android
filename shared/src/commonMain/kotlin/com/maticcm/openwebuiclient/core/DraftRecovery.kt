package com.maticcm.openwebuiclient.core

/** A draft belongs to one signed-in session. Never merge unrelated files or prompt text. */
data class EditorDraft(val text: String = "", val files: List<ChatAttachment> = emptyList(), val modelId: String? = null) {
    val hasContent get() = text.isNotEmpty() || files.isNotEmpty()
}

private fun ClientState.editor() = EditorDraft(draft, draftAttachments, selectedModel?.id)

private fun ClientState.showEditor(editor: EditorDraft, others: List<EditorDraft>) = copy(
    draft = editor.text, draftAttachments = editor.files, attachmentError = null,
    selectedModel = models.firstOrNull { it.id == editor.modelId } ?: selectedModel,
    alternateDrafts = others,
)

fun ClientState.switchDraft(): ClientState {
    if (conversation != null || isBusy || isStreaming || pendingUserSave || alternateDrafts.isEmpty()) return this
    val current = editor()
    val remaining = alternateDrafts.drop(1)
    return showEditor(alternateDrafts.first(), if (current.hasContent) remaining + current else remaining)
}

fun ClientState.withoutUnavailableChat(id: String, welcome: EditorDraft?): ClientState {
    val pruned = copy(history = history.filterNot { it.id == id },
        archivedHistory = archivedHistory?.filterNot { it.id == id })
    if (conversation?.id != id) return pruned
    val active = editor()
    val other = welcome?.takeIf { it.hasContent }
    val keep = if (active.hasContent && other != null) listOf(other) + alternateDrafts else alternateDrafts
    return pruned.showEditor(if (active.hasContent) active else welcome ?: EditorDraft(), keep).copy(
        conversation = null, staleConversation = false, activeServerRuns = null,
        notice = if (active.hasContent) "Chat unavailable. Your draft is now in a new chat." else "This chat is no longer available.",
    )
}
