package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.Account
import com.maticcm.openwebuiclient.core.ServerRuns
import com.maticcm.openwebuiclient.core.RunProtocol
import com.maticcm.openwebuiclient.core.backgroundTurnBody
import com.maticcm.openwebuiclient.core.backgroundReceipt
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.AttachmentInput
import com.maticcm.openwebuiclient.core.BrowserSessionChallenge
import com.maticcm.openwebuiclient.core.BrowserSessionExchange
import com.maticcm.openwebuiclient.core.BrowserSessionTokens
import com.maticcm.openwebuiclient.core.ChatAttachment
import com.maticcm.openwebuiclient.core.ChatFolder
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.Role
import com.maticcm.openwebuiclient.core.ChatModel
import com.maticcm.openwebuiclient.core.parseChatModels
import com.maticcm.openwebuiclient.core.passwordRequest
import com.maticcm.openwebuiclient.core.ChatExtensionCatalog
import com.maticcm.openwebuiclient.core.ChatExtensionRepository
import com.maticcm.openwebuiclient.core.ChatExtensionSelection
import com.maticcm.openwebuiclient.core.ChatExtensionsGateway
import com.maticcm.openwebuiclient.core.ChatPermissions
import com.maticcm.openwebuiclient.core.putChatExtensions
import com.maticcm.openwebuiclient.core.ChatSearchPage
import com.maticcm.openwebuiclient.core.Conversation
import com.maticcm.openwebuiclient.core.ConversationRepository
import com.maticcm.openwebuiclient.core.ConversationTransport
import com.maticcm.openwebuiclient.core.ConversationSummary
import com.maticcm.openwebuiclient.core.OpenWebUiGateway
import com.maticcm.openwebuiclient.core.ReplyEvent
import com.maticcm.openwebuiclient.core.replyEvents
import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.SignInCapabilities
import com.maticcm.openwebuiclient.core.isRasterAttachmentType
import com.maticcm.openwebuiclient.core.awaitAttachmentProcessing
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class OpenWebUiApi : OpenWebUiGateway, ChatExtensionsGateway, com.maticcm.openwebuiclient.core.ChatChanges,
    com.maticcm.openwebuiclient.core.ServerTurnQueue, com.maticcm.openwebuiclient.core.BackgroundTurns {
    private val chatConnection = java.util.concurrent.atomic.AtomicReference<ChatConnection?>()
    override fun changes(server: ServerEndpoint, token: String, openChat: Flow<String?>) =
        http.observeChat(server, token, openChat, chatConnection)

    override suspend fun prepareBackgroundTurn(
        server: ServerEndpoint, token: String, previous: Conversation?,
        model: String, user: ChatMessage, answerId: String,
    ): suspend () -> ServerRuns {
        val active = chatConnection.get()?.takeIf { it.server == server && it.token == token }
            ?: throw ApiException(null, "Reconnect to chat before sending in the background.")
        if (previous != null) {
            val owner = request(server, listOf("api", "v1", "auths", ""), token).objectValue().requiredString("id")
            val raw = readConversation(server, token, previous.id)
            val latest = raw.toConversation()
            if (raw.string("user_id") != owner || latest.id != previous.id || !latest.supportsBranchEdits ||
                latest.messages != previous.messages || latest.pendingTurns.isNotEmpty() ||
                activeRuns(server, token, previous.id).ids.isNotEmpty()) throw branchConflict()
        }
        val body = backgroundTurnBody(active.sid, previous, model, user, answerId, System.currentTimeMillis() / 1000)
        val submitted = java.util.concurrent.atomic.AtomicBoolean()
        return {
            if (chatConnection.get() !== active || !submitted.compareAndSet(false, true)) throw branchConflict()
            request(server, listOf("api", "chat", "completions"), token, body = body)
                .objectValue().backgroundReceipt(previous?.id)
        }
    }

    override suspend fun prepareQueuedTurn(
        server: ServerEndpoint, token: String, chatId: String, parentId: String,
        model: String, user: ChatMessage, answerId: String,
    ): suspend () -> Unit {
        val active = chatConnection.get()?.takeIf { it.server == server && it.token == token }
            ?: throw ApiException(null, "Reconnect to chat before queuing a follow-up.")
        val owner = request(server, listOf("api", "v1", "auths", ""), token).objectValue().requiredString("id")
        val raw = readConversation(server, token, chatId)
        val chat = raw.toConversation()
        val tail = chat.messages.lastOrNull()
        if (raw.string("user_id") != owner || !chat.supportsBranchEdits || tail?.id != parentId ||
            tail.role != Role.ASSISTANT || tail.serverDone != false) throw branchConflict()
        val body = buildJsonObject {
            put("session_id", active.sid)
            put("chat_id", chatId)
            put("parent_id", parentId)
            put("id", answerId)
            put("model", model)
            put("queue", true)
            put("stream", true)
            put("user_message", buildJsonObject {
                put("id", user.id)
                put("parentId", parentId)
                put("role", "user")
                put("content", user.text)
                put("timestamp", System.currentTimeMillis() / 1000)
                if (user.attachments.isNotEmpty()) put("files", JsonArray(user.attachments.map(ChatAttachment::toWireFile)))
            })
            put("messages", JsonArray((chat.messages + user).map(ChatMessage::toCompletionMessage)))
            val documents = user.attachments.filterNot(ChatAttachment::isImage)
            if (documents.isNotEmpty()) put("files", JsonArray(documents.map(ChatAttachment::toWireFile)))
        }
        val submitted = java.util.concurrent.atomic.AtomicBoolean()
        return {
            if (chatConnection.get() !== active || !submitted.compareAndSet(false, true)) throw branchConflict()
            val receipt = request(server, listOf("api", "chat", "completions"), token, body = body).objectValue()
            val started = (receipt["run_ids"] as? JsonArray)?.isNotEmpty() == true
            if (receipt.string("chat_id") != chatId || receipt.boolean("status") != true ||
                (receipt.boolean("queued") != true && !started)) throw invalidResponse()
        }
    }

    internal val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(50, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(5, 4, TimeUnit.SECONDS))
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

    private val readHttp by lazy {
        http.newBuilder().retryOnConnectionFailure(true).build()
    }

    private val streamingHttp by lazy {
        http.newBuilder()
            .readTimeout(90, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.MINUTES)
            .build()
    }

    override suspend fun probe(server: ServerEndpoint): String {
        val version = probeResource(server, "version").string("version")?.trim()
        if (version == null || version.length > 80 || !VERSION.matches(version)) {
            throw ApiException(null, "This server did not report a valid Open WebUI version. Check the address or update the server.")
        }
        val config = try {
            probeResource(server, "config")
        } catch (failure: ApiException) {
            // Some older deployments expose the version endpoint without public configuration.
            if (failure.status in setOf(404, 405, 501)) return version
            throw failure
        }
        validateSignInConfiguration(config)
        return version
    }

    private fun validateSignInConfiguration(config: JsonObject) {
        val features = config.nested("features")
        val problem = when {
            config.boolean("onboarding") == true && features?.boolean("enable_ldap") != true ->
                "Set up the first administrator in Open WebUI in a browser, then reconnect."
            features?.boolean("auth_trusted_header") == true ->
                "This Open WebUI server uses a sign-in gateway. Ask your administrator about password access."
            features?.boolean("auth") == false ->
                "This Open WebUI server runs without accounts. The app currently requires password sign-in."
            features?.boolean("enable_login_form") == false && features?.boolean("enable_ldap") != true ->
                "Password sign-in is disabled on this Open WebUI server. Ask your administrator about access."
            else -> null
        }
        if (problem != null) throw ApiException(403, problem)
    }

    override suspend fun signInCapabilities(server: ServerEndpoint): SignInCapabilities {
        val config = try {
            probeResource(server, "config")
        } catch (failure: ApiException) {
            // Version-only legacy servers keep the pre-existing password flow.
            if (failure.status in setOf(404, 405, 501)) return SignInCapabilities()
            throw failure
        }
        validateSignInConfiguration(config)
        val features = config.nested("features")
        return SignInCapabilities(
            passwordEnabled = features?.boolean("enable_login_form") ?: true,
            ldapEnabled = features?.boolean("enable_ldap") == true,
        )
    }

    private suspend fun probeResource(server: ServerEndpoint, resource: String): JsonObject = try {
        request(server, listOf("api", resource), onboarding = true).objectValue()
    } catch (failure: ApiException) {
        val message = when (failure.status) {
            401, 403 -> "A gateway is blocking Open WebUI. Ask your administrator about API access."
            404 -> "Open WebUI wasn’t found. Check the server address and any proxy path."
            502, 503, 504 -> "Open WebUI is unavailable. Check that the server and proxy are running."
            else -> throw failure
        }
        throw ApiException(failure.status, message)
    }

    override suspend fun signIn(server: ServerEndpoint, email: String, password: String): Account {
        val result = try {
            request(
                server,
                listOf("api", "v1", "auths", "signin"),
                onboarding = true,
                body = passwordRequest(email, password),
            ).objectValue()
        } catch (failure: ApiException) {
            val message = when (failure.status) {
                400, 401 -> "Check your email and password and try again."
                403 -> "Sign-in is restricted. Ask your server administrator about account access."
                404, 405 -> "Password sign-in is unavailable. Check the Open WebUI address and server version."
                422 -> "Check that your email address is complete."
                else -> throw failure
            }
            throw ApiException(failure.status, message)
        }
        return accountFromSignIn(result)
    }

    override suspend fun signInLdap(server: ServerEndpoint, username: String, password: String): Account {
        // LDAP simple binds with an empty password can be treated as anonymous by
        // directory servers. Current Open WebUI versions also reject them.
        if (password.isBlank()) throw ApiException(400, "Enter your LDAP password.")
        val result = try {
            request(
                server,
                listOf("api", "v1", "auths", "ldap"),
                onboarding = true,
                body = buildJsonObject {
                    put("user", username)
                    put("password", password)
                },
            ).objectValue()
        } catch (failure: ApiException) {
            val message = when (failure.status) {
                400, 401 -> "LDAP sign-in failed. Check your credentials or contact your server administrator."
                403 -> "Sign-in is restricted. Ask your server administrator about account access."
                404, 405 -> "LDAP sign-in is unavailable. Check the Open WebUI address and server version."
                422 -> "Check your LDAP username and password."
                else -> throw failure
            }
            throw ApiException(failure.status, message)
        }
        return accountFromSignIn(result)
    }

    override suspend fun signOut(server: ServerEndpoint, token: String) {
        val result = request(server, listOf("api", "v1", "auths", "signout"), token, body = JsonObject(emptyMap())).objectValue()
        if (result.boolean("status") != true) throw invalidResponse()
    }

    private fun accountFromSignIn(result: JsonObject): Account {
        val token = result.string("token")?.takeIf(String::isNotBlank)
        if (token == null) {
            if (result.containsKey("challenge_token")) {
                throw ApiException(403, "This account requires a second sign-in factor.")
            }
            if (result.string("next_step") == "pending") {
                throw ApiException(403, "Your account is awaiting approval from the server administrator.")
            }
            throw invalidResponse()
        }
        return Account(token = token, displayName = result.string("name").orEmpty())
    }

    override suspend fun requestBrowserSession(server: ServerEndpoint, challenge: BrowserSessionChallenge): String {
        val name = challenge.name.trim()
        if (name.length !in 1..100 || name.any { it.isISOControl() } ||
            !validLoopbackRedirect(challenge.redirectUri) ||
            !BROWSER_STATE.matches(challenge.state) || !BROWSER_CHALLENGE.matches(challenge.codeChallenge)) {
            throw invalidBrowserRequest()
        }
        val response = request(server, listOf("api", "v1", "auths", "sessions", "requests"), onboarding = true,
            body = buildJsonObject {
                put("name", name)
                put("redirect_uri", challenge.redirectUri)
                put("state", challenge.state)
                put("code_challenge", challenge.codeChallenge)
            }).objectValue()
        return response.requiredString("session_id").takeIf(BROWSER_UUID::matches) ?: throw invalidResponse()
    }

    override suspend fun exchangeBrowserSession(server: ServerEndpoint, exchange: BrowserSessionExchange): BrowserSessionTokens {
        if (!BROWSER_UUID.matches(exchange.sessionId) || !validBrowserSecret(exchange.code) ||
            !BROWSER_VERIFIER.matches(exchange.codeVerifier) || !validLoopbackRedirect(exchange.redirectUri)) {
            throw invalidBrowserRequest()
        }
        val response = request(server, listOf("api", "v1", "auths", "sessions", "exchange"), onboarding = true,
            body = buildJsonObject {
                put("session_id", exchange.sessionId)
                put("code", exchange.code)
                put("code_verifier", exchange.codeVerifier)
                put("redirect_uri", exchange.redirectUri)
            }).objectValue()
        return browserSessionTokens(response, exchange.sessionId)
    }

    override suspend fun refreshBrowserSession(
        server: ServerEndpoint, sessionId: String, refreshToken: String, requestId: String,
    ): BrowserSessionTokens {
        if (!BROWSER_UUID.matches(sessionId) || !validBrowserSecret(refreshToken) || !BROWSER_UUID.matches(requestId)) {
            throw invalidBrowserRequest()
        }
        val response = request(server, listOf("api", "v1", "auths", "sessions", "refresh"), onboarding = true,
            body = buildJsonObject {
                put("refresh_token", refreshToken)
                put("request_id", requestId)
            }).objectValue()
        return browserSessionTokens(response, sessionId)
    }

    private fun browserSessionTokens(response: JsonObject, expectedSessionId: String): BrowserSessionTokens {
        val sessionId = response.requiredString("session_id")
        val accessToken = response.requiredString("token")
        val refreshToken = response.requiredString("refresh_token")
        val expiresAt = (response["expires_at"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
        val refreshExpiresAt = (response["refresh_expires_at"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
        if (!BROWSER_UUID.matches(sessionId) || !sessionId.equals(expectedSessionId, ignoreCase = true) ||
            response.string("token_type") != "Bearer" || !validBrowserSecret(accessToken) ||
            !validBrowserSecret(refreshToken) || expiresAt == null || expiresAt <= 0 ||
            refreshExpiresAt == null || refreshExpiresAt < expiresAt) throw invalidResponse()
        return BrowserSessionTokens(sessionId, accessToken, expiresAt, refreshToken, refreshExpiresAt)
    }

    private fun validLoopbackRedirect(value: String): Boolean {
        if (value.length > 2048 || !BROWSER_REDIRECT.matches(value)) return false
        val url = value.toHttpUrlOrNull() ?: return false
        return url.scheme == "http" && url.host == "127.0.0.1" && url.port in 1..65535 &&
            url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null
    }

    private fun validBrowserSecret(value: String): Boolean = value.length in 1..8192 && value.all { it in '!'..'~' }
    private fun invalidBrowserRequest() = ApiException(null, "Invalid browser sign-in request.")

    override suspend fun getModels(server: ServerEndpoint, token: String): List<ChatModel> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            // The first authenticated read also initializes the connection pool and TLS stack.
            request(server, listOf("api", "models"), token)
                .objectValue().array("data").let(::parseChatModels)
        }

    override suspend fun getChatPermissions(server: ServerEndpoint, token: String): ChatPermissions {
        val session = request(server, listOf("api", "v1", "auths", ""), token).objectValue()
        val role = session.string("role")
        if (role == "admin") return ChatPermissions(
            uploadFiles = true, importChats = true, editChats = true, workspacePrompts = true,
            exportPrompts = true, importPrompts = true, deleteMessages = true, deleteResponses = true,
            temporaryChatAllowed = true, exportChats = true, shareChats = true,
        )
        if (role != "user") return ChatPermissions()
        val chat = session.nested("permissions")?.nested("chat")
        return ChatPermissions(
            workspacePrompts = session.canViewWorkspacePrompts(),
            exportPrompts = session.nested("permissions")?.nested("workspace")?.boolean("prompts_export") == true,
            importPrompts = session.nested("permissions")?.nested("workspace")?.boolean("prompts_import") == true,
            uploadFiles = chat?.boolean("file_upload") == true,
            // Older sessions omit chat.import. Upstream allows it by default and checks it on each write.
            editChats = chat?.containsKey("edit") != true || chat.boolean("edit") == true,
            deleteMessages = chat?.boolean("delete_message") == true,
            // Upstream defaults missing permission differently for user messages and responses.
            deleteResponses = chat?.containsKey("delete_message") != true || chat.boolean("delete_message") == true,
            importChats = chat?.containsKey("import") != true || chat.boolean("import") == true,
            shareChats = chat?.boolean("share") == true,
            exportChats = chat?.containsKey("export") != true || chat.boolean("export") == true,
            temporaryChatAllowed = chat?.boolean("temporary") == true,
            temporaryChatEnforced = chat?.boolean("temporary") == true && chat.boolean("temporary_enforced") == true,
        )
    }

    override suspend fun uploadAttachment(
        server: ServerEndpoint,
        token: String,
        file: AttachmentInput,
        onProcessing: suspend (ChatAttachment) -> Unit,
    ): ChatAttachment {
        val process = !isRasterAttachmentType(file.contentType)
        val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", file.name, file.bytes.toRequestBody(file.contentType.toMediaTypeOrNull()))
            .build()
        val uploaded = request(server, FILE_PATH + "", token,
            query = mapOf("process" to process.toString()), rawBody = multipart).objectValue()
        val id = uploaded.requiredString("id")
        val attachment = ChatAttachment(id, uploaded.string("filename") ?: file.name,
            uploaded.nested("meta")?.string("content_type") ?: file.contentType)
        if (!process) return attachment
        val status = uploaded.nested("data")?.string("status")
        if (status != "completed" && status != "failed") onProcessing(attachment.copy(processing = true))
        awaitUploadedFile(server, token, id, status)
        return attachment
    }

    override suspend fun awaitUploadedFile(server: ServerEndpoint, token: String, fileId: String, initial: String?) {
        suspend fun status() = request(server, FILE_PATH + listOf(fileId, "process", "status"), token)
            .objectValue().string("status")
        awaitAttachmentProcessing(initial ?: status()) { status() }
    }

    override suspend fun searchChats(
        server: ServerEndpoint, token: String, query: String, page: Int,
    ): ChatSearchPage {
        require(page > 0) { "Search pages start at one." }
        val text = query.trim()
        if (text.isEmpty()) return ChatSearchPage()
        val rows = request(server, CHAT_PATH + "search", token,
            query = mapOf("text" to text, "page" to page.toString())) as? JsonArray ?: throw invalidResponse()
        return ChatSearchPage.fromServer(rows.map { it.objectValue().toConversationSummary() }, page)
    }

    // Leave room for chat and voice requests while rapidly scrolling through results.
    private val snippetSlots = Semaphore(3)

    override suspend fun searchSnippet(
        server: ServerEndpoint, token: String, id: String, query: String,
    ): String? {
        val text = query.trim()
        if (text.isEmpty() || id.isBlank()) return null
        return snippetSlots.withPermit {
            val result = request(server, CHAT_PATH + listOf(id, "search", "snippet"), token,
                query = mapOf("text" to text))
            when {
                result == JsonNull -> null
                result is JsonPrimitive && result.isString -> result.content.takeIf { it.isNotBlank() }
                else -> throw invalidResponse()
            }
        }
    }

    override suspend fun suggestTitle(server: ServerEndpoint, token: String, model: String, messages: List<ChatMessage>): String {
        if (model.isBlank() || messages.isEmpty()) throw ApiException(null, "A model and conversation are required.")
        val body = buildJsonObject {
            put("model", model)
            put("messages", JsonArray(messages.map { message -> buildJsonObject {
                put("role", message.role.wireName)
                put("content", message.text)
            } }))
        }
        val response = request(server, listOf("api", "v1", "system_model", "title", "completions"), token, body = body).objectValue()
        response.string("detail")?.let { throw ApiException(null, it) }
        val choices = response["choices"] as? JsonArray ?: throw ApiException(null, "The server did not return a title.")
        val message = choices.firstOrNull()?.let { it as? JsonObject }?.get("message") as? JsonObject
        val text = message?.string("content") ?: throw ApiException(null, "The server did not return a title.")
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        fun parsed(input: String): JsonObject? = try {
            Json.parseToJsonElement(input) as? JsonObject
        } catch (_: SerializationException) { null }
        val block = if (start >= 0 && end > start) text.substring(start, end + 1) else ""
        val obj = parsed(block) ?: parsed(block.replace(Regex("['‘’`]"), "\""))
        return obj?.string("title")?.trim()?.takeIf { it.isNotBlank() && it.length <= 100 }
            ?: throw ApiException(null, "The model did not return a usable title.")
    }

    override suspend fun activeRuns(server: ServerEndpoint, token: String, chatId: String): ServerRuns {
        require(chatId.isNotBlank())
        val (response, field) = try {
            request(server, CHAT_PATH + listOf(chatId, "runs"), token, htmlAsMissing = true).objectValue() to "run_ids"
        } catch (failure: ApiException) {
            if (failure.status !in listOf(404, 405, 501)) throw failure
            request(server, listOf("api", "tasks", "chat", chatId), token).objectValue() to "task_ids"
        }
        val ids = response[field] as? JsonArray ?: throw invalidResponse()
        if (ids.size > 1000 || ids.any { it !is JsonPrimitive || !it.isString || it.content.isBlank() }) throw invalidResponse()
        return ServerRuns(chatId, ids.map { (it as JsonPrimitive).content }.toSet(),
            if (field == "run_ids") RunProtocol.RUNS else RunProtocol.TASKS)
    }

    override suspend fun cancelServerRuns(server: ServerEndpoint, token: String, expected: ServerRuns) {
        require(expected.ids.isNotEmpty())
        if (activeRuns(server, token, expected.chatId) != expected) {
            throw ApiException(409, "The active replies changed. Refresh before stopping them.")
        }
        val path = when (expected.protocol) {
            RunProtocol.RUNS -> CHAT_PATH + listOf(expected.chatId, "runs", "cancel")
            RunProtocol.TASKS -> listOf("api", "tasks", "chat", expected.chatId, "stop")
        }
        // Never replay the POST or try another endpoint after an uncertain acknowledgment.
        val oneShot = object : RequestBody() {
            override fun contentType() = JSON
            override fun contentLength() = 2L
            override fun isOneShot() = true
            override fun writeTo(sink: okio.BufferedSink) { sink.writeUtf8("{}") }
        }
        val result = request(server, path, token, rawBody = oneShot).objectValue()
        if (result["status"] != JsonPrimitive(true)) throw ApiException(null, "Stop was not confirmed. Refresh this chat.")
    }

    override suspend fun recoveryCandidates(server: ServerEndpoint, token: String): List<String> {
        // Keep the 20-second reconciliation budget for exact message reads. Pinned chats
        // participate in the same chronological order instead of crowding out new chats.
        val recent = request(server, CHAT_PATH + "", token, query = mapOf(
            "page" to "1", "limit" to "40", "include_folders" to "true", "include_pinned" to "true",
            "sort_by" to "updated_at", "sort_dir" to "desc",
        )) as? JsonArray ?: throw invalidResponse()
        return recent.conversationSummaries().map { it.id }.distinct().take(40)
    }

    override suspend fun getHistory(server: ServerEndpoint, token: String): List<ConversationSummary> {
        val history = getChatPages(server, token, CHAT_PATH + "", mapOf("include_folders" to "true"))
        val pinned = (request(server, CHAT_PATH + "pinned", token) as? JsonArray ?: throw invalidResponse())
            .conversationSummaries().map { it.copy(pinned = true) }
        return (pinned + history).distinctBy { it.id }
    }

    override suspend fun getFolders(server: ServerEndpoint, token: String): List<ChatFolder>? = try {
        val folders = request(server, FOLDERS_PATH, token) as? JsonArray ?: throw invalidResponse()
        folders.map { it.objectValue().toChatFolder() }.distinctBy { it.id }
    } catch (failure: ApiException) {
        if (failure.status == 403 || failure.status == 404) null else throw failure
    }

    override suspend fun getFolderHistory(
        server: ServerEndpoint, token: String, folders: List<ChatFolder>,
    ): List<ConversationSummary> = coroutineScope {
        // The global title endpoint omits folder_id. Query title-only pages without fetching chat bodies.
        val entries = mutableListOf<ConversationSummary>()
        for (batch in folders.chunked(4)) {
            batch.map { folder ->
                async(Dispatchers.Default) {
                    getChatPages(server, token, CHAT_PATH + listOf("folder", folder.id, "list"),
                        pageSize = 10).map { it.copy(folderId = folder.id) }
                }
            }.awaitAll().forEach { entries.addAll(it) }
        }
        entries
    }

    override suspend fun createFolder(
        server: ServerEndpoint, token: String, name: String, parentId: String?,
    ): ChatFolder {
        require(name.isNotBlank()) { "Enter a folder name." }
        val created = request(server, FOLDERS_PATH, token, body = buildJsonObject {
            put("name", name.trim())
            put("parent_id", parentId)
        }).objectValue().toChatFolder()
        if (created.parentId != parentId) throw invalidResponse()
        return created
    }

    override suspend fun moveToFolder(
        server: ServerEndpoint, token: String, id: String, folderId: String?,
    ): ConversationSummary = withChatAccess(server, token) {
        val moved = request(server, CHAT_PATH + listOf(id, "folder"), token, body = buildJsonObject {
            put("folder_id", folderId)
        }).objectValue().toConversationSummary()
        if (moved.id != id || moved.folderId != folderId) throw invalidResponse()
        moved
    }

    override suspend fun getArchivedHistory(server: ServerEndpoint, token: String): List<ConversationSummary> =
        getChatPages(server, token, CHAT_PATH + "archived").map { it.copy(archived = true) }

    override suspend fun markChatRead(server: ServerEndpoint, token: String, id: String): Long =
        http.markConversationRead(server, token, id)

    override suspend fun markChatUnread(server: ServerEndpoint, token: String, id: String) {
        require(id.isNotBlank()) { "A conversation is required." }
        withChatAccess(server, token) {
            val result = request(server, CHAT_PATH + listOf(id, "unread"), token,
                body = buildJsonObject {}).objectValue()
            if (result.requiredString("chat_id") != id || result["last_read_at"] != JsonPrimitive(0)) {
                throw invalidResponse()
            }
        }
    }

    override suspend fun markAllChatsRead(server: ServerEndpoint, token: String): Int {
        val result = request(server, CHAT_PATH + "read", token, body = buildJsonObject {}).objectValue()
        return (result["updated_count"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
            ?.takeIf { it >= 0 } ?: throw invalidResponse()
    }

    private suspend fun getChatPages(
        server: ServerEndpoint,
        token: String,
        path: List<String>,
        query: Map<String, String> = emptyMap(),
        pageSize: Int = PAGE_SIZE,
    ): List<ConversationSummary> {
        val chats = linkedMapOf<String, ConversationSummary>()
        var page = 1
        while (true) {
            val response = request(
                server,
                path,
                token,
                query = query + ("page" to page.toString()),
            ) as? JsonArray ?: throw invalidResponse()
            val previousCount = chats.size
            response.conversationSummaries().forEach { chats.putIfAbsent(it.id, it) }
            if (response.size < pageSize || chats.size == previousCount) break
            page++
        }
        return chats.values.toList()
    }

    private fun JsonArray.conversationSummaries() = mapNotNull { item ->
        (item as? JsonObject)?.takeIf { !it.string("id").isNullOrBlank() }?.toConversationSummary()
    }

    internal suspend fun sharingRequest(server: ServerEndpoint, token: String, path: List<String>,
        body: JsonObject?, delete: Boolean) = withChatAccess(server, token) {
        request(server, path, token, body = body, delete = delete)
    }

    private fun conversations(server: ServerEndpoint, token: String) = ConversationRepository(
        ConversationTransport { path, body, delete ->
            request(server, CHAT_PATH + path, token, body = body, delete = delete)
        }, ::normalizeCitationUrl,
    )

    override suspend fun setConversationPinned(
        server: ServerEndpoint, token: String, id: String, pinned: Boolean,
    ) = withChatAccess(server, token) { conversations(server, token).pin(id, pinned) }

    override suspend fun setConversationArchived(
        server: ServerEndpoint, token: String, id: String, archived: Boolean,
    ) = withChatAccess(server, token) { conversations(server, token).archive(id, archived) }

    private suspend fun <T> withChatAccess(
        server: ServerEndpoint, token: String, change: suspend () -> T,
    ): T {
        try {
            return change()
        } catch (failure: ApiException) {
            if (failure.status != 401) throw failure
            // Upstream also returns 401 when the authenticated user does not own this chat.
            request(server, listOf("api", "v1", "auths", ""), token).objectValue()
            throw ApiException(403, "This conversation is unavailable or your account cannot change it.")
        }
    }

    override suspend fun loadConversation(server: ServerEndpoint, token: String, id: String): Conversation =
        withChatAccess(server, token) { conversations(server, token).load(id) }

    override suspend fun saveEditedTurn(
        server: ServerEndpoint, token: String, source: Conversation, messageId: String, replacement: ChatMessage,
    ): Conversation = withChatAccess(server, token) {
        val existing = readConversation(server, token, source.id)
        val current = existing.toConversation()
        val index = current.messages.indexOfFirst { it.id == messageId }
        if (!current.supportsBranchEdits || index < 0 || current.messages != source.messages ||
            current.messages[index].role != replacement.role || replacement.text.isBlank()) throw branchConflict()
        val revised = current.copy(messages = current.messages.take(index) + replacement, modelId = replacement.modelId)
        // Keep the existing chat settings, model list and title. Only append a single new history node.
        val history = revised.toChatPayload(existing).nested("chat")?.nested("history") ?: throw branchConflict()
        if (history.nested("messages")?.keys != setOf(replacement.id)) throw branchConflict()
        val payload = buildJsonObject { put("chat", buildJsonObject { put("history", history) }) }
        val saved = request(server, CHAT_PATH + source.id, token, body = payload).objectValue().toConversation()
        if (saved.id != source.id || saved.messages.lastOrNull()?.id != replacement.id) throw branchConflict()
        saved
    }

    override suspend fun selectBranch(
        server: ServerEndpoint, token: String, id: String, fromMessageId: String, toMessageId: String,
    ): Conversation = withChatAccess(server, token) {
        if (id.isBlank() || fromMessageId.isBlank() || toMessageId.isBlank()) throw branchConflict()
        val source = readConversation(server, token, id)
        val leaf = source.selectedLeaf(fromMessageId, toMessageId)
        val payload = buildJsonObject {
            put("chat", buildJsonObject { put("history", buildJsonObject { put("currentId", leaf) }) })
        }
        val response = request(server, CHAT_PATH + id, token, body = payload).objectValue()
        if (response.requiredString("id") != id) throw invalidResponse()
        if (response.string("current_message_id") != leaf) throw branchConflict()
        response.toConversation().also { chat ->
            if (chat.messages.lastOrNull()?.id != leaf || chat.messages.none { it.id == toMessageId }) throw branchConflict()
        }
    }

    override suspend fun duplicateConversation(server: ServerEndpoint, token: String, id: String): Conversation =
        copyConversation(server, token, id, messageId = null)

    override suspend fun forkConversation(
        server: ServerEndpoint, token: String, id: String, messageId: String,
    ): Conversation = copyConversation(server, token, id, messageId)

    private suspend fun copyConversation(
        server: ServerEndpoint, token: String, id: String, messageId: String?,
    ): Conversation = withChatAccess(server, token) {
        if (id.isBlank() || messageId?.isBlank() == true) throw ApiException(null, "Select a saved conversation or message.")
        // Only the server can safely preserve the complete tree and enforce access to its resources.
        val operation = if (messageId == null) "clone" else "fork"
        val payload = buildJsonObject { if (messageId != null) put("message_id", messageId) }
        val result = try {
            request(server, CHAT_PATH + listOf(id, operation), token, body = payload).objectValue()
        } catch (failure: ApiException) {
            when {
                failure.status == 409 -> throw ApiException(409, "Wait for the current response to finish.")
                failure.status == 404 -> throw ApiException(404, "The original is unavailable or this server cannot copy it.")
                failure.status == 405 -> throw ApiException(405, "This server does not support this copy action.")
                failure.offline -> throw ApiException(null, "Connection lost. Refresh your chats before trying again.", offline = true)
                else -> throw failure
            }
        }
        val newId = result.requiredString("id")
        if (newId == id) throw invalidResponse()
        val chat = result.nested("chat")
        val response = if (chat?.nested("history") == null && chat?.get("messages") !is JsonArray) {
            readConversation(server, token, newId)
        } else result
        response.toConversation().also { copy ->
            if (messageId != null && copy.messages.lastOrNull()?.id != messageId) throw invalidResponse()
        }
    }

    override suspend fun renameConversation(
        server: ServerEndpoint, token: String, id: String, title: String,
    ): Conversation = withChatAccess(server, token) {
        conversations(server, token).rename(id, title)
    }

    override suspend fun saveConversation(
        server: ServerEndpoint, token: String, conversation: Conversation,
    ): Conversation = withChatAccess(server, token) {
        val repository = conversations(server, token)
        val prompt = conversation.messages.lastOrNull()
        val model = conversation.modelId
        if (conversation.id.isNotEmpty() && prompt?.role == Role.USER && model != null) {
            // Validate the branch the user saw against the fresh graph before posting.
            // Regeneration and paired voice turns intentionally use different write shapes.
            repository.append(conversation.copy(messages = conversation.messages.dropLast(1)),
                prompt, model, System.currentTimeMillis())
        } else repository.save(conversation, System.currentTimeMillis())
    }

    override suspend fun deleteMessage(server: ServerEndpoint, token: String, chatId: String, messageId: String): Conversation {
        require(chatId.isNotBlank() && messageId.isNotBlank())
        val response = request(server, CHAT_PATH + listOf(chatId, "messages", messageId), token, delete = true).objectValue()
        if (response.requiredString("id") != chatId) throw invalidResponse()
        val history = response.nested("chat")?.nested("history")?.nested("messages") ?: throw invalidResponse()
        if (history.containsKey(messageId)) throw invalidResponse()
        val conversation = response.toConversation()
        return conversation
    }

    override suspend fun deleteConversation(server: ServerEndpoint, token: String, id: String) =
        withChatAccess(server, token) {
            conversations(server, token).delete(id)
        }

    private fun extensionRepository(server: ServerEndpoint, token: String) = ChatExtensionRepository { path, query ->
        request(server, path, token, query, htmlAsMissing = true)
    }

    override suspend fun chatExtensions(server: ServerEndpoint, token: String, modelId: String): ChatExtensionCatalog =
        extensionRepository(server, token).load(modelId)

    override fun streamReply(
        server: ServerEndpoint,
        token: String,
        modelId: String,
        messages: List<ChatMessage>,
    ): Flow<ReplyEvent> = streamReply(server, token, modelId, messages, ChatExtensionSelection())

    override fun streamReply(
        server: ServerEndpoint,
        token: String,
        modelId: String,
        messages: List<ChatMessage>,
        extensions: ChatExtensionSelection,
    ): Flow<ReplyEvent> = callbackFlow {
        val catalog = if (extensions.needsCatalog) {
            extensionRepository(server, token).load(modelId, extensions)
        } else ChatExtensionCatalog()
        val body = buildJsonObject {
            put("model", modelId)
            put("stream", true)
            put("messages", JsonArray(messages.map(ChatMessage::toCompletionMessage)))
            val documents = messages.flatMap(ChatMessage::attachments)
                .filterNot(ChatAttachment::isImage).distinctBy(ChatAttachment::id)
            putChatExtensions(extensions, catalog, documents.map(ChatAttachment::toWireFile))
        }
        val request = buildRequest(server, listOf("api", "chat", "completions"), token, body)
            .newBuilder().header("Accept", "text/event-stream, application/json").build()
        val call = streamingHttp.newCall(request)
        launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    response.requireSuccess()
                    val contentType = response.body?.contentType()
                    if (contentType?.type == "text" && contentType.subtype == "event-stream") {
                        response.readChatEvents { send(it) }
                    } else {
                        val payload = response.readJson().objectValue()
                        val events = payload.replyEvents("message", ::normalizeCitationUrl)
                        if (events.none { it is ReplyEvent.Text }) throw invalidResponse()
                        events.forEach { send(it) }
                    }
                }
                close()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                close(failure.toApiException())
            }
        }
        awaitClose { call.cancel() }
    }

    private suspend fun readConversation(server: ServerEndpoint, token: String, id: String): JsonObject =
        request(server, CHAT_PATH + id, token).objectValue().also {
            if (it.requiredString("id") != id) throw invalidResponse()
        }

    internal suspend fun downloadFile(
        server: ServerEndpoint, path: List<String>, token: String, write: (ByteArray, Int) -> Unit,
    ): Unit = suspendCancellableCoroutine { continuation ->
        val request = buildRequest(server, path, token, query = mapOf("attachment" to "true"))
            .newBuilder().header("Accept", "*/*").build()
        val call = readHttp.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e.toApiException())
            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        it.requireSuccess()
                        check(it.code == 200)
                        val stream = checkNotNull(it.body).byteStream()
                        val buffer = ByteArray(64 * 1024)
                        while (continuation.isActive) {
                            val count = stream.read(buffer)
                            if (count < 0) break
                            if (count > 0) write(buffer, count)
                        }
                    }
                    continuation.resume(Unit)
                } catch (error: Exception) {
                    continuation.resumeWithException(error)
                }
            }
        })
    }

    internal suspend fun request(
        server: ServerEndpoint,
        path: List<String>,
        token: String? = null,
        query: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        delete: Boolean = false,
        rawBody: RequestBody? = null,
        onboarding: Boolean = false,
        htmlAsMissing: Boolean = false,
    ): JsonElement = suspendCancellableCoroutine { continuation ->
        val request = buildRequest(server, path, token, body, query, delete, rawBody)
        val client = if (request.method == "GET") readHttp else http
        val call = client.newCall(request)
        if (onboarding && request.method == "GET") call.timeout().timeout(15, TimeUnit.SECONDS)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e.toApiException())
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val payload = response.use {
                        it.requireSuccess()
                        when {
                            // Open WebUI 0.13 serves its HTML app shell for unknown GET routes.
                            htmlAsMissing && request.method == "GET" && it.body?.contentType()?.subtype == "html" ->
                                throw ApiException(404, "This server uses an older API.")
                            onboarding -> it.readOnboardingResponse()
                            delete && it.code == 204 -> JsonObject(emptyMap())
                            else -> it.readJson()
                        }
                    }
                    continuation.resume(payload)
                } catch (failure: Exception) {
                    continuation.resumeWithException(failure.toApiException())
                }
            }
        })
    }

    internal fun buildRequest(
        server: ServerEndpoint,
        path: List<String>,
        token: String?,
        body: JsonElement? = null,
        query: Map<String, String> = emptyMap(),
        delete: Boolean = false,
        rawBody: RequestBody? = null,
    ): Request {
        val request = Request.Builder()
            .url(endpointUrl(server, path, query))
            .header("Accept", "application/json")
        if (token != null) {
            if (token.isEmpty() || token.any { it !in '!'..'~' }) {
                throw ApiException(401, "Please sign in again.")
            }
            request.header("Authorization", "Bearer $token")
        }
        return when {
            rawBody != null -> request.post(rawBody).build()
            body != null -> request.post(body.toString().toRequestBody(JSON)).build()
            delete -> request.delete().build()
            else -> request.get().build()
        }
    }

    private companion object {
        val BROWSER_UUID = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
        val BROWSER_STATE = Regex("""[A-Za-z0-9_-]{32,256}""")
        val BROWSER_CHALLENGE = Regex("""[A-Za-z0-9_-]{43}""")
        val BROWSER_VERIFIER = Regex("""[A-Za-z0-9._~-]{43,128}""")
        val BROWSER_REDIRECT = Regex("""http://127\.0\.0\.1:[0-9]{1,5}(?:/[^?#\s]*)?""")
        val JSON = "application/json".toMediaType()
        val VERSION = Regex("""[vV]?[0-9]+(?:\.[0-9]+)+(?:[A-Za-z+-][A-Za-z0-9.+_-]*)?""")
        val CHAT_PATH = listOf("api", "v1", "chats")
        val FILE_PATH = listOf("api", "v1", "files")
        const val PAGE_SIZE = 60
        val FOLDERS_PATH = listOf("api", "v1", "folders", "")
    }
}

