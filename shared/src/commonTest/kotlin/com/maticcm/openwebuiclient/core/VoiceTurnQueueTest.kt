package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class VoiceTurnQueueTest {
    private var next = 0
    private val queue = VoiceTurnQueue { "id-${++next}" }
    private val empty = ClientState(destination = Destination.CHAT, sessionGeneration = 42)
    private val chat = Conversation("one", "First", listOf(ChatMessage("leaf", Role.USER, "Earlier")))
    private val active = empty.copy(conversation = chat)
    private val noLoad: suspend (String) -> Conversation = { error("Unexpected read") }
    private val noSave: suspend (Conversation) -> Conversation = { error("Unexpected write") }

    @Test fun delayedCreationSerializesRapidTurnsAndBindsTheServerId() = runTest {
        val started = CompletableDeferred<Conversation>()
        val release = CompletableDeferred<Unit>()
        assertTrue(queue.enqueue(empty, "First", "One", "alpha"))
        val first = async {
            queue.saveNext(empty, noLoad, {
                started.complete(it)
                release.await()
                it.copy(id = "created")
            })
        }
        assertEquals("", started.await().id)
        assertTrue(queue.enqueue(empty, "Second", "Two", "beta"))
        assertEquals(2, queue.pending)
        assertNull(queue.saveNext(empty, noLoad, noSave))
        release.complete(Unit)
        val saved = assertNotNull(first.await())
        assertEquals("created", queue.chatId)
        assertEquals(1, queue.pending)
        assertNull(queue.saveNext(empty, noLoad, noSave))
        val second = assertNotNull(queue.saveNext(empty.copy(conversation = saved), noLoad, { it }))
        assertEquals("created", second.id)
        assertEquals(listOf("First", "One", "Second", "Two"), second.messages.map { it.text })
        assertEquals("alpha", second.messages[1].modelId)
        assertEquals("beta", second.messages[3].modelId)
        assertEquals(0, queue.pending)
        assertTrue(queue.transcript().isEmpty())
    }

    @Test fun existingChatLostAcknowledgementRequiresReadBeforeAnyRetry() = runTest {
        queue.enqueue(active, "Question", "Answer", "model")
        lateinit var persisted: Conversation
        assertFailsWith<ApiException> {
            queue.saveNext(active, noLoad, {
                persisted = it
                throw ApiException(null, "lost acknowledgement")
            })
        }
        assertTrue(queue.canRetry)
        assertNull(queue.saveNext(active, noLoad, noSave))
        val result = queue.saveNext(active, { persisted }, noSave, retry = true)
        assertEquals(persisted, result)
        assertEquals(0, queue.pending)
    }

    @Test fun lostCreationNeverPostsTwiceAndOnlyExactIdsCanRecover() = runTest {
        queue.enqueue(empty, "Question", "Answer", "model")
        lateinit var persisted: Conversation
        assertFailsWith<ApiException> {
            queue.saveNext(empty, noLoad, {
                persisted = it.copy(id = "created")
                throw ApiException(null, "offline", offline = true)
            })
        }
        assertTrue(queue.failed)
        assertFalse(queue.canRetry)
        assertNull(queue.saveNext(empty, noLoad, noSave, retry = true))
        assertTrue(queue.transcript().contains("Answer"))
        assertFalse(queue.recover(empty.copy(conversation = persisted, sessionGeneration = 43)))
        assertFalse(queue.recover(empty.copy(conversation = persisted.copy(
            messages = persisted.messages.map { it.copy(id = "different") }))))
        assertTrue(queue.recover(empty.copy(conversation = persisted)))
        assertFalse(queue.recover(empty.copy(conversation = persisted)))
        assertEquals(0, queue.pending)
    }

    @Test fun rejectedCreationRetriesWithTheOriginalPair() = runTest {
        queue.enqueue(empty, "Question", "Answer", "model")
        lateinit var first: Conversation
        assertFailsWith<ApiException> {
            queue.saveNext(empty, noLoad, {
                first = it
                throw ApiException(429, "slow down")
            })
        }
        assertTrue(queue.canRetry)
        assertNotNull(queue.saveNext(empty, noLoad, {
            assertEquals(first, it)
            it.copy(id = "created")
        }, retry = true))
    }

    @Test fun wrongSessionChatOrBranchCannotDrainOrExtendTheQueue() = runTest {
        queue.enqueue(active, "Question", "Answer", "model")
        val branch = chat.copy(messages = listOf(ChatMessage("sibling", Role.USER, "Earlier")))
        for (state in listOf(
            active.copy(sessionGeneration = 43), active.copy(staleConversation = true),
            active.copy(conversation = chat.copy(id = "other")), active.copy(conversation = branch),
            active.copy(destination = Destination.SETTINGS),
        )) {
            assertFalse(queue.matches(state))
            assertFalse(queue.enqueue(state, "Other", "Answer", "model"))
            assertNull(queue.saveNext(state, noLoad, noSave))
        }
        assertFailsWith<ApiException> {
            queue.saveNext(active, noLoad, { throw ApiException(null, "timeout") })
        }
        val conflict = assertFailsWith<ApiException> {
            queue.saveNext(active, { branch }, noSave, retry = true)
        }
        assertEquals(409, conflict.status)
        assertEquals(1, queue.pending)
        queue.discard()
        assertFalse(queue.failed)
        assertTrue(queue.transcript().isEmpty())
    }

    @Test fun cancellationAndLateResponsesCannotAffectAReplacementQueue() = runTest {
        val started = CompletableDeferred<Unit>()
        queue.enqueue(empty, "Question", "Answer", "model")
        val request = async {
            queue.saveNext(empty, noLoad, { started.complete(Unit); awaitCancellation() })
        }
        started.await()
        request.cancelAndJoin()
        assertTrue(queue.failed)
        assertFalse(queue.canRetry)
        queue.discard()
        queue.enqueue(active, "Old", "Turn", "model")
        val replacement = empty.copy(sessionGeneration = 99)
        val late = queue.saveNext(active, noLoad, {
            queue.discard()
            queue.enqueue(replacement, "New", "Turn", "model")
            it
        })
        assertNull(late)
        assertTrue(queue.matches(replacement))
        assertEquals(1, queue.pending)
        assertFalse(queue.transcript().contains("Old"))
    }
}
