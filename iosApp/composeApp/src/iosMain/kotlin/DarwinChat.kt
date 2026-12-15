import com.maticcm.openwebuiclient.core.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.plugins.onUpload
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.readUTF8Line
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.*
import platform.Foundation.NSUUID
import kotlin.time.Clock
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.*

internal fun phoneEndpoint(input: String): ServerEndpoint {
    try {
        val raw = ServerAddressPolicy.prepare(input).trimEnd('/')
        val url = try { Url(raw) } catch (_: Exception) {
            throw ApiException(null, "Check the server name and port.")
        }
        if (url.user != null || url.password != null || url.port !in 1..65535)
            throw ApiException(null, "Enter a valid server address without credentials.")
        ServerAddressPolicy.validateHost(url.host)
        if (url.protocol == URLProtocol.HTTPS) return ServerEndpoint(raw)
        if (url.protocol == URLProtocol.HTTP && ServerAddressPolicy.isPrivateHttp(raw, url.host))
            return ServerEndpoint(raw, allowInsecure = true)
        throw ApiException(null, "Use HTTPS or enter a private network IPv4 address for HTTP.")
    } catch (invalid: IllegalArgumentException) {
        throw ApiException(null, invalid.message ?: "Check the server address.")
    }
}

internal fun authorizedEndpoint(input: String, approved: ServerEndpoint? = null): ServerEndpoint {
    val server = phoneEndpoint(input)
    if (server.allowInsecure && approved != server)
        throw ApiException(null, "Confirm this unencrypted connection before signing in.")
    return server
}

private suspend fun HttpResponse.jsonBody(): JsonElement {
    if (!status.isSuccess()) throw ApiException(status.value, when (status.value) {
        in 300..399 -> "Enter the final Open WebUI address. Sign-in redirects are disabled."
        400, 401 -> "Check your sign-in details or reconnect to your server."
        403 -> "Your account doesn’t have access."
        404 -> "Check your Open WebUI server address."
        429 -> "Too many requests. Try again shortly."
        else -> "Server returned HTTP ${status.value}. Try again."
    })
    return Json.parseToJsonElement(bodyAsText())
}

private suspend fun HttpResponse.payload() = jsonBody().jsonObject

private fun safeSource(raw: String): String? {
    val parsed = runCatching { Url(raw) }.getOrNull() ?: return null
    return raw.takeIf { parsed.protocol in listOf(URLProtocol.HTTP, URLProtocol.HTTPS) &&
        parsed.user == null && parsed.password == null && parsed.host.isNotBlank() }
}

