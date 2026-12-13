package com.maticcm.openwebuiclient.core

import kotlinx.serialization.Serializable

/** Platform-independent appearance choices; Android supplies dynamic system colors. */
@Serializable
enum class ColorTheme(val label: String) {
    MONOCHROME("Monochrome"), GRAPHITE("Graphite"), SLATE("Slate"), OCEAN("Ocean Blue"),
    MIDNIGHT("Midnight Blue"), LAVENDER("Lavender"), EMERALD("Emerald"), ROSE("Rose"),
    AMBER("Amber"), NORD("Nord"), GRUVBOX("Gruvbox"), CATPPUCCIN("Catppuccin"),
    CUSTOM("Custom color"), DYNAMIC("System dynamic colors"),
}

@Serializable
data class ThemePreferences(
    val theme: ColorTheme = ColorTheme.MONOCHROME,
    val customAccent: Long = 0xff526fa8,
    val tintedBackgrounds: Boolean = true,
)

/** ARGB design tokens, kept free of Android or Compose types for future clients. */
data class ThemeVariant(
    val background: Long, val surface: Long, val raised: Long, val text: Long,
    val secondaryText: Long, val accent: Long, val onAccent: Long, val outline: Long,
)
data class ThemePalette(val light: ThemeVariant, val dark: ThemeVariant)

private fun variant(bg: Long, surface: Long, raised: Long, text: Long, secondary: Long,
    accent: Long, onAccent: Long, outline: Long) = ThemeVariant(bg, surface, raised, text, secondary, accent, onAccent, outline)

/** Hand-selected pairs: surfaces, foregrounds and accents are specified separately for each mode. */
fun paletteFor(theme: ColorTheme): ThemePalette? = when (theme) {
    ColorTheme.GRAPHITE -> ThemePalette(
        variant(0xfffaf9f8, 0xfff3f2f1, 0xffeae8e6, 0xff242221, 0xff615d5a, 0xff4c4744, 0xffffffff, 0xffcdc8c4),
        variant(0xff171615, 0xff201e1c, 0xff302d2b, 0xfff0ece9, 0xffc4bcb6, 0xffd5c9c1, 0xff25201d, 0xff514a46))
    ColorTheme.SLATE -> ThemePalette(
        variant(0xfff8fafc, 0xfff0f3f6, 0xffe5eaf0, 0xff202a36, 0xff526171, 0xff405e78, 0xffffffff, 0xffbbc8d3),
        variant(0xff141a20, 0xff1b242c, 0xff29343e, 0xffe4edf5, 0xffb3c2cf, 0xffadc8df, 0xff132b3f, 0xff465765))
    ColorTheme.OCEAN -> ThemePalette(
        variant(0xfff8fbfd, 0xffedf5f9, 0xffe0edf4, 0xff152d3a, 0xff4b6573, 0xff075f87, 0xffffffff, 0xffaec9d6),
        variant(0xff101b21, 0xff172832, 0xff213b48, 0xffe0f0f7, 0xffafc9d6, 0xff80c9eb, 0xff002c40, 0xff3d5968))
    ColorTheme.MIDNIGHT -> ThemePalette(
        variant(0xfff9faff, 0xfff0f2fb, 0xffe3e8f5, 0xff20283c, 0xff535f78, 0xff394f8a, 0xffffffff, 0xffbdc8dc),
        variant(0xff111523, 0xff191f32, 0xff282f49, 0xffe6eaff, 0xffbac4df, 0xffb1c3ff, 0xff182c62, 0xff48536d))
    ColorTheme.LAVENDER -> ThemePalette(
        variant(0xfffcf9fe, 0xfff6effa, 0xffebe2f1, 0xff30233a, 0xff6a5a72, 0xff76538c, 0xffffffff, 0xffcdbed6),
        variant(0xff1c1621, 0xff29202f, 0xff392d40, 0xfff2e7f8, 0xffcdbdd4, 0xffd8b8ec, 0xff3b204c, 0xff625269))
    ColorTheme.EMERALD -> ThemePalette(
        variant(0xfff8fcf9, 0xffedf6f0, 0xffe0eee4, 0xff1c3023, 0xff526a59, 0xff286b47, 0xffffffff, 0xffb5cbbb),
        variant(0xff121c16, 0xff1b2a20, 0xff293b2f, 0xffe2f1e5, 0xffb7cdbb, 0xff9ad5ac, 0xff103b21, 0xff4b6352))
    ColorTheme.ROSE -> ThemePalette(
        variant(0xfffff9f9, 0xfffaeff0, 0xfff2e2e4, 0xff382327, 0xff73595e, 0xff934d61, 0xffffffff, 0xffd9bec3),
        variant(0xff211719, 0xff301f23, 0xff422b30, 0xfff9e8ea, 0xffd6bec2, 0xfff0b5c2, 0xff501d2b, 0xff694c52))
    ColorTheme.AMBER -> ThemePalette(
        variant(0xfffffbf5, 0xfff8f1e6, 0xffefe5d6, 0xff342a1d, 0xff70604d, 0xff815b18, 0xffffffff, 0xffd5c4aa),
        variant(0xff1e1a13, 0xff2b2419, 0xff3d3222, 0xfff5ecde, 0xffd2c3ad, 0xffe8c178, 0xff412d04, 0xff685843))
    ColorTheme.NORD -> ThemePalette(
        variant(0xfff7f9fc, 0xffeceff4, 0xffe0e6ee, 0xff2e3440, 0xff4c566a, 0xff365e7d, 0xffffffff, 0xffb6c3d1),
        variant(0xff242933, 0xff2e3440, 0xff3b4252, 0xffeceff4, 0xffc6cfdd, 0xff88c0d0, 0xff18333d, 0xff59677b))
    ColorTheme.GRUVBOX -> ThemePalette(
        variant(0xfffbf1c7, 0xfff2e5bc, 0xffebdbb2, 0xff282828, 0xff665c54, 0xff8f3f23, 0xffffffff, 0xffc4ad7f),
        variant(0xff1d2021, 0xff282828, 0xff3c3836, 0xfffbf1c7, 0xffd5c4a1, 0xfffabd2f, 0xff332300, 0xff665c54))
    ColorTheme.CATPPUCCIN -> ThemePalette(
        variant(0xffeff1f5, 0xffe6e9ef, 0xffdce0e8, 0xff4c4f69, 0xff5c5f77, 0xff6942a5, 0xffffffff, 0xffacb0be),
        variant(0xff181825, 0xff1e1e2e, 0xff313244, 0xffcdd6f4, 0xffbac2de, 0xffcba6f7, 0xff301b4a, 0xff585b70))
    ColorTheme.MONOCHROME, ColorTheme.CUSTOM, ColorTheme.DYNAMIC -> null
}
