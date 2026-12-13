import com.maticcm.openwebuiclient.core.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.*
import kotlin.time.TimeMark
import kotlin.time.TimeSource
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

/** Only the signed-in session is persisted. Chat drafts and transcripts are temporary. */
internal class DarwinChat(persist: Boolean = true) {
    private val ephemeral = MutableStateFlow(!persist)
    val temporarySession = ephemeral.asStateFlow()

    fun continueWithoutSaving() {
        if (!current.value.restoringSession || current.value.isBusy) return
        ephemeral.value = true
        current.value = ClientState()
    }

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
    private val current = MutableStateFlow(ClientState(restoringSession = true))
    val state = current.asStateFlow()

    private var replyJob: Job? = null

    fun close() {
        stop()
        http.close()
    }
    fun draft(text: String) = current.update { it.copy(draft = text) }
    fun select(model: ChatModel) = current.update { it.copy(selectedModel = model) }
    fun newChat() = current.update { it.copy(conversation = null, draft = "", notice = null) }

    suspend fun disconnect() = request {
        if (!ephemeral.value && !SessionStore.clear()) throw ApiException(null, "Unlock your phone and try signing out again.")
        val user = account
        val server = current.value.activeProfile?.endpoint
        account = null
        current.value = ClientState(isBusy = true)
        if (user != null && server != null) {
            val confirmed = kotlinx.coroutines.withTimeoutOrNull(5_000) {
                try {
                    http.post(server.baseUrl + "/api/v1/auths/signout") {
                        bearerAuth(user.token)
                        contentType(ContentType.Application.Json)
                        setBody("{}")
                    }.payload()["status"]?.jsonPrimitive?.booleanOrNull == true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            }
            if (confirmed != true) current.update {
                it.copy(notice = "Signed out on this iPhone. The server couldn’t confirm sign-out.")
            }
        }
    }

    suspend fun restore() = request {
        current.update { it.copy(restoringSession = true) }
        if (ephemeral.value) {
            current.update { it.copy(restoringSession = false) }
            return@request
        }
        val saved = try {
            SessionStore.load()
        } catch (_: KeychainEntitlementUnavailable) {
            // Some externally signed builds cannot use a Keychain access group.
            ephemeral.value = true
            null
        } catch (_: Exception) {
            throw ApiException(null, "Unable to open the saved session. Unlock your iPhone and retry.")
        }
        if (saved != null) {
            try {
                open(endpoint(saved.server), Account(saved.token, saved.name), remember = false)
            } catch (failure: ApiException) {
                if (failure.status != 401 || !SessionStore.clear()) throw failure
                current.update { it.copy(notice = "Your session expired. Sign in again.") }
            }
        }
        current.update { it.copy(restoringSession = false) }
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
        val user = Account(token, auth["name"]?.jsonPrimitive?.contentOrNull ?: email.trim())
        open(server, user, remember = !ephemeral.value)
    }

    private suspend fun open(server: ServerEndpoint, user: Account, remember: Boolean) {
        val list = http.get(server.baseUrl + "/api/models") { bearerAuth(user.token) }.payload()
        val models = parseChatModels(list.getValue("data").jsonArray)
        if (models.isEmpty()) throw ApiException(null, "No models are available to this account.")
        if (remember && !SessionStore.save(PhoneSession(server.baseUrl, user.token, user.displayName))) {
            throw ApiException(null, "Unable to save the session in Keychain. Unlock your iPhone and retry.")
        }
        account = user
        current.update {
            it.copy(activeProfile = ServerProfile(server.baseUrl, Url(server.baseUrl).host, server),
                accountName = user.displayName, models = models, selectedModel = models.first(),
                destination = Destination.CHAT)
        }
    }

    fun stop() {
        replyJob?.cancel()
    }

    suspend fun send() = request {
        val snapshot = current.value
        val server = snapshot.activeProfile?.endpoint ?: return@request
        val model = snapshot.selectedModel ?: return@request
        val user = account ?: return@request
        if (snapshot.draft.isBlank()) return@request

        // An interrupted turn remains visible for copying, but retrying replaces it.
        val previous = snapshot.conversation
        val prior = if (previous?.unconfirmedReply == true) previous.messages.dropLast(2)
            else previous?.messages.orEmpty()
        val messages = prior + ChatMessage(prior.size.toString(), Role.USER, snapshot.draft.trim())
        val assistant = ChatMessage(messages.size.toString(), Role.ASSISTANT, "", modelId = model.id)
        val answer = StringBuilder()
        val reasoning = StringBuilder()
        val citations = linkedSetOf<Citation>()
        fun turn(incomplete: Boolean): Conversation {
            val reply = assistant.copy(text = answer.toString(), reasoning = reasoning.toString(),
                citations = citations.toList())
            return Conversation("temporary", "Temporary chat", messages + reply, model.id,
                unconfirmedReply = incomplete)
        }

        replyJob = currentCoroutineContext().job
        current.update { it.copy(isStreaming = true, conversation = turn(true)) }
        try {
            withContext(Dispatchers.Default) {
                var lastFrame: TimeMark? = null
                http.preparePost(server.baseUrl + "/api/chat/completions") {
                    bearerAuth(user.token)
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Accept, "text/event-stream, application/json")
                    setBody(buildJsonObject {
                        put("model", model.id)
                        put("stream", true)
                        putJsonArray("messages") {
                            messages.forEach { message ->
                                addJsonObject {
                                    put("role", message.role.name.lowercase())
                                    put("content", message.text)
                                }
                            }
                        }
                    }.toString())
                }.execute { response ->
                    response.readReplies { events ->
                        for (event in events) {
                            when (event) {
                                is ReplyEvent.Text -> {
                                    if (answer.length + event.delta.length > 2_000_000) {
                                        throw ApiException(null, "This reply exceeds the client’s size limit.")
                                    }
                                    answer.append(event.delta)
                                }
                                is ReplyEvent.Reasoning ->
                                    reasoning.append(event.delta.take(120_000 - reasoning.length))
                                is ReplyEvent.Sources -> citations.addAll(event.citations.take(40 - citations.size))
                            }
                        }
                        // Avoid rebuilding the whole transcript for every token.
                        if (events.isNotEmpty() && (lastFrame?.elapsedNow()?.inWholeMilliseconds ?: 40) >= 40) {
                            current.update { it.copy(conversation = turn(true)) }
                            lastFrame = TimeSource.Monotonic.markNow()
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            if (answer.isBlank()) throw ApiException(null, "The model returned no text. Try another model.")
            current.update { it.copy(conversation = turn(false), draft = "", isStreaming = false) }
        } catch (error: Exception) {
            val stopped = !currentCoroutineContext().isActive
            // A failed retry that delivered nothing must not erase the last partial answer.
            val partial = if (answer.isNotBlank() || reasoning.isNotBlank()) turn(true) else previous
            val reason = when {
                stopped -> "Reply stopped."
                error is ApiException -> error.message ?: "Reply interrupted."
                else -> "Connection interrupted."
            }
            current.update {
                it.copy(isStreaming = false, conversation = partial, draft = snapshot.draft,
                    notice = "$reason Your draft is ready to edit or retry.")
            }
            if (error is CancellationException) throw error
        } finally {
            replyJob = null
        }
    }
}

private suspend fun HttpResponse.readReplies(emit: (List<ReplyEvent>) -> Unit) {
    if (!status.isSuccess() || contentType()?.match(ContentType.Text.EventStream) != true) {
        emit(payload().replyEvents("message"))
        return
    }
    val stream = bodyAsChannel()
    val decoder = ReplyStreamDecoder()
    while (!decoder.done) {
        currentCoroutineContext().ensureActive()
        val line = stream.readUTF8Line(2 * 1024 * 1024) ?: break
        emit(decoder.feed(line))
    }
    decoder.end()
}
