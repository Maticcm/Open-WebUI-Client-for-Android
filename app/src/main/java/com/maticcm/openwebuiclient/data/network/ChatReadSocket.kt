package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.ServerEndpoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** One Engine.IO v4 connection scoped to this read. Never replay a write on reconnect. */
internal suspend fun OkHttpClient.markConversationRead(server: ServerEndpoint, token: String, id: String): Long {
    require(id.isNotBlank())
    if (token.isBlank()) throw ApiException(401, "Please sign in again.")
    val url = endpointUrl(server, listOf("ws", "socket.io", ""),
        mapOf("EIO" to "4", "transport" to "websocket"))
    val confirmed = CompletableDeferred<Long>()
    val listener = object : WebSocketListener() {
        private var authSent = false
        private var sent = false

        private fun fail() {
            confirmed.completeExceptionally(ApiException(null, "Could not confirm the read status."))
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (confirmed.isCompleted) return
            when {
                text == "2" -> webSocket.send("3")
                text.startsWith("0{") && !authSent -> {
                    authSent = true
                    if (!webSocket.send("40" + buildJsonObject { put("token", token) })) fail()
                }
                text.startsWith("40{") && authSent && !sent -> {
                    sent = true
                    val payload = buildJsonArray {
                        add("events:chat")
                        addJsonObject {
                            put("chat_id", id)
                            putJsonObject("data") { put("type", "last_read_at") }
                        }
                    }
                    if (!webSocket.send("42$payload")) fail()
                }
                text.startsWith("42[") && sent -> {
                    val event = runCatching { Json.parseToJsonElement(text.substring(2)) as? JsonArray }
                        .getOrNull() ?: return
                    if (event.firstOrNull() != JsonPrimitive("events")) return
                    val item = event.getOrNull(1) as? JsonObject ?: return
                    val data = item.nested("data") ?: return
                    if (item.string("chat_id") != id || data.string("type") != "chat:list") return
                    val update = data.nested("data") ?: return
                    if (update.string("chat_id") != id) return
                    val timestamp = (update["last_read_at"] as? JsonPrimitive)?.takeUnless { it.isString }
                        ?.longOrNull?.takeIf { it > 0 } ?: return
                    confirmed.complete(timestamp)
                }
                text == "1" || text == "41" || text.startsWith("44") -> fail()
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = fail()
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = fail()
    }

    return withTimeoutOrNull(4_000) {
        // The API client disables redirects and retries. Enforce this for every caller.
        val client = newBuilder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).build()
        val socket = client.newWebSocket(Request.Builder().url(url).build(), listener)
        var closing = false
        try {
            confirmed.await().also { closing = socket.close(1000, null) }
        } finally {
            confirmed.cancel()
            if (!closing) socket.cancel()
        }
    } ?: throw ApiException(null, "Timed out confirming the read status.")
}
