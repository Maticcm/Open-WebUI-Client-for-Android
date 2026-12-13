package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ConversationBranchTest {
    @Test fun onlyExplicitlyFinishedAssistantLeavesReleaseBackgroundWork() {
        val runs = ServerRuns("c", setOf("work"), RunProtocol.RUNS)
        val message = ChatMessage("m", Role.ASSISTANT, "Partial")
        fun chat(tail: ChatMessage) = Conversation("c", "Topic", listOf(tail))
        assertEquals(runs, runs.forReply(chat(message)))
        assertEquals(runs, runs.forReply(chat(message.copy(serverDone = false))))
        assertEquals(runs, runs.forReply(chat(message.copy(role = Role.USER, serverDone = true))))
        assertEquals(emptySet(), runs.forReply(chat(message.copy(serverDone = true))).ids)
        assertEquals(setOf("work"), runs.ids)
    }

    @Test fun revisionNeedsExplicitApprovalOfUpdatedTextAndCannotMoveToAnotherTurn() {
        val message = ChatMessage("m", Role.USER, "Original")
        val chat = Conversation("c", "Topic", listOf(message), supportsBranchEdits = true)
        val edit = ClientAction.EditTurn("c", "m", "My version", message.text, message.role)
        assertEquals(true, edit.matches(chat))
        val updated = chat.copy(messages = listOf(message.copy(text = "Remote")))
        assertEquals(false, edit.matches(updated))
        assertEquals(true, edit.copy(baseText = "Remote").matches(updated))
        assertEquals(false, edit.matches(chat.copy(id = "another")))
        assertEquals(false, edit.matches(chat.copy(messages = emptyList())))
        assertEquals(false, edit.matches(chat.copy(messages = listOf(message.copy(role = Role.ASSISTANT)))))
        assertEquals(false, edit.matches(chat.copy(messages = listOf(message.copy(id = "other")))))
    }

    @Test fun interruptedReplyRequiresTheSameUnansweredPrompt() {
        val user = ChatMessage("u", Role.USER, "Question")
        val chat = Conversation("c", "Topic", listOf(user))
        val answer = ChatMessage("a", Role.ASSISTANT, "Partial", reasoning = "hidden", modelId = "m")
        val record = requireNotNull(InterruptedReply.capture(chat, answer))
        val restored = requireNotNull(record.restore(chat))
        assertEquals(answer.copy(reasoning = ""), restored.messages.last())
        assertEquals(true, restored.unconfirmedReply)
        assertNull(record.restore(chat.copy(id = "another")))
        assertNull(record.restore(chat.copy(messages = listOf(user.copy(text = "Edit")))))
        assertNull(record.restore(chat.copy(messages = listOf(user.copy(id = "sibling")))))
        assertNull(record.restore(chat.copy(messages = listOf(user.copy(attachments = listOf(ChatAttachment("f", "File", "text/plain")))))))
        assertNull(record.restore(chat.copy(messages = listOf(user, answer))))
        assertNull(InterruptedReply.capture(chat, answer.copy(text = "")))
    }

    @Test
    fun revisionCreatesANewSiblingWithoutCopyingGeneratedMetadata() {
        val user = ChatMessage("q", Role.USER, "Question")
        val response = ChatMessage("a", Role.ASSISTANT, "Answer", reasoning = "Original reasoning",
            citations = listOf(Citation("Source")), modelId = "source")
        val chat = Conversation("saved", "Topic", listOf(user, response), supportsBranchEdits = true)
        assertEquals(ChatMessage("new", Role.ASSISTANT, "Edited", modelId = "source"),
            chat.reviseTurn("a", "Edited", "new", "other"))
        assertEquals(ChatMessage("new", Role.USER, "Ask", modelId = "other"),
            chat.reviseTurn("q", "Ask", "new", "other"))
        assertNull(chat.reviseTurn("q", "Question", "new", "model"))
        assertNull(chat.reviseTurn("a", "  ", "new", "model"))
        assertNull(chat.reviseTurn("a", "Edit", "q", "model"))
        assertNull(chat.reviseTurn("q", "Edit", "new", null))
        assertNull(chat.copy(supportsBranchEdits = false).reviseTurn("a", "Edit", "new", "model"))
        assertEquals(listOf(user, response), chat.messages)
    }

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
