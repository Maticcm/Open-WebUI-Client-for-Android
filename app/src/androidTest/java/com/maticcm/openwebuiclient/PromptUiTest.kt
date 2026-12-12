package com.maticcm.openwebuiclient

import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.ui.*
import org.junit.Rule
import org.junit.Test

class PromptUiTest {
    @get:Rule val compose = createComposeRule()

    private val source = WorkspacePrompt(PromptSummary("one", "Journey", "/trip", tags = listOf("Travel")), "Visit {{city}}")
    private val library = object : PromptLibrary {
        override suspend fun page(filter: PromptFilter, number: Int): PromptPage {
            val rows = listOf(source.summary).filter { it.name.contains(filter.query, true) }
            return PromptPage(rows, rows.size)
        }
        override suspend fun detail(id: String) = source
        override suspend fun tags() = listOf("Travel")
        override suspend fun canImport() = true
        override suspend fun importPrompt(draft: PromptDraft): WorkspacePrompt = error("Unexpected import")
        override suspend fun canExport() = true
        override suspend fun export(id: String) = "[]"
        override suspend fun clone(source: WorkspacePrompt, draft: PromptDraft, copySharing: Boolean): WorkspacePrompt = error("Unexpected clone")
        override suspend fun save(original: WorkspacePrompt?, draft: PromptDraft): WorkspacePrompt = error("Unexpected write")
        override suspend fun delete(original: WorkspacePrompt) = error("Unexpected delete")
    }

    @Test fun aFailedExportPermissionCheckDoesNotHideThePrompt() {
        val offline = object : PromptLibrary by library {
            override suspend fun canExport(): Boolean = throw ApiException(null, "Offline", offline = true)
        }
        compose.setContent {
            CompositionLocalProvider(LocalPromptLibrary provides offline) {
                OpenWebUiTheme(Appearance.LIGHT) { Surface { PromptScreen {} } }
            }
        }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Journey").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Journey").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Visit {{city}}").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Visit {{city}}").assertIsDisplayed()
        compose.onNodeWithText("Export prompt").assertDoesNotExist()
    }

    @Test fun accentedCommandIsNormalizedInCloneEditor() {
        val accented = source.copy(summary = source.summary.copy(name = "Café", command = "/Čuk Café"))
        val localized = object : PromptLibrary by library {
            override suspend fun page(filter: PromptFilter, number: Int) = PromptPage(listOf(accented.summary), 1)
            override suspend fun detail(id: String) = accented
        }
        compose.setContent {
            CompositionLocalProvider(LocalPromptLibrary provides localized) {
                OpenWebUiTheme(Appearance.DARK) { Surface { PromptScreen {} } }
            }
        }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Café").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Café").performClick()
        compose.onNodeWithText("Clone prompt").performClick()
        compose.onNodeWithContentDescription("Command").assertTextEquals("/cuk-cafe-clone")
    }

    @Test fun readOnlyResultCanBeClonedButNeverEditedOrDeleted() {
        compose.setContent {
            CompositionLocalProvider(LocalPromptLibrary provides library) {
                OpenWebUiTheme(Appearance.LIGHT) { Surface { PromptScreen {} } }
            }
        }
        val search = compose.onNodeWithContentDescription("Search prompts")
        search.performTextInput("missing")
        compose.waitUntil(5000) { compose.onAllNodesWithText("No matching prompts.").fetchSemanticsNodes().isNotEmpty() }
        search.performTextReplacement("journey")
        compose.waitUntil(5000) { compose.onAllNodesWithText("Journey").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Journey").performClick()
        compose.onNodeWithText("Visit {{city}}").assertIsDisplayed()
        compose.onNodeWithText("Edit prompt").assertDoesNotExist()
        compose.onNodeWithText("Delete prompt").assertDoesNotExist()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Export prompt").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Clone prompt").performClick()
        compose.onNodeWithContentDescription("Command").assertTextEquals("/trip-clone")
        compose.onNodeWithContentDescription("Command").performTextReplacement("bad command")
        compose.onNodeWithText("Save").assertIsNotEnabled()
    }
}
