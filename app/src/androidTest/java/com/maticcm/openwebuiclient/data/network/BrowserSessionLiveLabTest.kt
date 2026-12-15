package com.maticcm.openwebuiclient.data.network

import android.os.Build
import com.maticcm.openwebuiclient.core.AccountSessions
import com.maticcm.openwebuiclient.core.AccountPassword
import com.maticcm.openwebuiclient.ClientViewModel
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.Destination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.maticcm.openwebuiclient.data.local.PendingUserSaveRecord
import com.maticcm.openwebuiclient.data.local.UnsentText
import com.maticcm.openwebuiclient.data.local.PendingAttachment
import com.maticcm.openwebuiclient.core.BrowserRefreshTransition
import com.maticcm.openwebuiclient.core.BrowserSessionIdentity
import com.maticcm.openwebuiclient.core.ServerProfile
import com.maticcm.openwebuiclient.data.local.ClientStore
import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.ApiException
import com.maticcm.openwebuiclient.core.BrowserSessionChallenge
import com.maticcm.openwebuiclient.core.BrowserSessionExchange
import com.maticcm.openwebuiclient.core.ServerEndpoint
import java.security.MessageDigest
import java.security.SecureRandom
import java.io.File
import java.net.Socket
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Protocol test against an explicitly selected disposable local Open WebUI lab. */
class BrowserSessionLiveLabTest {
    @Test fun sessionExchangeRefreshRetryAndRevoke() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("browserSessionLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val port = checkNotNull(args.getString("sessionPort")).toInt()
        check(port in 18080..18082)
        val server = ServerEndpoint("http://10.0.2.2:$port", allowInsecure = true)
        val api = OpenWebUiApi()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.applicationInfo.dataDir, "browser-session-lab.json")
        val credentials = try { JSONObject(file.readText()) } finally { check(file.delete()) }
        val account = api.signIn(server, credentials.getString("email"), credentials.getString("password"))
        fun randomValue(): String {
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        }
        val verifier = randomValue()
        val challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        NativeSessionLoopback.open().use { listener ->
            val redirect = listener.redirectUri
            val state = listener.state
            val uri = URI(redirect)
            val sessionId = api.requestBrowserSession(server, BrowserSessionChallenge("Android lab", redirect, state, challenge))
            var revoked = false
            try {
                val waiting = async(start = CoroutineStart.UNDISPATCHED) { listener.awaitCode(10_000) }
                val callback = api.request(server, listOf("api", "v1", "auths", "sessions", sessionId, "authorize"),
                    token = account.token, body = JsonObject(emptyMap())).objectValue().requiredString("redirect_uri").toHttpUrl()
                check(callback.host == "127.0.0.1" && callback.port == uri.port && callback.encodedPath == uri.rawPath)
                check(callback.queryParameter("state") == state)
                Socket("127.0.0.1", uri.port).use { socket ->
                    socket.soTimeout = 2_000
                    val target = callback.encodedPath + "?" + checkNotNull(callback.encodedQuery)
                    socket.getOutputStream().write("GET $target HTTP/1.1\r\nHost: 127.0.0.1:${uri.port}\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    val response = socket.getInputStream().bufferedReader(Charsets.US_ASCII).readText()
                    check(response.startsWith("HTTP/1.1 200") && !response.contains(state))
                }
                val code = withTimeout(3_000) { waiting.await() }
                check(code == callback.queryParameter("code"))
                val exchange = BrowserSessionExchange(sessionId, code, verifier, redirect)
                val tokens = api.exchangeBrowserSession(server, exchange)
                check(runCatching { api.exchangeBrowserSession(server, exchange) }.exceptionOrNull() is ApiException)
                api.getModels(server, tokens.accessToken)
                val store = ClientStore(context)
                val original = store.load()
                val profile = ServerProfile(UUID.randomUUID().toString(), "Browser lab", server)
                store.saveProfiles(original.profiles + profile, original.activeId)
                try {
                    val record = BrowserSessionRepository(store, api).begin(profile, tokens)
                    val originalAccount = checkNotNull(BrowserSessionRepository(store, api).resume(profile))
                    check(originalAccount.captureSessionId == record.ownerId && originalAccount.token == tokens.accessToken)
                    val drafts = listOf(UnsentText("other", "private draft",
                        listOf(PendingAttachment("fixture", "photo.png", "image/png"))))
                    store.saveUnsent(profile, originalAccount, drafts)
                    val pending = PendingUserSaveRecord(null, "pending", "question", "question", "model", emptyList())
                    val envelope = store.savePendingUserSave(profile, originalAccount, pending, drafts)
                    val identity = BrowserSessionIdentity(record.ownerId, sessionId, record.userId)
                    val attempts = List(2) {
                        async {
                            val id = UUID.randomUUID().toString()
                            id to store.prepareRotation(profile, 0, identity, id)
                        }
                    }.map { it.await() }
                    val requestId = attempts.single { it.second is BrowserRefreshTransition.Ready }.first
                    check(attempts.count { it.second == BrowserRefreshTransition.Rejected.STALE_REVISION } == 1)
                    check(store.prepareRotation(profile, 0, identity, UUID.randomUUID().toString()) ==
                        BrowserRefreshTransition.Rejected.STALE_REVISION)
                    // Lose the first response. Reopen storage and retry the persisted request.
                    val rotated = api.refreshBrowserSession(server, sessionId, tokens.refreshToken, requestId)
                    val reopened = ClientStore(context)
                    val prepared = checkNotNull(reopened.browserSession(profile))
                    check(prepared.revision == 1L && prepared.record.preparedRefresh?.requestId == requestId)
                    val repo = BrowserSessionRepository(reopened, api)
                    val resumed = checkNotNull(repo.resume(profile))
                    val recovered = checkNotNull(reopened.browserSession(profile))
                    check(resumed.captureSessionId == originalAccount.captureSessionId)
                    check(reopened.loadUnsent(profile, resumed) == drafts)
                    check(reopened.loadPendingUserSave(profile, resumed) == pending)
                    check(rotated.refreshToken == recovered.record.refreshToken)
                    check(recovered.revision == 2L && recovered.record.preparedRefresh == null)
                    check(store.commitRotation(profile, 1, identity, requestId, rotated, record.userId) ==
                        BrowserRefreshTransition.Rejected.STALE_REVISION)
                    val renewed = checkNotNull(repo.resume(profile, recovered.record.accessExpiresAt - 30))
                    val latest = checkNotNull(store.browserSession(profile))
                    check(renewed.captureSessionId == originalAccount.captureSessionId)
                    api.getModels(server, renewed.token)
                    store.clearPendingUserSave(profile, renewed, envelope)
                    check(store.loadPendingUserSave(profile, renewed) == null)
                    check(store.loadUnsent(profile, renewed) == drafts)
                    check(latest.revision == 4L && latest.record.ownerId == record.ownerId)
                    check(runCatching { api.refreshBrowserSession(server, sessionId, tokens.refreshToken, UUID.randomUUID().toString()) }
                        .exceptionOrNull() is ApiException)
                    store.saveUnsent(profile, renewed, drafts + UnsentText(null, "welcome after refresh"))
                    store.saveProfiles(original.profiles + profile, profile.id)
                    var finalRecord = latest.record
                    withContext(Dispatchers.Main) {
                        var now = System.currentTimeMillis() / 1000
                        val sessions = BrowserSessionRepository(reopened, api) { now }
                        val model = ClientViewModel(api, reopened, sessions)
                        val ready = withTimeout(20_000) {
                            model.state.first { !it.isBusy && it.activeProfile == profile }
                        }
                        check(ready.destination == Destination.CHAT && ready.captureSessionId == record.ownerId)
                        check(ready.draft == "welcome after refresh" && !ready.pendingUserSave)
                        now = latest.record.accessExpiresAt - 30
                        val renewal = launch { model.maintainBrowserSession() }
                        try {
                            withTimeout(10_000) {
                                while (true) {
                                    val snapshot = checkNotNull(store.browserSession(profile))
                                    if (snapshot.revision == 6L) {
                                        finalRecord = snapshot.record
                                        break
                                    }
                                    delay(25)
                                }
                            }
                            check(finalRecord.refreshToken != latest.record.refreshToken)
                            check(model.state.value.sessionGeneration == ready.sessionGeneration)
                            check(model.state.value.draft == ready.draft && model.state.value.history == ready.history)
                        } finally {
                            renewal.cancelAndJoin()
                        }
                        model.dispatch(ClientAction.SignOut)
                        withTimeout(15_000) {
                            model.state.first { !it.isBusy && it.destination == Destination.SIGN_IN && it.draft.isEmpty() }
                        }
                    }
                    val denied = runCatching {
                        api.refreshBrowserSession(server, sessionId, finalRecord.refreshToken, UUID.randomUUID().toString())
                    }.exceptionOrNull()
                    check(denied is ApiException && denied.status == 401)
                    revoked = true
                    check(store.browserSession(profile) == null)
                    check(repo.resume(profile) == null)
                    check(store.loadUnsent(profile, renewed).isEmpty())
                    check(store.prepareRotation(profile, 4, identity, UUID.randomUUID().toString()) ==
                        BrowserRefreshTransition.Rejected.IDENTITY_CHANGED)

                    // Exercise production launch, PKCE exchange and entry into chat. Only the
                    // browser authorization page is replaced by the disposable lab user.
                    withContext(Dispatchers.Main) {
                        val launched = kotlinx.coroutines.CompletableDeferred<String>()
                        val model = ClientViewModel(api, reopened, openBrowser = { launched.complete(it) })
                        withTimeout(20_000) {
                            model.state.first { it.destination == Destination.SIGN_IN && !it.isBusy }
                            model.dispatch(ClientAction.BrowserSignIn)
                            val page = launched.await().toHttpUrl()
                            check(page.toString().startsWith(server.baseUrl + "/auth/sessions/"))
                            val id = page.pathSegments.last()
                            val redirectUrl = api.request(server, listOf("api", "v1", "auths", "sessions", id, "authorize"),
                                token = account.token, body = JsonObject(emptyMap())).objectValue()
                                .requiredString("redirect_uri").toHttpUrl()
                            check(redirectUrl.host == "127.0.0.1")
                            withContext(Dispatchers.IO) {
                                Socket("127.0.0.1", redirectUrl.port).use { client ->
                                    client.soTimeout = 2_000
                                    val path = redirectUrl.encodedPath + "?" + checkNotNull(redirectUrl.encodedQuery)
                                    client.getOutputStream().write(
                                        "GET $path HTTP/1.1\r\nHost: 127.0.0.1:${redirectUrl.port}\r\n\r\n".toByteArray())
                                    check(client.getInputStream().bufferedReader().readLine().startsWith("HTTP/1.1 200"))
                                }
                            }
                            val chat = model.state.first { !it.isBusy && it.destination == Destination.CHAT }
                            check(chat.draft.isEmpty() && chat.captureSessionId != record.ownerId && !chat.awaitingBrowser)
                            check(store.browserSession(profile)?.record?.userId == record.userId)
                            if (port == 18082) {
                                // The separate password session manages the just-authorized app session.
                                val devices = AccountSessions(null) { path, body, delete ->
                                    api.request(server, path, account.token, body = body, delete = delete)
                                }
                                val device = devices.list().sessions.single { it.id == id }
                                val grant = checkNotNull(store.browserSession(profile)).record
                                val after = devices.revoke(device)
                                check(after.sessions.none { it.id == id } && after.notice == "Session revoked.")
                                val denial = runCatching {
                                    api.refreshBrowserSession(server, id, grant.refreshToken, UUID.randomUUID().toString())
                                }.exceptionOrNull()
                                check(denial is ApiException && denial.status == 401)
                                val passwords = AccountPassword { path, body, delete ->
                                    api.request(server, path, account.token, body = body, delete = delete)
                                }
                                val replacement = UUID.randomUUID().toString() + "Aa9!"
                                passwords.change(credentials.getString("password"), replacement, replacement)
                                check(api.signIn(server, credentials.getString("email"), replacement).token.isNotBlank())
                            }
                            model.dispatch(ClientAction.SignOut)
                            model.state.first { !it.isBusy && it.destination == Destination.SIGN_IN }
                        }
                    }
                } finally {
                    val now = store.load()
                    store.saveProfiles(now.profiles.filterNot { it.id == profile.id },
                        if (now.activeId == profile.id) original.activeId else now.activeId)
                }
            } finally {
                if (!revoked) {
                    try {
                        api.request(server, listOf("api", "v1", "auths", "sessions", sessionId),
                            token = account.token, delete = true)
                    } catch (error: ApiException) {
                        if (error.status != 404) throw error
                    }
                }
            }
        }
        Unit
    }
}
