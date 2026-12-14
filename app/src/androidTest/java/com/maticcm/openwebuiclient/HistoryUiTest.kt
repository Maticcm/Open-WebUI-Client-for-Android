package com.maticcm.openwebuiclient

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
import com.maticcm.openwebuiclient.core.ChatFolder
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.ConversationSummary
import com.maticcm.openwebuiclient.ui.HistoryPanel
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import com.maticcm.openwebuiclient.ui.localBoundaries
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HistoryUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun slowManualRefreshKeepsFilterAndPreviousRowsVisible() {
        val actions = mutableListOf<ClientAction>()
        var state by mutableStateOf(ClientState(history = listOf(ConversationSummary("a", "Trip notes"))))
        compose.setContent {
            OpenWebUiTheme(Appearance.LIGHT) {
                HistoryPanel(state, onAction = {
                    actions += it
                    state = state.copy(isBusy = true)
                }, onClose = null)
            }
        }
        compose.onNodeWithContentDescription("Search chats").performTextInput("Trip")
        compose.onNodeWithContentDescription("History options").performClick()
        compose.onNodeWithText("Refresh chats").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithContentDescription("Refreshing chats").assertIsDisplayed()
        compose.onNodeWithText("Trip notes").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(ClientAction.RefreshHistory), actions)
            state = state.copy(isBusy = false, history = state.history + listOf(
                ConversationSummary("b", "Trip planner"), ConversationSummary("c", "Unrelated")))
        }
        compose.onNodeWithText("Trip planner").assertIsDisplayed()
        compose.onNodeWithText("Unrelated").assertDoesNotExist()
        compose.onNodeWithContentDescription("History options").assertIsDisplayed()
    }

    @Test
    fun localDateUsesCalendarMidnightAcrossDaylightSaving() {
        val clock = Calendar.getInstance(TimeZone.getTimeZone("Europe/Budapest"))
        clock.set(2026, Calendar.MARCH, 30, 12, 0)
        val spring = localBoundaries(clock)
        assertEquals(23 * 3600L, spring.today - spring.yesterday)
        clock.set(2026, Calendar.OCTOBER, 26, 12, 0)
        val autumn = localBoundaries(clock)
        assertEquals(25 * 3600L, autumn.today - autumn.yesterday)
    }

    @Test
    fun compactHeaderKeepsNewChatAndFolderCreationReachable() {
        val actions = mutableListOf<ClientAction>()
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) {
                HistoryPanel(ClientState(foldersEnabled = true), onAction = { actions += it }, onClose = null)
            }
        }
        compose.onNodeWithContentDescription("New Chat").performClick()
        compose.onNodeWithContentDescription("History options").performClick()
        compose.onNodeWithText("New folder").performClick()
        compose.onNodeWithContentDescription("Folder name").performTextInput("Ideas")
        compose.onNodeWithText("Create").performClick()
        compose.runOnIdle {
            assertEquals(listOf(ClientAction.NewChat, ClientAction.CreateFolder("Ideas", null)), actions)
        }
    }

    @Test
    fun rapidSearchReplacesOlderResultsInLargeHistory() {
        val state = ClientState(history = List(10000) { ConversationSummary("$it", "Chat $it") })
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) { HistoryPanel(state, onAction = {}, onClose = null) }
        }
        val search = compose.onNode(hasSetTextAction())
        search.performTextInput("9")
        search.performTextInput("999")
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Chat 9999").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Chat 9999").assertIsDisplayed()
        compose.onNodeWithText("Chat 9").assertDoesNotExist()
    }

    @Test
    fun folderAndSearchSurviveSavedStateRestoration() {
        val restore = StateRestorationTester(compose)
        val state = ClientState(
            foldersEnabled = true, folders = listOf(ChatFolder("f", "Design")),
            history = listOf(ConversationSummary("c", "Interview", folderId = "f")),
        )
        restore.setContent {
            OpenWebUiTheme(Appearance.LIGHT) { HistoryPanel(state, onAction = {}, onClose = null) }
        }
        compose.onNodeWithText("Interview").assertDoesNotExist()
        compose.onNodeWithText("Design").performClick()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Interview").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("Design interview")
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Search results").assertIsDisplayed()
        compose.onNodeWithText("Interview").assertIsDisplayed()
    }

    @Test
    fun pinnedChatCanBeArchivedAndRestored() {
        val chat = ConversationSummary("chat", "Fixture chat")
        val actions = mutableListOf<ClientAction>()
        var state by mutableStateOf(ClientState(history = listOf(chat)))
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) {
                HistoryPanel(state, onAction = { action ->
                    actions += action
                    when (action) {
                        is ClientAction.SetConversationPinned -> state = state.copy(
                            history = listOf(chat.copy(pinned = action.pinned)),
                        )
                        is ClientAction.SetConversationArchived -> if (action.archived) {
                            state = state.copy(history = emptyList())
                        } else {
                            state = state.copy(history = listOf(chat.copy(pinned = true)), archivedHistory = emptyList())
                        }
                        ClientAction.LoadArchivedHistory -> state = state.copy(
                            archivedHistory = listOf(chat.copy(pinned = true, archived = true)),
                        )
                        else -> Unit
                    }
                }, onClose = null)
            }
        }

        compose.onNodeWithText("Fixture chat").performTouchInput { longClick() }
        compose.onNodeWithText("Pin").performClick()
        compose.onNodeWithText("Pinned").assertIsDisplayed()
        compose.onNodeWithText("Fixture chat").performTouchInput { longClick() }
        compose.onNodeWithText("Archive").performClick()
        compose.onNodeWithText("Fixture chat").assertDoesNotExist()
        compose.onNodeWithContentDescription("History options").performClick()
        compose.onNodeWithText("Archived chats").performClick()
        compose.onNodeWithText("Fixture chat").performTouchInput { longClick() }
        compose.onNodeWithText("Restore to history").performClick()
        compose.onNodeWithText("No archived conversations.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back to conversations").performClick()
        compose.onNodeWithText("Pinned").assertIsDisplayed()

        compose.runOnIdle {
            assertEquals(
                listOf(
                    ClientAction.SetConversationPinned("chat", true),
                    ClientAction.SetConversationArchived("chat", true),
                    ClientAction.LoadArchivedHistory,
                    ClientAction.SetConversationArchived("chat", false),
                ),
                actions,
            )
        }
    }
}
