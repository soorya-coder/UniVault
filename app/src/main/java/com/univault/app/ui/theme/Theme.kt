package com.univault.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.univault.app.R
import com.univault.app.domain.model.ThemeMode

val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

object UniVaultColors {
    // Glassmorphic blue-indigo-cyan accent palette
    val BlueLight = Color(0xFF0A84FF)
    val BlueDark = Color(0xFF38BDF8)
    val RedLight = Color(0xFFFF3B30)
    val RedDark = Color(0xFFFF5A5F)
    val GreenLight = Color(0xFF34C759)
    val GreenDark = Color(0xFF30D158)
    val Orange = Color(0xFFFF9F0A)
    val Indigo = Color(0xFF6366F1)
    val Teal = Color(0xFF22D3EE)
    val Purple = Color(0xFFA855F7)
    val Pink = Color(0xFFF43F5E)
    val Yellow = Color(0xFFFACC15)

    // File type semantic colors
    val Pdf = Color(0xFFEF4444)
    val Word = Color(0xFF2563EB)
    val Excel = Color(0xFF16A34A)
    val PowerPoint = Color(0xFFEA580C)
    val Python = Color(0xFF3776AB)
    val PythonGold = Color(0xFFFFD43B)
    val Java = Color(0xFFED8B00)
    val Kotlin = Color(0xFF7F52FF)
    val JavaScript = Color(0xFFF7DF1E)
    val TypeScript = Color(0xFF3178C6)
    val Archive = Color(0xFFF59E0B)
    val Notebook = Color(0xFFF97316)

    fun ambientBackgroundBrush(isDark: Boolean): Brush = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF0B1224),
                Color(0xFF070B16),
                Color(0xFF0D1120)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFEEF4FF),
                Color(0xFFF5F7FC),
                Color(0xFFEDF2FA)
            )
        )
    }

    fun glassCardFill(isDark: Boolean): Color = if (isDark) {
        Color(0xFF18223A).copy(alpha = 0.68f)
    } else {
        Color(0xFFFFFFFF).copy(alpha = 0.78f)
    }

    fun glassBorderBrush(isDark: Boolean): Brush = if (isDark) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.05f),
                Color(0xFF38BDF8).copy(alpha = 0.16f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.95f),
                Color(0xFFCBD5E1).copy(alpha = 0.55f),
                Color(0xFF93C5FD).copy(alpha = 0.45f)
            )
        )
    }
}

private val DarkColors = darkColorScheme(
    primary = UniVaultColors.BlueDark,
    onPrimary = Color(0xFF041422),
    primaryContainer = Color(0xFF103252),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = UniVaultColors.GreenDark,
    onSecondary = Color(0xFF00210A),
    secondaryContainer = Color(0xFF0F3D1E),
    onSecondaryContainer = Color(0xFFA7F3C0),
    tertiary = UniVaultColors.Indigo,
    background = Color(0xFF080D1A),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0A1020),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF162036),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF060A14),
    surfaceContainerLow = Color(0xFF0F172A),
    surfaceContainer = Color(0xFF18223A).copy(alpha = 0.78f),
    surfaceContainerHigh = Color(0xFF202E4A).copy(alpha = 0.85f),
    surfaceContainerHighest = Color(0xFF2B3B5E),
    outline = Color(0xFF334155),
    outlineVariant = Color.White.copy(alpha = 0.10f),
    error = UniVaultColors.RedDark
)

private val LightColors = lightColorScheme(
    primary = UniVaultColors.BlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = UniVaultColors.GreenLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCFCE7),
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = UniVaultColors.Indigo,
    background = Color(0xFFF2F6FC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF4F7FC),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFFFFFFF).copy(alpha = 0.85f),
    onSurfaceVariant = Color(0xFF64748B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFFFFFFF).copy(alpha = 0.82f),
    surfaceContainerHigh = Color(0xFFE8EFF9).copy(alpha = 0.88f),
    surfaceContainerHighest = Color(0xFFDCE6F4),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFF94A3B8).copy(alpha = 0.25f),
    error = UniVaultColors.RedLight
)

private val UniVaultTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.8).sp
    ),
    displayMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.7).sp
    ),
    displaySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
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
