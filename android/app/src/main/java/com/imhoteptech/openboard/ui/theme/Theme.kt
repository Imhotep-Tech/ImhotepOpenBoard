package com.imhoteptech.openboard.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class AppThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    DARK("dark", "Dark"),
    LIGHT("light", "Light");

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.firstOrNull { it.key == key } ?: DARK
    }
}

@Immutable
data class ObExtendedColors(
    val bg: Color,
    val bgElevated: Color,
    val bgCard: Color,
    val bgInput: Color,
    val border: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val textDim: Color,
    val accent: Color,
    val accentStrong: Color,
    val accentFg: Color,
    val accentSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val success: Color,
    val successSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val isDark: Boolean,
)

private val DarkExtendedColors = ObExtendedColors(
    bg = Color(0xFF0D0E11),
    bgElevated = Color(0xFF14161B),
    bgCard = Color(0xFF191C23),
    bgInput = Color(0xFF111318),
    border = Color(0x18FFFFFF),
    borderStrong = Color(0x2EFFFFFF),
    textPrimary = Color(0xFFF3F4F6),
    textMuted = Color(0xFF9CA3AF),
    textDim = Color(0xFF6B7280),
    accent = Color(0xFFFACC15),
    accentStrong = Color(0xFFEAB308),
    accentFg = Color(0xFF0D0E11),
    accentSoft = Color(0x26FACC15),
    danger = Color(0xFFF87171),
    dangerSoft = Color(0x24F87171),
    success = Color(0xFF4ADE80),
    successSoft = Color(0x244ADE80),
    warning = Color(0xFFFB923C),
    warningSoft = Color(0x26FB923C),
    isDark = true,
)

private val LightExtendedColors = ObExtendedColors(
    bg = Color(0xFFF4F5F7),
    bgElevated = Color(0xFFFFFFFF),
    bgCard = Color(0xFFFFFFFF),
    bgInput = Color(0xFFF3F4F6),
    border = Color(0x1A0F172A),
    borderStrong = Color(0x330F172A),
    textPrimary = Color(0xFF111827),
    textMuted = Color(0xFF4B5563),
    textDim = Color(0xFF6B7280),
    accent = Color(0xFFEAB308),
    accentStrong = Color(0xFFCA8A04),
    accentFg = Color(0xFF111827),
    accentSoft = Color(0x29EAB308),
    danger = Color(0xFFDC2626),
    dangerSoft = Color(0x1FDC2626),
    success = Color(0xFF16A34A),
    successSoft = Color(0x1F16A34A),
    warning = Color(0xFFD97706),
    warningSoft = Color(0x24D97706),
    isDark = false,
)

val LocalObColors = staticCompositionLocalOf { DarkExtendedColors }

private val ObDarkColorScheme = darkColorScheme(
    primary = Color(0xFFFACC15),
    onPrimary = Color(0xFF0D0E11),
    primaryContainer = Color(0xFF3A310A),
    onPrimaryContainer = Color(0xFFFDE047),
    secondary = Color(0xFFEAB308),
    onSecondary = Color(0xFF0D0E11),
    background = Color(0xFF0D0E11),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF14161B),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF191C23),
    onSurfaceVariant = Color(0xFF9CA3AF),
    outline = Color(0x29FFFFFF),
    error = Color(0xFFF87171),
    onError = Color(0xFF0D0E11),
)

private val ObLightColorScheme = lightColorScheme(
    primary = Color(0xFFEAB308),
    onPrimary = Color(0xFF111827),
    primaryContainer = Color(0xFFFEF08A),
    onPrimaryContainer = Color(0xFF422006),
    secondary = Color(0xFFCA8A04),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFF3F4F6),
    onSurfaceVariant = Color(0xFF4B5563),
    outline = Color(0x220F172A),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
)

private val ObTypography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

@Composable
fun ImhotepOpenBoardTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }
    val obColors = if (isDark) DarkExtendedColors else LightExtendedColors
    val colorScheme = if (isDark) ObDarkColorScheme else ObLightColorScheme

    CompositionLocalProvider(LocalObColors provides obColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ObTypography,
            content = content,
        )
    }
}

object ObTheme {
    val colors: ObExtendedColors
        @Composable get() = LocalObColors.current
}
