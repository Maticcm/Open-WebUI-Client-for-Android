package com.maticcm.openwebuiclient.core

import kotlinx.serialization.Serializable

enum class ApplicationFont(val label: String) {
    INTER("Inter"),
    ROBOTO_FLEX("Roboto Flex"),
    MANROPE("Manrope"),
    DM_SANS("DM Sans"),
    GEIST("Geist"),
    PLUS_JAKARTA_SANS("Plus Jakarta Sans"),
    OUTFIT("Outfit"),
    IBM_PLEX_SANS("IBM Plex Sans"),
    SOURCE_SANS_3("Source Sans 3"),
    OPEN_SANS("Open Sans"),
    LATO("Lato"),
    SYSTEM("Android system default"),
}

enum class CodeFont(val label: String) {
    JETBRAINS_MONO("JetBrains Mono"),
    FIRA_CODE("Fira Code"),
    GEIST_MONO("Geist Mono"),
    IBM_PLEX_MONO("IBM Plex Mono"),
    SYSTEM("System monospace"),
}

enum class LineSpacing(val multiplier: Float, val label: String) {
    CLOSE(.91f, "Close"),
    STANDARD(1f, "Standard"),
    RELAXED(1.13f, "Relaxed"),
    OPEN(1.26f, "Open"),
}

@Serializable
data class TypographyPreferences(
    val applicationFont: ApplicationFont = ApplicationFont.INTER,
    val conversationFont: ApplicationFont? = null,
    val codeFont: CodeFont = CodeFont.JETBRAINS_MONO,
    val lineSpacing: LineSpacing = LineSpacing.STANDARD,
)
