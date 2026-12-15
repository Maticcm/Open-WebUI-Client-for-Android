package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

enum class ServerCapability(internal val wireKey: String) {
    Folders("enable_folders"),
    Channels("enable_channels"),
    Notes("enable_notes"),
    Tools("enable_tools"),
    WebSearch("enable_web_search"),
    Images("enable_image_generation"),
    Video("enable_video_generation"),
    Memory("enable_memories"),
    ApiKeys("enable_api_keys"),
}

data class ServerInformation(
    val name: String,
    val version: String,
    val capabilities: Map<ServerCapability, Boolean>,
    val updateCheckEnabled: Boolean,
)

data class ServerReleaseEntry(val title: String?, val content: String)
data class ServerReleaseSection(val name: String, val entries: List<ServerReleaseEntry>)
data class ServerReleaseNotes(
    val version: String,
    val date: String?,
    val sections: List<ServerReleaseSection>,
)

data class ServerVersionUpdate(val current: String, val latest: String?)

/** The transport is bound to the selected server and active authenticated session. */
class ServerInformationRepository(private val authenticatedGet: suspend (List<String>) -> JsonObject) {
    suspend fun load(): ServerInformation {
        // /api/config can silently return public config for a revoked session.
        val session = authenticatedGet(listOf("api", "v1", "auths", ""))
        if (session["id"].text().isNullOrBlank()) {
            throw ApiException(401, "Please sign in again.")
        }
        val config = authenticatedGet(listOf("api", "config"))
        val reportedVersion = config["version"].version()
        val version = try {
            authenticatedGet(listOf("api", "version"))["version"].version()
        } catch (error: ApiException) {
            if (error.status !in listOf(404, 405, 501) || reportedVersion == null) throw error
            null
        } ?: reportedVersion ?: throw ApiException(null, "The server did not report its version.")

        val features = config["features"] as? JsonObject
        return ServerInformation(
            name = config["name"].text(120) ?: "Open WebUI",
            version = version,
            capabilities = ServerCapability.entries.mapNotNull { item ->
                features?.get(item.wireKey).flag()?.let { item to it }
            }.toMap(),
            updateCheckEnabled = features?.get("enable_version_update_check").flag() == true,
        )
    }

    suspend fun releaseNotes(): List<ServerReleaseNotes> =
        authenticatedGet(listOf("api", "changelog")).entries.take(5).mapNotNull { (key, value) ->
            val version = JsonPrimitive(key).version() ?: return@mapNotNull null
            val release = value as? JsonObject ?: return@mapNotNull null
            val sections = release.entries.mapNotNull section@{ (heading, children) ->
                val items = children as? JsonArray ?: return@section null
                val name = JsonPrimitive(heading).text(64) ?: return@section null
                val entries = items.take(80).mapNotNull entry@{ item ->
                    val entry = item as? JsonObject ?: return@entry null
                    val content = entry["content"].text(2_000) ?: return@entry null
                    // The server provides plain text alongside raw HTML. Only use the text.
                    ServerReleaseEntry(entry["title"].text(160), content)
                }
                if (entries.isEmpty()) null else ServerReleaseSection(name, entries)
            }
            if (sections.isEmpty()) null else ServerReleaseNotes(version, release["date"].text(40), sections)
        }

    suspend fun checkForUpdates(): ServerVersionUpdate {
        val response = authenticatedGet(listOf("api", "version", "updates"))
        val current = response["current"].version()
            ?: throw ApiException(null, "The server did not report its version.")
        return ServerVersionUpdate(current, response["latest"].version())
    }

    private fun JsonElement?.text(limit: Int = 256): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?.take(limit + 1)?.filter { !it.isISOControl() || it == '\n' }
            ?.trim()?.take(limit)?.takeIf(String::isNotBlank)

    private fun JsonElement?.flag(): Boolean? =
        (this as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

    private fun JsonElement?.version(): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString && it.content.length <= 80 }
            ?.content?.trim()?.takeIf(VERSION::matches)

    private companion object {
        val VERSION = Regex("""[vV]?[0-9]+(?:\.[0-9]+)+(?:[A-Za-z+-][A-Za-z0-9.+_-]*)?""")
    }
}
