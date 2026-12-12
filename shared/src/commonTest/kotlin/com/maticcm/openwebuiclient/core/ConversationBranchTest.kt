package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ConversationBranchTest {
    @Test
    fun regenerationUsesExistingPromptWithoutRepeatingIt() {
        val messages = listOf(
            ChatMessage("initial", Role.USER, "First"),
            ChatMessage("first-reply", Role.ASSISTANT, "One"),
            ChatMessage("prompt", Role.USER, "Second"),
            ChatMessage("second-reply", Role.ASSISTANT, "Two"),
        )
        val original = Conversation("persisted", "Two turns", messages, "old-model")
        val branch = requireNotNull(original.replyBranch("new-model"))
        assertEquals("persisted", branch.id)
        assertEquals("new-model", branch.modelId)
        assertEquals(listOf("initial", "first-reply", "prompt"), branch.messages.map { it.id })
        assertEquals(messages, original.messages)
    }

    @Test
    fun requiresUserPromptAndModel() {
        val empty = Conversation("empty", "New chat", emptyList())
        assertNull(empty.replyBranch("model"))
        assertNull(empty.copy(messages = listOf(ChatMessage("prompt", Role.USER, "Ask"))).replyBranch(""))
    }
}
