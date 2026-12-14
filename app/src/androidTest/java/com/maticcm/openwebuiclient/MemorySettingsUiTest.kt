package com.maticcm.openwebuiclient

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.MemoryRepository
import com.maticcm.openwebuiclient.ui.LocalMemoryRepository
import com.maticcm.openwebuiclient.ui.MemorySettings
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MemorySettingsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun addSearchEditAndConfirmDeletion() {
        var saved: JsonObject? = null
        val repository = MemoryRepository { path, body, delete ->
            when {
                path.last() == "config" -> Json.parseToJsonElement("""{"features":{"enable_memories":true}}""")
                "auths" in path -> Json.parseToJsonElement("""{"role":"admin"}""")
                delete -> {
                    saved = null
                    JsonPrimitive(true)
                }
                body != null -> buildJsonObject {
                    put("id", "sample")
                    put("updated_at", 42)
                    put("content", body.getValue("content"))
                }.also { saved = it }
                else -> JsonArray(listOfNotNull(saved))
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalMemoryRepository provides repository) {
                OpenWebUiTheme(Appearance.DARK) { MemorySettings() }
            }
        }
        compose.onNodeWithText("Memories").performClick()
        compose.onNodeWithText("Add memory").performClick()
        compose.onNodeWithContentDescription("Memory").performTextReplacement("I enjoy walking.")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithContentDescription("Search memories").performTextReplacement("swim")
        compose.onNodeWithText("No memories match your search.").assertExists()
        compose.onNodeWithContentDescription("Search memories").performTextClearance()
        compose.onNodeWithText("I enjoy walking.").performClick()
        compose.onNodeWithContentDescription("Memory").performTextReplacement("I enjoy swimming.")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("I enjoy swimming.").assertExists()
        compose.onNodeWithContentDescription("Delete memory").performClick()
        compose.runOnIdle { assertNotNull(saved) }
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("No saved memories yet.").assertExists()
        compose.runOnIdle { assertNull(saved) }
    }
}
