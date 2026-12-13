package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.ChatChange
import com.maticcm.openwebuiclient.core.chatChange
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import okhttp3.*
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Feed only invalidations into the foreground reader. Reconnects do not resend user actions. */
internal fun OkHttpClient.observeChat(server: ServerEndpoint, token: String): Flow<ChatChange> = flow {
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
        val listener = object : WebSocketListener() {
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
                        joined = true
                        timeout.cancel()
                        trySend(ChatChange(null, true, true)) // Reconcile changes missed while disconnected.
                    }
                    text.startsWith("44") -> close()
                    text == "1" || text == "41" -> close(IOException("Chat events disconnected"))
                    joined -> chatChange(text)?.let { trySend(it) }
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
        awaitClose {
            timeout.cancel()
            socket.cancel()
        }
    }.onEach { backoff = 1_000L }.retryWhen { failure, _ ->
        if (failure !is IOException) return@retryWhen false
        delay(backoff)
        backoff = (backoff * 2).coerceAtMost(30_000L)
        true
    })
}
