package io.freecrack.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.freecrack.core.Settings
import io.freecrack.core.ThemeMode

// ------------------------------------------------------------------ тёмная

private val Ink = Color(0xFF0C0D10)
private val Surface1 = Color(0xFF141519)
private val Surface2 = Color(0xFF1B1D22)
private val Surface3 = Color(0xFF23262C)
private val Signal = Color(0xFF00E5A0)
private val SignalDim = Color(0xFF00614A)
private val Text = Color(0xFFECEDEF)
private val TextDim = Color(0xFF8A8F98)
private val Alarm = Color(0xFFFF6B6B)

private val DarkScheme = darkColorScheme(
    primary = Signal,
    onPrimary = Ink,
    primaryContainer = SignalDim,
    onPrimaryContainer = Color(0xFFB6FFE4),
    secondary = Color(0xFF8B96FF),
    onSecondary = Ink,
    secondaryContainer = Color(0xFF2B3170),
    onSecondaryContainer = Color(0xFFDDE0FF),
    tertiary = Color(0xFFFFC46B),
    onTertiary = Ink,
    background = Ink,
    onBackground = Text,
    surface = Surface1,
    onSurface = Text,
    surfaceVariant = Surface2,
    onSurfaceVariant = TextDim,
    surfaceContainerLowest = Color(0xFF08090B),
    surfaceContainerLow = Surface1,
    surfaceContainer = Surface2,
    surfaceContainerHigh = Surface3,
    surfaceContainerHighest = Color(0xFF2C3037),
    outline = Color(0xFF33373E),
    outlineVariant = Color(0xFF23262C),
    error = Alarm,
    onError = Ink,
    inverseSurface = Text,
    inverseOnSurface = Ink,
)

// ------------------------------------------------------------------ светлая

private val LightScheme = lightColorScheme(
    primary = Color(0xFF00795A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF9FF2D3),
    onPrimaryContainer = Color(0xFF00251A),
    secondary = Color(0xFF4B57C9),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E2FF),
    onSecondaryContainer = Color(0xFF0E1660),
    tertiary = Color(0xFF8A5A00),
    onTertiary = Color.White,
    background = Color(0xFFF5F7F6),
    onBackground = Color(0xFF11150F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF11150F),
    surfaceVariant = Color(0xFFE6EAE7),
    onSurfaceVariant = Color(0xFF5A615C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4F2),
    surfaceContainer = Color(0xFFEBEFEC),
    surfaceContainerHigh = Color(0xFFE4E9E5),
    surfaceContainerHighest = Color(0xFFDDE3DE),
    outline = Color(0xFFB6BDB8),
    outlineVariant = Color(0xFFD6DCD8),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

// ------------------------------------------------------------------ типографика и формы

private val Type = Typography().let { t ->
    t.copy(
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    )
}

private val Shape = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun FreeCrackTheme(
    mode: ThemeMode = Settings.theme,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        typography = Type,
        shapes = Shape,
        content = content,
    )
}
