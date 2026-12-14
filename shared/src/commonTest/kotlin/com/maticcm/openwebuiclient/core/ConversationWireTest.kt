package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.*
import kotlin.test.*

class ConversationWireTest {
    @Test fun appendingKeepsSiblingBranchesAndServerMetadataOutOfPatch() {
        val raw = Json.parseToJsonElement("""{
          "id":"saved","title":"Existing","chat":{"models":["local"],"history":{
            "currentId":"a","messages":{
              "u":{"id":"u","parentId":null,"childrenIds":["a","other"],"role":"user","content":"Hi"},
              "a":{"id":"a","parentId":"u","role":"assistant","content":"Hello"},
              "other":{"id":"other","parentId":"u","role":"assistant","content":"Alternative"}
            }
          }}
        }""").jsonObject
        val chat = raw.readConversationGraph { null }
        assertEquals(listOf("u","a"), chat.messages.map { it.id })
        assertEquals("local", chat.modelId)
        val next = chat.copy(messages = chat.messages + ChatMessage("next", Role.USER, "Again"))
        val lateReply = chat.copy(title = "Earlier title",
            messages = chat.messages + ChatMessage("reply", Role.ASSISTANT, "Another answer"))
        assertFalse("title" in lateReply.chatPatch(raw, 5000).getValue("chat").jsonObject)
        val patch = next.chatPatch(raw, 5000).getValue("chat").jsonObject
        assertEquals(setOf("history"), patch.keys)
        val history = patch.getValue("history").jsonObject
        assertEquals(JsonPrimitive("next"), history["currentId"])
        val nodes = history.getValue("messages").jsonObject
        assertEquals(setOf("next"), nodes.keys)
        assertEquals(JsonPrimitive("a"), nodes.getValue("next").jsonObject["parentId"])
        assertFailsWith<ApiException> { next.copy(messages = next.messages + chat.messages.first()).chatPatch(raw, 5000) }
    }
}
