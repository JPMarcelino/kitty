package com.jmarceli.kitty.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Brand: one coral accent on near-neutral surfaces. Colour is reserved for actions and money that needs you;
// everything else is a shade of the surface. Dynamic colour is off on purpose so the app always reads as Kitty.
private val Light = lightColorScheme(
    primary = Color(0xFFB3482F), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBD1), onPrimaryContainer = Color(0xFF3B0900),
    secondary = Color(0xFF6B5F5B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEE7E4), onSecondaryContainer = Color(0xFF231A17),
    tertiary = Color(0xFF2F6A4F), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD3EBDD), onTertiaryContainer = Color(0xFF062015),
    background = Color(0xFFFBF9F8), onBackground = Color(0xFF1C1B1A),
    surface = Color(0xFFFBF9F8), onSurface = Color(0xFF1C1B1A),
    surfaceVariant = Color(0xFFEDE8E6), onSurfaceVariant = Color(0xFF5F5A58),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F2F1),
    surfaceContainer = Color(0xFFF0EDEC), surfaceContainerHigh = Color(0xFFEAE7E6), surfaceContainerHighest = Color(0xFFE4E1E0),
    outline = Color(0xFF8C8684), outlineVariant = Color(0xFFE0DBD9),
    error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    inverseSurface = Color(0xFF31302F), inverseOnSurface = Color(0xFFF4F0EF), inversePrimary = Color(0xFFFFB5A0),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFFB5A0), onPrimary = Color(0xFF5F1504),
    primaryContainer = Color(0xFF7E2D18), onPrimaryContainer = Color(0xFFFFDBD1),
    secondary = Color(0xFFD2C7C3), onSecondary = Color(0xFF382E2B),
    secondaryContainer = Color(0xFF3A3533), onSecondaryContainer = Color(0xFFEEE7E4),
    tertiary = Color(0xFF9AD3B4), onTertiary = Color(0xFF003824),
    tertiaryContainer = Color(0xFF184F37), onTertiaryContainer = Color(0xFFD3EBDD),
    background = Color(0xFF141312), onBackground = Color(0xFFE7E3E1),
    surface = Color(0xFF141312), onSurface = Color(0xFFE7E3E1),
    surfaceVariant = Color(0xFF3A3634), onSurfaceVariant = Color(0xFFB3ADAA),
    surfaceContainerLowest = Color(0xFF0F0E0D), surfaceContainerLow = Color(0xFF1C1B1A),
    surfaceContainer = Color(0xFF211F1E), surfaceContainerHigh = Color(0xFF2B2928), surfaceContainerHighest = Color(0xFF363433),
    outline = Color(0xFF8E8885), outlineVariant = Color(0xFF34312F),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410), errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
    inverseSurface = Color(0xFFE7E3E1), inverseOnSurface = Color(0xFF31302F), inversePrimary = Color(0xFFB3482F),
)

private val Type = Typography().let { t ->
    val tight = (-0.4).sp
    t.copy(
        displayMedium = t.displayMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = (-1).sp),
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Medium, letterSpacing = (-0.8).sp),
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = tight),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = tight),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Medium),
    )
}

private val Shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Material 3 emphasized easings, used for every transition so motion feels like one system. */
val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

@Composable
fun KittyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = Type, shapes = Shapes, content = content)
}

/** Tile colours a subscription can pick; shown as soft containers with the emoji on top. */
val SubColors = listOf(
    0xFFE8505B, 0xFFF58A42, 0xFFF2B33D, 0xFF5BB974, 0xFF1DB9A5, 0xFF3D8BFD, 0xFF6E5BD6, 0xFFB55FD1, 0xFFE0609E, 0xFF7A8794,
)

val MoneyStyle = TextStyle(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
