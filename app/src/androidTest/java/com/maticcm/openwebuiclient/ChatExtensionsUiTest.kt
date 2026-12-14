package com.maticcm.openwebuiclient

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.ui.ChatExtensionsSheet
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChatExtensionsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun confirmSearchAndCombineWithToolsAndKnowledge() {
        val catalog = ChatExtensionCatalog(webSearch = true, confirmWebSearch = true,
            tools = listOf(ChatExtensionItem("server:mcp:calendar", "Calendar")),
            knowledge = listOf(ChatExtensionItem("books", "Reading list")))
        val state = mutableStateOf(ClientState(extensionCatalog = catalog))
        compose.setContent {
            OpenWebUiTheme(Appearance.LIGHT) {
                ChatExtensionsSheet(state.value, {
                    state.value = state.value.copy(extensions = (it as ClientAction.SelectChatExtensions).selection)
                }) {}
            }
        }
        fun tap(name: String) = compose.onNodeWithText(name).performClick()
        tap("Web search")
        compose.runOnIdle { check(state.value.extensions.isEmpty) }
        tap("Use web search")
        tap("Calendar")
        tap("Reading list")
        compose.runOnIdle {
            assertEquals(ChatExtensionSelection(true, setOf("server:mcp:calendar"), setOf("books"),
                webSearchConfirmed = true), state.value.extensions)
        }
        tap("Web search")
        compose.runOnIdle { check(!state.value.extensions.webSearchConfirmed && !state.value.extensions.webSearch) }
    }
}
