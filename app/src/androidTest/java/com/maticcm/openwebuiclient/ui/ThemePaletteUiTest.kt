package com.maticcm.openwebuiclient.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ThemePaletteUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun appearanceAndPaletteStaySelectableAtDoubleFontScale() {
        var state by mutableStateOf(ClientState(destination = Destination.THEMES, appearance = Appearance.DARK))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                OpenWebUiApp(state) { action ->
                    when (action) {
                        is ClientAction.SetReading -> state = state.copy(reading = action.reading)
                        is ClientAction.SetAppearance -> state = state.copy(appearance = action.appearance)
                        else -> Unit
                    }
                }
            }
        }
        compose.onNodeWithText("Light").performClick().assertIsSelected()
        compose.onNodeWithText("Midnight Blue").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Midnight Blue").assertIsSelected()
        compose.onNodeWithText("Custom color").performScrollTo().performClick()
        compose.onNodeWithContentDescription("HEX color").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Reset appearance").performScrollTo().performClick()
        compose.runOnIdle { check(state.appearance == Appearance.SYSTEM && state.reading.theme == ThemePreferences()) }
    }

    @Test fun palettesRenderAndTextContrastIsReadable() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("themeLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val model = ChatModel("fixture", "Assistant")
        val chat = Conversation("fixture", "Theme preview", listOf(
            ChatMessage("user", Role.USER, "How can I make a quiet morning routine?"),
            ChatMessage("assistant", Role.ASSISTANT, "Start with a glass of water and a few minutes away from your screen."),
        ), modelId = model.id)
        var state by mutableStateOf(ClientState(destination = Destination.CHAT, accountName = "Alex",
            models = listOf(model), selectedModel = model, conversation = chat))
        compose.setContent { OpenWebUiApp(state) {} }
        val directory = File(checkNotNull(context.getExternalFilesDir(null)), "theme-lab").apply { mkdirs() }
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance() + .05f
            val y = b.luminance() + .05f
            return maxOf(x, y) / minOf(x, y)
        }
        for (appearance in listOf(Appearance.LIGHT, Appearance.DARK)) {
            for (theme in ColorTheme.entries) {
                if (theme == ColorTheme.DYNAMIC && Build.VERSION.SDK_INT < 31) continue
                val preference = ThemePreferences(theme = theme)
                val colors = resolveThemeColors(context, appearance == Appearance.DARK, preference)
                check(contrast(colors.onSurface, colors.surface) >= 4.5f) { "$appearance $theme surface text" }
                check(contrast(colors.onBackground, colors.background) >= 4.5f) { "$appearance $theme background text" }
                check(contrast(colors.onSurfaceVariant, colors.surface) >= 4.5f) { "$appearance $theme secondary text" }
                check(contrast(colors.onPrimary, colors.primary) >= 4.5f) { "$appearance $theme primary text" }
                compose.runOnIdle { state = state.copy(appearance = appearance, reading = state.reading.copy(theme = preference)) }
                compose.waitForIdle()
                val screenshot = instrumentation.uiAutomation.takeScreenshot()
                try {
                    File(directory, "${theme.name.lowercase()}-${appearance.name.lowercase()}.png").outputStream().use {
                        check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                } finally { screenshot.recycle() }
            }
            for (accent in listOf(0xff000000L, 0xffffffffL, 0xffffff00L, 0xff0000ffL)) {
                for (tinted in listOf(false, true)) {
                    val colors = resolveThemeColors(context, appearance == Appearance.DARK,
                        ThemePreferences(ColorTheme.CUSTOM, accent, tinted))
                    check(contrast(colors.primary, colors.background) >= 4.5f) { "$appearance custom accent $accent" }
                    check(contrast(colors.onPrimary, colors.primary) >= 4.5f) { "$appearance custom button $accent" }
                }
            }
        }
    }

    @Test fun customHexAndResetUpdatePreferences() {
        var state by mutableStateOf(ClientState(destination = Destination.THEMES, appearance = Appearance.DARK))
        compose.setContent {
            OpenWebUiApp(state) { action ->
                when (action) {
                    is ClientAction.SetReading -> state = state.copy(reading = action.reading)
                    is ClientAction.SetAppearance -> state = state.copy(appearance = action.appearance)
                    else -> Unit
                }
            }
        }
        compose.onNodeWithText("Custom color").performScrollTo().performClick()
        val hex = compose.onNodeWithContentDescription("HEX color")
        hex.performScrollTo().performTextClearance()
        hex.performTextInput("123456")
        compose.runOnIdle {
            check(state.reading.theme.theme == ColorTheme.CUSTOM && state.reading.theme.customAccent == 0xff123456L)
        }
        compose.onNodeWithText("Reset appearance").performScrollTo().performClick()
        compose.runOnIdle { check(state.reading.theme == ThemePreferences() && state.appearance == Appearance.SYSTEM) }
    }
}
