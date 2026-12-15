package com.maticcm.openwebuiclient.core

import kotlin.test.*
import kotlin.time.Duration.Companion.seconds

class ChatChangesTest {
    @Test fun accessEventsRefreshGrantsWithoutInvalidatingTranscripts() {
        val signal = """42["events",{"data":{"type":"access:updated"}}]"""
        val event = assertNotNull(ChatChangeFeed().receive(signal))
        assertTrue(event.accessChanged)
        assertFalse(event.history)
        assertFalse(event.affects("visible"))
        assertNull(chatChange(signal.replaceFirst("{", """{"internal":true,""")))
        assertNull(chatChange(signal.replaceFirst("{", """{"chat_id":"a",""")))
    }

    @Test fun onlyPairMatchingRoomDeliveriesInTheSameConnection() {
        val clock = kotlin.time.TestTimeSource()
        val feed = ChatChangeFeed(clock)
        val event = """42["events",{"chat_id":"a","message_id":"m","data":{"type":"response:completion","data":{"sequence":7,"delta":"yes"}}}]"""
        fun shared(packet: String) = packet.replaceFirst("{", """{"shared":true,""")
        assertNotNull(feed.receive(event))
        assertNull(feed.receive(shared(event)))
        assertNotNull(feed.receive(shared(event)))
        assertNull(feed.receive(event))
        assertNotNull(feed.receive(event))
        for (different in listOf(event.replace("\"m\"", "\"b\""), event.replace("\"a\"", "\"c\""),
            event.replace("yes", "no"), event.replace("7", "8"))) {
            assertNotNull(feed.receive(shared(different)))
        }
        assertNotNull(ChatChangeFeed(clock).receive(shared(event)))
        clock += 5.seconds
        assertNotNull(feed.receive(shared(event)))
        assertNotNull(feed.receive(shared(event)))
        for (unsequenced in listOf(event.replace("7", "null"), event.replace("7", "\"7\""),
            event.replace("yes", "x".repeat(9000)), event.replace("message_id", "missing"))) {
            assertNotNull(feed.receive(unsequenced))
            assertNotNull(feed.receive(shared(unsequenced)))
        }
    }

    @Test fun oneTerminalSignalSurvivesTimeoutAndTemporaryServerFailure() = kotlinx.coroutines.test.runTest {
        var attempts = 0
        val snapshot = readChatSnapshot {
            when (++attempts) {
                1 -> null
                2 -> throw ApiException(503, "Unavailable")
                else -> "finished"
            }
        }
        assertEquals("finished", snapshot)
        assertEquals(3, attempts)
    }

    @Test fun leavingChatDuringBackoffSuppressesFurtherReads() = kotlinx.coroutines.test.runTest {
        var visible = true
        var attempts = 0
        assertNull(readChatSnapshot<String>({ visible }) {
            attempts++
            visible = false
            throw ApiException(null, "Disconnected", offline = true)
        })
        assertEquals(1, attempts)
    }

    @Test fun retriesStopOnAccessLossCancellationAndExhaustion() = kotlinx.coroutines.test.runTest {
        for (status in listOf(401, 403, 404, 429, 500)) {
            var attempts = 0
            val error = assertFailsWith<ApiException> {
                readChatSnapshot<String> {
                    attempts++
                    throw ApiException(status, "Failure")
                }
            }
            assertEquals(status, error.status)
            assertEquals(if (status == 500) 3 else 1, attempts)
        }
        var attempts = 0
        assertNull(readChatSnapshot<String> { attempts++; null })
        assertEquals(3, attempts)
        assertFailsWith<kotlinx.coroutines.CancellationException> {
            readChatSnapshot<String> { attempts++; throw kotlinx.coroutines.CancellationException() }
        }
        assertEquals(4, attempts)
    }

    private fun invalidatesChat(packet: String, id: String) = chatChange(packet)?.affects(id) == true

    @Test fun listEventsAreScopedAndDoNotRefreshTheTranscript() {
        val event = """42["events",{"chat_id":"new","data":{"type":"chat:list","data":{"chat_id":"new"}}}]"""
        assertEquals(ChatChange("new", true, false), chatChange(event))
        assertNull(chatChange(event.replace("new", "")))
        assertNull(chatChange(event.replaceFirst("new", "other")))
        assertNull(chatChange(event.replace("chat:list", "status")))
    }

    @Test fun onlyMatchingEventsAndTerminalCompletionsInvalidateHistory() {
        val edit = """42["events",{"chat_id":"a","data":{"type":"chat:message","data":{"chat_id":"a"}}}]"""
        assertTrue(invalidatesChat(edit, "a"))
        assertTrue(invalidatesChat(edit.replace("chat:message", "chat:active"), "a"))
        assertFalse(invalidatesChat(edit, "b"))
        assertFalse(invalidatesChat(edit.replace("events", "other"), "a"))
        assertFalse(invalidatesChat(edit.replaceFirst(":\"a\"", ":\"b\""), "b"))
        assertFalse(invalidatesChat(edit.replaceFirst("{", """{"internal":true,"""), "a"))
        assertFalse(invalidatesChat(edit.replace("chat:message", "chat:list"), "a"))
        val completion = edit.replace("chat:message", "chat:completion")
        assertFalse(invalidatesChat(completion, "a"))
        assertTrue(invalidatesChat(completion.replace("""{"chat_id":"a"}""", """{"done":true}"""), "a"))
        assertFalse(invalidatesChat("42[broken", "a"))
    }
}
