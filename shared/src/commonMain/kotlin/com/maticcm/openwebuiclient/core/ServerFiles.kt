package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.*

data class ServerFile(val attachment: ChatAttachment, val bytes: Long?, val failed: Boolean) {
    val id get() = attachment.id
    val name get() = attachment.name
}

class ServerFiles(
    private val transfer: (suspend (List<String>, (ByteArray, Int) -> Unit) -> Unit)? = null,
    private val request: suspend (List<String>, Map<String, String>, JsonObject?, Boolean) -> JsonElement,
) {
    val canDownload get() = transfer != null

    suspend fun download(file: ServerFile, write: (ByteArray, Int) -> Unit) {
        var received = 0L
        checkNotNull(transfer)(path(file.id) + "content") { bytes, length ->
            require(length in 1..bytes.size)
            received += length
            check(file.bytes == null || received <= file.bytes)
            write(bytes, length)
        }
        check(file.bytes == null || received == file.bytes)
    }

    private val base = listOf("api", "v1", "files")
    private fun path(id: String): List<String> {
        require(id.matches(Regex("[a-zA-Z0-9_-]{1,128}")))
        return base + id
    }

    suspend fun search(term: String, offset: Int): List<ServerFile> {
        require(offset >= 0)
        val pattern = term.trim().let { if (it.isEmpty()) "*" else "*$it*" }
        val response = request(base + listOf("user", "search"), mapOf(
            "filename" to pattern, "content" to "false", "skip" to offset.toString(), "limit" to PAGE.toString()
        ), null, false)
        return response.jsonArray.map { parse(it.jsonObject) }
    }

    suspend fun detail(id: String): ServerFile {
        val result = parse(request(path(id), emptyMap(), null, false).jsonObject)
        check(result.id == id)
        return result
    }

    private fun parse(row: JsonObject): ServerFile {
        val id = row.getValue("id").jsonPrimitive.contentOrNull ?: error("Missing file ID")
        path(id)
        val name = row.getValue("filename").jsonPrimitive.contentOrNull ?: error("Missing filename")
        val meta = row["meta"] as? JsonObject
        val type = (meta?.get("content_type") as? JsonPrimitive)?.contentOrNull ?: "application/octet-stream"
        val status = (row["data"] as? JsonObject)?.get("status")?.jsonPrimitive?.contentOrNull
        return ServerFile(ChatAttachment(id, name, type, status == "pending" || status == "processing"),
            meta?.get("size")?.jsonPrimitive?.longOrNull, status == "failed")
    }

    suspend fun text(id: String): String = request(path(id) + listOf("data", "content"), emptyMap(), null, false)
        .jsonObject["content"]?.jsonPrimitive?.contentOrNull.orEmpty()

    suspend fun rename(id: String, name: String) {
        require(validName(name))
        val response = request(path(id) + "rename", emptyMap(),
            buildJsonObject { put("filename", name.trim()) }, false).jsonObject
        check(response["id"]?.jsonPrimitive?.content == id && response["filename"]?.jsonPrimitive?.content == name.trim())
    }

    suspend fun delete(id: String) {
        val result = request(path(id), emptyMap(), null, true)
        check(result.jsonObject["message"] == JsonPrimitive("File deleted successfully"))
    }

    companion object {
        const val PAGE = 50
        fun validName(name: String) = name.trim().let { value ->
            value.length in 1..255 && value != "." && value != ".." &&
                value.none { it.isISOControl() || it == '/' || it == '\\' }
        }
    }
}

fun ClientState.canReuse(file: ServerFile): Boolean = canAttachFiles && !pendingUserSave && !isBusy &&
    !file.failed && !file.attachment.processing && draftAttachments.size < MaxDraftAttachments &&
    draftAttachments.none { it.id == file.id } &&
    (!file.attachment.contentType.startsWith("image/") || (file.attachment.isImage && canAttachImages))

/** Keep each paragraph layout bounded, preferring line breaks and preserving UTF-16 pairs. */
fun previewSections(content: String): List<String> = buildList {
    var start = 0
    while (start < content.length) {
        var end = minOf(start + 2048, content.length)
        if (end < content.length) {
            val line = (end - 1 downTo start + 1024).firstOrNull { content[it] == '\n' }
            if (line != null) end = line + 1
            else if (content[end - 1].isHighSurrogate()) end--
        }
        add(content.substring(start, end))
        start = end
    }
}
