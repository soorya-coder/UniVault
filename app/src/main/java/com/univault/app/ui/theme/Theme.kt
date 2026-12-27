package com.univault.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.univault.app.domain.model.ThemeMode

object UniVaultColors {
    // iOS-inspired system accents
    val BlueLight = Color(0xFF007AFF)
    val BlueDark = Color(0xFF0A84FF)
    val RedLight = Color(0xFFFF3B30)
    val RedDark = Color(0xFFFF453A)
    val GreenLight = Color(0xFF34C759)
    val GreenDark = Color(0xFF30D158)
    val Orange = Color(0xFFFF9500)
    val Indigo = Color(0xFF5856D6)
    val Teal = Color(0xFF5AC8FA)
    val Purple = Color(0xFFAF52DE)
    val Pink = Color(0xFFFF2D55)
    val Yellow = Color(0xFFFFCC00)

    // File type semantic colors
    val Pdf = Color(0xFFE53935)
    val Word = Color(0xFF2B579A)
    val Excel = Color(0xFF217346)
    val PowerPoint = Color(0xFFD24726)
    val Python = Color(0xFF3776AB)
    val PythonGold = Color(0xFFFFD43B)
    val Java = Color(0xFFED8B00)
    val Kotlin = Color(0xFF7F52FF)
    val JavaScript = Color(0xFFF7DF1E)
    val TypeScript = Color(0xFF3178C6)
    val Archive = Color(0xFFF59E0B)
    val Notebook = Color(0xFFF37626)
}

private val DarkColors = darkColorScheme(
    primary = UniVaultColors.BlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0A3059),
    onPrimaryContainer = Color(0xFFBBDFFF),
    secondary = UniVaultColors.GreenDark,
    onSecondary = Color(0xFF00210A),
    secondaryContainer = Color(0xFF0F3D1E),
    onSecondaryContainer = Color(0xFFA7F3C0),
    tertiary = UniVaultColors.Indigo,
    background = Color(0xFF000000),       // Deep iOS dark grouped background
    onBackground = Color(0xFFF2F2F7),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF2F2F7),
    surfaceVariant = Color(0xFF1C1C1E),   // iOS secondary grouped surface
    onSurfaceVariant = Color(0xFF98989D),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF111113),
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF3A3A3C),
    outline = Color(0xFF38383A),
    outlineVariant = Color(0xFF2C2C2E),
    error = UniVaultColors.RedDark
)

private val LightColors = lightColorScheme(
    primary = UniVaultColors.BlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5F1FF),
    onPrimaryContainer = Color(0xFF004088),
    secondary = UniVaultColors.GreenLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3F9E8),
    onSecondaryContainer = Color(0xFF0B4F20),
    tertiary = UniVaultColors.Indigo,
    background = Color(0xFFF2F2F7),       // Warm iOS light grouped background
    onBackground = Color(0xFF1C1C1E),
    surface = Color(0xFFF2F2F7),
    onSurface = Color(0xFF1C1C1E),
    surfaceVariant = Color(0xFFFFFFFF),   // Clean white inset grouped cards
    onSurfaceVariant = Color(0xFF8E8E93),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF9F9FB),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEFEFF4),
    surfaceContainerHighest = Color(0xFFE5E5EA),
    outline = Color(0xFFC6C6C8),
    outlineVariant = Color(0xFFE5E5EA),
    error = UniVaultColors.RedLight
)

private val UniVaultTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun UniVaultTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    MaterialTheme(
        colorScheme = if (isDark) DarkColors else LightColors,
        typography = UniVaultTypography,
        content = content
    )
}
