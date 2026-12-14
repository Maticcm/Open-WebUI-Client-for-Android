package com.maticcm.openwebuiclient.core

import kotlin.test.*

class TemporaryChatTest {
    private val ordinary = ClientState(
        selectedModel = ChatModel("model", "Original"),
        draft = "Keep this",
        draftAttachments = listOf(ChatAttachment("doc", "notes.txt", "text/plain")),
        fileUploadAllowed = true,
        temporaryChatAllowed = true,
        extensions = ChatExtensionSelection(webSearch = true),
    )

    @Test fun delayedDraftWriteNeverIncludesTemporaryEditorEvenAcrossRepeatedSwitches() {
        val editors = ChatEditors()
        val alternate = EditorDraft("Other public draft")
        val welcome = ordinary.copy(alternateDrafts = listOf(alternate))
        val first = assertNotNull(editors.beginTemporaryChat(welcome, "one"))
        assertTrue(first.isTemporary)
        assertFalse(first.canAttachFiles)
        assertTrue(first.draft.isEmpty() && first.draftAttachments.isEmpty() && first.extensions.isEmpty)
        val second = assertNotNull(editors.beginTemporaryChat(first.copy(draft = "Private one"), "two"))
        assertNotEquals(first.conversation?.id, second.conversation?.id)
        val privateDraft = second.copy(draft = "Private two", selectedModel = ChatModel("other", "Other"))
        val saved = mutableListOf<Pair<String?, EditorDraft>>()
        editors.forEachRecoverableDraft(privateDraft) { id, draft -> saved.add(id to draft) }
        assertEquals(listOf(editors.active(welcome), alternate), saved.map { it.second })
        assertTrue(saved.all { it.first == null })
        assertEquals(editors.active(welcome), editors.switch(privateDraft, null, fromTemporary = true))
        assertTrue(editors.inactive.isEmpty())
    }

    @Test fun deniedOrPendingTransitionsDoNotDisplaceAnEditor() {
        val editors = ChatEditors()
        assertNull(editors.beginTemporaryChat(ordinary.copy(temporaryChatAllowed = false), "one"))
        assertNull(editors.beginTemporaryChat(ordinary.copy(pendingUserSave = true), "two"))
        assertNull(editors.beginTemporaryChat(ordinary.copy(isStreaming = true), "three"))
        assertTrue(editors.inactive.isEmpty())
    }

    @Test fun savedChatDraftKeepsItsOwnIdentity() {
        val editors = ChatEditors()
        val chat = Conversation("saved", "Saved", emptyList())
        val original = ordinary.copy(conversation = chat, temporaryChatEnforced = true)
        val temp = assertNotNull(editors.beginTemporaryChat(original, "three"))
        val saved = mutableMapOf<String?, EditorDraft>()
        editors.forEachRecoverableDraft(temp.copy(draft = "Private")) { id, draft -> saved[id] = draft }
        assertEquals(setOf<String?>(chat.id), saved.keys)
        assertEquals(editors.active(original), saved[chat.id])
    }
}
