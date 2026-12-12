package com.maticcm.openwebuiclient.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.ReadingTypeface

internal fun TextStyle.forReading(preferences: ReadingPreferences, applyTypeface: Boolean = true): TextStyle = copy(
    fontSize = fontSize * preferences.size.multiplier,
    lineHeight = lineHeight * preferences.size.multiplier,
    fontFamily = if (applyTypeface && preferences.typeface == ReadingTypeface.SERIF) FontFamily.Serif else fontFamily,
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF17634F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEFE5),
    onPrimaryContainer = Color(0xFF17513F),
    secondary = Color(0xFF4F6359),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4EDE6),
    onSecondaryContainer = Color(0xFF25372D),
    background = Color(0xFFF8F9F6),
    onBackground = Color(0xFF1A211E),
    surface = Color.White,
    onSurface = Color(0xFF1A211E),
    surfaceVariant = Color(0xFFEFF3EF),
    onSurfaceVariant = Color(0xFF52605A),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2F5F0),
    surfaceContainer = Color(0xFFEFF3EF),
    surfaceContainerHigh = Color(0xFFE6ECE6),
    outline = Color(0xFF77867D),
    outlineVariant = Color(0xFFDFE6DF),
    error = Color(0xFFA33434),
    onError = Color.White,
    errorContainer = Color(0xFFFFE6E3),
    onErrorContainer = Color(0xFF762322),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF98D8BE),
    onPrimary = Color(0xFF10382B),
    primaryContainer = Color(0xFF214D3E),
    onPrimaryContainer = Color(0xFFBDE6D5),
    secondary = Color(0xFFB7CCC1),
    onSecondary = Color(0xFF23392E),
    secondaryContainer = Color(0xFF293C32),
    onSecondaryContainer = Color(0xFFD5E7DC),
    background = Color(0xFF111614),
    onBackground = Color(0xFFEDF3EF),
    surface = Color(0xFF191F1C),
    onSurface = Color(0xFFEDF3EF),
    surfaceVariant = Color(0xFF232A26),
    onSurfaceVariant = Color(0xFFB1BEB6),
    surfaceContainerLowest = Color(0xFF111614),
    surfaceContainerLow = Color(0xFF191F1C),
    surfaceContainer = Color(0xFF232A26),
    surfaceContainerHigh = Color(0xFF2C3530),
    outline = Color(0xFF6B7F72),
    outlineVariant = Color(0xFF303A34),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF541E1D),
    onErrorContainer = Color(0xFFFFDCD7),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-1.35).sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 25.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.55).sp,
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
    val gutter: androidx.compose.ui.unit.Dp = 20.dp,
    val contentWidth: androidx.compose.ui.unit.Dp = 680.dp,
    val touchTarget: androidx.compose.ui.unit.Dp = 48.dp,
)

internal val Layout = LayoutTokens()

@Composable
internal fun OpenWebUiTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val dark = when (appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
