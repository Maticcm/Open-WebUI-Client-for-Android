package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ServerEndpoint
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ChatReadApiTest {
    private val backend = MockWebServer()
    private val api = OpenWebUiApi()
    private fun endpoint() = ServerEndpoint(backend.url("/prefix/").toString(), allowInsecure = true)

    @Before fun start() = backend.start()
    @After fun stop() = backend.shutdown()

    @Test fun markUnreadAndMarkAllReadUseDistinctAuthenticatedWrites() = runBlocking {
        backend.enqueue(MockResponse().setBody("""{"chat_id":"a/b","last_read_at":0,"folder_unread_counts":{}}"""))
        backend.enqueue(MockResponse().setBody("""{"updated_count":0,"folder_unread_counts":{}}"""))
        api.markChatUnread(endpoint(), "session", "a/b")
        assertEquals(0, api.markAllChatsRead(endpoint(), "session"))
        for (path in listOf("a%2Fb/unread", "read")) {
            val request = backend.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/prefix/api/v1/chats/$path", request.path)
            assertEquals("Bearer session", request.getHeader("Authorization"))
        }
    }

    @Test fun missingReadStateDiffersFromNeverReadAndPreservesEpochSeconds() = runBlocking {
        backend.enqueue(MockResponse().setBody("""[
            {"id":"a","last_read_at":0},{"id":"b","last_read_at":null},
            {"id":"c"},{"id":"d","last_read_at":3000000000},{"id":"e","last_read_at":-1}
        ]"""))
        backend.enqueue(MockResponse().setBody("[]"))
        assertEquals(listOf(0L, 0L, null, 3000000000L, null),
            api.getHistory(endpoint(), "session").map { it.lastReadAt })
    }

    @Test fun rejectMismatchedOrMalformedAcknowledgmentsWithoutRetrying() = runBlocking {
        for (payload in listOf("""{"chat_id":"other","last_read_at":0}""",
            """{"chat_id":"a","last_read_at":7}""", """{"chat_id":"a"}""")) {
            backend.enqueue(MockResponse().setBody(payload))
            assertTrue(runCatching { api.markChatUnread(endpoint(), "session", "a") }.exceptionOrNull() is ApiException)
        }
        for (count in listOf("-1", "null", """"5"""", "1.5")) {
            backend.enqueue(MockResponse().setBody("""{"updated_count":$count}"""))
            assertTrue(runCatching { api.markAllChatsRead(endpoint(), "session") }.exceptionOrNull() is ApiException)
        }
        assertEquals(7, backend.requestCount)
    }

    @Test fun missingOwnerAndDeniedBulkActionDoNotReplayWrites() = runBlocking {
        backend.enqueue(MockResponse().setResponseCode(404))
        backend.enqueue(MockResponse().setResponseCode(403))
        val single = runCatching { api.markChatUnread(endpoint(), "session", "a") }.exceptionOrNull()
        val bulk = runCatching { api.markAllChatsRead(endpoint(), "session") }.exceptionOrNull()
        assertEquals(404, (single as ApiException).status)
        assertEquals(403, (bulk as ApiException).status)
        assertEquals(2, backend.requestCount)
    }
}
