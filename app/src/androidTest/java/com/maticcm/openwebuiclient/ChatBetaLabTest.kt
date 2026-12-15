package com.maticcm.openwebuiclient

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.local.UnsentText
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import com.maticcm.openwebuiclient.data.network.objectValue
import com.maticcm.openwebuiclient.data.network.requiredString
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import com.maticcm.openwebuiclient.data.network.endpointUrl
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

    @Test fun earlyTypingSurvivesRestoreWithoutAnotherEdit() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val saved = store.load()
            val original = saved.profiles.single { it.id == saved.activeId }
            check(original.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(original))
            val lab = original.copy(id = java.util.UUID.randomUUID().toString(), name = "Early draft lab")
            val api = OpenWebUiApi()
            val loading = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            val slow = object : OpenWebUiGateway by api {
                override suspend fun getChatPermissions(server: ServerEndpoint, token: String): ChatPermissions {
                    loading.complete(Unit)
                    resume.await()
                    return api.getChatPermissions(server, token)
                }
            }
            try {
                store.saveProfiles(saved.profiles + lab, lab.id)
                store.saveSession(lab, session)
                val owner = checkNotNull(store.loadSession(lab))
                val prior = UnsentText(null, "Previously saved", modelId = fixtureId)
                store.saveUnsent(lab, owner, listOf(prior))
                withTimeout(45_000) {
                    val model = ClientViewModel(slow, store)
                    loading.await()
                    check(model.state.value.destination == Destination.CHAT)
                    model.dispatch(ClientAction.Draft("Typed during restore"))
                    resume.complete(Unit)
                    val merged = model.state.first { !it.isBusy }
                    check(merged.draft == "Typed during restore" && merged.alternateDrafts.single().text == prior.text)
                    val expected = listOf(UnsentText(null, merged.draft, modelId = merged.selectedModel?.id), prior)
                    while (store.loadUnsent(lab, owner) != expected) delay(50)
                    val reopened = ClientViewModel(api, store).state.first { !it.isBusy }
                    check(reopened.draft == merged.draft && reopened.alternateDrafts == merged.alternateDrafts)
                }
            } finally {
                resume.complete(Unit)
                store.saveProfiles(saved.profiles, original.id)
                store.saveSession(lab, null)
            }
        }
    }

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
            val original = model.state.value.appearance
            val light = InstrumentationRegistry.getArguments().getString("historyTheme") == "light"
            try {
                if (light) scenario.onActivity { model.dispatch(ClientAction.SetAppearance(Appearance.LIGHT)) }
                block(model)
            } finally {
                if (light) scenario.onActivity { model.dispatch(ClientAction.SetAppearance(original)) }
            }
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

    @Test fun refreshOpensSecondPageAndPreservesDraft() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val profiles = runBlocking { store.load() }
        val profile = profiles.profiles.single { it.id == profiles.activeId }
        val server = profile.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080" && server.allowInsecure)
        val token = runBlocking { checkNotNull(store.loadSession(profile)) }.token
        val api = OpenWebUiApi()
        fun uuid() = java.util.UUID.randomUUID().toString()
        val tag = uuid().take(8)
        val created = mutableListOf<Conversation>()
        try {
            runBlocking {
                // Open WebUI caps a page at 60. All rows belong to this test.
                repeat(61) { index ->
                    val messages = listOf(ChatMessage(uuid(), Role.USER, "Question $index"),
                        ChatMessage(uuid(), Role.ASSISTANT, "Page reply $index $tag", modelId = fixtureId))
                    created += api.saveConversation(server, token,
                        Conversation("", "Notebook $tag · $index", messages, modelId = fixtureId))
                    // Some server versions sort by whole seconds. Keep the oldest row unambiguous.
                    if (index == 0) delay(1_100)
                }
            }
            withChat { model ->
                val initial = model.state.value
                check(initial.conversation == null && initial.draft.isEmpty() && initial.draftAttachments.isEmpty())
                val rows = initial.history.filterNot { it.pinned }
                val byId = created.associateBy { it.id }
                check(rows.count { it.id in byId } == 61)
                val target = rows.drop(60).first { it.id in byId }
                val chat = byId.getValue(target.id)
                val draft = "Keep this draft $tag"
                await(hasContentDescription("Message")).performTextInput(draft)
                await(hasContentDescription("Conversations")).performClick()
                val revised = "Updated notebook $tag"
                val other = created.first { it.id != target.id }
                runBlocking { api.renameConversation(server, token, other.id, revised) }
                val before = model.state.value.history
                await(hasContentDescription("History options")).performClick()
                val refresh = await(hasText("Refresh chats")).assertIsEnabled()
                if (args.getString("captureHistory") == "true") {
                    compose.waitForIdle()
                    android.os.SystemClock.sleep(300)
                    val runner = InstrumentationRegistry.getInstrumentation()
                    File(runner.targetContext.cacheDir, "history-refresh.png").outputStream().use {
                        runner.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                refresh.performClick()
                compose.waitUntil(30_000) {
                    val state = model.state.value
                    !state.isBusy && state.history !== before &&
                        state.history.any { it.id == other.id && it.title == revised }
                }
                val refreshed = model.state.value
                check(refreshed.draft == draft && refreshed.selectedModel?.id == initial.selectedModel?.id)
                check(refreshed.history.map { it.id }.distinct().size == refreshed.history.size)
                check(refreshed.history.filterNot { it.pinned }.drop(60).any { it.id == target.id })
                await(hasScrollToIndexAction()).performScrollToNode(hasText(chat.title))
                await(hasText(chat.title)).assertIsDisplayed().performClick()
                compose.waitUntil(30_000) { !model.state.value.isBusy && model.state.value.conversation?.id == chat.id }
                val opened = checkNotNull(model.state.value.conversation)
                check(opened.messages.map { it.id to it.text } == chat.messages.map { it.id to it.text })
                await(hasText(chat.messages.last().text)).assertIsDisplayed()
                await(hasContentDescription("New Chat") or hasContentDescription("New chat")).performClick()
                compose.waitUntil(10_000) { model.state.value.conversation == null && model.state.value.draft == draft }
                await(hasContentDescription("Message")).performTextClearance()
            }
        } finally {
            runBlocking {
                val failures = created.mapNotNull { chat ->
                    runCatching { api.deleteConversation(server, token, chat.id) }.exceptionOrNull()
                }
                check(failures.isEmpty()) { "Could not remove ${failures.size} synthetic notebooks for $tag" }
            }
        }
    }

    @Test fun sidebarFlagsPreserveSavedConversation() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val profiles = runBlocking { store.load() }
        val profile = profiles.profiles.single { it.id == profiles.activeId }
        val server = profile.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080" && server.allowInsecure)
        val session = runBlocking { checkNotNull(store.loadSession(profile)) }
        val api = OpenWebUiApi()
        val key = java.util.UUID.randomUUID().toString()
        val title = "Flags " + key.take(8)
        val messages = listOf(ChatMessage(key, Role.USER, "Keep this question"),
            ChatMessage(java.util.UUID.randomUUID().toString(), Role.ASSISTANT, "Keep this reply", modelId = fixtureId))
        val chat = runBlocking {
            api.saveConversation(server, session.token, Conversation("", title, messages, modelId = fixtureId))
        }
        check(chat.title == title && chat.messages.map { it.id } == messages.map { it.id })
        try {
            withChat { model ->
                fun action(label: String, pinned: Boolean, archived: Boolean) {
                    await(hasText(title)).performTouchInput { longClick() }
                    await(hasText(label) and isEnabled()).performClick()
                    compose.waitUntil(30_000) {
                        val state = model.state.value
                        val rows = if (archived) state.archivedHistory.orEmpty() else state.history
                        !state.isBusy && rows.any { it.id == chat.id && it.pinned == pinned && it.archived == archived }
                    }
                    val saved = runBlocking { api.loadConversation(server, session.token, chat.id) }
                    check(saved.pinned == pinned && saved.archived == archived)
                    check(saved.messages.map { it.id to it.text } == messages.map { it.id to it.text })
                }
                await(hasContentDescription("Conversations")).performClick()
                action("Pin", pinned = true, archived = false)
                action("Unpin", pinned = false, archived = false)
                await(hasText(title)).performTouchInput { longClick() }
                await(hasText("Archive") and isEnabled()).performClick()
                compose.waitUntil(30_000) {
                    !model.state.value.isBusy && model.state.value.history.none { it.id == chat.id }
                }
                check(runBlocking { api.loadConversation(server, session.token, chat.id) }.archived)
                await(hasContentDescription("History options")).performClick()
                await(hasText("Archived chats")).performClick()
                await(hasText(title)).assertIsDisplayed()
                val search = await(hasContentDescription("Search archive") and hasSetTextAction())
                search.performTextReplacement("no match " + key)
                compose.waitUntil(10_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty() }
                search.performTextReplacement(key.take(8))
                await(hasText(title)).assertIsDisplayed()
                check(model.state.value.archivedHistory.orEmpty().any { it.id == chat.id })
                val changed = "$title revised"
                runBlocking { api.renameConversation(server, session.token, chat.id, changed) }
                await(hasContentDescription("Refresh archive")).assertIsEnabled().performClick()
                await(hasText(changed)).assertIsDisplayed()
                search.assertTextContains(key.take(8))
                runBlocking { api.renameConversation(server, session.token, chat.id, title) }
                await(hasContentDescription("Refresh archive")).assertIsEnabled().performClick()
                await(hasText(title)).assertIsDisplayed()
                action("Restore to history", pinned = false, archived = false)
            }
        } finally {
            runBlocking { api.deleteConversation(server, session.token, chat.id) }
        }
    }

    @Test fun renameAndDeleteFromSidebarPreservesRemoteReply() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val profiles = runBlocking { store.load() }
        val profile = profiles.profiles.single { it.id == profiles.activeId }
        val server = profile.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val session = runBlocking { checkNotNull(store.loadSession(profile)) }
        val api = OpenWebUiApi()
        val key = java.util.UUID.randomUUID().toString()
        val title = "Sidebar " + key.take(8)
        val renamed = "Načrt " + key.take(8)
        val user = ChatMessage(key, Role.USER, "Test question")
        val chat = runBlocking {
            api.saveConversation(server, session.token, Conversation("", title, listOf(user), modelId = fixtureId))
        }
        var removed = false
        try {
            withChat { model ->
                await(hasContentDescription("Conversations")).performClick()
                await(hasText(title)).performTouchInput { longClick() }
                await(hasText("Rename")).performClick()
                val field = await(hasContentDescription("Conversation name") and hasSetTextAction())
                field.performTextReplacement("   ")
                await(hasText("Save name")).assertIsNotEnabled()
                field.performTextReplacement("  $renamed  ")
                val reply = ChatMessage(java.util.UUID.randomUUID().toString(), Role.ASSISTANT,
                    "Reply from another device", modelId = fixtureId)
                runBlocking {
                    api.saveConversation(server, session.token, chat.copy(messages = chat.messages + reply))
                }
                await(hasText("Save name") and isEnabled()).performClick()
                compose.waitUntil(20_000) {
                    !model.state.value.isBusy && model.state.value.history.any { it.id == chat.id && it.title == renamed }
                }
                fun read() = runBlocking { api.loadConversation(server, session.token, chat.id) }
                val saved = read()
                check(saved.title == renamed && saved.messages.last().id == reply.id)
                fun requestDelete() {
                    await(hasText(renamed)).performTouchInput { longClick() }
                    await(hasText("Delete")).performClick()
                    await(hasText("Delete this conversation?")).assertIsDisplayed()
                }
                requestDelete()
                await(hasText("Cancel")).performClick()
                compose.waitUntil(5_000) { compose.onAllNodesWithText("Delete conversation").fetchSemanticsNodes().isEmpty() }
                check(read().id == chat.id)
                requestDelete()
                await(hasText("Delete conversation")).performClick()
                compose.waitUntil(20_000) {
                    !model.state.value.isBusy && model.state.value.history.none { it.id == chat.id }
                }
                val failure = runCatching { read() }.exceptionOrNull()
                check(failure is ApiException && failure.status in listOf(403, 404))
                check(runBlocking { api.getHistory(server, session.token) }.none { it.id == chat.id })
                removed = true
                compose.onNodeWithText(renamed).assertDoesNotExist()
            }
        } finally {
            if (!removed) runBlocking {
                try {
                    api.deleteConversation(server, session.token, chat.id)
                } catch (error: ApiException) {
                    if (error.status !in listOf(403, 404)) throw error
                }
            }
        }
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

    @Test fun deletedBeforeSendDoesNotReplayDraft() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            val server = profile.endpoint
            check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            val user = ChatMessage(java.util.UUID.randomUUID().toString(), Role.USER, "Race fixture")
            val chat = api.saveConversation(server, session.token,
                Conversation("", "Race fixture", listOf(user), modelId = fixtureId))
            var deleted = false
            try {
                withTimeout(30_000) {
                    val model = ClientViewModel(api, store)
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    model.dispatch(ClientAction.OpenConversation(chat.id))
                    model.state.first { !it.isBusy && it.conversation?.id == chat.id }
                    model.dispatch(ClientAction.Draft("Do not replay"))
                    val before = api.getHistory(server, session.token).map { it.id }.toSet() - chat.id
                    api.deleteConversation(server, session.token, chat.id)
                    deleted = true
                    model.dispatch(ClientAction.Send)
                    val after = model.state.first { !it.isBusy }
                    check(after.conversation == null && after.draft == "Do not replay")
                    check(!after.pendingUserSave && after.accountName != null)
                    check(store.loadPendingUserSave(profile, session) == null)
                    check(api.getHistory(server, session.token).map { it.id }.toSet() == before)
                }
            } finally {
                if (!deleted) api.deleteConversation(server, session.token, chat.id)
            }
        }
    }

    @Test fun remoteDeletionKeepsBothDraftsSeparate() = removeRemoteChat(background = true)

    @Test fun liveDeletionKeepsBothDraftsSeparate() = removeRemoteChat(background = false)

    private fun removeRemoteChat(background: Boolean) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val profiles = runBlocking { store.load() }
        val profile = profiles.profiles.single { it.id == profiles.activeId }
        val server = profile.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val session = runBlocking { checkNotNull(store.loadSession(profile)) }
        val api = OpenWebUiApi()
        val user = ChatMessage(java.util.UUID.randomUUID().toString(), Role.USER, "Foreground fixture")
        val chat = runBlocking { api.saveConversation(server, session.token,
            Conversation("", "Foreground fixture", listOf(user), modelId = fixtureId)) }
        var deleted = false
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var model: ClientViewModel
                scenario.onActivity { model = ViewModelProvider(it)[ClientViewModel::class.java] }
                compose.waitUntil(30_000) { !model.state.value.isBusy && model.state.value.models.isNotEmpty() }
                scenario.onActivity { model.dispatch(ClientAction.Draft("Welcome draft")) }
                scenario.onActivity { model.dispatch(ClientAction.OpenConversation(chat.id)) }
                compose.waitUntil(20_000) { !model.state.value.isBusy && model.state.value.conversation?.id == chat.id }
                scenario.onActivity { model.dispatch(ClientAction.Draft("Keep this draft")) }
                if (background) scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                else runBlocking { delay(1_500) }
                runBlocking { OpenWebUiApi().deleteConversation(server, session.token, chat.id) }
                deleted = true
                if (background) scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                compose.waitUntil(10_000) { !model.state.value.isBusy && model.state.value.conversation == null }
                check(model.state.value.draft == "Keep this draft") { "Deleted conversation lost its draft" }
                check(model.state.value.accountName != null && model.state.value.history.none { it.id == chat.id })
                compose.onNodeWithText("Foreground fixture").assertDoesNotExist()
                val swap = await(hasText("Switch draft"))
                swap.assertIsDisplayed()
                if (InstrumentationRegistry.getArguments().getString("captureRecovery") == "true") {
                    val instrumentation = InstrumentationRegistry.getInstrumentation()
                    File(instrumentation.targetContext.cacheDir, "draft-recovery.png").outputStream().use {
                        instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                swap.performClick()
                compose.waitUntil(5_000) { model.state.value.draft == "Welcome draft" }
                await(hasText("Switch draft")).performClick()
                compose.waitUntil(5_000) { model.state.value.draft == "Keep this draft" }
                check(model.state.value.conversation == null)
            }
        } finally {
            if (!deleted) runBlocking { api.deleteConversation(server, session.token, chat.id) }
        }
    }

    @Test fun concurrentReplyRequiresDraftReviewBeforeSending() = reviewConcurrentChange(edit = false)

    @Test fun concurrentEditWithSameIdsRequiresDraftReview() = reviewConcurrentChange(edit = true)

    private fun reviewConcurrentChange(edit: Boolean) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val profile = runBlocking { store.load().let { saved -> saved.profiles.single { it.id == saved.activeId } } }
        val server = profile.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val session = runBlocking { checkNotNull(store.loadSession(profile)) }
        check(runBlocking { store.loadPendingUserSaveEnvelope(profile, session) } == null)
        val other = OpenWebUiApi()
        val user = ChatMessage(java.util.UUID.randomUUID().toString(), Role.USER, "What time is the meeting?")
        val chat = runBlocking { other.saveConversation(server, session.token,
            Conversation("", "Meeting", listOf(user), modelId = fixtureId)) }
        val draft = "Can we move it to Friday?"
        val response = ChatMessage(java.util.UUID.randomUUID().toString(), Role.ASSISTANT,
            "The meeting was cancelled.", modelId = fixtureId)
        try {
            if (edit) runBlocking {
                other.saveConversation(server, session.token, chat.copy(messages = chat.messages +
                    response.copy(text = "The meeting is on Monday.")))
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var model: ClientViewModel
                scenario.onActivity { model = ViewModelProvider(it)[ClientViewModel::class.java] }
                compose.waitUntil(30_000) { !model.state.value.isBusy && model.state.value.models.isNotEmpty() }
                scenario.onActivity { model.dispatch(ClientAction.OpenConversation(chat.id)) }
                compose.waitUntil(20_000) { !model.state.value.isBusy && model.state.value.conversation?.id == chat.id }
                scenario.onActivity { model.dispatch(ClientAction.Draft(draft)) }
                // Pause foreground sync to deterministically race a second client's write with Send.
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                val external = InstrumentationRegistry.getArguments().getString("externalReview")
                val remote = runBlocking {
                    if (external != null) {
                        check(edit && external.matches(Regex("[a-f0-9]{32}")))
                        other.renameConversation(server, session.token, chat.id, "Review $external")
                        return@runBlocking withTimeout(30_000) {
                            var latest: Conversation
                            do {
                                delay(350)
                                latest = other.loadConversation(server, session.token, chat.id)
                            } while (latest.title != "Schedule update" || latest.messages.lastOrNull()?.text != response.text)
                            latest
                        }
                    }
                    val renamed = other.renameConversation(server, session.token, chat.id, "Schedule update")
                    if (edit) {
                        other.request(server, listOf("api", "v1", "chats", chat.id, "messages", response.id),
                            session.token, body = buildJsonObject { put("content", response.text) })
                        other.loadConversation(server, session.token, chat.id)
                    } else other.saveConversation(server, session.token, renamed.copy(messages = renamed.messages + response))
                }
                val before = checkNotNull(model.state.value.conversation)
                if (edit) {
                    check(before.messages.map { it.id } == remote.messages.map { it.id })
                    check(before.messages.last().text != remote.messages.last().text)
                } else {
                    check(before.messages.size == 1)
                }
                scenario.onActivity { model.dispatch(ClientAction.Send) }
                compose.waitUntil(20_000) { !model.state.value.isBusy && model.state.value.notice != null }
                val state = model.state.value
                check(!state.pendingUserSave && !state.isStreaming && state.draft == draft)
                check(state.conversation?.messages == remote.messages && state.conversation?.title == remote.title)
                check(runBlocking { store.loadPendingUserSaveEnvelope(profile, session) } == null)
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                await(hasText("Review your draft", substring = true)).assertIsDisplayed()
                await(hasText(draft)).assertIsDisplayed()
                await(hasText(response.text, substring = true)).assertIsDisplayed()
                val confirmed = runBlocking { other.loadConversation(server, session.token, chat.id) }
                check(confirmed.title == "Schedule update" && confirmed.messages == remote.messages)
                val appearance = model.state.value.appearance
                try {
                    if (InstrumentationRegistry.getArguments().getString("captureConflict") == "true") {
                        for (mode in listOf(Appearance.DARK, Appearance.LIGHT)) {
                            scenario.onActivity { model.dispatch(ClientAction.SetAppearance(mode)) }
                            compose.waitUntil(5_000) { model.state.value.appearance == mode }
                            compose.waitForIdle()
                            android.os.SystemClock.sleep(450)
                            val runner = InstrumentationRegistry.getInstrumentation()
                            File(runner.targetContext.cacheDir, "review-${mode.name}.png").outputStream().use {
                                runner.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                            }
                        }
                    }
                } finally {
                    scenario.onActivity { model.dispatch(ClientAction.SetAppearance(appearance)) }
                }
                await(hasContentDescription("Send message")).assertIsEnabled().performClick()
                compose.waitUntil(60_000) {
                    !model.state.value.isBusy && model.state.value.conversation?.messages?.size == 4
                }
                val sent = runBlocking { other.loadConversation(server, session.token, chat.id) }
                check(sent.messages.take(2) == confirmed.messages && sent.messages.size == 4)
                check(sent.messages[2].text == draft && sent.messages[2].role == Role.USER)
                check(sent.messages.last().role == Role.ASSISTANT && sent.messages.last().text.isNotBlank())
                check(sent.title == confirmed.title && model.state.value.draft.isEmpty())
            }
        } finally {
            runBlocking { other.deleteConversation(server, session.token, chat.id) }
        }
    }

    @Test fun foregroundPicksUpRemoteReplyWithoutLosingDraft() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val profiles = runBlocking { store.load() }
        val profile = profiles.profiles.single { it.id == profiles.activeId }
        val server = profile.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val session = runBlocking { checkNotNull(store.loadSession(profile)) }
        val api = OpenWebUiApi()
        val user = ChatMessage(java.util.UUID.randomUUID().toString(), Role.USER, "Foreground fixture")
        val chat = runBlocking { api.saveConversation(server, session.token,
            Conversation("", "Foreground fixture", listOf(user), modelId = fixtureId)) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var model: ClientViewModel
                scenario.onActivity { model = ViewModelProvider(it)[ClientViewModel::class.java] }
                compose.waitUntil(30_000) { !model.state.value.isBusy && model.state.value.models.isNotEmpty() }
                scenario.onActivity { model.dispatch(ClientAction.OpenConversation(chat.id)) }
                compose.waitUntil(20_000) { !model.state.value.isBusy && model.state.value.conversation?.id == chat.id }
                scenario.onActivity { model.dispatch(ClientAction.Draft("Keep this draft")) }
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                val response = ChatMessage(java.util.UUID.randomUUID().toString(), Role.ASSISTANT,
                    "Reply from another client", modelId = fixtureId)
                runBlocking { OpenWebUiApi().saveConversation(server, session.token,
                    chat.copy(messages = chat.messages + response)) }
                check(model.state.value.conversation?.messages?.size == 1)
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                compose.waitUntil(10_000) { model.state.value.conversation?.messages?.lastOrNull()?.id == response.id }
                await(hasText(response.text)).assertIsDisplayed()
                // Let the resume and initial subscription reads settle before editing.
                runBlocking { delay(1_500) }
                val edited = "Edited while the chat stayed open"
                runBlocking {
                    OpenWebUiApi().request(server, listOf("api", "v1", "chats", chat.id, "messages", response.id),
                        session.token, body = buildJsonObject { put("content", edited) })
                }
                compose.waitUntil(8_000) { model.state.value.conversation?.messages?.lastOrNull()?.text == edited }
                await(hasText(edited)).assertIsDisplayed()
                check(model.state.value.conversation?.messages?.size == 2)
                check(model.state.value.draft == "Keep this draft")
                check(runBlocking { api.loadConversation(server, session.token, chat.id) }.messages.size == 2)
            }
        } finally {
            runBlocking { api.deleteConversation(server, session.token, chat.id) }
        }
    }

    /** A second client starts a real Open WebUI 0.14 background run with its own Socket.IO connection. */
    @Test fun reorderedLocalFollowUpsSendOnce() = localFollowUps(keepDraft = false)

    @Test fun newDraftPausesLocalFollowUps() = localFollowUps(keepDraft = true)

    private fun localFollowUps(keepDraft: Boolean) {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ClientStore(context)
        val profile = runBlocking { store.load().let { saved -> saved.profiles.single { it.id == saved.activeId } } }
        check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080" && profile.endpoint.allowInsecure)
        val session = runBlocking { checkNotNull(store.loadSession(profile)) }
        val api = OpenWebUiApi()
        val first = "Show the slow queue demo"
        val ordered = listOf("Second note", "First note")
        var ours: String? = null
        try {
            withChat { model ->
                fun dispatch(action: ClientAction) = compose.runOnUiThread { model.dispatch(action) }
                val ready = model.state.value
                check(ready.conversation == null && ready.draftAttachments.isEmpty() && !ready.pendingUserSave)
                dispatch(ClientAction.SelectModel(fixtureId))
                check(model.state.value.selectedModel?.id == fixtureId)
                dispatch(ClientAction.Draft(first))
                dispatch(ClientAction.Send)
                compose.waitUntil(30_000) { model.state.value.isStreaming }
                val chat = checkNotNull(model.state.value.conversation)
                check(chat.messages.first().text == first && chat.id.isNotBlank())
                ours = chat.id
                for (note in ordered.reversed()) {
                    dispatch(ClientAction.Draft(note))
                    await(hasText("Queue")).performClick()
                    check(model.state.value.draft.isEmpty())
                }
                await(hasText("2 queued")).performClick()
                await(hasContentDescription("Move follow-up 2 earlier")).performClick()
                check(model.state.value.chatQueue.map { it.text } == ordered)
                if (keepDraft) dispatch(ClientAction.Draft("Keep this new draft"))
                if (args.getString("captureQueue") == "true") {
                    compose.waitForIdle()
                    android.os.SystemClock.sleep(400)
                    File(context.cacheDir, "queue-local.png").outputStream().use {
                        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
                            .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                await(hasContentDescription("Close follow-ups")).performClick()
                compose.waitUntil(90_000) {
                    val state = model.state.value
                    !state.isBusy && (keepDraft || state.conversation?.messages?.size == 4 || state.notice != null)
                }
                val finished = model.state.value
                check(finished.notice == null && !finished.pendingUserSave) { "Unexpected save state: ${finished.notice}" }
                val saved = runBlocking { api.loadConversation(profile.endpoint, session.token, chat.id) }
                check(saved.messages[1].text.contains("## Section 20"))
                val expected = if (keepDraft) listOf(first) else listOf(first, ordered.joinToString("\n\n"))
                check(saved.messages.filter { it.role == Role.USER }.map { it.text } == expected)
                check(saved.messages.size == expected.size * 2 && saved.messages.last().role == Role.ASSISTANT)
                if (keepDraft) {
                    check(finished.draft == "Keep this new draft" && finished.chatQueue.map { it.text } == ordered)
                    await(hasText("2 paused")).assertIsDisplayed()
                    dispatch(ClientAction.Draft(""))
                } else check(finished.draft.isEmpty() && finished.chatQueue.isEmpty())
                dispatch(ClientAction.NewChat)
                if (ready.selectedModel != null) dispatch(ClientAction.SelectModel(checkNotNull(ready.selectedModel).id))
                dispatch(ClientAction.Draft(ready.draft))
            }
        } finally {
            ours?.let { runBlocking { api.deleteConversation(profile.endpoint, session.token, it) } }
        }
    }

    @Test fun removesServerFollowUpBeforeProcessing() = followServerReply(stop = false, queue = true, remove = true)

    @Test fun queuesFollowUpDuringRealBackgroundRun() = followServerReply(stop = false, queue = true)

    @Test fun followsRealBackgroundRunToCompletion() = followServerReply(stop = false)

    @Test fun terminalSocketEventInterruptsReadBackoff() = followServerReply(stop = false, isolate = true)

    @Test fun reconnectFindsCompletionMissedWhileOffline() =
        followServerReply(stop = false, isolate = true, reconnect = true)

    @Test fun stopsRealBackgroundRunAcrossDevices() = followServerReply(stop = true)

    @Test fun stopsLegacyServerTask() = followServerReply(stop = true, legacy = true)

    private fun followServerReply(stop: Boolean, legacy: Boolean = false, queue: Boolean = false, remove: Boolean = false,
                                  isolate: Boolean = false, reconnect: Boolean = false) {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(if (legacy) args.getString("stopTaskLab") == "true" && args.getString("sessionPort") == "18081"
            else args.getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ClientStore(context)
        runBlocking(Dispatchers.Main) {
            val api = OpenWebUiApi()
            val server = ServerEndpoint("http://10.0.2.2:" + if (legacy) "18081" else "18080", allowInsecure = true)
            var selected = fixtureId
            val session = if (legacy) {
                val file = File(context.applicationInfo.dataDir, "browser-session-lab.json")
                val credentials = try { JSONObject(file.readText()) } finally { check(file.delete()) }
                selected = credentials.getString("model")
                api.signIn(server, credentials.getString("email"), credentials.getString("password"))
            } else {
                val profiles = store.load()
                val profile = profiles.profiles.single { it.id == profiles.activeId }
                check(profile.endpoint.baseUrl.trimEnd('/') == server.baseUrl)
                checkNotNull(store.loadSession(profile))
            }
            if (legacy) check(api.getModels(server, session.token).any { it.id == selected })
            val url = endpointUrl(server, listOf("ws", "socket.io", ""),
                mapOf("EIO" to "4", "transport" to "websocket"))
            val ready = CompletableDeferred<String>()
            val socket = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                .retryOnConnectionFailure(false).build().newWebSocket(Request.Builder().url(url).build(),
                    object : WebSocketListener() {
                        override fun onMessage(webSocket: WebSocket, text: String) {
                            when {
                                text == "2" -> webSocket.send("3")
                                text.startsWith("0{") -> webSocket.send("40" + buildJsonObject { put("token", session.token) })
                                text.startsWith("40{") -> ready.complete(
                                    Json.parseToJsonElement(text.drop(2)).jsonObject.requiredString("sid"))
                            }
                        }
                    })
            var created: String? = null
            var activity: ActivityScenario<MainActivity>? = null
            val previous = store.load()
            val testProfile = if (legacy) ServerProfile(java.util.UUID.randomUUID().toString(),
                "Task cancellation lab", server, "0.13.5", selected) else null
            try {
                if (testProfile != null) {
                    store.saveProfiles(previous.profiles + testProfile, testProfile.id)
                    store.saveSession(testProfile, session)
                }
                withTimeout(if (remove) 150_000L else 90_000L) {
                    val sid = withTimeout(8_000) { ready.await() }
                    val question = if (remove) "Show the slow queue demo" else "Show the scroll demo"
                    val answerId = java.util.UUID.randomUUID().toString()
                    val body = buildJsonObject {
                        put("model", selected)
                        put("stream", true)
                        put("session_id", sid)
                        put("parent_id", JsonNull)
                        put("id", answerId)
                        putJsonObject("user_message") {
                            put("id", java.util.UUID.randomUUID().toString())
                            put("role", "user")
                            put("content", question)
                            put("parentId", JsonNull)
                            put("timestamp", System.currentTimeMillis() / 1000)
                        }
                        putJsonArray("messages") {
                            addJsonObject { put("role", "user"); put("content", question) }
                        }
                    }
                    // Keep the initiating socket independent. Only interrupt the observer, never generation.
                    val opened = CompletableDeferred<String>()
                    val disconnected = CompletableDeferred<Unit>()
                    val resume = CompletableDeferred<Unit>()
                    val wake = CompletableDeferred<Long>()
                    var outages = 0
                    val reader = object : OpenWebUiGateway by api, ChatChanges {
                        override fun changes(server: ServerEndpoint, token: String, openChat: Flow<String?>) = flow {
                            val feed = api.changes(server, token, openChat)
                            if (reconnect) {
                                channelFlow {
                                    val initial = launch { feed.collect { send(it) } }
                                    opened.await()
                                    initial.cancelAndJoin()
                                }.collect { emit(it) }
                                disconnected.complete(Unit)
                                resume.await()
                            }
                            feed.collect { change ->
                                if (!opened.isCompleted) emit(change)
                                else if ((if (reconnect) change.id == null else change.terminal) &&
                                    change.affects(opened.await()) && wake.complete(android.os.SystemClock.elapsedRealtime())) {
                                    emit(change)
                                }
                            }
                        }

                        override suspend fun loadConversation(server: ServerEndpoint, token: String, id: String): Conversation {
                            if (opened.isCompleted && !wake.isCompleted && id == opened.await()) {
                                outages++
                                throw ApiException(null, "Lab read outage", offline = true)
                            }
                            return api.loadConversation(server, token, id)
                        }
                    }
                    val model = if (stop || queue) withContext(Dispatchers.IO) {
                        val scenario = ActivityScenario.launch(MainActivity::class.java)
                        activity = scenario
                        lateinit var instance: ClientViewModel
                        scenario.onActivity { instance = ViewModelProvider(it)[ClientViewModel::class.java] }
                        instance
                    } else ClientViewModel(if (isolate) reader else api, store)
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    val originalAppearance = model.state.value.appearance
                    if (queue && args.getString("queueTheme") == "light") model.dispatch(ClientAction.SetAppearance(Appearance.LIGHT))
                    val welcomeDraft = model.state.value.draft
                    check(model.state.value.activeProfile?.endpoint?.baseUrl == server.baseUrl)
                    val observer = if (stop || queue) null else launch { model.watchVisibleConversation() }
                    try {
                        delay(1_500) // Allow the initial subscription and history read to settle.
                        val started = api.request(server, listOf("api", "chat", "completions"),
                            session.token, body = body).objectValue()
                        val id = started.requiredString("chat_id")
                        created = id
                        val idsKey = if (legacy) "task_ids" else "run_ids"
                        val ids = checkNotNull(started[idsKey]).jsonArray
                        check(ids.size == 1)
                        if (!legacy) {
                            val listed = withTimeout(6_000) {
                                model.state.first { state -> state.history.count { it.id == id } == 1 }
                            }
                            check(listed.conversation == null && listed.draft == welcomeDraft)
                        }
                        model.dispatch(ClientAction.OpenConversation(id))
                        val initial = model.state.first { !it.isBusy }
                        check(initial.conversation?.id == id && initial.activeServerRuns == 1) {
                            "Expected active lab run (open=${initial.conversation?.id == id}, count=${initial.activeServerRuns})"
                        }
                        if (queue) {
                            fun captureQueue(stage: String) {
                                if (args.getString("captureQueue") != "true") return
                                compose.waitForIdle()
                                android.os.SystemClock.sleep(300)
                                File(context.cacheDir, "queue-$stage.png").outputStream().use {
                                    InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
                                        .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                                }
                            }
                            val next = "Second question from Android"
                            model.dispatch(ClientAction.Draft(next))
                            check(model.state.value.canQueueOnServer()) {
                                "Unexpected queue eligibility: done=${initial.conversation?.messages?.lastOrNull()?.serverDone}, editable=${initial.conversation?.supportsBranchEdits}"
                            }
                            withContext(Dispatchers.IO) {
                                await(hasText("Queue on server")).assertIsEnabled()
                                captureQueue("ready")
                                await(hasText("Queue on server")).performClick()
                            }
                            val submitted = model.state.first { !it.isBusy }
                            check(!submitted.pendingUserSave && submitted.draft.isEmpty()) { "Submission failed: ${submitted.notice}" }
                            val updated = checkNotNull(submitted.conversation)
                            check(updated.pendingTurns.any { it.text == next } || updated.messages.any { it.text == next })
                            model.dispatch(ClientAction.Draft("Keep this draft"))
                            if (remove) {
                                val pending = updated.pendingTurns.single { it.text == next }
                                withContext(Dispatchers.IO) {
                                    await(hasText("1 queued")).performClick()
                                    await(hasContentDescription("Remove server follow-up 1")).assertIsEnabled()
                                    captureQueue("sheet")
                                    await(hasContentDescription("Remove server follow-up 1")).performClick()
                                    await(hasText("Remove queued message?")).assertIsDisplayed()
                                    captureQueue("confirm")
                                    await(hasText("Remove")).performClick()
                                }
                                val after = model.state.first { !it.isBusy && it.conversation?.pendingTurns?.isEmpty() == true }
                                check(after.draft == "Keep this draft" && after.notice == null)
                                val history = api.loadConversation(server, session.token, id)
                                check(history.pendingTurns.isEmpty() && history.messages.none { it.id == pending.id || it.text == next })
                                check(history.messages.last().id == answerId)
                                model.state.first { it.activeServerRuns == 0 }
                                check(api.loadConversation(server, session.token, id).messages.last().text.contains("## Section 20"))
                                return@withTimeout
                            }
                            val complete = model.state.first { snapshot ->
                                val turns = snapshot.conversation?.messages.orEmpty()
                                turns.any { it.role == Role.USER && it.text == next } &&
                                    turns.lastOrNull()?.role == Role.ASSISTANT && turns.last().text.isNotBlank() &&
                                    snapshot.activeServerRuns == 0
                            }
                            check(complete.draft == "Keep this draft")
                            withContext(Dispatchers.IO) { captureQueue("completed") }
                            val saved = api.loadConversation(server, session.token, id)
                            check(saved.pendingTurns.isEmpty() && saved.messages.count { it.text == next } == 1)
                            check(saved.messages.last().text == complete.conversation?.messages?.last()?.text)
                            return@withTimeout
                        }
                        model.dispatch(ClientAction.Draft("Keep this draft"))
                        if (isolate) {
                            opened.complete(id)
                            if (reconnect) {
                                disconnected.await()
                                while (api.loadConversation(server, session.token, id).messages.lastOrNull()?.serverDone != true)
                                    delay(400)
                                check(model.state.value.activeServerRuns == 1)
                                resume.complete(Unit)
                            }
                            val signal = withTimeout(30_000) { wake.await() }
                            check(outages > 0) { "Run did not reach the simulated outage" }
                            withTimeout(2_000) { model.state.first { it.activeServerRuns == 0 } }
                            android.util.Log.i("OwuiSocketLab", "reconnect=$reconnect outages=$outages " +
                                "signalToFinalMs=${android.os.SystemClock.elapsedRealtime() - signal}")
                        }
                        if (stop) {
                            val runs = checkNotNull(initial.serverRuns)
                            check(runs.protocol == if (legacy) RunProtocol.TASKS else RunProtocol.RUNS)
                            check(runs.ids.single() == ids.single().jsonPrimitive.content)
                            val stopAction = ClientAction.CancelServerRuns(runs, initial.sessionGeneration)
                            model.dispatch(stopAction.copy(generation = initial.sessionGeneration + 1))
                            model.dispatch(stopAction.copy(expected = runs.copy(ids = setOf("different"))))
                            check(!model.state.value.isBusy)
                            delay(1_500)
                            check(api.activeRuns(server, session.token, id) == runs)
                            withContext(Dispatchers.IO) {
                                fun capture(name: String) {
                                    if (!legacy && args.getString("captureStop") != "true") return
                                    compose.waitForIdle()
                                    android.os.SystemClock.sleep(350)
                                    File(context.cacheDir, if (legacy) "legacy-$name" else name).outputStream().use {
                                        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
                                            .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                                    }
                                }
                                capture("stop-live.png")
                                await(hasText("Stop")).performClick()
                                await(hasText("Stop replies across devices?")).assertIsDisplayed()
                                capture("stop-live-confirm.png")
                                await(hasText("Stop replies")).performClick()
                            }
                            val stopped = withTimeout(5_000) {
                                model.state.first { !it.isBusy && it.notice == "No replies are running in this chat." }
                            }
                            check(stopped.activeServerRuns == 0) { "Server cancellation unconfirmed" }
                            check(stopped.draft == "Keep this draft" && stopped.conversation?.id == id)
                            check(api.activeRuns(server, session.token, id).ids.isEmpty())
                            val saved = api.loadConversation(server, session.token, id)
                            check(saved.messages.last().id == answerId && !saved.messages.last().text.contains("## Section 20"))
                            return@withTimeout
                        }
                        val finished = model.state.first { it.activeServerRuns == 0 }
                        val answer = checkNotNull(finished.conversation).messages.last()
                        check(answer.id == answerId && answer.text.contains("## Section 20")) { "Missing final section" }
                        check(finished.draft == "Keep this draft")
                        check(api.loadConversation(server, session.token, id).messages.last().text == answer.text)
                    } finally {
                        if (model.state.value.appearance != originalAppearance) model.dispatch(ClientAction.SetAppearance(originalAppearance))
                        observer?.cancelAndJoin()
                    }
                }
            } finally {
                socket.cancel()
                try {
                    withContext(Dispatchers.IO) { activity?.close() }
                } finally {
                    try {
                        created?.let { api.deleteConversation(server, session.token, it) }
                    } finally {
                        if (testProfile != null) {
                            val latest = store.load()
                            store.saveProfiles(latest.profiles.filterNot { it.id == testProfile.id },
                                if (latest.activeId == testProfile.id) previous.activeId else latest.activeId)
                        }
                    }
                }
            }
        }
    }

    @Test fun activeServerRunPreservesDraftAndRefreshes() = monitorRun(automatic = false)

    @Test fun activeRunReconcilesAfterTransientFailure() = monitorRun(automatic = true)

    @Test fun leavingChatCancelsPendingRead() = monitorRun(automatic = true, leave = true)

    private fun monitorRun(automatic: Boolean, leave: Boolean = false) {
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
            var polls = 0
            val checking = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Unit>()
            val gateway = object : OpenWebUiGateway by api {
                override suspend fun activeRuns(server: ServerEndpoint, token: String, chatId: String): ServerRuns {
                    val observed = api.activeRuns(server, token, chatId)
                    if (!automatic && !running) {
                        // Complete on another client just as the refresh discovers no active runs.
                        val reply = ChatMessage(java.util.UUID.randomUUID().toString(), Role.ASSISTANT,
                            "Finished during refresh", modelId = fixtureId)
                        api.saveConversation(server, token, chat.copy(messages = chat.messages + reply))
                    }
                    if (automatic && ++polls == 2) {
                        checking.complete(Unit)
                        if (leave) {
                            try { awaitCancellation() } finally { cancelled.complete(Unit) }
                        }
                        throw ApiException(null, "Temporary outage", offline = true)
                    }
                    return observed.copy(ids = if (running) setOf("fixture") else emptySet())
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
                    val watcher = if (automatic) launch { model.watchVisibleConversation() } else null
                    try {
                        if (automatic) {
                            checking.await()
                            if (leave) {
                                model.dispatch(ClientAction.NewChat)
                                cancelled.await()
                                check(model.state.value.conversation == null && writes == 0)
                                return@withTimeout
                            }
                            val response = ChatMessage(java.util.UUID.randomUUID().toString(), Role.ASSISTANT,
                                "Finished elsewhere", modelId = fixtureId)
                            api.saveConversation(profile.endpoint, session.token, chat.copy(messages = chat.messages + response))
                            check(model.state.value.activeServerRuns == 1 && !model.state.value.isBusy)
                        }
                        running = false
                        if (!automatic) model.dispatch(ClientAction.RefreshConversation(chat.id))
                        val done = model.state.first { !it.isBusy && it.activeServerRuns == 0 }
                        if (automatic) {
                            check(done.conversation?.messages?.last()?.text == "Finished elsewhere")
                            check(polls >= 3)
                        } else {
                            check(done.conversation?.messages?.last()?.text == "Finished during refresh")
                        }
                        check(done.draft == "Keep this draft" && writes == 0)
                    } finally {
                        watcher?.cancelAndJoin()
                    }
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

    @Test fun manageSnapshotFromChatMenu() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("shareLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ClientStore(context)
        val profiles = runBlocking { store.load() }
        val server = profiles.profiles.single { it.id == profiles.activeId }.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val session = runBlocking { checkNotNull(store.loadSession(profiles.profiles.single { it.id == profiles.activeId })) }
        val api = OpenWebUiApi()
        val sharing = ChatSharing(server) { path, body, delete ->
            api.sharingRequest(server, session.token, path, body, delete)
        }
        val seed = ChatMessage(java.util.UUID.randomUUID().toString(), Role.USER, "Synthetic snapshot test")
        val chat = runBlocking { api.saveConversation(server, session.token,
            Conversation("", "Sharing test", listOf(seed), modelId = fixtureId)) }
        fun read() = runBlocking { sharing.read(chat.id) }
        fun tap(label: String) = await(hasText(label) and hasClickAction()).performClick()
        fun capture(stage: String) {
            compose.waitForIdle()
            android.os.SystemClock.sleep(350)
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(context.cacheDir, "share-$stage.png").outputStream().use {
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
        try {
            withChat { model ->
                compose.runOnUiThread { model.dispatch(ClientAction.OpenConversation(chat.id)) }
                compose.waitUntil(20_000) { !model.state.value.isBusy && model.state.value.conversation?.id == chat.id }
                await(hasContentDescription("Chat options")).performClick()
                tap("Share chat")
                await(hasText("Create restricted link")).assertIsDisplayed()
                capture("create")
                tap("Create restricted link")
                await(hasText("Copy link")).assertIsDisplayed()
                val initial = read()
                val link = checkNotNull(initial.link)
                check(initial.audience == LinkAudience.RESTRICTED)
                capture("manage")
                val outgoing = com.maticcm.openwebuiclient.ui.chatLinkClip(link)
                check(outgoing.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true)
                tap("Copy link")
                await(hasText("Link copied")).assertIsDisplayed()
                compose.runOnUiThread {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    val clip = checkNotNull(clipboard.primaryClip)
                    check(clip.getItemAt(0)?.text?.toString() == link)
                    // The emulator mirrors the host clipboard back as a new clip with different metadata.
                    if (clip.description.label == outgoing.description.label) {
                        check(clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true)
                    } else {
                        check(clip.description.extras?.getBoolean("com.android.systemui.SUPPRESS_CLIPBOARD_OVERLAY") == true)
                        android.util.Log.i("ShareLab", "Host clipboard mirror replaced the app clip")
                    }
                    if (Build.VERSION.SDK_INT >= 28) clipboard.clearPrimaryClip()
                }
                tap("Open shared link")
                await(hasText("Shared conversation")).assertIsDisplayed()
                check(compose.onAllNodesWithText(seed.text).fetchSemanticsNodes().isNotEmpty())
                capture("preview")
                await(hasContentDescription("Back to sharing")).performClick()
                tap("Everyone on this server")
                await(hasText("Change access?")).assertIsDisplayed()
                capture("confirm")
                tap("Cancel")
                check(read() == initial)
                tap("Everyone on this server")
                tap("Confirm")
                await(hasText("Everyone on this server") and isSelected()).assertIsDisplayed()
                check(read().audience == LinkAudience.MEMBERS)
                tap("Restricted")
                tap("Confirm")
                await(hasText("Restricted") and isSelected()).assertIsDisplayed()
                check(read().audience == LinkAudience.RESTRICTED)
                tap("Update snapshot")
                tap("Confirm")
                await(hasText("Revoke link") and isEnabled()).assertIsDisplayed()
                check(read().link == link)
                val path = listOf("api", "v1", "chats", "share", link.substringAfterLast('/'))
                val snapshot = runBlocking { api.request(server, path, session.token) }
                check(snapshot.toString().contains(seed.text))
                tap("Revoke link")
                tap("Revoke")
                await(hasText("Create restricted link")).assertIsDisplayed()
                check(read().link == null)
                val denied = runBlocking {
                    try {
                        api.request(server, path, session.token)
                        false
                    } catch (failure: ApiException) {
                        failure.status in setOf(401, 403, 404)
                    }
                }
                check(denied) { "Revoked snapshot still resolves" }
                check(runBlocking { api.loadConversation(server, session.token, chat.id) }.messages.single().id == seed.id)
            }
        } finally {
            runBlocking {
                try {
                    val current = sharing.read(chat.id)
                    if (current.link != null) sharing.revoke(current)
                } finally {
                    api.deleteConversation(server, session.token, chat.id)
                }
            }
        }
    }

    @Test fun stopOllamaFromComposer() = composerInterruption(disconnect = false)

    @Test fun reloadTruncatedReplyFromComposer() = composerInterruption(disconnect = true)

    private fun composerInterruption(disconnect: Boolean) {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("chatBetaLab") == "true" && (disconnect || args.getString("ollamaLab") == "true"))
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ClientStore(context)
        val profiles = runBlocking { store.load() }
        val server = profiles.profiles.single { it.id == profiles.activeId }
        check(server.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val session = runBlocking { checkNotNull(store.loadSession(server)) }
        val api = OpenWebUiApi()
        val modelId = if (disconnect) fixtureId else "qwen3:8b"
        val prompt = if (disconnect) "Show the interrupted demo" else
            "Write a numbered list of 200 distinct trees with a sentence describing each. /no_think"
        val seed = ChatMessage(java.util.UUID.randomUUID().toString(), Role.USER, "Stream test")
        val reply = ChatMessage(java.util.UUID.randomUUID().toString(), Role.ASSISTANT, "Ready.", modelId = modelId)
        val chat = runBlocking { api.saveConversation(server.endpoint, session.token,
            Conversation("", "Stream test", listOf(seed, reply), modelId = modelId)) }
        fun read() = runBlocking { api.loadConversation(server.endpoint, session.token, chat.id) }
        fun capture(name: String) {
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(context.cacheDir, "$name.png").outputStream().use {
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
        try {
            withChat { model ->
                fun dispatch(action: ClientAction) = compose.runOnUiThread { model.dispatch(action) }
                val welcome = model.state.value.draft
                dispatch(ClientAction.OpenConversation(chat.id))
                compose.waitUntil(20_000) { !model.state.value.isBusy && model.state.value.conversation?.id == chat.id }
                check(model.state.value.selectedModel?.id == modelId)
                await(hasContentDescription("Message")).performTextInput(prompt)
                await(hasContentDescription("Send message")).performClick()
                if (disconnect) {
                    await(hasText("Reload")).assertIsDisplayed()
                    val interrupted = model.state.value
                    check(interrupted.staleConversation && interrupted.conversation?.unconfirmedReply == true)
                    check(interrupted.conversation?.messages?.last()?.text?.startsWith("## A readable") == true)
                    check(read().messages.size == 3)
                    capture("truncated-reply")
                    await(hasText("Reload")).performClick()
                    await(hasText("Reload from server?")).assertIsDisplayed()
                    capture("truncated-reload")
                    await(hasText("Discard and reload")).performClick()
                    compose.waitUntil(20_000) { !model.state.value.isBusy && !model.state.value.staleConversation }
                    check(model.state.value.conversation?.messages?.size == 3)
                    check(read().messages.single { it.text == prompt }.role == Role.USER)
                } else {
                    compose.waitUntil(90_000) {
                        val state = model.state.value
                        val assistant = state.conversation?.messages?.lastOrNull()
                        state.isStreaming && assistant?.role == Role.ASSISTANT &&
                            (assistant.text.length > 40 || assistant.reasoning.length > 120)
                    }
                    val stop = await(hasContentDescription("Stop generation"))
                    capture("ollama-stream")
                    stop.performClick()
                    compose.waitUntil(20_000) { !model.state.value.isBusy }
                    val state = model.state.value
                    check(state.notice == "Generation stopped. The partial response was saved.")
                    val partial = checkNotNull(state.conversation).messages.last()
                    check(partial.role == Role.ASSISTANT && (partial.text.isNotBlank() || partial.reasoning.isNotBlank()))
                    val saved = read().messages
                    check(saved.size == 4 && saved.last().id == partial.id && saved.last().text == partial.text)
                    check(saved.last().reasoning == partial.reasoning)
                    await(hasText("Generation stopped. The partial response was saved.")).assertIsDisplayed()
                    compose.onNodeWithContentDescription("Stop generation").assertDoesNotExist()
                    await(hasContentDescription("Message")).performTextInput("Continue")
                    await(hasContentDescription("Send message")).assertIsEnabled()
                    await(hasContentDescription("Message")).performTextClearance()
                    capture("ollama-stopped")
                }
                dispatch(ClientAction.NewChat)
                check(model.state.value.draft == welcome)
            }
        } finally {
            runBlocking { api.deleteConversation(server.endpoint, session.token, chat.id) }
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
                        check(stopped.conversation?.recovery == ReplyRecovery.LOCAL_COPY)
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

    @Test fun directAppendReadsBackLostReceiptsWithoutReposting() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            val server = profile.endpoint
            check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val token = checkNotNull(store.loadSession(profile)).token
            val api = OpenWebUiApi()
            fun node(role: Role, text: String) = ChatMessage(java.util.UUID.randomUUID().toString(), role, text)
            val first = node(Role.USER, "First turn")
            val initial = api.saveConversation(server, token,
                Conversation("", "Receipt lab", listOf(first), modelId = fixtureId))
            try {
                var writes = 0
                val repo = ConversationRepository(ConversationTransport { path, body, delete ->
                    check(path == listOf(initial.id) && !delete)
                    val result = api.request(server, listOf("api", "v1", "chats") + path, token, body = body)
                    if (body != null) {
                        writes++
                        throw ApiException(null, "Simulated dropped receipt")
                    }
                    result
                }) { null }
                var chat = initial
                val turns = listOf(node(Role.ASSISTANT, "One"), node(Role.USER, "Next"), node(Role.ASSISTANT, "Two"))
                for (turn in turns) chat = repo.append(chat, turn, fixtureId, System.currentTimeMillis())
                check(writes == turns.size)
                val actual = repo.load(initial.id).messages
                check(actual.map { it.id } == (listOf(first) + turns).map { it.id })
                check(actual.map { it.text } == listOf("First turn", "One", "Next", "Two"))
            } finally {
                api.deleteConversation(server, token, initial.id)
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
            val original = profiles.profiles.single { it.id == profiles.activeId }
            val profile = original.copy(id = java.util.UUID.randomUUID().toString(), name = "Lost write lab")
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            var session = checkNotNull(store.loadSession(original))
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
                override suspend fun recoveryCandidates(server: ServerEndpoint, token: String): List<String> {
                    if (blockHistory) throw ApiException(null, "History offline", offline = true)
                    return api.recoveryCandidates(server, token)
                }
                override fun streamReply(server: ServerEndpoint, token: String, modelId: String, messages: List<ChatMessage>): Flow<ReplyEvent> = flow {
                    streams++
                    emit(ReplyEvent.Text("Unexpected generation"))
                }
            }
            try {
                store.saveProfiles(profiles.profiles + profile, profile.id)
                store.saveSession(profile, session)
                session = checkNotNull(store.loadSession(profile))
                check(store.loadPendingUserSaveEnvelope(profile, session) == null)
                var model = ClientViewModel(uncertain, store)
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
                    model.flushDrafts()
                    while (store.loadUnsent(profile, session).none { it.chatId == other.id && it.text == "Unrelated draft" }) {
                        delay(100)
                    }
                    model = ClientViewModel(uncertain, store)
                    model.state.first { !it.isBusy && it.pendingUserSave }
                    model.dispatch(ClientAction.OpenConversation(other.id))
                    val reopened = model.state.first { !it.isBusy && it.conversation?.id == other.id }
                    check(reopened.draft == "Unrelated draft" && reopened.pendingUserSave)
                    if (!existing) {
                        blockHistory = true
                        model.dispatch(ClientAction.CheckPendingUserSave)
                        model.state.first { !it.isBusy && it.notice?.contains("Could not confirm") == true }
                        check(model.state.value.pendingUserSave && model.state.value.draft == "Unrelated draft" && writes == 1)
                        blockHistory = false
                    }
                    // A second client edits the committed node without changing its ID.
                    // Only mutate the synthetic prompt created by this test.
                    val target = checkNotNull(chatId)
                    val node = api.loadConversation(profile.endpoint, session.token, target).messages.last()
                    check(node.role == Role.USER && node.text == prompt)
                    val route = listOf("api", "v1", "chats", target, "messages", node.id)
                    api.request(profile.endpoint, route, session.token, body = buildJsonObject { put("content", "Edited remotely") })
                    model.dispatch(ClientAction.CheckPendingUserSave)
                    val changed = model.state.first { !it.isBusy && it.notice?.contains("Could not confirm") == true }
                    check(changed.pendingUserSave && changed.draft == "Unrelated draft" && writes == 1 && streams == 0)
                    check(store.loadPendingUserSaveEnvelope(profile, session) != null)
                    api.request(profile.endpoint, route, session.token, body = buildJsonObject { put("content", prompt) })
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
                store.saveProfiles(profiles.profiles, original.id)
                store.saveSession(profile, null)
                chatId?.let { api.deleteConversation(profile.endpoint, session.token, it) }
                api.deleteConversation(profile.endpoint, session.token, other.id)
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
