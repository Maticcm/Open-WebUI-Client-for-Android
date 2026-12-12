package com.maticcm.openwebuiclient

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.ui.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HistorySearchUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun resultsAreDistinctAndClearingSearchDropsTheSnippet() {
        val local = ConversationSummary("one", "Cairn notes")
        val remote = ConversationSummary("two", "Trail")
        val actions = mutableListOf<ClientAction>()
        val search = object : ConversationSearch {
            override suspend fun page(query: String, number: Int) = ChatSearchPage(listOf(local, remote))
            override suspend fun snippet(query: String, id: String) = "Near the cairn"
        }
        compose.setContent {
            CompositionLocalProvider(LocalConversationSearch provides search) {
                OpenWebUiTheme(Appearance.DARK) {
                    HistoryPanel(ClientState(history = listOf(local)), { actions += it }, null)
                }
            }
        }
        val field = compose.onNodeWithContentDescription("Search chats")
        field.performTextInput("cairn")
        compose.waitUntil(5000) { compose.onAllNodesWithText("Near the cairn").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Cairn notes").assertCountEquals(1)
        compose.onNodeWithText("Trail").performClick()
        compose.runOnIdle { assertEquals(listOf(ClientAction.OpenConversation("two")), actions) }
        field.performTextClearance()
        compose.onNodeWithText("Near the cairn").assertDoesNotExist()
        compose.onNodeWithText("Cairn notes").assertIsDisplayed()
    }
}
