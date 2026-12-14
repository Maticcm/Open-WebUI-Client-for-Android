package com.maticcm.openwebuiclient

import android.os.Process
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Separate instrumentation processes exercise a real server-owned response. */
class BackgroundTurnLabTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun lostReceiptRestoresTheRunBeforeUnlockingSend() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("backgroundStage") == "lost")
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking(Dispatchers.Main) {
            val saved = store.load()
            val original = saved.profiles.single { it.id == saved.activeId }
            val server = original.endpoint
            check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(original))
            val api = OpenWebUiApi()
            val lab = original.copy(id = UUID.randomUUID().toString(), version = api.probe(server),
                name = "Lost receipt lab", defaultModelId = "fixture-model")
            var receipt: ServerRuns? = null
            var writes = 0
            val connected = CompletableDeferred<Unit>()
            val gateway = object : OpenWebUiGateway by api, BackgroundTurns, ChatChanges {
                override fun changes(server: ServerEndpoint, token: String, openChat: Flow<String?>) =
                    api.changes(server, token, openChat).onEach { if (it.id == null) connected.complete(Unit) }

                override suspend fun prepareBackgroundTurn(server: ServerEndpoint, token: String, previous: Conversation?,
                    model: String, user: ChatMessage, answerId: String): suspend () -> ServerRuns {
                    val submit = api.prepareBackgroundTurn(server, token, previous, model, user, answerId)
                    return {
                        writes++
                        receipt = submit()
                        throw ApiException(null, "Simulated lost acknowledgement", offline = true)
                    }
                }
            }
            var observer: Job? = null
            try {
                store.saveProfiles(saved.profiles + lab, lab.id)
                store.saveSession(lab, session)
                val model = ClientViewModel(gateway, store)
                withTimeout(45_000) {
                    observer = launch { model.watchVisibleConversation() }
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    connected.await()
                    model.dispatch(ClientAction.Draft("Show the scroll demo"))
                    val action = checkNotNull(model.state.value.backgroundAction())
                    model.dispatch(action)
                    model.state.first { !it.isBusy && it.pendingUserSave }
                    val owner = checkNotNull(store.loadSession(lab))
                    check(store.loadPendingUserSaveEnvelope(lab, owner) != null)
                    model.dispatch(action)
                    model.dispatch(ClientAction.Send)
                    check(writes == 1)
                    model.dispatch(ClientAction.CheckPendingUserSave)
                    val recovered = model.state.first { !it.isBusy && !it.pendingUserSave }
                    check(recovered.serverRuns == checkNotNull(receipt))
                    check(recovered.draft.isEmpty() && recovered.conversation?.id == receipt?.chatId)
                    val finished = model.state.first { it.activeServerRuns == 0 && it.conversation?.messages?.lastOrNull()?.serverDone == true }
                    check(finished.conversation?.messages?.size == 2 && writes == 1)
                    check(store.loadPendingUserSaveEnvelope(lab, owner) == null)
                    observer?.cancelAndJoin()
                }
            } finally {
                observer?.cancelAndJoin()
                store.saveProfiles(saved.profiles, original.id)
                store.saveSession(lab, null)
                receipt?.let { api.deleteConversation(server, session.token, it.chatId) }
            }
        }
    }

    @Test fun serverFinishesAfterClientExits() {
        val stage = InstrumentationRegistry.getArguments().getString("backgroundStage")
        assumeTrue(stage in listOf("start", "restore"))
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        val file = File(context.filesDir, "background-lab.json")
        val store = ClientStore(context)
        val snapshot = runBlocking { store.load() }
        val original = snapshot.profiles.first { it.id == snapshot.activeId }
        val server = original.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val session = runBlocking { checkNotNull(store.loadSession(original)) }
        val api = OpenWebUiApi()
        val start = stage == "start"
        val record = if (start) JSONObject() else JSONObject(file.readText())
        val lab = if (start) original.copy(id = UUID.randomUUID().toString(), name = "Background lab",
            version = runBlocking { api.probe(server) }, defaultModelId = "fixture-model") else original
        if (start) {
            check(!file.exists())
            record.put("original", original.id).put("lab", lab.id).put("pid", Process.myPid())
            file.writeText(record.toString())
        } else check(record.getString("lab") == lab.id && record.getInt("pid") != Process.myPid())
        var pending = false
        fun capture(label: String) {
            val image = runner.uiAutomation.takeScreenshot()
            try {
                File(context.cacheDir, "background-$label.png").outputStream().use {
                    check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally { image.recycle() }
        }
        try {
            if (start) runBlocking {
                store.saveProfiles(snapshot.profiles + lab, lab.id)
                store.saveSession(lab, session)
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var model: ClientViewModel
                scenario.onActivity { model = ViewModelProvider(it)[ClientViewModel::class.java] }
                fun state() = model.state.value
                compose.waitUntil(60_000) { !state().isBusy && state().accountName != null }
                if (start) {
                    scenario.onActivity {
                        model.dispatch(ClientAction.SelectModel("fixture-model"))
                        model.dispatch(ClientAction.Draft("Show the scroll demo"))
                    }
                    check(state().selectedModel?.id == "fixture-model" && state().backgroundAction() != null)
                    compose.onNodeWithContentDescription("Attach files").performClick()
                    compose.waitForIdle()
                    capture("menu")
                    compose.onNodeWithText("Send in background").performClick()
                    compose.waitUntil(45_000) { !state().isBusy && (state().conversation != null || state().notice != null) }
                    val chat = checkNotNull(state().conversation) { "Send failed: ${state().notice}" }
                    record.put("chat", chat.id).put("user", chat.messages.first().id).put("answer", chat.messages.last().id)
                    file.writeText(record.toString())
                    check(!state().pendingUserSave && state().draft.isBlank() && !state().isStreaming)
                    check(state().activeServerRuns == 1 && chat.messages.size == 2)
                    compose.waitForIdle()
                    Thread.sleep(350)
                    capture("running")
                    scenario.onActivity { model.dispatch(ClientAction.NewChat) }
                    check(state().conversation == null)
                    compose.onNodeWithContentDescription("Conversations").performClick()
                    compose.waitUntil(4_000) { state().history.any { it.id == chat.id && it.generating } }
                    compose.waitForIdle()
                    Thread.sleep(350)
                    capture("sidebar")
                    check(runBlocking { api.activeRuns(server, session.token, chat.id) }.ids.isNotEmpty())
                    pending = true
                } else {
                    val id = record.getString("chat")
                    scenario.onActivity { model.dispatch(ClientAction.OpenConversation(id)) }
                    compose.waitUntil(60_000) { !state().isBusy && state().conversation?.messages?.lastOrNull()?.text?.contains("Section 20") == true }
                    val chat = checkNotNull(state().conversation)
                    val remote = runBlocking { api.loadConversation(server, session.token, id) }
                    check(chat.messages == remote.messages && chat.messages.map { it.id } ==
                        listOf(record.getString("user"), record.getString("answer")))
                    check(chat.messages.last().serverDone == true)
                    check(state().history.none { it.id == id && it.generating })
                    compose.waitForIdle()
                    capture("restored")
                    if (InstrumentationRegistry.getArguments().getString("parallelRuns") == "true") {
                        fun sendDemo() {
                            scenario.onActivity {
                                model.dispatch(ClientAction.SelectModel("fixture-model"))
                                model.dispatch(ClientAction.Draft("Show the scroll demo"))
                                model.dispatch(checkNotNull(state().backgroundAction()))
                            }
                            compose.waitUntil(15_000) { !state().isBusy }
                            check(state().activeServerRuns == 1) { "Run not started: ${state().notice}" }
                        }
                        sendDemo()
                        val followUp = checkNotNull(state().conversation)
                        check(followUp.id == id && followUp.messages.size == 4)
                        scenario.onActivity { model.dispatch(ClientAction.NewChat) }
                        sendDemo()
                        val second = checkNotNull(state().conversation)
                        check(second.id != id)
                        record.put("second", second.id)
                        file.writeText(record.toString())
                        val ids = setOf(id, second.id)
                        check(runBlocking { ids.all { api.activeRuns(server, session.token, it).ids.size == 1 } })
                        compose.onNodeWithContentDescription("Conversations").performClick()
                        compose.waitUntil(4_000) { state().history.count { it.id in ids && it.generating } == 2 }
                        compose.waitForIdle()
                        Thread.sleep(350)
                        capture("parallel")
                        compose.onNode(hasText("Show the scroll demo") and isNotSelected() and hasClickAction()).performClick()
                        compose.waitUntil(8_000) { !state().isBusy && state().conversation?.id == id }
                        check(state().activeServerRuns == 1)
                        scenario.onActivity { model.dispatch(ClientAction.Draft("Still reading")) }
                        compose.waitUntil(60_000) {
                            state().activeServerRuns == 0 && state().conversation?.messages?.lastOrNull()?.serverDone == true &&
                                state().history.none { it.id in ids && it.generating }
                        }
                        check(state().draft == "Still reading")
                        for (sent in listOf(followUp, second)) {
                            val done = runBlocking { api.loadConversation(server, session.token, sent.id) }
                            check(done.messages.map { it.id } == sent.messages.map { it.id })
                            check(done.messages.last().text.contains("Section 20"))
                        }
                        scenario.onActivity { model.dispatch(ClientAction.Draft("")) }
                    }
                }
            }
        } finally {
            if (!pending) runBlocking {
                store.saveProfiles(snapshot.profiles.filterNot { it.id == lab.id }, record.getString("original"))
                store.saveSession(lab, null)
                if (record.has("second")) api.deleteConversation(server, session.token, record.getString("second"))
                if (record.has("chat")) api.deleteConversation(server, session.token, record.getString("chat"))
                check(file.delete())
            }
        }
    }
}
