package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.*
import kotlin.test.*

class BackgroundTurnTest {
    private val user = ChatMessage("u", Role.USER, "Hello")
    private val chat = Conversation("c", "Test", listOf(ChatMessage("a", Role.ASSISTANT, "Yes")), supportsBranchEdits = true)

    @Test fun activityFlagsRequireRealBooleansAndStayIndependent() {
        val active = Json.parseToJsonElement("""{"id":"c","active":true,"pending_approval":false}""").jsonObject.chatSummary()
        assertTrue(active.generating)
        assertFalse(active.pendingApproval)
        val waiting = Json.parseToJsonElement("""{"id":"c","active":"true","pending_approval":true}""").jsonObject.chatSummary()
        assertFalse(waiting.generating)
        assertTrue(waiting.pendingApproval)
    }

    @Test fun newAndExistingUseDifferentParentContracts() {
        val first = backgroundTurnBody("socket", null, "model", user, "answer", 12)
        assertFalse("chat_id" in first)
        assertEquals(JsonNull, first["parent_id"])
        assertEquals(JsonNull, first.getValue("user_message").jsonObject["parentId"])
        val next = backgroundTurnBody("socket", chat, "model", user, "answer", 12)
        assertEquals(JsonPrimitive("a"), next["parent_id"])
        assertEquals(JsonPrimitive("a"), next.getValue("user_message").jsonObject["parentId"])
        assertEquals(JsonPrimitive("c"), next["chat_id"])
        assertEquals(2, next.getValue("messages").jsonArray.size)
        assertFalse("queue" in next)
    }

    @Test fun ambiguousAcknowledgementsNeverAuthorizeAnotherWrite() {
        val receipt = Json.parseToJsonElement("""{"status":true,"chat_id":"c","run_ids":["r"]}""").jsonObject
        assertEquals(ServerRuns("c", setOf("r"), RunProtocol.RUNS), receipt.backgroundReceipt(null))
        assertFailsWith<ApiException> { receipt.backgroundReceipt("other") }
        for (invalid in listOf(JsonNull, JsonArray(emptyList()), JsonArray(listOf(JsonPrimitive(1))))) {
            assertFailsWith<ApiException> { JsonObject(receipt + ("run_ids" to invalid)).backgroundReceipt(null) }
        }
    }

    @Test fun cannotReuseActionAfterSwitchingChatsOrSessions() {
        val ready = ClientState(destination = Destination.CHAT, selectedModel = ChatModel("m","Model"),
            activeProfile = ServerProfile("p","Test",ServerEndpoint("https://example.org"),"0.14.0"), draft = "Hello")
        val first = assertNotNull(ready.backgroundAction())
        assertNotEquals(first, ready.copy(sessionGeneration = 2).backgroundAction())
        assertNotEquals(first, ready.copy(conversation = chat).backgroundAction())
        assertNull(ready.copy(isTemporary = true).backgroundAction())
        assertNull(ready.copy(pendingUserSave = true).backgroundAction())
        assertNull(ready.copy(activeProfile = ready.activeProfile?.copy(version = "0.13.5")).backgroundAction())
        assertNull(ready.copy(conversation = chat, serverRuns = ServerRuns("c", setOf("r"), RunProtocol.RUNS)).backgroundAction())
    }
}
