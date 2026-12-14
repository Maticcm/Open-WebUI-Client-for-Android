package com.maticcm.openwebuiclient.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.maticcm.openwebuiclient.R
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.ApplicationFont
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.ReadingTypeface
import com.maticcm.openwebuiclient.core.ColorTheme
import com.maticcm.openwebuiclient.core.ThemePreferences
import com.maticcm.openwebuiclient.core.ThemeVariant
import com.maticcm.openwebuiclient.core.paletteFor

internal fun TextStyle.forReading(preferences: ReadingPreferences, applyTypeface: Boolean = true): TextStyle = copy(
    fontSize = fontSize * preferences.size.multiplier,
    lineHeight = lineHeight * preferences.size.multiplier * preferences.typography.lineSpacing.multiplier,
    fontFamily = when {
        !applyTypeface -> fontFamily
        preferences.typography.conversationFont != null -> preferences.typography.conversationFont?.family
        preferences.typeface == ReadingTypeface.SERIF -> FontFamily.Serif
        else -> preferences.typography.applicationFont.family
    },
)

private fun Context.lightChatColors() = lightColorScheme(
    primary = Color(getColor(R.color.chat_light_primary)),
    onPrimary = Color(getColor(R.color.chat_light_on_primary)),
    primaryContainer = Color(getColor(R.color.chat_light_primary_container)),
    onPrimaryContainer = Color(getColor(R.color.chat_light_on_primary_container)),
    secondary = Color(getColor(R.color.chat_light_secondary)),
    onSecondary = Color(getColor(R.color.chat_light_on_secondary)),
    secondaryContainer = Color(getColor(R.color.chat_light_secondary_container)),
    onSecondaryContainer = Color(getColor(R.color.chat_light_on_secondary_container)),
    tertiary = Color(getColor(R.color.chat_light_secondary)),
    onTertiary = Color(getColor(R.color.chat_light_on_secondary)),
    tertiaryContainer = Color(getColor(R.color.chat_light_secondary_container)),
    onTertiaryContainer = Color(getColor(R.color.chat_light_on_secondary_container)),
    background = Color(getColor(R.color.chat_light_background)),
    onBackground = Color(getColor(R.color.chat_light_on_background)),
    surface = Color(getColor(R.color.chat_light_surface)),
    onSurface = Color(getColor(R.color.chat_light_on_surface)),
    surfaceVariant = Color(getColor(R.color.chat_light_surface_variant)),
    onSurfaceVariant = Color(getColor(R.color.chat_light_on_surface_variant)),
    surfaceContainerLowest = Color(getColor(R.color.chat_light_surface_container_lowest)),
    surfaceContainerLow = Color(getColor(R.color.chat_light_surface_container_low)),
    surfaceContainer = Color(getColor(R.color.chat_light_surface_container)),
    surfaceContainerHigh = Color(getColor(R.color.chat_light_surface_container_high)),
    surfaceContainerHighest = Color(getColor(R.color.chat_light_surface_container_highest)),
    surfaceBright = Color(getColor(R.color.chat_light_surface)),
    surfaceDim = Color(getColor(R.color.chat_light_surface_container_high)),
    surfaceTint = Color(getColor(R.color.chat_light_primary)),
    inverseSurface = Color(getColor(R.color.chat_dark_surface)),
    inverseOnSurface = Color(getColor(R.color.chat_dark_on_surface)),
    inversePrimary = Color(getColor(R.color.chat_dark_primary)),
    outline = Color(getColor(R.color.chat_light_outline)),
    outlineVariant = Color(getColor(R.color.chat_light_outline_variant)),
    error = Color(getColor(R.color.chat_light_error)),
    onError = Color(getColor(R.color.chat_light_on_error)),
    errorContainer = Color(getColor(R.color.chat_light_error_container)),
    onErrorContainer = Color(getColor(R.color.chat_light_on_error_container)),
)

