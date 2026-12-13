package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.*
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

internal class ServerVoice(
    private val api: OpenWebUiApi,
    private val server: ServerEndpoint,
    private val currentToken: () -> String,
) : VoiceService {
    constructor(api: OpenWebUiApi, server: ServerEndpoint, token: String) : this(api, server, { token })
    private val token get() = currentToken()

    private val audio = listOf("api", "v1", "audio")
    private suspend fun get(vararg path: String) = api.request(server, path.toList(), token).objectValue()
    private suspend fun optional(vararg path: String) = try {
        get(*path)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    override suspend fun configuration(): VoiceConfig {
        val auth = get("api", "v1", "auths", "")
        fun allowed(name: String) = auth.string("role") == "admin" ||
            auth.nested("permissions")?.nested("chat")?.boolean(name) == true
        val config = get("api", "config").nested("audio") ?: throw IOException()
        val tts = config.nested("tts")
        val realtime = config.nested("realtime")
        val serverSpeech = !tts?.string("engine").isNullOrBlank()
        val ui = optional("api", "v1", "users", "user", "settings")?.nested("ui")
        val prefs = ui?.nested("audio")
        val reading = prefs?.nested("tts")
        val catalog = if (serverSpeech && allowed("tts")) {
            optional("api", "v1", "audio", "voices")?.get("voices") as? JsonArray
        } else null
        val voices = catalog.orEmpty().mapNotNull {
            val obj = it as? JsonObject ?: return@mapNotNull null
            val id = obj.string("id") ?: return@mapNotNull null
            id to (obj.string("name") ?: id)
        }.toMap()
        val default = tts?.string("voice").orEmpty()
        return VoiceConfig(
            allowed("stt"), allowed("tts"), allowed("call"), serverSpeech, voices,
            tts?.string("split_on") ?: "punctuation",
            realtime?.string("model")?.takeIf { realtime.boolean("enabled") == true && allowed("call") },
            VoicePreferences(
                language = prefs?.nested("stt")?.string("language").orEmpty(),
                autoSend = ui?.boolean("speechAutoSend") == true,
                autoPlay = ui?.boolean("responseAutoPlayback") == true,
                speed = (reading?.get("playbackRate") as? JsonPrimitive)?.floatOrNull?.coerceIn(.5f, 2f) ?: 1f,
                deviceSpeech = !serverSpeech || reading?.string("engine") == "browser",
                serverVoice = reading?.string("voice")?.takeIf { reading.string("defaultVoice") == default } ?: default,
            ),
        )
    }

    override suspend fun transcribe(wav: ByteArray, language: String): String {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "voice.wav", wav.toRequestBody("audio/wav".toMediaType())).apply { if (language.isNotBlank()) addFormDataPart("language", language) }.build()
        return api.request(server, audio + "transcriptions", token, rawBody = body)
            .objectValue().string("text").orEmpty().trim()
    }

    override suspend fun synthesize(input: String, voice: String): ByteArray = suspendCancellableCoroutine { result ->
        val body = buildJsonObject { put("input", input); put("voice", voice) }
        val call = api.http.newCall(api.buildRequest(server, audio + "speech", token, body)
            .newBuilder().header("Accept", "audio/*").build())
        result.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = result.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) {
                try {
                    val bytes = response.use {
                        val source = it.body?.source() ?: throw IOException()
                        if (!it.isSuccessful || source.request(16L * 1024 * 1024)) throw IOException()
                        source.readByteArray()
                    }
                    result.resume(bytes)
                } catch (e: Exception) {
                    result.resumeWithException(e)
                }
            }
        })
    }

    override fun connect(chat: Conversation?, model: String, receive: (VoiceEvent) -> Unit): VoiceBridge =
        RealtimeBridge(api.http, endpointUrl(server, audio + "realtime", emptyMap()), token, chat, model, receive)
}
