package com.tahiedit.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tahiedit.app.data.ThemeMode

val Violet = Color(0xFF8B5CF6)
val Coral = Color(0xFFFF6B6B)
val Amber = Color(0xFFFFC857)
val Mint = Color(0xFF34D399)
val Sky = Color(0xFF38BDF8)

val BrandGradient = Brush.linearGradient(listOf(Violet, Coral))

/** Colours specific to the editor (timeline tracks etc.) */
data class EditorColors(
    val canvas: Color,
    val track: Color,
    val clip: Color,
    val text: Color,
    val sticker: Color,
    val audio: Color,
    val voice: Color,
    val sfx: Color,
    val playhead: Color,
    val muted: Color,
)

val LocalEditorColors = staticCompositionLocalOf {
    EditorColors(
        Color.Black, Color(0xFF1A1726), Violet, Color(0xFFF59E0B), Color(0xFFEC4899),
        Color(0xFF10B981), Color(0xFF38BDF8), Color(0xFFF97316), Color.White, Color(0xFF8A8799),
    )
}

private val DarkScheme = darkColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B2A6B),
    onPrimaryContainer = Color(0xFFE9DDFF),
    secondary = Coral,
    onSecondary = Color.White,
    tertiary = Amber,
    background = Color(0xFF0E0C16),
    onBackground = Color(0xFFF1EFF8),
    surface = Color(0xFF16131F),
    onSurface = Color(0xFFF1EFF8),
    surfaceVariant = Color(0xFF242033),
    onSurfaceVariant = Color(0xFFB9B5C9),
    surfaceContainer = Color(0xFF1C1928),
    surfaceContainerHigh = Color(0xFF242033),
    surfaceContainerHighest = Color(0xFF2E2940),
    outline = Color(0xFF4A4560),
    outlineVariant = Color(0xFF332E45),
    error = Color(0xFFFF5470),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF7C3AED),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE4FF),
    onPrimaryContainer = Color(0xFF2A1260),
    secondary = Color(0xFFE5484D),
    onSecondary = Color.White,
    tertiary = Color(0xFFB7791F),
    background = Color(0xFFF6F4FB),
    onBackground = Color(0xFF16131F),
    surface = Color.White,
    onSurface = Color(0xFF16131F),
    surfaceVariant = Color(0xFFEDEAF5),
    onSurfaceVariant = Color(0xFF5B5670),
    surfaceContainer = Color(0xFFF1EEF8),
    surfaceContainerHigh = Color(0xFFE9E5F3),
    surfaceContainerHighest = Color(0xFFE1DCEE),
    outline = Color(0xFFB9B4CB),
    outlineVariant = Color(0xFFDAD5E8),
)

private val AppTypography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Black, fontSize = 30.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp),
)

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun TahiTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = isDark(mode)
    val editor = if (dark) EditorColors(
        canvas = Color(0xFF07060B), track = Color(0xFF1A1726), clip = Violet,
        text = Color(0xFFF59E0B), sticker = Color(0xFFEC4899), audio = Color(0xFF10B981),
        voice = Color(0xFF38BDF8), sfx = Color(0xFFF97316), playhead = Color.White, muted = Color(0xFF8A8799),
    ) else EditorColors(
        canvas = Color(0xFF1B1924), track = Color(0xFFE9E5F3), clip = Color(0xFF7C3AED),
        text = Color(0xFFD97706), sticker = Color(0xFFDB2777), audio = Color(0xFF059669),
        voice = Color(0xFF0284C7), sfx = Color(0xFFEA580C), playhead = Color(0xFF16131F), muted = Color(0xFF8A8799),
    )
    CompositionLocalProvider(LocalEditorColors provides editor) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = AppTypography,
            content = content,
        )
    }
}
