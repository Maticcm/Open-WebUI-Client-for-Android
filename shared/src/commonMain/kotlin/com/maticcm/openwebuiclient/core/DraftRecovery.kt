package com.maticcm.openwebuiclient.core

/** A draft belongs to one signed-in session. Never merge unrelated files or prompt text. */
data class EditorDraft(val text: String = "", val files: List<ChatAttachment> = emptyList(), val modelId: String? = null) {
    val hasContent get() = text.isNotEmpty() || files.isNotEmpty()

    fun resolveModel(models: List<ChatModel>, savedId: String?): ChatModel? =
        models.firstOrNull { it.id == modelId } ?: models.firstOrNull { it.id == savedId }
}

/** One session, owned by its UI controller. Null is the new-chat editor. */
class ChatEditors {
    private val parked = linkedMapOf<String?, EditorDraft>()
    val inactive: Map<String?, EditorDraft> get() = parked
    private var choice: Pair<String, String>? = null

    fun select(chat: Conversation?, modelId: String?) {
        choice = if (chat != null && modelId != null && modelId != chat.modelId) chat.id to modelId else null
    }

    fun saved(chat: Conversation?) {
        val selected = choice ?: return
        if (chat?.id == selected.first && chat.modelId == selected.second) choice = null
    }

    fun active(state: ClientState): EditorDraft {
        val chat = state.conversation
        val explicit = choice?.takeIf { it.first == chat?.id && it.second != chat.modelId }?.second
        // The catalog fallback for a retired model isn't a deliberate selection.
        val model = if (chat == null || state.draft.isNotBlank() || state.draftAttachments.isNotEmpty())
            state.selectedModel?.id else explicit
        return EditorDraft(state.draft, state.draftAttachments, model)
    }

    fun retain(id: String?, editor: EditorDraft) {
        if (!editor.hasContent && editor.modelId == null) {
            parked.remove(id)
            return
        }
        parked[id] = editor
        if (parked.size > 24) {
            val victim = parked.entries.firstOrNull { !it.value.hasContent } ?: return
            parked.remove(victim.key)
        }
    }

    fun take(id: String?) = parked.remove(id)

    fun switch(state: ClientState, target: Conversation?, fromTemporary: Boolean = false,
               toTemporary: Boolean = false): EditorDraft {
        val source = state.conversation?.id
        val editor = when {
            !fromTemporary && !toTemporary && source == target?.id -> active(state)
            else -> {
                // Take the destination first so opening the oldest draft at capacity cannot evict it.
                val next = if (toTemporary) null else take(target?.id)
                if (!fromTemporary) retain(source, active(state))
                next ?: EditorDraft()
            }
        }
        select(target, editor.modelId)
        return editor
    }

    fun clear() {
        choice = null
        parked.clear()
    }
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
        conversation = null, staleConversation = false, serverRuns = null,
        notice = if (active.hasContent) "Chat unavailable. Your draft is now in a new chat." else "This chat is no longer available.",
    )
}
