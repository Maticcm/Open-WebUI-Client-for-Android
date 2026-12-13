package com.maticcm.openwebuiclient.core

data class ChatAttachment(val id: String, val name: String, val contentType: String) {
    val isImage: Boolean get() = contentType in RasterImageTypes
}

class AttachmentInput(val name: String, val contentType: String, val bytes: ByteArray)

fun interface AttachmentSource {
    suspend fun read(): AttachmentInput
    fun dispose() {}
}

enum class AttachmentStage { UPLOADING, PROCESSING }

data class AttachmentProgress(val name: String, val stage: AttachmentStage)

private val RasterImageTypes = setOf(
    "image/png", "image/jpeg", "image/webp", "image/gif", "image/bmp", "image/tiff",
    "image/heic", "image/heif", "image/avif",
)

fun isRasterAttachmentType(type: String) = type in RasterImageTypes

const val MaxDraftAttachments = 6
const val MaxAttachmentBytes = 16 * 1024 * 1024

fun ClientState.canAttachRecording(): Boolean =
    destination == Destination.CHAT && activeProfile != null && captureSessionId != null &&
        canAttachFiles && !pendingUserSave && !staleConversation && !isBusy && !isStreaming &&
        !restoringSession && !isSending && attachmentProgress == null && draftAttachments.size < MaxDraftAttachments

/** Raw PCM stays in memory until the existing attachment pipeline encodes it for upload. */
class RecordedAudioSource(frames: List<ByteArray>) : AttachmentSource {
    private val samples = frames.toMutableList()

    override suspend fun read(): AttachmentInput {
        if (samples.isEmpty()) throw ApiException(null, "No audio was recorded.")
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            AttachmentInput("Recording.wav", "audio/wav", waveFile(samples))
        }
    }

    override fun dispose() {
        samples.clear()
    }
}
