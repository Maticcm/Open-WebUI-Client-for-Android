package com.maticcm.openwebuiclient.data.local

import com.maticcm.openwebuiclient.core.ServerProfile
import com.maticcm.openwebuiclient.core.InterruptedReply
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PendingAttachment(val id: String, val name: String, val contentType: String, val processing: Boolean = false)

@Serializable
internal data class PendingUserSaveRecord(
    val chatId: String?, val messageId: String, val text: String, val draft: String,
    val modelId: String, val files: List<PendingAttachment>,
) {
    fun owns(editor: UnsentText): Boolean = editor.chatId == chatId && editor.text == draft &&
        editor.files.size == files.size && files.indices.all { files[it].id == editor.files[it].id }
}

/** Separate domain and session binding prevent copying recovery data across accounts. */
internal object PendingUserSaveCipher {
    private val cipher = RecoveryCipher("pending-user-save", 100_000)

    fun encrypt(value: PendingUserSaveRecord, profile: ServerProfile, session: String, key: SecretKey) =
        cipher.encrypt(Json.encodeToString(PendingUserSaveRecord.serializer(), value), profile, session, key)

    fun decrypt(envelope: ByteArray, profile: ServerProfile, session: String, key: SecretKey): PendingUserSaveRecord =
        Json.decodeFromString(PendingUserSaveRecord.serializer(), cipher.decrypt(envelope, profile, session, key)).also {
            require(it.messageId.isNotBlank() && it.modelId.isNotBlank() && it.text.length <= 12_000 && it.draft.length <= 12_000 && it.files.size <= 6)
        }
}

internal object InterruptedReplyCipher {
    private val cipher = RecoveryCipher("interrupted-reply", 8_000_000)

    fun encrypt(value: InterruptedReply, profile: ServerProfile, session: String, key: SecretKey) =
        cipher.encrypt(Json.encodeToString(InterruptedReply.serializer(), value), profile, session, key)

    fun decrypt(envelope: ByteArray, profile: ServerProfile, session: String, key: SecretKey): InterruptedReply =
        Json.decodeFromString(InterruptedReply.serializer(), cipher.decrypt(envelope, profile, session, key))
}

@Serializable
internal data class UnsentText(
    val chatId: String?, val text: String,
    val files: List<PendingAttachment> = emptyList(),
    val modelId: String? = null,
)

internal object UnsentCipher {
    private val cipher = RecoveryCipher("unsent-text", 2_000_000)
    private val serializer = kotlinx.serialization.builtins.ListSerializer(UnsentText.serializer())

    fun encrypt(values: List<UnsentText>, profile: ServerProfile, session: String, key: SecretKey) =
        cipher.encrypt(Json.encodeToString(serializer, values), profile, session, key)

    fun decrypt(bytes: ByteArray, profile: ServerProfile, session: String, key: SecretKey) =
        Json.decodeFromString(serializer, cipher.decrypt(bytes, profile, session, key))
}

private class RecoveryCipher(private val domain: String, private val limit: Int) {
    private companion object {
        const val VERSION: Byte = 1
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
    private fun aad(profile: ServerProfile, session: String) =
        "openwebui.$domain.v1\u0000${profile.id}\u0000${profile.endpoint.baseUrl}\u0000$session".encodeToByteArray()

    fun encrypt(value: String, profile: ServerProfile, session: String, key: SecretKey): ByteArray {
        require(session.isNotBlank())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD(aad(profile, session))
        val bytes = value.encodeToByteArray()
        require(bytes.size <= limit - 29)
        return try { byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(bytes) } finally { bytes.fill(0) }
    }

    fun decrypt(envelope: ByteArray, profile: ServerProfile, session: String, key: SecretKey): String {
        require(session.isNotBlank() && envelope.size in 29..limit && envelope[0] == VERSION)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, envelope, 1, IV_BYTES))
        cipher.updateAAD(aad(profile, session))
        val bytes = cipher.doFinal(envelope, 1 + IV_BYTES, envelope.size - 1 - IV_BYTES)
        return try {
            bytes.decodeToString()
        } finally { bytes.fill(0) }
    }
}
