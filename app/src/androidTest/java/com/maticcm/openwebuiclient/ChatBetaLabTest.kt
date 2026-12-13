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

    @Test fun deleteMessageKeepsReparentedGrandchildOnRealServer() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            val nonce = java.util.UUID.randomUUID().toString()
            val messages = listOf(
                ChatMessage("$nonce-q", Role.USER, "Fixture question"),
                ChatMessage("$nonce-a", Role.ASSISTANT, "Fixture answer", modelId = fixtureId),
                ChatMessage("$nonce-next", Role.USER, "Fixture next question"),
                ChatMessage("$nonce-last", Role.ASSISTANT, "Fixture later answer", modelId = fixtureId),
            )
            val saved = api.saveConversation(profile.endpoint, session.token,
                Conversation("", "Deletion test fixture", messages, modelId = fixtureId))
            try {
                val result = api.deleteMessage(profile.endpoint, session.token, saved.id, messages[1].id)
                check(result.messages.map { it.id } == listOf(messages[0].id, messages[3].id))
                val reloaded = api.loadConversation(profile.endpoint, session.token, saved.id)
                check(reloaded.messages.map { it.id } == result.messages.map { it.id })
            } finally { api.deleteConversation(profile.endpoint, session.token, saved.id) }
        }
    }

    @Test fun stoppedReplyKeepsPartialTextInServerHistory() = stoppedReply(false)

    @Test fun activeServerRunPreservesDraftAndRefreshes() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            val chat = api.saveConversation(profile.endpoint, session.token,
                Conversation("", "Active-run guard fixture", listOf(ChatMessage(java.util.UUID.randomUUID().toString(), Role.USER, "Hello")), modelId = fixtureId))
            var running = true
            var writes = 0
            val gateway = object : OpenWebUiGateway by api {
                override suspend fun activeRuns(server: ServerEndpoint, token: String, chatId: String): Int {
                    check(api.activeRuns(server, token, chatId) >= 0)
                    return if (running) 1 else 0
                }
                override suspend fun saveConversation(server: ServerEndpoint, token: String, conversation: Conversation): Conversation {
                    writes++
                    return api.saveConversation(server, token, conversation)
                }
            }
            try {
                val model = ClientViewModel(gateway, store)
                withTimeout(60_000) {
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    model.dispatch(ClientAction.OpenConversation(chat.id))
                    model.state.first { !it.isBusy && it.conversation?.id == chat.id && it.activeServerRuns == 1 }
                    model.dispatch(ClientAction.Draft("Keep this draft"))
                    model.dispatch(ClientAction.Send)
                    check(model.state.value.draft == "Keep this draft" && writes == 0)
                    running = false
                    model.dispatch(ClientAction.RefreshConversation(chat.id))
                    model.state.first { !it.isBusy && it.activeServerRuns == 0 }
                    check(model.state.value.draft == "Keep this draft" && writes == 0)
                }
            } finally {
                api.deleteConversation(profile.endpoint, session.token, chat.id)
            }
        }
    }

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

    @Test fun stopActualStreamingResponseAndReloadPartial() = interruptLiveReply(false)

    @Test fun disconnectedStreamKeepsVisibleTextWithoutReplaying() = interruptLiveReply(true)

    private fun interruptLiveReply(disconnect: Boolean) {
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
            val question = if (disconnect) "Show the interrupted demo" else prompt
            var writes = 0
            var requests = 0
            val tracking = object : OpenWebUiGateway by api {
                override suspend fun saveConversation(server: ServerEndpoint, token: String, conversation: Conversation): Conversation =
                    api.saveConversation(server, token, conversation).also { chatId = it.id; writes++ }

                override fun streamReply(server: ServerEndpoint, token: String, modelId: String, messages: List<ChatMessage>) =
                    api.streamReply(server, token, modelId, messages).onStart { requests++ }
            }
            val model = ClientViewModel(tracking, store)
            try {
                withTimeout(60_000) {
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    model.dispatch(ClientAction.SelectModel(fixtureId))
                    model.dispatch(ClientAction.Draft(question))
                    model.dispatch(ClientAction.Send)
                    if (!disconnect) {
                        val streaming = model.state.first { it.isStreaming && it.conversation?.messages?.lastOrNull()?.text?.isNotEmpty() == true }
                        val activeId = checkNotNull(streaming.conversation).id
                        while (store.interrupted(profile, session, activeId) == null) {
                            check(model.state.value.isStreaming)
                            delay(40)
                        }
                        model.dispatch(ClientAction.Stop)
                    }
                    val stopped = model.state.first { !it.isBusy }
                    val partial = checkNotNull(stopped.conversation?.messages?.lastOrNull()?.text)
                    check(partial.isNotBlank() && partial.length < 200)
                    val id = checkNotNull(chatId)
                    if (disconnect) {
                        check(stopped.staleConversation && stopped.conversation?.unconfirmedReply == true)
                        check(partial.startsWith("## A readable"))
                        check(stopped.notice?.contains("interrupted") == true)
                        model.dispatch(ClientAction.Send)
                        if (InstrumentationRegistry.getArguments().getString("stopAfterInterruption") == "true") {
                            val marker = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "interrupted-lab.json")
                            check(marker.createNewFile())
                            marker.writeText(JSONObject().put("id", id).put("pid", android.os.Process.myPid()).toString())
                            chatId = null // Stage two owns cleanup in a new instrumentation process.
                            return@withTimeout
                        }
                        val restarted = ClientViewModel(tracking, ClientStore(InstrumentationRegistry.getInstrumentation().targetContext))
                        restarted.state.first { !it.isBusy && it.models.isNotEmpty() }
                        restarted.dispatch(ClientAction.OpenConversation(id))
                        val recovered = restarted.state.first { !it.isBusy && it.conversation?.id == id }
                        check(recovered.staleConversation && recovered.conversation?.unconfirmedReply == true)
                        check(recovered.conversation?.messages?.last()?.text == partial)
                        restarted.dispatch(ClientAction.OpenConversation(id))
                        val read = restarted.state.first { !it.isBusy && !it.staleConversation }
                        check(read.conversation?.messages?.single()?.text == question)
                        check(writes == 1 && requests == 1)
                        check(store.interrupted(profile, session, id) == null)
                    } else {
                        check(!stopped.staleConversation)
                        check(store.interrupted(profile, session, id) == null)
                        check(api.loadConversation(profile.endpoint, session.token, id).messages.last().text == partial)
                    }
                }
            } finally {
                chatId?.let { api.deleteConversation(profile.endpoint, session.token, it) }
            }
        }
    }

    @Test fun lostInitialSaveAcknowledgementFindsNewChatWithoutResending() = lostUserSave(false)

    @Test fun lostUserSaveAcknowledgementFindsExistingChatWithoutResending() = lostUserSave(true)

    private fun lostUserSave(existing: Boolean) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            check(store.loadPendingUserSaveEnvelope(profile, session) == null) { "An existing recovery record must be resolved before running this fixture." }
            val api = OpenWebUiApi()
            var chatId: String? = null
            val originalDraft = "  $prompt  \n"
            val other = api.saveConversation(profile.endpoint, session.token,
                Conversation("", "Other recovery chat", listOf(ChatMessage(java.util.UUID.randomUUID().toString(), Role.USER, "Other")), modelId = fixtureId))
            var writes = 0
            var streams = 0
            var blockHistory = false
            if (existing) {
                val base = Conversation("", "Save acknowledgement test", listOf(ChatMessage(java.util.UUID.randomUUID().toString(), Role.USER, "Earlier turn")), modelId = fixtureId)
                chatId = api.saveConversation(profile.endpoint, session.token, base).id
            }
            val uncertain = object : OpenWebUiGateway by api {
                override suspend fun saveConversation(server: ServerEndpoint, token: String, conversation: Conversation): Conversation {
                    writes++
                    val saved = api.saveConversation(server, token, conversation)
                    chatId = saved.id
                    throw ApiException(null, "Response lost after commit", offline = true)
                }
                override suspend fun getHistory(server: ServerEndpoint, token: String): List<ConversationSummary> {
                    if (blockHistory) throw ApiException(null, "History offline", offline = true)
                    return api.getHistory(server, token)
                }
                override fun streamReply(server: ServerEndpoint, token: String, modelId: String, messages: List<ChatMessage>): Flow<ReplyEvent> = flow {
                    streams++
                    emit(ReplyEvent.Text("Unexpected generation"))
                }
            }
            var model = ClientViewModel(uncertain, store)
            try {
                withTimeout(60_000) {
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    if (existing) {
                        model.dispatch(ClientAction.OpenConversation(checkNotNull(chatId)))
                        model.state.first { !it.isBusy && it.conversation?.id == chatId }
                    }
                    model.dispatch(ClientAction.SelectModel(fixtureId))
                    model.dispatch(ClientAction.Draft(originalDraft))
                    model.dispatch(ClientAction.Send)
                    val uncertainState = model.state.first { !it.isBusy && it.pendingUserSave }
                    check(uncertainState.draft == originalDraft && writes == 1 && streams == 0)
                    model.dispatch(ClientAction.Send)
                    check(writes == 1)
                    // A fresh ViewModel reloads the encrypted write-ahead record and original draft.
                    model = ClientViewModel(uncertain, store)
                    model.state.first { !it.isBusy && it.pendingUserSave }
                    if (existing) {
                        model.dispatch(ClientAction.OpenConversation(checkNotNull(chatId)))
                        model.state.first { !it.isBusy && it.conversation?.id == chatId }
                    }
                    check(model.state.value.draft == originalDraft && writes == 1)
                    model.dispatch(ClientAction.Send)
                    check(writes == 1)
                    model.dispatch(ClientAction.OpenConversation(other.id))
                    model.state.first { !it.isBusy && it.conversation?.id == other.id }
                    model.dispatch(ClientAction.Draft("Unrelated draft"))
                    if (!existing) {
                        blockHistory = true
                        model.dispatch(ClientAction.CheckPendingUserSave)
                        model.state.first { !it.isBusy && it.notice?.contains("Could not confirm") == true }
                        check(model.state.value.pendingUserSave && model.state.value.draft == "Unrelated draft" && writes == 1)
                        blockHistory = false
                    }
                    model.dispatch(ClientAction.CheckPendingUserSave)
                    val recovered = model.state.first { !it.isBusy && !it.pendingUserSave }
                    check(recovered.conversation?.id == chatId && recovered.draft.isEmpty())
                    check(recovered.conversation?.messages?.lastOrNull()?.text == prompt)
                    check(writes == 1 && streams == 0)
                    model.dispatch(ClientAction.OpenConversation(other.id))
                    val returned = model.state.first { !it.isBusy && it.conversation?.id == other.id }
                    check(returned.draft == "Unrelated draft")
                }
            } finally {
                chatId?.let { api.deleteConversation(profile.endpoint, session.token, it) }
                api.deleteConversation(profile.endpoint, session.token, other.id)
                store.loadPendingUserSaveEnvelope(profile, session)?.let { store.clearPendingUserSave(profile, session, it) }
            }
        }
    }

    @Test fun completedReplyClearsCheckpoint() = finishLiveReply(false)

    @Test fun lostReplyAcknowledgementKeepsTextAndReloadsWithoutResending() = finishLiveReply(true)

    private fun finishLiveReply(loseAcknowledgement: Boolean) {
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
                    if (++writes == 2 && loseAcknowledgement) throw ApiException(null, "Missing final acknowledgement", offline = true)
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
                    val streaming = model.state.first { it.isStreaming }
                    val chatId = checkNotNull(streaming.conversation).id
                    while (store.interrupted(profile, writer, chatId) == null) {
                        check(model.state.value.isStreaming)
                        delay(40)
                    }
                    val finished = model.state.first { !it.isBusy }
                    val copy = checkNotNull(finished.conversation)
                    check(copy.messages.last().text.contains("A readable reply"))
                    if (!loseAcknowledgement) {
                        check(!copy.unconfirmedReply && !finished.staleConversation && writes == 2)
                        check(store.interrupted(profile, writer, chatId) == null)
                        compare(copy, api.loadConversation(server, writer.token, chatId))
                        return@withTimeout
                    }
                    check(finished.staleConversation && copy.unconfirmedReply)
                    model.dispatch(ClientAction.OpenConversation(copy.id))
                    val refreshed = model.state.first { !it.isBusy && !it.staleConversation }
                    val read = checkNotNull(refreshed.conversation)
                    check(!read.unconfirmedReply && writes == 2)
                    compare(copy, read)
                    check(store.interrupted(profile, writer, chatId) == null)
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
