package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// CompositionLocal for tracking active theme
val LocalIsDarkTheme = staticCompositionLocalOf { true }

// =========================================================================
// OPHTHALMOLOGICAL & PERCEPTUAL COLOR SYSTEM
// =========================================================================

// 1. Dark Mode (Clinical Charcoal Obsidian)
// - Reduces short-wavelength 450nm blue-spike fatigue compared to deep blue-black (#0B101D).
// - Avoids #000000 OLED black smearing and #FFFFFF astigmatic halation (~12.6:1 sweet spot).
val DarkMidnight = Color(0xFF0F1218)          // Warm neutral obsidian canvas
val DarkSurface = Color(0xFF161A23)           // Elevated graphite panel
val DarkSurfaceVariant = Color(0xFF202633)    // Recessed input fields & chip containers
val DarkCard = Color(0xFF1B202C)              // Primary metric card surface
val DarkBorder = Color(0xFF2C3446)            // Calm structural hairline
val DarkTextPrimary = Color(0xFFE6E9EF)       // Soft warm alabaster (~12.6:1, no halation)
val DarkTextMuted = Color(0xFF9AA3B2)         // Accessible neutral slate (>6.2:1)

// 2. Light Mode (Nordic Warm Alabaster Paper)
// - Eliminates pupil-constriction glare from sterile pure #FFFFFF full-screen blocks.
// - Mineral warm-slate canvas with soft alabaster cards for boardroom & daylight legibility.
val LightCanvas = Color(0xFFEEF1F4)           // Mineral paper background
val LightSurfaceBase = Color(0xFFFAFBFD)      // Soft alabaster card (low glare)
val LightSurfaceSubtle = Color(0xFFE4E9F0)    // Tactile input well & inactive chip fill
val LightCardBase = Color(0xFFFCFDFE)         // Subtle elevated card
val LightBorderBase = Color(0xFFD0D8E3)       // Clean structural hairline
val LightTextPrimary = Color(0xFF141B29)      // Deep mineral ink slate
val LightTextMuted = Color(0xFF475569)        // WCAG AAA muted slate (>6.5:1)

// 3. Perceptually Balanced Semantic Accents (Colorblind-aware + Chromostereopsis-safe)
// Dark-mode semantic values (softer luminance/saturation to prevent dark-room neon bloom)
val DarkEmerald = Color(0xFF2AC990)           // Clinical sage-emerald (9.1:1 on dark, 9.3:1 w/ black text)
val DarkCyan = Color(0xFF4EB8E8)              // Okabe-Ito colorblind-safe sky azure
val DarkGold = Color(0xFFF4B441)              // Warm honey amber (>10:1 on dark)
val DarkCrimson = Color(0xFFF26D6D)           // Soft coral crimson (prevents red-on-dark blur, >6.5:1)

// Light-mode semantic values (high-contrast inks for text + bright fills compatible with dark button labels)
val LightEmeraldFill = Color(0xFF10B981)      // Crisp emerald button fill (8.1:1 w/ black label)
val LightEmeraldInk = Color(0xFF047857)       // Deep botanical emerald text (5.3:1 WCAG AA on alabaster)
val LightCyanFill = Color(0xFF0EA5E9)         // Crisp sky button fill
val LightCyanInk = Color(0xFF0369A1)          // Deep cobalt cyan text (5.9:1 WCAG AA)
val LightGoldFill = Color(0xFFD97706)         // Warm amber fill
val LightGoldInk = Color(0xFFB45309)          // Deep ochre text (5.0:1 WCAG AA)
val LightCrimson = Color(0xFFB91C1C)          // Deep clinical crimson (6.3:1 WCAG AA)

// Legacy constant aliases kept for Theme.kt container mappings
val EmeraldLight = Color(0xFF6EE7B7)
val EmeraldDark = LightEmeraldInk
val CyanLight = Color(0xFF7DD3FC)
val GoldLight = Color(0xFFFCD34D)

// =========================================================================
// DYNAMIC COMPOSABLE ACCESSORS
// Theme-aware across every screen & card without breaking existing call sites
// =========================================================================

val EmeraldPrimary: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkEmerald else LightEmeraldFill

val EmeraldInk: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkEmerald else LightEmeraldInk

val ElectricCyan: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkCyan else LightCyanFill

val CyanInk: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkCyan else LightCyanInk

val GoldAccent: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkGold else LightGoldFill

val GoldInk: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkGold else LightGoldInk

val CrimsonAlert: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkCrimson else LightCrimson

val ExecutiveMidnight: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkMidnight else LightCanvas

val ExecutiveSurface: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkSurface else LightSurfaceBase

val ExecutiveSurfaceVariant: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkSurfaceVariant else LightSurfaceSubtle

val ExecutiveCard: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkCard else LightCardBase

val ExecutiveBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkBorder else LightBorderBase

val TextWhite: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkTextPrimary else LightTextPrimary

val TextMuted: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalIsDarkTheme.current) DarkTextMuted else LightTextMuted

val TextDark = Color(0xFF0F172A)
