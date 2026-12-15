package com.maticcm.openwebuiclient

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.maticcm.openwebuiclient.core.ChatModel
import com.maticcm.openwebuiclient.core.ChatAttachment
import com.maticcm.openwebuiclient.core.AttachmentProgress
import com.maticcm.openwebuiclient.core.AttachmentStage
import com.maticcm.openwebuiclient.core.queueDraft
import com.maticcm.openwebuiclient.core.restoreQueued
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

    @Test fun pendingDocumentsRetryIndividuallyAndBlockSendUntilResolved() {
        val model = ChatModel("fixture", "Fixture")
        val first = ChatAttachment("one", "a.txt", "text/plain", processing = true)
        val second = first.copy(id = "two", name = "b.txt")
        var state by mutableStateOf(ClientState(
            activeProfile = ServerProfile("fixture", "Fixture", ServerEndpoint("https://test.invalid")),
            models = listOf(model), selectedModel = model, destination = Destination.CHAT,
            draft = "Keep this", fileUploadAllowed = true, draftAttachments = listOf(first, second),
            attachmentError = "Try again", processingErrorId = second.id,
        ))
        val actions = mutableListOf<ClientAction>()
        compose.setContent { OpenWebUiApp(state) { actions.add(it) } }
        compose.onNodeWithContentDescription("Send message").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Check processing for b.txt").performClick()
        compose.runOnIdle {
            assertEquals(listOf(ClientAction.ResumeProcessing(second.id)), actions)
            state = state.copy(isBusy = true, attachmentError = null, processingErrorId = null,
                attachmentProgress = AttachmentProgress(second.name, AttachmentStage.PROCESSING, second.id))
        }
        compose.onNodeWithContentDescription("Remove b.txt from draft").performClick()
        compose.runOnIdle {
            assertEquals(ClientAction.CancelUpload, actions.last())
            state = state.copy(isBusy = false, attachmentProgress = null).removeDraftFile(second.id)
        }
        compose.waitUntil(5_000) { actions.lastOrNull() == ClientAction.ResumeProcessing(first.id) }
        compose.onNodeWithContentDescription("Remove a.txt").performClick()
        compose.runOnIdle {
            assertEquals(ClientAction.RemoveDraftAttachment(first.id), actions.last())
            state = state.removeDraftFile(first.id)
        }
        compose.onNodeWithText("Keep this").assertExists()
        compose.onNodeWithContentDescription("Send message").assertIsEnabled()
    }

    @Test fun recoveryControlsAppearOnlyAfterAnUncertainSave() {
        val model = ChatModel("fixture", "Fixture")
        var state by mutableStateOf(ClientState(
            activeProfile = ServerProfile("fixture", "Fixture", ServerEndpoint("https://test.invalid")),
            models = listOf(model), selectedModel = model, destination = Destination.CHAT,
            draft = "Keep this", isBusy = true, isSending = true, pendingUserSave = true,
        ))
        val actions = mutableListOf<ClientAction>()
        compose.setContent { OpenWebUiApp(state) { actions.add(it) } }
        compose.onNodeWithText("Allow retry").assertDoesNotExist()
        compose.onNodeWithText("Check history").assertDoesNotExist()
        compose.runOnIdle { state = state.copy(isSending = false, isBusy = false) }
        compose.onNodeWithText("Allow retry").assertIsEnabled()
        compose.onNodeWithText("Check history").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(ClientAction.CheckPendingUserSave), actions) }
    }

    @Test
    fun failedRecordingRequiresExplicitRetryOrDiscard() {
        val model = ChatModel("voice", "Voice")
        var state by mutableStateOf(ClientState(
            activeProfile = ServerProfile("fixture", "Fixture", ServerEndpoint("https://test.invalid")),
            models = listOf(model), selectedModel = model, destination = Destination.CHAT,
            captureSessionId = "session", fileUploadAllowed = true, draft = "Keep this",
            attachmentError = "Connection lost", recordingUploadFailed = true, isBusy = true,
        ))
        val actions = mutableListOf<ClientAction>()
        compose.setContent { OpenWebUiApp(state) { actions.add(it) } }
        compose.onNodeWithText("Retry upload").assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(emptyList<ClientAction>(), actions)
            state = state.copy(isBusy = false)
        }
        compose.onNodeWithText("Retry upload").assertIsEnabled().performClick()
        compose.onNodeWithText("Discard recording").performClick()
        compose.runOnIdle {
            assertEquals(listOf(ClientAction.RetryRecording, ClientAction.DismissAttachmentError), actions)
        }
    }

    @Test
    fun filtersLargeCatalogAndSelectsLastModel() {
        val models = List(1000) { ChatModel("id-$it", "Local model $it") }
        var state by mutableStateOf(ClientState(
            activeProfile = ServerProfile("fixture", "Fixture", ServerEndpoint("https://test.invalid")),
            models = models, selectedModel = models.first(), destination = Destination.CHAT,
        ))
        compose.setContent {
            OpenWebUiApp(state) { action ->
                if (action is ClientAction.SelectModel) {
                    state = state.copy(selectedModel = models.single { it.id == action.id })
                }
            }
        }
        compose.onNodeWithText("Local model 0").performClick()
        compose.onNodeWithContentDescription("Search models").performTextInput("999")
        compose.onNodeWithText("Local model 999").performClick()
        compose.runOnIdle { assertEquals(models.last(), state.selectedModel) }
    }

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
    @Test fun deletionRequiresPermissionAndConfirmation() {
        val first = com.maticcm.openwebuiclient.core.ChatMessage("q", com.maticcm.openwebuiclient.core.Role.USER, "Question")
        val reply = com.maticcm.openwebuiclient.core.ChatMessage("a", com.maticcm.openwebuiclient.core.Role.ASSISTANT, "Answer", alternatives = listOf("a", "b"))
        val model = ChatModel("m", "Model")
        var state by mutableStateOf(ClientState(
            conversation = com.maticcm.openwebuiclient.core.Conversation("chat", "Chat", listOf(first, reply), supportsBranchEdits = true),
            selectedModel = model, models = listOf(model), destination = Destination.CHAT,
        ))
        val actions = mutableListOf<ClientAction>()
        compose.setContent { OpenWebUiApp(state) { actions.add(it) } }
        compose.onNodeWithContentDescription("Response actions").performClick()
        compose.onNodeWithText("Delete response").assertDoesNotExist()
        compose.runOnIdle { state = state.copy(chatDeleteMessageAllowed = true, chatDeleteResponseAllowed = true) }
        compose.onNodeWithText("Delete response").performClick()
        compose.onNodeWithText("Delete message?").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(emptyList<ClientAction>(), actions) }
        compose.onNodeWithContentDescription("Response actions").performClick()
        compose.onNodeWithText("Delete response").performClick()
        compose.onNodeWithText("Delete", useUnmergedTree = false).performClick()
        compose.runOnIdle { assertEquals(listOf(ClientAction.DeleteMessage("chat", "a")), actions) }
    }

    @Test fun incompleteReplyOffersReadOnlyRecovery() {
        val model = ChatModel("m", "Model")
        val chat = com.maticcm.openwebuiclient.core.Conversation("chat", "Chat", listOf(
            com.maticcm.openwebuiclient.core.ChatMessage("q", com.maticcm.openwebuiclient.core.Role.USER, "Question"),
            com.maticcm.openwebuiclient.core.ChatMessage("a", com.maticcm.openwebuiclient.core.Role.ASSISTANT, "Partial reply"),
        ), unconfirmedReply = true)
        val state = ClientState(conversation = chat, selectedModel = model, models = listOf(model),
            destination = Destination.CHAT, staleConversation = true, draft = "Keep this draft")
        val actions = mutableListOf<ClientAction>()
        compose.setContent { OpenWebUiApp(state) { actions.add(it) } }
        compose.onNodeWithText("Partial reply").assertExists()
        compose.onNodeWithText("Copy this reply", substring = true).assertExists()
        compose.onNodeWithContentDescription("Send message").assertIsNotEnabled()
        compose.onNodeWithText("Reload").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { check(actions.isEmpty()) }
        compose.onNodeWithText("Partial reply").assertExists()
        compose.onNodeWithText("Reload").performClick()
        compose.onNodeWithText("Discard and reload").performClick()
        compose.runOnIdle { assertEquals(listOf(ClientAction.OpenConversation("chat")), actions) }
    }

    @Test fun runningListTracksChangesAndClosesWhenTheLastTaskFinishes() {
        val chat = com.maticcm.openwebuiclient.core.Conversation("c", "Chat", listOf(
            com.maticcm.openwebuiclient.core.ChatMessage("q", com.maticcm.openwebuiclient.core.Role.USER, "Question")))
        val tasks = com.maticcm.openwebuiclient.core.ServerRuns("c", setOf("second", "first"),
            com.maticcm.openwebuiclient.core.RunProtocol.TASKS)
        val model = ChatModel("m", "Model")
        var state by mutableStateOf(ClientState(destination = Destination.CHAT, conversation = chat,
            selectedModel = model, models = listOf(model), serverRuns = tasks, draft = "Keep this"))
        val actions = mutableListOf<ClientAction>()
        compose.setContent { OpenWebUiApp(state) { actions.add(it) } }
        compose.onNodeWithText("2 tasks running").performClick()
        compose.onNodeWithText("Task 1").performClick()
        compose.onNodeWithText("first").assertExists()
        compose.runOnIdle { state = state.copy(serverRuns = tasks.copy(ids = setOf("second"))) }
        compose.onNodeWithText("first").assertDoesNotExist()
        compose.onNodeWithText("Task 1").performClick()
        compose.onNodeWithText("second").assertExists()
        compose.runOnIdle { state = state.copy(serverRuns = tasks.copy(ids = emptySet())) }
        compose.onNodeWithText("Running tasks").assertDoesNotExist()
        compose.onNodeWithContentDescription("Send message").assertIsEnabled()
        compose.runOnIdle { assertEquals(emptyList<ClientAction>(), actions) }
    }

    @Test fun pendingReplyOnlyOffersRetryAfterServerConfirmsNoActiveRun() {
        val prompt = com.maticcm.openwebuiclient.core.ChatMessage("q", com.maticcm.openwebuiclient.core.Role.USER, "Question")
        val partial = com.maticcm.openwebuiclient.core.ChatMessage("a", com.maticcm.openwebuiclient.core.Role.ASSISTANT,
            "", serverDone = false)
        val chat = com.maticcm.openwebuiclient.core.Conversation("c", "Chat", listOf(prompt, partial))
        val runs = com.maticcm.openwebuiclient.core.ServerRuns("c", setOf("work"),
            com.maticcm.openwebuiclient.core.RunProtocol.RUNS)
        val model = ChatModel("m", "Model")
        var state by mutableStateOf(ClientState(destination = Destination.CHAT, conversation = chat,
            selectedModel = model, models = listOf(model)))
        val actions = mutableListOf<ClientAction>()
        compose.setContent { OpenWebUiApp(state) { actions.add(it) } }
        compose.onNodeWithText("Partial response").assertExists()
        compose.onNodeWithText("Retry response").assertDoesNotExist()
        compose.runOnIdle { state = state.copy(serverRuns = runs) }
        compose.onNodeWithText("Waiting for response").assertExists()
        compose.onNodeWithText("Retry response").assertDoesNotExist()
        compose.runOnIdle { state = state.copy(serverRuns = runs.copy(ids = emptySet())) }
        compose.onNodeWithText("Response interrupted").assertExists()
        compose.onNodeWithText("Retry response").performClick()
        compose.runOnIdle { assertEquals(listOf(ClientAction.Regenerate), actions) }
    }

    @Test fun serverFollowUpRequiresConfirmationAndDismissesWhenPromoted() {
        val turn = com.maticcm.openwebuiclient.core.PendingTurn("c", "a", "next", "Next question")
        val chat = com.maticcm.openwebuiclient.core.Conversation("c", "Chat", listOf(
            com.maticcm.openwebuiclient.core.ChatMessage("a", com.maticcm.openwebuiclient.core.Role.ASSISTANT, "Answer")),
            pendingTurns = listOf(turn), supportsBranchEdits = true)
        val model = ChatModel("m", "Model")
        var state by mutableStateOf(ClientState(destination = Destination.CHAT, conversation = chat,
            selectedModel = model, models = listOf(model), chatDeleteMessageAllowed = true))
        val actions = mutableListOf<ClientAction>()
        compose.setContent { OpenWebUiApp(state) { actions.add(it) } }
        compose.onNodeWithText("1 queued").performClick()
        compose.onNodeWithText("On the server").assertExists()
        compose.onNodeWithContentDescription("Remove server follow-up 1").performClick()
        compose.onNodeWithText("Remove queued message?").assertExists()
        compose.runOnIdle { state = state.copy(conversation = chat.copy(pendingTurns = emptyList())) }
        compose.onNodeWithText("Remove queued message?").assertDoesNotExist()
        compose.runOnIdle { assertEquals(emptyList<ClientAction>(), actions) }
    }

    @Test fun followUpQueuePreservesStopAndRestoresTextForEditing() {
        val chat = com.maticcm.openwebuiclient.core.Conversation("c", "Chat", listOf(
            com.maticcm.openwebuiclient.core.ChatMessage("a", com.maticcm.openwebuiclient.core.Role.ASSISTANT, "Partial")))
        val model = ChatModel("m", "Model")
        var state by mutableStateOf(ClientState(destination = Destination.CHAT, conversation = chat,
            selectedModel = model, models = listOf(model), isStreaming = true, isBusy = true, draft = "Follow up"))
        compose.setContent {
            OpenWebUiApp(state) { action ->
                state = when (action) {
                    ClientAction.QueueDraft -> state.queueDraft("entry")
                    is ClientAction.RestoreQueued -> state.restoreQueued(action.id)
                    else -> error("Unexpected action $action")
                }
            }
        }
        compose.onNodeWithText("Queue").performClick()
        compose.onNodeWithContentDescription("Stop generation").assertIsEnabled()
        compose.onNodeWithText("1 queued").performClick()
        compose.onNodeWithContentDescription("Edit follow-up 1").performClick()
        compose.runOnIdle {
            assertEquals("Follow up", state.draft)
            assertEquals(0, state.queuedTurns.size)
        }
    }

    @Test fun activeServerRunKeepsDraftAndOffersRefresh() {
        val message = com.maticcm.openwebuiclient.core.ChatMessage("q", com.maticcm.openwebuiclient.core.Role.USER, "Question")
        val model = ChatModel("m", "Model")
        val state = ClientState(
            conversation = com.maticcm.openwebuiclient.core.Conversation("chat", "Chat", listOf(message)),
            selectedModel = model, models = listOf(model), destination = Destination.CHAT,
            serverRuns = com.maticcm.openwebuiclient.core.ServerRuns("chat", setOf("run"), com.maticcm.openwebuiclient.core.RunProtocol.RUNS), draft = "Draft remains",
        )
        val actions = mutableListOf<ClientAction>()
        compose.setContent { OpenWebUiApp(state) { actions.add(it) } }
        compose.onNodeWithText("Reply in progress").assertExists()
        compose.onNodeWithContentDescription("Message").assertExists()
        compose.onNodeWithContentDescription("Send message").assertIsNotEnabled()
        compose.onNodeWithText("Stop").performClick()
        compose.onNodeWithText("Stop replies across devices?").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(emptyList<ClientAction>(), actions) }
        compose.onNodeWithText("Refresh").performClick()
        compose.runOnIdle { assertEquals(listOf(ClientAction.RefreshConversation("chat")), actions) }
        compose.onNodeWithText("Stop").performClick()
        compose.onNodeWithText("Stop replies").performClick()
        compose.runOnIdle {
            assertEquals(ClientAction.CancelServerRuns(checkNotNull(state.serverRuns), state.sessionGeneration), actions.last())
            assertEquals(2, actions.size)
        }
    }

}
