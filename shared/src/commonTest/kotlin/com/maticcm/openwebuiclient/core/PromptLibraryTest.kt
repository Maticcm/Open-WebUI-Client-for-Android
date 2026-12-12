package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PromptLibraryTest {
    private fun rows(range: IntRange) = range.map { PromptSummary(it.toString(), "Name", "/test$it") }

    @Test fun followsFixedServerPageSizeAndTotalWithoutAnExtraFetch() {
        assertNull(PromptPage.fromServer(rows(1..30), 30, 1).nextPage)
        val first = PromptPage.fromServer(rows(1..30), 60, 1)
        assertEquals(2, first.nextPage)
        val second = PromptPage.fromServer(rows(31..60), 60, 2)
        val result = first.append(second)
        assertEquals(rows(1..60), result.items)
        assertNull(result.nextPage)
    }

    @Test fun deduplicatesAcrossPagesAndStopsOnEmptyOrRepeatedResponses() {
        val first = PromptPage.fromServer(rows(1..30), 91, 1)
        val joined = first.append(PromptPage.fromServer(rows(30..59), 91, 2))
        assertEquals(rows(1..59), joined.items)
        assertEquals(3, joined.nextPage)
        assertNull(joined.append(PromptPage.fromServer(rows(30..59), 91, 3)).nextPage)
        assertNull(PromptPage.fromServer(emptyList(), 91, 1).nextPage)
        assertNull(PromptPage.fromServer(rows(1..2), Int.MAX_VALUE, Int.MAX_VALUE).nextPage)
        assertFailsWith<IllegalArgumentException> { PromptPage.fromServer(emptyList(), 0, 0) }
        assertFailsWith<IllegalArgumentException> { PromptPage.fromServer(emptyList(), -1, 1) }
    }

    @Test fun cloneIsPrivateNewContentWithIndependentTags() {
        val source = WorkspacePrompt(PromptSummary("one", "Journey", "/trip", tags = listOf("Travel")), "{{city}}")
        val clone = PromptEditing.copyOf(source).copy(pendingTag = " Notes ")
        check(clone.original == null && clone.clone)
        check(clone.draft.name == "Journey (Clone)" && clone.draft.slug == "trip-clone")
        check(clone.withTag().tags == listOf("Travel", "Notes") && source.summary.tags == listOf("Travel"))
        check(clone.draft.content == "{{city}}" && clone.draft.valid)
        check(!clone.draft.copy(command = "//trip").valid && !clone.draft.copy(command = "bad!").valid)
        val legacy = source.copy(summary = source.summary.copy(command = "/CUSTOM  Query!"))
        assertEquals("/custom-query-clone", PromptEditing.copyOf(legacy).draft.command)
        val accented = source.copy(summary = source.summary.copy(command = "/Čuk Café"))
        val decomposed = source.copy(summary = source.summary.copy(command = "/C\u030cuk Cafe\u0301"))
        assertEquals("/cuk-cafe-clone", PromptEditing.copyOf(accented).draft.command)
        assertEquals(PromptEditing.copyOf(accented).draft.command, PromptEditing.copyOf(decomposed).draft.command)
    }
    @Test fun importParsesExportedFieldsAndRejectsBadRowsBeforeAnyWrites() {
        val drafts = parsePromptImport("""[{"name":"Travel","command":"trip","content":"Plan {{city}}","tags":["旅","A & B"],"id":"ignored"}]""")
        assertEquals(PromptDraft("Travel", "trip", "Plan {{city}}", listOf("旅", "A & B")), drafts.single())
        assertFailsWith<IllegalArgumentException> { parsePromptImport("{}") }
        assertFailsWith<IllegalArgumentException> { parsePromptImport("[]") }
        assertEquals("custom command", parsePromptImport("""[{"name":"Legacy","command":"custom command","content":"x"}]""").single().command)
        assertFailsWith<IllegalArgumentException> { parsePromptImport("""[{"name":"A","command":"x","content":"ok"},{"name":"Bad","content":"x"}]""") }
        assertFailsWith<IllegalArgumentException> { parsePromptImport("""[{"name":"A","command":"x","content":"ok","tags":[3]}]""") }
    }
}
