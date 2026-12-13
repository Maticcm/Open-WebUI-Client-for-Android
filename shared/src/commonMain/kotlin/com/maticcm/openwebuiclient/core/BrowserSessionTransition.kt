package com.maticcm.openwebuiclient.core

/**
 * A durable store must atomically compare the revision and authenticated owner,
 * server session and user (or the exact expected encrypted record) before
 * writing the proposed snapshot. Revisions alone can recur after a new sign-in.
 * These functions do not perform storage.
 */
class BrowserSessionSnapshot(val revision: Long, val record: BrowserSessionRecord)

/** Identity belongs to the authenticated session, not to its rotating token. */
class BrowserSessionIdentity(val ownerId: String, val serverSessionId: String, val userId: String)

sealed interface BrowserRefreshTransition {
    /** When [writeRequired] is false the already-persisted request must be retried unchanged. */
    class Ready(val snapshot: BrowserSessionSnapshot, val writeRequired: Boolean) : BrowserRefreshTransition

    enum class Rejected : BrowserRefreshTransition {
        STALE_REVISION,
        IDENTITY_CHANGED,
        INVALID_RECORD,
        INVALID_REQUEST_ID,
        ALREADY_PREPARED,
        NOT_PREPARED,
        RESPONSE_MISMATCH,
        REVISION_EXHAUSTED,
    }
}

private val REFRESH_REQUEST_UUID = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")

private fun validRecord(record: BrowserSessionRecord): Boolean = try {
    requireValidBrowserSessionRecord(record)
    true
} catch (_: IllegalArgumentException) {
    false
}

private fun BrowserSessionRecord.matches(identity: BrowserSessionIdentity): Boolean =
    ownerId == identity.ownerId && serverSessionId == identity.serverSessionId && userId == identity.userId

/**
 * Prepare one refresh, or recover the already prepared request with the exact
 * same caller-supplied request ID. The returned changed snapshot must be
 * durably committed with CAS before sending any refresh request.
 */
fun prepareBrowserRefresh(
    current: BrowserSessionSnapshot,
    expectedRevision: Long,
    identity: BrowserSessionIdentity,
    requestId: String,
): BrowserRefreshTransition {
    if (expectedRevision < 0 || current.revision != expectedRevision) return BrowserRefreshTransition.Rejected.STALE_REVISION
    val record = current.record
    if (!validRecord(record)) return BrowserRefreshTransition.Rejected.INVALID_RECORD
    if (!record.matches(identity)) return BrowserRefreshTransition.Rejected.IDENTITY_CHANGED
    if (!REFRESH_REQUEST_UUID.matches(requestId)) return BrowserRefreshTransition.Rejected.INVALID_REQUEST_ID
    val prepared = record.preparedRefresh
    if (prepared != null) {
        return if (prepared.requestId == requestId) BrowserRefreshTransition.Ready(current, writeRequired = false)
        else BrowserRefreshTransition.Rejected.ALREADY_PREPARED
    }
    if (current.revision == Long.MAX_VALUE) return BrowserRefreshTransition.Rejected.REVISION_EXHAUSTED
    val updated = BrowserSessionRecord(
        ownerId = record.ownerId,
        serverSessionId = record.serverSessionId,
        userId = record.userId,
        displayName = record.displayName,
        accessToken = record.accessToken,
        accessExpiresAt = record.accessExpiresAt,
        refreshToken = record.refreshToken,
        refreshExpiresAt = record.refreshExpiresAt,
        preparedRefresh = BrowserRefreshJournal(record.refreshToken, requestId),
    )
    return BrowserRefreshTransition.Ready(BrowserSessionSnapshot(current.revision + 1, updated), writeRequired = true)
}

/**
 * Accept a rotation only against the exact prepared revision and request. The
 * caller must obtain [verifiedUserId] from an authenticated server response;
 * this pure function cannot verify an identity or make the storage CAS atomic.
 */
fun commitBrowserRefresh(
    current: BrowserSessionSnapshot,
    expectedRevision: Long,
    identity: BrowserSessionIdentity,
    requestId: String,
    tokens: BrowserSessionTokens,
    verifiedUserId: String,
): BrowserRefreshTransition {
    if (expectedRevision < 0 || current.revision != expectedRevision) return BrowserRefreshTransition.Rejected.STALE_REVISION
    val record = current.record
    if (!validRecord(record)) return BrowserRefreshTransition.Rejected.INVALID_RECORD
    if (!record.matches(identity)) return BrowserRefreshTransition.Rejected.IDENTITY_CHANGED
    if (!REFRESH_REQUEST_UUID.matches(requestId)) return BrowserRefreshTransition.Rejected.INVALID_REQUEST_ID
    val prepared = record.preparedRefresh ?: return BrowserRefreshTransition.Rejected.NOT_PREPARED
    if (prepared.requestId != requestId) return BrowserRefreshTransition.Rejected.ALREADY_PREPARED
    if (tokens.sessionId != record.serverSessionId || verifiedUserId != record.userId ||
        tokens.refreshToken == prepared.oldRefreshToken) return BrowserRefreshTransition.Rejected.RESPONSE_MISMATCH
    if (current.revision == Long.MAX_VALUE) return BrowserRefreshTransition.Rejected.REVISION_EXHAUSTED
    val updated = BrowserSessionRecord(
        ownerId = record.ownerId,
        serverSessionId = record.serverSessionId,
        userId = record.userId,
        displayName = record.displayName,
        accessToken = tokens.accessToken,
        accessExpiresAt = tokens.expiresAt,
        refreshToken = tokens.refreshToken,
        refreshExpiresAt = tokens.refreshExpiresAt,
        preparedRefresh = null,
    )
    if (!validRecord(updated)) return BrowserRefreshTransition.Rejected.INVALID_RECORD
    return BrowserRefreshTransition.Ready(BrowserSessionSnapshot(current.revision + 1, updated), writeRequired = true)
}
