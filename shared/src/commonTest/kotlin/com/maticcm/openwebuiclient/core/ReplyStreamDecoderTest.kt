package com.maticcm.openwebuiclient.core

import kotlin.test.*
import kotlinx.serialization.json.*

class ReplyStreamDecoderTest {
    @Test fun onlyTheLastOutputPhaseCanConfirmCompletion() {
        for (field in listOf("content", "reasoning_content")) {
            val decoder = ReplyStreamDecoder()
            decoder.event("""{"choices":[{"finish_reason":"stop"}]}""")
            decoder.event("""{"choices":[{"delta":{"$field":"new phase"}}]}""")
            decoder.event("""{"choices":[{"index":1,"finish_reason":"stop"}]}""")
            decoder.event("""{"usage":{"total_tokens":12}}""")
            assertFailsWith<ApiException> { decoder.end() }
        }
        val complete = ReplyStreamDecoder()
        complete.event("""{"choices":[{"delta":{"content":"last"},"finish_reason":"stop"}]}""")
        complete.event("""{"usage":{"total_tokens":12}}""")
        complete.end()
        assertTrue(complete.done)
    }

    @Test fun namedErrorsCannotBeHiddenByCompletionOrExposeProviderText() {
        val decoder = ReplyStreamDecoder()
        decoder.event("""{"choices":[{"finish_reason":"stop"}]}""")
        decoder.feed("event: error")
        decoder.feed(": keepalive")
        val failure = assertFailsWith<ApiException> { decoder.event("""{"message":"private"}""") }
        assertFalse(failure.message.orEmpty().contains("private"))

        val truncated = ReplyStreamDecoder()
        truncated.event("""{"choices":[{"finish_reason":"stop"}]}""")
        truncated.feed("event:error")
        assertFailsWith<ApiException> { truncated.end() }

        val renamed = ReplyStreamDecoder()
        renamed.feed("event: error")
        renamed.feed("event: message")
        renamed.event("[DONE]")
        assertTrue(renamed.done)
    }

    @Test fun explicitChoiceFailureRejectsBothTransportFormats() {
        val payload = """{"choices":[{"finish_reason":"error","message":{"content":"private"}}]}"""
        assertFailsWith<ApiException> { ReplyStreamDecoder().event(payload) }
        assertFailsWith<ApiException> { Json.parseToJsonElement(payload).jsonObject.replyEvents("message") }
    }

    private fun ReplyStreamDecoder.event(payload: String): List<ReplyEvent> {
        feed("data: $payload")
        return feed("")
    }

    @Test fun handlesBomCommentsSplitFieldsUnicodeAndUsage() {
        val decoder = ReplyStreamDecoder()
        decoder.feed("\uFEFF:keepalive")
        decoder.feed("event: message")
        decoder.feed("data: {\"choices\":[")
        decoder.feed("data: {\"delta\":{\"content\":\"茶💬\",\"thinking\":\"yes\"}}]}")
        assertEquals(listOf(ReplyEvent.Reasoning("yes"), ReplyEvent.Text("茶💬")), decoder.feed(""))
        assertTrue(decoder.event("""{"usage":{"total_tokens":32}}""").isEmpty())
        assertFalse(decoder.done)
        decoder.event("[DONE]")
        assertTrue(decoder.done)
        assertTrue(decoder.event("ignored").isEmpty())
        decoder.end()
    }

    @Test fun partialTextCannotBeMistakenForCompletion() {
        val decoder = ReplyStreamDecoder()
        assertEquals(listOf(ReplyEvent.Text("a")), decoder.event("""{"choices":[{"delta":{"content":"a"}}]}"""))
        decoder.event("""{"choices":[{"index":1,"finish_reason":"stop"}]}""")
        assertFailsWith<ApiException> { decoder.end() }
    }

    @Test fun finishWithoutSentinelAllowsCleanEofButNotPartialData() {
        val decoder = ReplyStreamDecoder()
        decoder.event("""{"choices":[{"finish_reason":"stop"}]}""")
        decoder.end()
        assertTrue(decoder.done)
        val incomplete = ReplyStreamDecoder()
        incomplete.event("""{"choices":[{"finish_reason":"stop"}]}""")
        incomplete.feed("data: {")
        assertFailsWith<ApiException> { incomplete.end() }
    }

    @Test fun rejectsProviderErrorsToolsOversizeAndMalformedPayloads() {
        for (payload in listOf("""{"error":"private"}""", "private", "[]",
                """{"choices":[{"finish_reason":"tool_calls"}]}""", "x".repeat(2 * 1024 * 1024))) {
            val error = assertFailsWith<ApiException> { ReplyStreamDecoder().event(payload) }
            assertFalse(error.message.orEmpty().contains("private"))
        }
    }

    @Test fun nonStreamingUsesSameSourceAndTextRules() {
        val reply = Json.parseToJsonElement("""{"sources":[{"name":"Doc","url":"unsafe","document":[" detail "]}],
            "choices":[{"message":{"content":"Hello"}}]}""").jsonObject
        assertEquals(listOf(ReplyEvent.Sources(listOf(Citation("Doc", null, "detail"))),
            ReplyEvent.Text("Hello")), reply.replyEvents("message"))
    }
}
