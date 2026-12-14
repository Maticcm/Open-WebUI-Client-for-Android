package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConversationExportTest {
    private val chat = Conversation("private", "Road [map]\n2026", listOf(
        ChatMessage("question", Role.USER, "   Plan for 東京?   ",
            attachments = listOf(ChatAttachment("file", "private.png", "image/png"))),
        ChatMessage("answer", Role.ASSISTANT,
            "<details type=\"reasoning\">secret<details>tool</details>more</details>\n**Walk**",
            reasoning = "hidden", alternatives = listOf("private branch"), modelId = "private model"),
    ))

    private fun Conversation.render(format: ChatExportFormat) = buildString { writeTranscript(this, format) }

    @Test fun textMatchesUpstreamTranscriptAndOmitsPrivateMetadata() {
        assertEquals("### USER\nPlan for 東京?\n\n### ASSISTANT\n**Walk**", chat.render(ChatExportFormat.TEXT))
    }

    @Test fun markdownEscapesTheTitleAndPreservesBodyWhitespace() {
        assertEquals("# Road \\[map\\] 2026\n\n## User\n\n   Plan for 東京?   \n\n## Assistant\n\n**Walk**",
            chat.render(ChatExportFormat.MARKDOWN))
    }

    @Test fun incompleteReasoningIsExcluded() {
        val partial = chat.copy(messages = listOf(ChatMessage("a", Role.ASSISTANT,
            "<THINK>internal</think>Answer<details open>unfinished tool details")))
        assertEquals("### ASSISTANT\nAnswer", partial.render(ChatExportFormat.TEXT))
    }

    @Test fun filenamesExcludePathTraversalControlCharactersAndTruncatedSurrogates() {
        assertEquals("chat-conversation.md", chat.copy(title = "../\\:*?\u202e").exportName(ChatExportFormat.MARKDOWN))
        val name = chat.copy(title = "界".repeat(71) + "🙂").exportName(ChatExportFormat.TEXT)
        assertEquals("chat-" + "界".repeat(71) + ".txt", name)
        assertTrue(name.encodeToByteArray().size < 255)
    }
}
