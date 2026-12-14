package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.ChatChange
import com.maticcm.openwebuiclient.core.ChatChangeFeed
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import okhttp3.*
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Feed only invalidations into the foreground reader. Reconnects do not resend user actions. */
internal class ChatConnection(val server: ServerEndpoint, val token: String, val sid: String)

internal fun OkHttpClient.observeChat(
    server: ServerEndpoint, token: String, openChat: Flow<String?>,
    connection: java.util.concurrent.atomic.AtomicReference<ChatConnection?>,
): Flow<ChatChange> = flow {
    require(token.isNotBlank())
    val url = endpointUrl(server, listOf("ws", "socket.io", ""),
        mapOf("EIO" to "4", "transport" to "websocket"))
    val client = newBuilder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).pingInterval(30, TimeUnit.SECONDS).build()
    var backoff = 1_000L
    emitAll(callbackFlow<ChatChange> {
        val timeout = launch {
            delay(10_000)
            close(IOException("Chat event handshake timed out"))
        }
        val connected = CompletableDeferred<Unit>()
        var owned: ChatConnection? = null
        var disposed = false
        val listener = object : WebSocketListener() {
            private val events = ChatChangeFeed()
            private var sent = false
            private var joined = false

            override fun onMessage(webSocket: WebSocket, text: String) {
                when {
                    text == "2" -> webSocket.send("3")
                    text.startsWith("0{") && !sent -> {
                        sent = true
                        webSocket.send("40" + buildJsonObject { put("token", token) })
                    }
                    text.startsWith("40{") && sent && !joined -> {
                        val sid = runCatching {
                            Json.parseToJsonElement(text.drop(2)).objectValue().string("sid")
                        }.getOrNull()?.takeIf { it.isNotBlank() && it.length <= 256 }
                        val active = sid?.let { ChatConnection(server, token, it) }
                        synchronized(connection) {
                            if (!disposed && active != null) {
                                owned = active
                                connection.set(active)
                            }
                        }
                        joined = true
                        timeout.cancel()
                        connected.complete(Unit)
                        trySend(ChatChange(null, true, true)) // Reconcile changes missed while disconnected.
                    }
                    text.startsWith("44") -> close()
                    text == "1" || text == "41" -> close(IOException("Chat events disconnected"))
                    joined -> events.receive(text)?.let { change ->
                        // A dropped terminal event could leave an idle chat stale forever.
                        // Drain the bounded queue, then rejoin and reconcile both snapshots.
                        val sentChange = trySend(change)
                        if (sentChange.isFailure && !sentChange.isClosed) {
                            close(IOException("Chat event reader fell behind"))
                        }
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (response?.code in 300..499 && response?.code != 429) close()
                else close(IOException("Chat events unavailable"))
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                close(IOException("Chat event feed closed"))
            }
        }
        val socket = client.newWebSocket(Request.Builder().url(url).build(), listener)
        val rooms = launch {
            connected.await()
            fun membership(id: String, type: String) {
                val packet = buildJsonArray {
                    add("events:chat")
                    addJsonObject {
                        put("chat_id", id)
                        putJsonObject("data") { put("type", type) }
                    }
                }
                if (!socket.send("42$packet")) close(IOException("Chat room unavailable"))
            }
            var previous: String? = null
            openChat.distinctUntilChanged().collect { id ->
                previous?.let { membership(it, "leave") }
                previous = id?.takeIf(String::isNotBlank)
                previous?.let { membership(it, "join") }
            }
        }
        awaitClose {
            synchronized(connection) {
                disposed = true
                owned?.let { connection.compareAndSet(it, null) }
            }
            rooms.cancel()
            timeout.cancel()
            socket.cancel()
        }
    }.buffer(64).onEach { backoff = 1_000L }.retryWhen { failure, _ ->
        if (failure !is IOException) return@retryWhen false
        delay(backoff)
        backoff = (backoff * 2).coerceAtMost(30_000L)
        true
    })
}
