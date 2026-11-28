package io.github.ekkus93.wavelink.ui.theme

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Derived from design/tokens.json at integration SHA 3dab5a116bb6cd8a22185ce0fd20229e5ea10ac9.
// Supplemental M3 roles and bundled font families remain pending.
private val darkColors = darkColorScheme(
    primary = Color(0xFFA78BFA),
    onPrimary = Color(0xFF20153B),
    primaryContainer = Color(0xFF30264A),
    onPrimaryContainer = Color(0xFFE5DAFF),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF123D3A),
    onSecondaryContainer = Color(0xFFB1F0E4),
    tertiary = Color(0xFFA5B4FC),
    onTertiary = Color(0xFF1D245B),
    tertiaryContainer = Color(0xFF292F60),
    onTertiaryContainer = Color(0xFFE0E3FF),
    background = Color(0xFF0B0E17),
    onBackground = Color(0xFFF1F3FA),
    surface = Color(0xFF0B0E17),
    onSurface = Color(0xFFF1F3FA),
    surfaceVariant = Color(0xFF242C3E),
    onSurfaceVariant = Color(0xFF9CA8BF),
    outline = Color(0xFF78849D),
    outlineVariant = Color(0xFF41495F),
    error = Color(0xFFF87171),
    onError = Color(0xFF380909),
    errorContainer = Color(0xFF4C1D22),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFF1F3FA),
    inverseOnSurface = Color(0xFF151A28),
    inversePrimary = Color(0xFF6944C1),
    scrim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF090C14),
    surfaceContainerLow = Color(0xFF111522),
    surfaceContainer = Color(0xFF151A28),
    surfaceContainerHigh = Color(0xFF1D2335),
    surfaceContainerHighest = Color(0xFF242C3E),
    surfaceTint = Color(0xFFA78BFA)
)

private val lightColors = lightColorScheme(
    primary = Color(0xFF6944C1),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE5DAFF),
    onPrimaryContainer = Color(0xFF27164B),
    secondary = Color(0xFF087F72),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC9F5ED),
    onSecondaryContainer = Color(0xFF003C35),
    tertiary = Color(0xFF4F46B8),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE0E3FF),
    onTertiaryContainer = Color(0xFF222A63),
    background = Color(0xFFF7F7FC),
    onBackground = Color(0xFF151A28),
    surface = Color(0xFFF7F7FC),
    onSurface = Color(0xFF151A28),
    surfaceVariant = Color(0xFFE7E3F3),
    onSurfaceVariant = Color(0xFF51586B),
    outline = Color(0xFF71697F),
    outlineVariant = Color(0xFFC9C2D5),
    error = Color(0xFFB42318),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE4E2),
    onErrorContainer = Color(0xFF670B09),
    inverseSurface = Color(0xFF242C3E),
    inverseOnSurface = Color(0xFFF1F3FA),
    inversePrimary = Color(0xFFA78BFA),
    scrim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F1F9),
    surfaceContainer = Color(0xFFEFEDF6),
    surfaceContainerHigh = Color(0xFFE9E6F1),
    surfaceContainerHighest = Color(0xFFE2DFED),
    surfaceTint = Color(0xFF6944C1)
)

private val waveTypography = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.W800),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.W700),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.W700),
    titleLarge = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.W700),
    titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.W600),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.W400),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.W400),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.W600),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.W500)
)
private val waveShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun WaveLinkTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) darkColors else lightColors,
        typography = waveTypography,
        shapes = waveShapes,
        content = content
    )
}
