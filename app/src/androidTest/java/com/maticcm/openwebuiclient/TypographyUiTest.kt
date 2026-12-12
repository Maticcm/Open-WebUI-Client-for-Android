package com.maticcm.openwebuiclient

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.maticcm.openwebuiclient.core.ApplicationFont
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.ClientAction
import com.maticcm.openwebuiclient.core.ClientState
import com.maticcm.openwebuiclient.core.CodeFont
import com.maticcm.openwebuiclient.core.Destination
import com.maticcm.openwebuiclient.core.LineSpacing
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.ReadingSize
import com.maticcm.openwebuiclient.ui.OpenWebUiApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TypographyUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun appliesAllBundledAndSystemChoicesAndResetsReadingStyles() {
        var state by mutableStateOf(ClientState(destination = Destination.TYPOGRAPHY, appearance = Appearance.DARK))
        compose.setContent {
            OpenWebUiApp(state) { action ->
                if (action is ClientAction.SetReading) state = state.copy(reading = action.reading)
            }
        }

        for (font in ApplicationFont.entries.drop(1) + ApplicationFont.INTER) {
            selectFont("Application font", font.label)
            compose.runOnIdle { assertEquals(font, state.reading.typography.applicationFont) }
        }
        for (font in CodeFont.entries.drop(1) + CodeFont.JETBRAINS_MONO) {
            selectFont("Code font", font.label)
            compose.runOnIdle { assertEquals(font, state.reading.typography.codeFont) }
        }
        selectFont("Conversation font", ApplicationFont.MANROPE.label)
        compose.onNodeWithText("Extra large").performScrollTo().performClick()
        compose.onNodeWithText("Open").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(ApplicationFont.INTER, state.reading.typography.applicationFont)
            assertEquals(ApplicationFont.MANROPE, state.reading.typography.conversationFont)
            assertEquals(ReadingSize.EXTRA_LARGE, state.reading.size)
            assertEquals(LineSpacing.OPEN, state.reading.typography.lineSpacing)
        }

        compose.onNodeWithText("Reset to defaults").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(ReadingPreferences(), state.reading) }
    }

    private fun selectFont(picker: String, option: String) {
        compose.onNodeWithText(picker).performScrollTo().performClick()
        compose.onNodeWithTag("font-options").performScrollToNode(hasText(option))
        compose.onNodeWithText(option).performClick()
    }
}
