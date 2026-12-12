package com.maticcm.openwebuiclient.data.local

import com.maticcm.openwebuiclient.core.Account
import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.ServerProfile
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientSecurityTest {
    @Test
    fun serverAddressPreservesProxyPrefixAndNormalizesOrigin() {
        assertEquals(ServerEndpoint("https://example.test/workspace"),
            ServerAddress.parse("https://EXAMPLE.test:443/workspace/", false))
        assertEquals(ServerEndpoint("https://[fd00::1]:8443"),
            ServerAddress.parse("[fd00::1]:8443", false))
    }

    @Test
    fun rejectsAmbiguousAndCredentialBearingAddresses() {
        for (address in listOf(
            "https://a@example.test", "https://example.test?q=1", "https://example.test#fragment",
            "https://example.test/a/%2e%2e/b", "https://example.test/a%2Fb", "file:///etc/hosts",
        )) {
            assertThrows(address, IllegalArgumentException::class.java) { ServerAddress.parse(address, true) }
        }
    }

    @Test
    fun legacyHttpIsPreservedWithoutGrantingConsent() {
        val imported = requireNotNull(legacyProfile("http://example.test:8080/"))
        assertEquals("http://example.test:8080", imported.endpoint.baseUrl)
        assertFalse(imported.endpoint.allowInsecure)
        assertThrows(IllegalArgumentException::class.java) { ServerAddress.parse(imported.endpoint.baseUrl, false) }
        assertTrue(ServerAddress.parse(imported.endpoint.baseUrl, true).allowInsecure)
        assertNull(legacyProfile("https://user:pass@example.test"))
    }

    @Test
    fun encryptedSessionAuthenticatesItsProfileAndEndpoint() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val profile = ServerProfile("original", "Lab", ServerEndpoint("https://example.test"))
        val account = Account("synthetic-session", "Synthetic")
        val envelope = SessionCipher.encrypt(account, profile, key)
        assertEquals(account.token, SessionCipher.decrypt(envelope, profile, key).token)
        assertEquals(account.displayName, SessionCipher.decrypt(envelope, profile, key).displayName)
        assertThrows(AEADBadTagException::class.java) {
            SessionCipher.decrypt(envelope, profile.copy(id = "different"), key)
        }
        assertThrows(AEADBadTagException::class.java) {
            SessionCipher.decrypt(envelope, profile.copy(endpoint = ServerEndpoint("https://other.test")), key)
        }
        assertThrows(AEADBadTagException::class.java) {
            val modified = envelope.copyOf().apply { this[lastIndex] = (last().toInt() xor 1).toByte() }
            SessionCipher.decrypt(modified, profile, key)
        }
    }
    @Test
    fun pendingRecoveryIsEncryptedAndBoundToTheProfileAndSavedSession() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val profile = ServerProfile("one", "Lab", ServerEndpoint("https://example.test"))
        val pending = PendingUserSaveRecord("chat", "message", "Private draft", "  Private draft  ", "model", listOf(PendingAttachment("file", "notes.txt", "text/plain")))
        val envelope = PendingUserSaveCipher.encrypt(pending, profile, "session-a", key)
        assertFalse(envelope.decodeToString().contains("Private draft"))
        assertEquals(pending, PendingUserSaveCipher.decrypt(envelope, profile, "session-a", key))
        assertThrows(AEADBadTagException::class.java) { PendingUserSaveCipher.decrypt(envelope, profile, "session-b", key) }
        assertThrows(AEADBadTagException::class.java) { PendingUserSaveCipher.decrypt(envelope, profile.copy(id = "other"), "session-a", key) }
        assertThrows(AEADBadTagException::class.java) { PendingUserSaveCipher.decrypt(envelope, profile.copy(endpoint = ServerEndpoint("https://other.test")), "session-a", key) }
        assertThrows(AEADBadTagException::class.java) {
            PendingUserSaveCipher.decrypt(envelope.copyOf().apply { this[lastIndex] = (last().toInt() xor 1).toByte() }, profile, "session-a", key)
        }
    }
}
