package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class StoreExtraColors(
    val glassSurface: Color,
    val glassBorder: Color,
    val shadowGlow: Color,
    val isDark: Boolean
)

val LocalStoreExtraColors = staticCompositionLocalOf {
    StoreExtraColors(
        glassSurface = LightGlassSurface,
        glassBorder = LightGlassBorder,
        shadowGlow = LightShadowColor,
        isDark = false
    )
}

private val StoreLightColorScheme = lightColorScheme(
    primary = StorePrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E7FF),
    onPrimaryContainer = Color(0xFF181A6E),
    secondary = StoreSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD0F6FD),
    onSecondaryContainer = Color(0xFF003642),
    tertiary = StoreAccent,
    onTertiary = Color(0xFF281900),
    tertiaryContainer = Color(0xFFFFECC4),
    onTertiaryContainer = Color(0xFF3E2700),
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = Color(0xFFD0DAF0),
    error = StatusError,
    onError = Color.White
)

private val StoreDarkColorScheme = darkColorScheme(
    primary = StorePrimaryLight,
    onPrimary = Color(0xFF0C1048),
    primaryContainer = Color(0xFF2C2E8F),
    onPrimaryContainer = Color(0xFFE6E7FF),
    secondary = StoreSecondaryBright,
    onSecondary = Color(0xFF002530),
    secondaryContainer = Color(0xFF004F61),
    onSecondaryContainer = Color(0xFFB3F6FF),
    tertiary = StoreAccent,
    onTertiary = Color(0xFF2B1B00),
    tertiaryContainer = Color(0xFF664400),
    onTertiaryContainer = Color(0xFFFFECC4),
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = Color(0xFF24355C),
    error = StatusError,
    onError = Color.White
)

val StoreShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun Store3DTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    isBengali: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) StoreDarkColorScheme else StoreLightColorScheme
    val extraColors = if (darkTheme) {
        StoreExtraColors(
            glassSurface = DarkGlassSurface,
            glassBorder = DarkGlassBorder,
            shadowGlow = DarkShadowColor,
            isDark = true
        )
    } else {
        StoreExtraColors(
            glassSurface = LightGlassSurface,
            glassBorder = LightGlassBorder,
            shadowGlow = LightShadowColor,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalStoreExtraColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = storeTypography(isBengali = isBengali),
            shapes = StoreShapes,
            content = content
        )
    }
}
