package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

val LocalIsDarkTheme = staticCompositionLocalOf { false }

// Signature KASLITE ("KL") Brand Surfaces — Warm Porcelain Alabaster & Obsidian Ink
internal val LightBgCanvas = Color(0xFFF6F3F3)
internal val DarkBgCanvas = Color(0xFF100F0F)

internal val LightSurfaceWhite = Color(0xFFFFFFFF)
internal val DarkSurfaceWhite = Color(0xFF1A1818)

internal val LightSurfaceStrong = Color(0xFFEDE7E7)
internal val DarkSurfaceStrong = Color(0xFF262323)

internal val LightBorderDefault = Color(0xFFE4DCDC)
internal val DarkBorderDefault = Color(0xFF332E2E)

internal val LightBorderInput = Color(0xFFCFC6C6)
internal val DarkBorderInput = Color(0xFF423D3D)

// Theme-Adaptive Surface & Neutral Tokens
val BgCanvas: Color
    @Composable get() = if (LocalIsDarkTheme.current) DarkBgCanvas else LightBgCanvas

val SurfaceWhite: Color
    @Composable get() = if (LocalIsDarkTheme.current) DarkSurfaceWhite else LightSurfaceWhite

val SurfaceStrong: Color
    @Composable get() = if (LocalIsDarkTheme.current) DarkSurfaceStrong else LightSurfaceStrong

val BorderDefault: Color
    @Composable get() = if (LocalIsDarkTheme.current) DarkBorderDefault else LightBorderDefault

val BorderInput: Color
    @Composable get() = if (LocalIsDarkTheme.current) DarkBorderInput else LightBorderInput

val DisabledBg: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF262323) else Color(0xFFE6DFDF)

val DisabledText: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF7D7474) else Color(0xFF9C9494)

val ChipActive: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF3A3535) else Color(0xFF181616)

// Signature Primary Ink Accent (Obsidian Noir in Light, Warm Umber-Charcoal in Dark for dual contrast)
val AccentBlue: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF7D695D) else Color(0xFF181616)

val AccentBlueSoft: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF2D2726) else Color(0xFFEDE7E7)

// Editorial Obsidian & Alabaster Tonal Scale
val Sapphire900 = Color(0xFF121010)
val Sapphire800: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFFEDE7E7) else Color(0xFF1E1B1B)
val Sapphire700 = Color(0xFF2A2626)
val Sapphire600 = Color(0xFF3C3636)
val Sapphire500 = Color(0xFF5A5252)
val Sapphire200: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF3D3636) else Color(0xFFDAD1D1)
val Sapphire100 = Color(0xFFEDE7E7)
val Sapphire50: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF221F1F) else Color(0xFFF5F1F1)

// Emerald Green Palette (Success / Laba / Kasir)
val Emerald900 = Color(0xFF064E3B)
val Emerald800 = Color(0xFF065F46)
val Emerald700: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF34D399) else Color(0xFF15803D)
val Emerald600 = Color(0xFF16A34A)
val Emerald500 = Color(0xFF10B981)
val Emerald200: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF065F46) else Color(0xFFA7F3D0)
val Emerald100: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF064E3B) else Color(0xFFD1FAE5)
val Emerald50: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF062C22) else Color(0xFFECFDF5)

// Semantic Accents
val Amber500 = Color(0xFFD97706)
val Amber400 = Color(0xFFF59E0B)
val AmberWarningBg: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF451A03) else Color(0xFFFEF3C7)
val AmberWarningBorder = Color(0xFFF59E0B)
val Rose500: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFFF87171) else Color(0xFFDC2626)
val Rose100: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF450A0A) else Color(0xFFFEE2E2)

// Theme-Adaptive Warm Charcoal Neutral Scale (harmonized with #EDE7E7 logo paper)
val Slate950 = Color(0xFF0B0A0A)
val Slate900: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFFF6F2F2) else Color(0xFF141212)
val Slate800: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFFE4DCDC) else Color(0xFF1F1C1C)
val Slate700: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFFC8BFBF) else Color(0xFF353030)
val Slate600: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFFA39A9A) else Color(0xFF4D4747)
val Slate500: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF9E9595) else Color(0xFF6A6262)
val Slate400: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF756D6D) else Color(0xFF968E8E)
val Slate300: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF4A4444) else Color(0xFFCCC4C4)
val Slate200: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF332E2E) else Color(0xFFE4DCDC)
val Slate100: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF252121) else Color(0xFFF1ECEC)
val Slate50: Color
    @Composable get() = if (LocalIsDarkTheme.current) Color(0xFF1E1B1B) else Color(0xFFF8F5F5)

// Architectural Module Palette (harmonized with Obsidian Noir & Warm Alabaster)
val ModuleBeranda = Color(0xFF181616)
val ModuleKasir = Color(0xFF14594E)
val ModuleProduk = Color(0xFF8C4A19)
val ModuleLaporan = Color(0xFF3B334A)
val ModuleKas = Color(0xFF1D4F5C)
val ModulePengaturan = Color(0xFF262222)

// Legacy Module Header Aliases
val HeaderRed = ModuleBeranda
val HeaderGreen = ModuleKasir
val HeaderOrange = ModuleProduk
val HeaderPurple = ModuleLaporan
val HeaderBlue = Color(0xFF181616)
val HeaderTeal = ModuleKas

// Tabular numerals helper for currency & numbers
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