internal fun endpointUrl(
    server: ServerEndpoint,
    path: List<String>,
    query: Map<String, String> = emptyMap(),
): HttpUrl {
    val raw = server.baseUrl
    if (raw.any { it <= ' ' || it.isISOControl() || it == '\\' }) {
        throw ApiException(null, "Enter a valid server address.")
    }
    val base = raw.toHttpUrlOrNull() ?: throw ApiException(null, "Enter a valid server address.")
    if (base.username.isNotEmpty() || base.password.isNotEmpty() ||
        raw.substringAfter("://").substringBefore('/').contains('@') ||
        base.query != null || base.fragment != null
    ) {
        throw ApiException(null, "Enter a server address without credentials, a query, or a fragment.")
    }
    if (!base.isHttps && !server.allowInsecure) {
        throw ApiException(null, "Use HTTPS or explicitly allow HTTP for this server.")
    }
    if (path.any { it == "." || it == ".." }) throw ApiException(null, "Invalid resource identifier.")
    return base.newBuilder().apply {
        if (base.pathSize > 1 && base.pathSegments.last().isEmpty()) removePathSegment(base.pathSize - 1)
        path.forEach { addPathSegment(it) }
        query.forEach { (key, value) -> addQueryParameter(key, value) }
    }.build()
}

