package com.maticcm.openwebuiclient.core

import kotlinx.serialization.Serializable

/** A prepared rotation is persisted before its request is sent. */
@Serializable
class BrowserRefreshJournal(val oldRefreshToken: String, val requestId: String)

/**
 * Encrypted by the platform before persistence. These are ordinary classes rather
 * than data classes so generated string representations cannot expose secrets.
 */
@Serializable
class BrowserSessionRecord(
    val ownerId: String,
    val serverSessionId: String,
    val userId: String,
    val displayName: String,
    val accessToken: String,
    val accessExpiresAt: Long,
    val refreshToken: String,
    val refreshExpiresAt: Long,
    val preparedRefresh: BrowserRefreshJournal? = null,
)

private val OWNER_ID = Regex("""[0-9a-f]{64}""")
private val SESSION_UUID = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
private fun validSessionToken(token: String) = token.length in 1..8192 && token.all { it in '!'..'~' }

/** Enforce the same bounds after decrypting as before encrypting. */
fun requireValidBrowserSessionRecord(record: BrowserSessionRecord) {
    val journal = record.preparedRefresh
    require(
        OWNER_ID.matches(record.ownerId) && SESSION_UUID.matches(record.serverSessionId) &&
            record.userId.isNotBlank() && record.userId.length <= 256 &&
            record.userId.none { it.code < 32 || it.code == 127 } &&
            record.displayName.length <= 2048 && '\u0000' !in record.displayName &&
            validSessionToken(record.accessToken) && validSessionToken(record.refreshToken) &&
            record.accessExpiresAt > 0 && record.refreshExpiresAt >= record.accessExpiresAt &&
            (journal == null || (SESSION_UUID.matches(journal.requestId) &&
                validSessionToken(journal.oldRefreshToken) && journal.oldRefreshToken == record.refreshToken)),
    ) { "Invalid browser session record." }
}
