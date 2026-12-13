package com.maticcm.openwebuiclient.data.local

import com.maticcm.openwebuiclient.core.BrowserSessionRecord
import com.maticcm.openwebuiclient.core.ServerProfile
import com.maticcm.openwebuiclient.core.requireValidBrowserSessionRecord
import com.maticcm.openwebuiclient.core.BrowserSessionSnapshot
import kotlinx.serialization.Serializable
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Isolated browser-session envelope; existing password-session data is untouched. */
internal object BrowserSessionCipher {
    private const val VERSION: Byte = 1
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val MAX_ENVELOPE_BYTES = 100_000

    @Serializable
    private class Payload(val revision: Long, val record: BrowserSessionRecord)

    fun encrypt(record: BrowserSessionRecord, profile: ServerProfile, key: SecretKey) =
        encryptSnapshot(BrowserSessionSnapshot(0, record), profile, key)

    fun encryptSnapshot(snapshot: BrowserSessionSnapshot, profile: ServerProfile, key: SecretKey): ByteArray {
        require(snapshot.revision >= 0)
        val record = snapshot.record
        requireValidBrowserSessionRecord(record)
        val aad = additionalData(profile)
        val payload = Json.encodeToString(Payload.serializer(), Payload(snapshot.revision, record)).encodeToByteArray()
        try {
            require(payload.size <= MAX_ENVELOPE_BYTES - 1 - IV_BYTES - TAG_BITS / 8) { "Browser session record is too large." }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            check(cipher.iv.size == IV_BYTES)
            cipher.updateAAD(aad)
            return byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(payload)
        } finally {
            payload.fill(0)
        }
    }

    fun decrypt(envelope: ByteArray, profile: ServerProfile, key: SecretKey) =
        decryptSnapshot(envelope, profile, key).record

    fun decryptSnapshot(envelope: ByteArray, profile: ServerProfile, key: SecretKey): BrowserSessionSnapshot {
        require(envelope.size in (1 + IV_BYTES + TAG_BITS / 8)..MAX_ENVELOPE_BYTES && envelope[0] == VERSION) {
            "Invalid browser session envelope."
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, envelope, 1, IV_BYTES))
        cipher.updateAAD(additionalData(profile))
        val payload = cipher.doFinal(envelope, 1 + IV_BYTES, envelope.size - 1 - IV_BYTES)
        try {
            val record = try {
                Json.decodeFromString(Payload.serializer(), payload.decodeToString())
            } catch (_: SerializationException) {
                // Decoder exceptions may contain a snippet of the decrypted JSON.
                throw IllegalArgumentException("Invalid browser session envelope.")
            }
            require(record.revision >= 0)
            requireValidBrowserSessionRecord(record.record)
            return BrowserSessionSnapshot(record.revision, record.record)
        } finally {
            payload.fill(0)
        }
    }

    private fun additionalData(profile: ServerProfile): ByteArray {
        require(profile.id.isNotBlank() && profile.id.length <= 256 && '\u0000' !in profile.id &&
            profile.endpoint.baseUrl.isNotBlank() && profile.endpoint.baseUrl.length <= 2048 &&
            '\u0000' !in profile.endpoint.baseUrl) { "Invalid server profile." }
        return "openwebui.browser-session.v1\u0000${profile.id}\u0000${profile.endpoint.baseUrl}\u0000${profile.endpoint.allowInsecure}"
            .encodeToByteArray()
    }
}
