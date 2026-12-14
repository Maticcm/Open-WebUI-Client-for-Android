package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.*

data class PersonalMemory(
    val id: String,
    val content: String,
    val type: String,
    val path: String,
    val updatedAt: Long,
)

/** Transport is scoped to one authenticated account. No memories are cached on disk. */
class MemoryRepository(
    private val request: suspend (path: List<String>, body: JsonObject?, delete: Boolean) -> JsonElement,
) {
    private val base = listOf("api", "v1", "memories")

    suspend fun available(): Boolean {
        val config = request(listOf("api", "config"), null, false) as? JsonObject ?: return false
        if ((config["features"] as? JsonObject)?.get("enable_memories") != JsonPrimitive(true)) return false
        val session = request(listOf("api", "v1", "auths", ""), null, false) as? JsonObject ?: return false
        val permissions = session["permissions"] as? JsonObject
        return when (session["role"]) {
            JsonPrimitive("admin") -> true
            JsonPrimitive("user") -> (permissions?.get("features") as? JsonObject)?.get("memories") == JsonPrimitive(true)
            else -> false
        }
    }

    suspend fun list(): List<PersonalMemory> {
        val entries = request(base + "", null, false) as? JsonArray ?: invalid()
        val ids = mutableSetOf<String>()
        return entries.map { item -> item.memory().also { if (!ids.add(it.id)) invalid() } }
            .sortedByDescending { it.updatedAt }
    }

    suspend fun add(text: String): PersonalMemory {
        val content = text.trim()
        require(content.isNotEmpty())
        // A previous POST may have succeeded even if its acknowledgement was lost.
        if (list().any { it.content == content && it.type == "user" && it.path.isEmpty() }) {
            throw ApiException(409, "This memory is already saved.")
        }
        val payload = buildJsonObject {
            put("content", content)
            put("type", "user")
            put("path", "")
            put("folder_id", JsonNull)
        }
        return request(base + "add", payload, false).memory().also { if (it.content != content) invalid() }
    }

    suspend fun edit(original: PersonalMemory, text: String): PersonalMemory {
        val content = text.trim()
        require(content.isNotEmpty())
        verifyCurrent(original)
        val body = buildJsonObject { put("content", content) }
        return request(base + listOf(original.id, "update"), body, false).memory().also {
            if (it.id != original.id || it.content != content) invalid()
        }
    }

    suspend fun delete(original: PersonalMemory) {
        verifyCurrent(original)
        if (request(base + original.id, null, true) != JsonPrimitive(true)) invalid()
    }

    // Upstream has no conditional writes. Refuse changes already visible on another client.
    private suspend fun verifyCurrent(original: PersonalMemory) {
        if (list().none { it == original }) throw ApiException(409, "Memory changed on the server.")
    }

    private fun JsonElement.memory(): PersonalMemory {
        val row = this as? JsonObject ?: invalid()
        fun text(key: String) = (row[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val id = text("id")?.takeIf { it.matches(Regex("[A-Za-z0-9_-]+")) } ?: invalid()
        return PersonalMemory(id, text("content") ?: invalid(), text("type") ?: "user", text("path").orEmpty(),
            (row["updated_at"] as? JsonPrimitive)?.longOrNull ?: invalid())
    }

    private fun invalid(): Nothing = throw ApiException(null, "Unexpected memory response.")
}
