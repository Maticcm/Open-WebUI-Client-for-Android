import com.maticcm.openwebuiclient.core.*
import kotlinx.serialization.json.Json
import platform.Foundation.NSUUID
import kotlin.test.*

class PhoneDraftTest {
    @Test fun legacySessionDecodesWithoutLinkingItToSomeoneElsesDrafts() {
        val old = Json.decodeFromString<PhoneSession>("""{"server":"https://example.org","token":"fake","name":"Test"}""")
        assertNull(old.draftsId)
        assertFailsWith<IllegalArgumentException> { PhoneDraftStore("../other") }
    }

    @Test fun privateTextIsNeverIncludedInTheSavedSnapshot() {
        val editors = ChatEditors()
        val chosen = ChatModel("two", "Second")
        val chat = Conversation("one", "Test", emptyList(), modelId = "one")
        editors.select(chat, chosen.id)
        val state = ClientState(conversation = chat, selectedModel = chosen)
        val modelOnly = listOf(PhoneDraft("one", "", "two"))
        assertEquals(modelOnly, editors.snapshot(state, false))
        editors.switch(state, null, toTemporary = true)
        val secret = state.copy(conversation = null, draft = "temporary text")
        assertEquals(modelOnly, editors.snapshot(secret, true))
        editors.clear()
        assertTrue(editors.snapshot(secret, true).isEmpty())
    }

    @Test fun nativeFileRoundTripAndIsolation() {
        val id = NSUUID().UUIDString
        val one = PhoneDraftStore(id)
        val two = PhoneDraftStore(NSUUID().UUIDString)
        val rows = listOf(PhoneDraft(null, "New chat", "a"), PhoneDraft("chat", "世界", "b"))
        try {
            one.write(rows)
            assertEquals(rows, PhoneDraftStore(id).read())
            assertTrue(two.read().isEmpty())
            assertFailsWith<IllegalArgumentException> { one.write(listOf(PhoneDraft(null, "x".repeat(2_000_001), null))) }
            assertEquals(rows, one.read())
            two.write(rows.take(1))
            one.write(emptyList())
            assertTrue(one.read().isEmpty())
            assertEquals(rows.take(1), two.read())
        } finally {
            one.write(emptyList())
            two.write(emptyList())
        }
    }
}
