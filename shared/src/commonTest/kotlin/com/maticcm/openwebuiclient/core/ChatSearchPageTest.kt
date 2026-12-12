package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChatSearchPageTest {
    @Test fun repeatedPageStopsAndDoesNotReplaceExistingMatches() {
        val first = ChatSearchPage(listOf(ConversationSummary("a", "Original")), 2)
        val repeated = ChatSearchPage(listOf(ConversationSummary("a", "Later")), 3)
        val result = first.append(repeated)
        assertEquals(first.chats, result.chats)
        assertNull(result.nextPage)
    }

    @Test fun laterPagesDeduplicateWithoutReorderingRankedResults() {
        val a = ConversationSummary("a", "Second alphabetically")
        val b = ConversationSummary("b", "First alphabetically")
        val merged = ChatSearchPage(listOf(a), 2).append(ChatSearchPage(listOf(a, b, b), 3))
        assertEquals(listOf(a, b), merged.chats)
        assertEquals(3, merged.nextPage)
    }
}
