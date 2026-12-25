package app.soli.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SoliColors = darkColorScheme(
    primary = Color(0xFF7C6CFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2D2A5E),
    onPrimaryContainer = Color(0xFFE3E0FF),
    secondary = Color(0xFF4ADE80),
    onSecondary = Color(0xFF06281A),
    secondaryContainer = Color(0xFF14382A),
    onSecondaryContainer = Color(0xFFB9F6D0),
    background = Color(0xFF0E1016),
    onBackground = Color(0xFFE6E8EF),
    surface = Color(0xFF151822),
    onSurface = Color(0xFFE6E8EF),
    surfaceVariant = Color(0xFF1D2130),
    onSurfaceVariant = Color(0xFFA9B0C3),
    outline = Color(0xFF343A4D),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0606),
)

@Composable
fun SoliTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SoliColors, content = content)
}
