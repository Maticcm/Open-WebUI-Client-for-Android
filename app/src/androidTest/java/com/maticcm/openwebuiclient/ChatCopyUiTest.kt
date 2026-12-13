package com.maticcm.openwebuiclient

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.ui.HistoryPanel
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChatCopyUiTest {
    @get:Rule val compose = createComposeRule()

    private val chat = Conversation("source", "Trail notes", listOf(
        ChatMessage("question", Role.USER, "What should I pack?"),
        ChatMessage("answer", Role.ASSISTANT, "Water."),
    ))
    private val state = ClientState(
        destination = Destination.CHAT,
        conversation = chat,
        history = listOf(ConversationSummary(chat.id, chat.title)),
        chatImportAllowed = true,
    )

    @Test fun remoteEditRequiresReviewAndDoesNotReplaceTypedText() {
        val actions = mutableListOf<ClientAction>()
        var current by mutableStateOf(state.copy(
            conversation = chat.copy(supportsBranchEdits = true),
            chatEditAllowed = true, selectedModel = ChatModel("fixture", "Fixture"),
        ))
        compose.setContent { OpenWebUiApp(current) { actions += it } }
        compose.onNodeWithContentDescription("Response actions").performClick()
        compose.onNodeWithText("Edit response").performClick()
        compose.onNodeWithContentDescription("Response").performTextReplacement("Extra water.")
        compose.runOnIdle {
            current = current.copy(conversation = chat.copy(supportsBranchEdits = true,
                messages = chat.messages.dropLast(1) + chat.messages.last().copy(text = "Bring a map.")))
        }
        compose.onNodeWithText("Save copy").assertIsNotEnabled()
        compose.onNodeWithText("Keep my edit").performClick()
        compose.onNodeWithText("Save copy").performClick()
        compose.runOnIdle {
            assertEquals(listOf(ClientAction.EditTurn("source", "answer", "Extra water.", "Bring a map.", Role.ASSISTANT)), actions)
        }
    }

    @Test fun remoteBranchSwitchKeepsDraftAvailableWithoutSavingToDifferentMessage() {
        val actions = mutableListOf<ClientAction>()
        var current by mutableStateOf(state.copy(
            conversation = chat.copy(supportsBranchEdits = true),
            chatEditAllowed = true, selectedModel = ChatModel("fixture", "Fixture"),
        ))
        compose.setContent { OpenWebUiApp(current) { actions += it } }
        compose.onNodeWithContentDescription("Response actions").performClick()
        compose.onNodeWithText("Edit response").performClick()
        compose.onNodeWithContentDescription("Response").performTextReplacement("Extra water.")
        compose.runOnIdle {
            current = current.copy(conversation = chat.copy(supportsBranchEdits = true,
                messages = chat.messages.dropLast(1) + chat.messages.last().copy(id = "other")))
        }
        compose.onNodeWithText("Copy draft").assertIsEnabled()
        compose.onNodeWithText("Extra water.").assertExists()
        compose.onNodeWithText("Discard draft").performClick()
        compose.runOnIdle { assertEquals(emptyList<ClientAction>(), actions) }
    }

    @Test fun responseRevisionRejectsBlankOrUnchangedTextAndPreservesDraft() {
        val actions = mutableListOf<ClientAction>()
        val current = state.copy(
            conversation = chat.copy(supportsBranchEdits = true), draft = "Unsent",
            chatEditAllowed = true, selectedModel = ChatModel("fixture", "Fixture"),
        )
        compose.setContent { OpenWebUiApp(current) { actions += it } }
        compose.onNodeWithContentDescription("Response actions").performClick()
        compose.onNodeWithText("Edit response").performClick()
        compose.onNodeWithText("Save copy").assertIsNotEnabled()
        val field = compose.onNodeWithContentDescription("Response")
        field.performTextReplacement("  ")
        compose.onNodeWithText("Save copy").assertIsNotEnabled()
        field.performTextReplacement("Extra water.")
        compose.onNodeWithText("Save copy").performClick()
        compose.runOnIdle {
            assertEquals(listOf(ClientAction.EditTurn("source", "answer", "Extra water.", "Water.", Role.ASSISTANT)), actions)
        }
    }

    @Test fun onlyAvailableSiblingsCanBeSelectedAndBusyStatePreventsRepeats() {
        val message = chat.messages.last().copy(alternatives = listOf("answer", "other"))
        var current by mutableStateOf(state.copy(conversation = chat.copy(messages = listOf(message))))
        val actions = mutableListOf<ClientAction>()
        compose.setContent {
            OpenWebUiApp(current) { actions += it; current = current.copy(isBusy = true) }
        }
        compose.onNodeWithContentDescription("Previous response").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Next response").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Next response").assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(listOf(ClientAction.SelectBranch("source", "answer", "other")), actions)
        }
    }

    @Test fun cloneIsPermissionGatedAndUsesTheRowId() {
        var current by mutableStateOf(state.copy(chatImportAllowed = false))
        val actions = mutableListOf<ClientAction>()
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) { HistoryPanel(current, { actions += it }, null) }
        }
        compose.onNodeWithText("Trail notes").performTouchInput { longClick() }
        compose.onNodeWithText("Clone").assertDoesNotExist()
        compose.runOnIdle { current = state }
        compose.onNodeWithText("Clone").performClick()
        compose.runOnIdle { assertEquals(listOf(ClientAction.CloneConversation("source")), actions) }
    }

    @Test fun forkUsesTheChosenMessageAndDisappearsWhenOffline() {
        var current by mutableStateOf(state)
        val actions = mutableListOf<ClientAction>()
        compose.setContent { OpenWebUiApp(current) { actions += it } }
        compose.onNodeWithContentDescription("Message actions").performClick()
        compose.onNodeWithText("Fork from here").performClick()
        compose.onNodeWithContentDescription("Response actions").performClick()
        compose.onNodeWithText("Fork from here").performClick()
        compose.runOnIdle {
            assertEquals(listOf(ClientAction.ForkConversation("source", "question"),
                ClientAction.ForkConversation("source", "answer")), actions)
            current = state.copy(staleConversation = true)
        }
        compose.onNodeWithContentDescription("Response actions").performClick()
        compose.onNodeWithText("Share response").assertIsDisplayed()
        compose.onNodeWithText("Fork from here").assertDoesNotExist()
    }
}
