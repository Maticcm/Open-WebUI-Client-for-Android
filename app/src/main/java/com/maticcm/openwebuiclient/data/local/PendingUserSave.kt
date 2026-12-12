package com.maticcm.openwebuiclient.data.local

import com.maticcm.openwebuiclient.core.ServerProfile
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PendingAttachment(val id: String, val name: String, val contentType: String)

@Serializable
internal data class PendingUserSaveRecord(
    val chatId: String?, val messageId: String, val text: String, val draft: String,
    val modelId: String, val files: List<PendingAttachment>,
)

/** Separate domain and session binding prevent copying recovery data across accounts. */
internal object PendingUserSaveCipher {
    private const val VERSION: Byte = 1
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private fun aad(profile: ServerProfile, session: String) =
        "openwebui.pending-user-save.v1\u0000${profile.id}\u0000${profile.endpoint.baseUrl}\u0000$session".encodeToByteArray()

    fun encrypt(value: PendingUserSaveRecord, profile: ServerProfile, session: String, key: SecretKey): ByteArray {
        require(session.isNotBlank())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD(aad(profile, session))
        val bytes = Json.encodeToString(PendingUserSaveRecord.serializer(), value).encodeToByteArray()
        return try { byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(bytes) } finally { bytes.fill(0) }
    }

    fun decrypt(envelope: ByteArray, profile: ServerProfile, session: String, key: SecretKey): PendingUserSaveRecord {
        require(session.isNotBlank() && envelope.size in 29..100_000 && envelope[0] == VERSION)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, envelope, 1, IV_BYTES))
        cipher.updateAAD(aad(profile, session))
        val bytes = cipher.doFinal(envelope, 1 + IV_BYTES, envelope.size - 1 - IV_BYTES)
        return try {
            Json.decodeFromString(PendingUserSaveRecord.serializer(), bytes.decodeToString()).also {
                require(it.messageId.isNotBlank() && it.modelId.isNotBlank() && it.text.length <= 12_000 && it.draft.length <= 12_000 && it.files.size <= 6)
            }
        } finally { bytes.fill(0) }
    }
}
