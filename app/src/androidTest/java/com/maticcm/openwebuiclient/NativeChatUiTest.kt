package com.maticcm.openwebuiclient

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.maticcm.openwebuiclient.core.ChatModel
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.core.ServerEndpoint
import com.maticcm.openwebuiclient.core.ServerProfile
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NativeChatUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun selectsModelAndSendsEditedPrompt() {
        val primary = ChatModel("general", "General")
        val alternate = ChatModel("code", "Code")
        var state by mutableStateOf(ClientState(
            activeProfile = ServerProfile("fixture", "Fixture", ServerEndpoint("https://test.invalid")),
            models = listOf(primary, alternate), selectedModel = primary, destination = Destination.CHAT,
        ))
        var submitted: Pair<String?, String>? = null
        compose.setContent {
            OpenWebUiApp(state) { action ->
                when (action) {
                    is ClientAction.Draft -> state = state.copy(draft = action.text)
                    is ClientAction.SelectModel -> state = state.copy(selectedModel = state.models.single { it.id == action.id })
                    ClientAction.Send -> submitted = state.selectedModel?.id to state.draft
                    else -> Unit
                }
            }
        }

        compose.onNodeWithText("General").performClick()
        compose.onNodeWithText("Code").performClick()
        compose.onNodeWithContentDescription("Message").performTextInput("Native chat smoke test")
        compose.onNodeWithContentDescription("Send message").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals("code" to "Native chat smoke test", submitted) }
    }
}
