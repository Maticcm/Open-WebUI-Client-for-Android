package com.maticcm.openwebuiclient

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import com.maticcm.openwebuiclient.data.network.objectValue
import com.maticcm.openwebuiclient.data.network.requiredString
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.JsonObject
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/**
 * Explicit opt-in on the disposable emulator only. The first login must already
 * point at the local v0.14 server with access to the repository's slow reading demo.
 * Supply a second login for that same fixture user via private chat-lab.json.
 */
class ChatBetaLabTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val prompt = "Show the reading demo"
    private val fixtureId = "fixture-model"

    private fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(30_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
        return compose.onNode(matcher)
    }

    private fun withChat(block: (ClientViewModel) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            await(hasContentDescription("Message") and hasSetTextAction())
            lateinit var model: ClientViewModel
            scenario.onActivity { model = ViewModelProvider(it)[ClientViewModel::class.java] }
            compose.waitUntil(30_000) { !model.state.value.isBusy }
            check(model.state.value.destination == Destination.CHAT)
            block(model)
        }
    }

    private fun send(model: ClientViewModel): Conversation {
        val ready = model.state.value
        check(ready.conversation == null && ready.draft.isEmpty() && ready.draftAttachments.isEmpty())
        val fixture = ready.models.single { it.id == fixtureId }
        await(hasText(checkNotNull(ready.selectedModel).name) and hasClickAction()).performClick()
        val search = await(hasContentDescription("Search a model") or hasContentDescription("Search models"))
        search.performTextReplacement(fixtureId)
        await(hasText(fixture.name) and isSelectable()).performClick()
        compose.waitUntil(5_000) { model.state.value.selectedModel?.id == fixtureId }
        await(hasContentDescription("Message")).performTextInput(prompt)

        // Collect before tapping Send. Recomposition may coalesce multiple streamed deltas.
        val partials = mutableListOf<String>()
        runBlocking {
            val listener = launch(Dispatchers.Main.immediate, start = CoroutineStart.UNDISPATCHED) {
                model.state.collect { state ->
                    val reply = state.conversation?.messages?.lastOrNull()
                    if (state.isStreaming && reply?.role == Role.ASSISTANT && reply.text.isNotBlank()) {
                        partials.add(reply.text)
                    }
                }
            }
            try {
                await(hasContentDescription("Send message")).assertIsEnabled().performClick()
                withTimeout(60_000) {
                    model.state.first { !it.isBusy && (it.conversation != null || it.notice != null) }
                }
            } finally {
                listener.cancelAndJoin()
            }
        }
        val state = model.state.value
        check(state.notice == null && state.draft.isEmpty() && !state.isStreaming)
        val chat = checkNotNull(state.conversation)
        check(chat.modelId == fixtureId && chat.messages.size == 2)
        val (question, answer) = chat.messages
        check(question.role == Role.USER && question.text == prompt)
        check(answer.role == Role.ASSISTANT && answer.modelId == fixtureId)
        check(answer.text.contains("A readable reply") && answer.text.contains("Available"))
        check(partials.any { it.length < answer.text.length && answer.text.startsWith(it) }) {
            "Expected an intermediate streamed prefix before the final answer"
        }
        check(state.history.count { it.id == chat.id } == 1)
        await(hasContentDescription("Copy response")).assertIsDisplayed()
        return chat
    }

    private fun compare(saved: Conversation, read: Conversation) {
        check(read.id == saved.id && read.modelId == fixtureId)
        check(read.messages.map { it.id } == saved.messages.map { it.id })
        check(read.messages.map { it.role } == saved.messages.map { it.role })
        check(read.messages.map { it.text } == saved.messages.map { it.text })
        check(read.messages.last().modelId == fixtureId)
    }

    @Test fun stoppedReplyKeepsPartialTextInServerHistory() = stoppedReply(false)

    @Test fun stoppedReplyRetainsTextWhenSaveAcknowledgementIsLost() = stoppedReply(true)

    @Test fun stoppedReasoningKeepsPartialThoughtInServerHistory() = stoppedReply(false, reasoningOnly = true)

    private fun stoppedReply(loseAcknowledgement: Boolean, reasoningOnly: Boolean = false) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            var chatId: String? = null
            var writes = 0
            val slow = object : OpenWebUiGateway by api {
                override suspend fun saveConversation(server: ServerEndpoint, token: String, conversation: Conversation): Conversation {
                    val saved = api.saveConversation(server, token, conversation).also { chatId = it.id }
                    if (++writes == 2 && loseAcknowledgement) throw ApiException(null, "Acknowledgement lost", offline = true)
                    return saved
                }
                override fun streamReply(server: ServerEndpoint, token: String, modelId: String, messages: List<ChatMessage>) = flow {
                    if (reasoningOnly) emit(ReplyEvent.Reasoning("A partial thought"))
                    else emit(ReplyEvent.Text("A partial answer"))
                    awaitCancellation()
                }
            }
            val model = ClientViewModel(slow, store)
            try {
                withTimeout(60_000) {
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    model.dispatch(ClientAction.SelectModel(fixtureId))
                    model.dispatch(ClientAction.Draft(prompt))
                    model.dispatch(ClientAction.Send)
                    model.state.first {
                        val reply = it.conversation?.messages?.lastOrNull()
                        it.isStreaming && if (reasoningOnly) reply?.reasoning == "A partial thought" else reply?.text == "A partial answer"
                    }
                    model.dispatch(ClientAction.Stop)
                    val stopped = model.state.first { !it.isBusy }
                    val reply = stopped.conversation?.messages?.lastOrNull()
                    if (reasoningOnly) check(reply?.reasoning == "A partial thought")
                    else check(reply?.text == "A partial answer")
                    check(stopped.staleConversation == loseAcknowledgement)
                    check(stopped.conversation?.unconfirmedReply == loseAcknowledgement)
                    check(writes == 2)
                    val reloaded = api.loadConversation(profile.endpoint, session.token, checkNotNull(chatId))
                    if (reasoningOnly) check(reloaded.messages.last().reasoning == "A partial thought")
                    else check(reloaded.messages.last().text == "A partial answer")
                }
            } finally {
                chatId?.let { api.deleteConversation(profile.endpoint, session.token, it) }
            }
        }
    }

    @Test fun stopActualStreamingResponseAndReloadPartial() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            var chatId: String? = null
            val tracking = object : OpenWebUiGateway by api {
                override suspend fun saveConversation(server: ServerEndpoint, token: String, conversation: Conversation): Conversation =
                    api.saveConversation(server, token, conversation).also { chatId = it.id }
            }
            val model = ClientViewModel(tracking, store)
            try {
                withTimeout(60_000) {
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    model.dispatch(ClientAction.SelectModel(fixtureId))
                    model.dispatch(ClientAction.Draft(prompt))
                    model.dispatch(ClientAction.Send)
                    model.state.first { it.isStreaming && it.conversation?.messages?.lastOrNull()?.text?.isNotEmpty() == true }
                    model.dispatch(ClientAction.Stop)
                    val stopped = model.state.first { !it.isBusy }
                    val partial = checkNotNull(stopped.conversation?.messages?.lastOrNull()?.text)
                    check(partial.isNotBlank() && partial.length < 200)
                    check(!stopped.staleConversation)
                    check(api.loadConversation(profile.endpoint, session.token, checkNotNull(chatId)).messages.last().text == partial)
                }
            } finally {
                chatId?.let { api.deleteConversation(profile.endpoint, session.token, it) }
            }
        }
    }

    @Test fun lostReplyAcknowledgementKeepsTextAndReloadsWithoutResending() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            val server = profile.endpoint
            check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080" && server.allowInsecure)
            val writer = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            var writes = 0
            var ours: String? = null
            val delayed = object : OpenWebUiGateway by api {
                override suspend fun saveConversation(
                    server: ServerEndpoint, token: String, conversation: Conversation,
                ): Conversation {
                    val saved = api.saveConversation(server, token, conversation)
                    if (conversation.id.isBlank()) ours = saved.id
                    if (++writes == 2) throw ApiException(null, "Missing final acknowledgement", offline = true)
                    return saved
                }
            }
            val model = ClientViewModel(delayed, store)
            try {
                withTimeout(60_000) {
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    model.dispatch(ClientAction.SelectModel(fixtureId))
                    check(model.state.value.selectedModel?.id == fixtureId)
                    model.dispatch(ClientAction.Draft(prompt))
                    model.dispatch(ClientAction.Send)
                    val failed = model.state.first { !it.isBusy && it.staleConversation }
                    val copy = checkNotNull(failed.conversation)
                    check(copy.unconfirmedReply && copy.messages.last().text.contains("A readable reply"))
                    model.dispatch(ClientAction.OpenConversation(copy.id))
                    val refreshed = model.state.first { !it.isBusy && !it.staleConversation }
                    val read = checkNotNull(refreshed.conversation)
                    check(!read.unconfirmedReply && writes == 2)
                    compare(copy, read)
                }
            } finally {
                ours?.let { api.deleteConversation(server, writer.token, it) }
            }
        }
    }

    @Test fun streamAndReopenFromAnotherLogin() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.applicationInfo.dataDir, "chat-lab.json")
        val credentials = try { JSONObject(file.readText()) } finally { check(file.delete()) }
        val store = ClientStore(context)
        val profiles = runBlocking { store.load() }
        val profile = profiles.profiles.single { it.id == profiles.activeId }
        val server = profile.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080" && server.allowInsecure)
        val writer = checkNotNull(runBlocking { store.loadSession(profile) })
        val api = OpenWebUiApi()
        val reader = runBlocking {
            api.signIn(server, credentials.getString("email"), credentials.getString("password"))
        }
        var created: Conversation? = null
        try {
            val originalIds = runBlocking {
                suspend fun identity(token: String) = api.request(server, listOf("api", "v1", "auths", ""), token)
                    .objectValue().requiredString("id")
                check(reader.token != writer.token && identity(reader.token) == identity(writer.token))
                api.getHistory(server, reader.token).map { it.id }.toSet()
            }
            lateinit var saved: Conversation
            withChat { model ->
                try {
                    saved = send(model)
                } finally {
                    created = model.state.value.conversation?.takeIf { chat ->
                        chat.id.isNotBlank() && chat.id !in originalIds && chat.messages.firstOrNull()?.text == prompt
                    }
                }
            }
            check(created?.id == saved.id)
            runBlocking {
                check(api.getHistory(server, reader.token).count { it.id == saved.id } == 1)
                compare(saved, api.loadConversation(server, reader.token, saved.id))
            }
            withChat { model ->
                check(model.state.value.history.count { it.id == saved.id } == 1)
                compose.runOnIdle { model.dispatch(ClientAction.OpenConversation(saved.id)) }
                compose.waitUntil(30_000) { !model.state.value.isBusy }
                check(!model.state.value.staleConversation)
                compare(saved, checkNotNull(model.state.value.conversation))
                await(hasContentDescription("Copy response")).assertIsDisplayed()
            }
        } finally {
            runBlocking {
                try {
                    created?.let { ours ->
                        val remote = api.loadConversation(server, reader.token, ours.id)
                        // Never delete by title. An older demo may have an identical prompt.
                        check(remote.messages.first().id == ours.messages.first().id &&
                            remote.messages.first().text == prompt && remote.messages.size <= 2)
                        api.deleteConversation(server, reader.token, ours.id)
                        check(api.getHistory(server, reader.token).none { it.id == ours.id })
                    }
                } finally {
                    api.request(server, listOf("api", "v1", "auths", "signout"), reader.token,
                        body = JsonObject(emptyMap()))
                }
            }
        }
    }
}
