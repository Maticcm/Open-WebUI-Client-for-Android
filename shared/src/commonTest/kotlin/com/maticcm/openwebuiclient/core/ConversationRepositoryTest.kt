package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class ConversationRepositoryTest {
    private val saved = Json.parseToJsonElement("""{"id":"one","title":"Remote","chat":{"history":{
        "currentId":"u","messages":{"u":{"id":"u","role":"user","content":"Hello","parentId":null}}
    }}}""").jsonObject
    private val answer = ChatMessage("a", Role.ASSISTANT, "Hello back")

    @Test fun creationRequiresTheExactPromptBeforeGeneration() = runTest {
        val prompt = ChatMessage("u", Role.USER, "Hello")
        val initial = Conversation("", "Custom title", listOf(prompt), modelId = "model")
        var response = saved
        val repo = ConversationRepository(ConversationTransport { path, body, _ ->
            assertEquals(listOf("new"), path)
            assertEquals(JsonPrimitive("Custom title"), body!!["chat"]!!.jsonObject["title"])
            response
        }) { null }
        assertTrue(repo.save(initial, 1000).confirmsPrompt(prompt))
        val file = ChatAttachment("file", "a.txt", "text/plain")
        for (different in listOf(prompt.copy(id = "other"), prompt.copy(text = "Edited"),
            prompt.copy(attachments = listOf(file)))) {
            val failure = assertFailsWith<ApiException> { repo.save(initial.copy(messages = listOf(different)), 1000) }
            assertNull(failure.status)
        }
        response = Json.parseToJsonElement("""{"id":"one","title":"Remote","chat":{}}""").jsonObject
        assertNull(assertFailsWith<ApiException> { repo.save(initial, 1000) }.status)
    }

    @Test fun recoveryChecksPromptAndFileIdentitiesOnBothPaths() {
        val files = listOf("a", "b").map { ChatAttachment(it, "note", "text/plain") }
        val prompt = ChatMessage("u", Role.USER, "Hello", attachments = files)
        val savedChat = Conversation("one", "Title", listOf(prompt, answer))
        val queued = savedChat.copy(messages = emptyList(),
            pendingTurns = listOf(PendingTurn("one", "parent", "u", "Hello", files)))
        for (chat in listOf(savedChat, queued)) {
            assertTrue(chat.confirmsPrompt(prompt.copy(attachments = files.map { it.copy(name = "renamed") })))
            assertFalse(chat.confirmsPrompt(prompt.copy(text = "Edited")))
            assertFalse(chat.confirmsPrompt(prompt.copy(attachments = files.reversed())))
            assertFalse(chat.confirmsPrompt(prompt.copy(attachments = files.take(1))))
            assertFalse(chat.confirmsPrompt(prompt.copy(role = Role.ASSISTANT)))
        }
        assertFalse(queued.copy(id = "another").confirmsPrompt(prompt))
    }

    @Test fun remoteTextEditPreventsAppend() = runTest {
        val repo = ConversationRepository(ConversationTransport { _, body, _ ->
            assertNull(body)
            saved
        }) { null }
        val stale = repo.load("one").copy(messages = listOf(ChatMessage("u", Role.USER, "Changed")))
        val failure = assertFailsWith<ConversationChanged> { repo.append(stale, answer, "model", 1000) }
        assertEquals(409, failure.status)
        assertEquals("one", failure.latest.id)
        assertEquals("Hello", failure.latest.messages.single().text)
    }

    @Test fun serverConflictAfterPostIsNotAPreflightSnapshot() = runTest {
        val repo = ConversationRepository(ConversationTransport { _, body, _ ->
            if (body != null) throw ApiException(409, "Server rejected write")
            saved
        }) { null }
        val failure = assertFailsWith<ApiException> { repo.append(repo.load("one"), answer, "model", 1000) }
        assertFalse(failure is ConversationChanged)
        assertEquals(409, failure.status)
    }

    @Test fun appendPreservesRemoteRenameAndChecksAcknowledgedLeaf() = runTest {
        var posts = 0
        val repo = ConversationRepository(ConversationTransport { path, body, _ ->
            assertEquals(listOf("one"), path)
            if (body != null) {
                posts++
                assertFalse("title" in body.getValue("chat").jsonObject)
            }
            saved
        }) { null }
        val initial = repo.load("one").copy(title = "Before rename")
        val failure = assertFailsWith<ApiException> { repo.append(initial, answer, "model", 1000) }
        assertNull(failure.status, "A mismatched POST response cannot authorize a safe retry")
        assertEquals(1, posts)
    }

    @Test fun matchingIdWithDifferentContentIsNotAnAcknowledgement() = runTest {
        val repo = ConversationRepository(ConversationTransport { _, body, _ ->
            if (body == null) saved else Json.parseToJsonElement("""{"id":"one","title":"Remote","chat":{
                "history":{"currentId":"a","messages":{
                    "u":{"id":"u","role":"user","content":"Hello","parentId":null},
                    "a":{"id":"a","role":"assistant","content":"Another reply","parentId":"u"}
                }}}}""")
        }) { null }
        val failure = assertFailsWith<ApiException> { repo.append(repo.load("one"), answer, "model", 1000) }
        assertNull(failure.status)
    }

    @Test fun lostAppendResponseChecksTheEntireBranchWithoutReposting() = runTest {
        for (role in listOf(Role.USER, Role.ASSISTANT)) {
            for (edit in listOf(false, true)) {
                var server = saved
                val calls = mutableListOf<String>()
                val lost = ApiException(null, "response dropped")
                val repo = ConversationRepository(ConversationTransport { path, body, _ ->
                    assertEquals(listOf("one"), path)
                    calls += if (body == null) "read" else "write"
                    if (body != null) {
                        // Open WebUI merges the patch into the existing history.
                        val chat = body.getValue("chat").jsonObject
                        val history = chat.getValue("history").jsonObject
                        val prior = saved.getValue("chat").jsonObject.getValue("history").jsonObject
                        val nodes = prior.getValue("messages").jsonObject + history.getValue("messages").jsonObject
                        val merged = JsonObject(history + ("messages" to JsonObject(nodes)))
                        val committed = JsonObject(saved + ("chat" to JsonObject(chat + ("history" to merged))))
                        server = if (!edit) committed else Json.parseToJsonElement(
                            committed.toString().replace("\"Hello\"", "\"Edited\"")
                        ).jsonObject
                        throw lost
                    }
                    server
                }) { null }
                val initial = repo.load("one")
                val message = answer.copy(role = role)
                if (edit) {
                    assertSame(lost, assertFailsWith<ApiException> { repo.append(initial, message, "m", 1000) })
                } else {
                    val recovered = repo.append(initial, message, "m", 1000)
                    assertEquals(listOf("u", "a"), recovered.messages.map { it.id })
                    assertEquals(role, recovered.messages.last().role)
                }
                assertEquals(listOf("read", "read", "write", "read"), calls)
            }
        }
    }

    @Test fun cancellationRejectionAndUnknownNewChatNeverTriggerRecoveryReads() = runTest {
        for (failure in listOf(kotlinx.coroutines.CancellationException(), ApiException(403, "Denied"),
            ApiException(null, "Dropped"))) {
            var reads = 0
            var writes = 0
            val repo = ConversationRepository(ConversationTransport { _, body, _ ->
                if (body != null) {
                    writes++
                    throw failure
                }
                reads++
                saved
            }) { null }
            val create = failure is ApiException && failure.status == null
            val base = if (create) null else repo.load("one")
            assertSame(failure, assertFails { repo.append(base, answer, "m", 1000) })
            assertEquals(if (create) 0 else 2, reads)
            assertEquals(1, writes)
        }
    }

    @Test fun ambiguousPinIsNeverReplayed() = runTest {
        var attempts = 0
        val repo = ConversationRepository(ConversationTransport { path, body, _ ->
            if (body != null) {
                attempts++
                assertEquals(listOf("one", "pin"), path)
                throw ApiException(null, "lost acknowledgement")
            }
            saved
        }) { null }
        assertFailsWith<ApiException> { repo.pin("one", true) }
        assertEquals(1, attempts)
    }
}
