package com.maticcm.openwebuiclient.core

private const val MODEL_REVOKED = "Your model access changed. Choose a model before sending."

/** A server invalidation must never reroute an existing conversation or unsent draft. */
fun ClientState.reconcileModelAccess(catalog: List<ChatModel>): ClientState {
    val retained = selectedModel?.let { previous -> catalog.find { it.id == previous.id } }
    val pristine = conversation == null && draft.isEmpty() && draftAttachments.isEmpty() && !isSending
    val next = retained ?: catalog.firstOrNull()?.takeIf { pristine && selectedModel == null && models.isEmpty() }
    val nextNotice = when {
        notice != null && notice != MODEL_REVOKED -> notice
        next != null || catalog.isEmpty() -> null
        !pristine -> MODEL_REVOKED
        else -> null
    }
    return copy(models = catalog, selectedModel = next, notice = nextNotice)
}

fun ClientState.chooseAvailableModel(model: ChatModel): ClientState =
    copy(selectedModel = model, notice = notice?.takeUnless { it == MODEL_REVOKED })
