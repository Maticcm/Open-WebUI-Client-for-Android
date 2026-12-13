package com.maticcm.openwebuiclient.data.network

import com.maticcm.openwebuiclient.core.Account
import com.maticcm.openwebuiclient.core.BrowserRefreshTransition
import com.maticcm.openwebuiclient.core.BrowserSessionIdentity
import com.maticcm.openwebuiclient.core.BrowserSessionRecord
import com.maticcm.openwebuiclient.core.BrowserSessionSnapshot
import com.maticcm.openwebuiclient.core.BrowserSessionTokens
import com.maticcm.openwebuiclient.core.ServerProfile
import com.maticcm.openwebuiclient.data.local.ClientStore
import java.util.UUID

internal class BrowserSessionRepository(private val store: ClientStore, private val api: OpenWebUiApi) {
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

    suspend fun resume(profile: ServerProfile, nowSeconds: Long = System.currentTimeMillis() / 1000): Account? {
        val saved = store.browserSession(profile) ?: return null
        val current = saved.record
        val usable = when {
            current.preparedRefresh != null -> refresh(profile, saved).record
            current.refreshExpiresAt <= nowSeconds -> return null
            current.accessExpiresAt - nowSeconds <= 60 -> refresh(profile, saved).record
            else -> current
        }
        return Account(usable.accessToken, usable.displayName, usable.ownerId)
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
