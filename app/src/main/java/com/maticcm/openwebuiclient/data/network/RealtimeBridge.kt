package com.maticcm.openwebuiclient.data.network

import android.util.Base64
import com.maticcm.openwebuiclient.core.*
import kotlinx.serialization.json.*
import okhttp3.*

internal class RealtimeBridge(
    client: OkHttpClient,
    url: HttpUrl,
    private val token: String,
    private val chat: Conversation?,
    private val model: String,
    private val receive: (VoiceEvent) -> Unit,
) : WebSocketListener(), VoiceBridge {
    private val socket = client.newWebSocket(Request.Builder().url(url).build(), this)
    private var responseId: String? = null

    private fun send(type: String, data: JsonObjectBuilder.() -> Unit = {}) {
        if (!socket.send(buildJsonObject { put("type", type); data() }.toString())) socket.cancel()
    }

    override fun onOpen(webSocket: WebSocket, response: Response) {
        webSocket.send(buildJsonObject {
            put("type", "auth")
            put("token", token)
            put("model_id", model)
            chat?.let { put("chat_id", it.id) }
        }.toString())
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        try {
            val event = Json.parseToJsonElement(text).jsonObject
            when (event.string("type")) {
                "bridge.ready" -> {
                    check(event["sample_rate"]?.jsonPrimitive?.int == 24000)
                    send("bridge.context") {
                        putJsonArray("messages") {
                            chat?.messages?.takeLast(20)?.forEach { message ->
                                if (message.text.isNotBlank()) addJsonObject {
                                    put("role", message.role.name.lowercase())
                                    put("content", message.text.take(3000))
                                }
                            }
                        }
                    }
                    receive(VoiceEvent.Ready)
                }
                "input_audio_buffer.speech_started" -> {
                    responseId?.let { send("response.cancel") { put("response_id", it) } }
                    responseId = null
                    receive(VoiceEvent.Interrupt)
                }
                "conversation.item.input_audio_transcription.completed" -> {
                    val transcript = event.requiredString("transcript")
                    receive(VoiceEvent.Speech(transcript, Role.USER))
                    send("bridge.respond") { put("item_id", event.requiredString("item_id")) }
                }
                "response.created" -> responseId = event.nested("response")?.string("id")
                "response.output_audio.delta" -> if (responseId == event.string("response_id")) {
                    receive(VoiceEvent.Audio(Base64.decode(event.requiredString("delta"), Base64.DEFAULT)))
                }
                "response.output_audio_transcript.done" -> if (responseId == event.string("response_id")) {
                    receive(VoiceEvent.Speech(event.requiredString("transcript"), Role.ASSISTANT))
                }
                "response.done" -> if (responseId == event.nested("response")?.string("id")) responseId = null
                "bridge.error", "error" -> error("Call failed")
            }
        } catch (_: Exception) {
            webSocket.cancel()
            receive(VoiceEvent.Disconnected)
        }
    }

    override fun append(pcm: ByteArray) {
        if (socket.queueSize() > 256000) socket.cancel()
        else send("input_audio_buffer.append") { put("audio", Base64.encodeToString(pcm, Base64.NO_WRAP)) }
    }

    override fun clear() = send("input_audio_buffer.clear")
    override fun close() { socket.close(1000, null) }
    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = receive(VoiceEvent.Disconnected)
    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.close(code, null)
        receive(VoiceEvent.Disconnected)
    }
}
