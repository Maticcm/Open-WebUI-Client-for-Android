package com.maticcm.openwebuiclient

import android.os.Build
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import com.maticcm.openwebuiclient.data.network.OpenWebUiApi
import com.maticcm.openwebuiclient.ui.LocalServerFiles
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ServerFilesLabTest {
    @get:Rule val compose = createComposeRule()

    private fun visible(text: String) {
        compose.waitUntil(12_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun click(text: String) {
        visible(text)
        compose.onNodeWithText(text).performClick()
    }

    private fun inspect(name: String) {
        if (InstrumentationRegistry.getArguments().getString("inspectFiles") != "true") return
        compose.waitForIdle()
        Thread.sleep(450)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val shot = instrumentation.uiAutomation.takeScreenshot()
        try {
            instrumentation.targetContext.cacheDir.resolve("files-$name.png").outputStream().use {
                check(shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally { shot.recycle() }
    }

    @Test fun listPreviewRenameReuseDelete() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(InstrumentationRegistry.getInstrumentation().targetContext)
        val saved = runBlocking { store.load() }
        val active = saved.profiles.single { it.id == saved.activeId }
        val server = active.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val lab = active.copy(id = UUID.randomUUID().toString(), name = "Files lab", defaultModelId = "fixture-model")
        val owner = runBlocking { checkNotNull(store.loadSession(active)) }
        val api = OpenWebUiApi()
        val tag = lab.id.take(8)
        val name = "Notes-$tag.txt"
        val renamed = "Revised-$tag.txt"
        val body = "Bring a notebook to the workshop. Reference $tag"
        val upload = runBlocking {
            api.uploadAttachment(server, owner.token, AttachmentInput(name, "text/plain", body.encodeToByteArray())) {}
        }
        val checkFiles = ServerFiles { path, query, payload, delete ->
            api.request(server, path, owner.token, query, payload, delete)
        }
        var running: ClientViewModel? = null
        try {
            check(runBlocking { checkFiles.search(tag, 0).single().id } == upload.id)
            runBlocking {
                store.saveProfiles(saved.profiles + lab, lab.id)
                store.saveSession(lab, owner)
            }
            val model = compose.runOnIdle { ClientViewModel(api, store).also { running = it } }
            compose.waitUntil(30_000) { model.state.value.run { !isBusy && canAttachFiles } }
            val files = compose.runOnIdle { checkNotNull(model.serverFiles()) }
            val light = InstrumentationRegistry.getArguments().getString("fileTheme") == "light"
            compose.setContent {
                CompositionLocalProvider(LocalServerFiles provides files) {
                    val screen = model.state.collectAsState().value
                    OpenWebUiApp(if (light) screen.copy(appearance = Appearance.LIGHT) else screen, model::dispatch)
                }
            }
            fun open() {
                compose.onNodeWithContentDescription("Attach files").performClick()
                click("My files")
                visible("My files")
                compose.onNodeWithContentDescription("Search files").performTextReplacement(tag)
            }
            open()
            visible(name)
            inspect("search")
            click(name)
            val extracted = runBlocking { checkFiles.text(upload.id) }
            check(extracted.trim() == body) { "Unexpected extraction length ${extracted.length}" }
            visible(extracted)
            inspect("preview")
            if (InstrumentationRegistry.getArguments().getString("holdPreview") == "true") Thread.sleep(14_000)
            click("Rename")
            compose.onNodeWithContentDescription("Filename").performTextReplacement(renamed)
            inspect("rename")
            click("Save")
            visible(renamed)
            check(runBlocking { checkFiles.search(tag, 0).single().name } == renamed)
            click(renamed)
            click("Attach to message")
            compose.waitUntil(5_000) { model.state.value.draftAttachments.singleOrNull()?.id == upload.id }
            compose.onNodeWithContentDescription("Remove $renamed").performClick()
            open()
            click(renamed)
            click("Delete from server")
            click("Cancel")
            check(runBlocking { checkFiles.search(tag, 0).single().id } == upload.id)
            click("Delete from server")
            inspect("delete")
            click("Delete")
            visible("No matching files.")
            check(runBlocking { checkFiles.search(tag, 0).isEmpty() })
        } finally {
            compose.runOnUiThread { running?.viewModelScope?.cancel() }
            runBlocking {
                store.saveProfiles(saved.profiles, saved.activeId)
                if (checkFiles.search(tag, 0).any { it.id == upload.id }) checkFiles.delete(upload.id)
            }
        }
    }
}
