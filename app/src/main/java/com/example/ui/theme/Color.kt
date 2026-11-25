package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Obsidian (Dark, Security-Ops) Palette
val ObsidianBg = Color(0xFF070A12)
val ObsidianSurface = Color(0xFF0D121F)
val ObsidianSurfaceVariant = Color(0xFF141B2D)
val ObsidianGlass = Color(0x14FFFFFF)
val ObsidianBorder = Color(0x1FFFFFFF)
val ObsidianText = Color(0xFFE8EDF7)
val ObsidianMuted = Color(0xFF8A94A8)
val ObsidianCyan = Color(0xFF22D3EE)
val ObsidianViolet = Color(0xFF7C5CFF)
val ObsidianSafe = Color(0xFF34D399)
val ObsidianRisky = Color(0xFFFBBF24)
val ObsidianMalicious = Color(0xFFF43F5E)
val ObsidianGrid = Color(0x1422D3EE)

// Daylight (Light, Clinical-Lab) Palette
val DaylightBg = Color(0xFFF6F8FC)
val DaylightSurface = Color(0xFFFFFFFF)
val DaylightSurfaceVariant = Color(0xFFEEF2F9)
val DaylightGlass = Color(0xCCFFFFFF)
val DaylightBorder = Color(0x140A1428)
val DaylightText = Color(0xFF0B1220)
val DaylightMuted = Color(0xFF5B6679)
val DaylightIndigo = Color(0xFF4F46E5)
val DaylightTeal = Color(0xFF0891B2)
val DaylightSafe = Color(0xFF059669)
val DaylightRisky = Color(0xFFD97706)
val DaylightMalicious = Color(0xFFDC2626)
val DaylightGrid = Color(0x144F46E5)

@Immutable
data class QRShieldExtendedColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val glassSurface: Color,
    val border: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val accentPrimary: Color,
    val accentSecondary: Color,
    val safe: Color,
    val safeContainer: Color,
    val risky: Color,
    val riskyContainer: Color,
    val malicious: Color,
    val maliciousContainer: Color,
    val gridLine: Color,
)

val ObsidianExtendedColors = QRShieldExtendedColors(
    isDark = true,
    background = ObsidianBg,
    surface = ObsidianSurface,
    surfaceElevated = ObsidianSurfaceVariant,
    glassSurface = ObsidianGlass,
    border = ObsidianBorder,
    textPrimary = ObsidianText,
    textMuted = ObsidianMuted,
    accentPrimary = ObsidianCyan,
    accentSecondary = ObsidianViolet,
    safe = ObsidianSafe,
    safeContainer = Color(0x2434D399),
    risky = ObsidianRisky,
    riskyContainer = Color(0x24FBBF24),
    malicious = ObsidianMalicious,
    maliciousContainer = Color(0x29F43F5E),
    gridLine = ObsidianGrid,
)

val DaylightExtendedColors = QRShieldExtendedColors(
    isDark = false,
    background = DaylightBg,
    surface = DaylightSurface,
    surfaceElevated = DaylightSurfaceVariant,
    glassSurface = DaylightGlass,
    border = DaylightBorder,
    textPrimary = DaylightText,
    textMuted = DaylightMuted,
    accentPrimary = DaylightIndigo,
    accentSecondary = DaylightTeal,
    safe = DaylightSafe,
    safeContainer = Color(0x1A059669),
    risky = DaylightRisky,
    riskyContainer = Color(0x1AD97706),
    malicious = DaylightMalicious,
    maliciousContainer = Color(0x1ADC2626),
    gridLine = DaylightGrid,
)

val LocalQRShieldColors = staticCompositionLocalOf { ObsidianExtendedColors }
