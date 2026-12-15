package com.maticcm.openwebuiclient.core

import kotlin.test.*

class CompletionFailureTest {
    @Test
    fun hiddenAndMissingModelsRemainAmbiguousUnlessAccessWasExplicitlyDenied() {
        val hidden = """{"detail":"Model not found"}"""
        val denied = assertNotNull(completionFailure(403, hidden))
        assertEquals(403, denied.status)
        assertTrue(denied.message.orEmpty().contains("account"))
        for (status in listOf(400, 404)) {
            val missing = assertNotNull(completionFailure(status, hidden))
            assertEquals(status, missing.status)
            assertTrue(missing.message.orEmpty().contains("missing or restricted"))
        }
        assertNull(completionFailure(401, hidden))
        assertNull(completionFailure(403, """{"detail":"Chat is read-only"}"""))
    }

    @Test
    fun providerErrorsAreSeparateFromModelPermissionsAndNeverEchoPrivateDetails() {
        val unavailable = assertNotNull(completionFailure(500,
            """{"detail":"Open WebUI: Server Connection Error","url":"private"}"""))
        assertTrue(unavailable.message.orEmpty().contains("model provider"))
        assertFalse(unavailable.message.orEmpty().contains("private"))
        assertTrue(completionFailure(503, """{"detail":"OpenAI API is disabled"}""")
            ?.message.orEmpty().contains("disabled"))
        assertTrue(completionFailure(502, "<html>private</html>")?.message.orEmpty().contains("gateway"))
        assertNull(completionFailure(400, """{"detail":"Model not found private"}"""))
        assertNull(completionFailure(400, " ".repeat(MAX_COMPLETION_ERROR_BYTES) + """{"detail":"Model not found"}"""))
        assertNull(completionFailure(400, "{"))
    }

    @Test
    fun streamedFailuresUseTheSameSafeMessages() {
        for (named in listOf(false, true)) {
            val decoder = ReplyStreamDecoder()
            if (named) decoder.feed("event: error")
            decoder.feed("""data: {"error":{"message":"Open WebUI: Server Connection Error","key":"private"}}""")
            val failure = assertFailsWith<ApiException> { decoder.feed("") }
            assertTrue(failure.message.orEmpty().contains("model provider"))
            assertFalse(failure.message.orEmpty().contains("private"))
            assertNull(failure.status)
        }
    }
}
