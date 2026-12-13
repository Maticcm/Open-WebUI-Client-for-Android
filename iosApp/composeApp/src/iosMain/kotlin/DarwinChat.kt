import com.maticcm.openwebuiclient.core.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.*

private fun endpoint(input: String): ServerEndpoint {
    val raw = input.trim().trimEnd('/')
    val url = try { Url(raw) } catch (_: Exception) { null }
    if (url == null || !raw.startsWith("https://", ignoreCase = true) ||
        url.host.isBlank() || url.user != null || url.password != null ||
        '?' in raw || '#' in raw || '\\' in raw || raw.any(Char::isWhitespace)
    ) throw ApiException(null, "Enter your Open WebUI HTTPS address without a query or credentials.")
    return ServerEndpoint(raw)
}

private suspend fun HttpResponse.payload(): JsonObject {
    if (!status.isSuccess()) throw ApiException(status.value, when (status.value) {
        400, 401 -> "Check your sign-in details or reconnect to your server."
        403 -> "Your account doesn’t have access."
        404 -> "Check your Open WebUI server address."
        429 -> "Too many requests. Try again shortly."
        else -> "Server returned HTTP ${status.value}. Try again."
    })
    return Json.parseToJsonElement(bodyAsText()).jsonObject
}

/** Sessions and temporary transcripts live only as long as this controller. */
internal class DarwinChat {
    private val http = HttpClient(Darwin) {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 180_000 }
        engine {
            configureSession {
                setHTTPCookieStorage(null)
                setURLCache(null)
            }
        }
    }
    private var account: Account? = null
    private val current = MutableStateFlow(ClientState())
    val state = current.asStateFlow()

    fun close() = http.close()
    fun draft(text: String) = current.update { it.copy(draft = text) }
    fun select(model: ChatModel) = current.update { it.copy(selectedModel = model) }
    fun newChat() = current.update { it.copy(conversation = null, draft = "", notice = null) }

    fun disconnect() {
        account = null
        current.value = ClientState()
    }

    private suspend fun request(action: suspend () -> Unit) {
        if (current.value.isBusy) return
        current.update { it.copy(isBusy = true, notice = null) }
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            current.update { it.copy(notice = (e as? ApiException)?.message
                ?: "Couldn’t load the response. Check your connection and server address.") }
        } finally {
            current.update { it.copy(isBusy = false) }
        }
    }

    suspend fun connect(address: String, email: String, password: String) = request {
        val server = endpoint(address)
        val auth = http.post(server.baseUrl + "/api/v1/auths/signin") {
            contentType(ContentType.Application.Json)
            setBody(passwordRequest(email, password).toString())
        }.payload()
        val token = auth["token"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: throw ApiException(null, "This server did not return a session. Check password sign-in support.")
        val list = http.get(server.baseUrl + "/api/models") { bearerAuth(token) }.payload()
        val models = parseChatModels(list.getValue("data").jsonArray)
        if (models.isEmpty()) throw ApiException(null, "No models are available to this account.")
        val user = Account(token, auth["name"]?.jsonPrimitive?.contentOrNull ?: email.trim())
        account = user
        current.update {
            it.copy(activeProfile = ServerProfile(server.baseUrl, Url(server.baseUrl).host, server),
                accountName = user.displayName, models = models, selectedModel = models.first(),
                destination = Destination.CHAT)
        }
    }

    suspend fun send() = request {
        val snapshot = current.value
        val server = snapshot.activeProfile?.endpoint ?: return@request
        val model = snapshot.selectedModel ?: return@request
        val user = account ?: return@request
        val prior = snapshot.conversation?.messages.orEmpty()
        if (snapshot.draft.isBlank()) return@request
        val messages = prior + ChatMessage(prior.size.toString(), Role.USER, snapshot.draft.trim())
        val response = http.post(server.baseUrl + "/api/chat/completions") {
            bearerAuth(user.token)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("model", model.id)
                put("stream", false)
                putJsonArray("messages") {
                    messages.forEach { message ->
                        addJsonObject {
                            put("role", message.role.name.lowercase())
                            put("content", message.text)
                        }
                    }
                }
            }.toString())
        }.payload()
        val text = response["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")
            ?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: throw ApiException(null, "The model returned no text. Try another model.")
        val assistant = ChatMessage(messages.size.toString(), Role.ASSISTANT, text, modelId = model.id)
        current.update {
            it.copy(conversation = Conversation("temporary", "Temporary chat", messages + assistant, model.id),
                draft = "")
        }
    }
}
