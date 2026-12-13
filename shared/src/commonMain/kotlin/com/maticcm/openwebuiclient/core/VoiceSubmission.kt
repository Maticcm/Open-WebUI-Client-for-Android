package com.maticcm.openwebuiclient.core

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
