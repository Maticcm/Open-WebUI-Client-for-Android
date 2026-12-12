package com.maticcm.openwebuiclient.data.local

import com.maticcm.openwebuiclient.core.Account
import com.maticcm.openwebuiclient.core.ServerProfile
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal object SessionCipher {
    private const val VERSION: Byte = 1
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    @Serializable
    private class SessionPayload(val token: String, val displayName: String)

    fun encrypt(account: Account, profile: ServerProfile, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD(additionalData(profile))
        val payload = Json.encodeToString(SessionPayload(account.token, account.displayName)).encodeToByteArray()
        return try {
            byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(payload)
        } finally {
            payload.fill(0)
        }
    }

    fun decrypt(envelope: ByteArray, profile: ServerProfile, key: SecretKey): Account {
        require(envelope.size >= 1 + IV_BYTES + TAG_BITS / 8 && envelope[0] == VERSION)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, envelope, 1, IV_BYTES))
        cipher.updateAAD(additionalData(profile))
        val plaintext = cipher.doFinal(envelope, 1 + IV_BYTES, envelope.size - 1 - IV_BYTES)
        return try {
            val payload = Json.decodeFromString<SessionPayload>(plaintext.decodeToString())
            Account(payload.token, payload.displayName)
        } finally {
            plaintext.fill(0)
        }
    }

    private fun additionalData(profile: ServerProfile): ByteArray =
        "openwebui.session.v1\u0000${profile.id}\u0000${profile.endpoint.baseUrl}".encodeToByteArray()
}
