package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.*

enum class LinkAudience { RESTRICTED, MEMBERS, ANYONE, CUSTOM }

data class ChatLink(
    val chatId: String,
    val link: String?,
    val audience: LinkAudience,
    val choices: Set<LinkAudience>,
    val revision: Long?,
    val canPublish: Boolean,
    internal val grants: JsonArray,
)

/** Only the server creates snapshots. Never send message bodies or credentials in a share URL. */
class ChatSharing(private val server: ServerEndpoint, private val transport: ConversationTransport) {
    private val chats = listOf("api", "v1", "chats")
    private fun invalid(): Nothing = throw ApiException(null, "Could not verify sharing settings.")
    private fun changed(): Nothing = throw ApiException(409, "Sharing or chat details changed. Refresh and review.")
    private fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun String.id() = takeIf { it.matches(Regex("[a-zA-Z0-9_-]+")) } ?: invalid()

    suspend fun read(chatId: String): ChatLink {
        val id = chatId.id()
        val user = transport.exchange(listOf("api", "v1", "auths", ""), null, false) as? JsonObject ?: invalid()
        val admin = user.text("role") == "admin"
        if (!admin && user.text("role") != "user") throw ApiException(403, "Sharing unavailable.")
        val permissions = user["permissions"] as? JsonObject
        val sharing = permissions?.get("sharing") as? JsonObject
        val publish = admin || (permissions?.get("chat") as? JsonObject)?.get("share") == JsonPrimitive(true)
        val chat = transport.exchange(chats + id, null, false) as? JsonObject ?: invalid()
        if (chat.text("id") != id || user.text("id").isNullOrBlank() || chat.text("user_id") != user.text("id"))
            throw ApiException(403, "Only the owner can manage this link.")
        val key = when (chat["share_id"]) {
            null, JsonNull -> null
            else -> chat.text("share_id")?.id() ?: invalid()
        }
        val grants = transport.exchange(chats + listOf("shared", id, "access"), null, false) as? JsonArray ?: invalid()
        val grant = grants.singleOrNull() as? JsonObject
        val audience = when {
            grants.isEmpty() -> LinkAudience.RESTRICTED
            grant?.text("principal_id") != "*" || grant.text("permission") != "read" -> LinkAudience.CUSTOM
            grant.text("principal_type") == "user" -> LinkAudience.MEMBERS
            grant.text("principal_type") == "anyone" -> LinkAudience.ANYONE
            else -> LinkAudience.CUSTOM
        }
        val choices = buildSet {
            if (publish && audience != LinkAudience.CUSTOM) {
                add(LinkAudience.RESTRICTED)
                if (admin || sharing?.get("public_chats") == JsonPrimitive(true)) add(LinkAudience.MEMBERS)
                if (admin || sharing?.get("open_chats") == JsonPrimitive(true)) add(LinkAudience.ANYONE)
            }
        }
        return ChatLink(id, key?.let { server.baseUrl.trimEnd('/') + "/s/" + it }, audience, choices,
            chat.chatSummary().updatedAt, publish, grants)
    }

    private suspend fun verify(expected: ChatLink) {
        if (read(expected.chatId) != expected) changed()
    }

    suspend fun open(expected: ChatLink, normalizeCitation: (String) -> String?): Conversation {
        verify(expected)
        val key = expected.link?.substringAfterLast('/')?.id() ?: changed()
        val snapshot = transport.exchange(chats + listOf("share", key), null, false) as? JsonObject ?: invalid()
        if (snapshot.text("id") != expected.chatId && snapshot.text("id") != key) changed()
        return snapshot.readConversationGraph(normalizeCitation)
    }

    suspend fun publish(expected: ChatLink): ChatLink {
        verify(expected)
        if (!expected.canPublish || (expected.link == null && expected.grants.isNotEmpty())) changed()
        val result = transport.exchange(chats + listOf(expected.chatId, "share"), buildJsonObject {}, false)
            as? JsonObject ?: invalid()
        val key = result.text("share_id")?.id() ?: invalid()
        return read(expected.chatId).also {
            if (it.link?.endsWith("/s/$key") != true || it.grants != expected.grants) changed()
        }
    }

    suspend fun access(expected: ChatLink, target: LinkAudience): ChatLink {
        verify(expected)
        if (expected.link == null || target !in expected.choices) changed()
        val payload = buildJsonObject {
            putJsonArray("access_grants") {
                if (target != LinkAudience.RESTRICTED) addJsonObject {
                    put("principal_type", if (target == LinkAudience.MEMBERS) "user" else "anyone")
                    put("principal_id", "*")
                    put("permission", "read")
                }
            }
        }
        transport.exchange(chats + listOf("shared", expected.chatId, "access", "update"), payload, false)
        return read(expected.chatId).also { if (it.link != expected.link || it.audience != target) changed() }
    }

    suspend fun revoke(expected: ChatLink): ChatLink {
        verify(expected)
        if (expected.link == null) changed()
        if (transport.exchange(chats + listOf(expected.chatId, "share"), null, true) != JsonPrimitive(true)) invalid()
        return read(expected.chatId).also { if (it.link != null || it.grants.isNotEmpty()) changed() }
    }
}
