package com.maticcm.openwebuiclient.core

enum class OutputMedia { IMAGE, VIDEO }

data class ChatAttachment(
    val id: String, val name: String, val contentType: String,
    val processing: Boolean = false, val outputMedia: OutputMedia? = null,
) {
    val isImage: Boolean get() = contentType in RasterImageTypes
}

class AttachmentInput(val name: String, val contentType: String, val bytes: ByteArray)

fun interface AttachmentSource {
    suspend fun read(): AttachmentInput
    fun dispose() {}
}

enum class AttachmentStage { UPLOADING, PROCESSING }

data class AttachmentProgress(val name: String, val stage: AttachmentStage, val fileId: String? = null)

class AttachmentProcessingFailed : ApiException(null, "The server could not process this file.")

/** Check the upload receipt first, then each response including the last allowed poll. */
suspend fun awaitAttachmentProcessing(initial: String?, poll: suspend () -> String?) {
    var status = initial
    for (attempt in 0..60) {
        when (status) {
            "completed" -> return
            "failed" -> throw AttachmentProcessingFailed()
            "not_found" -> throw ApiException(404, "This file is no longer available.")
        }
        if (attempt == 60) break
        kotlinx.coroutines.delay(1_000)
        status = poll()
    }
    throw ApiException(null, "The file is still processing on the server.")
}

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

/** One failed microphone upload. Never persist PCM or expose it in the UI state. */
class RecordingRetry(val upload: ClientAction.AttachFiles, private val generation: Long) {
    fun matches(state: ClientState): Boolean =
        state.destination == Destination.CHAT && state.sessionGeneration == generation &&
            upload.profileId == state.activeProfile?.id && upload.captureSessionId != null &&
            upload.captureSessionId == state.captureSessionId && upload.captureChatId == state.conversation?.id

    fun dispose() = upload.sources.forEach { it.dispose() }
}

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
