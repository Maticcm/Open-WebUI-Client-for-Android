package com.maticcm.openwebuiclient.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class ChatSharingTest {
    private var grants = JsonArray(emptyList())
    private var key = "snapshot"
    private var role = "admin"
    private var owner = "owner"
    private var writes = 0
    private val service = ChatSharing(ServerEndpoint("https://example.test/owui/")) { path, body, delete ->
        if (body != null || delete) writes++
        when (path.joinToString("/")) {
            "api/v1/auths/" -> buildJsonObject { put("role", role); put("id", "owner") }
            "api/v1/chats/chat" -> buildJsonObject { put("id", "chat"); put("user_id", owner); put("share_id", key) }
            "api/v1/chats/shared/chat/access" -> grants
            "api/v1/chats/shared/chat/access/update" -> {
                grants = checkNotNull(body?.get("access_grants")).jsonArray
                buildJsonObject {}
            }
            else -> error("Unexpected sharing operation")
        }
    }

    @Test fun restrictedByDefaultAndOpenAccessRequiresExplicitChoice() = runTest {
        val link = service.read("chat")
        assertEquals("https://example.test/owui/s/snapshot", link.link)
        assertEquals(LinkAudience.RESTRICTED, link.audience)
        assertEquals(0, writes)
        val open = service.access(link, LinkAudience.ANYONE)
        assertEquals(LinkAudience.ANYONE, open.audience)
        assertEquals(Json.parseToJsonElement("""[{"principal_type":"anyone","principal_id":"*","permission":"read"}]"""), grants)
        assertEquals(link, service.access(open, LinkAudience.RESTRICTED))
    }

    @Test fun customAndConcurrentGrantsAreNeverOverwritten() = runTest {
        val before = service.read("chat")
        grants = Json.parseToJsonElement("""[{"principal_type":"group","principal_id":"team","permission":"read"}]""").jsonArray
        assertFailsWith<ApiException> { service.access(before, LinkAudience.MEMBERS) }
        val custom = service.read("chat")
        assertEquals(LinkAudience.CUSTOM, custom.audience)
        assertTrue(custom.choices.isEmpty())
        assertFailsWith<ApiException> { service.access(custom, LinkAudience.RESTRICTED) }
        assertFailsWith<ApiException> { service.revoke(before) }
        assertEquals(0, writes)
    }

    @Test fun unsafeIdsAndNonOwnersCannotPublish() = runTest {
        key = "../other?x"
        assertFailsWith<ApiException> { service.read("chat") }
        key = "ok"
        owner = "other"
        assertFailsWith<ApiException> { service.read("chat") }
        owner = "owner"
        role = "user"
        val denied = service.read("chat")
        assertFalse(denied.canPublish)
        assertFailsWith<ApiException> { service.publish(denied) }
        assertEquals(0, writes)
    }
}
