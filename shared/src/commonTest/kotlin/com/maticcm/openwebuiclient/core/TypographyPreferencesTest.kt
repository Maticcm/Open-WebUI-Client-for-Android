package com.maticcm.openwebuiclient.core

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class TypographyPreferencesTest {
    @Test
    fun loadsLegacyReadingPreferencesWithBundledDefaultFonts() {
        val settings = Json.decodeFromString<ReadingPreferences>(
            """{"size":"LARGE","typeface":"SERIF","compactSpacing":true}""",
        )

        assertEquals(ReadingSize.LARGE, settings.size)
        assertEquals(ReadingTypeface.SERIF, settings.typeface)
        assertEquals(true, settings.compactSpacing)
        assertEquals(TypographyPreferences(ApplicationFont.INTER, null, CodeFont.JETBRAINS_MONO), settings.typography)
    }

    @Test
    fun roundTripsIndependentTypographySettings() {
        val settings = ReadingPreferences(
            size = ReadingSize.EXTRA_LARGE,
            typography = TypographyPreferences(
                applicationFont = ApplicationFont.DM_SANS,
                conversationFont = ApplicationFont.IBM_PLEX_SANS,
                codeFont = CodeFont.FIRA_CODE,
                lineSpacing = LineSpacing.RELAXED,
            ),
        )

        assertEquals(settings, Json.decodeFromString<ReadingPreferences>(Json.encodeToString(settings)))
    }
}
