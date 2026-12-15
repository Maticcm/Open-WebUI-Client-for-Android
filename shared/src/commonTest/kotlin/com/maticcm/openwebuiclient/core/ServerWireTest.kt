package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.*

class ServerWireTest {
    @Test fun webContextPreservesExistingMetadataAndOnlyAddsNewUserDocuments() {
        val raw = Json.parseToJsonElement("""{"chat":{"files":[{"id":"a","custom":1},{"type":"collection","id":"kb"}]}}""").jsonObject
        val files = listOf("a", "b").map { ChatAttachment(it, "$it.txt", "text/plain") }
        val chat = Conversation("", "Test", listOf(ChatMessage("u", Role.USER, "read", attachments = files)))
        val patch = chat.chatPatch(raw, 0).getValue("chat").jsonObject
        assertEquals(JsonArray(raw.getValue("chat").jsonObject.getValue("files").jsonArray + listOf(files.last().chatFile())), patch["files"])
        assertEquals(null, chat.chatPatch(buildJsonObject { put("chat", patch) }, 1).getValue("chat").jsonObject["files"])
    }

    @Test fun uploadRequiresAnEffectiveGrant() {
        fun allowed(raw: String) = Json.parseToJsonElement(raw).jsonObject.chatPermissions().uploadFiles
        assertEquals(true, allowed("""{"role":"admin"}"""))
        assertEquals(true, allowed("""{"role":"user","permissions":{"chat":{"file_upload":true}}}"""))
        assertEquals(false, allowed("""{"role":"user","permissions":{"chat":{"file_upload":"true"}}}"""))
        assertEquals(false, allowed("""{"role":"pending","permissions":{"chat":{"file_upload":true}}}"""))
        assertEquals(false, allowed("""{"role":"user"}"""))
    }

    @Test fun completionKeepsUserImagesInlineAndNeverReplaysAssistantOutputsAsDocuments() {
        val doc = ChatAttachment("doc", "note.txt", "text/plain")
        val photo = ChatAttachment("img", "photo.png", "image/png")
        val output = ChatAttachment("video", "clip.mp4", "video/mp4", outputMedia = OutputMedia.VIDEO)
        val input = listOf(
            ChatMessage("1", Role.USER, "read", attachments = listOf(doc, photo)),
            ChatMessage("2", Role.ASSISTANT, "result", attachments = listOf(output)),
            ChatMessage("3", Role.USER, "again", attachments = listOf(doc)),
        )
        val body = buildJsonObject { putCompletionInputs(input) }
        assertEquals(JsonArray(listOf(doc.chatFile())), body["files"])
        assertEquals(JsonArray(input.map { it.completionMessage() }), body["messages"])
        assertEquals(null, buildJsonObject { putCompletionInputs(input.subList(1, 2)) }["files"])
    }

    @Test fun preservePasswordWhitespace() {
        val request = passwordRequest(" user@example.org ", " space ")
        assertEquals("user@example.org", request["email"]?.jsonPrimitive?.content)
        assertEquals(" space ", request["password"]?.jsonPrimitive?.content)
    }

    @Test fun firstValidModelWinsAndCapabilitiesAreStrict() {
        val models = parseChatModels(Json.parseToJsonElement("""
            [null,{"id":2},{"id":" "},{"id":"abc","name":" ",
              "info":{"meta":{"capabilities":{"file_upload":"true","vision":false}}}},
              {"id":"abc","name":"duplicate"}]
        """).jsonArray)
        assertEquals(ChatModel(id = "abc", name = "abc", vision = false), models.single())
    }
}