private fun Context.darkChatColors() = darkColorScheme(
    primary = Color(getColor(R.color.chat_dark_primary)),
    onPrimary = Color(getColor(R.color.chat_dark_on_primary)),
    primaryContainer = Color(getColor(R.color.chat_dark_primary_container)),
    onPrimaryContainer = Color(getColor(R.color.chat_dark_on_primary_container)),
    secondary = Color(getColor(R.color.chat_dark_secondary)),
    onSecondary = Color(getColor(R.color.chat_dark_on_secondary)),
    secondaryContainer = Color(getColor(R.color.chat_dark_secondary_container)),
    onSecondaryContainer = Color(getColor(R.color.chat_dark_on_secondary_container)),
    tertiary = Color(getColor(R.color.chat_dark_secondary)),
    onTertiary = Color(getColor(R.color.chat_dark_on_secondary)),
    tertiaryContainer = Color(getColor(R.color.chat_dark_secondary_container)),
    onTertiaryContainer = Color(getColor(R.color.chat_dark_on_secondary_container)),
    background = Color(getColor(R.color.chat_dark_background)),
    onBackground = Color(getColor(R.color.chat_dark_on_background)),
    surface = Color(getColor(R.color.chat_dark_surface)),
    onSurface = Color(getColor(R.color.chat_dark_on_surface)),
    surfaceVariant = Color(getColor(R.color.chat_dark_surface_variant)),
    onSurfaceVariant = Color(getColor(R.color.chat_dark_on_surface_variant)),
    surfaceContainerLowest = Color(getColor(R.color.chat_dark_surface_container_lowest)),
    surfaceContainerLow = Color(getColor(R.color.chat_dark_surface_container_low)),
    surfaceContainer = Color(getColor(R.color.chat_dark_surface_container)),
    surfaceContainerHigh = Color(getColor(R.color.chat_dark_surface_container_high)),
    surfaceContainerHighest = Color(getColor(R.color.chat_dark_surface_container_highest)),
    surfaceBright = Color(getColor(R.color.chat_dark_surface_container_high)),
    surfaceDim = Color(getColor(R.color.chat_dark_background)),
    surfaceTint = Color(getColor(R.color.chat_dark_primary)),
    inverseSurface = Color(getColor(R.color.chat_light_surface)),
    inverseOnSurface = Color(getColor(R.color.chat_light_on_surface)),
    inversePrimary = Color(getColor(R.color.chat_light_primary)),
    outline = Color(getColor(R.color.chat_dark_outline)),
    outlineVariant = Color(getColor(R.color.chat_dark_outline_variant)),
    error = Color(getColor(R.color.chat_dark_error)),
    onError = Color(getColor(R.color.chat_dark_on_error)),
    errorContainer = Color(getColor(R.color.chat_dark_error_container)),
    onErrorContainer = Color(getColor(R.color.chat_dark_on_error_container)),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-1.5).sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 27.sp,
        lineHeight = 33.sp,
        letterSpacing = (-0.8).sp,
    ),
    titleLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 21.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

internal data class LayoutTokens(
    val gutter: androidx.compose.ui.unit.Dp = 24.dp,
    val contentWidth: androidx.compose.ui.unit.Dp = 680.dp,
    val touchTarget: androidx.compose.ui.unit.Dp = 48.dp,
    val expandedWidth: androidx.compose.ui.unit.Dp = 840.dp,
    val drawerCompactWidth: androidx.compose.ui.unit.Dp = 372.dp,
    val drawerExpandedWidth: androidx.compose.ui.unit.Dp = 296.dp,
)

internal val Layout = LayoutTokens()

@Composable
internal fun inkAccent(): Color = MaterialTheme.colorScheme.onSurface

