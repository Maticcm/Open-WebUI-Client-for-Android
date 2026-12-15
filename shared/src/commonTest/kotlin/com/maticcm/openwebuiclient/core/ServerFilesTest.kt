package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class ServerFilesTest {
    @Test fun assistantMediaOnlyResolvesLocalFileRoutes() {
        val raw = Json.parseToJsonElement("""{"id":"chat","title":"Test","chat":{"messages":[
            {"id":"reply","role":"assistant","content":"","files":[
                {"type":"image","url":"/api/v1/files/asset-1/content?download=true"},
                {"type":"image","url":"https://other.invalid/api/v1/files/foreign/content"},
                {"type":"image","url":"/api/v1/files/../content"},
                {"type":"video","url":"data:video/mp4,abc"},
                {"type":"file","url":"/api/v1/files/doc/content#page=1","name":"report.pdf"}
            ]}]}}""").jsonObject
        val files = raw.readConversationGraph { null }.messages.single().attachments
        assertEquals(listOf("asset-1", "doc"), files.map { it.id })
        assertEquals(JsonPrimitive("image"), files.first().chatFile()["type"])
        assertEquals(JsonPrimitive("/api/v1/files/asset-1/content"), files.first().chatFile()["url"])
        assertEquals("report.pdf", files.last().name)
    }

    @Test fun metadataCannotRedirectToAnotherFile() = runTest {
        val files = ServerFiles { _, _, _, _ ->
            Json.parseToJsonElement("""{"id":"other","filename":"other.png"}""")
        }
        assertFailsWith<IllegalStateException> { files.detail("original") }
    }

    @Test fun transferRejectsTruncationOrUnexpectedExtraBytes() = runTest {
        val file = ServerFile(ChatAttachment("one", "output.bin", "application/octet-stream"), 3, false)
        for (size in 2..4) {
            val files = ServerFiles(transfer = { path, write ->
                assertEquals(listOf("api", "v1", "files", "one", "content"), path)
                write(ByteArray(size), size)
            }) { _, _, _, _ -> error("unexpected metadata request") }
            if (size == 3) files.download(file) { _, length -> assertEquals(3, length) }
            else assertFailsWith<IllegalStateException> { files.download(file) { _, _ -> } }
        }
    }

    @Test fun listOnlyRequestsOwnerMetadataAndPreservesServerIds() = runTest {
        val service = ServerFiles { path, params, body, delete ->
            assertEquals(listOf("api", "v1", "files", "user", "search"), path)
            assertEquals(mapOf("filename" to "*résumé*", "skip" to "50", "limit" to "50", "content" to "false"), params)
            assertNull(body)
            assertFalse(delete)
            Json.parseToJsonElement("""[{"id":"a","filename":"résumé.txt","meta":{"size":9,"content_type":"text/plain"}},
                {"id":"b","filename":"résumé.txt","data":{"status":"pending"}},
                {"id":"c","filename":"résumé.txt","data":{"status":"failed"}}]""")
        }
        val rows = service.search(" résumé ", 50)
        assertEquals(listOf("a", "b", "c"), rows.map { it.id })
        assertEquals(9L, rows.first().bytes)
        val editor = ClientState(selectedModel = ChatModel("fixture", "Fixture"), fileUploadAllowed = true)
        assertTrue(editor.canReuse(rows.first()))
        assertFalse(editor.canReuse(rows[1]))
        assertFalse(editor.canReuse(rows[2]))
        assertFalse(editor.copy(draftAttachments = listOf(rows.first().attachment)).canReuse(rows.first()))
        assertFalse(editor.copy(pendingUserSave = true).canReuse(rows.first()))
        assertFalse(editor.copy(fileUploadAllowed = false).canReuse(rows.first()))
    }

    @Test fun invalidNamesAndPathsNeverReachTransport() = runTest {
        val files = ServerFiles { _, _, _, _ -> error("unexpected request") }
        for (name in listOf(" ", "..", "a/b", "a\\b", "a\nb", "x".repeat(256))) {
            assertFailsWith<IllegalArgumentException> { files.rename("a", name) }
        }
        assertFailsWith<IllegalArgumentException> { files.delete("../other") }
        assertFailsWith<IllegalArgumentException> { files.text("") }
    }

    @Test fun largePreviewsAreLosslessAndDoNotSplitSurrogatePairs() {
        val source = "A".repeat(2047) + "📎" + "B".repeat(1300) + "\n" + "字".repeat(12000)
        val parts = previewSections(source)
        assertTrue(parts.all { it.length <= 2048 && !it.last().isHighSurrogate() })
        assertEquals(source, parts.joinToString(""))
    }
}
