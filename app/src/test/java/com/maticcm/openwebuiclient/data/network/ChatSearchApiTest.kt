package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ServerEndpoint
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ChatSearchApiTest {
    private val backend = MockWebServer()
    private val api = OpenWebUiApi()
    private fun endpoint() = ServerEndpoint(backend.url("/prefix/").toString(), allowInsecure = true)

    @Before fun start() = backend.start()
    @After fun stop() = backend.shutdown()

    @Test fun queriesRespectProxyPrefixFiltersUnicodePageBoundariesAndOrder() = runBlocking {
        val query = "café + & 東京 #1 archived:true"
        val first = (1..60).joinToString(",", "[", "]") { """{"id":"$it","title":"Chat $it","archived":true}""" }
        backend.enqueue(MockResponse().setBody(first))
        backend.enqueue(MockResponse().setBody("""[{"id":"60","title":"Duplicate"},{"id":"61","title":"End"}]"""))
        val page = api.searchChats(endpoint(), "session", " $query ")
        assertEquals(2, page.nextPage)
        val combined = page.append(api.searchChats(endpoint(), "session", query, 2))
        assertNull(combined.nextPage)
        assertEquals((1..61).map(Int::toString), combined.chats.map { it.id })
        assertTrue(combined.chats[59].archived)
        for (number in 1..2) {
            val request = backend.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("Bearer session", request.getHeader("Authorization"))
            val url = requireNotNull(request.requestUrl)
            assertEquals("/prefix/api/v1/chats/search", url.encodedPath)
            assertEquals(query, url.queryParameter("text"))
            assertEquals(number.toString(), url.queryParameter("page"))
            assertEquals(2, url.querySize)
        }
    }

    @Test fun snippetIsAStringOrNullAndNeverFetchedAsAChatBody() = runBlocking {
        backend.enqueue(MockResponse().setBody(""""…A <literal> & B…""""))
        backend.enqueue(MockResponse().setBody("null"))
        backend.enqueue(MockResponse().setBody("""{"snippet":"unexpected"}"""))
        val snippet = api.searchSnippet(endpoint(), "session", "id/with/slashes", " A & B ")
        assertEquals("…A <literal> & B…", snippet)
        val request = backend.takeRequest()
        assertEquals("/prefix/api/v1/chats/id%2Fwith%2Fslashes/search/snippet", request.requestUrl?.encodedPath)
        assertEquals("A & B", request.requestUrl?.queryParameter("text"))
        assertEquals("Bearer session", request.getHeader("Authorization"))
        assertNull(api.searchSnippet(endpoint(), "session", "chat", "title"))
        val failure = runCatching { api.searchSnippet(endpoint(), "session", "chat", "word") }.exceptionOrNull()
        assertTrue(failure is ApiException)
        assertEquals(3, backend.requestCount)
    }

    @Test fun denialVersionMismatchAndServerErrorsRemainDistinctAndPrivate() = runBlocking {
        for (code in listOf(401, 403, 404, 429, 500)) {
            backend.enqueue(MockResponse().setResponseCode(code).setBody("private prompt"))
            val failure = runCatching { api.searchChats(endpoint(), "session", "private query") }
                .exceptionOrNull() as ApiException
            assertEquals(code, failure.status)
            assertFalse(failure.message.orEmpty().contains("private"))
        }
        assertEquals(5, backend.requestCount)
    }

    @Test fun blankQueriesDoNotReturnTheWholeCatalogOrSendRequests() = runBlocking {
        assertTrue(api.searchChats(endpoint(), "session", "  ").chats.isEmpty())
        assertNull(api.searchSnippet(endpoint(), "session", "chat", "  "))
        assertTrue(runCatching { api.searchChats(endpoint(), "session", "body", 0) }.isFailure)
        assertEquals(0, backend.requestCount)
    }

    @Test fun cancelledSearchDoesNotBlockTheReplacement() = runBlocking {
        backend.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        backend.enqueue(MockResponse().setBody("""[{"id":"new","title":"Match"}]"""))
        val stale = launch { api.searchChats(endpoint(), "session", "old") }
        val request = withContext(Dispatchers.IO) { backend.takeRequest(5, TimeUnit.SECONDS) }
        assertEquals("old", request?.requestUrl?.queryParameter("text"))
        withTimeout(5_000) {
            stale.cancelAndJoin()
            assertTrue(stale.isCancelled)
            val latest = api.searchChats(endpoint(), "session", "new")
            assertEquals("new", latest.chats.single().id)
        }
    }
}
