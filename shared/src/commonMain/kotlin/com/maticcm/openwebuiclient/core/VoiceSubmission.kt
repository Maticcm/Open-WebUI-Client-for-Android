package com.maticcm.openwebuiclient.core

/** A permission prompt can outlive the editor that launched it. Never persist this snapshot. */
class VoiceCaptureTarget(state: ClientState, val handsFree: Boolean) {
    private val profile = state.activeProfile
    private val owner = state.captureSessionId
    private val generation = state.sessionGeneration
    private val chat = state.conversation?.id
    private val leaf = state.conversation?.messages?.lastOrNull()?.id
    private val model = state.selectedModel?.id
    private val draft = state.draft
    private val attachments = state.draftAttachments.toList()

    fun matches(state: ClientState): Boolean =
        state.destination == Destination.CHAT && !state.staleConversation && !state.restoringSession &&
            !state.isBusy && !state.isSending && !state.isStreaming &&
            profile == state.activeProfile && owner == state.captureSessionId && generation == state.sessionGeneration &&
            chat == state.conversation?.id && leaf == state.conversation?.messages?.lastOrNull()?.id &&
            model == state.selectedModel?.id && draft == state.draft && attachments == state.draftAttachments
}

private fun ClientState.acceptsVoiceSubmission() =
    destination == Destination.CHAT && !isBusy && !isSending && !isStreaming &&
        !restoringSession && !pendingUserSave && !staleConversation && conversation?.unconfirmedReply != true &&
        (activeServerRuns ?: 0) == 0 && selectedModel != null && attachmentsSupported &&
        attachmentProgress == null && attachmentError == null

/** Recheck the destination after the editor has accepted the transcript. Never replay a send. */
fun ClientState.canSubmitTranscript(before: ClientState, transcript: String): Boolean =
    before.acceptsVoiceSubmission() && acceptsVoiceSubmission() &&
        sessionGeneration == before.sessionGeneration && captureSessionId == before.captureSessionId &&
        activeProfile?.id == before.activeProfile?.id && conversation?.id == before.conversation?.id &&
        conversation?.messages?.lastOrNull()?.id == before.conversation?.messages?.lastOrNull()?.id &&
        selectedModel?.id == before.selectedModel?.id && draftAttachments == before.draftAttachments &&
        transcript.isNotBlank() && transcript.length <= 12_000 && draft == transcript
