package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.Account
import com.maticcm.openwebuiclient.core.BrowserRefreshTransition
import com.maticcm.openwebuiclient.core.BrowserSessionIdentity
import com.maticcm.openwebuiclient.core.BrowserSessionRecord
import com.maticcm.openwebuiclient.core.BrowserSessionSnapshot
import com.maticcm.openwebuiclient.core.BrowserSessionTokens
import com.maticcm.openwebuiclient.core.ServerProfile
import com.maticcm.openwebuiclient.data.local.ClientStore
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import com.maticcm.openwebuiclient.core.BrowserSessionChallenge
import com.maticcm.openwebuiclient.core.BrowserSessionExchange
import com.maticcm.openwebuiclient.core.ApiException
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class BrowserSessionRepository(
    private val store: ClientStore,
    private val api: OpenWebUiApi,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private val rotation = Mutex()
    private class Active(val account: Account, val token: MutableStateFlow<String>, val id: String)
    private var active: Active? = null

    suspend fun authorize(profile: ServerProfile, open: (String) -> Unit, received: () -> Unit): Account {
        fun encode(bytes: ByteArray) = Base64.encodeToString(bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val verifier = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
        val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        // Keep ownership of the socket even if cancellation arrives while binding.
        var listener: NativeSessionLoopback? = null
        val tokens = try {
            val callback = withContext(Dispatchers.IO) { NativeSessionLoopback.open().also { listener = it } }
            val server = profile.endpoint
            val id = api.requestBrowserSession(server,
                BrowserSessionChallenge("Open WebUI Mobile", callback.redirectUri, callback.state, challenge))
            val url = server.baseUrl.toHttpUrl().newBuilder().addPathSegments("auth/sessions").addPathSegment(id).build()
            open(url.toString())
            val code = try {
                callback.awaitCode()
            } catch (_: java.net.SocketTimeoutException) {
                throw ApiException(null, "Browser sign-in timed out. Try again.")
            }
            received()
            api.exchangeBrowserSession(server, BrowserSessionExchange(id, code, verifier, callback.redirectUri))
        } finally {
            listener?.close()
        }
        begin(profile, tokens)
        return checkNotNull(resume(profile))
    }

    private suspend fun user(profile: ServerProfile, tokens: BrowserSessionTokens) =
        api.request(profile.endpoint, listOf("api", "v1", "auths", ""), tokens.accessToken).objectValue()

    suspend fun begin(profile: ServerProfile, tokens: BrowserSessionTokens): BrowserSessionRecord {
        val user = user(profile, tokens)
        val owner = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "")
        val record = BrowserSessionRecord(owner, tokens.sessionId, user.requiredString("id"),
            user.requiredString("name"), tokens.accessToken, tokens.expiresAt,
            tokens.refreshToken, tokens.refreshExpiresAt)
        store.beginBrowserSession(profile, record)
        return record
    }

    suspend fun resume(profile: ServerProfile, nowSeconds: Long = clock()): Account? = rotation.withLock {
        val saved = store.browserSession(profile) ?: return null
        val current = saved.record
        val usable = when {
            current.preparedRefresh != null -> refresh(profile, saved).record
            current.refreshExpiresAt <= nowSeconds -> return null
            current.accessExpiresAt - nowSeconds <= 60 -> refresh(profile, saved).record
            else -> current
        }
        val token = MutableStateFlow(usable.accessToken)
        val account = Account(token.asStateFlow(), usable.displayName, usable.ownerId)
        active = Active(account, token, usable.serverSessionId)
        account
    }

    /** Returns the next check delay, or null when the foreground account has changed. */
    suspend fun renew(profile: ServerProfile, account: Account): Long? = rotation.withLock {
        val holder = active?.takeIf { it.account === account } ?: return null
        val saved = store.browserSession(profile) ?: return null
        val record = saved.record
        if (record.ownerId != account.captureSessionId) return null
        val now = clock()
        val usable = when {
            record.preparedRefresh != null -> refresh(profile, saved).record
            record.refreshExpiresAt <= now -> throw com.maticcm.openwebuiclient.core.ApiException(401, "Session expired.")
            record.accessExpiresAt == record.refreshExpiresAt -> record
            record.accessExpiresAt - now <= 60 -> refresh(profile, saved).record
            else -> record
        }
        holder.token.value = usable.accessToken
        val lead = if (usable.accessExpiresAt == usable.refreshExpiresAt) 0 else 60
        (usable.accessExpiresAt - clock() - lead).coerceIn(1, 900) * 1000
    }

    fun sessionId(account: Account): String? = active?.takeIf { it.account === account }?.id

    fun release(account: Account?) {
        if (active?.account === account) active = null
    }

    suspend fun refresh(profile: ServerProfile, current: BrowserSessionSnapshot): BrowserSessionSnapshot {
        val record = current.record
        val identity = BrowserSessionIdentity(record.ownerId, record.serverSessionId, record.userId)
        val requestId = record.preparedRefresh?.requestId ?: UUID.randomUUID().toString()
        val prepared = store.prepareRotation(profile, current.revision, identity, requestId)
        check(prepared is BrowserRefreshTransition.Ready) { "Session changed before refresh." }
        val journal = checkNotNull(prepared.snapshot.record.preparedRefresh)
        val tokens = api.refreshBrowserSession(profile.endpoint, record.serverSessionId,
            journal.oldRefreshToken, journal.requestId)
        val userId = user(profile, tokens).requiredString("id")
        val completed = store.commitRotation(profile, prepared.snapshot.revision, identity, requestId, tokens, userId)
        check(completed is BrowserRefreshTransition.Ready) { "Session changed during refresh." }
        return completed.snapshot
    }
}
