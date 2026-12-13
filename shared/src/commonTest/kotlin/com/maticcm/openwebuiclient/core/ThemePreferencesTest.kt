package com.maticcm.openwebuiclient.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ThemePreferencesTest {
    @Test fun existingPreferencesKeepMonochromeAndCustomSettingsRoundTrip() {
        val old = Json.decodeFromString<ReadingPreferences>("{}")
        assertEquals(ThemePreferences(), old.theme)
        val changed = old.copy(theme = ThemePreferences(ColorTheme.CUSTOM, 0xff123456, false))
        assertEquals(changed, Json.decodeFromString<ReadingPreferences>(Json.encodeToString(changed)))
    }

    @Test fun namedPalettesHaveDistinctLightAndDarkTokens() {
        for (theme in ColorTheme.entries) {
            if (theme in listOf(ColorTheme.MONOCHROME, ColorTheme.CUSTOM, ColorTheme.DYNAMIC)) {
                assertNull(paletteFor(theme))
            } else {
                val palette = assertNotNull(paletteFor(theme))
                kotlin.test.assertNotEquals(palette.light.background, palette.dark.background)
                kotlin.test.assertNotEquals(palette.light.accent, palette.dark.accent)
            }
        }
    }
}
