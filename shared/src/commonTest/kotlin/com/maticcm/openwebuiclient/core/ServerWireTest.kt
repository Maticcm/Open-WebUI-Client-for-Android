package com.maticcm.openwebuiclient.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.*

class ServerWireTest {
    @Test fun preservePasswordWhitespace() {
        val request = passwordRequest(" user@example.org ", " space ")
        assertEquals("user@example.org", request["email"]?.jsonPrimitive?.content)
        assertEquals(" space ", request["password"]?.jsonPrimitive?.content)
    }

    @Test fun firstValidModelWinsAndCapabilitiesAreStrict() {
        val models = parseChatModels(Json.parseToJsonElement("""
            [null,{"id":2},{"id":" "},{"id":"abc","name":" ",
              "info":{"meta":{"capabilities":{"file_upload":"true","vision":false}}}},
              {"id":"abc","name":"duplicate"}]
        """).jsonArray)
        assertEquals(ChatModel(id = "abc", name = "abc", vision = false), models.single())
    }
}
