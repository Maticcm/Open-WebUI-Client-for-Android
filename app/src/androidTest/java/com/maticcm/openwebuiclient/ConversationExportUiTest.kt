package com.maticcm.openwebuiclient

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.ui.LocalChatExportCheck
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import com.maticcm.openwebuiclient.ui.canExportTranscript
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ConversationExportUiTest {
    @get:Rule val compose = createComposeRule()
    private val state = ClientState(destination = Destination.CHAT, chatExportAllowed = true,
        conversation = Conversation("one", "Map", listOf(ChatMessage("a", Role.USER, "東京"))))
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val registry = object : ActivityResultRegistry() {
        var code = -1
        lateinit var intent: Intent
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                                     input: I, options: ActivityOptionsCompat?) {
            code = requestCode
            intent = contract.createIntent(context, input)
        }
    }

    private fun mount(checkAccess: suspend (ClientState) -> Boolean) {
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner, LocalChatExportCheck provides checkAccess) {
                OpenWebUiApp(state) {}
            }
        }
    }

    private fun choose(label: String) {
        compose.onNodeWithContentDescription("Chat options").performClick()
        compose.onNodeWithText("Export chat").performClick()
        compose.onNodeWithText(label).performClick()
        compose.waitForIdle()
    }

    @Test fun cancelMarkdownThenSaveUtf8Text() {
        mount { true }
        choose("Markdown")
        compose.runOnIdle {
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, registry.intent.action)
            assertEquals("text/markdown", registry.intent.type)
            assertEquals("chat-Map.md", registry.intent.getStringExtra(Intent.EXTRA_TITLE))
            registry.dispatchResult(registry.code, Activity.RESULT_CANCELED, null)
        }
        choose("Plain text")
        val folder = File(context.cacheDir, "camera").apply { mkdirs() }
        val target = File.createTempFile("export-", ".txt", folder)
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.camera-files", target)
            compose.runOnIdle {
                assertEquals("text/plain", registry.intent.type)
                assertEquals("chat-Map.txt", registry.intent.getStringExtra(Intent.EXTRA_TITLE))
                registry.dispatchResult(registry.code, Activity.RESULT_OK, Intent().setData(uri))
            }
            compose.waitUntil(5_000) { target.readText() == "### USER\n東京" }
        } finally {
            target.delete()
        }
    }

    @Test fun deniedOrIncompleteChatDoesNotLaunchDocumentPicker() {
        assertFalse(state.copy(chatExportAllowed = false).canExportTranscript())
        assertFalse(state.copy(isTemporary = true).canExportTranscript())
        assertFalse(state.copy(isStreaming = true).canExportTranscript())
        assertFalse(state.copy(staleConversation = true).canExportTranscript())
        assertFalse(state.copy(pendingUserSave = true).canExportTranscript())
        mount { false }
        choose("Plain text")
        compose.runOnIdle { assertEquals(-1, registry.code) }
    }

    @Test fun accessRevokedWhilePickerIsOpenLeavesDestinationUntouched() {
        var checks = 0
        mount { ++checks == 1 }
        choose("Markdown")
        val folder = File(context.cacheDir, "camera").apply { mkdirs() }
        val target = File.createTempFile("export-", ".md", folder)
        try {
            target.writeText("unchanged")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.camera-files", target)
            compose.runOnIdle {
                registry.dispatchResult(registry.code, Activity.RESULT_OK, Intent().setData(uri))
            }
            compose.runOnIdle {
                assertEquals(2, checks)
                assertEquals("unchanged", target.readText())
            }
        } finally {
            target.delete()
        }
    }
}
