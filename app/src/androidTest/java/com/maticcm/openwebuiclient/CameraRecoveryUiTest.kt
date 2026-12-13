package com.maticcm.openwebuiclient

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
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
        override fun <I : Any?, O : Any?> onLaunch(
            requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
            options: ActivityOptionsCompat?,
        ) {
            captureCode = requestCode
            captureUri = input as? Uri
        }
        fun complete() { dispatchResult(captureCode, Activity.RESULT_OK, Intent()) }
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
