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

    @Test fun openingOldestAtCapacityKeepsBothEditors() {
        val editors = ChatEditors()
        repeat(24) { editors.retain("$it", EditorDraft("draft $it")) }
        val oldest = Conversation("0", "Oldest", emptyList())
        assertEquals("draft 0", editors.switch(state, oldest).text)
        assertEquals(24, editors.inactive.size)
        assertEquals(state.draft, editors.inactive["lost"]?.text)
        assertEquals(listOf(file), editors.inactive["lost"]?.files)
    }

    @Test fun temporaryTextNeverReplacesTheWelcomeEditor() {
        val editors = ChatEditors()
        val initial = state.copy(conversation = null, selectedModel = second)
        assertEquals(EditorDraft(), editors.switch(initial, null, toTemporary = true))
        val temporary = initial.copy(draft = "Private", selectedModel = first)
        val restored = editors.switch(temporary, null, fromTemporary = true)
        assertEquals(EditorDraft(initial.draft, listOf(file), second.id), restored)
        assertTrue(editors.inactive.isEmpty())
    }

    @Test fun modelOnlyChoiceIsScopedToTheChatAndClearedOnSaveOrSignOut() {
        val editors = ChatEditors()
        val original = requireNotNull(state.conversation).copy(modelId = "retired")
        val clean = state.copy(conversation = original, draft = "", draftAttachments = emptyList())
        assertNull(editors.active(clean).modelId)
        editors.select(original, first.id)
        editors.switch(clean, null)
        val restored = editors.switch(clean.copy(conversation = null, selectedModel = second), original)
        assertEquals(first, restored.resolveModel(state.models, original.modelId))
        assertEquals(second, restored.resolveModel(listOf(second), second.id))
        assertNull(restored.resolveModel(listOf(second), original.modelId))
        editors.saved(original.copy(modelId = first.id))
        assertNull(editors.active(clean).modelId)
        editors.select(original, second.id)
        editors.clear()
        assertTrue(editors.inactive.isEmpty())
        assertNull(editors.active(clean).modelId)
    }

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
