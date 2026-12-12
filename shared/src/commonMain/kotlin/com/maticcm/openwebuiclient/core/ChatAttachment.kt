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
