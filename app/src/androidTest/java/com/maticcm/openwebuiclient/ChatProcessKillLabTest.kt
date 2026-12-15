package com.maticcm.openwebuiclient

import android.os.Build
import android.os.Process
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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

    @Test fun documentReceiptAcrossProcesses() {
        requireLab()
        val stage = InstrumentationRegistry.getArguments().getString("receiptStage")
        assumeTrue(stage == "upload" || stage == "restore")
        val file = File(context.filesDir, "document-receipt.json")
        val store = ClientStore(context)
        runBlocking(Dispatchers.Main) {
            val saved = store.load()
            val active = saved.profiles.single { it.id == saved.activeId }
            val server = active.endpoint
            check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(active))
            val api = OpenWebUiApi()
            val draft = "Document recovery test"
            if (stage == "upload") {
                check(!file.exists())
                val lab = active.copy(id = UUID.randomUUID().toString(), name = "Document receipt lab",
                    defaultModelId = "fixture-model")
                val record = JSONObject().put("pid", Process.myPid()).put("original", active.id).put("lab", lab.id)
                file.writeText(record.toString())
                store.saveProfiles(saved.profiles + lab, lab.id)
                store.saveSession(lab, session)
                val owner = checkNotNull(store.loadSession(lab))
                val durable = kotlinx.coroutines.CompletableDeferred<String>()
                val gate = object : OpenWebUiGateway by api {
                    override suspend fun uploadAttachment(server: ServerEndpoint, token: String,
                        file: AttachmentInput, onProcessing: suspend (ChatAttachment) -> Unit): ChatAttachment {
                        return api.uploadAttachment(server, token, file) { receipt ->
                            onProcessing(receipt)
                            check(store.loadUnsent(lab, owner).single().files.single().id == receipt.id)
                            durable.complete(receipt.id)
                            kotlinx.coroutines.awaitCancellation()
                        }
                    }
                }
                val model = ClientViewModel(gate, store)
                withTimeout(30_000) {
                    model.state.first { !it.isBusy && it.canAttachFiles }
                    model.dispatch(ClientAction.Draft(draft))
                    model.dispatch(ClientAction.AttachFiles(lab.id, listOf(AttachmentSource {
                        AttachmentInput("receipt.txt", "text/plain", draft.encodeToByteArray())
                    })))
                    val receipt = checkNotNull(model.state.first { it.processingFile != null || !it.isBusy }.processingFile)
                    check(!model.state.value.attachmentsSupported)
                    check(durable.await() == receipt.id)
                    check(store.loadUnsent(lab, owner).single().files.single().processing)
                    file.writeText(record.put("receipt", receipt.id).toString())
                }
                // Force-stop from the host only after the encrypted receipt is durable.
                delay(90_000)
                error("Expected host force-stop")
            }
            val record = JSONObject(file.readText())
            check(record.getString("lab") == active.id && record.getInt("pid") != Process.myPid())
            val receipt = record.getString("receipt")
            try {
                withContext(Dispatchers.IO) {
                    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                        lateinit var model: ClientViewModel
                        scenario.onActivity { model = ViewModelProvider(it)[ClientViewModel::class.java] }
                        withTimeout(75_000) {
                            val restored = model.state.first { it.attachmentError != null ||
                                (!it.isBusy && it.draft == draft && it.processingFile == null) }
                            check(restored.attachmentError == null) { restored.attachmentError.orEmpty() }
                            check(restored.draftAttachments.single().id == receipt && restored.attachmentsSupported)
                            while (store.loadUnsent(active, session).none { it.text == draft &&
                                    it.files.singleOrNull()?.let { f -> !f.processing && f.id == receipt } == true }) delay(50)
                        }
                        delay(4_000)
                    }
                }
            } finally {
                store.saveProfiles(saved.profiles.filterNot { it.id == active.id }, record.getString("original"))
                api.request(server, listOf("api", "v1", "files", receipt), session.token, delete = true)
                check(file.delete())
            }
        }
    }

    @Test fun unsentTextAcrossProcesses() {
        requireLab()
        val stage = InstrumentationRegistry.getArguments().getString("unsentStage")
        assumeTrue(stage == "write" || stage == "restore")
        val file = File(context.filesDir, "unsent-stage.json")
        val store = ClientStore(context)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val active = profiles.profiles.single { it.id == profiles.activeId }
            check(active.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(active))
            val text = "Unsent before restart — 世界"
            val api = OpenWebUiApi()
            val chatText = "Only in the saved chat"
            if (stage == "write") {
                check(!file.exists())
                val temporary = active.copy(id = UUID.randomUUID().toString(), name = "Unsent test")
                val message = ChatMessage(UUID.randomUUID().toString(), Role.USER, "Draft recovery fixture")
                val chat = api.saveConversation(active.endpoint, session.token,
                    Conversation("", "Draft recovery fixture", listOf(message), modelId = "fixture-model"))
                file.writeText(JSONObject().put("chat", chat.id).put("pid", Process.myPid()).put("original", active.id)
                    .put("temporary", temporary.id).toString())
                store.saveProfiles(profiles.profiles + temporary, temporary.id)
                store.saveSession(temporary, session)
                val model = ClientViewModel(OpenWebUiApi(), store)
                withTimeout(20_000) { model.state.first { !it.isBusy && it.accountName != null } }
                model.dispatch(ClientAction.Draft("superseded"))
                model.dispatch(ClientAction.Draft(text))
                model.dispatch(ClientAction.OpenConversation(chat.id))
                withTimeout(10_000) { model.state.first { !it.isBusy && it.conversation?.id == chat.id } }
                check(model.state.value.draft.isEmpty())
                check(model.state.value.canAttachImages)
                val png = java.io.ByteArrayOutputStream().use { out ->
                    val bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
                    check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out))
                    out.toByteArray()
                }
                model.dispatch(ClientAction.AttachFiles(temporary.id, listOf(AttachmentSource {
                    AttachmentInput("restart.png", "image/png", png)
                }), model.state.value.captureSessionId, chat.id))
                val uploaded = withTimeout(15_000) {
                    model.state.first { !it.isBusy && (it.draftAttachments.isNotEmpty() || it.attachmentError != null) }
                }.draftAttachments.single()
                file.writeText(JSONObject(file.readText()).put("attachment", uploaded.id).toString())
                val owner = checkNotNull(store.loadSession(temporary))
                withTimeout(5_000) {
                    while (store.loadUnsent(temporary, owner).none { it.chatId == chat.id && it.text.isEmpty() &&
                            it.files.singleOrNull()?.id == uploaded.id }) kotlinx.coroutines.delay(50)
                }
                model.dispatch(ClientAction.Draft(chatText))
                model.flushDrafts()
                withTimeout(5_000) {
                    while (store.loadUnsent(temporary, owner).associate { it.chatId to it.text } !=
                        mapOf(null to text, chat.id to chatText)) kotlinx.coroutines.delay(50)
                }
                check(store.loadUnsent(active, session).none { it.text == text })
                val other = api.saveConversation(active.endpoint, session.token,
                    Conversation("", "Model override fixture", listOf(message.copy(id = UUID.randomUUID().toString())),
                        modelId = "fixture-model"))
                file.writeText(JSONObject(file.readText()).put("other", other.id).toString())
                model.dispatch(ClientAction.OpenConversation(other.id))
                val clean = withTimeout(10_000) { model.state.first { !it.isBusy && it.conversation?.id == other.id } }
                check(clean.selectedModel?.id == "fixture-model" && clean.models.any { it.id == "fixture-notes" })
                model.dispatch(ClientAction.SelectModel("fixture-notes"))
                withTimeout(5_000) {
                    while (store.loadUnsent(temporary, owner).none { it.chatId == other.id && it.text.isEmpty() &&
                            it.files.isEmpty() && it.modelId == "fixture-notes" }) kotlinx.coroutines.delay(50)
                }
                val retired = api.saveConversation(active.endpoint, session.token,
                    Conversation("", "Missing model fixture", listOf(message.copy(id = UUID.randomUUID().toString())),
                        modelId = "retired-fixture"))
                file.writeText(JSONObject(file.readText()).put("retired", retired.id).toString())
                model.dispatch(ClientAction.OpenConversation(retired.id))
                val fallback = withTimeout(10_000) { model.state.first { !it.isBusy && it.conversation?.id == retired.id } }
                check(fallback.models.none { it.id == "retired-fixture" })
                check(store.loadUnsent(temporary, owner).none { it.chatId == retired.id })
                model.dispatch(ClientAction.SelectModel("fixture-notes"))
                withTimeout(5_000) {
                    while (store.loadUnsent(temporary, owner).none { it.chatId == retired.id &&
                        it.modelId == "fixture-notes" }) kotlinx.coroutines.delay(50)
                }
                model.dispatch(ClientAction.NewChat)
                model.flushDrafts()
                check(store.loadUnsent(active, session).none { it.chatId == other.id })
            } else {
                val record = JSONObject(file.readText())
                check(active.id == record.getString("temporary") && Process.myPid() != record.getInt("pid"))
                try {
                    val model = ClientViewModel(OpenWebUiApi(), store)
                    val restored = withTimeout(20_000) { model.state.first { !it.isBusy && it.accountName != null } }
                    check(restored.draft == text && restored.conversation == null && !restored.pendingUserSave)
                    val retired = record.getString("retired")
                    model.dispatch(ClientAction.OpenConversation(retired))
                    val replacement = withTimeout(10_000) { model.state.first { !it.isBusy && it.conversation?.id == retired } }
                    check(replacement.conversation?.modelId == "retired-fixture" && replacement.selectedModel?.id == "fixture-notes")
                    val other = record.getString("other")
                    model.dispatch(ClientAction.OpenConversation(other))
                    val override = withTimeout(10_000) { model.state.first { !it.isBusy && it.conversation?.id == other } }
                    check(override.draft.isEmpty() && override.draftAttachments.isEmpty())
                    check(override.conversation?.modelId == "fixture-model" && override.selectedModel?.id == "fixture-notes")
                    model.dispatch(ClientAction.SelectModel("fixture-model"))
                    withTimeout(5_000) {
                        while (store.loadUnsent(active, session).any { it.chatId == other }) kotlinx.coroutines.delay(50)
                    }
                    model.dispatch(ClientAction.OpenConversation(record.getString("chat")))
                    val opened = withTimeout(10_000) { model.state.first { !it.isBusy && it.conversation?.id == record.getString("chat") } }
                    check(restored.draftAttachments.isEmpty())
                    check(opened.draft == chatText && opened.selectedModel?.id == "fixture-model")
                    val attachment = opened.draftAttachments.single()
                    check(attachment.id == record.getString("attachment") && attachment.isImage && attachment.name == "restart.png")
                    api.request(active.endpoint, listOf("api", "v1", "files", attachment.id), session.token)
                    model.dispatch(ClientAction.RemoveDraftAttachment(attachment.id))
                    model.dispatch(ClientAction.Draft(""))
                    model.dispatch(ClientAction.NewChat)
                    check(model.state.value.draft == text)
                    model.dispatch(ClientAction.Draft(""))
                    withTimeout(5_000) {
                        while (store.loadUnsent(active, session).singleOrNull()?.chatId != retired) kotlinx.coroutines.delay(50)
                    }
                } finally {
                    store.saveProfiles(profiles.profiles.filterNot { it.id == active.id }, record.getString("original"))
                    check(file.delete())
                    if (record.has("attachment")) api.request(active.endpoint,
                        listOf("api", "v1", "files", record.getString("attachment")), session.token, delete = true)
                    if (record.has("other")) api.deleteConversation(active.endpoint, session.token, record.getString("other"))
                    if (record.has("retired")) api.deleteConversation(active.endpoint, session.token, record.getString("retired"))
                    api.deleteConversation(active.endpoint, session.token, record.getString("chat"))
                }
            }
        }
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

    /** Optional intermediate process between stage 1 and stage 2. */
    @Test fun checkpointAnotherDraftWhileSaveIsUncertain() {
        requireLab()
        val info = JSONObject(marker.readText(Charsets.UTF_8))
        check(info.getInt("pid") != Process.myPid() && !info.has("otherId"))
        val store = ClientStore(context)
        runBlocking(Dispatchers.Main) {
            val profiles = store.load()
            val profile = profiles.profiles.single { it.id == profiles.activeId }
            check(profile.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
            val session = checkNotNull(store.loadSession(profile))
            val api = OpenWebUiApi()
            withTimeout(60_000) {
                val model = ClientViewModel(api, store)
                val restored = model.state.first { !it.isBusy && it.pendingUserSave }
                check(restored.draft == info.getString("draft"))
                val message = ChatMessage(UUID.randomUUID().toString(), Role.USER, "Another draft fixture")
                val other = api.saveConversation(profile.endpoint, session.token,
                    Conversation("", message.text, listOf(message), "fixture-model"))
                val text = "Unsent in another chat " + UUID.randomUUID()
                info.put("otherId", other.id).put("otherText", text).put("secondPid", Process.myPid())
                FileOutputStream(marker).use { it.write(info.toString().toByteArray()); it.fd.sync() }
                model.dispatch(ClientAction.OpenConversation(other.id))
                model.state.first { !it.isBusy && it.conversation?.id == other.id }
                model.dispatch(ClientAction.Draft(text))
                model.flushDrafts()
                while (store.loadUnsent(profile, session).none { it.chatId == other.id && it.text == text }) {
                    kotlinx.coroutines.delay(100)
                }
                check(store.loadPendingUserSave(profile, session)?.messageId == info.getString("messageId"))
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
                    if (info.has("otherId")) {
                        check(info.getInt("secondPid") != Process.myPid())
                        val other = info.getString("otherId")
                        model.dispatch(ClientAction.OpenConversation(other))
                        val editor = model.state.first { !it.isBusy && it.conversation?.id == other }
                        check(editor.draft == info.getString("otherText") && writes == 0)
                        model.dispatch(ClientAction.Draft(""))
                        model.flushDrafts()
                        while (store.loadUnsent(profile, session).any { it.chatId == other }) {
                            kotlinx.coroutines.delay(100)
                        }
                    }
                }
            } finally {
                api.deleteConversation(profile.endpoint, session.token, id)
                if (info.has("otherId")) api.deleteConversation(profile.endpoint, session.token, info.getString("otherId"))
                store.loadPendingUserSaveEnvelope(profile, session)?.let { store.clearPendingUserSave(profile, session, it) }
                marker.delete()
            }
        }
    }
}
