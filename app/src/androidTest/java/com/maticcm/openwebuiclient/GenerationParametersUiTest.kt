package com.maticcm.openwebuiclient

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.GenerationParameters
import com.maticcm.openwebuiclient.ui.GenerationParametersRow
import com.maticcm.openwebuiclient.ui.OpenWebUiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class GenerationParametersUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun editValidateCancelAndReset() {
        val applied = mutableStateOf(GenerationParameters())
        compose.setContent {
            OpenWebUiTheme(Appearance.DARK) {
                GenerationParametersRow(applied.value) { applied.value = it }
            }
        }
        fun open() = compose.onNode(hasText("Generation settings") and hasClickAction()).performClick()
        fun edit(label: String, text: String) = compose.onNodeWithContentDescription(label)
            .performScrollTo().performTextReplacement(text)
        fun tap(label: String) = compose.onNodeWithText(label).performScrollTo().performClick()

        open()
        edit("Temperature", "2.5")
        compose.onNodeWithText("Apply").assertIsNotEnabled()
        edit("Temperature", "0.7")
        edit("Top P", "0.9")
        edit("Max tokens", "500")
        edit("Seed", "0")
        tap("Apply")
        val expected = GenerationParameters(0.7, 0.9, 500, 0)
        compose.runOnIdle { assertEquals(expected, applied.value) }

        open()
        tap("Reset to defaults")
        tap("Cancel")
        compose.runOnIdle { assertEquals(expected, applied.value) }

        open()
        tap("Reset to defaults")
        tap("Apply")
        compose.runOnIdle { assertEquals(GenerationParameters(), applied.value) }
    }
}