private fun Typography.withFont(font: FontFamily) = copy(
    displayLarge = displayLarge.copy(fontFamily = font),
    displayMedium = displayMedium.copy(fontFamily = font),
    displaySmall = displaySmall.copy(fontFamily = font),
    headlineLarge = headlineLarge.copy(fontFamily = font),
    headlineMedium = headlineMedium.copy(fontFamily = font),
    headlineSmall = headlineSmall.copy(fontFamily = font),
    titleLarge = titleLarge.copy(fontFamily = font),
    titleMedium = titleMedium.copy(fontFamily = font),
    titleSmall = titleSmall.copy(fontFamily = font),
    bodyLarge = bodyLarge.copy(fontFamily = font),
    bodyMedium = bodyMedium.copy(fontFamily = font),
    bodySmall = bodySmall.copy(fontFamily = font),
    labelLarge = labelLarge.copy(fontFamily = font),
    labelMedium = labelMedium.copy(fontFamily = font),
    labelSmall = labelSmall.copy(fontFamily = font),
)

@Composable
internal fun OpenWebUiTheme(
    appearance: Appearance,
    applicationFont: ApplicationFont = ApplicationFont.INTER,
    theme: ThemePreferences = ThemePreferences(),
    content: @Composable () -> Unit,
) {
    val dark = when (appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    val context = LocalContext.current
    val target = remember(context, dark, theme) { resolveThemeColors(context, dark, theme) }
    val scheme = animateScheme(target)
    MaterialTheme(
        colorScheme = scheme,
        typography = remember(applicationFont) { AppTypography.withFont(applicationFont.family) },
        shapes = AppShapes,
        content = content,
    )
}

internal fun resolveThemeColors(context: Context, dark: Boolean, theme: ThemePreferences): ColorScheme {
    val base = if (dark) context.darkChatColors() else context.lightChatColors()
    return when (theme.theme) {
            ColorTheme.MONOCHROME -> base
            ColorTheme.DYNAMIC -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dynamic = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                if (theme.tintedBackgrounds) dynamic else base.copy(
                    primary = dynamic.primary, onPrimary = dynamic.onPrimary,
                    primaryContainer = dynamic.primaryContainer, onPrimaryContainer = dynamic.onPrimaryContainer,
                    secondary = dynamic.secondary, onSecondary = dynamic.onSecondary,
                    secondaryContainer = dynamic.secondaryContainer, onSecondaryContainer = dynamic.onSecondaryContainer,
                )
            } else base
            ColorTheme.CUSTOM -> customColors(base, theme, dark)
            else -> paletteFor(theme.theme)?.let { palette ->
                applyVariant(base, if (dark) palette.dark else palette.light, theme.tintedBackgrounds)
            } ?: base
    }
}

private fun applyVariant(base: ColorScheme, v: ThemeVariant, tinted: Boolean): ColorScheme {
    val background = if (tinted) Color(v.background) else base.background
    val surface = if (tinted) Color(v.surface) else base.surface
    val raised = if (tinted) Color(v.raised) else base.surfaceContainerHigh
    val text = if (tinted) Color(v.text) else base.onSurface
    val secondary = if (tinted) Color(v.secondaryText) else base.onSurfaceVariant
    val accent = Color(v.accent)
    return base.copy(
        primary = accent, onPrimary = Color(v.onAccent), primaryContainer = raised, onPrimaryContainer = text,
        secondary = accent, onSecondary = Color(v.onAccent), secondaryContainer = raised, onSecondaryContainer = text,
        tertiary = accent, onTertiary = Color(v.onAccent), tertiaryContainer = raised, onTertiaryContainer = text,
        background = background, onBackground = text, surface = surface, onSurface = text,
        surfaceVariant = raised, onSurfaceVariant = secondary, surfaceContainerLowest = background,
        surfaceContainerLow = surface, surfaceContainer = surface, surfaceContainerHigh = raised,
        surfaceContainerHighest = raised, surfaceBright = surface, surfaceDim = background,
        surfaceTint = accent, outline = if (tinted) Color(v.outline) else base.outline,
        outlineVariant = if (tinted) Color(v.outline) else base.outlineVariant,
    )
}

