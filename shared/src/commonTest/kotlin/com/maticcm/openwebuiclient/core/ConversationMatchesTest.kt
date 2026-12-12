package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationMatchesTest {
    private class Service : ConversationSearch {
        val pages = mutableListOf<Int>()
        var fail: ApiException? = null
        var snippets = 0
        override suspend fun page(query: String, number: Int): ChatSearchPage {
            pages += number
            fail?.let { throw it }
            return ChatSearchPage(listOf(ConversationSummary("$number", "Result $number")), number + 1)
        }
        override suspend fun snippet(query: String, id: String): String {
            snippets++
            return "A   matching\nline"
        }
    }

    @Test fun rapidEditsCancelDebounceAndOnlyVisibleMatchesLoadOnce() = runTest {
        val backend = Service()
        val cancelled = launch { ConversationMatches(backend, "ca").next() }
        advanceTimeBy(180)
        cancelled.cancelAndJoin()
        val active = ConversationMatches(backend, "cairn")
        launch { active.next() }
        launch { active.next() }
        advanceUntilIdle()
        assertEquals(listOf(1), backend.pages)
        assertNull(active.excerpt("foreign"))
        repeat(2) { assertEquals("A matching line", active.excerpt("1")) }
        assertEquals(1, backend.snippets)
    }

    @Test fun retryKeepsOldResultsAndRequestsTheFailedPage() = runTest {
        val backend = Service()
        val active = ConversationMatches(backend, "trip")
        active.next()
        backend.fail = ApiException(null, "unreachable", offline = true)
        active.next()
        assertEquals(SearchFailure.OFFLINE, active.state.value.failure)
        assertEquals(1, active.state.value.page.chats.size)
        backend.fail = null
        active.next()
        assertEquals(listOf(1, 2, 2), backend.pages)
        val local = listOf(ConversationSummary("1", "Cached"))
        assertEquals(listOf("2"), active.state.value.additionalChats(local, false).map { it.id })
    }

    @Test fun permissionAndCompatibilityFailuresAreDistinct() = runTest {
        for ((status, expected) in mapOf(401 to SearchFailure.EXPIRED, 403 to SearchFailure.DENIED,
            404 to SearchFailure.UNSUPPORTED, 503 to SearchFailure.FAILED)) {
            val service = Service().apply { fail = ApiException(status, "private") }
            val active = ConversationMatches(service, "needle")
            active.next()
            assertEquals(expected, active.state.value.failure)
            assertFalse(active.state.value.loading)
        }
    }
}
