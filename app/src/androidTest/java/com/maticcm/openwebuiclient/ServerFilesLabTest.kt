package com.maticcm.openwebuiclient

import android.os.Build
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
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
import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ServerFilesLabTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val registry = object : ActivityResultRegistry() {
        var code = -1
        @Volatile var intent: Intent? = null
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                                     input: I, options: ActivityOptionsCompat?) {
            code = requestCode
            intent = contract.createIntent(context, input)
        }
    }

    @Suppress("DEPRECATION")
    private fun transfers(name: String, body: String) {
        if (Build.VERSION.SDK_INT < 29) return
        val resolver = context.contentResolver
        val target = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            click("Save to device")
            compose.runOnIdle {
                val intent = checkNotNull(registry.intent)
                check(intent.action == Intent.ACTION_CREATE_DOCUMENT && intent.getStringExtra(Intent.EXTRA_TITLE) == name)
                registry.dispatchResult(registry.code, Activity.RESULT_CANCELED, null)
            }
            click("Save to device")
            compose.runOnIdle {
                registry.dispatchResult(registry.code, Activity.RESULT_OK, Intent().setData(target))
            }
            compose.waitUntil(10_000) {
                try {
                    resolver.openInputStream(target)?.use { it.readBytes().decodeToString() } == body
                } catch (_: java.io.FileNotFoundException) {
                    false // MediaStore creates the backing file on first write.
                }
            }
            click("Share file")
            compose.waitUntil(10_000) { registry.intent?.action == Intent.ACTION_CHOOSER }
            val send = checkNotNull(registry.intent?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
            check(send.action == Intent.ACTION_SEND && send.type == "text/plain")
            check(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            check(send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION == 0)
            val uri = checkNotNull(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            check(uri == send.clipData?.getItemAt(0)?.uri && uri.scheme == "content")
            check(resolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } == body)
            compose.runOnIdle { registry.dispatchResult(registry.code, Activity.RESULT_CANCELED, null) }
            resolver.delete(uri, null, null)
        } finally {
            resolver.delete(target, null, null)
        }
    }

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

    private fun systemTransfers() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun window() = automation.rootInActiveWindow?.packageName?.toString()
        fun launchAndDismiss(label: String, expected: String) {
            click(label)
            compose.waitUntil(10_000) { window()?.contains(expected, ignoreCase = true) == true }
            Thread.sleep(800)
            check(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            compose.waitUntil(10_000) { window() == context.packageName }
            visible("Share file")
        }
        launchAndDismiss("Save to device", "documentsui")
        launchAndDismiss("Share file", "intentresolver")
    }

    @Test fun previewServerImage() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("chatBetaLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val store = ClientStore(context)
        val saved = runBlocking { store.load() }
        val active = saved.profiles.single { it.id == saved.activeId }
        val server = active.endpoint
        check(server.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        val owner = runBlocking { checkNotNull(store.loadSession(active)) }
        val api = OpenWebUiApi()
        val tag = UUID.randomUUID().toString().take(8)
        val name = "Mark-$tag.png"
        val bitmap = android.graphics.Bitmap.createBitmap(2048, 1024, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.LTGRAY)
        checkNotNull(context.getDrawable(R.drawable.client_mark)).apply {
            setBounds(640, 128, 1408, 896)
            draw(canvas)
        }
        val bytes = java.io.ByteArrayOutputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            it.toByteArray()
        }
        bitmap.recycle()
        val upload = runBlocking {
            api.uploadAttachment(server, owner.token, AttachmentInput(name, "image/png", bytes)) {}
        }
        try {
            val files = ServerFiles(transfer = { path, write -> api.downloadFile(server, path, owner.token, write) }) {
                path, query, payload, delete -> api.request(server, path, owner.token, query, payload, delete)
            }
            val message = buildJsonObject {
                put("id", "reply")
                put("role", "assistant")
                put("content", "Here is the image.")
                put("files", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "image")
                        put("url", "/api/v1/files/${upload.id}/content")
                    })
                })
            }
            val chat = buildJsonObject {
                put("id", "sample")
                put("title", "Image test")
                put("chat", buildJsonObject { put("messages", JsonArray(listOf(message))) })
            }.readConversationGraph { null }
            val appearance = if (InstrumentationRegistry.getArguments().getString("fileTheme") == "light")
                Appearance.LIGHT else Appearance.DARK
            val model = ChatModel("fixture-model", "Fixture")
            compose.setContent {
                CompositionLocalProvider(LocalServerFiles provides files) {
                    OpenWebUiApp(ClientState(destination = Destination.CHAT, selectedModel = model, models = listOf(model),
                        activeProfile = active, fileUploadAllowed = true, appearance = appearance, conversation = chat)) {}
                }
            }
            fun awaitImage() {
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithContentDescription("Preview of $name").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithContentDescription("Preview of $name").assertIsDisplayed()
            }
            click("View image")
            awaitImage()
            inspect("image")
            compose.onNodeWithContentDescription("Close ${name.lowercase()}").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Share file").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithContentDescription("Attach files").performClick()
            click("My files")
            compose.onNodeWithContentDescription("Search files").performTextReplacement(tag)
            click(name)
            awaitImage()
            inspect("library")
            check(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("preview-") && it.extension == "img" })
        } finally {
            runBlocking { api.request(server, listOf("api", "v1", "files", upload.id), owner.token, delete = true) }
        }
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
            runBlocking {
                val prompt = ChatMessage(UUID.randomUUID().toString(), Role.USER,
                    "Use these notes.", attachments = listOf(upload))
                val chat = api.saveConversation(server, owner.token,
                    Conversation("", "Document $tag", listOf(prompt), modelId = "fixture-model"))
                try {
                    val remote = OpenWebUiApi().request(server, listOf("api", "v1", "chats", chat.id),
                        owner.token).jsonObject.getValue("chat").jsonObject
                    val node = remote.getValue("history").jsonObject.getValue("messages").jsonObject.getValue(prompt.id)
                    for (record in listOf(remote, node.jsonObject)) {
                        check(record.getValue("files").jsonArray.single().jsonObject["id"] == JsonPrimitive(upload.id))
                    }
                } finally {
                    api.deleteConversation(server, owner.token, chat.id)
                }
            }
            check(runBlocking { checkFiles.search(tag, 0).single().id } == upload.id)
            runBlocking {
                store.saveProfiles(saved.profiles + lab, lab.id)
                store.saveSession(lab, owner)
            }
            val model = compose.runOnIdle { ClientViewModel(api, store).also { running = it } }
            compose.waitUntil(30_000) { model.state.value.run { !isBusy && canAttachFiles } }
            val files = compose.runOnIdle { checkNotNull(model.serverFiles()) }
            val light = InstrumentationRegistry.getArguments().getString("fileTheme") == "light"
            val native = InstrumentationRegistry.getArguments().getString("systemTransfers") == "true"
            val results = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
            compose.setContent {
                val ownerRegistry = if (native) checkNotNull(LocalActivityResultRegistryOwner.current) else results
                CompositionLocalProvider(LocalServerFiles provides files, LocalActivityResultRegistryOwner provides ownerRegistry) {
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
            try { visible(extracted) } catch (failure: androidx.compose.ui.test.ComposeTimeoutException) {
                inspect("failure")
                throw failure
            }
            inspect("preview")
            if (native) systemTransfers() else transfers(name, body)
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
            val chat = runBlocking {
                api.saveConversation(server, owner.token, Conversation("", "Workshop $tag", listOf(
                    ChatMessage(UUID.randomUUID().toString(), Role.USER, "Save my workshop notes."),
                    ChatMessage(UUID.randomUUID().toString(), Role.ASSISTANT, "Here are the notes.",
                        attachments = listOf(upload), modelId = "fixture-model")
                ), modelId = "fixture-model"))
            }
            try {
                compose.runOnIdle { model.dispatch(ClientAction.OpenConversation(chat.id)) }
                visible("Here are the notes.")
                inspect("reply")
                click(name)
                // The saved chat still contains the original name. Resolve the current one by ID.
                visible(renamed)
                inspect("actions")
                if (native) systemTransfers() else transfers(renamed, body)
                compose.onNodeWithContentDescription("Close ${renamed.lowercase()}").performClick()
                compose.waitUntil(5_000) { compose.onAllNodesWithText("Share file").fetchSemanticsNodes().isEmpty() }
                compose.runOnIdle { model.dispatch(ClientAction.NewChat) }
                compose.waitUntil(5_000) { model.state.value.conversation == null && !model.state.value.isBusy }
            } finally {
                runBlocking { api.deleteConversation(server, owner.token, chat.id) }
            }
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
