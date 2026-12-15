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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.Channel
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
        savedProfiles.value = emptyList()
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
    private var activeStoredProfile: String? = null
    private var activeUserId: String? = null
    private val reconnect = MutableStateFlow<String?>(null)
    val reconnectAddress = reconnect.asStateFlow()
    private val savedProfiles = MutableStateFlow<List<PhoneStoredProfile>>(emptyList())
    val profiles = savedProfiles.asStateFlow()

    private val reauthDrafts = mutableMapOf<Pair<String, String>, List<PhoneDraft>>()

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
        current.update { it.chooseAvailableModel(model) }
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

    private fun accountTransport(): (suspend (List<String>, JsonObject?, Boolean) -> JsonElement)? {
        val owner = account ?: return null
        val server = current.value.activeProfile?.endpoint ?: return null
        if (server.allowInsecure || owner.token.startsWith("sk-")) return null
        return { path, body, delete ->
            if (owner !== account) throw CancellationException()
            val response = http.request(server.baseUrl + "/" + path.joinToString("/")) {
                method = when {
                    delete -> HttpMethod.Delete
                    body != null -> HttpMethod.Post
                    else -> HttpMethod.Get
                }
                bearerAuth(owner.token)
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body.toString())
                }
            }.jsonBody()
            if (owner !== account) throw CancellationException()
            response
        }
    }

    internal class LoginFactor(val server: ServerEndpoint, val challenge: MfaChallenge)
    private val pendingFactor = MutableStateFlow<LoginFactor?>(null)
    val loginFactor = pendingFactor.asStateFlow()
    private var holdingIdentity = false
    fun holdIdentityRefresh(hold: Boolean) { holdingIdentity = hold }
    fun accountMfa() = accountTransport()?.let(::MfaRepository)
    suspend fun mfaChanged() = passwordChanged()

    private fun challenge(server: ServerEndpoint, factor: MfaChallenge) {
        if (server.allowInsecure) throw ApiException(null, "Two-step verification requires HTTPS. Reconnect securely.")
        pendingFactor.value = LoginFactor(server, factor)
    }

    fun cancelFactor(factor: LoginFactor) { pendingFactor.compareAndSet(factor, null) }

    fun loginRepository(factor: LoginFactor) = MfaRepository { path, body, delete ->
        if (pendingFactor.value !== factor || account != null || delete) throw CancellationException()
        val response = http.request(factor.server.baseUrl + "/" + path.joinToString("/")) {
            if (body != null) {
                method = HttpMethod.Post
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }.jsonBody()
        if (pendingFactor.value !== factor || account != null) throw CancellationException()
        response
    }

    suspend fun completeFactor(factor: LoginFactor, verified: Account) = request {
        if (account == null && pendingFactor.compareAndSet(factor, null))
            open(factor.server, verified, remember = !ephemeral.value)
    }

    fun accountApiKeys() = accountTransport()?.let(::AccountApiKeys)
    fun accountPassword() = accountTransport()?.let(::AccountPassword)
    fun accountSessions() = accountTransport()?.let { AccountSessions(browserGrant?.serverSessionId, it) }

    suspend fun passwordChanged() {
        val owner = account ?: return
        val server = current.value.activeProfile?.endpoint ?: return
        expireActiveSession(owner, server)
    }

    private var browserGrant: BrowserSessionRecord? = null
    private var browserAccess: MutableStateFlow<String>? = null
    private val browser by lazy { PhoneBrowserAuth(http) }

    suspend fun connectBrowser(endpoint: ServerEndpoint, host: platform.UIKit.UIViewController) = request {
        val server = authorizedEndpoint(endpoint.baseUrl)
        val record = browser.authorize(server, host)
        val access = MutableStateFlow(record.accessToken)
        open(server, Account(access, record.displayName), !ephemeral.value, grant = record, access = access)
    }

    private suspend fun rotate(server: ServerEndpoint, id: String, snapshot: BrowserSessionSnapshot,
                               force: Boolean = false): BrowserSessionRecord {
        val record = snapshot.record
        val now = Clock.System.now().epochSeconds
        if (record.refreshExpiresAt <= now) throw ApiException(401, "Session expired. Sign in again.")
        if (record.preparedRefresh == null && (record.accessExpiresAt == record.refreshExpiresAt ||
                (!force && record.accessExpiresAt > now + 60))) return record
        val prepared = if (record.preparedRefresh != null) snapshot else
            SessionStore.prepareBrowser(id, snapshot, NSUUID().UUIDString.lowercase())
                ?: throw ApiException(null, "Unlock your iPhone to renew this session.")
        val result = browser.refresh(server, prepared.record)
        return SessionStore.commitBrowser(id, prepared, result.tokens, result.verifiedUserId)?.record
            ?: throw ApiException(null, "Couldn’t save the renewed session. Unlock your iPhone and retry.")
    }

    private suspend fun renew(owner: Account, server: ServerEndpoint, force: Boolean = false): Boolean {
        val id = activeStoredProfile ?: return false
        val access = browserAccess ?: return false
        val grant = browserGrant ?: return false
        if (account !== owner) return false
        if (!force && grant.accessExpiresAt > Clock.System.now().epochSeconds + 60) return false
        val snapshot = SessionStore.browserSnapshot(id)
            ?: throw ApiException(null, "Unlock your iPhone to renew this session.")
        if (snapshot.record.ownerId != grant.ownerId) throw CancellationException()
        val updated = rotate(server, id, snapshot, force)
        if (owner !== account || id != activeStoredProfile) throw CancellationException()
        browserGrant = updated
        access.value = updated.accessToken
        return updated.accessToken != grant.accessToken
    }

    fun serverInformation(): ServerInformationRepository? {
        val owner = account ?: return null
        val server = current.value.activeProfile?.endpoint ?: return null
        return ServerInformationRepository { path ->
            if (owner !== account) throw CancellationException()
            val response = http.get(server.baseUrl + "/" + path.joinToString("/")) {
                bearerAuth(owner.token)
            }.payload()
            if (owner !== account) throw CancellationException()
            response
        }
    }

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

    private suspend fun identity(server: ServerEndpoint, user: Account): JsonObject =
        http.get(server.baseUrl + "/api/v1/auths/") { bearerAuth(user.token) }.payload()

    private suspend fun permissions(server: ServerEndpoint, user: Account) =
        identity(server, user).chatPermissions()

    private suspend fun sessionRejected(server: ServerEndpoint, user: Account): Boolean =
        withTimeoutOrNull(5_000) {
            try {
                identity(server, user)
                false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                (failure as? ApiException)?.status == 401
            }
        } ?: false

    suspend fun monitorAccess() = coroutineScope {
        val owner = account ?: return@coroutineScope
        val endpoint = current.value.activeProfile?.endpoint ?: return@coroutineScope
        if (owner.token.startsWith("sk-")) return@coroutineScope
        val changes = Channel<Unit>(Channel.CONFLATED)
        launch {
            owner.access.collectLatest { token ->
                phoneAccessEvents(endpoint, token).collect { changes.trySend(Unit) }
            }
        }
        for (signal in changes) {
            delay(350)
            changes.tryReceive()
            current.first { !it.isBusy }
            if (owner !== account) break
            if (holdingIdentity) continue
            try {
                checkIdentity(endpoint, owner)
                if (owner !== account) break
                val response = http.get(endpoint.baseUrl + "/api/models") { bearerAuth(owner.token) }.payload()
                val models = parseChatModels(response.getValue("data").jsonArray)
                if (owner !== account) break
                current.update { it.reconcileModelAccess(models) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (owner === account && (failure as? ApiException)?.status == 401) refreshIdentity()
            }
        }
    }

    suspend fun refreshIdentity() {
        if (holdingIdentity) return
        val user = account ?: return
        val server = current.value.activeProfile?.endpoint ?: return
        if (current.value.isBusy) return
        if (browserGrant != null) {
            request {
                checkIdentity(server, user)
            }
        } else checkIdentity(server, user)
    }

    private suspend fun checkIdentity(server: ServerEndpoint, user: Account) {
        val result = try {
            withTimeoutOrNull(5_000) { identity(server, user) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if ((failure as? ApiException)?.status == 401 && browserGrant != null) throw failure
            if ((failure as? ApiException)?.status == 401 && account === user && !current.value.isBusy) {
                expireActiveSession(user, server)
            }
            null
        } ?: return
        if (account !== user) return
        val id = (result["id"] as? JsonPrimitive)?.contentOrNull
        val role = (result["role"] as? JsonPrimitive)?.contentOrNull
        if (id != activeUserId || role == "pending") {
            if (!current.value.isBusy || browserGrant != null) expireActiveSession(user, server)
            return
        }
        val grants = result.chatPermissions()
        current.update { it.copy(fileUploadAllowed = grants.uploadFiles, chatImportAllowed = grants.importChats) }
    }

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

    private fun loadProfiles(): List<PhoneStoredProfile> =
        if (ephemeral.value) emptyList() else try {
            SessionStore.profiles()
        } catch (_: KeychainEntitlementUnavailable) {
            ephemeral.value = true
            emptyList()
        } catch (_: Exception) {
            throw ApiException(null, "Unlock your iPhone to open the saved accounts.")
        }

    private fun publishProfiles() {
        // A failed refresh must not undo an already saved profile selection.
        runCatching { loadProfiles() }.onSuccess { savedProfiles.value = it }
    }

    private fun clearEditor() {
        writer?.close()
        writer = null
        drafts.clear()
        privateChat.value = false
        more.value = null
        pendingFactor.value = null
        browserGrant = null
        browserAccess = null
        account = null
        activeStoredProfile = null
        activeUserId = null
        current.value = ClientState(isBusy = current.value.isBusy, reading = current.value.reading)
    }

    private suspend fun expireActiveSession(user: Account, server: ServerEndpoint) {
        if (account !== user) return
        val rows = drafts.snapshot(current.value, privateChat.value)
        val ownerId = activeUserId
        val ownerProfile = activeStoredProfile
        val oldWriter = writer
        val wasBusy = current.value.isBusy
        writer = null
        clearEditor()
        reconnect.value = server.baseUrl
        val draftKey = ownerId?.let { server.baseUrl to it }
        if (draftKey != null && rows.isNotEmpty()) reauthDrafts[draftKey] = rows
        current.update { it.copy(isBusy = true, notice = "Your session expired. Sign in again.") }
        try {
            val removed = ownerProfile == null || SessionStore.expire(ownerProfile, user.token)
            if (oldWriter != null) {
                oldWriter.flush(rows)
                if (draftKey != null) reauthDrafts.remove(draftKey)
            }
            if (!removed) current.update {
                it.copy(notice = "Your session expired. Unlock your iPhone to clear the saved login.")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            current.update { it.copy(notice = "Your session expired. Keep the app open to recover your draft after signing in.") }
        } finally {
            oldWriter?.close()
            publishProfiles()
            current.update { it.copy(isBusy = wasBusy) }
        }
    }

    private suspend fun eraseDrafts(scope: String?) {
        if (scope != null) withContext(Dispatchers.Default) { PhoneDraftStore(scope).write(emptyList()) }
    }

    suspend fun disconnect() = request(refresh = false) {
        val user = account
        val server = current.value.activeProfile?.endpoint
        val grant = browserGrant
        val stored = loadProfiles().find { it.id == activeStoredProfile || (user == null && it.isActive) }
        if (stored != null && !SessionStore.forget(stored.id))
            throw ApiException(null, "Unlock your iPhone and try signing out again.")
        val oldWriter = writer
        writer = null
        val draftOwner = activeUserId
        clearEditor()
        reconnect.value = null
        if (server != null && draftOwner != null) reauthDrafts.remove(server.baseUrl to draftOwner)
        stored?.userId?.let { reauthDrafts.remove(stored.server to it) }
        publishProfiles()
        val draftsCleared = try {
            if (oldWriter != null) oldWriter.erase() else eraseDrafts(stored?.draftsId)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        } finally {
            oldWriter?.close()
        }
        val serverConfirmed = if (user == null || server == null) true else withTimeoutOrNull(5_000) {
            try {
                if (grant != null) {
                    browser.revoke(server, grant)
                    return@withTimeoutOrNull true
                }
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
        } == true
        val note = when {
            !draftsCleared -> "Signed out. The protected drafts couldn’t be erased."
            !serverConfirmed -> "Signed out on this iPhone. The server couldn’t confirm sign-out."
            else -> null
        }
        current.update { it.copy(notice = note) }
    }

    suspend fun switchProfile(id: String): Boolean {
        var switched = false
        request(refresh = false) {
            val selected = loadProfiles().find { it.id == id } ?: return@request
            if (selected.id == activeStoredProfile) return@request
            val credentials = SessionStore.credentials(id)
            if (credentials == null) {
                showSignInFor(selected.server)
            } else {
                val server = authorizedEndpoint(selected.server)
                val access = MutableStateFlow(credentials.token)
                val user = Account(access, credentials.name)
                try {
                    val grant = credentials.grant?.let { rotate(server, selected.id, it) }
                    if (grant != null) access.value = grant.accessToken
                    open(server, user, remember = true, expected = selected, grant = grant, access = access)
                } catch (failure: ApiException) {
                    if (failure.status != 401 || !sessionRejected(server, user)) throw failure
                    if (user === account) {
                        expireActiveSession(user, server)
                    } else {
                        if (!SessionStore.expire(selected.id, user.token))
                            throw ApiException(null, "Unlock your iPhone to clear this expired login.")
                        publishProfiles()
                        showSignInFor(selected.server)
                        current.update { it.copy(notice = "This account’s session expired. Sign in again.") }
                    }
                }
            }
            switched = true
        }
        return switched
    }

    suspend fun addAccount() = request(refresh = false) { showSignInFor(null) }

    private suspend fun showSignInFor(server: String?) {
        writer?.flush(drafts.snapshot(current.value, privateChat.value))
        clearEditor()
        reconnect.value = server
    }

    suspend fun removeProfile(id: String) = request {
        if (id == activeStoredProfile) return@request
        val selected = loadProfiles().find { it.id == id } ?: return@request
        if (!SessionStore.forget(id)) throw ApiException(null, "Unlock your iPhone to remove this account.")
        publishProfiles()
        selected.userId?.let { reauthDrafts.remove(selected.server to it) }
        eraseDrafts(selected.draftsId)
    }

    suspend fun restore() = request {
        current.update { it.copy(restoringSession = true) }
        val profiles = loadProfiles()
        savedProfiles.value = profiles
        val active = profiles.firstOrNull(PhoneStoredProfile::isActive)
        val saved = active?.let { SessionStore.credentials(it.id) }
        if (active != null && saved != null) {
            val server = authorizedEndpoint(saved.server)
            val access = MutableStateFlow(saved.token)
            val user = Account(access, saved.name)
            try {
                val grant = saved.grant?.let { rotate(server, active.id, it) }
                if (grant != null) access.value = grant.accessToken
                open(server, user, remember = true, expected = active, grant = grant, access = access)
            } catch (failure: ApiException) {
                if (failure.status != 401 || !sessionRejected(server, user)) throw failure
                if (user === account) {
                    expireActiveSession(user, server)
                } else {
                    if (!SessionStore.expire(active.id, user.token))
                        throw ApiException(null, "Unlock your iPhone to clear this expired login.")
                    publishProfiles()
                    reconnect.value = active.server
                    current.update { it.copy(notice = "Your session expired. Sign in again.") }
                }
            }
        }
        current.update { it.copy(restoringSession = false) }
    }

    private suspend fun request(refresh: Boolean = true, action: suspend () -> Unit) {
        if (current.value.isBusy) return
        val owner = account
        val server = current.value.activeProfile?.endpoint
        current.update { it.copy(isBusy = true, notice = null) }
        try {
            if (owner != null && server != null && browserGrant != null && refresh) renew(owner, server)
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (e is ApiException && e.status == 401 && owner != null && server != null &&
                owner === account && sessionRejected(server, owner)) {
                try {
                    if (renew(owner, server, force = true)) {
                        current.update { it.copy(notice = "Session renewed. Check the last action before retrying.") }
                    } else expireActiveSession(owner, server)
                } catch (failure: ApiException) {
                    if (failure.status == 401) expireActiveSession(owner, server)
                    else current.update { it.copy(notice = failure.message) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    current.update { it.copy(notice = "Couldn’t renew this session. Check your connection and retry.") }
                }
            } else {
                current.update { it.copy(notice = (e as? ApiException)?.message
                    ?: "Couldn’t load the response. Check your connection and server address.") }
            }
        } finally {
            current.update { it.copy(isBusy = false) }
        }
    }

    suspend fun discover(address: String, approved: ServerEndpoint? = null): PhoneServerDiscovery =
        http.discoverPhoneServer(authorizedEndpoint(address, approved))

    suspend fun connect(
        address: String,
        username: String,
        password: String,
        approved: ServerEndpoint? = null,
        method: PhoneSignInMethod = PhoneSignInMethod.Password,
    ) = request {
        val server = authorizedEndpoint(address, approved)
        val route = if (method == PhoneSignInMethod.Ldap) "ldap" else "signin"
        val body = if (method == PhoneSignInMethod.Ldap) buildJsonObject {
            put("user", username.trim())
            put("password", password)
        } else passwordRequest(username, password)
        val auth = http.post(server.baseUrl + "/api/v1/auths/" + route) {
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }.payload()
        parseMfaChallenge(auth)?.let {
            challenge(server, it)
            return@request
        }
        if (auth["next_step"]?.jsonPrimitive?.contentOrNull == "pending")
            throw ApiException(403, "An administrator needs to approve this account.")
        val token = auth["token"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: throw ApiException(null, "This server did not return a session. Check which sign-in methods it supports.")
        val user = Account(token, auth["name"]?.jsonPrimitive?.contentOrNull ?: username.trim())
        open(server, user, remember = !server.allowInsecure && !ephemeral.value)
    }

    suspend fun register(
        endpoint: ServerEndpoint, registration: RegistrationRequest, onPending: () -> Unit,
    ) = request {
        val server = authorizedEndpoint(endpoint.baseUrl, endpoint.takeIf { it.allowInsecure })
        val result = http.post(server.baseUrl + "/api/v1/auths/signup") {
            contentType(ContentType.Application.Json)
            setBody(registration.body().toString())
        }.payload()
        parseMfaChallenge(result)?.let {
            challenge(server, it)
            return@request
        }
        when (val completed = parseRegistrationResult(result)) {
            RegistrationResult.PendingApproval -> onPending()
            RegistrationResult.VerificationRequired -> current.update {
                it.copy(notice = "Your account needs verification. Continue in your server’s browser sign-in.")
            }
            is RegistrationResult.SignedIn -> open(server, completed.account,
                remember = !server.allowInsecure && !ephemeral.value)
        }
    }

    suspend fun connectToken(address: String, credential: String) = request {
        val server = authorizedEndpoint(address)
        val token = normalizeAccessCredential(credential)
        open(server, Account(token, "Open WebUI"), remember = !ephemeral.value)
    }

    private suspend fun open(
        server: ServerEndpoint, user: Account, remember: Boolean, expected: PhoneStoredProfile? = null,
        grant: BrowserSessionRecord? = null, access: MutableStateFlow<String>? = null,
    ) {
        val identity = identity(server, user)
        val userId = identity["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: throw ApiException(null, "The server did not confirm the account identity.")
        if ((expected?.userId != null && expected.userId != userId) || (grant != null && grant.userId != userId))
            throw ApiException(403, "The saved login belongs to a different account. Sign in again.")
        if (identity["role"]?.jsonPrimitive?.contentOrNull == "pending")
            throw ApiException(403, "An administrator needs to approve this account.")
        val list = http.get(server.baseUrl + "/api/models") { bearerAuth(user.token) }.payload()
        val models = parseChatModels(list.getValue("data").jsonArray)
        val grants = identity.chatPermissions()
        val name = (identity["name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: user.displayName
        writer?.flush(drafts.snapshot(current.value, privateChat.value))
        val prior = if (remember) {
            loadProfiles().find { it.server == server.baseUrl && it.userId == userId }
                ?: expected?.takeIf { it.userId == null }
        } else null
        val rows = prior?.draftsId?.let { scope ->
            try {
                withContext(Dispatchers.Default) { PhoneDraftStore(scope).read() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                throw ApiException(null, "Couldn’t open saved drafts. Unlock your iPhone and retry.")
            }
        }.orEmpty()
        val stored = if (remember) {
            when {
                grant == null -> SessionStore.remember(PhoneSession(server.baseUrl, user.token, name), userId)
                expected != null -> expected.takeIf { SessionStore.activate(it.id, user.token) }
                else -> SessionStore.rememberBrowser(server.baseUrl, grant)
            }
                ?: throw ApiException(null, "Unable to save the session in Keychain. Unlock your iPhone and retry.")
        } else null
        val retained = reauthDrafts.remove(server.baseUrl to userId).orEmpty()
        clearEditor()
        (rows + retained).forEach {
            drafts.retain(it.chat, EditorDraft(it.text, it.files.map(PhoneFileRef::attachment), it.model))
        }
        val welcome = drafts.take(null) ?: EditorDraft()
        account = user
        browserGrant = grant
        browserAccess = access
        activeStoredProfile = stored?.id
        activeUserId = userId
        reconnect.value = null
        stored?.draftsId?.let { scope ->
            writer = PhoneDraftWriter(PhoneDraftStore(scope)) {
                if (account === user) current.update { it.copy(notice = "Couldn’t save drafts on this iPhone. Keep the app open.") }
            }
        }
        current.update {
            it.copy(activeProfile = ServerProfile(stored?.id ?: server.baseUrl, Url(server.baseUrl).host, server),
                accountName = name, models = models, draft = welcome.text,
                draftAttachments = welcome.files, fileUploadAllowed = grants.uploadFiles, chatImportAllowed = grants.importChats,
                selectedModel = welcome.resolveModel(models, null) ?: models.firstOrNull(),
                destination = Destination.CHAT, restoringSession = false)
        }
        publishProfiles()
        if (retained.isNotEmpty()) checkpoint()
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
            if (error is ApiException && error.status == 401 && sessionRejected(server, user))
                expireActiveSession(user, server)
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
    if (status.value in setOf(400, 403, 404, 500, 502, 503, 504)) {
        // Only classify a bounded, known server error. Never show arbitrary provider payloads.
        val input = bodyAsChannel()
        val bytes = ByteArray(MAX_COMPLETION_ERROR_BYTES + 1)
        var size = 0
        while (size < bytes.size) {
            val read = input.readAvailable(bytes, size, bytes.size - size)
            if (read <= 0) break
            size += read
        }
        completionFailure(status.value, bytes.decodeToString(0, size))?.let { throw it }
    }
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
