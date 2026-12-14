import com.maticcm.openwebuiclient.core.*
import kotlin.test.*

class PhoneConflictTest {
    private val first = Conversation("one", "Original", listOf(ChatMessage("a", Role.ASSISTANT, "Before")))
    private val latest = first.copy(title = "Remote", messages = listOf(ChatMessage("a", Role.ASSISTANT, "After")))
    private val state = ClientState(conversation = first, draft = "  new text\n",
        selectedModel = ChatModel("my-model", "My model"))

    @Test fun replacesOnlyTheServerSnapshot() {
        val result = state.reviewChangedChat(latest)
        assertEquals(latest, result.conversation)
        assertEquals(state.draft, result.draft)
        assertEquals(state.selectedModel, result.selectedModel)
        assertNotNull(result.notice)
    }

    @Test fun doesNotReplaceAnUnconfirmedReplyOrAnotherConversation() {
        assertEquals(state, state.reviewChangedChat(latest.copy(id = "two")))
        val partial = state.copy(conversation = first.copy(unconfirmedReply = true))
        assertEquals(partial, partial.reviewChangedChat(latest))
    }
}