private fun Response.readOnboardingResponse(): JsonObject {
    val prefix = peekBody(128).string().trimStart()
    if (prefix.startsWith("<") || body?.contentType()?.subtype == "html") {
        throw ApiException(code, "This address returned a web page. Check the Open WebUI address and any sign-in gateway.")
    }
    val result = try {
        readJson() as? JsonObject
    } catch (_: SerializationException) {
        null
    }
    return result ?: throw ApiException(code, "Expected an Open WebUI response. Check the server address and proxy path.")
}

private fun Response.requireSuccess() {
    if (isSuccessful) return
    val explanation = when (code) {
        in 300..399 -> "The server redirected this request. Check the full server address or sign-in setup."
        401 -> "The server did not accept the credentials or the session expired."
        403 -> "Your account cannot perform this action on this server."
        404 -> "This server did not provide the requested Open WebUI feature."
        413 -> "This request exceeds the server’s size limit."
        429 -> "The server is receiving too many requests. Try again shortly."
        in 500..599 -> "The server could not complete this request."
        else -> "The server rejected this request (HTTP $code)."
    }
    // Error bodies can include private prompts, credentials, or provider configuration.
    throw ApiException(code, explanation)
}

private fun Exception.toApiException() = when (this) {
    is ApiException -> this
    is SSLException -> ApiException(null, "Check that the server uses HTTPS and its certificate matches the address.")
    is UnknownHostException -> ApiException(null, "Server name not found. Check the spelling and your Wi-Fi or VPN.", offline = true)
    is ConnectException -> ApiException(null, "Couldn’t connect. Check the port, server and local network.", offline = true)
    is SocketTimeoutException -> ApiException(null, "The server took too long to respond.", offline = true)
    is SerializationException -> invalidResponse()
    is IOException -> ApiException(null, "Could not reach the server. Check your connection and server address.", offline = true)
    else -> invalidResponse()
}
