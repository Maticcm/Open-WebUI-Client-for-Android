package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.Conversation
import com.maticcm.openwebuiclient.core.ServerEndpoint
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ChatAccessApiTest {
    private val backend = MockWebServer()
    private val api = OpenWebUiApi()
    private fun endpoint() = ServerEndpoint(backend.url("/prefix/").toString(), allowInsecure = true)

    @Before fun start() = backend.start()
    @After fun stop() = backend.shutdown()

    private suspend fun assertDenied(vararg methods: String, action: suspend () -> Unit) {
        backend.enqueue(MockResponse().setResponseCode(401))
        backend.enqueue(MockResponse().setBody("""{"id":"user"}"""))
        val error = runCatching { action() }.exceptionOrNull() as ApiException
        assertEquals(403, error.status)
        assertEquals(methods.size + 1, backend.requestCount)
        for (method in methods) {
            val request = backend.takeRequest()
            assertEquals(method, request.method)
            assertEquals("/prefix/api/v1/chats/one", request.path)
        }
        val check = backend.takeRequest()
        assertEquals("GET", check.method)
        assertEquals("/prefix/api/v1/auths/", check.path)
        assertEquals("Bearer session", check.getHeader("Authorization"))
    }

    @Test fun staleHistoryRowDoesNotExpireAnActiveSession() = runBlocking {
        assertDenied("GET") { api.loadConversation(endpoint(), "session", "one") }
    }

    @Test fun lostAccessBeforeSavePreventsWriting() = runBlocking {
        assertDenied("GET") { api.saveConversation(endpoint(), "session", Conversation("one", "New", emptyList())) }
    }

    @Test fun deniedUpdateChecksSessionWithoutReplayingWrite() = runBlocking {
        backend.enqueue(MockResponse().setBody("""{"id":"one","title":"Old","chat":{"messages":[]}}"""))
        assertDenied("GET", "POST") { api.saveConversation(endpoint(), "session", Conversation("one", "New", emptyList())) }
    }

    @Test fun deniedDeletionChecksSessionWithoutReplayingWrite() = runBlocking {
        assertDenied("DELETE") { api.deleteConversation(endpoint(), "session", "one") }
    }

    @Test fun genuineSessionExpirationStillPropagates() = runBlocking {
        repeat(2) { backend.enqueue(MockResponse().setResponseCode(401)) }
        val error = runCatching { api.loadConversation(endpoint(), "session", "one") }.exceptionOrNull()
        assertEquals(401, (error as ApiException).status)
        assertEquals(2, backend.requestCount)
        assertEquals("/prefix/api/v1/chats/one", backend.takeRequest().path)
        assertEquals("/prefix/api/v1/auths/", backend.takeRequest().path)
    }

    @Test fun deletionRequiresExplicitBooleanConfirmation() = runBlocking {
        for (body in listOf("false", "null", "\"true\"", "{}")) {
            backend.enqueue(MockResponse().setBody(body))
            val error = runCatching { api.deleteConversation(endpoint(), "session", "one") }.exceptionOrNull()
            assertTrue(error is ApiException)
        }
        backend.enqueue(MockResponse().setResponseCode(204))
        assertTrue(runCatching { api.deleteConversation(endpoint(), "session", "one") }.exceptionOrNull() is ApiException)
        backend.enqueue(MockResponse().setBody("true"))
        api.deleteConversation(endpoint(), "session", "one")
        assertEquals(6, backend.requestCount)
    }
}
