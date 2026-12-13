package com.maticcm.openwebuiclient.data.local

import com.maticcm.openwebuiclient.core.BrowserRefreshJournal
import com.maticcm.openwebuiclient.core.BrowserSessionRecord
import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.ServerProfile
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserSessionCipherTest {
    private val profile = ServerProfile("profile-1", "Lab", ServerEndpoint("https://example.test/prefix"))
    private val owner = "a".repeat(64)
    private val sessionId = "12345678-1234-1234-1234-123456789abc"
    private val requestId = "abcdef01-2345-6789-abcd-ef0123456789"
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun record(
        ownerId: String = owner,
        session: String = sessionId,
        userId: String = "user-123",
        displayName: String = "Živa",
        access: String = "private-access-token",
        accessExpiry: Long = 1_700_000_000L,
        refresh: String = "private-refresh-token",
        refreshExpiry: Long = 1_700_001_000L,
        journal: BrowserRefreshJournal? = null,
    ) = BrowserSessionRecord(ownerId, session, userId, displayName, access, accessExpiry, refresh, refreshExpiry, journal)

    @Test fun roundTripRetainsStableOwnerAndPreparedRotationWithoutPrintingSecrets() {
        val journal = BrowserRefreshJournal("private-refresh-token", requestId)
        val value = record(journal = journal)
        val encrypted = BrowserSessionCipher.encrypt(value, profile, key)
        val second = BrowserSessionCipher.encrypt(value, profile, key)
        assertFalse(encrypted.contentEquals(second))
        assertFalse(encrypted.decodeToString().contains("private-refresh-token"))
        assertFalse(value.toString().contains("private-access-token"))
        assertFalse(journal.toString().contains("private-refresh-token"))
        val actual = BrowserSessionCipher.decrypt(encrypted, profile, key)
        assertEquals(owner, actual.ownerId)
        assertEquals(sessionId, actual.serverSessionId)
        assertEquals("user-123", actual.userId)
        assertEquals("Živa", actual.displayName)
        assertEquals("private-access-token", actual.accessToken)
        assertEquals(1_700_000_000L, actual.accessExpiresAt)
        assertEquals("private-refresh-token", actual.refreshToken)
        assertEquals(1_700_001_000L, actual.refreshExpiresAt)
        assertEquals("private-refresh-token", actual.preparedRefresh?.oldRefreshToken)
        assertEquals(requestId, actual.preparedRefresh?.requestId)
        assertNull(BrowserSessionCipher.decrypt(BrowserSessionCipher.encrypt(record(), profile, key), profile, key).preparedRefresh)
    }

    @Test fun ciphertextIsBoundToProfileEndpointAndHttpConsent() {
        val encrypted = BrowserSessionCipher.encrypt(record(), profile, key)
        assertThrows(AEADBadTagException::class.java) {
            BrowserSessionCipher.decrypt(encrypted, profile.copy(id = "other"), key)
        }
        assertThrows(AEADBadTagException::class.java) {
            BrowserSessionCipher.decrypt(encrypted, profile.copy(endpoint = ServerEndpoint("https://example.test/other")), key)
        }
        assertThrows(AEADBadTagException::class.java) {
            BrowserSessionCipher.decrypt(encrypted, profile.copy(endpoint = profile.endpoint.copy(allowInsecure = true)), key)
        }
        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertThrows(AEADBadTagException::class.java) { BrowserSessionCipher.decrypt(encrypted, profile, otherKey) }
        assertThrows(AEADBadTagException::class.java) {
            BrowserSessionCipher.decrypt(encrypted.copyOf().apply { this[lastIndex] = (last().toInt() xor 1).toByte() }, profile, key)
        }
        assertEquals("user-123", BrowserSessionCipher.decrypt(encrypted, profile.copy(name = "Renamed"), key).userId)
    }

    @Test fun invalidRecordsAreRejectedWithoutLeakingValues() {
        val invalid = listOf(
            record(ownerId = "not-a-stable-owner"), record(session = "bad-session"),
            record(userId = " "), record(userId = "user\u0000other"), record(displayName = "x".repeat(2049)),
            record(access = ""), record(access = "x".repeat(8193)), record(refresh = "has whitespace"),
            record(accessExpiry = 0), record(refreshExpiry = 1),
            record(journal = BrowserRefreshJournal("private-refresh-token", "bad-request-id")),
            record(journal = BrowserRefreshJournal("different-private-token", requestId)),
        )
        invalid.forEach { value ->
            val error = assertThrows(IllegalArgumentException::class.java) { BrowserSessionCipher.encrypt(value, profile, key) }
            assertFalse(error.message.orEmpty().contains("private"))
        }
    }

    @Test fun malformedOrOversizedEnvelopesFailClosed() {
        assertThrows(IllegalArgumentException::class.java) { BrowserSessionCipher.decrypt(byteArrayOf(), profile, key) }
        assertThrows(IllegalArgumentException::class.java) { BrowserSessionCipher.decrypt(ByteArray(100_001), profile, key) }
        val encrypted = BrowserSessionCipher.encrypt(record(), profile, key)
        assertThrows(IllegalArgumentException::class.java) {
            BrowserSessionCipher.decrypt(encrypted.copyOf().apply { this[0] = 2 }, profile, key)
        }
        val malformed = assertThrows(IllegalArgumentException::class.java) {
            BrowserSessionCipher.decrypt(authenticatedPayload("""{"accessToken":"private-secret"}"""), profile, key)
        }
        assertFalse(malformed.message.orEmpty().contains("private-secret"))
        val invalid = """{"ownerId":"bad","serverSessionId":"$sessionId","userId":"user","displayName":"Name","accessToken":"access","accessExpiresAt":1,"refreshToken":"refresh","refreshExpiresAt":2}"""
        assertThrows(IllegalArgumentException::class.java) { BrowserSessionCipher.decrypt(authenticatedPayload(invalid), profile, key) }
        assertTrue(encrypted.size < 100_000)
    }

    // Generate authenticated but invalid payloads to exercise post-decryption validation.
    private fun authenticatedPayload(value: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD("openwebui.browser-session.v1\u0000${profile.id}\u0000${profile.endpoint.baseUrl}\u0000${profile.endpoint.allowInsecure}".encodeToByteArray())
        return byteArrayOf(1) + cipher.iv + cipher.doFinal(value.encodeToByteArray())
    }
}