private fun customColors(base: ColorScheme, theme: ThemePreferences, dark: Boolean): ColorScheme {
    val requested = Color((theme.customAccent and 0x00ffffff) or 0xff000000)
    fun tint(surface: Color, strength: Float) =
        if (theme.tintedBackgrounds) lerp(surface, requested, strength) else surface
    val background = tint(base.background, if (dark) .06f else .035f)
    val surface = tint(base.surface, if (dark) .06f else .025f)
    val raised = tint(base.surfaceContainerHigh, if (dark) .09f else .04f)

    // Pick the smallest adjustment readable on every surface, including sheets and menu rows.
    // Always tint from the chosen color, so contrast correction cannot shift the target itself.
    val low = minOf(background.luminance(), surface.luminance(), raised.luminance()) + .05f
    val high = maxOf(background.luminance(), surface.luminance(), raised.luminance()) + .05f
    fun legible(color: Color): Boolean {
        val value = color.luminance() + .05f
        return if (dark) value >= high * 4.5f else low >= value * 4.5f
    }
    val accent = if (legible(requested)) requested else {
        val endpoint = if (dark) Color.White else Color.Black
        var start = 0f
        var end = 1f
        repeat(10) {
            val mix = (start + end) / 2f
            if (legible(lerp(requested, endpoint, mix))) end = mix else start = mix
        }
        lerp(requested, endpoint, end)
    }
    val onAccent = if (accent.luminance() + .05f >= .225f) Color.Black else Color.White
    return base.copy(primary = accent, onPrimary = onAccent, secondary = accent, onSecondary = onAccent,
        tertiary = accent, onTertiary = onAccent, background = background, surface = surface,
        primaryContainer = raised, onPrimaryContainer = base.onSurface,
        secondaryContainer = raised, onSecondaryContainer = base.onSurface,
        tertiaryContainer = raised, onTertiaryContainer = base.onSurface,
        surfaceContainerLowest = background, surfaceDim = background, surfaceBright = surface,
        surfaceContainerLow = surface, surfaceContainer = surface, surfaceContainerHigh = raised,
        surfaceContainerHighest = raised, surfaceVariant = raised, surfaceTint = accent)
}

@Composable
private fun animateScheme(target: ColorScheme): ColorScheme {
    @Composable fun animated(color: Color) = animateColorAsState(color, tween(200), label = "Theme color").value
    return target.copy(
        primary = animated(target.primary), onPrimary = animated(target.onPrimary),
        primaryContainer = animated(target.primaryContainer), onPrimaryContainer = animated(target.onPrimaryContainer),
        secondary = animated(target.secondary), onSecondary = animated(target.onSecondary),
        secondaryContainer = animated(target.secondaryContainer), onSecondaryContainer = animated(target.onSecondaryContainer),
        tertiary = animated(target.tertiary), onTertiary = animated(target.onTertiary),
        tertiaryContainer = animated(target.tertiaryContainer), onTertiaryContainer = animated(target.onTertiaryContainer),
        background = animated(target.background), onBackground = animated(target.onBackground),
        surface = animated(target.surface), onSurface = animated(target.onSurface),
        surfaceVariant = animated(target.surfaceVariant), onSurfaceVariant = animated(target.onSurfaceVariant),
        surfaceContainerLowest = animated(target.surfaceContainerLowest), surfaceContainerLow = animated(target.surfaceContainerLow),
        surfaceContainer = animated(target.surfaceContainer), surfaceContainerHigh = animated(target.surfaceContainerHigh),
        surfaceContainerHighest = animated(target.surfaceContainerHighest), surfaceBright = animated(target.surfaceBright),
        surfaceDim = animated(target.surfaceDim), surfaceTint = animated(target.surfaceTint),
        outline = animated(target.outline), outlineVariant = animated(target.outlineVariant),
    )
}
