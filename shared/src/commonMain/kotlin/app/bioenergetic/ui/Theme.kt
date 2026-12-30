package app.bioenergetic.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

private val Mist = Color(0xFFDFE8EA)
private val Cloud = Color(0xFFF6F9F9)
private val Lake = Color(0xFF285360)
private val Ink = Color(0xFF14272D)
private val Reed = Color(0xFF51686E)
private val Sunlight = Color(0xFFF1CD7E)

private val Light = lightColorScheme(
    primary = Lake, onPrimary = Cloud,
    primaryContainer = Color(0xFFC6D9DC), onPrimaryContainer = Ink,
    secondaryContainer = Color(0xFFD5E3E5), onSecondaryContainer = Ink,
    tertiary = Sunlight, onTertiary = Ink,
    background = Mist, onBackground = Ink,
    surface = Cloud, onSurface = Ink,
    surfaceVariant = Color(0xFFE5EDEE), onSurfaceVariant = Reed,
    outline = Color(0xFF7F9499), outlineVariant = Color(0xFFC9D5D7),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA9CFD6), onPrimary = Color(0xFF0E2329),
    primaryContainer = Color(0xFF2B4A53), onPrimaryContainer = Color(0xFFE2EDEF),
    secondaryContainer = Color(0xFF243F47), onSecondaryContainer = Color(0xFFE2EDEF),
    tertiary = Color(0xFFE3C27A), onTertiary = Ink,
    background = Color(0xFF1D343B), onBackground = Color(0xFFE6EFF0),
    surface = Color(0xFF12242A), onSurface = Color(0xFFE6EFF0),
    surfaceVariant = Color(0xFF1C333A), onSurfaceVariant = Color(0xFFA9BDC1),
    outline = Color(0xFF7E959A), outlineVariant = Color(0xFF2F484F),
)

private val Hanken = FontFamily(hanken(300), hanken(400), hanken(500), hanken(600))

private fun style(size: Int, line: Int, weight: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = Hanken, fontSize = size.sp, lineHeight = line.sp,
    fontWeight = FontWeight(weight), letterSpacing = tracking.em,
)

private val Type = Typography(
    displaySmall = style(38, 44, 300, -0.02),
    headlineSmall = style(26, 32, 300, -0.01),
    headlineMedium = style(32, 38, 500, -0.015),
    titleLarge = style(20, 26, 500),
    titleMedium = style(18, 24, 500),
    bodyLarge = style(18, 28, 400),
    bodyMedium = style(15, 22, 400),
    labelLarge = style(17, 22, 600),
    labelMedium = style(14, 18, 500),
)

@Composable
fun BioenergeticTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(if (dark) Dark else Light, typography = Type, content = content)
    }
}

/** Whether the dark colours are in use, which the person may have chosen against the phone's setting. */
val LocalDark = staticCompositionLocalOf { false }
