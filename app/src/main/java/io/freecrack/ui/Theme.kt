package io.freecrack.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Ink = Color(0xFF0D0D0F)
private val Surface1 = Color(0xFF141518)
private val Surface2 = Color(0xFF1C1E22)
private val Signal = Color(0xFF00E5A0)
private val SignalDim = Color(0xFF00795A)
private val Text = Color(0xFFECEDEF)
private val TextDim = Color(0xFF8A8F98)
private val Alarm = Color(0xFFFF5A5A)

private val scheme = darkColorScheme(
    primary = Signal,
    onPrimary = Ink,
    primaryContainer = SignalDim,
    onPrimaryContainer = Signal,
    secondary = Color(0xFF7C8BFF),
    onSecondary = Ink,
    background = Ink,
    onBackground = Text,
    surface = Surface1,
    onSurface = Text,
    surfaceVariant = Surface2,
    onSurfaceVariant = TextDim,
    outline = Color(0xFF2A2D33),
    error = Alarm,
)

@Composable
fun FreeCrackTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
