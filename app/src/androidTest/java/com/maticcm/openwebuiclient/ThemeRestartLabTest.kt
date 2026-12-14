package com.maticcm.openwebuiclient

import android.graphics.Bitmap
import android.os.Build
import android.os.Process
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import com.maticcm.openwebuiclient.data.local.ClientStore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Two independent instrumentation processes. The recovery marker only holds appearance values. */
class ThemeRestartLabTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun palettesAndCustomAccentAcrossProcesses() {
        val stage = InstrumentationRegistry.getArguments().getString("paletteStage")
        assumeTrue(stage in setOf("write", "restore"))
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        val store = ClientStore(context)
        val marker = File(context.filesDir, "theme-restart-lab.txt")
        val starting = runBlocking { store.load() }
        check(starting.profiles.single { it.id == starting.activeId }.endpoint.baseUrl.trimEnd('/') == "http://10.0.2.2:18080")
        if (stage == "write") {
            check(!marker.exists()) { "Restore previous theme test before repeating" }
            val theme = starting.reading.theme
            marker.writeText(listOf(Process.myPid(), starting.appearance, theme.theme,
                theme.customAccent, theme.tintedBackgrounds).joinToString("|"))
        }
        val record = marker.readText().split('|')
        val previous = ThemePreferences(ColorTheme.valueOf(record[2]), record[3].toLong(), record[4].toBooleanStrict())
        val originalMode = Appearance.valueOf(record[1])
        fun capture(label: String) {
            compose.waitForIdle()
            android.os.SystemClock.sleep(300)
            val image = runner.uiAutomation.takeScreenshot()
            try {
                File(context.cacheDir, "palette-$label.png").outputStream().use {
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally { image.recycle() }
        }
        fun tap(label: String) = compose.onNode(hasText(label) and hasClickAction()).performScrollTo().performClick()
        fun verifyStored(appearance: Appearance, theme: ThemePreferences) {
            compose.waitUntil(10_000) {
                val saved = runBlocking { store.load() }
                saved.appearance == appearance && saved.reading.theme == theme
            }
        }
        val custom = ThemePreferences(ColorTheme.CUSTOM, 0xff6945bbL, false)
        var pending = false
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var model: ClientViewModel
                scenario.onActivity { model = ViewModelProvider(it)[ClientViewModel::class.java] }
                compose.waitUntil(30_000) { !model.state.value.isBusy && model.state.value.accountName != null }
                val ready = model.state.value
                if (stage == "restore") {
                    check(Process.myPid() != record[0].toInt())
                    check(ready.appearance == Appearance.DARK && ready.reading.theme == custom)
                }
                scenario.onActivity { model.dispatch(ClientAction.OpenSettings) }
                compose.waitUntil(5_000) { compose.onAllNodesWithText("Color theme").fetchSemanticsNodes().isNotEmpty() }
                tap("Color theme")
                compose.waitUntil(5_000) { compose.onAllNodesWithText("Tint backgrounds").fetchSemanticsNodes().isNotEmpty() }
                if (stage == "write") {
                    for (mode in listOf(Appearance.LIGHT, Appearance.DARK)) {
                        tap(if (mode == Appearance.LIGHT) "Light" else "Dark")
                        val toggle = compose.onNodeWithText("Tint backgrounds").performScrollTo()
                        if (!model.state.value.reading.theme.tintedBackgrounds) toggle.performClick()
                        for (palette in ColorTheme.entries) {
                            if (palette == ColorTheme.DYNAMIC && Build.VERSION.SDK_INT < 31) continue
                            tap(palette.label)
                            compose.onNodeWithText(palette.label).assertIsSelected()
                            val selected = model.state.value.reading.theme
                            check(selected.theme == palette && selected.tintedBackgrounds)
                            verifyStored(mode, selected)
                            check(model.state.value.draft == ready.draft && model.state.value.conversation == ready.conversation)
                            if (palette == ColorTheme.MIDNIGHT || palette == ColorTheme.DYNAMIC) capture("$mode-$palette")
                        }
                    }
                    tap("Custom color")
                    tap("Tint backgrounds")
                    val field = compose.onNodeWithContentDescription("HEX color").performScrollTo()
                    field.performTextReplacement("#6945bb")
                    verifyStored(Appearance.DARK, custom)
                    capture("custom")
                    pending = true
                } else {
                    compose.onNodeWithText("Custom color").performScrollTo().assertIsSelected()
                    compose.onNodeWithText("Tint backgrounds").performScrollTo().assertIsOff()
                    compose.onNodeWithContentDescription("HEX color").performScrollTo().assertTextContains("6945BB")
                    capture("restored")
                    tap("Reset appearance")
                    verifyStored(Appearance.SYSTEM, ThemePreferences())
                    check(model.state.value.reading == ready.reading.copy(theme = ThemePreferences()))
                    compose.onNodeWithText("Monochrome").performScrollTo().assertIsSelected()
                }
            }
        } finally {
            if (!pending) {
                runBlocking {
                    store.saveAppearance(originalMode, store.load().reading.copy(theme = previous))
                }
                verifyStored(originalMode, previous)
                check(marker.delete())
            }
        }
    }
}
