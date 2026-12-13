package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VoiceSubmissionTest {
    private val chat = Conversation("one", "Chat", listOf(ChatMessage("a", Role.USER, "Question")))
    private val before = ClientState(
        destination = Destination.CHAT, selectedModel = ChatModel("model", "Model"),
        activeProfile = ServerProfile("server", "Server", ServerEndpoint("https://example.test")),
        captureSessionId = "owner", conversation = chat, draft = "Existing",
    )
    private val text = "Existing transcript"
    private val ready = before.copy(draft = text)

    @Test fun delayedPermissionBelongsToTheOriginalEditorAndSession() {
        val target = VoiceCaptureTarget(before, handsFree = false)
        assertTrue(target.matches(before))
        assertTrue(target.matches(before.copy(conversation = chat.copy(title = "Renamed"))))
        assertFalse(target.matches(ready))
        assertFalse(target.matches(before.copy(captureSessionId = "replacement")))
        assertFalse(target.matches(before.copy(sessionGeneration = 3)))
        assertFalse(target.matches(before.copy(activeProfile = null)))
        assertFalse(target.matches(before.copy(conversation = chat.copy(id = "another"))))
        assertFalse(target.matches(before.copy(conversation = chat.copy(messages = emptyList()))))
        assertFalse(target.matches(before.copy(destination = Destination.SETTINGS)))
        assertFalse(target.matches(before.copy(selectedModel = null)))
        assertFalse(target.matches(before.copy(isStreaming = true)))
        assertFalse(target.matches(before.copy(draftAttachments = listOf(ChatAttachment("1", "a.txt", "text/plain")))))
        val welcome = before.copy(conversation = null, draft = "")
        val call = VoiceCaptureTarget(welcome, handsFree = true)
        assertTrue(call.matches(welcome))
        assertFalse(call.matches(welcome.copy(conversation = chat)))
    }

    @Test fun onlyTheOriginalEditorCanSend() {
        assertTrue(ready.canSubmitTranscript(before, text))
        assertTrue(ready.copy(conversation = null).canSubmitTranscript(before.copy(conversation = null), text))
        for (changed in listOf(
            ready.copy(sessionGeneration = 2),
            ready.copy(captureSessionId = "another"),
            ready.copy(activeProfile = null),
            ready.copy(destination = Destination.SETTINGS),
            ready.copy(conversation = null),
            ready.copy(conversation = chat.copy(id = "two")),
            ready.copy(conversation = chat.copy(messages = listOf(ChatMessage("b", Role.USER, "Question")))),
            ready.copy(selectedModel = ChatModel("other", "Model")),
            ready.copy(draft = "Edit"),
            ready.copy(fileUploadAllowed = true, draftAttachments = listOf(ChatAttachment("1", "a.txt", "text/plain"))),
        )) assertFalse(changed.canSubmitTranscript(before, text))
    }

    @Test fun busyOrUnconfirmedAtEitherCheckRequiresManualReview() {
        for (blocked in listOf(
            ready.copy(isBusy = true), ready.copy(isSending = true), ready.copy(isStreaming = true),
            ready.copy(staleConversation = true), ready.copy(pendingUserSave = true),
            ready.copy(restoringSession = true), ready.copy(attachmentError = "Upload failed"),
            ready.copy(attachmentProgress = AttachmentProgress("a.txt", AttachmentStage.UPLOADING)),
            ready.copy(conversation = chat.copy(unconfirmedReply = true)),
            ready.copy(serverRuns = ServerRuns(chat.id, setOf("run"), RunProtocol.RUNS)),
        )) {
            assertFalse(blocked.canSubmitTranscript(before, text))
            assertFalse(ready.canSubmitTranscript(blocked, text))
        }
        val oversized = "x".repeat(12_001)
        assertFalse(ready.copy(draft = oversized).canSubmitTranscript(before, oversized))
        assertFalse(ready.copy(draft = "").canSubmitTranscript(before, ""))
    }
}
