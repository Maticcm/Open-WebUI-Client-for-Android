package com.maticcm.openwebuiclient.core

import kotlin.test.*

class ChatChangesTest {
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
