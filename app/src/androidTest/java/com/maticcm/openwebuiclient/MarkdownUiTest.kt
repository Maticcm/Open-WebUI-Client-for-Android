package com.maticcm.openwebuiclient

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.ChatMessage
import com.maticcm.openwebuiclient.core.ChatModel
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.Conversation
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.core.Role
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import org.junit.Assert.assertEquals
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.ui.Markdown
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import org.junit.Rule
import org.junit.Test

class MarkdownUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun nestedBackticksCopyOriginalInLightMode() = verifyFence(Appearance.LIGHT, "`````", "```")

    @Test fun nestedTildesCopyOriginalInDarkMode() = verifyFence(Appearance.DARK, "~~~~", "~~~")

    private fun verifyFence(mode: Appearance, fence: String, shorter: String) {
        val source = "  // Résumé\r\n  val verified = true\r\n  $shorter\r\n  val city = \"Ljubljana\"\r\n"
        val response = "## A readable reply\n\n  ${fence}kotlin\r\n$source  $fence\r\n\nEnd of example."
        val model = ChatModel("fixture-model", "fixture-model")
        val chat = Conversation("code", "Reading demo", listOf(
            ChatMessage("u", Role.USER, "Show me a Kotlin example"),
            ChatMessage("a", Role.ASSISTANT, response),
        ))
        compose.setContent {
            OpenWebUiApp(ClientState(appearance = mode, conversation = chat, selectedModel = model,
                models = listOf(model), destination = Destination.CHAT)) {}
        }
        compose.onNodeWithText("kotlin").assertIsDisplayed()
        compose.onNodeWithText("// Résumé\nval verified = true\n$shorter\nval city = \"Ljubljana\"").assertIsDisplayed()
        compose.onNodeWithText("End of example.").assertIsDisplayed()
        val runner = InstrumentationRegistry.getInstrumentation()
        if (InstrumentationRegistry.getArguments().getString("captureFence") == "true") {
            android.os.SystemClock.sleep(400)
            java.io.File(runner.targetContext.cacheDir, "fence-${mode.name}.png").outputStream().use {
                runner.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        compose.onNodeWithContentDescription("Copy code").performClick()
        compose.onNodeWithContentDescription("Code copied").assertIsDisplayed()
        val clipboard = runner.targetContext.getSystemService(android.content.ClipboardManager::class.java)
        assertEquals(source, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        if (InstrumentationRegistry.getArguments().getString("captureFence") == "true") {
            android.os.SystemClock.sleep(1650)
        }
        compose.mainClock.advanceTimeBy(1600)
        compose.onNodeWithContentDescription("Copy code").assertIsEnabled()
    }

    @Test
    fun rendersTaskStateTableAndCodeWithoutExecutingMarkup() {
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) {
                Markdown(
                    "- [x] ~~Old~~\n- [ ] New\n\n|Key|Value|\n|:-|-:|\n|A\\|B|42|\n\n" +
                        "~~~html\n<script>alert(1)</script>\n~~~",
                )
            }
        }
        compose.onNodeWithContentDescription("Completed task").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open task").assertIsDisplayed()
        compose.onNodeWithText("Old").assertIsDisplayed()
        compose.onNodeWithText("A|B").assertIsDisplayed()
        compose.onNodeWithText("<script>alert(1)</script>").assertIsDisplayed()
        compose.onNodeWithContentDescription("Copy code").assertIsEnabled()
        compose.onNodeWithContentDescription("Save code").assertIsEnabled()
    }
}
