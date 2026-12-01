package com.example.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val BigDealDarkColorScheme = darkColorScheme(
    primary = DarkEmerald,
    onPrimary = Color(0xFF052419),
    primaryContainer = Color(0xFF0D3B2B),
    onPrimaryContainer = EmeraldLight,
    secondary = DarkCyan,
    onSecondary = Color(0xFF062130),
    secondaryContainer = Color(0xFF0E2F42),
    onSecondaryContainer = CyanLight,
    tertiary = DarkGold,
    onTertiary = Color(0xFF2B1800),
    tertiaryContainer = Color(0xFF3E2605),
    onTertiaryContainer = GoldLight,
    error = DarkCrimson,
    onError = Color(0xFF2D0606),
    background = DarkMidnight,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextMuted,
    outline = DarkBorder
)

private val BigDealLightColorScheme = lightColorScheme(
    primary = LightEmeraldInk,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = LightCyanInk,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = LightGoldInk,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    error = LightCrimson,
    onError = Color.White,
    background = LightCanvas,
    onBackground = LightTextPrimary,
    surface = LightSurfaceBase,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceSubtle,
    onSurfaceVariant = LightTextMuted,
    outline = LightBorderBase
)

@Composable
fun BigDealTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> BigDealDarkColorScheme
        else -> BigDealLightColorScheme
    }

    CompositionLocalProvider(LocalIsDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
