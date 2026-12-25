package app.soli.android.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SoliDarkColors = darkColorScheme(
    primary = Color(0xFF7C6CFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2D2A5E),
    onPrimaryContainer = Color(0xFFE3E0FF),
    inversePrimary = Color(0xFF5B4BD6),
    secondary = Color(0xFF4ADE80),
    onSecondary = Color(0xFF06281A),
    secondaryContainer = Color(0xFF14382A),
    onSecondaryContainer = Color(0xFFB9F6D0),
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF04283A),
    tertiaryContainer = Color(0xFF123648),
    onTertiaryContainer = Color(0xFFCDEFFF),
    background = Color(0xFF0E1016),
    onBackground = Color(0xFFE6E8EF),
    surface = Color(0xFF12151E),
    onSurface = Color(0xFFE6E8EF),
    surfaceVariant = Color(0xFF1D2130),
    onSurfaceVariant = Color(0xFFA9B0C3),
    surfaceTint = Color(0xFF7C6CFF),
    inverseSurface = Color(0xFFE6E8EF),
    inverseOnSurface = Color(0xFF1A1D26),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0606),
    errorContainer = Color(0xFF4A1515),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF3A4157),
    outlineVariant = Color(0xFF282D3D),
    scrim = Color.Black,
    surfaceBright = Color(0xFF252A3A),
    surfaceDim = Color(0xFF0B0D12),
    surfaceContainerLowest = Color(0xFF0B0D12),
    surfaceContainerLow = Color(0xFF141824),
    surfaceContainer = Color(0xFF181C29),
    surfaceContainerHigh = Color(0xFF1E2332),
    surfaceContainerHighest = Color(0xFF252B3C),
)

private val SoliLightColors = lightColorScheme(
    primary = Color(0xFF5B4BD6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4E0FF),
    onPrimaryContainer = Color(0xFF191155),
    inversePrimary = Color(0xFFBFB7FF),
    secondary = Color(0xFF15803D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F5DF),
    onSecondaryContainer = Color(0xFF052E16),
    tertiary = Color(0xFF0369A1),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6ECFA),
    onTertiaryContainer = Color(0xFF062B44),
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF14161D),
    surface = Color(0xFFFAFBFE),
    onSurface = Color(0xFF14161D),
    surfaceVariant = Color(0xFFE9EBF3),
    onSurfaceVariant = Color(0xFF5A6173),
    surfaceTint = Color(0xFF5B4BD6),
    inverseSurface = Color(0xFF2C303B),
    inverseOnSurface = Color(0xFFF1F2F7),
    error = Color(0xFFD33A3A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFFB6BCCB),
    outlineVariant = Color(0xFFDDE1EB),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFD9DCE6),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F3F9),
    surfaceContainer = Color(0xFFEDEFF6),
    surfaceContainerHigh = Color(0xFFE7EAF2),
    surfaceContainerHighest = Color(0xFFE0E3ED),
)

private val SoliTypography = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

private val SoliShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SoliTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) SoliDarkColors else SoliLightColors,
        typography = SoliTypography,
        shapes = SoliShapes,
        content = content,
    )
}
