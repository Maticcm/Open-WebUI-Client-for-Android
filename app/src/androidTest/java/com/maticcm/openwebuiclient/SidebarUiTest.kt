package com.maticcm.openwebuiclient

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.maticcm.openwebuiclient.core.ChatModel
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.ConversationSummary
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SidebarUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun edgeGestureAndRestorationKeepTheCorrectPaneAccessible() {
        val actions = mutableListOf<ClientAction>()
        val model = ChatModel("fixture", "Fixture")
        val state = ClientState(
            destination = Destination.CHAT,
            models = listOf(model),
            selectedModel = model,
            history = listOf(ConversationSummary("id", "Target conversation")),
        )
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            Box(Modifier.width(360.dp).fillMaxHeight().testTag("compact")) {
                OpenWebUiApp(state) { actions += it }
            }
        }
        val pane = compose.onNodeWithTag("compact")
        pane.performTouchInput {
            val y = height * .27f
            down(Offset(width * .10f, y))
            moveTo(Offset(width * .33f, y), 80)
            cancel()
        }
        compose.onNodeWithContentDescription("Conversations").assertIsDisplayed()
        pane.performTouchInput {
            val y = height * .27f
            swipe(Offset(width * .10f, y), Offset(width * .90f, y), 300)
        }
        compose.onNodeWithContentDescription("Close conversations").assertIsDisplayed()
        compose.onNodeWithContentDescription("Message").assertDoesNotExist()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithContentDescription("Close conversations").assertIsDisplayed()
        compose.onNodeWithText("Target conversation").performClick()
        compose.onNodeWithContentDescription("Message").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close conversations").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(ClientAction.OpenConversation("id")), actions.filterIsInstance<ClientAction.OpenConversation>())
        }
    }
}
