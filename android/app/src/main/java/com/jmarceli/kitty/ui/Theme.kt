package com.jmarceli.kitty.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Fallback palette (phones without Material You): a warm coral brand with teal accents.
private val Light = lightColorScheme(
    primary = Color(0xFFA23F2C), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD3), onPrimaryContainer = Color(0xFF3E0500),
    secondary = Color(0xFF77574F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDAD3), onSecondaryContainer = Color(0xFF2C1510),
    tertiary = Color(0xFF00696B), onTertiary = Color.White,
    tertiaryContainer = Color(0xFF9CF1F2), onTertiaryContainer = Color(0xFF002020),
    background = Color(0xFFFFF8F6), onBackground = Color(0xFF231917),
    surface = Color(0xFFFFF8F6), onSurface = Color(0xFF231917),
    surfaceVariant = Color(0xFFF5DDD9), onSurfaceVariant = Color(0xFF534340),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFF0ED),
    surfaceContainer = Color(0xFFFCEAE6), surfaceContainerHigh = Color(0xFFF6E4E0), surfaceContainerHighest = Color(0xFFF1DFDA),
    outline = Color(0xFF85736F), outlineVariant = Color(0xFFD8C2BD),
    error = Color(0xFFBA1A1A), errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFFB4A5), onPrimary = Color(0xFF631003),
    primaryContainer = Color(0xFF822817), onPrimaryContainer = Color(0xFFFFDAD3),
    secondary = Color(0xFFE7BDB3), onSecondary = Color(0xFF442A23),
    secondaryContainer = Color(0xFF5D3F38), onSecondaryContainer = Color(0xFFFFDAD3),
    tertiary = Color(0xFF80D4D6), onTertiary = Color(0xFF003738),
    tertiaryContainer = Color(0xFF004F51), onTertiaryContainer = Color(0xFF9CF1F2),
    background = Color(0xFF1A110F), onBackground = Color(0xFFF1DFDA),
    surface = Color(0xFF1A110F), onSurface = Color(0xFFF1DFDA),
    surfaceVariant = Color(0xFF534340), onSurfaceVariant = Color(0xFFD8C2BD),
    surfaceContainerLowest = Color(0xFF140C0A), surfaceContainerLow = Color(0xFF231917),
    surfaceContainer = Color(0xFF271D1B), surfaceContainerHigh = Color(0xFF322825), surfaceContainerHighest = Color(0xFF3D322F),
    outline = Color(0xFFA08C88), outlineVariant = Color(0xFF534340),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
)

private val Type = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun KittyTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, typography = Type, shapes = Shapes, content = content)
}

/** Tile colours a subscription can pick; shown as soft containers with the emoji on top. */
val SubColors = listOf(
    0xFFE8505B, 0xFFF58A42, 0xFFF2B33D, 0xFF5BB974, 0xFF1DB9A5, 0xFF3D8BFD, 0xFF6E5BD6, 0xFFB55FD1, 0xFFE0609E, 0xFF7A8794,
)

val MoneyStyle = TextStyle(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
