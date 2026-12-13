package com.maticcm.openwebuiclient.core

import kotlin.test.*

class DraftRecoveryTest {
    private val first = ChatModel("a", "First")
    private val second = ChatModel("b", "Second")
    private val file = ChatAttachment("one", "first.txt", "text/plain")
    private val other = ChatAttachment("two", "other.txt", "text/plain")
    private val state = ClientState(conversation = Conversation("lost", "Lost", emptyList()),
        models = listOf(first, second), selectedModel = first, draft = "First draft", draftAttachments = listOf(file))
    private val welcome = EditorDraft("Other draft", listOf(other), second.id)

    @Test fun recoveryKeepsEachDraftWithItsFilesAndModel() {
        val recovered = state.withoutUnavailableChat("lost", welcome)
        assertNull(recovered.conversation)
        assertEquals(listOf(file), recovered.draftAttachments)
        assertEquals(first, recovered.selectedModel)
        val swapped = recovered.switchDraft()
        assertEquals(welcome.text, swapped.draft)
        assertEquals(welcome.files, swapped.draftAttachments)
        assertEquals(second, swapped.selectedModel)
        assertEquals(recovered, swapped.switchDraft())
        assertEquals(recovered.copy(isBusy = true), recovered.copy(isBusy = true).switchDraft())
        assertEquals(state, state.withoutUnavailableChat("different", null))
    }

    @Test fun emptyDraftDoesNotCreateAnotherDraft() {
        val restored = state.copy(draft = "", draftAttachments = emptyList()).withoutUnavailableChat("lost", welcome)
        assertEquals(welcome.text, restored.draft)
        assertTrue(restored.alternateDrafts.isEmpty())
        assertEquals(restored, restored.switchDraft())
    }
}
