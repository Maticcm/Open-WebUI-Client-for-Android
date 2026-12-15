package com.maticcm.openwebuiclient

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.ui.AttachmentMenu
import com.maticcm.openwebuiclient.ui.CameraCaptureHost
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CameraRecoveryUiTest {
    @get:Rule val compose = createComposeRule()

    private class CameraRegistry : ActivityResultRegistry() {
        var captureCode = -1
        var captureUri: Uri? = null
        var picker: ActivityResultContract<*, *>? = null
        var request: PickVisualMediaRequest? = null
        override fun <I : Any?, O : Any?> onLaunch(
            requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
            options: ActivityOptionsCompat?,
        ) {
            captureCode = requestCode
            captureUri = input as? Uri
            picker = contract
            request = input as? PickVisualMediaRequest
        }
        fun complete() { dispatchResult(captureCode, Activity.RESULT_OK, Intent()) }
    }

    @Test fun systemPhotoContractRequestsImagesOnlyWithOrWithoutAPicker() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val request = PickVisualMediaRequest.Builder()
            .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly).setMaxItems(2).build()
        val multiple = ActivityResultContracts.PickMultipleVisualMedia(2).createIntent(context, request)
        val single = ActivityResultContracts.PickVisualMedia().createIntent(context, request)
        for (intent in listOf(single, multiple)) {
            assertEquals("image/*", intent.type)
            if (!ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context)) {
                assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
                assertEquals(intent === multiple, intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
            }
        }
    }

    @Test fun photoSelectionRespectsCapacityAndOriginalDestination() {
        val registry = CameraRegistry()
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val model = ChatModel("model", "Model", vision = true)
        val initial = ClientState(
            activeProfile = ServerProfile("fixture", "Fixture", ServerEndpoint("https://test.invalid")),
            captureSessionId = "alice", selectedModel = model, fileUploadAllowed = true,
            conversation = Conversation("one", "One", emptyList()), destination = Destination.CHAT,
        )
        val existing = List(MaxDraftAttachments) { ChatAttachment("id-$it", "Note-$it.txt", "text/plain") }
        var state by mutableStateOf(initial)
        val uploads = mutableListOf<ClientAction.AttachFiles>()
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                OpenWebUiTheme(Appearance.DARK) {
                    AttachmentMenu(state) { if (it is ClientAction.AttachFiles) uploads += it }
                }
            }
        }
        fun choose(remaining: Int = 2) {
            compose.runOnIdle { state = initial.copy(draftAttachments = existing.drop(remaining)) }
            compose.onNodeWithContentDescription("Attach files").performClick()
            compose.onNodeWithText("Choose images").performClick()
            compose.runOnIdle {
                val request = checkNotNull(registry.request)
                assertEquals(ActivityResultContracts.PickVisualMedia.ImageOnly, request.mediaType)
                if (remaining == 1) {
                    assertTrue(registry.picker is ActivityResultContracts.PickVisualMedia)
                } else {
                    assertTrue(registry.picker is ActivityResultContracts.PickMultipleVisualMedia)
                    assertEquals(remaining, request.maxItems)
                }
            }
        }
        val first = Uri.parse("content://fixture/photo/1")
        val pair = Intent().apply {
            clipData = ClipData.newRawUri("First", first).apply {
                addItem(ClipData.Item(Uri.parse("content://fixture/photo/2")))
            }
        }
        fun deliver(intent: Intent?) = compose.runOnIdle {
            assertTrue(registry.dispatchResult(registry.captureCode,
                if (intent == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, intent))
        }
        choose()
        deliver(null)
        // The backported document fallback may return more than the requested maximum.
        choose()
        deliver(Intent().apply {
            clipData = ClipData.newRawUri("First", first).apply {
                addItem(ClipData.Item(Uri.parse("content://fixture/photo/2")))
                addItem(ClipData.Item(Uri.parse("content://fixture/photo/3")))
            }
        })
        compose.onNodeWithText("Too many photos").assertExists()
        compose.onNodeWithText("OK").performClick()
        for (changed in listOf(
            initial.copy(captureSessionId = "bob"),
            initial.copy(conversation = null),
            initial.copy(selectedModel = model.copy(id = "other")),
            initial.copy(selectedModel = model.copy(vision = false)),
            initial.copy(fileUploadAllowed = false),
            initial.copy(pendingUserSave = true),
        )) {
            choose()
            compose.runOnIdle { state = changed }
            deliver(pair)
        }
        compose.runOnIdle { assertTrue(uploads.isEmpty()) }
        choose()
        deliver(pair)
        choose(1)
        deliver(Intent().setData(first))
        compose.runOnIdle {
            assertEquals(listOf(2, 1), uploads.map { it.sources.size })
            assertTrue(uploads.all { it.captureSessionId == "alice" && it.captureChatId == "one" })
            state = initial.copy(draftAttachments = existing)
        }
        compose.onNodeWithContentDescription("Attach files").performClick()
        compose.onNodeWithText("Choose images").assertIsNotEnabled()
    }

    @Test fun documentResultCannotCrossAccountsWithSameGeneration() {
        val registry = CameraRegistry()
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val profile = ServerProfile("fixture", "Fixture", ServerEndpoint("https://test.invalid"))
        val model = ChatModel("model", "Model", vision = true)
        var state by mutableStateOf(ClientState(activeProfile = profile, accountName = "Alice",
            captureSessionId = "alice-session", selectedModel = model, fileUploadAllowed = true,
            destination = Destination.CHAT))
        val actions = mutableListOf<ClientAction>()
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                OpenWebUiTheme(Appearance.LIGHT) {
                    CameraCaptureHost(state, { actions += it }) { AttachmentMenu(state) { actions += it } }
                }
            }
        }
        fun chooseDocument() {
            compose.onNodeWithContentDescription("Attach files").performClick()
            compose.onNodeWithText("Upload Files").performClick()
        }
        fun deliver() = compose.runOnIdle {
            assertTrue(registry.dispatchResult(registry.captureCode, Activity.RESULT_OK,
                Intent().setData(Uri.parse("content://fixture/document/1"))))
        }
        chooseDocument()
        compose.runOnIdle { state = state.copy(accountName = "Bob", captureSessionId = "bob-session") }
        compose.waitForIdle()
        deliver()
        compose.runOnIdle { assertTrue(actions.none { it is ClientAction.AttachFiles }) }
        chooseDocument()
        deliver()
        compose.runOnIdle {
            val result = actions.filterIsInstance<ClientAction.AttachFiles>().single()
            assertTrue(result.captureSessionId == "bob-session")
        }
    }

    @Test fun resultWaitsForOriginalAccountBeforeAttaching() {
        val registry = CameraRegistry()
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val profile = ServerProfile("fixture", "Fixture", ServerEndpoint("https://test.invalid"))
        val model = ChatModel("model", "Model", vision = true)
        var state by mutableStateOf(ClientState(activeProfile = profile, accountName = "Alice",
            captureSessionId = "alice-session", selectedModel = model, fileUploadAllowed = true,
            destination = Destination.CHAT))
        val actions = mutableListOf<ClientAction>()
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                OpenWebUiTheme(Appearance.LIGHT) {
                    CameraCaptureHost(state, { actions += it }) { AttachmentMenu(state) { actions += it } }
                }
            }
        }
        compose.onNodeWithContentDescription("Attach files").performClick()
        compose.onNodeWithText("Take photo").performClick()
        compose.runOnIdle {
            val uri = checkNotNull(registry.captureUri)
            context.contentResolver.openOutputStream(uri).use { checkNotNull(it).write(byteArrayOf(1, 2, 3)) }
            state = state.copy(accountName = "Bob", captureSessionId = "bob-session")
        }
        compose.waitForIdle()
        compose.runOnIdle { registry.complete() }
        compose.waitForIdle()
        compose.onNodeWithText("Camera draft waiting").assertExists()
        compose.runOnIdle { assertTrue(actions.none { it is ClientAction.AttachFiles }) }
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { state = state.copy(accountName = "Alice", captureSessionId = "alice-session") }
        compose.waitForIdle()
        compose.runOnIdle {
            val action = actions.filterIsInstance<ClientAction.AttachFiles>().single()
            assertEquals("fixture", action.profileId)
            action.sources.forEach { it.dispose() }
        }
    }
}
