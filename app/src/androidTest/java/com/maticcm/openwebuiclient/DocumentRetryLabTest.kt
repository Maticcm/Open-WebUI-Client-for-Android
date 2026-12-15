package com.maticcm.openwebuiclient

import android.os.Build
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class DocumentRetryLabTest {
    @get:Rule val compose = createComposeRule()

    @Test fun retrySecondAndCancelFirst() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val saved = runBlocking { store.load() }
        val active = saved.profiles.single { it.id == saved.activeId }
        val server = active.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val lab = active.copy(id = UUID.randomUUID().toString(), name = "Retry lab", defaultModelId = "fixture-model")
        val owner = runBlocking { checkNotNull(store.loadSession(active)) }
        val api = OpenWebUiApi()
        val uploads = mutableListOf<String>()
        val checks = mutableListOf<String>()
        val firstChecked = CompletableDeferred<Unit>()
        val gate = object : OpenWebUiGateway by api {
            override suspend fun uploadAttachment(server: ServerEndpoint, token: String,
                file: AttachmentInput, onProcessing: suspend (ChatAttachment) -> Unit): ChatAttachment {
                return api.uploadAttachment(server, token, file) {
                    uploads.add(it.id)
                    onProcessing(it)
                    throw ApiException(null, "Injected disconnect after receipt")
                }
            }

            override suspend fun awaitUploadedFile(server: ServerEndpoint, token: String, fileId: String, initial: String?) {
                checks.add(fileId)
                api.awaitUploadedFile(server, token, fileId, initial)
                if (fileId == uploads.first()) {
                    firstChecked.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        var running: ClientViewModel? = null
        try {
            runBlocking {
                store.saveProfiles(saved.profiles + lab, lab.id)
                store.saveSession(lab, owner)
            }
            val model = compose.runOnIdle { ClientViewModel(gate, store).also { running = it } }
            compose.setContent { OpenWebUiApp(model.state.collectAsState().value, model::dispatch) }
            compose.waitUntil(30_000) { model.state.value.run { !isBusy && canAttachFiles } }
            compose.runOnIdle {
                model.dispatch(ClientAction.Draft("Keep this"))
                model.dispatch(ClientAction.AttachFiles(lab.id, listOf("a.txt", "b.txt").map { name ->
                    AttachmentSource { AttachmentInput(name, "text/plain", "Document $name ${lab.id}".encodeToByteArray()) }
                }))
            }
            compose.waitUntil(30_000) { !model.state.value.isBusy }
            check(uploads.size == 2 && model.state.value.processingErrorId == uploads.last())
            compose.onNodeWithContentDescription("Send message").assertIsNotEnabled()
            if (InstrumentationRegistry.getArguments().getString("inspectRetry") == "true") {
                compose.waitForIdle()
                Thread.sleep(6_000)
            }
            compose.onNodeWithContentDescription("Check processing for b.txt").performClick()
            compose.waitUntil(75_000) { firstChecked.isCompleted }
            compose.onNodeWithContentDescription("Remove a.txt from draft").performClick()
            compose.waitUntil(5_000) { !model.state.value.isBusy }
            compose.runOnIdle {
                check(checks == uploads.reversed())
                check(model.state.value.attachmentError == null)
                check(model.state.value.draft == "Keep this")
                check(model.state.value.draftAttachments.single().id == uploads.last())
            }
            compose.onNodeWithContentDescription("Send message").assertIsEnabled()
            runBlocking {
                withTimeout(5_000) {
                    val session = checkNotNull(store.loadSession(lab))
                    while (store.loadUnsent(lab, session).none { it.text == "Keep this" &&
                            it.files.singleOrNull()?.let { file -> !file.processing && file.id == uploads.last() } == true })
                        delay(50)
                }
            }
        } finally {
            compose.runOnUiThread { running?.viewModelScope?.cancel() }
            runBlocking {
                store.saveProfiles(saved.profiles, saved.activeId)
                for (id in uploads) api.request(server, listOf("api", "v1", "files", id), owner.token, delete = true)
            }
        }
    }
}
