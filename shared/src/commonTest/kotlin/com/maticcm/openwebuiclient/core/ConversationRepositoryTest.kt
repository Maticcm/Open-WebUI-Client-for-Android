package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class ConversationRepositoryTest {
    private val saved = Json.parseToJsonElement("""{"id":"one","title":"Remote","chat":{"history":{
        "currentId":"u","messages":{"u":{"id":"u","role":"user","content":"Hello","parentId":null}}
    }}}""").jsonObject
    private val answer = ChatMessage("a", Role.ASSISTANT, "Hello back")

    @Test fun remoteTextEditPreventsAppend() = runTest {
        val repo = ConversationRepository(ConversationTransport { _, body, _ ->
            assertNull(body)
            saved
        }) { null }
        val stale = repo.load("one").copy(messages = listOf(ChatMessage("u", Role.USER, "Changed")))
        val failure = assertFailsWith<ApiException> { repo.append(stale, answer, "model", 1000) }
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
        assertFailsWith<ApiException> { repo.append(initial, answer, "model", 1000) }
        assertEquals(1, posts)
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
