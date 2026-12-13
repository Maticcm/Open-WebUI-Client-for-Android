package com.maticcm.openwebuiclient

import android.os.Build
import android.os.Process
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Run only on the named disposable lab emulator, in the documented two-stage order. */
class ChatProcessKillLabTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val marker get() = File(context.filesDir, "c2-process-kill-test.json")

    private fun requireLab() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
    }

    @Test fun killDuringLiveReply() {
        requireLab()
        assumeTrue(InstrumentationRegistry.getArguments().getString("killStreaming") == "true")
        val file = File(context.filesDir, "interrupted-lab.json")
        check(!file.exists())
        val store = ClientStore(context)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            check(store.loadPendingUserSave(profile, session) == null)
            val model = ClientViewModel(OpenWebUiApi(), store)
            withTimeout(60_000) {
                model.state.first { !it.isBusy && it.models.any { model -> model.id == "fixture-model" } }
                model.dispatch(ClientAction.SelectModel("fixture-model"))
                model.dispatch(ClientAction.Draft("Show the scroll demo"))
                model.dispatch(ClientAction.Send)
                val streaming = model.state.first {
                    it.isStreaming && (it.conversation?.messages?.lastOrNull()?.text?.length ?: 0) >= 720
                }
                val chat = checkNotNull(streaming.conversation)
                val data = JSONObject().put("id", chat.id).put("pid", Process.myPid())
                    .put("prefix", chat.messages.last().text).toString().toByteArray()
                FileOutputStream(file).use { it.write(data); it.fd.sync() }
                Process.killProcess(Process.myPid())
                error("Instrumentation survived the kill")
            }
        }
    }

    @Test fun restoreInterruptedAfterRestart() {
        requireLab()
        assumeTrue(InstrumentationRegistry.getArguments().getString("restoreInterrupted") == "true")
        val file = File(context.filesDir, "interrupted-lab.json")
        val info = JSONObject(file.readText())
        val id = info.getString("id")
        check(info.getInt("pid") != Process.myPid())
        val store = ClientStore(context)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            val original = api.loadConversation(profile.endpoint, session.token, id)
            val live = info.has("prefix")
            check(original.messages.single().text == if (live) "Show the scroll demo" else "Show the interrupted demo")
            try {
                val record = checkNotNull(store.interrupted(profile, session, id)) { "No encrypted reply survived" }
                checkNotNull(record.restore(original))
                withTimeout(60_000) {
                    val model = ClientViewModel(api, store)
                    model.state.first { !it.isBusy && it.models.isNotEmpty() }
                    model.dispatch(ClientAction.OpenConversation(id))
                    val state = model.state.first { !it.isBusy && it.conversation?.id == id }
                    check(state.staleConversation && state.conversation == record.restore(original))
                    val answer = checkNotNull(state.conversation).messages.last()
                    check(answer.reasoning.isEmpty())
                    if (live) {
                        check(answer.text.length >= 180 && info.getString("prefix").startsWith(answer.text))
                    } else check(answer.text.startsWith("## A readable"))
                    model.dispatch(ClientAction.OpenConversation(id))
                    model.state.first { !it.isBusy && !it.staleConversation }
                    check(store.interrupted(profile, session, id) == null)
                    check(api.loadConversation(profile.endpoint, session.token, id).messages == original.messages)
                }
            } finally {
                api.deleteConversation(profile.endpoint, session.token, id)
                file.delete()
            }
        }
    }

    @Test fun stage1CommitThenKillBeforeAcknowledgement() {
        requireLab()
        check(!marker.exists()) { "An earlier fixture must be cleaned up before this test." }
        val store = ClientStore(context)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            check(store.loadPendingUserSave(profile, session) == null)
            val api = OpenWebUiApi()
            val prompt = "  Process death save fixture ${UUID.randomUUID()}  \n"
            val gateway = object : OpenWebUiGateway by api {
                override suspend fun saveConversation(server: ServerEndpoint, token: String, conversation: Conversation): Conversation {
                    val saved = api.saveConversation(server, token, conversation)
                    val data = JSONObject().put("chatId", saved.id).put("messageId", saved.messages.last().id)
                        .put("draft", prompt).put("pid", Process.myPid()).toString().toByteArray(Charsets.UTF_8)
                    FileOutputStream(marker).use { it.write(data); it.fd.sync() }
                    // The write-ahead record is durable, the server has committed, and the
                    // ViewModel has not received the save result when Android kills it.
                    Process.killProcess(Process.myPid())
                    error("Process kill did not terminate the instrumentation target")
                }
            }
            val model = ClientViewModel(gateway, store)
            withTimeout(60_000) {
                model.state.first { !it.isBusy && it.models.any { model -> model.id == "fixture-model" } }
                model.dispatch(ClientAction.SelectModel("fixture-model"))
                model.dispatch(ClientAction.Draft(prompt))
                model.dispatch(ClientAction.Send)
                model.state.first { !it.isBusy && it.notice != null }
                error("The test process survived or the request failed before server commit")
            }
        }
    }

    @Test fun stage2RestoreWithoutReplayAndCleanUp() {
        requireLab()
        val info = JSONObject(marker.readText(Charsets.UTF_8))
        val id = info.getString("chatId")
        val messageId = info.getString("messageId")
        val draft = info.getString("draft")
        check(info.getInt("pid") != Process.myPid()) { "Expected a fresh process after the forced kill." }
        val store = ClientStore(context)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            var writes = 0
            val gateway = object : OpenWebUiGateway by api {
                override suspend fun saveConversation(server: ServerEndpoint, token: String, conversation: Conversation): Conversation {
                    writes++
                    return api.saveConversation(server, token, conversation)
                }
            }
            try {
                withTimeout(60_000) {
                    val model = ClientViewModel(gateway, store)
                    val restored = model.state.first { !it.isBusy && it.pendingUserSave }
                    check(restored.draft == draft)
                    model.dispatch(ClientAction.Send)
                    check(writes == 0)
                    model.dispatch(ClientAction.CheckPendingUserSave)
                    val recovered = model.state.first { !it.isBusy && !it.pendingUserSave }
                    check(recovered.conversation?.id == id && recovered.draft.isEmpty())
                    check(recovered.conversation?.messages?.lastOrNull()?.let { it.id == messageId && it.text == draft.trim() } == true)
                    check(writes == 0 && store.loadPendingUserSave(profile, session) == null)
                    check(api.loadConversation(profile.endpoint, session.token, id).messages.count { it.id == messageId } == 1)
                }
            } finally {
                api.deleteConversation(profile.endpoint, session.token, id)
                store.loadPendingUserSaveEnvelope(profile, session)?.let { store.clearPendingUserSave(profile, session, it) }
                marker.delete()
            }
        }
    }
}
