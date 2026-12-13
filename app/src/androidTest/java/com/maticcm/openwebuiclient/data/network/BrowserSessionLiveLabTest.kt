package com.maticcm.openwebuiclient.data.network

import android.os.Build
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
        check(port == 18080 || port == 18081)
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
                    val recovered = repo.refresh(profile, prepared)
                    check(rotated.refreshToken == recovered.record.refreshToken)
                    check(recovered.revision == 2L && recovered.record.preparedRefresh == null)
                    check(store.commitRotation(profile, 1, identity, requestId, rotated, record.userId) ==
                        BrowserRefreshTransition.Rejected.STALE_REVISION)
                    val latest = repo.refresh(profile, checkNotNull(store.browserSession(profile)))
                    check(latest.revision == 4L && latest.record.ownerId == record.ownerId)
                    check(runCatching { api.refreshBrowserSession(server, sessionId, tokens.refreshToken, UUID.randomUUID().toString()) }
                        .exceptionOrNull() is ApiException)
                    store.saveSession(profile, null)
                    check(store.browserSession(profile) == null)
                    check(store.prepareRotation(profile, 4, identity, UUID.randomUUID().toString()) ==
                        BrowserRefreshTransition.Rejected.IDENTITY_CHANGED)
                } finally {
                    val now = store.load()
                    store.saveProfiles(now.profiles.filterNot { it.id == profile.id }, now.activeId)
                }
            } finally {
                api.request(server, listOf("api", "v1", "auths", "sessions", sessionId), token = account.token, delete = true)
            }
        }
    }
}
