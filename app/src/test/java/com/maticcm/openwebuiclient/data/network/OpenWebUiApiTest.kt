package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.removePendingTurn
import com.maticcm.openwebuiclient.core.AttachmentInput
import com.maticcm.openwebuiclient.core.BrowserSessionChallenge
import com.maticcm.openwebuiclient.core.BrowserSessionExchange
import com.maticcm.openwebuiclient.core.ChatAttachment
import com.maticcm.openwebuiclient.core.ChatExtensionSelection
import com.maticcm.openwebuiclient.core.ChatFolder
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.ChatPermissions
import com.maticcm.openwebuiclient.core.Citation
import com.maticcm.openwebuiclient.core.ReplyEvent
import com.maticcm.openwebuiclient.core.Role
import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.SignInCapabilities
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenWebUiApiTest {
    private val backend = MockWebServer()
    private val api = OpenWebUiApi()
    private val message = ChatMessage("m-1", Role.USER, "How are you?")

    @Before
    fun start() = backend.start()

    @After
    fun stop() = backend.shutdown()

    @Test
    fun voiceConfigurationHonorsPermissionsAndOverrides() = runBlocking {
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{"stt":true,"tts":false,"call":false}}}"""))
        backend.enqueue(json("""{"audio":{"tts":{"engine":"openai","voice":"alloy"},"realtime":{"enabled":true,"model":"voice"}}}"""))
        backend.enqueue(json("""{"ui":{"speechAutoSend":true,"audio":{"stt":{"language":"sl"}}}}"""))
        val config = ServerVoice(api, lab(), "session").configuration()
        assertTrue(config.dictate)
        assertFalse(config.read)
        assertFalse(config.call)
        assertNull(config.realtimeModel)
        assertTrue(config.defaults.autoSend)
        assertEquals("sl", config.defaults.language)
        assertEquals(3, backend.requestCount)
    }

    @Test
    fun sendsAuthorizedAudioToTheSelectedServerAndPreservesBinarySpeech() = runBlocking {
        val audio = ServerVoice(api, lab(), "session")
        backend.enqueue(json("""{"text":"  hello  "}"""))
        assertEquals("hello", audio.transcribe(byteArrayOf(1, 2), "en"))
        val request = backend.takeRequest()
        assertEquals("/webui/api/v1/audio/transcriptions", request.path)
        assertEquals("Bearer session", request.getHeader("Authorization"))
        val multipart = request.body.readUtf8()
        assertTrue(multipart.contains("voice.wav") && multipart.contains("language"))
        val bytes = byteArrayOf(0, -127, 125)
        backend.enqueue(MockResponse().setBody(Buffer().write(bytes)))
        assertTrue(bytes.contentEquals(audio.synthesize("Read this.", "server-voice")))
        val speech = backend.takeRequest()
        assertEquals("/webui/api/v1/audio/speech", speech.path)
        assertEquals("Bearer session", speech.getHeader("Authorization"))
        val jsonBody = Json.parseToJsonElement(speech.body.readUtf8()).objectValue()
        assertEquals("Read this.", jsonBody.string("input"))
        assertEquals("server-voice", jsonBody.string("voice"))
    }

    @Test
    fun signInKeepsPrefixAndSendsNoPriorAuthorization() = runBlocking {
        backend.enqueue(json("""{"token":"test-session","name":"Tester"}"""))
        val account = api.signIn(lab(), "fixture@example.test", "synthetic-password")

        assertEquals("test-session", account.token)
        assertEquals("Tester", account.displayName)
        val request = backend.takeRequest()
        assertEquals("/webui/api/v1/auths/signin", request.path)
        assertNull(request.getHeader("Authorization"))
        val entity = Json.parseToJsonElement(request.body.readUtf8()).objectValue()
        assertEquals("fixture@example.test", entity.string("email"))
        assertEquals("synthetic-password", entity.string("password"))
    }

    @Test
    fun browserSessionRequestKeepsPrefixAndExactChallenge() = runBlocking {
        val sessionId = "12345678-1234-1234-1234-123456789abc"
        val state = "s".repeat(32)
        val challenge = "c".repeat(43)
        val request = BrowserSessionChallenge(" Phone ", "http://127.0.0.1:49152/callback", state, challenge)
        backend.enqueue(json("""{"session_id":"$sessionId"}"""))
        assertEquals(sessionId, api.requestBrowserSession(lab(), request))
        val sent = backend.takeRequest()
        assertEquals("POST", sent.method)
        assertEquals("/webui/api/v1/auths/sessions/requests", sent.path)
        assertNull(sent.getHeader("Authorization"))
        val payload = Json.parseToJsonElement(sent.body.readUtf8()).objectValue()
        assertEquals(setOf("name", "redirect_uri", "state", "code_challenge"), payload.keys)
        assertEquals("Phone", payload.string("name"))
        assertEquals("http://127.0.0.1:49152/callback", payload.string("redirect_uri"))
        assertEquals(state, payload.string("state"))
        assertEquals(challenge, payload.string("code_challenge"))
        assertFalse(request.toString().contains(state))
    }

    @Test
    fun browserSessionRejectsInvalidInputBeforeNetwork() {
        fun challenge(redirect: String = "http://127.0.0.1:49152/callback", state: String = "s".repeat(32),
            code: String = "c".repeat(43), name: String = "Phone") = BrowserSessionChallenge(name, redirect, state, code)
        val invalid = listOf(
            challenge(redirect = "http://localhost:49152/callback"),
            challenge(redirect = "http://127.0.0.1/callback"),
            challenge(redirect = "http://127.0.0.1:0/callback"),
            challenge(redirect = "http://127.0.0.1:49152/callback?code=x"),
            challenge(redirect = "http://evil@127.0.0.1:49152/callback"),
            challenge(redirect = "https://127.0.0.1:49152/callback"),
            challenge(state = "short"), challenge(code = "c".repeat(42)), challenge(name = "x".repeat(101)),
        )
        invalid.forEach { value ->
            val error = assertThrows(ApiException::class.java) { runBlocking { api.requestBrowserSession(lab(), value) } }
            assertFalse(error.message.orEmpty().contains(value.state))
        }
        assertThrows(ApiException::class.java) { runBlocking {
            api.exchangeBrowserSession(lab(), BrowserSessionExchange("bad", "code", "v".repeat(43), "http://127.0.0.1:49152/callback"))
        } }
        assertThrows(ApiException::class.java) { runBlocking {
            api.refreshBrowserSession(lab(), "12345678-1234-1234-1234-123456789abc", "refresh", "not-uuid")
        } }
        assertNull(backend.takeRequest(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun browserSessionExchangeAndRefreshPreserveIdentifiersAndSecrets() = runBlocking {
        val sessionId = "12345678-1234-1234-1234-123456789abc"
        val requestId = "abcdef01-2345-6789-abcd-ef0123456789"
        val redirect = "http://127.0.0.1:49152/callback"
        val verifier = "v".repeat(43)
        val exchange = BrowserSessionExchange(sessionId, "private-code", verifier, redirect)
        val response = """{"session_id":"$sessionId","token":"private-access","token_type":"Bearer","expires_at":1700000000,"refresh_token":"private-refresh","refresh_expires_at":1700001000}"""
        backend.enqueue(json(response))
        val tokens = api.exchangeBrowserSession(lab(), exchange)
        assertEquals(sessionId, tokens.sessionId)
        assertEquals("private-access", tokens.accessToken)
        assertEquals(1700000000L, tokens.expiresAt)
        assertEquals("private-refresh", tokens.refreshToken)
        assertEquals(1700001000L, tokens.refreshExpiresAt)
        assertFalse(tokens.toString().contains("private"))
        assertFalse(exchange.toString().contains("private"))
        val sent = backend.takeRequest()
        assertEquals("/webui/api/v1/auths/sessions/exchange", sent.path)
        assertNull(sent.getHeader("Authorization"))
        val payload = Json.parseToJsonElement(sent.body.readUtf8()).objectValue()
        assertEquals(sessionId, payload.string("session_id"))
        assertEquals("private-code", payload.string("code"))
        assertEquals(verifier, payload.string("code_verifier"))
        assertEquals(redirect, payload.string("redirect_uri"))
        backend.enqueue(json(response))
        api.refreshBrowserSession(lab(), sessionId, "private-refresh", requestId)
        val refresh = backend.takeRequest()
        assertEquals("/webui/api/v1/auths/sessions/refresh", refresh.path)
        assertNull(refresh.getHeader("Authorization"))
        val refreshBody = Json.parseToJsonElement(refresh.body.readUtf8()).objectValue()
        assertEquals(setOf("refresh_token", "request_id"), refreshBody.keys)
        assertEquals("private-refresh", refreshBody.string("refresh_token"))
        assertEquals(requestId, refreshBody.string("request_id"))
    }

    @Test
    fun browserSessionRejectsMalformedResponsesAndRedactsServerErrors() {
        val sessionId = "12345678-1234-1234-1234-123456789abc"
        val requestId = "abcdef01-2345-6789-abcd-ef0123456789"
        val response = """{"session_id":"$sessionId","token":"access","token_type":"Bearer","expires_at":20,"refresh_token":"refresh","refresh_expires_at":30}"""
        val invalid = listOf(
            response.replace(sessionId, "deadbeef-1234-1234-1234-123456789abc"),
            response.replace("\"Bearer\"", "\"Other\""),
            response.replace("\"expires_at\":20", "\"expires_at\":\"20\""),
            response.replace("\"refresh_expires_at\":30", "\"refresh_expires_at\":19"),
            response.replace("\"refresh\"", "\"\""),
        )
        invalid.forEach { body ->
            backend.enqueue(json(body))
            assertThrows(ApiException::class.java) { runBlocking { api.refreshBrowserSession(lab(), sessionId, "refresh", requestId) } }
        }
        backend.enqueue(json("""{"detail":"private-refresh"}""").setResponseCode(401))
        val failure = assertThrows(ApiException::class.java) { runBlocking {
            api.refreshBrowserSession(lab(), sessionId, "private-refresh", requestId)
        } }
        assertEquals(401, failure.status)
        assertFalse(failure.message.orEmpty().contains("private-refresh"))
    }

    @Test
    fun ldapSignInPreservesUsernameAndPasswordAndUsesServerPrefix() = runBlocking {
        backend.enqueue(json("""{"token":"ldap-session","name":"Directory user"}"""))
        val account = api.signInLdap(lab(), " User.Ž ", "  synthetic-password  ")
        assertEquals("ldap-session", account.token)
        assertEquals("Directory user", account.displayName)
        val request = backend.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/webui/api/v1/auths/ldap", request.path)
        assertNull(request.getHeader("Authorization"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).objectValue()
        assertEquals(setOf("user", "password"), body.keys)
        assertEquals(" User.Ž ", body.string("user"))
        assertEquals("  synthetic-password  ", body.string("password"))
    }

    @Test
    fun signOutUsesBearerAndRequiresServerConfirmation() = runBlocking {
        backend.enqueue(json("""{"status":true}"""))
        api.signOut(lab(), "session")
        val request = backend.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/webui/api/v1/auths/signout", request.path)
        assertEquals("Bearer session", request.getHeader("Authorization"))
        backend.enqueue(json("""{"status":false}"""))
        assertThrows(ApiException::class.java) { runBlocking { api.signOut(lab(), "session") } }
        backend.enqueue(json("""{"status":"true"}"""))
        assertThrows(ApiException::class.java) { runBlocking { api.signOut(lab(), "session") } }
        Unit
    }

    @Test
    fun ldapSignInRejectsBlankPasswordAndPreservesMfaAndPendingResponses() {
        val blank = assertThrows(ApiException::class.java) { runBlocking { api.signInLdap(lab(), "user", "  ") } }
        assertEquals(400, blank.status)
        assertNull(backend.takeRequest(200, TimeUnit.MILLISECONDS))
        backend.enqueue(json("""{"challenge_token":"opaque"}"""))
        val mfa = assertThrows(ApiException::class.java) { runBlocking { api.signInLdap(lab(), "user", "password") } }
        assertTrue(mfa.message.orEmpty().contains("second sign-in factor"))
        backend.enqueue(json("""{"next_step":"pending"}"""))
        val pending = assertThrows(ApiException::class.java) { runBlocking { api.signInLdap(lab(), "user", "password") } }
        assertTrue(pending.message.orEmpty().contains("awaiting approval"))
        backend.enqueue(json("""{"name":"No token"}"""))
        assertThrows(ApiException::class.java) { runBlocking { api.signInLdap(lab(), "user", "password") } }
    }

    @Test
    fun ldapFailureDoesNotRetryAsPasswordOrExposeServerDetails() {
        backend.enqueue(json("""{"detail":"secret directory detail"}""").setResponseCode(400))
        val failure = assertThrows(ApiException::class.java) { runBlocking { api.signInLdap(lab(), "user", "password") } }
        assertEquals(400, failure.status)
        assertFalse(failure.message.orEmpty().contains("secret"))
        assertEquals("/webui/api/v1/auths/ldap", backend.takeRequest().path)
        assertNull(backend.takeRequest(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun browserSessionSupportControlsGatewayAndFederatedLogin() = runBlocking {
        for (restriction in listOf(""""auth_trusted_header":true""", """"enable_login_form":false""")) {
            backend.enqueue(json("""{"features":{$restriction,"auth_sessions":true}}"""))
            assertEquals(SignInCapabilities(false, false, browserEnabled = true), api.signInCapabilities(lab()))
        }
        backend.enqueue(json("""{"features":{"auth_sessions":false},"oauth":{"providers":{"oidc":"SSO"}}}"""))
        assertEquals(SignInCapabilities(), api.signInCapabilities(lab()))
    }

    @Test
    fun publicSignInCapabilitiesRespectLdapOnlyAndLegacyDefaults() = runBlocking {
        backend.enqueue(json("""{"features":{"enable_ldap":true,"enable_login_form":false}}"""))
        assertEquals(SignInCapabilities(passwordEnabled = false, ldapEnabled = true), api.signInCapabilities(lab()))
        assertEquals("/webui/api/config", backend.takeRequest().path)
        backend.enqueue(json("""{"features":{}}"""))
        assertEquals(SignInCapabilities(), api.signInCapabilities(lab()))
        backend.enqueue(MockResponse().setResponseCode(404))
        assertEquals(SignInCapabilities(), api.signInCapabilities(lab()))
        backend.enqueue(MockResponse().setResponseCode(403))
        assertThrows(ApiException::class.java) { runBlocking { api.signInCapabilities(lab()) } }
        backend.enqueue(json("""{"features":{"enable_ldap":true,"auth_trusted_header":true}}"""))
        assertThrows(ApiException::class.java) { runBlocking { api.signInCapabilities(lab()) } }
        Unit
    }

    @Test
    fun serverProbeAllowsLdapOnlyButStillRejectsTrustedHeader() = runBlocking {
        backend.enqueue(json("""{"version":"0.14.0"}"""))
        backend.enqueue(json("""{"features":{"enable_ldap":true,"enable_login_form":false}}"""))
        assertEquals("0.14.0", api.probe(lab()))
        backend.enqueue(json("""{"version":"0.14.0"}"""))
        backend.enqueue(json("""{"features":{"enable_ldap":true,"auth_trusted_header":true}}"""))
        val failure = assertThrows(ApiException::class.java) { runBlocking { api.probe(lab()) } }
        assertEquals(403, failure.status)
    }

    @Test
    fun serverProbeAllowsFirstLdapUserToInitializeTheServer() = runBlocking {
        backend.enqueue(json("""{"version":"0.14.0"}"""))
        backend.enqueue(json("""{"onboarding":true,"features":{"enable_ldap":true,"enable_login_form":false}}"""))
        assertEquals("0.14.0", api.probe(lab()))
    }

    @Test
    fun readsChatPermissionsWithLegacyDefaultsOnlyForVerifiedUsers() = runBlocking {
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{"file_upload":true}}}"""))
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{"file_upload":false}}}"""))
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{"import":false}}}"""))
        backend.enqueue(json("""{"role":"admin","permissions":{"chat":{"import":false}}}"""))
        backend.enqueue(json("""{"role":"pending"}"""))
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{"import":"true"}}}"""))
        assertEquals(ChatPermissions(true, true, true, deleteResponses = true, exportChats = true), api.getChatPermissions(lab(), "test-session"))
        assertEquals(ChatPermissions(false, true, true, deleteResponses = true, exportChats = true), api.getChatPermissions(lab(), "test-session"))
        assertFalse(api.getChatPermissions(lab(), "test-session").importChats)
        assertEquals(ChatPermissions(true, true, true, workspacePrompts = true, exportPrompts = true, importPrompts = true, deleteMessages = true, deleteResponses = true, temporaryChatAllowed = true, exportChats = true, shareChats = true), api.getChatPermissions(lab(), "test-session"))
        assertEquals(ChatPermissions(), api.getChatPermissions(lab(), "test-session"))
        assertFalse(api.getChatPermissions(lab(), "test-session").importChats)
        assertEquals("/webui/api/v1/auths/", backend.takeRequest().path)
        assertEquals("Bearer test-session", backend.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun recordingUsesFileUploadAndNeverCallsChatOrDictation() = runBlocking {
        val source = com.maticcm.openwebuiclient.core.RecordedAudioSource(listOf(ByteArray(640)))
        backend.enqueue(json("""{"id":"audio-1","filename":"Recording.wav","data":{"status":"completed"}}"""))
        val saved = api.uploadAttachment(lab(), "session", source.read()) {}
        source.dispose()
        val request = backend.takeRequest()
        assertEquals("/webui/api/v1/files/?process=true", request.path)
        val multipart = request.body.readUtf8()
        assertTrue(multipart.contains("audio/wav"))
        assertTrue(multipart.contains("RIFF"))
        assertEquals(ChatAttachment("audio-1", "Recording.wav", "audio/wav"), saved)
        assertEquals(1, backend.requestCount)
    }

    @Test
    fun waitsForServerDocumentProcessingAfterMultipartUpload() = runBlocking {
        backend.enqueue(json("""{"id":"f-1","filename":"notes.txt","data":{"status":"pending"}}"""))
        backend.enqueue(json("""{"status":"completed"}"""))
        var processingStarted = false
        val result = api.uploadAttachment(lab(), "test-session",
            AttachmentInput("notes.txt", "text/plain", "fixture notes".encodeToByteArray())) {
            processingStarted = true
        }

        assertEquals(ChatAttachment("f-1", "notes.txt", "text/plain"), result)
        assertTrue(processingStarted)
        val upload = backend.takeRequest()
        assertEquals("/webui/api/v1/files/?process=true", upload.path)
        assertEquals("POST", upload.method)
        assertTrue(upload.getHeader("Content-Type").orEmpty().startsWith("multipart/form-data;"))
        assertTrue(upload.body.readUtf8().contains("fixture notes"))
        assertEquals("/webui/api/v1/files/f-1/process/status", backend.takeRequest().path)
    }

    @Test
    fun honorsTemporaryAndExportPermissions() = runBlocking {
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{"temporary":true,"temporary_enforced":true,"export":false}}}"""))
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{"temporary":false,"temporary_enforced":true,"export":"true"}}}"""))
        val enforced = api.getChatPermissions(lab(), "test-session")
        assertTrue(enforced.temporaryChatAllowed && enforced.temporaryChatEnforced)
        assertFalse(enforced.exportChats)
        val denied = api.getChatPermissions(lab(), "test-session")
        assertFalse(denied.temporaryChatAllowed || denied.temporaryChatEnforced || denied.exportChats)
    }

    @Test
    fun temporaryStreamDisablesMemoryWithoutExtraRequests() = runBlocking {
        backend.enqueue(json("""{"choices":[{"message":{"content":"Ready"}}]}"""))
        api.streamReply(lab(), "session", "fixture", listOf(message), ChatExtensionSelection(temporary = true)).toList()
        val request = backend.takeRequest()
        assertEquals("/webui/api/chat/completions", request.path)
        val body = Json.parseToJsonElement(request.body.readUtf8()).objectValue()
        assertEquals(false, body.nested("features")?.boolean("memory"))
        assertFalse("chat_id" in body)
    }

    @Test
    fun rechecksResourcesBeforeSubmittingSearchAndCollectionWithADocument() = runBlocking {
        backend.enqueue(json("""{"role":"admin"}"""))
        // The two independent GETs may arrive in either order.
        repeat(2) { backend.enqueue(json("""{"features":{"enable_web_search":true},"data":[{"id":"fixture"}]}""")) }
        backend.enqueue(json("""{"items":[{"id":"k1","name":"Travel"}],"total":1}"""))
        backend.enqueue(json("""{"choices":[{"message":{"content":"Ready"}}]}"""))
        val prompt = message.copy(attachments = listOf(ChatAttachment("doc-1", "notes.txt", "text/plain")))
        val selection = ChatExtensionSelection(webSearch = true, knowledgeIds = setOf("k1"))
        val events = api.streamReply(lab(), "session", "fixture", listOf(prompt), selection).toList()
        assertEquals(listOf(ReplyEvent.Text("Ready")), events)
        val reads = List(4) { backend.takeRequest() }
        assertTrue(reads.all { it.getHeader("Authorization") == "Bearer session" })
        assertEquals(setOf("/webui/api/config", "/webui/api/v1/auths/", "/webui/api/models",
            "/webui/api/v1/knowledge/?page=1"), reads.map { it.path }.toSet())
        val request = backend.takeRequest()
        assertEquals("/webui/api/chat/completions", request.path)
        val body = Json.parseToJsonElement(request.body.readUtf8()).objectValue()
        assertEquals(true, body.nested("features")?.boolean("web_search"))
        assertEquals("legacy", body.nested("params")?.string("function_calling"))
        assertEquals(listOf("doc-1", "k1"), body.array("files").map { it.objectValue().string("id") })
        assertEquals("collection", body.array("files").last().objectValue().string("type"))
    }

    @Test
    fun sendsImageReferencesAsPartsAndDocumentsAsRetrievalFiles() = runBlocking {
        val prompt = message.copy(attachments = listOf(
            ChatAttachment("image-1", "photo.png", "image/png"),
            ChatAttachment("doc-1", "notes.txt", "text/plain"),
        ))
        backend.enqueue(json("""{"choices":[{"index":0,"message":{"content":"Ready"}}]}"""))
        assertEquals(listOf(ReplyEvent.Text("Ready")),
            api.streamReply(lab(), "test-session", "fixture", listOf(prompt)).toList())
        val payload = Json.parseToJsonElement(backend.takeRequest().body.readUtf8()).objectValue()
        assertEquals("doc-1", payload.array("files").single().objectValue().string("id"))
        val image = payload.array("messages").single().objectValue().array("content").last().objectValue()
        assertEquals("image-1", image.nested("image_url")?.string("url"))
    }

    @Test
    fun redirectDoesNotReplayBearerToken() {
        MockWebServer().use { other ->
            other.start()
            backend.enqueue(MockResponse().setResponseCode(307).addHeader("Location", other.url("/capture")))
            val failure = assertThrows(ApiException::class.java) {
                runBlocking { api.getModels(lab(), "test-session") }
            }
            assertEquals(307, failure.status)
            assertEquals("Bearer test-session", backend.takeRequest().getHeader("Authorization"))
            assertNull(other.takeRequest(200, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun cleartextRequiresExplicitConsent() {
        val failure = assertThrows(ApiException::class.java) {
            runBlocking { api.signIn(lab().copy(allowInsecure = false), "fixture@example.test", "unused") }
        }
        assertTrue(failure.message.orEmpty().contains("HTTPS"))
        assertNull(backend.takeRequest(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun namedProviderFailureRetainsDeliveredTextAndDoesNotRetry() {
        val stream = """
            data: {"choices":[{"delta":{"content":"visible"}}]}

            event: error
            data: {"message":"private"}

            data: [DONE]

        """.trimIndent() + "\n"
        backend.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setChunkedBody(stream, 5))
        val delivered = mutableListOf<ReplyEvent>()
        val failure = assertThrows(ApiException::class.java) {
            runBlocking { api.streamReply(lab(), "session", "fixture", listOf(message)).toList(delivered) }
        }
        assertEquals(listOf(ReplyEvent.Text("visible")), delivered)
        assertFalse(failure.message.orEmpty().contains("private"))
        assertEquals(1, backend.requestCount)
    }

    @Test
    fun streamingHandlesCommentsMetadataMultilineEventsAndChunkedUtf8() = runBlocking {
        val stream = """
            : keepalive

            data: {"sources":[{"source":{"name":"Fixture doc","url":"https://example.test/guide"},"document":["Quoted text"]}]}

            data: {"choices":[{"index":0,"delta":{"reasoning_content":"Check the example."}}]}

            data: {"choices":[{"index":0,"delta":{"role":"assistant","content":"Żółć "}}]}

            data: {"choices":[
            data: {"index":0,"delta":{"content":"is Polish."}}]}

            data: {"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}

            data: [DONE]

        """.trimIndent() + "\n"
        backend.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream; charset=utf-8").setChunkedBody(stream, 7))
        assertEquals(
            listOf(
                ReplyEvent.Sources(listOf(Citation("Fixture doc", "https://example.test/guide", "Quoted text"))),
                ReplyEvent.Reasoning("Check the example."),
                ReplyEvent.Text("Żółć "),
                ReplyEvent.Text("is Polish."),
            ),
            api.streamReply(lab(), "test-session", "fixture", listOf(message)).toList(),
        )
        val request = backend.takeRequest()
        assertEquals("/webui/api/chat/completions", request.path)
        val entity = Json.parseToJsonElement(request.body.readUtf8()).objectValue()
        assertEquals("fixture", entity.string("model"))
        assertFalse(entity.containsKey("session_id"))
        assertFalse(entity.containsKey("chat_id"))
    }

    @Test
    fun truncatedStreamPreservesDeliveredPartsAndSurfacesInterruption() {
        val deltas = mutableListOf<ReplyEvent>()
        val failure = assertThrows(ApiException::class.java) {
            runBlocking {
                readChatEvents(Buffer().writeUtf8("data: {\"choices\":[{\"delta\":{\"content\":\"Partial\"}}]}\n\n")) {
                    deltas.add(it)
                }
            }
        }
        assertEquals(listOf(ReplyEvent.Text("Partial")), deltas)
        assertTrue(failure.message.orEmpty().contains("ended before"))
    }

    @Test
    fun streamEndsPromptlyOnCollectorCancellation() = runBlocking {
        backend.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val job = launch { api.streamReply(lab(), "test-session", "fixture", listOf(message)).collect() }
        withContext(Dispatchers.IO) { requireNotNull(backend.takeRequest(5, TimeUnit.SECONDS)) }
        withTimeout(3_000) { job.cancelAndJoin() }
        assertTrue(job.isCancelled)
    }

    @Test
    fun streamOverrideIsAcceptedAndProviderErrorsDoNotExposeBodies() = runBlocking {
        backend.enqueue(json("""{"choices":[{"message":{"content":"Synchronous reply"}}]}"""))
        assertEquals(listOf(ReplyEvent.Text("Synchronous reply")),
            api.streamReply(lab(), "test-session", "fixture", listOf(message)).toList())
        backend.enqueue(json("""{"error":{"provider_key":"private"}}""").setResponseCode(502))
        val failure = assertThrows(ApiException::class.java) { runBlocking { api.probe(lab()) } }
        assertEquals(502, failure.status)
        assertFalse(failure.message.orEmpty().contains("private"))
    }

    @Test
    fun historyOpensActiveBranchAndSavesOnlyNewNodes() = runBlocking {
        val existing = """
            {
                "id":"chat", "title":"Saved conversation",
                "chat":{
                    "models":["fixture"],
                    "history":{
                        "currentId":"branch-b",
                        "messages":{
                            "root":{"id":"root","role":"user","content":"Question","parentId":null},
                            "branch-a":{"id":"branch-a","role":"assistant","content":"Other answer","parentId":"root"},
                            "branch-b":{"id":"branch-b","role":"assistant","content":"Current answer","parentId":"root","sources":[{}]}
                        }
                    }
                }
            }
        """.trimIndent()
        backend.enqueue(json(existing))
        val chat = api.loadConversation(lab(), "test-session", "chat")
        val followUp = ChatMessage("next", Role.USER, "Follow-up")
        backend.enqueue(json(existing))
        backend.enqueue(json(existing.replace("\"currentId\":\"branch-b\"", "\"currentId\":\"next\"")
            .replace("\"messages\":{", """"messages":{"next":{"id":"next","role":"user","content":"Follow-up","parentId":"branch-b"},""")))

        api.saveConversation(lab(), "test-session", chat.copy(messages = chat.messages + followUp))

        assertEquals(listOf("root", "branch-b"), chat.messages.map { it.id })
        assertEquals("fixture", chat.modelId)
        repeat(2) { assertEquals("GET", backend.takeRequest().method) }
        val update = backend.takeRequest()
        assertEquals("POST", update.method)
        val entity = Json.parseToJsonElement(update.body.readUtf8()).objectValue()
        val history = entity.getValue("chat").objectValue().getValue("history").objectValue()
        assertEquals("next", history.string("currentId"))
        val messages = history.getValue("messages").objectValue()
        assertEquals(setOf("next"), messages.keys)
        assertEquals("branch-b", messages.getValue("next").objectValue().string("parentId"))
    }

    @Test fun partialAssistantMessageRestoresContentAndExplicitCompletionState() = runBlocking {
        for (done in listOf("false", "true", "null", "\"false\"")) {
            backend.enqueue(json(branchFixture().replace(""""content":"A"""", """"content":"Partial","done":$done""")))
            val reply = api.loadConversation(lab(), "session", "chat").messages.last()
            assertEquals("Partial", reply.text)
            assertEquals(done.toBooleanStrictOrNull(), reply.serverDone)
        }
    }

    private fun branchFixture(current: String = "a") = """
        {"id":"chat","title":"Choices","write_access":true,"current_message_id":"$current",
         "chat":{"history":{"currentId":"$current","messages":{
            "q":{"id":"q","parentId":null,"childrenIds":["b","a"],"role":"user","content":"Question"},
            "a":{"id":"a","parentId":"q","childrenIds":[],"role":"assistant","content":"A"},
            "b":{"id":"b","parentId":"q","childrenIds":["c","d"],"role":"assistant","content":"B"},
            "c":{"id":"c","parentId":"b","childrenIds":[],"role":"user","content":"First"},
            "d":{"id":"d","parentId":"b","childrenIds":["e"],"role":"user","content":"Second"},
            "e":{"id":"e","parentId":"d","childrenIds":[],"role":"assistant","content":"Last"},
            "x":{"id":"x","parentId":null,"childrenIds":[],"role":"user","content":"Alternative root"}
         }}}}
    """.trimIndent()

    @Test
    fun revisionPostsOnlyOneSiblingAndNeverReplaysTheOriginal() = runBlocking {
        backend.enqueue(json(branchFixture()))
        backend.enqueue(json(branchFixture()))
        backend.enqueue(json(branchFixture("fresh").replace(
            """"messages":{""", """"messages":{"fresh":{"id":"fresh","role":"assistant","parentId":"q","content":"Revision"},"""
        )))
        val source = api.loadConversation(lab(), "session", "chat")
        val saved = api.saveEditedTurn(lab(), "session", source, "a", ChatMessage("fresh", Role.ASSISTANT, "Revision"))
        assertEquals("Revision", saved.messages.last().text)
        repeat(2) { assertEquals("GET", backend.takeRequest().method) }
        val update = Json.parseToJsonElement(backend.takeRequest().body.readUtf8()).objectValue().nested("chat")!!
        assertEquals(setOf("history"), update.keys)
        val nodes = update.nested("history")!!.nested("messages")!!
        assertEquals(setOf("fresh"), nodes.keys)
        assertEquals("q", nodes.nested("fresh")!!.string("parentId"))
    }

    @Test
    fun editDenialAndStaleHistoryPreventRevision() {
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{"edit":false}}}"""))
        backend.enqueue(json(branchFixture()))
        backend.enqueue(json(branchFixture("e")))
        runBlocking {
            assertFalse(api.getChatPermissions(lab(), "session").editChats)
            val source = api.loadConversation(lab(), "session", "chat")
            val error = runCatching {
                api.saveEditedTurn(lab(), "session", source, "a", ChatMessage("new", Role.ASSISTANT, "Revision"))
            }.exceptionOrNull()
            assertEquals(409, (error as ApiException).status)
            assertEquals(3, backend.requestCount)
        }
    }

    @Test
    fun siblingNavigationUsesDeclaredOrderAndPersistsOnlyTheLastDescendant() = runBlocking {
        backend.enqueue(json(branchFixture()))
        backend.enqueue(json(branchFixture("e")))
        val selected = api.selectBranch(lab(), "session", "chat", "a", "b")
        assertEquals(listOf("q", "b", "d", "e"), selected.messages.map { it.id })
        assertEquals(listOf("q", "x"), selected.messages.first().alternatives)
        assertEquals(listOf("b", "a"), selected.messages[1].alternatives)
        assertEquals(listOf("c", "d"), selected.messages[2].alternatives)
        assertTrue(selected.messages.last().alternatives.isEmpty())
        assertEquals("GET", backend.takeRequest().method)
        val change = backend.takeRequest()
        assertEquals("POST", change.method)
        assertEquals("/webui/api/v1/chats/chat", change.path)
        assertEquals("Bearer session", change.getHeader("Authorization"))
        assertEquals("""{"chat":{"history":{"currentId":"e"}}}""", change.body.readUtf8())
    }

    @Test
    fun rootAlternativeAlsoSupportsSwitchingBackToANestedBranch() = runBlocking {
        backend.enqueue(json(branchFixture("x")))
        backend.enqueue(json(branchFixture("a")))
        val selected = api.selectBranch(lab(), "session", "chat", "x", "q")
        assertEquals(listOf("q", "a"), selected.messages.map { it.id })
    }

    @Test
    fun staleReadOnlyOrMalformedBranchesNeverSendAnUpdate() {
        val history = branchFixture()
        val invalid = listOf(
            branchFixture("e"),
            history.replace(""""write_access":true""", """"write_access":false"""),
            history.replace(""""current_message_id":"a",""", ""),
            history.replace(""""childrenIds":["e"]""", """"childrenIds":["b"]"""),
            history.replace(""""childrenIds":["e"]""", """"childrenIds":["gone"]"""),
            history.replace(""""parentId":"q","childrenIds":["c","d"]""", """"parentId":"x","childrenIds":["c","d"]"""),
        )
        invalid.forEach { fixture ->
            backend.enqueue(json(fixture))
            assertThrows(ApiException::class.java) {
                runBlocking { api.selectBranch(lab(), "session", "chat", "a", "b") }
            }
            assertEquals("GET", backend.takeRequest().method)
        }
        assertEquals(invalid.size, backend.requestCount)
    }

    @Test
    fun serverDisagreementOnActiveBranchDoesNotTriggerAnotherWrite() {
        backend.enqueue(json(branchFixture()))
        backend.enqueue(json(branchFixture()))
        val failure = assertThrows(ApiException::class.java) {
            runBlocking { api.selectBranch(lab(), "session", "chat", "a", "b") }
        }
        assertEquals(409, failure.status)
        assertEquals(2, backend.requestCount)
    }

    @Test
    fun copyOperationsUseServerHistoryAndNeverUploadReconstructedMessages() = runBlocking {
        backend.enqueue(json("""{"id":"new","title":"Clone of Test","pinned":true,"folder_id":"folder",
            "chat":{"history":{"currentId":"r","messages":{
                "q":{"id":"q","role":"user","content":"Question"},
                "r":{"id":"r","role":"assistant","parentId":"q","content":"Chosen"},
                "s":{"id":"s","role":"assistant","parentId":"q","content":"Other"}
            }}}}"""))
        val copy = api.duplicateConversation(lab(), "session", "source")
        assertEquals("new", copy.id)
        assertEquals("folder", copy.folderId)
        assertTrue(copy.pinned)
        assertEquals(listOf("Question", "Chosen"), copy.messages.map { it.text })
        val clone = backend.takeRequest()
        assertEquals("/webui/api/v1/chats/source/clone", clone.path)
        assertEquals("POST", clone.method)
        assertEquals("Bearer session", clone.getHeader("Authorization"))
        assertEquals("{}", clone.body.readUtf8())

        backend.enqueue(json("""{"id":"fork","title":"Test (fork)","chat":{"history":{"currentId":"q",
            "messages":{"q":{"id":"q","role":"user","content":"Question"}}}}}"""))
        val fork = api.forkConversation(lab(), "session", "source", "q")
        assertEquals("fork", fork.id)
        assertEquals("q", fork.messages.single().id)
        val posted = backend.takeRequest()
        assertEquals("/webui/api/v1/chats/source/fork", posted.path)
        assertEquals("POST", posted.method)
        assertEquals("Bearer session", posted.getHeader("Authorization"))
        assertEquals("""{"message_id":"q"}""", posted.body.readUtf8())
    }

    @Test
    fun forkRejectsUnknownTargetsAndNeverRetriesOrLeaksPrivateErrors() {
        assertThrows(ApiException::class.java) {
            runBlocking { api.forkConversation(lab(), "session", "source", " ") }
        }
        assertEquals(0, backend.requestCount)
        for (code in listOf(403, 404, 405, 409, 422, 503)) {
            backend.enqueue(MockResponse().setResponseCode(code).setBody("sensitive provider output"))
            val failure = assertThrows(ApiException::class.java) {
                runBlocking { api.forkConversation(lab(), "session", "source", "q") }
            }
            assertEquals(code, failure.status)
            assertFalse(failure.message.orEmpty().contains("sensitive"))
        }
        assertEquals(6, backend.requestCount)
    }

    @Test
    fun copyRejectsMalformedDestinationsAndKeepsVerifiedSessionOnOwnershipDenial() {
        backend.enqueue(json("""{"id":"source","chat":{"messages":[]}}"""))
        backend.enqueue(json("""{"id":"other","chat":{"messages":[{"id":"z","role":"user"}]}}"""))
        backend.enqueue(MockResponse().setResponseCode(401))
        backend.enqueue(json("""{"id":"user"}"""))
        assertThrows(ApiException::class.java) {
            runBlocking { api.duplicateConversation(lab(), "session", "source") }
        }
        assertThrows(ApiException::class.java) {
            runBlocking { api.forkConversation(lab(), "session", "source", "q") }
        }
        val error = assertThrows(ApiException::class.java) {
            runBlocking { api.duplicateConversation(lab(), "session", "source") }
        }
        assertEquals(403, error.status)
        assertEquals(4, backend.requestCount)
    }

    @Test
    fun foldersPreserveHierarchyAndReadAllTenRowPages() = runBlocking {
        backend.enqueue(json("""[{"id":"child","name":"Reading","parent_id":"work","is_expanded":true}]"""))
        val page = (1..10).joinToString(",", "[", "]") { id ->
            """{"id":"$id","title":"Chat $id","updated_at":1800000000}"""
        }
        backend.enqueue(json(page))
        backend.enqueue(json("""[{"id":"11","title":"Oldest","created_at":1500000000}]"""))

        val folders = api.getFolders(lab(), "session").orEmpty()
        assertEquals(listOf(ChatFolder("child", "Reading", "work", true)), folders)
        val members = api.getFolderHistory(lab(), "session", folders)
        assertEquals(11, members.size)
        assertTrue(members.all { it.folderId == "child" })
        assertEquals(1800000000L, members.first().updatedAt)
        assertEquals(1500000000L, members.last().updatedAt)
        assertEquals("/webui/api/v1/folders/", backend.takeRequest().path)
        assertEquals("/webui/api/v1/chats/folder/child/list?page=1", backend.takeRequest().path)
        assertEquals("/webui/api/v1/chats/folder/child/list?page=2", backend.takeRequest().path)
    }

    @Test
    fun foldersDistinguishDisabledFromEmptyAndExpiredSessions() = runBlocking {
        backend.enqueue(MockResponse().setResponseCode(403))
        backend.enqueue(json("[]"))
        backend.enqueue(MockResponse().setResponseCode(401))
        assertNull(api.getFolders(lab(), "session"))
        assertEquals(emptyList<ChatFolder>(), api.getFolders(lab(), "session"))
        val failure = assertThrows(ApiException::class.java) {
            runBlocking { api.getFolders(lab(), "expired") }
        }
        assertEquals(401, failure.status)
    }

    @Test
    fun folderCreationAndMoveUseDedicatedAuthorizedRoutes() = runBlocking {
        backend.enqueue(json("""{"id":"new","name":"Research","parent_id":"team"}"""))
        backend.enqueue(json("""{"id":"chat","title":"Draft","folder_id":"new","pinned":false,"archived":false}"""))
        backend.enqueue(json("""{"id":"chat","title":"Draft","folder_id":null}"""))

        val created = api.createFolder(lab(), "session", " Research ", "team")
        val moved = api.moveToFolder(lab(), "session", "chat", created.id)
        assertEquals("new", moved.folderId)
        assertFalse(moved.archived || moved.pinned)
        assertNull(api.moveToFolder(lab(), "session", "chat", null).folderId)

        val create = backend.takeRequest()
        assertEquals("/webui/api/v1/folders/", create.path)
        assertEquals("POST", create.method)
        assertEquals("Bearer session", create.getHeader("Authorization"))
        assertEquals("""{"name":"Research","parent_id":"team"}""", create.body.readUtf8())
        val move = backend.takeRequest()
        assertEquals("/webui/api/v1/chats/chat/folder", move.path)
        assertEquals("POST", move.method)
        assertEquals("""{"folder_id":"new"}""", move.body.readUtf8())
        assertEquals("""{"folder_id":null}""", backend.takeRequest().body.readUtf8())
    }

    @Test
    fun failedFolderMoveDoesNotReplayOrInvalidateAnAuthorizedSession() {
        backend.enqueue(MockResponse().setResponseCode(401))
        backend.enqueue(json("""{"id":"owner"}"""))
        val error = assertThrows(ApiException::class.java) {
            runBlocking { api.moveToFolder(lab(), "session", "chat", "folder") }
        }
        assertEquals(403, error.status)
        assertEquals(2, backend.requestCount)
        assertEquals("/webui/api/v1/chats/chat/folder", backend.takeRequest().path)
        assertEquals("/webui/api/v1/auths/", backend.takeRequest().path)
    }

    @Test
    fun corruptedMoveResponseNeverChangesLocalMembership() {
        backend.enqueue(json("""{"id":"chat","folder_id":"other"}"""))
        assertThrows(ApiException::class.java) {
            runBlocking { api.moveToFolder(lab(), "session", "chat", "folder") }
        }
        assertEquals(1, backend.requestCount)
    }

    @Test
    fun longHistoryReadsPastTwentyPagesAndStopsOnRepeatedPage() = runBlocking {
        fun page(number: Int) = (1..60).joinToString(",", "[", "]") { """{"id":"$number-$it"}""" }
        repeat(21) { backend.enqueue(json(page(it))) }
        backend.enqueue(json(page(20)))
        backend.enqueue(json("[]"))
        val entries = api.getHistory(lab(), "session")
        assertEquals(1260, entries.size)
        assertEquals(23, backend.requestCount)
    }

    @Test
    fun renameOnlyWritesTitleWithoutReadingOrReplayingHistory() = runBlocking {
        backend.enqueue(json("""{"id":"chat","title":"New","folder_id":"team","chat":{}}"""))
        val renamed = api.renameConversation(lab(), "session", "chat", "  New  ")
        assertEquals("New", renamed.title)
        assertEquals("team", renamed.folderId)
        val request = backend.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("""{"chat":{"title":"New"}}""", request.body.readUtf8())
        assertEquals(1, backend.requestCount)
    }

    @Test
    fun renameRejectsBlankNamesAndResponsesForAnotherConversation() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { api.renameConversation(lab(), "session", "chat", "   ") }
        }
        assertEquals(0, backend.requestCount)
        backend.enqueue(json("""{"id":"other","title":"New","chat":{}}"""))
        assertThrows(ApiException::class.java) {
            runBlocking { api.renameConversation(lab(), "session", "chat", "New") }
        }
        assertEquals(1, backend.requestCount)
    }

    @Test
    fun chatSaveRetainsFolderAndTimestampWithoutSendingOrganizationFields() = runBlocking {
        val existing = """{"id":"chat","title":"Old","folder_id":"team","updated_at":1800000000,"chat":{}}"""
        backend.enqueue(json(existing))
        backend.enqueue(json(existing))
        backend.enqueue(json(existing.replace("Old", "New").replace("1800000000", "1800000030")))
        val chat = api.loadConversation(lab(), "session", "chat")
        val saved = api.saveConversation(lab(), "session", chat.copy(title = "New"))
        assertEquals("team", saved.folderId)
        assertEquals(1800000030L, saved.updatedAt)
        assertEquals(1800000000L, chat.updatedAt)
        backend.takeRequest()
        backend.takeRequest()
        assertEquals("""{"chat":{"title":"New"}}""", backend.takeRequest().body.readUtf8())
    }

    @Test
    fun recoveryNeedsOnlyOnePageEvenWhenTheServerIgnoresLimit() = runBlocking {
        val page = (1..60).joinToString(",", "[", "]") { """{"id":"chat-$it","title":"Identical title"}""" }
        backend.enqueue(json(page))
        assertEquals((1..40).map { "chat-$it" }, api.recoveryCandidates(lab(), "session"))
        assertEquals(1, backend.requestCount)
        val query = backend.takeRequest().requestUrl!!
        assertEquals("/webui/api/v1/chats/", query.encodedPath)
        assertEquals("1", query.queryParameter("page"))
        assertEquals("40", query.queryParameter("limit"))
        assertEquals("true", query.queryParameter("include_pinned"))
        assertEquals("true", query.queryParameter("include_folders"))
        assertEquals("updated_at", query.queryParameter("sort_by"))
        assertEquals("desc", query.queryParameter("sort_dir"))
    }

    @Test
    fun historyListIncludesPinnedAndFolderChats() = runBlocking {
        backend.enqueue(json("""[{"id":"chat","title":"A chat"}]"""))
        backend.enqueue(json("""[{"id":"pinned","title":"Pinned chat"}]"""))
        val history = api.getHistory(lab(), "test-session")
        assertEquals(listOf("Pinned chat", "A chat"), history.map { it.title })
        assertTrue(history.first().pinned)
        val request = backend.takeRequest()
        assertEquals("/webui/api/v1/chats/", request.requestUrl!!.encodedPath)
        assertEquals("true", request.requestUrl!!.queryParameter("include_folders"))
        assertEquals("/webui/api/v1/chats/pinned", backend.takeRequest().path)
    }

    @Test
    fun archivedHistoryReadsSummaryPages() = runBlocking {
        val firstPage = (1..60).joinToString(",", "[", "]") { id -> """{"id":"$id","title":"Chat $id"}""" }
        backend.enqueue(json(firstPage))
        backend.enqueue(json("""[{"id":"61","title":"Last archived chat"}]"""))

        val history = api.getArchivedHistory(lab(), "test-session")

        assertEquals(61, history.size)
        assertTrue(history.all { it.archived })
        assertEquals("/webui/api/v1/chats/archived?page=1", backend.takeRequest().path)
        assertEquals("/webui/api/v1/chats/archived?page=2", backend.takeRequest().path)
    }

    @Test
    fun pinSkipsToggleWhenServerAlreadyMatches() = runBlocking {
        backend.enqueue(json("""{"id":"chat","title":"Pinned","archived":false,"pinned":true}"""))

        val pinned = api.setConversationPinned(lab(), "test-session", "chat", true)

        assertTrue(pinned.pinned)
        assertEquals("GET", backend.takeRequest().method)
        assertEquals(1, backend.requestCount)
    }

    @Test
    fun archiveRestoresAuthoritativeFlagsWithoutSendingConversationContent() = runBlocking {
        backend.enqueue(json("""{"id":"chat","title":"Archived","archived":true,"pinned":true}"""))
        backend.enqueue(json("""{"id":"chat","title":"Restored","archived":false,"pinned":true}"""))

        val updated = api.setConversationArchived(lab(), "test-session", "chat", false)

        assertFalse(updated.archived)
        assertTrue(updated.pinned)
        assertEquals("Restored", updated.title)
        assertEquals("/webui/api/v1/chats/chat", backend.takeRequest().path)
        val toggle = backend.takeRequest()
        assertEquals("POST", toggle.method)
        assertEquals("/webui/api/v1/chats/chat/archive", toggle.path)
        assertEquals("{}", toggle.body.readUtf8())
    }

    @Test
    fun ownershipRejectionKeepsAVerifiedSession() {
        backend.enqueue(json("""{"id":"chat","title":"Archived","archived":true}"""))
        backend.enqueue(MockResponse().setResponseCode(401))
        backend.enqueue(json("""{"id":"user"}"""))

        val error = assertThrows(ApiException::class.java) {
            runBlocking { api.setConversationArchived(lab(), "test-session", "chat", false) }
        }

        assertEquals(403, error.status)
        assertEquals("/webui/api/v1/chats/chat", backend.takeRequest().path)
        assertEquals("/webui/api/v1/chats/chat/archive", backend.takeRequest().path)
        assertEquals("/webui/api/v1/auths/", backend.takeRequest().path)
    }

    @Test
    fun resourceIdsStayUnderConfiguredPathAndCredentialsAreRejected() {
        val settings = ServerEndpoint("https://example.test/team/")
        assertEquals("https://example.test/team/api/id%2Fchild", endpointUrl(settings, listOf("api", "id/child")).toString())
        assertThrows(ApiException::class.java) { endpointUrl(settings, listOf("..")) }
        assertThrows(ApiException::class.java) {
            endpointUrl(settings.copy(baseUrl = "https://user:password@example.test/team"), listOf("api"))
        }
    }

    private fun lab() = ServerEndpoint(backend.url("/webui/").toString(), allowInsecure = true)

    @Test fun titleSuggestionUsesSystemModelAndRequiresAValidTitle() = runBlocking {
        backend.enqueue(json("""{"choices":[{"message":{"content":"{\"title\": \"A Short Title\"}"}}]}"""))
        val api = OpenWebUiApi()
        val messages = listOf(ChatMessage("u", Role.USER, "Hello"), ChatMessage("a", Role.ASSISTANT, "Hi"))
        assertEquals("A Short Title", api.suggestTitle(lab(), "session", "test-model", messages))
        val req = backend.takeRequest()
        assertEquals("/webui/api/v1/system_model/title/completions", req.path)
        assertEquals("Bearer session", req.getHeader("Authorization"))
        val request = Json.parseToJsonElement(req.body.readUtf8()).objectValue()
        assertEquals("test-model", request.string("model"))
        val rows = request["messages"] as kotlinx.serialization.json.JsonArray
        assertEquals("user", rows[0].objectValue().string("role"))
        assertEquals("Hello", rows[0].objectValue().string("content"))
        backend.enqueue(json("""{"choices":[{"message":{"content":"{\"title\": \"It's useful\"}"}}]}"""))
        assertEquals("It's useful", api.suggestTitle(lab(), "session", "test-model", messages))
        backend.enqueue(json("""{"detail":"Title generation is disabled"}"""))
        val disabled = runCatching { api.suggestTitle(lab(), "session", "test-model", messages) }.exceptionOrNull()
        assertEquals("Title generation is disabled", disabled?.message)
        backend.enqueue(json("""{"choices":[{"message":{"content":"No JSON"}}]}"""))
        assertTrue(runCatching { api.suggestTitle(lab(), "session", "test-model", messages) }.exceptionOrNull() is ApiException)
    }

    @Test fun messageDeletePermissionMatchesUpstreamRoleDefaults() = runBlocking {
        val api = OpenWebUiApi()
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{}}}"""))
        val missing = api.getChatPermissions(lab(), "session")
        assertFalse(missing.deleteMessages)
        assertTrue(missing.deleteResponses)
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{"delete_message":false}}}"""))
        val denied = api.getChatPermissions(lab(), "session")
        assertFalse(denied.deleteMessages)
        assertFalse(denied.deleteResponses)
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{"delete_message":true}}}"""))
        val allowed = api.getChatPermissions(lab(), "session")
        assertTrue(allowed.deleteMessages)
        assertTrue(allowed.deleteResponses)
    }

    private fun queuedChat(status: String = "pending") = """
        {"id":"chat","title":"Queue","write_access":true,"current_message_id":"a",
         "chat":{"history":{"currentId":"a","messages":{
            "a":{"id":"a","role":"assistant","content":"Partial","parentId":null,"childrenIds":["p","secret","p","wrong"]},
            "p":{"id":"p","role":"user","content":"Next","parentId":"a","childrenIds":[],"meta":{"status":"$status"}},
            "secret":{"id":"secret","role":"user","content":"Hidden","parentId":"a","childrenIds":[],"meta":{"status":"pending","internal":true}},
            "wrong":{"id":"wrong","role":"user","content":"Other","parentId":"b","childrenIds":[],"meta":{"status":"pending"}}
         }}}}
    """.trimIndent()

    @Test fun queuedTurnsAreSeparateAndRemovalRejectsPromotedOrChangedMessages() = runBlocking {
        backend.enqueue(json(queuedChat()))
        val chat = api.loadConversation(lab(), "session", "chat")
        assertEquals(listOf("a"), chat.messages.map { it.id })
        val item = chat.pendingTurns.single()
        assertEquals("Next", item.text)
        val allowed = """{"role":"user","permissions":{"chat":{"delete_message":true}}}"""
        for (latest in listOf(queuedChat("active"), queuedChat().replace("Next", "Changed"),
            queuedChat().replace(""""write_access":true""", """"write_access":false"""))) {
            backend.enqueue(json(allowed))
            backend.enqueue(json(latest))
            val error = runCatching { api.removePendingTurn(lab(), "session", item) }.exceptionOrNull()
            assertEquals(409, (error as ApiException).status)
        }
        backend.enqueue(json("""{"role":"user","permissions":{"chat":{}}}"""))
        val denied = runCatching { api.removePendingTurn(lab(), "session", item) }.exceptionOrNull()
        assertEquals(403, (denied as ApiException).status)
        assertEquals(8, backend.requestCount)
        repeat(8) { assertEquals("GET", backend.takeRequest().method) }
        backend.enqueue(json(allowed))
        backend.enqueue(json(queuedChat()))
        backend.enqueue(json(branchFixture()))
        assertTrue(api.removePendingTurn(lab(), "session", item).pendingTurns.isEmpty())
        repeat(2) { assertEquals("GET", backend.takeRequest().method) }
        val removal = backend.takeRequest()
        assertEquals("DELETE", removal.method)
        assertEquals("/webui/api/v1/chats/chat/messages/p", removal.path)
    }

    @Test fun deleteMessageUsesServerRepairedHistoryAndChecksResponse() = runBlocking {
        val api = OpenWebUiApi()
        val repaired = """{"id":"chat","title":"Choices","write_access":true,"chat":{"history":{"currentId":"q","messages":{"q":{"id":"q","parentId":null,"childrenIds":[],"role":"user","content":"Question"}}}}}"""
        backend.enqueue(json(repaired))
        val result = api.deleteMessage(lab(), "session", "chat", "a")
        assertEquals(listOf("q"), result.messages.map { it.id })
        val request = backend.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("/webui/api/v1/chats/chat/messages/a", request.path)
        assertEquals("Bearer session", request.getHeader("Authorization"))
        backend.enqueue(json(branchFixture()))
        assertTrue(runCatching { api.deleteMessage(lab(), "session", "chat", "a") }.exceptionOrNull() is ApiException)
        backend.enqueue(json(repaired.replace("\"id\":\"chat\"", "\"id\":\"other\"")))
        assertTrue(runCatching { api.deleteMessage(lab(), "session", "chat", "a") }.exceptionOrNull() is ApiException)
    }

    @Test fun cancellationRechecksIdentityAndNeverRepeatsAnAmbiguousPost() = runBlocking {
        val api = OpenWebUiApi()
        val snapshot = """{"run_ids":["one"]}"""
        backend.enqueue(json(snapshot))
        val expected = api.activeRuns(lab(), "session", "chat")
        backend.takeRequest()
        backend.enqueue(json("""{"run_ids":["new"]}"""))
        assertTrue(runCatching { api.cancelServerRuns(lab(), "session", expected) }.exceptionOrNull() is ApiException)
        assertEquals("GET", backend.takeRequest().method)
        assertEquals(2, backend.requestCount)
        backend.enqueue(json(snapshot))
        backend.enqueue(MockResponse().setResponseCode(503).addHeader("Retry-After", "0"))
        backend.enqueue(json("""{"status":true}"""))
        assertTrue(runCatching { api.cancelServerRuns(lab(), "session", expected) }.exceptionOrNull() is ApiException)
        assertEquals("GET", backend.takeRequest().method)
        val stop = backend.takeRequest()
        assertEquals("POST", stop.method)
        assertEquals("/webui/api/v1/chats/chat/runs/cancel", stop.path)
        assertEquals(4, backend.requestCount)
    }

    @Test fun olderAppShellFallsBackOnlyOnReadAndStopsThroughTaskRoute() = runBlocking {
        val api = OpenWebUiApi()
        repeat(2) {
            backend.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody("<html></html>"))
            backend.enqueue(json("""{"task_ids":["task"]}"""))
        }
        backend.enqueue(json("""{"status":true}"""))
        val tasks = api.activeRuns(lab(), "session", "chat")
        api.cancelServerRuns(lab(), "session", tasks)
        repeat(4) { assertEquals("GET", backend.takeRequest().method) }
        val stop = backend.takeRequest()
        assertEquals("POST", stop.method)
        assertEquals("/webui/api/tasks/chat/chat/stop", stop.path)
    }

    @Test fun activeRunLookupSupportsBothServerContractsWithoutCancelling() = runBlocking {
        val api = OpenWebUiApi()
        backend.enqueue(json("""{"run_ids":["one","two","one"]}"""))
        assertEquals(2, api.activeRuns(lab(), "session", "chat").ids.size)
        val modern = backend.takeRequest()
        assertEquals("GET", modern.method)
        assertEquals("/webui/api/v1/chats/chat/runs", modern.path)
        assertEquals("Bearer session", modern.getHeader("Authorization"))
        backend.enqueue(MockResponse().setResponseCode(404))
        backend.enqueue(json("""{"task_ids":["legacy"]}"""))
        assertEquals(1, api.activeRuns(lab(), "session", "chat").ids.size)
        assertEquals("/webui/api/v1/chats/chat/runs", backend.takeRequest().path)
        assertEquals("/webui/api/tasks/chat/chat", backend.takeRequest().path)
        backend.enqueue(MockResponse().setResponseCode(403))
        assertTrue(runCatching { api.activeRuns(lab(), "session", "chat") }.exceptionOrNull() is ApiException)
        assertEquals("/webui/api/v1/chats/chat/runs", backend.takeRequest().path)
        backend.enqueue(json("""{"run_ids":[""]}"""))
        assertTrue(runCatching { api.activeRuns(lab(), "session", "chat") }.exceptionOrNull() is ApiException)
    }

    private fun json(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
