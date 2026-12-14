package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ServerEndpoint
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ChatReadSocketTest {
    private val backend = MockWebServer()
    private val api = OpenWebUiApi()
    private fun endpoint() = ServerEndpoint(backend.url("/prefix/").toString(), allowInsecure = true)

    @Before fun start() = backend.start()
    @After fun stop() = backend.shutdown()

    @Test fun changeFeedReconcilesOnReconnectAndStopsOnCancellation() = runBlocking {
        val sockets = CopyOnWriteArrayList<WebSocket>()
        val room = kotlinx.coroutines.flow.MutableStateFlow<String?>("a")
        val membership = kotlinx.coroutines.channels.Channel<String>(8)
        fun packet(id: String, action: String) =
            """42["events:chat",{"chat_id":"$id","data":{"type":"$action"}}]"""
        val disconnected = CompletableDeferred<Unit>()
        repeat(2) {
            backend.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    sockets.add(webSocket)
                    webSocket.send("""0{"sid":"engine"}""")
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.startsWith("42")) membership.trySend(text)
                    if (text.startsWith("40")) webSocket.send("""40{"sid":"namespace"}""")
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (sockets.size == 2 && sockets.last() === webSocket) disconnected.complete(Unit)
                }
            }))
        }
        val events = api.changes(endpoint(), "session", room).produceIn(this)
        try {
            withTimeout(8_000) {
                events.receive()
                assertEquals(packet("a", "join"), membership.receive())
                room.value = "b"
                assertEquals(packet("a", "leave"), membership.receive())
                assertEquals(packet("b", "join"), membership.receive())
                val delta = """42["events",{"chat_id":"b","message_id":"msg","data":{"type":"response:completion","data":{"sequence":1,"delta":"ok"}}}]"""
                sockets.first().send(delta)
                sockets.first().send(delta.replaceFirst("{", """{"shared":true,"""))
                sockets.first().send("""42["events",{"chat_id":"b","data":{"type":"chat:completion","data":{"done":true}}}]""")
                val update = events.receive()
                assertTrue(update.affects("b") && !update.history)
                val terminal = events.receive()
                assertTrue(terminal.affects("b") && terminal.history)
                sockets.first().close(1001, "Restart")
                events.receive()
                assertEquals(2, sockets.size)
                assertEquals(packet("b", "join"), membership.receive())
                room.value = null
                assertEquals(packet("b", "leave"), membership.receive())
                sockets.last().send("""42["events",{"chat_id":"a","data":{"type":"chat:reload"}}]""")
                events.receive()
                events.cancel()
                disconnected.await()
            }
            assertEquals(2, backend.requestCount)
        } finally {
            events.cancel()
        }
    }

    @Test fun stalledReaderReconcilesAfterBurstWithoutReplayingWrites() = runBlocking {
        val stalled = CompletableDeferred<Unit>()
        val dropped = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val reconciled = CompletableDeferred<Unit>()
        repeat(2) { connection ->
            backend.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send("""0{"sid":"engine"}""")
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.startsWith("40")) webSocket.send("""40{"sid":"namespace"}""")
                    if (connection == 0 && text.startsWith("42")) {
                        repeat(128) { index ->
                            webSocket.send("""42["events",{"chat_id":"$index","data":{"type":"chat:reload"}}]""")
                        }
                    }
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (connection == 0) dropped.complete(Unit)
                }
            }))
        }
        val reader = launch {
            api.changes(endpoint(), "session", kotlinx.coroutines.flow.flowOf("a")).collect { change ->
                if (change.id == null) {
                    if (stalled.complete(Unit)) resume.await()
                    else if (change.history && change.affects("a")) reconciled.complete(Unit)
                }
            }
        }
        try {
            withTimeout(10_000) {
                stalled.await()
                dropped.await()
                resume.complete(Unit)
                reconciled.await()
                assertEquals(2, backend.requestCount)
            }
        } finally {
            reader.cancelAndJoin()
        }
    }

    @Test fun queueUsesLiveNamespaceAndAcceptsQueuedOrAlreadyStartedReceipts() = runBlocking {
        backend.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""0{"sid":"engine"}""")
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.startsWith("40")) webSocket.send("""40{"sid":"namespace"}""")
            }
        }))
        val events = api.changes(endpoint(), "session", kotlinx.coroutines.flow.flowOf("chat")).produceIn(this)
        try {
            withTimeout(8_000) {
                events.receive()
                backend.takeRequest()
                val user = com.maticcm.openwebuiclient.core.ChatMessage("question",
                    com.maticcm.openwebuiclient.core.Role.USER, "Next")
                val chat = """{"id":"chat","user_id":"me","title":"Test","write_access":true,"current_message_id":"a",
                    "chat":{"history":{"currentId":"a","messages":{"a":{"id":"a","role":"assistant",
                    "parentId":null,"childrenIds":[],"content":"Working","done":false}}}}}"""
                fun reply(body: String) = backend.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(body))
                for (receipt in listOf(""""queued":true""", """"run_ids":["running"]""")) {
                    reply("""{"id":"me"}""")
                    reply(chat)
                    reply("""{"chat_id":"chat","status":true,$receipt}""")
                    val submit = api.prepareQueuedTurn(endpoint(), "session", "chat", "a", "m", user, "answer")
                    submit()
                    assertTrue(runCatching { submit() }.isFailure)
                    repeat(2) { assertEquals("GET", backend.takeRequest().method) }
                    val post = backend.takeRequest()
                    assertEquals("POST", post.method)
                    assertEquals("/prefix/api/chat/completions", post.path)
                    val body = kotlinx.serialization.json.Json.parseToJsonElement(post.body.readUtf8()).objectValue()
                    assertEquals("namespace", body.string("session_id"))
                    assertEquals(true, body.boolean("queue"))
                    assertEquals("a", body.string("parent_id"))
                    assertEquals("question", body.nested("user_message")?.string("id"))
                    assertNull(body.nested("user_message")?.get("meta"))
                }
                reply("""{"id":"other"}""")
                reply(chat)
                val denied = runCatching { api.prepareQueuedTurn(endpoint(), "session", "chat", "a", "m", user, "answer") }
                assertEquals(409, (denied.exceptionOrNull() as ApiException).status)
                val stale = runCatching { api.prepareQueuedTurn(endpoint(), "different", "chat", "a", "m", user, "answer") }
                assertTrue(stale.isFailure)
                assertEquals(9, backend.requestCount)
            }
        } finally {
            events.cancel()
        }
    }

    @Test fun onlyMatchingServerConfirmationCompletesRead() = runBlocking {
        val received = CopyOnWriteArrayList<String>()
        backend.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""0{"sid":"engine"}""")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                received.add(text)
                when {
                    text.startsWith("40") -> {
                        webSocket.send("2")
                        webSocket.send("""40{"sid":"namespace"}""")
                    }
                    text.startsWith("42") -> {
                        webSocket.send("""42["events",{"chat_id":"other","data":{"type":"chat:list","data":{"chat_id":"other","last_read_at":3}}}]""")
                        webSocket.send("""42["events",{"chat_id":"id","data":{"type":"chat:list","data":{"chat_id":"id","last_read_at":0}}}]""")
                        webSocket.send("""42["events",{"chat_id":"id","data":{"type":"chat:list","data":{"chat_id":"id","last_read_at":345}}}]""")
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
            }
        }))
        assertEquals(345L, api.markChatRead(endpoint(), "session", "id"))
        assertEquals("/prefix/ws/socket.io/?EIO=4&transport=websocket", backend.takeRequest().path)
        assertEquals(listOf("""40{"token":"session"}""", "3",
            """42["events:chat",{"chat_id":"id","data":{"type":"last_read_at"}}]"""), received)
    }

    @Test fun cancellationClosesOutstandingConnection() = runBlocking {
        val connected = CompletableDeferred<Unit>()
        val disconnected = CompletableDeferred<Unit>()
        backend.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connected.complete(Unit)
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                disconnected.complete(Unit)
            }
        }))
        val pending = launch { api.markChatRead(endpoint(), "session", "id") }
        withTimeout(3_000) {
            connected.await()
            pending.cancelAndJoin()
            disconnected.await()
        }
        assertEquals(1, backend.requestCount)
    }

    @Test fun refusesRedirectsAndDoesNotReplay() = runBlocking {
        backend.enqueue(MockResponse().setResponseCode(307).addHeader("Location", "/different"))
        backend.enqueue(MockResponse().setResponseCode(401))
        val failure = runCatching { api.markChatRead(endpoint(), "session", "id") }.exceptionOrNull()
        assertTrue(failure is ApiException)
        assertEquals(1, backend.requestCount)
    }
}