/** Session persistence and server conversation persistence are independent. */
internal class DarwinChat(
    persist: Boolean = true,
    private val onUploadReceipt: (String) -> Unit = {},
) {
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

    private var writer: PhoneDraftWriter? = null

    fun checkpoint(flush: Boolean = true) {
        val target = writer ?: return
        val rows = drafts.snapshot(current.value, privateChat.value)
        target.enqueue(rows, flush)
    }

    fun close() {
        checkpoint()
        stop()
        http.close()
    }
    fun draft(text: String) {
        current.update { it.copy(draft = text) }
        if (!privateChat.value) checkpoint(flush = text.isEmpty())
    }
    private val drafts = ChatEditors()

    fun select(model: ChatModel) {
        val state = current.value
        if (state.isBusy || model !in state.models) return
        if (!privateChat.value) drafts.select(state.conversation, model.id)
        current.update { it.copy(selectedModel = model) }
        if (!privateChat.value) checkpoint()
    }
    private val privateChat = MutableStateFlow(false)
    val temporary = privateChat.asStateFlow()
    private val more = MutableStateFlow<Int?>(null)
    val nextPage = more.asStateFlow()

    private fun switchTo(conversation: Conversation?, temporary: Boolean = false) {
        val editor = drafts.switch(current.value, conversation, privateChat.value, temporary)
        privateChat.value = temporary
        current.update { state ->
            val selected = editor.resolveModel(state.models, conversation?.modelId)
                ?: if (conversation?.modelId == null) state.selectedModel ?: state.models.firstOrNull() else null
            state.copy(conversation = conversation, isTemporary = temporary, notice = null, selectedModel = selected,
                draft = editor.text, draftAttachments = editor.files)
        }
        checkpoint()
    }

    fun newChat(temporary: Boolean = false) {
        if (!current.value.isBusy) switchTo(null, temporary)
    }

    private fun path(id: String): String {
        if (id.isBlank() || id == "." || id == ".." || id.any { !it.isLetterOrDigit() && it !in "-_" })
            throw ApiException(null, "Invalid conversation identifier.")
        return checkNotNull(current.value.activeProfile).endpoint.baseUrl + "/api/v1/chats/" + id
    }

    private val conversations = ConversationRepository(ConversationTransport { parts, body, delete ->
        val url = path(parts.first()) + parts.drop(1).joinToString("") { "/$it" }
        http.request(url) {
            method = when {
                delete -> HttpMethod.Delete
                body != null -> HttpMethod.Post
                else -> HttpMethod.Get
            }
            bearerAuth(checkNotNull(account).token)
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }.jsonBody()
    }, ::safeSource)

    fun attachmentPicker(): (ServerFile) -> Boolean {
        val owner = account
        val chatId = current.value.conversation?.id
        return { file ->
            val editor = current.value
            if (owner == null || owner !== account || chatId != editor.conversation?.id ||
                privateChat.value || !editor.canReuse(file)) false
            else {
                current.value = editor.copy(draftAttachments = editor.draftAttachments + file.attachment, notice = null)
                checkpoint()
                true
            }
        }
    }

    fun detach(id: String) {
        current.update { it.removeDraftFile(id).copy(notice = null) }
        checkpoint()
    }

    private suspend fun permissions(server: ServerEndpoint, user: Account) =
        http.get(server.baseUrl + "/api/v1/auths/") { bearerAuth(user.token) }.payload().chatPermissions()

    /** Bound before Files opens so a delayed picker cannot upload under another session. */
    fun documentUploader(): suspend (AttachmentInput, (String) -> Unit) -> Unit {
        val owner = checkNotNull(account)
        val state = current.value
        val server = checkNotNull(state.activeProfile).endpoint
        val attach = attachmentPicker()
        fun validate() {
            val now = current.value
            if (owner !== account || state.conversation?.id != now.conversation?.id ||
                state.selectedModel?.id != now.selectedModel?.id || !now.canAttachFiles || now.isBusy ||
                now.draftAttachments.size >= MaxDraftAttachments)
                throw ApiException(409, "Reopen Files for the current conversation.")
        }
        return { input, progress ->
            validate()
            val photo = isRasterAttachmentType(input.contentType)
            if (photo && !current.value.canAttachImages)
                throw ApiException(null, "Choose a model that supports images.")
            if (!permissions(server, owner).uploadFiles)
                throw ApiException(403, "This account cannot upload files.")
            validate()
            val base = server.baseUrl + "/api/v1/files/"
            val response = http.submitFormWithBinaryData(base, formData {
                append("file", input.bytes, Headers.build {
                    append(HttpHeaders.ContentType, input.contentType)
                    append(HttpHeaders.ContentDisposition, "filename=\"" + input.name.replace('"', '_') + "\"")
                })
            }) {
                bearerAuth(owner.token)
                parameter("process", !photo)
                onUpload { sent, total ->
                    if (total != null && total > 0) progress("Uploading " + (sent * 100 / total) + "%")
                }
            }.payload()
            val id = response.getValue("id").jsonPrimitive.content
            require(id.matches(Regex("[a-zA-Z0-9_-]{1,128}")))
            suspend fun finish(initial: String?) {
                validate()
                if (!photo) {
                    suspend fun status(): String? {
                        validate()
                        return http.get(base + id + "/process/status") { bearerAuth(owner.token) }
                            .payload()["status"]?.jsonPrimitive?.contentOrNull
                    }
                    awaitAttachmentProcessing(initial ?: status()) { status() }
                }
                validate()
                val file = serverFiles().detail(id)
                validate()
                if (!attach(file)) throw ApiException(409, "Uploaded. Open My files to attach it.")
            }
            suspend fun finishOrSave(initial: String?, firstAttempt: Boolean) {
                try {
                    validate()
                    if (firstAttempt) onUploadReceipt(state.draft)
                    finish(initial)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failed: AttachmentProcessingFailed) {
                    throw failed
                } catch (failure: Exception) {
                    val status = (failure as? ApiException)?.status
                    if (status != null && status < 500 && status != 408 && status != 429) throw failure
                    throw SavedUpload { finishOrSave(null, firstAttempt = false) }
                }
            }
            if (!photo) progress("Processing")
            finishOrSave((response["data"] as? JsonObject)?.get("status")?.jsonPrimitive?.contentOrNull,
                firstAttempt = true)
        }
    }

    fun serverFiles(): ServerFiles {
        val owner = checkNotNull(account)
        val base = checkNotNull(current.value.activeProfile).endpoint.baseUrl
        return ServerFiles(transfer = { path, write ->
            if (owner !== account) throw CancellationException()
            http.prepareGet(base + "/" + path.joinToString("/")) {
                bearerAuth(owner.token)
            }.execute { response ->
                check(response.status == HttpStatusCode.OK)
                val size = response.contentLength()
                require(size == null || size in 0L..MaxAttachmentBytes.toLong())
                val channel = response.bodyAsChannel()
                val buffer = ByteArray(64 * 1024)
                var received = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = channel.readAvailable(buffer, 0, buffer.size)
                    if (count < 0) break
                    if (owner !== account) throw CancellationException()
                    received += count
                    require(received <= MaxAttachmentBytes)
                    if (count > 0) write(buffer, count)
                }
                check(size == null || received == size)
                if (owner !== account) throw CancellationException()
            }
        }) { path, query, payload, delete ->
            if (owner !== account) throw CancellationException()
            val result = http.request(base + "/" + path.joinToString("/")) {
                method = when {
                    delete -> HttpMethod.Delete
                    payload != null -> HttpMethod.Post
                    else -> HttpMethod.Get
                }
                bearerAuth(owner.token)
                query.forEach { (key, value) -> parameter(key, value) }
                if (payload != null) {
                    contentType(ContentType.Application.Json)
                    setBody(payload.toString())
                }
            }.jsonBody()
            if (owner !== account) throw CancellationException()
            result
        }
    }

    suspend fun openConversation(id: String) = request {
        val conversation = withContext(Dispatchers.Default) { conversations.load(id) }
        switchTo(conversation)
    }

    suspend fun forkConversation(id: String, messageId: String) = request {
        val snapshot = current.value
        val source = snapshot.conversation ?: return@request
        val owner = account ?: return@request
        if (!snapshot.chatImportAllowed || privateChat.value || snapshot.staleConversation ||
            snapshot.isStreaming || source.id != id || source.messages.none { it.id == messageId }
        ) return@request

        val endpoint = checkNotNull(snapshot.activeProfile).endpoint
        if (!permissions(endpoint, owner).importChats)
            throw ApiException(403, "Your account doesn’t have permission to fork chats.")

        val url = path(id) + "/fork"
        val payload = buildJsonObject { put("message_id", messageId) }
        val copy = try {
            val result = http.post(url) {
                bearerAuth(owner.token)
                contentType(ContentType.Application.Json)
                setBody(payload.toString())
            }.payload()
            val newId = (result["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (newId.isNullOrBlank() || newId == id)
                throw ApiException(null, "The server did not confirm a separate chat. Refresh your chats before retrying.")
            val chat = result["chat"] as? JsonObject
            val fork = if (chat?.get("history") is JsonObject || chat?.get("messages") is JsonArray) {
                result.readConversationGraph(::safeSource)
            } else {
                conversations.load(newId)
            }
            if (fork.id != newId || fork.messages.lastOrNull()?.id != messageId)
                throw ApiException(null, "The fork could not be confirmed. Refresh your chats before retrying.")
            fork
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: ApiException) {
            throw when (e.status) {
                404 -> ApiException(404, "The message is unavailable or this server does not support forking.")
                405 -> ApiException(405, "This server does not support forking.")
                409 -> ApiException(409, "Wait for the current response to finish.")
                else -> if ((e.status ?: 0) >= 500) {
                    ApiException(e.status, "The fork could not be confirmed. Refresh your chats before retrying.")
                } else e
            }
        } catch (_: Exception) {
            // The server might have committed the fork before the response was lost.
            throw ApiException(null, "The fork could not be confirmed. Refresh your chats before retrying.")
        }

        if (owner !== account || current.value.conversation?.id != id) return@request
        switchTo(copy)
        val summary = ConversationSummary(copy.id, copy.title, copy.pinned, copy.archived, copy.folderId, copy.updatedAt)
        current.update { it.copy(history = listOf(summary) + it.history.filterNot { row -> row.id == copy.id }) }
    }

    suspend fun refreshHistory(page: Int = 1, archived: Boolean = false) = request { history(page, archived) }

    private suspend fun history(page: Int, archived: Boolean = false) {
        val base = checkNotNull(current.value.activeProfile).endpoint.baseUrl + "/api/v1/chats/"
        val token = checkNotNull(account).token
        val rows = http.get(if (archived) base + "archived" else base) {
            bearerAuth(token)
            parameter("page", page)
            if (!archived) parameter("include_folders", true)
        }.jsonBody().jsonArray.map { it.jsonObject.chatSummary().copy(archived = archived) }
        val prior = when {
            page > 1 -> if (archived) current.value.archivedHistory.orEmpty() else current.value.history
            archived -> emptyList()
            else -> http.get(base + "pinned") { bearerAuth(token) }.jsonBody()
                .jsonArray.map { it.jsonObject.chatSummary().copy(pinned = true) }
        }
        val combined = (prior + rows).distinctBy { it.id }
        more.value = (page + 1).takeIf { rows.size >= 60 && (page == 1 || combined.size > prior.size) }
        current.update { if (archived) it.copy(archivedHistory = combined) else it.copy(history = combined) }
    }

    suspend fun search(text: String, page: Int): ChatSearchPage {
        val server = checkNotNull(current.value.activeProfile).endpoint
        val rows = http.get(server.baseUrl + "/api/v1/chats/search") {
            bearerAuth(checkNotNull(account).token)
            parameter("text", text.trim())
            parameter("page", page)
        }.jsonBody().jsonArray.map { it.jsonObject.chatSummary() }
        return ChatSearchPage.fromServer(rows, page)
    }

    suspend fun manage(row: ConversationSummary, action: ChatOperation, title: String, archived: Boolean) = request {
        val changed = withContext(Dispatchers.Default) {
            when (action) {
                ChatOperation.Pin -> conversations.pin(row.id, !row.pinned)
                ChatOperation.Archive -> conversations.archive(row.id, !row.archived)
                ChatOperation.Rename -> row.copy(title = conversations.rename(row.id, title).title)
            }
        }
        current.update { state ->
            val active = state.conversation
            if (active?.id == changed.id) state.copy(conversation = active.copy(
                title = changed.title, pinned = changed.pinned, archived = changed.archived
            )) else state
        }
        history(1, archived)
    }

    fun titleSuggester(id: String): suspend () -> String {
        val owner = checkNotNull(account)
        val server = checkNotNull(current.value.activeProfile).endpoint
        fun verifySession() {
            if (owner !== account || server != current.value.activeProfile?.endpoint) throw CancellationException()
        }
        return {
            verifySession()
            val conversation = conversations.load(id)
            verifySession()
            val snapshot = current.value
            val model = conversation.messages.lastOrNull { it.role == Role.ASSISTANT }?.modelId
                ?: conversation.modelId ?: snapshot.selectedModel?.id
            if (model == null || snapshot.models.none { it.id == model })
                throw ApiException(null, "The conversation’s model is unavailable.")
            if (conversation.messages.isEmpty()) throw ApiException(null, "Add a message before generating a title.")
            val body = buildJsonObject {
                put("model", model)
                putJsonArray("messages") {
                    conversation.messages.forEach { message ->
                        add(buildJsonObject {
                            put("role", message.role.name.lowercase())
                            put("content", message.text)
                        })
                    }
                }
            }
            suspend fun complete(route: String): JsonObject {
                verifySession()
                val response = http.post(server.baseUrl + "/api/v1/" + route + "/title/completions") {
                    bearerAuth(owner.token)
                    contentType(ContentType.Application.Json)
                    setBody(body.toString())
                }
                if (response.status.value in listOf(404, 405))
                    throw ApiException(response.status.value, "Title generation is unavailable on this server.")
                return response.payload()
            }
            val response = try {
                complete("system_model")
            } catch (failure: ApiException) {
                if (failure.status !in listOf(404, 405)) throw failure
                complete("tasks")
            }
            verifySession()
            (response["detail"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?.let { throw ApiException(null, it) }
            val message = ((response["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)
                ?.get("message") as? JsonObject
            val content = (message?.get("content") as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
            val start = content.indexOf('{')
            val end = content.lastIndexOf('}')
            val block = if (start >= 0 && end > start) content.substring(start, end + 1) else ""
            fun parseTitle(input: String) =
                runCatching { Json.parseToJsonElement(input) as? JsonObject }.getOrNull()
            val suggestion = parseTitle(block) ?: parseTitle(block.replace(Regex("['‘’`]"), "\""))
            (suggestion?.get("title") as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                ?.takeIf { it.length in 1..100 }
                ?: throw ApiException(null, "The model did not return a usable title.")
        }
    }

    private suspend fun append(base: Conversation?, message: ChatMessage, model: String) =
        withContext(Dispatchers.Default) {
            conversations.append(base, message, model, Clock.System.now().toEpochMilliseconds())
        }

    private suspend fun clearSavedSession(stored: String?) {
        val active = writer
        writer = null
        try {
            if (active != null) active.erase()
            else stored?.let { id -> withContext(Dispatchers.Default) { PhoneDraftStore(id).write(emptyList()) } }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            writer = active
            throw ApiException(null, "Unlock your phone to remove saved drafts and sign out.")
        }
        if (!SessionStore.clear()) throw ApiException(null, "Unlock your phone and try signing out again.")
    }

    suspend fun disconnect() = request {
        if (current.value.activeProfile?.endpoint?.allowInsecure != true && !ephemeral.value) {
            val stored = if (writer == null) SessionStore.load()?.draftsId else null
            clearSavedSession(stored)
        }
        val user = account
        val server = current.value.activeProfile?.endpoint
        drafts.clear()
        privateChat.value = false
        more.value = null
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
                open(authorizedEndpoint(saved.server), Account(saved.token, saved.name), remember = false, restored = saved)
            } catch (failure: ApiException) {
                if (failure.status != 401) throw failure
                clearSavedSession(saved.draftsId)
                drafts.clear()
                account = null
                current.value = ClientState(isBusy = true)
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

    suspend fun connect(address: String, email: String, password: String, approved: ServerEndpoint? = null) = request {
        val server = authorizedEndpoint(address, approved)
        val auth = http.post(server.baseUrl + "/api/v1/auths/signin") {
            contentType(ContentType.Application.Json)
            setBody(passwordRequest(email, password).toString())
        }.payload()
        val token = auth["token"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: throw ApiException(null, "This server did not return a session. Check password sign-in support.")
        val user = Account(token, auth["name"]?.jsonPrimitive?.contentOrNull ?: email.trim())
        open(server, user, remember = !server.allowInsecure && !ephemeral.value)
    }

    private suspend fun open(server: ServerEndpoint, user: Account, remember: Boolean, restored: PhoneSession? = null) {
        val list = http.get(server.baseUrl + "/api/models") { bearerAuth(user.token) }.payload()
        val models = parseChatModels(list.getValue("data").jsonArray)
        val grants = try {
            permissions(server, user)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (e is ApiException && e.status == 401) throw e
            ChatPermissions()
        }
        drafts.clear()
        if (remember || restored != null) {
            val scope = restored?.draftsId ?: NSUUID().UUIDString
            val session = PhoneSession(server.baseUrl, user.token, user.displayName, scope)
            if (remember && !SessionStore.save(session)) {
                throw ApiException(null, "Unable to save the session in Keychain. Unlock your iPhone and retry.")
            }
            if (restored != null && restored.draftsId == null && !SessionStore.upgrade(session)) {
                throw ApiException(null, "Unlock your iPhone to enable draft recovery.")
            }
            val store = PhoneDraftStore(scope)
            val rows = if (restored?.draftsId == null) emptyList() else try {
                withContext(Dispatchers.Default) { store.read() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                throw ApiException(null, "Couldn’t open saved drafts. Unlock your iPhone and retry.")
            }
            rows.forEach { drafts.retain(it.chat, EditorDraft(it.text, it.files.map(PhoneFileRef::attachment), it.model)) }
            writer = PhoneDraftWriter(store) {
                if (account === user) current.update { it.copy(notice = "Couldn’t save drafts on this iPhone. Keep the app open.") }
            }
        }
        val welcome = drafts.take(null) ?: EditorDraft()
        account = user
        current.update {
            it.copy(activeProfile = ServerProfile(server.baseUrl, Url(server.baseUrl).host, server),
                accountName = user.displayName, models = models, draft = welcome.text,
                draftAttachments = welcome.files, fileUploadAllowed = grants.uploadFiles, chatImportAllowed = grants.importChats,
                selectedModel = welcome.resolveModel(models, null) ?: models.firstOrNull(),
                destination = Destination.CHAT, restoringSession = false)
        }
        history(1)
    }

    suspend fun refreshModels() = request {
        val server = checkNotNull(current.value.activeProfile).endpoint
        val list = http.get(server.baseUrl + "/api/models") { bearerAuth(checkNotNull(account).token) }.payload()
        val models = parseChatModels(list.getValue("data").jsonArray)
        current.update { old ->
            old.copy(models = models, selectedModel = models.find { it.id == old.selectedModel?.id }
                ?: models.firstOrNull())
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
        if (snapshot.draft.isBlank() && snapshot.draftAttachments.isEmpty()) return@request
        val documents = snapshot.draftAttachments
        if (documents.isNotEmpty()) {
            if (privateChat.value || !snapshot.attachmentsSupported || !permissions(server, user).uploadFiles)
                throw ApiException(null, "Remove the attachments or choose a model that supports them.")
            val library = serverFiles()
            for (file in documents) {
                val remote = try {
                    library.detail(file.id)
                } catch (e: ApiException) {
                    if (e.status != 404) throw e
                    throw ApiException(null, "A file was deleted. Remove it before sending.")
                }
                if (remote.failed || remote.attachment.processing || remote.attachment.contentType != file.contentType)
                    throw ApiException(null, "A file changed or is still processing. Review your attachments.")
            }
        }

        val temporary = privateChat.value
        val previous = snapshot.conversation
        if (previous?.unconfirmedReply == true && !temporary)
            throw ApiException(null, "Reopen the saved conversation to check its latest reply first.")
        val prompt = ChatMessage(NSUUID().UUIDString, Role.USER, snapshot.draft.trim(), attachments = documents)
        val saved = if (temporary) {
            val base = previous ?: Conversation("temporary", "Temporary chat", emptyList())
            base.copy(messages = base.messages + prompt, modelId = model.id)
        } else try {
            append(previous, prompt, model.id)
        } catch (changed: ConversationChanged) {
            // Only a preflight conflict is safe to reconcile automatically. Never
            // replace a local assistant reply after an uncertain write.
            if (previous?.id != changed.latest.id || account !== user) throw changed
            current.update { it.reviewChangedChat(changed.latest) }
            return@request
        }
        if (!temporary) drafts.saved(saved)
        val messages = saved.messages
        val assistant = ChatMessage(NSUUID().UUIDString, Role.ASSISTANT, "", modelId = model.id)
        val answer = StringBuilder()
        val reasoning = StringBuilder()
        val citations = linkedSetOf<Citation>()
        fun turn(incomplete: Boolean): Conversation {
            val reply = assistant.copy(text = answer.toString(), reasoning = reasoning.toString(),
                citations = citations.toList())
            return saved.copy(messages = messages + reply,
                unconfirmedReply = incomplete)
        }

        replyJob = currentCoroutineContext().job
        current.update { it.copy(isStreaming = true, conversation = turn(true),
            draftAttachments = it.draftAttachments - documents.toSet(),
            draft = if (it.draft == snapshot.draft) "" else it.draft) }
        if (!temporary) checkpoint()
        try {
            // The refresh job and the reader share mutable string builders.
            withContext(Dispatchers.Default.limitedParallelism(1)) {
                val frames = StreamFrames(this, TimeSource.Monotonic) {
                    val snapshot = turn(true)
                    current.update { it.copy(conversation = snapshot) }
                }
                http.preparePost(server.baseUrl + "/api/chat/completions") {
                    bearerAuth(user.token)
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Accept, "text/event-stream, application/json")
                    setBody(buildJsonObject {
                        put("model", model.id)
                        put("stream", true)
                        putCompletionInputs(messages)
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
                        if (events.isNotEmpty()) frames.changed()
                    }
                }
                // A slow save must not hold back the end of the visible reply.
                frames.finish()
            }
            currentCoroutineContext().ensureActive()
            if (answer.isBlank()) throw ApiException(null, "The model returned no text. Try another model.")
            val final = turn(false)
            val confirmed = if (temporary) final else append(saved, final.messages.last(), model.id)
            current.update { it.copy(conversation = confirmed, isStreaming = false) }
        } catch (error: Exception) {
            val stopped = !currentCoroutineContext().isActive
            val partial = if (answer.isNotBlank() || reasoning.isNotBlank()) turn(true) else if (temporary) previous else saved
            val reason = when {
                stopped -> "Reply stopped."
                error is ApiException -> error.message ?: "Reply interrupted."
                else -> "Connection interrupted."
            }
            current.update {
                it.copy(isStreaming = false, conversation = partial,
                    draft = if (temporary && it.draft.isEmpty()) snapshot.draft else it.draft,
                    notice = if (temporary) reason else "$reason Your prompt was saved. Reopen to check the conversation.")
            }
            if (error is CancellationException) throw error
        } finally {
            replyJob = null
        }
    }
}

internal fun ClientState.reviewChangedChat(latest: Conversation): ClientState {
    if (conversation?.id != latest.id || conversation?.unconfirmedReply == true) return this
    // Keep the live editor and model selection, including text added during the read.
    return copy(conversation = latest,
        notice = "This chat changed. Review your draft before sending.")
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

internal enum class ChatOperation { Pin, Archive, Rename }
